package dev.apexrelay;

import java.io.PrintWriter;
import java.util.Random;

/** Fixed inputs to the unmodified steering equations. No Android clock or device access. */
public final class Dynamic {
  public static void main(String[] args) throws Exception {
    try (PrintWriter out = new PrintWriter("dynamic.csv")) {
      out.println("trace,rotation,fused,lock,dead,t_ms,action,roll_deg,pitch_deg,normalized,wire");
      for (int r : new int[] {1, 3}) {
        for (boolean fused : new boolean[] {true, false}) {
          for (String name :
              new String[] {
                "reversal",
                "correction",
                "deadzone",
                "wrap",
                "turns",
                "pitch",
                "noise",
                "levelNoise",
                "shortGap",
                "longGap",
                "lostTurn",
                "centre"
              }) {
            Drive d = new Drive();
            d.lock =
                name.equals("turns")
                    ? 1080
                    : name.equals("wrap") || name.equals("lostTurn") ? 540 : 170;
            d.deadZone = name.equals("deadzone") ? 2 : 0;
            d.gain = 100;
            int sign = r == 1 ? 1 : -1;
            Random rng = new Random(4181);
            for (int i = 0; i < (name.equals("turns") ? 1081 : 241); i++) {
              double roll = 0, pitch = 0;
              String action = "sample";
              switch (name) {
                case "reversal":
                  roll = 105 * Math.sin(i * Math.PI / 20);
                  break;
                case "correction":
                  roll = .35 * Math.sin(i * Math.PI / 26);
                  break;
                case "deadzone":
                  roll = 2.25 * Math.sin(i * Math.PI / 39);
                  break;
                case "wrap":
                  roll = 205 * Math.sin(i * Math.PI / 60);
                  break;
                case "turns":
                  roll = i <= 270 ? 4 * i : i <= 810 ? 2160 - 4 * i : 4 * i - 4320;
                  break;
                case "pitch":
                  roll = 6 * Math.sin(i * .09);
                  pitch = 45 - 45 * Math.cos(i * Math.PI / 120);
                  break;
                case "noise":
                case "levelNoise":
                  roll =
                      (name.equals("noise") ? 38 : 0)
                          + rng.nextGaussian() * .08
                          + .12 * Math.sin(i * 1.7);
                  pitch = 37 + rng.nextGaussian() * .22;
                  break;
                case "shortGap":
                case "longGap":
                  roll = i < 40 ? 45 : 0;
                  if (i >= 30 && i < (name.equals("shortGap") ? 40 : 130)) action = "missing";
                  break;
                case "lostTurn":
                  roll = i <= 70 ? i * 5 : 0;
                  if (i > 70 && i < 200) action = "missing";
                  break;
                case "centre":
                  roll = 7 + (i > 20 ? .25 * Math.sin(i * Math.PI / 25) : 0);
                  if (i == 20) action = "calibrate";
                  break;
                default:
                  throw new AssertionError(name);
              }
              double a = Math.toRadians(roll), p = Math.toRadians(pitch);
              if (!action.equals("missing"))
                d.gravity(
                    (float) (sign * Math.cos(a) * Math.cos(p)),
                    (float) (sign * Math.sin(a)),
                    (float) (Math.cos(a) * Math.sin(p)),
                    r,
                    (i + 1) * 10_000_000L,
                    fused);
              if (action.equals("calibrate")) d.center();
              out.printf(
                  "%s,%d,%b,%d,%d,%d,%s,%.7f,%.7f,%.9f,%d%n",
                  name,
                  90 * r,
                  fused,
                  d.lock,
                  d.deadZone,
                  10 * i,
                  action,
                  roll,
                  pitch,
                  d.steering,
                  (short) (d.pack() >> 48));
            }
          }
        }
      }
    }
    // Three distinct advancing samples at 100 Hz. Synthetic, not Xperia sensor measurements.
    try (PrintWriter out = new PrintWriter("noise.csv")) {
      out.println("lock_deg,noise_sigma_deg,within_20ms,within_200ms,within_1s,trials");
      for (int lock : new int[] {1, 2, 5, 10, 45, 170})
        for (double sigma : new double[] {.02, .08, .2}) {
          Random rng = new Random(410);
          int[] counts = new int[3];
          for (int j = 0; j < 1000; j++) {
            int consecutive = 0;
            for (int i = 0; i <= 100; i++) {
              double err = rng.nextGaussian() * sigma;
              consecutive = Math.abs(err) <= .02 * lock ? consecutive + 1 : 0;
              if (consecutive >= 3) {
                if (i <= 2) counts[0]++;
                if (i <= 20) counts[1]++;
                counts[2]++;
                break;
              }
            }
          }
          out.printf("%d,%.2f,%d,%d,%d,1000%n", lock, sigma, counts[0], counts[1], counts[2]);
        }
    }
  }
}
