package dev.apexrelay;

import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** A single I/O thread owns the UDP socket, session and cryptographic state. */
final class Link implements Runnable, Closeable {
  static final int PORT = 40193;
  static final String[] SOURCES = {
    "WAITING FOR FFB", "ASSETTO CORSA", "LE MANS ULTIMATE", "RFACTOR 2", "VJOY FORCE", "LINK TEST"
  };
  static final long MS = 1_000_000L;
  private final String code;
  private final UsbTether.Finder tether;
  private final boolean automatic;
  volatile boolean usbAvailable;
  private final InetAddress manual, local;
  private volatile DatagramSocket socket;
  private volatile boolean closing;
  private volatile long controls, lastPublish;

  // If the UI freezes, the I/O thread must stop repeating stale inputs.
  void publish(long frame) {
    controls = frame;
    lastPublish = System.nanoTime();
  }

  long safeControls(long now) {
    return now - lastPublish < 180 * MS ? controls : 0;
  }

  // Remember successful pairing after a timeout or socket failure clears state.
  // Only an authenticated response to our controls counts, even with zero force.
  volatile boolean receivedReply;
  volatile String error;
  volatile State state = State.OFF;

  static final class State {
    static final State OFF = new State(0, 0, 0, 0, 0, "");
    final long at;
    final int strength, source, flags, latency;
    final String ip;

    State(long at, int strength, int source, int flags, int latency, String ip) {
      this.at = at;
      this.strength = strength;
      this.source = source;
      this.flags = flags;
      this.latency = latency;
      this.ip = ip;
    }

    boolean live() {
      return at != 0 && System.nanoTime() - at < 180 * MS;
    }

    boolean usb() {
      return (flags & 2) != 0;
    }
  }

  Link(String pin, InetAddress pc, InetAddress bind) {
    this(pin, pc, bind, UsbTether::find);
  }

  Link(String pin, InetAddress pc, InetAddress bind, UsbTether.Finder finder) {
    automatic = pin.isEmpty();
    if (automatic && (pc != null || bind != null)) throw new IllegalArgumentException("USB only");
    tether = finder;
    code = pin;
    manual = pc;
    local = bind;
  }

  static final class Codec {
    private final Mac mac;
    private final byte[] tag = new byte[32];

    Codec(String code) throws GeneralSecurityException {
      this(code.getBytes(StandardCharsets.US_ASCII));
    }

    Codec(byte[] key) throws GeneralSecurityException {
      mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
    }

    private void digest(byte[] b) throws GeneralSecurityException {
      mac.update(b, 0, 24);
      mac.doFinal(tag, 0);
    }

    boolean verify(byte[] b) throws GeneralSecurityException {
      if (b.length < 40 || b[0] != 'A' || b[1] != 'R' || b[2] != '1') return false;
      digest(b);
      int diff = 0;
      for (int i = 0; i < 16; i++) diff |= tag[i] ^ b[24 + i];
      return diff == 0;
    }

    void write(ByteBuffer out, char kind, long session, int seq, long payload)
        throws GeneralSecurityException {
      out.clear();
      out.put((byte) 'A')
          .put((byte) 'R')
          .put((byte) '1')
          .put((byte) kind)
          .putLong(session)
          .putInt(seq)
          .putLong(payload);
      digest(out.array());
      out.put(tag, 0, 16);
    }
  }

  @Override
  public void run() {
    do {
      try {
        UsbTether.Route route = automatic ? tether.find() : null;
        usbAvailable = route != null;
        if (!automatic || route != null) {
          try (DatagramSocket udp = new DatagramSocket(null)) {
            socket = udp;
            if (closing) return;
            udp.bind(new InetSocketAddress(automatic ? route.address : local, PORT));
            error = null;
            loop(udp, route);
          }
        } else {
          error = null;
        }
      } catch (SocketException ex) {
        if (!closing) error = "UDP unavailable. Check tethering and retry.";
      } catch (IOException | GeneralSecurityException | SecurityException ex) {
        if (!closing) error = "Link failed. Check local network access.";
      } finally {
        state = State.OFF;
        socket = null;
      }
      if (!automatic || closing) return;
      // Tethering can disappear and return under a different address.
      try {
        Thread.sleep(450);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        return;
      }
    } while (!closing);
  }

  private void loop(DatagramSocket udp, UsbTether.Route route)
      throws IOException, GeneralSecurityException {
    Codec codec = automatic ? null : new Codec(code);
    UsbPairing pending = null;
    InetAddress candidate = null;
    long checkRoute = System.nanoTime() + 750 * MS, nextOffer = 0;
    byte[] data = new byte[UsbPairing.SIZE + 1];
    DatagramPacket rx = new DatagramPacket(data, data.length);
    ByteBuffer in = ByteBuffer.wrap(data), out = ByteBuffer.allocate(40);
    DatagramPacket tx = new DatagramPacket(out.array(), 40);
    InetAddress peer = null;
    long session = 0, lastSeen = 0, next = 0, hello = 0;
    int counter = 0, latest = 0;
    long[] sent = new long[64];
    boolean gotFeedback = false;
    while (!closing) {
      long now = System.nanoTime();
      if (peer != null && now - lastSeen > 260 * MS) {
        peer = null;
        if (automatic) {
          pending = null;
          candidate = null;
          codec = null;
        }
        state = State.OFF;
      }
      if (automatic && peer == null && now >= checkRoute) {
        if (!route.matches(tether.find())) return;
        checkRoute = now + 750 * MS;
      }
      int wait = 80;
      if (peer == null && manual != null && now >= hello) {
        codec.write(out, 'H', 0, 0, 0);
        tx.setAddress(manual);
        tx.setPort(PORT);
        udp.send(tx);
        hello = now + 400 * MS;
      }
      if (peer != null) {
        if (now >= next) {
          codec.write(out, 'I', session, ++counter, safeControls(now));
          tx.setAddress(peer);
          tx.setPort(PORT);
          sent[counter & 63] = now;
          udp.send(tx);
          next = now + 10 * MS;
        }
        wait = Math.max(1, (int) ((next - now + MS - 1) / MS));
      }
      udp.setSoTimeout(wait);
      rx.setLength(data.length);
      try {
        udp.receive(rx);
      } catch (SocketTimeoutException ignored) {
        continue;
      }
      InetAddress sender = rx.getAddress();
      if (rx.getPort() != PORT
          || (manual != null && !manual.equals(sender))
          || (peer != null && !peer.equals(sender))) continue;
      if (automatic && peer == null) {
        if (!route.contains(sender)) continue;
        if (rx.getLength() == UsbPairing.SIZE && in.getInt(0) == UsbPairing.OFFER) {
          now = System.nanoTime();
          if (now < nextOffer) continue;
          nextOffer = now + 50 * MS;
          try {
            pending = new UsbPairing(data);
          } catch (GeneralSecurityException | IllegalArgumentException ex) {
            continue;
          }
          candidate = sender;
          codec = pending.codec;
          udp.send(new DatagramPacket(pending.response, pending.response.length, sender, PORT));
          continue;
        }
        // Do not send controls until the PC proves it holds this session key.
        if (pending == null || !sender.equals(candidate) || pending.id != in.getLong(4)) continue;
      }
      if (rx.getLength() != 40 || codec == null || !codec.verify(data)) continue;
      long id = in.getLong(4);
      now = System.nanoTime();
      if (data[3] == 'B' && id != 0 && (peer == null || (!automatic && id != session))) {
        peer = rx.getAddress();
        session = id;
        gotFeedback = false;
        lastSeen = now;
        next = 0;
        state = State.OFF;
      } else if (data[3] == 'F' && peer != null && id == session) {
        int seq = in.getInt(12), echo = in.getInt(16), lag = counter - echo;
        if ((automatic && (data[22] & 2) == 0)
            || (gotFeedback && seq - latest <= 0)
            || lag < 0
            || lag >= 20
            || data[21] < 0
            || data[21] >= SOURCES.length) continue;
        long elapsed = now - sent[echo & 63];
        if (elapsed < 0 || elapsed > 180 * MS) continue;
        lastSeen = now;
        latest = seq;
        gotFeedback = true;
        state =
            new State(
                now,
                data[20] & 255,
                data[21],
                data[22],
                (int) (elapsed / MS),
                peer.getHostAddress());
        if (!receivedReply) receivedReply = true;
      }
    }
  }

  @Override
  public void close() {
    closing = true;
    controls = 0;
    DatagramSocket udp = socket;
    if (udp != null) udp.close();
    state = State.OFF;
  }
}
