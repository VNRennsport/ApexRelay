package dev.apexrelay;

import java.io.*;

public class Traces {
  static long ns = 1_000_000_000L;

  static void feed(Drive d, int rot, double a, boolean f) {
    float c = (float) Math.cos(Math.toRadians(a)), s = (float) Math.sin(Math.toRadians(a));
    d.gravity(rot == 1 ? c : -c, rot == 1 ? s : -s, 0, rot, ns += 10000000L, f);
  }

  public static void main(String[] args) throws Exception {
    try (PrintWriter out = new PrintWriter("steering.csv")) {
      out.println("rotation_deg,lock_deg,dead_deg,target_deg,normalized,wire_int16");
      for (int i = 0; i <= Drive.LAST_STEP; i++)
        for (int rot : new int[] {1, 3})
          for (int sign : new int[] {-1, 1}) {
            Drive d = new Drive();
            d.lock = Drive.degreesAt(i);
            feed(d, rot, 0, true);
            for (double target : new double[] {sign * 45, sign * d.lock * 1.0}) {
              d.reset();
              feed(d, rot, 0, true);
              for (int j = 1; j < Math.abs(target); j++) feed(d, rot, sign * j, true);
              for (int j = 0; j < 20; j++) feed(d, rot, target, true);
              out.printf(
                  "%d,%d,%d,%.0f,%.9f,%d%n",
                  rot * 90,
                  d.lock,
                  d.effectiveDeadZone(),
                  target,
                  d.steering,
                  (short) (d.pack() >> 48));
            }
          }
    }
    for (boolean fused : new boolean[] {true, false}) {
      Drive d = new Drive();
      d.lock = 90;
      d.deadZone = 0;
      feed(d, 1, 0, fused);
      for (int t = 1; t <= 20; t++) {
        feed(d, 1, 45, fused);
        if (t <= 5 || t == 10 || t == 20)
          System.out.printf(
              "step %s %dms %.8f %d%n", fused, t * 10, d.steering, (short) (d.pack() >> 48));
      }
    }
  }
}
