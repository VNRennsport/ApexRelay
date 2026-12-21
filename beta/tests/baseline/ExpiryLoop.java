package dev.apexrelay;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;

/** Local AR1 receiver. Keep replying to the real Link and refreshing UI only, then vice versa. */
public final class ExpiryLoop {
  public static void main(String[] args) throws Exception {
    run(true);
    run(false);
  }

  private static void run(boolean freezeMotion) throws Exception {
    final String code = "123456";
    final long session = 73, controls = 0x402080008000000fL;
    InetAddress pc = InetAddress.getByName("127.0.0.1");
    InetAddress phone = InetAddress.getByName("127.0.0.2");
    Link.Codec codec = new Link.Codec(code);
    ByteBuffer bytes = ByteBuffer.allocate(40);
    try (DatagramSocket server = new DatagramSocket(Link.PORT, pc)) {
      server.setSoTimeout(1500);
      Link link = new Link(code, pc, phone);
      Thread io = new Thread(link);
      io.start();
      try {
        DatagramPacket p = new DatagramPacket(bytes.array(), 40);
        server.receive(p);
        if (!codec.verify(p.getData()) || bytes.get(3) != 'H') throw new AssertionError("hello");
        long start = System.nanoTime(), expiry = start + Link.EXPIRY;
        Link.Output stream = new Link.Output(start);
        if (!stream.offer(controls, start, expiry, expiry))
          throw new AssertionError("initial state");
        link.attach(stream);
        codec.write(bytes, 'B', session, 0, 0);
        server.send(p);
        int active = 0, neutral = 0;
        while (neutral < 12) {
          server.receive(p);
          long now = System.nanoTime();
          if (p.getLength() != 40
              || !codec.verify(p.getData())
              || bytes.get(3) != 'I'
              || bytes.getLong(4) != session
              || now - start > 1500 * Link.MS) throw new AssertionError("frame");
          long bits = bytes.getLong(16);
          if (bits == 0) {
            if (now < expiry || active == 0) throw new AssertionError("early neutral or no input");
            neutral++;
          } else {
            if (neutral != 0 || bits != controls)
              throw new AssertionError("revived or torn command");
            active++;
          }
          long fresh = now + Link.EXPIRY;
          boolean accepted =
              stream.offer(
                  controls, now, freezeMotion ? fresh : expiry, freezeMotion ? expiry : fresh);
          if (now >= expiry && accepted) throw new AssertionError("expired stream renewed");
          codec.write(
              bytes, 'F', session, active + neutral, ((long) bytes.getInt(12) << 32) | 0x64010000L);
          server.send(p);
        }
        if (!link.state.live() || stream.active(System.nanoTime()))
          throw new AssertionError("health");
        System.out.println(
            (freezeMotion ? "Motion" : "UI")
                + " expired, verified "
                + active
                + " active then "
                + neutral
                + " neutral authenticated AR1 frames with feedback live.");
      } finally {
        link.close();
        io.join(1000);
        if (io.isAlive()) throw new AssertionError("shutdown");
      }
    }
  }
}
