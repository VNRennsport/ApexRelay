package dev.apexrelay;

import java.io.PrintWriter;

/** Measure prepared masks, without changing release timing or claiming driver visibility. */
public final class Gestures {
  public static void main(String[] args) throws Exception {
    try (PrintWriter out = new PrintWriter("gestures.csv")) {
      out.println("count,interval_ms,pattern,pedal,phase_ms,rises,first_delay_ms");
      for (int count = 2; count <= 5; count++)
        for (int gap : new int[] {60, 80, 90, 100, 140})
          for (String pattern : new String[] {"down", "up", "alternate"})
            for (boolean gas : new boolean[] {false, true})
              for (int phase = 0; phase < 10; phase++) {
                Drive d = new Drive();
                d.deadZone = 0;
                d.gain = 100;
                SwipeControls controls = new SwipeControls(d);
                controls.begin(0, gas, 10, 10, 0);
                controls.move(0, 10, 20);
                int prev = 0, edges = 0, first = -1;
                for (int t = 0; t < gap * (count - 1) + 140; t++) {
                  if (t / gap < count) {
                    if (t % gap == 0)
                      controls.begin(
                          2,
                          pattern.equals("up") || pattern.equals("alternate") && t / gap % 2 == 1,
                          10,
                          10,
                          t);
                    if (t % gap == 20) controls.end(2, t);
                  }
                  controls.apply(t);
                  if ((gas ? d.gas : d.brake) != .5f) throw new AssertionError("pedal lost");
                  if (t == 20 && d.buttons == 0) throw new AssertionError("first shift delayed");
                  if (t % 10 == phase) {
                    int rising = d.buttons & ~prev;
                    if (rising != 0 && first < 0) first = t - 20;
                    edges += Integer.bitCount(rising);
                    prev = d.buttons;
                  }
                }
                out.printf(
                    "%d,%d,%s,%s,%d,%d,%d%n",
                    count, gap, pattern, gas ? "gas" : "brake", phase, edges, first);
                controls.cancel();
                if (d.pack() != 0 || first != phase)
                  throw new AssertionError("cancel or first click");
              }
    }
  }
}
