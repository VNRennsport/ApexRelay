package dev.apexrelay;

import static org.junit.Assert.*;

import org.junit.Test;

public class SwipeTest {
  private final Drive d = new Drive();
  private final SwipeControls s = new SwipeControls(d);

  @Test
  public void bothWaysByDefault() {
    s.begin(1, true, 100, 30, 100);
    s.begin(5, false, 10, 30, 110);
    for (float y : new float[] {20, 40, 50, 10, 30}) {
      s.move(1, 100, y);
      s.move(5, 10, 60 - y);
      s.apply(150);
      assertEquals(Math.abs(y - 30) / 20, d.gas, .001f);
      assertEquals(d.gas, d.brake, 0);
    }
    s.end(1, 160);
    s.end(5, 160);
    s.apply(161);
    assertEquals(0L, d.pack());
  }

  @Test
  public void separateRestrictionsAndFingerOwnership() {
    d.gasDirection = Drive.DOWN;
    d.brakeDirection = Drive.UP;
    s.begin(1, true, 90, 15, 1);
    s.begin(0, false, 30, 40, 1);
    s.move(1, 90, 5);
    s.move(0, 30, 50);
    s.apply(3);
    assertEquals(0, d.pack());
    s.move(1, 5, 25);
    s.move(0, 100, 20);
    s.apply(5);
    assertEquals(.5f, d.gas, 0);
    assertEquals(1f, d.brake, 0);
    s.end(0, 6);
    s.apply(6);
    assertEquals(.5f, d.gas, 0);
    assertEquals(0, d.brake, 0);
    s.cancel();
    assertEquals(0, d.pack());
    d.gasDirection = Drive.UP;
    d.brakeDirection = Drive.DOWN;
    s.begin(1, true, 90, 15, 8);
    s.begin(0, false, 30, 40, 8);
    s.move(1, 90, 5);
    s.move(0, 30, 50);
    s.apply(10);
    assertEquals(.5f, d.gas, 0);
    assertEquals(.5f, d.brake, 0);
  }

  @Test
  public void tapTravelTimeAndPulses() {
    s.begin(9, true, 15, 15, 100);
    s.move(9, 15, 15.49f);
    s.end(9, 350);
    s.apply(355);
    assertEquals(2, d.buttons);
    s.apply(440);
    assertEquals(0, d.buttons);
    s.begin(3, false, 20, 20, 600);
    s.end(3, 851);
    s.apply(856);
    assertEquals(0, d.buttons);
    s.begin(3, false, 20, 20, 900);
    s.move(3, 20, 20.51f);
    s.move(3, 20, 20);
    s.end(3, 950);
    s.apply(955);
    assertEquals(0, d.buttons);
    d.tapTenths = 12;
    d.tapMs = 450;
    s.begin(3, false, 20, 20, 1000);
    s.move(3, 20, 21);
    s.end(3, 1400);
    s.apply(1410);
    assertEquals(1, d.buttons);
    s.cancel();
    assertEquals(0, d.buttons);
  }

  @Test
  public void tapWhileUsingSamePedal() {
    d.travel = 30;
    s.begin(4, true, 50, 20, 10);
    s.move(4, 50, 35);
    s.begin(7, true, 60, 20, 20);
    s.end(7, 65);
    s.apply(66);
    assertEquals(.5, d.gas, 0);
    assertEquals(2, d.buttons);
    s.end(4, 80);
    s.apply(200);
    assertEquals(0, d.pack());
  }

  @Test
  public void touchSteerAndDisabledShifts() {
    d.touch = true;
    d.tapShifts = false;
    s.begin(4, true, 80, 20, 10);
    s.move(4, 65, 21);
    s.apply(14);
    assertEquals(-.6f, d.steering, .001);
    assertEquals(0, d.gas, 0);
    s.begin(2, false, 30, 20, 16);
    s.end(2, 50);
    s.apply(51);
    assertEquals(0, d.buttons);
    s.end(4, 60);
    s.apply(60);
    assertEquals(0, d.pack());
  }
}
