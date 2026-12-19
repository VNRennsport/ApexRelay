package dev.apexrelay;

public final class ReuseProbe {
  public static void main(String[] args) {
    Drive d = new Drive();
    d.touch = true;
    SwipeControls s = new SwipeControls(d);
    s.begin(5, true, 50, 20, 1);
    s.move(5, 65, 20);
    s.apply(2);
    if (d.steering != .6f) throw new AssertionError("no initial owner");
    s.begin(5, true, 50, 20, 3);
    s.begin(2, false, 40, 20, 4);
    s.move(2, 30, 20);
    s.apply(5);
    System.out.println("Steering after duplicate begin and new horizontal contact: " + d.steering);
    if (d.steering != -.4f) throw new AssertionError("duplicate owner still pins wheel");
  }
}
