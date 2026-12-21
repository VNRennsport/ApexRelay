package dev.apexrelay;

import static org.junit.Assert.*;

import java.nio.ByteBuffer;
import org.junit.Test;

public class DriveTest {
  long clock;

  private void tilt(Drive d, float x, float y, int rotation) {
    d.gravity(x, y, 0, rotation, clock += 10_000_000L, false);
  }

  @Test
  public void rollScreenRotationAndCenter() {
    Drive d = new Drive();
    d.lock = 60;
    tilt(d, 9.8f, 0, 1);
    for (int i = 0; i < 24; i++) tilt(d, 8.49f, 4.9f, 1);
    assertEquals(.483f, d.steering, .01);
    d.center();
    assertEquals(0L, d.pack());
    d.reset();
    tilt(d, -9.8f, 0, 3);
    for (int i = 0; i < 24; i++) tilt(d, -8.49f, -4.9f, 3);
    assertEquals(.483f, d.steering, .01);
    d.invert = true;
    tilt(d, -8.49f, -4.9f, 3);
    assertEquals(-.483f, d.steering, .01);
    assertEquals(2, Drive.wrap(-358), .001);
    d.reset();
    tilt(d, 0, 0, 1);
    assertEquals(0, d.steering, 0);
  }

  @Test
  public void fullLockAndDeadZone() {
    Drive d = new Drive();
    d.lock = 60;
    tilt(d, 0, 9.8f, 0);
    for (int i = 0; i < 25; i++) tilt(d, .1f, 9.8f, 0);
    assertEquals(0, d.steering, 0);
    for (int i = 0; i < 25; i++) tilt(d, 9.8f, 0, 0);
    assertEquals(-1, d.steering, 0);
    d.gas = 1;
    d.brake = .5f;
    d.buttons = 3;
    assertEquals(0x8001ffff80000003L, d.pack());
  }

  @Test
  public void pauseNeutral() {
    Link link = new Link("123456", null, null);
    link.publish(789);
    assertEquals(789, link.safeControls(System.nanoTime()));
    assertEquals(0, link.safeControls(System.nanoTime() + 181 * Link.MS));
  }

  @Test
  public void authentication() throws Exception {
    Link.Codec codec = new Link.Codec("452389");
    ByteBuffer buf = ByteBuffer.allocate(40);
    codec.write(buf, 'I', 7845, 1, 0xff00);
    assertTrue(codec.verify(buf.array()));
    assertFalse(new Link.Codec("452388").verify(buf.array()));
    buf.put(20, (byte) 0xff);
    assertFalse(codec.verify(buf.array()));
  }
}
