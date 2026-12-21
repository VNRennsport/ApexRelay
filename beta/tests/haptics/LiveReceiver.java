package dev.apexrelay;

import java.io.PrintWriter;
import java.net.InetAddress;
import java.util.concurrent.locks.LockSupport;

// Trace after DatagramSocket.receive and immediately after Link.state publication.
// Preallocate so the measured thread never logs to disk during the run.
public class LiveReceiver {
  static long arrived;
  static long[] rx = new long[512], published = new long[512];
  static int[] seqs = new int[512],
      strengths = new int[512],
      sources = new int[512],
      lags = new int[512];
  static volatile int n;

  static void accepted(int seq, Link.State s) {
    long end = System.nanoTime();
    rx[n] = arrived;
    published[n] = end;
    seqs[n] = seq;
    strengths[n] = s.strength;
    sources[n] = s.source;
    lags[n] = s.latency;
    n++;
  }

  public static void main(String[] args) throws Exception {
    UsbTether.Route route = new UsbTether.Route(InetAddress.getByName("127.0.0.2"), 8);
    Link link = new Link("", null, null, () -> route);
    Thread t = new Thread(link);
    long base = System.nanoTime();
    /*INIT*/
    t.start();
    try {
      while (n < 200 && System.nanoTime() - base < 8_000_000_000L) {
        long now = System.nanoTime();
        /*PUBLISH*/
        LockSupport.parkNanos(5_000_000L);
      }
    } finally {
      link.close();
      t.join(1500);
    }
    try (PrintWriter log = new PrintWriter(args[0])) {
      log.println("seq,strength,source,rx_ns,publish_ns,processing_ns,echo_lag_ms");
      for (int i = 0; i < n; i++)
        log.println(
            seqs[i]
                + ","
                + strengths[i]
                + ","
                + sources[i]
                + ","
                + (rx[i] - rx[0])
                + ","
                + (published[i] - rx[0])
                + ","
                + (published[i] - rx[i])
                + ","
                + lags[i]);
    }
    if (t.isAlive() || n != 200) throw new AssertionError(n + " accepted " + link.error);
  }
}
