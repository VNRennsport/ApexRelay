package dev.apexrelay;

import java.net.InetAddress;

public class Phone {
  public static void main(String[] args) throws Exception {
    if (args.length > 0 && args[0].equals("replug")) {
      replug();
      return;
    }
    boolean usb = args.length > 0 && args[0].equals("usb");
    InetAddress phone = InetAddress.getByName("127.0.0.2");
    Link link =
        usb
            ? new Link("", null, null, () -> new UsbTether.Route(phone, 8))
            : new Link(
                "654321",
                args.length == 0 ? null : InetAddress.getByName("127.0.0.1"),
                InetAddress.getByName("127.0.0.2"));
    Drive d = new Drive();
    d.steering = -.5f;
    d.gas = 1;
    d.brake = .25f;
    d.buttons = 9;
    link.publish(d.pack());
    Thread t = new Thread(link);
    t.setDaemon(true);
    t.start();
    int frames = 0;
    long last = 0;
    long end = System.nanoTime() + 3_000_000_000L;
    while (System.nanoTime() < end && frames < 6) {
      link.publish(d.pack());
      Link.State st = link.state;
      if (st.live() && st.at != last && st.source == 1 && st.strength > 0 && st.usb()) {
        last = st.at;
        frames++;
      }
      Thread.sleep(3);
    }
    link.close();
    t.join(1000);
    if (frames < 6 || t.isAlive())
      throw new AssertionError("feedback frames " + frames + " / " + link.error);
    System.out.println("Real Java client verified six feedback messages");
  }

  private static void replug() throws Exception {
    java.util.concurrent.atomic.AtomicReference<UsbTether.Route> tether =
        new java.util.concurrent.atomic.AtomicReference<>();
    Link link = new Link("", null, null, tether::get);
    Thread thread = new Thread(link);
    thread.setDaemon(true);
    thread.start();
    Drive drive = new Drive();
    drive.gas = 1;
    try {
      for (int host : new int[] {1, 3}) {
        Thread.sleep(500);
        if (link.state.live()) throw new AssertionError("phantom connection");
        tether.set(new UsbTether.Route(InetAddress.getByName("127.0.0." + (host + 1)), 8));
        long until = System.nanoTime() + 5_000_000_000L;
        while (true) {
          link.publish(drive.pack());
          Link.State s = link.state;
          if (s.live() && s.usb() && s.ip.equals("127.0.0." + host) && s.strength > 0) break;
          if (System.nanoTime() > until)
            throw new AssertionError("PC " + host + " missing " + link.error);
          Thread.sleep(5);
        }
        if (host == 1) {
          while (link.state.live() && System.nanoTime() < until) Thread.sleep(10);
          if (link.state.live()) throw new AssertionError("did not detect loss");
          tether.set(null);
        }
      }
    } finally {
      link.close();
      thread.join(1000);
      if (thread.isAlive()) throw new AssertionError("thread still running");
    }
  }
}
