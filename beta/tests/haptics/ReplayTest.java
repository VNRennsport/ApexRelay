package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.*;
import android.hardware.*;
import android.os.Vibrator;
import android.view.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReplayTest {
  static final int END = 7_000_000;
  static final String[] NAMES = {"corner", "straight", "low", "kerbs", "bumps", "bounce", "zero"};

  static int level(int n) {
    int j = n % 50;
    switch (n / 50) {
      case 0:
        return 145;
      case 1:
        return new int[] {17, 24, 31, 19, 26, 32, 18, 39, 24, 21}[j % 10];
      case 2:
        return new int[] {0, 4, 8, 9, 10, 18, 21, 20, 9, 8, 9, 25, 13, 12, 10, 15, 18, 22, 25, 26}
            [j % 20];
      case 3:
        return j % 10 == 3 ? 245 : j % 10 == 4 ? 107 : 36;
      case 4:
        return j % 6 == 2 ? 180 : j % 6 == 3 ? 87 : 45;
      case 5:
        return j % 2 == 0 ? 201 : 41;
      default:
        return j < 10 ? 133 : j < 20 ? 0 : j < 26 ? 46 : j < 30 ? 8 : j < 39 ? 98 : 0;
    }
  }

  static String scene(long t) {
    return NAMES[(int) t / 1_000_000];
  }

  static final File OUT = new File("build/effects");

  static PrintWriter csv(String name, String header) throws Exception {
    OUT.mkdirs();
    PrintWriter out = new PrintWriter(new File(OUT, name + ".csv"));
    out.println(header);
    return out;
  }

  static final class Packet {
    final int scheduled, arrival, seq, echo, level;
    final String kind;
    Link.State accepted;

    Packet(int send, int at, int seq, int echo, int value, String kind) {
      scheduled = send;
      arrival = at;
      this.seq = seq;
      this.echo = echo;
      level = value;
      this.kind = kind;
    }
  }

  static final class Done extends IOException {}

  // Only the datagram transport and time are scripted. The real Link verifies,
  // filters, publishes and overwrites state. A separate live test uses automatic USB.
  static final class SocketFeed extends DatagramSocket {
    final InetAddress ip = InetAddress.getByName("127.0.0.1");
    final Link owner = new Link("123456", ip, null);
    final Link.Codec tx = new Link.Codec("123456");
    final ArrayList<Packet> packets = new ArrayList<>();
    final List<Packet> accepted = new ArrayList<>();
    int timeout, idx = -1, sent;
    Packet last;
    Link.State prior;

    SocketFeed(boolean irregular) throws Exception {
      super((SocketAddress) null);
      int prev = -1;
      for (int n = 0; n < 350; n++) {
        int send = 2000 + n * 20000;
        int at =
            send
                + (irregular
                    ? new int[] {400, 1300, 5300, 200, 850, 11800, 3600, 220, 6200, 800}[n % 10]
                    : 0);
        if (irregular && n == 157) at = send + 19900;
        String type = "good";
        if (irregular) {
          if (n == 25) type = "bad_mac";
          if (n == 26) type = "duplicate";
          if (n == 27) type = "older";
          if (n == 28) type = "future_echo";
          if (n == 29) type = "old_echo";
          if (n == 30) type = "wrong_session";
          if (n >= 80 && n < 91) continue;
        }
        assertTrue(at > prev);
        prev = at;
        packets.add(new Packet(send, at, n + 1, -1, level(n), type));
      }
    }

    @Override
    public void send(DatagramPacket p) {
      if (p.getData()[3] == 'I') sent = ByteBuffer.wrap(p.getData()).getInt(12);
    }

    @Override
    public void setSoTimeout(int ms) {
      timeout = ms;
    }

    @Override
    public void receive(DatagramPacket p) throws IOException {
      if (last != null) {
        boolean ok = owner.state != prior && owner.state.at == Probe.ns();
        if (last.kind.equals("good") != ok)
          throw new AssertionError(last.kind + " seq=" + last.seq);
        if (ok) {
          last.accepted = owner.state;
          accepted.add(last);
          assertEquals(last.level, owner.state.strength);
        }
        last = null;
      }
      if (idx >= packets.size()) throw new Done();
      long next = idx == -1 ? 0 : packets.get(idx).arrival;
      if (next > Probe.us + timeout * 1000L) {
        Probe.us += timeout * 1000L;
        throw new SocketTimeoutException();
      }
      Probe.us = next;
      ByteBuffer data = ByteBuffer.allocate(40);
      try {
        if (idx < 0) tx.write(data, 'B', 42, 0, 0);
        else {
          Packet in = packets.get(idx);
          prior = owner.state;
          String k = in.kind;
          int seq = k.equals("duplicate") ? 24 : k.equals("older") ? 23 : in.seq;
          int echo = k.equals("future_echo") ? sent + 1 : k.equals("old_echo") ? sent - 21 : sent;
          last = new Packet(in.scheduled, in.arrival, seq, echo, in.level, k);
          packets.set(idx, last);
          tx.write(
              data,
              'F',
              k.equals("wrong_session") ? 43 : 42,
              seq,
              ((long) echo << 32) | ((long) in.level << 24) | 0x10300);
          if (k.equals("bad_mac")) data.put(39, (byte) (data.get(39) ^ 1));
        }
      } catch (Exception e) {
        throw new IOException(e);
      }
      System.arraycopy(data.array(), 0, p.getData(), 0, 40);
      p.setLength(40);
      p.setAddress(ip);
      p.setPort(Link.PORT);
      idx++;
    }

    void run() throws Exception {
      Probe.us = 0;
      Method loop =
          Link.class.getDeclaredMethod("loop", DatagramSocket.class, UsbTether.Route.class);
      loop.setAccessible(true);
      try {
        loop.invoke(owner, this, null);
        fail();
      } catch (InvocationTargetException e) {
        if (!(e.getCause() instanceof Done)) throw e;
      } finally {
        owner.close();
      }
    }
  }

  Sensor game;
  MainActivity a;
  ActivityController<MainActivity> controller;
  PrintWriter frames, stats;
  List<Packet> regular, jitter;
  static Method pulse;

  static boolean armed(MainActivity a) {
    return /*ARMED*/ true;
  }

  static String warning(MainActivity a) {
    return /*WARN*/ "none";
  }

  private void tilt(double degrees) {
    SensorEvent e = ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR);
    e.sensor = game;
    e.timestamp = Probe.ns();
    e.values[0] = (float) (Math.sin(Math.toRadians(degrees)) / Math.sqrt(2));
    e.values[1] = (float) (-Math.cos(Math.toRadians(degrees)) / Math.sqrt(2));
    e.values[3] = (float) Math.sqrt(.5);
    a.motion.onSensorChanged(e);
  }

  private void trial(String mode, boolean power, int hz, int offset) throws Exception {
    String key = mode + "_" + hz + "_" + offset + "_" + (power ? "amplitude" : "fixed");
    boolean fault =
        mode.equals("blind")
            || mode.equals("motionGap")
            || mode.equals("focus")
            || mode.equals("stall")
            || mode.equals("startup");
    boolean badNet = mode.equals("network");
    List<Packet> data = badNet ? jitter : regular;
    shadowOf(a.getSystemService(Vibrator.class)).setHasAmplitudeControl(power);
    a.motor = new Haptics(a);
    assertEquals(power, a.motor.amplitude);
    assertTrue(a.motor.available);
    a.link = new Link("123456", null, null);
    a.drive.full = true;
    a.drive.gyro = true;
    a.drive.touch = false;
    a.drive.gain = 100;
    a.drive.deadZone = 0;
    a.drive.lock = 170;
    Probe.reset(key);
    a.play();
    View page = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
    page.measure(
        View.MeasureSpec.makeMeasureSpec(400, 1073741824),
        View.MeasureSpec.makeMeasureSpec(180, 1073741824));
    page.layout(0, 0, 400, 180);
    Canvas c = new Canvas(Bitmap.createBitmap(400, 180, Bitmap.Config.ARGB_8888));
    int f = 0,
        sensor = 0,
        heartbeat = 60000,
        packet = 0,
        seq = 0,
        samples = 0,
        observed = 0,
        suppressedByGate = 0;
    int lastAt = -1, prevFrame = -1;
    boolean away = false;
    while (true) {
      int frame = (int) Math.round(f * 1e6 / hz) + offset;
      if (mode.equals("jank") && f % 37 == 9) frame += 6000;
      if (mode.equals("jank") && f % 73 == 29) {
        f++;
        continue;
      }
      int arrival = packet < data.size() ? data.get(packet).arrival : END;
      int us = Math.min(Math.min(sensor, heartbeat), Math.min(arrival, frame));
      if (us >= END) break;
      Probe.us = us;
      boolean blocked =
          mode.equals("stall") && us >= 300000 && us < 520000;
      if (arrival == us) {
        Packet in = data.get(packet++);
        a.link.state = in.accepted;
        seq = in.seq;
        lastAt = in.arrival;
      }
      if (mode.equals("focus") && us == 300000 && !away) {
        Probe.stage = "blur";
        controller.windowFocusChanged(false);
        away = true;
      }
      if (away && us >= 420000) {
        Probe.stage = "focus";
        controller.windowFocusChanged(true);
        away = false;
      }
      if (sensor == us) {
        sensor += 10000;
        if (!blocked
            && !away
            && !(mode.equals("short") && us >= 300000 && us < 420000)
            && !((mode.equals("motionGap") || mode.equals("blind")) && us >= 300000 && us < 520000)
            && !(mode.equals("startup") && us < 80000)) {
          Probe.stage = "sensor";
          tilt(fault && us >= 400000 && us < 650000 ? 0 : 18 * Math.sin(us / 1000000.));
          samples++;
        }
      }
      if (heartbeat == us) {
        heartbeat = blocked ? 520000 : heartbeat + 60000;
        if (pulse != null && !blocked && !away) {
          Probe.stage = "heartbeat";
          pulse.invoke(a.motion);
        }
      }
      if (frame == us) {
        f++;
        if (blocked || (mode.equals("blind") && us >= 400000 && us < 560000)) continue;
        Probe.stage = "frame";
        Probe.begin();
        page.draw(c);
        boolean on = armed(a), live = a.link.state.live();
        if (!fault) assertTrue("disarmed " + key + " " + us, on);
        int raw = a.link.state.strength;
        if (Probe.input >= 0) {
          assertEquals(on && live ? raw : 0, Probe.input);
          if (live && raw > 0 && Probe.input == 0) suppressedByGate++;
          if (Probe.result.equals("emit")) {
            assertEquals(power ? Probe.scaled : -1, Probe.amp);
            assertEquals(power ? 72 : 10 + Probe.scaled * 50 / 255, Probe.duration);
          }
        }
        if (mode.equals("blind") && pulse != null) assertEquals("null", warning(a));
        observed++;
        frames.println(
            key
                + ","
                + scene(us)
                + ","
                + us
                + ","
                + (prevFrame < 0 ? -1 : us - prevFrame)
                + ","
                + seq
                + ","
                + lastAt
                + ","
                + raw
                + ","
                + live
                + ","
                + a.hasWindowFocus()
                + ","
                + on
                + ","
                + warning(a)
                + ","
                + Probe.input
                + ","
                + Probe.scaled
                + ","
                + Probe.result
                + ","
                + Probe.amp
                + ","
                + Probe.duration
                + ","
                + Probe.interval
                + ","
                + Probe.prev
                + ","
                + Probe.next
                + ","
                + Probe.until
                + ","
                + Probe.arms
                + ","
                + Probe.inhibits);
        prevFrame = us;
      }
    }
    stats.println(
        key
            + ","
            + samples
            + ","
            + observed
            + ","
            + Probe.calls
            + ","
            + Probe.emits
            + ","
            + Probe.stops
            + ","
            + Probe.cancels
            + ","
            + Probe.arms
            + ","
            + Probe.inhibits
            + ","
            + Probe.clears
            + ","
            + Probe.pulses
            + ","
            + suppressedByGate);
    assertTrue(Probe.emits > 5);
    if (!fault) {
      assertEquals(0, Probe.inhibits);
      assertEquals(0, suppressedByGate);
      assertEquals(observed, Probe.calls);
    }
    if (mode.equals("blind") && pulse != null) {
      assertEquals(1, Probe.inhibits);
      assertEquals(2, Probe.arms);
      assertEquals(0, suppressedByGate);
    }
    Probe.stage = "end";
    a.link.close();
    a.home();
  }

  @Test
  public void replay() throws Exception {
    try {
      pulse = MotionSource.class.getDeclaredMethod("heartbeat");
      pulse.setAccessible(true);
    } catch (NoSuchMethodException ignored) {
      pulse = null;
    }
    try (PrintWriter packets =
        csv(
            "packets",
            "profile,scene,send_us,arrival_us,seq,echo,strength,kind,accepted,state_at_us")) {
      for (boolean irregular : new boolean[] {false, true})
        try (SocketFeed feed = new SocketFeed(irregular)) {
          feed.run();
          for (Packet p : feed.packets)
            packets.println(
                (irregular ? "network" : "regular")
                    + ","
                    + scene(p.scheduled)
                    + ","
                    + p.scheduled
                    + ","
                    + p.arrival
                    + ","
                    + p.seq
                    + ","
                    + p.echo
                    + ","
                    + p.level
                    + ","
                    + p.kind
                    + ","
                    + (p.accepted != null)
                    + ","
                    + (p.accepted == null ? -1 : p.accepted.at / 1000 - 10_000_000));
          if (irregular) jitter = feed.accepted;
          else regular = feed.accepted;
        }
    }
    assertEquals(350, regular.size());
    assertEquals(333, jitter.size());
    ShadowSensorManager mgr =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager.class));
    mgr.addSensor(game = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR));
    controller = Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true);
    a = controller.get();
    if (a.link != null) a.link.close();
    shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(Surface.ROTATION_90);
    frames =
        csv(
            "frames",
            "run,scene,t_us,interval_us,seq,packet_us,raw,live,focus,eligible,warning,apply,scaled,result,amplitude,duration_ms,emit_interval_us,previous,next_in_ms,until_in_ms,arms,inhibits");
    Probe.api = csv("api", "run,t_us,stage,event,value,duration_ms");
    stats =
        csv(
            "trials",
            "run,samples,frames,applies,emits,stops,cancels,arms,inhibits,clears,heartbeats,gate_zero");
    try {
      for (boolean power : new boolean[] {true, false}) {
        for (int hz : new int[] {60, 90, 120}) trial("match", power, hz, 0);
        for (int shift : new int[] {250, 500, 1000, 1950, 2000, 2050, 4000, 8000, 12000, 16000})
          trial("shift", power, 60, shift);
        for (String mode :
            new String[] {
              "jank", "network", "short", "startup", "focus", "motionGap", "stall", "blind"
            }) trial(mode, power, 60, 0);
      }
    } finally {
      frames.close();
      Probe.api.close();
      stats.close();
    }
  }
}
