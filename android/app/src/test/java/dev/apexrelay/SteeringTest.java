package dev.apexrelay;

import static java.lang.Math.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class SteeringTest {
  private long t;
  private final Drive d = new Drive();

  void turn(double roll, double pitch) {
    double r = toRadians(roll), p = toRadians(pitch);
    d.gravity(
        (float) -sin(r),
        (float) (cos(r) * cos(p)),
        (float) (cos(r) * sin(p)),
        0,
        t += 10000000L,
        true);
  }

  @Test
  public void rightEdgeDownIsPositiveInBothLandscapeOrientations() {
    d.lock = 90;
    d.deadZone = 0;
    for (int rot = 1; rot <= 3; rot += 2) {
      int sign = rot == 1 ? 1 : -1;
      for (int pitch = 0; pitch <= 90; pitch += 15) {
        d.reset();
        float x = (float) Math.cos(toRadians(pitch)) * sign;
        float z = (float) Math.sin(toRadians(pitch));
        d.gravity(x, 0, z, rot, t += 10_000_000, true);
        assertEquals(0, d.steering, 1e-4);
        for (float amount : new float[] {.5f, 0, -.5f, 0}) {
          float scale = (float) Math.sqrt(1 - amount * amount);
          for (int i = 0; i < 15; i++)
            d.gravity(x * scale, amount * sign, z * scale, rot, t += 10_000_000, true);
          assertEquals(Math.signum(amount) / 3f, d.steering, 1e-4);
        }
      }
    }
  }

  @Test
  public void lockSequence() {
    for (int i = 1; i <= 180; i++) assertEquals(i, Drive.degreesAt(i - 1));
    int i = 179;
    for (int value : new int[] {180, 270, 360, 540, 720, 900, 1080}) {
      assertEquals(value, Drive.degreesAt(i));
      assertEquals(i++, Drive.stepFor(value));
    }
    assertEquals(185, Drive.LAST_STEP);
  }

  @Test
  public void oneDegreeAndNoSingularity() {
    d.lock = 1;
    d.deadZone = 10;
    turn(0, 0);
    for (int i = 0; i < 10; i++) turn(.5, 0);
    assertEquals(.5, d.steering, .002);
    for (int i = 0; i < 10; i++) turn(-1.1, 0);
    assertEquals(-1, d.steering, 0);
  }

  @Test
  public void multiTurnBothWays() {
    d.lock = 1080;
    d.deadZone = 0;
    turn(0, 0);
    for (int i = 1; i <= 1080; i++) {
      turn(i, 0);
      assertEquals(i / 1080f, d.steering, .001f);
    }
    for (int i = 1079; i >= -1080; i--) {
      turn(i, 0);
      assertEquals(i / 1080f, d.steering, .001f);
    }
    for (int i = 0; i < 12; i++) turn(-1080, 0);
    assertEquals(-1, d.steering, 0);
  }

  @Test
  public void automaticAndManualPosture() {
    d.lock = 90;
    d.deadZone = 0;
    for (int mode : new int[] {Drive.AUTO, Drive.UPRIGHT, Drive.FACE_UP}) {
      d.posture = mode;
      for (double pitch : new double[] {0, 40, 90}) {
        if (mode == Drive.UPRIGHT && pitch != 0 || mode == Drive.FACE_UP && pitch != 90) continue;
        d.reset();
        turn(0, pitch);
        for (int i = 0; i < 50; i++) turn(18, pitch);
        assertEquals(.2, d.steering, .001);
        for (int i = 0; i < 30; i++) turn(0, pitch);
        assertEquals(0, d.steering, .001);
      }
    }
  }

  @Test
  public void holdIsNotLearnedAsCentre() {
    d.lock = 180;
    d.deadZone = 0;
    for (int i = 0; i < 300; i++) turn(12, 65);
    assertEquals(12 / 180f, d.steering, .001);
    for (int i = 0; i < 150; i++) turn(0, 0);
    for (int i = 0; i < 80; i++) turn(50, 0);
    assertEquals(50 / 180f, d.steering, .001);
  }

  @Test
  public void rawGyroIntegrationAndGap() {
    GravityFilter g = new GravityFilter();
    assertFalse(g.gyro(0, 0, 2, 1));
    assertTrue(g.accel(0, 9.81f, 0, 2));
    for (int n = 1; n <= 100; n++) g.gyro(0, 0, (float) -PI / 2, 1L + n * 10000000L);
    assertEquals(-1, g.x, 1e-4);
    assertEquals(0, g.y, 1e-4);
    assertFalse(g.accel(20, 0, 0, 1_005_000_000));
    assertFalse(g.gyro(0, 0, 2, 2_000_000_000));
    assertEquals(-1, g.x, 1e-4);
    g.reset();
    assertFalse(g.initialized);
  }
}
