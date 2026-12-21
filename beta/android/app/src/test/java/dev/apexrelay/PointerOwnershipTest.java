package dev.apexrelay;

import static org.junit.Assert.*;

import org.junit.Test;

public class PointerOwnershipTest {
  @Test
  public void r2EitherIdSideAndLiftOrder() {
    for (int w : new int[] {0, 31})
      for (boolean right : new boolean[] {false, true})
        for (boolean wheelFirst : new boolean[] {false, true}) {
          int p = 31 - w;
          Drive d = new Drive();
          d.touch = true;
          SwipeControls s = new SwipeControls(d);
          s.begin(w, !right, 50, 20, 0);
          s.move(w, 65, 20);
          s.begin(p, right, 50, 20, 1);
          s.move(p, 51, 20.1f);
          s.apply(3);
          assertEquals(.6, d.steering, .0001);
          assertEquals(0, d.gas + d.brake, 0);
          s.move(p, 50, 40);
          s.apply(4);
          assertEquals(.6, d.steering, .0001);
          assertEquals(1, right ? d.gas : d.brake, 0);
          s.move(p, right ? 0 : 100, 10);
          s.end(wheelFirst ? w : p, 5);
          s.apply(6);
          assertEquals(wheelFirst ? 0 : .6, d.steering, .0001);
          assertEquals(wheelFirst ? .5 : 0, right ? d.gas : d.brake, 0);
          s.end(wheelFirst ? p : w, 7);
          s.apply(8);
          assertEquals(0, d.pack());
        }
  }

  @Test
  public void heldFingersNeverInheritWheel() {
    for (boolean before : new boolean[] {true, false}) {
      Drive d = new Drive();
      d.touch = true;
      d.invert = true;
      d.travel = 12;
      d.gasDirection = Drive.UP;
      d.brakeDirection = Drive.DOWN;
      SwipeControls s = new SwipeControls(d);
      if (before) s.begin(3, false, 4, 20, 0);
      s.begin(24, true, 70, 20, 1);
      s.move(24, 60, 20);
      if (!before) s.begin(3, false, 4, 20, 2);
      s.begin(12, true, 75, 20, 3);
      s.move(12, 76, 20);
      s.end(24, 5);
      s.move(3, 45, 20);
      s.move(12, 25, 20);
      s.apply(6);
      assertEquals(0, d.pack());
      s.move(3, 45, 32);
      s.move(12, 25, 14);
      s.begin(24, true, 40, 10, 7);
      s.move(24, 30, 10);
      s.apply(8);
      assertEquals(.4, d.steering, .001);
      assertEquals(1, d.brake, 0);
      assertEquals(.5, d.gas, 0);
      s.cancel();
      s.move(3, 4, 10);
      s.end(12, 9);
      s.apply(10);
      assertEquals(0, d.pack());
    }
  }

  @Test
  public void sameSidePedalsAndTapDuration() {
    Drive d = new Drive();
    d.touch = true;
    SwipeControls s = new SwipeControls(d);
    s.begin(1, false, 5, 10, 0);
    s.move(1, 20, 10);
    s.begin(11, true, 60, 20, 1);
    s.move(11, 61, 20);
    s.move(11, 10, 30);
    s.begin(8, true, 60, 10, 2);
    s.move(8, 61, 10);
    s.move(8, 50, 30);
    s.apply(2);
    assertEquals(1, d.gas, 0);
    s.end(8, 3);
    s.apply(3);
    assertEquals(.5, d.gas, 0);
    assertEquals(0, d.buttons);
    s.begin(8, false, 1, 1, 4);
    s.end(8, 10);
    s.apply(10);
    assertEquals(1, d.buttons);
    s.apply(99);
    assertEquals(1, d.buttons);
    s.apply(100);
    assertEquals(0, d.buttons);
    assertEquals(.6, d.steering, .001);
    s.cancel();
    assertEquals(0, d.pack());
  }
}
