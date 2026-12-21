package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.SystemClock;
import android.os.Vibrator;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.ShadowVibrator;

/** No production hooks. The B0 command contract applies while steering is trustworthy. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HapticPathTest {
  private final MotionFaultTest rig = new MotionFaultTest();
  private MainActivity a;
  private ShadowVibrator motor;
  private long start;

  @Before
  public void setup() {
    rig.setup();
    a = rig.a;
    a.drive.deadZone = 0;
    a.drive.lock = 170;
    a.drive.gain = 100;
    motor = shadowOf(a.getSystemService(Vibrator.class));
  }

  @After
  public void close() {
    rig.stop();
  }

  private void play(boolean amplitude) {
    motor.setHasAmplitudeControl(amplitude);
    a.motor = new Haptics(a);
    assertEquals(amplitude, a.motor.amplitude);
    rig.play(true);
    start = SystemClock.elapsedRealtime();
  }

  private void at(int t) {
    long delta = start + t - SystemClock.elapsedRealtime();
    assertTrue(delta >= 0);
    if (delta != 0) ShadowSystemClock.advanceBy(delta, TimeUnit.MILLISECONDS);
    rig.tilt(17);
  }

  private void packet(int level) {
    a.link.state = new Link.State(System.nanoTime(), level, 1, 3, 2, "usb");
  }

  private void frame(int level) {
    packet(level);
    a.frame(rig.page);
  }

  private long value(String key) throws Exception {
    Field f = Haptics.class.getDeclaredField(key);
    f.setAccessible(true);
    return f.getLong(a.motor);
  }

  @Test
  public void amplitudeSpacingAndSuppressionEdges() throws Exception {
    play(true);
    at(0);
    frame(8);
    assertFalse(motor.isVibrating());
    at(10);
    frame(9);
    assertTrue(motor.isVibrating());
    assertEquals(start + 82, value("until"));
    at(31);
    frame(230);
    assertEquals(9, value("last"));
    at(32);
    frame(21);
    assertEquals(21, value("last"));
    at(54);
    frame(32);
    assertEquals(21, value("last"));
    at(78);
    frame(31);
    assertEquals(21, value("last"));
    at(79);
    frame(31);
    assertEquals(31, value("last"));
    at(80);
    frame(0);
    assertFalse(motor.isVibrating());
    assertEquals(0, value("next"));
    at(81);
    frame(255);
    assertEquals(255, value("last"));
  }

  @Test
  public void fixedPowerHasItsOwnDurationAndInterval() throws Exception {
    play(false);
    at(0);
    frame(102);
    assertEquals(start + 102, value("next"));
    assertTrue(motor.isVibrating());
    at(101);
    frame(255);
    assertEquals(102, value("last"));
    at(102);
    frame(255);
    assertEquals(start + 172, value("next"));
    assertEquals(255, value("last"));
    at(103);
    frame(8);
    assertFalse(motor.isVibrating());
  }

  @Test
  public void motionHeartbeatNeverReplacesHealthyRedrawOrEmits() throws Exception {
    play(true);
    at(0);
    frame(44);
    assertEquals(44, value("last"));
    packet(245);
    java.lang.reflect.Method pulse = MotionSource.class.getDeclaredMethod("heartbeat");
    pulse.setAccessible(true);
    for (int t = 10; t <= 600; t += 10) {
      at(t);
      if (t % 60 == 0) pulse.invoke(a.motion);
      assertTrue(a.motion.armed());
      assertEquals(start + 72, value("until"));
    }
    assertEquals(44, value("last"));
    // Latest-state sampling is shared with 0.4.0. The frame sees the replacement.
    frame(39);
    assertEquals(39, value("last"));
    assertEquals(start + 672, value("until"));
  }

  @Test
  public void freshFeedbackCannotOverrideDisarmAndNeutralRecovery() throws Exception {
    play(true);
    frame(160);
    assertEquals(0, value("last"));
    at(0);
    frame(160);
    assertEquals(160, value("last"));
    ShadowSystemClock.advanceBy(181, TimeUnit.MILLISECONDS);
    frame(155);
    assertFalse(a.motion.armed());
    assertEquals(0, value("last"));
    assertFalse(motor.isVibrating());
    for (int i = 0; i < 3; i++) {
      ShadowSystemClock.advanceBy(10, TimeUnit.MILLISECONDS);
      rig.tilt(0);
      frame(155);
      assertEquals(i == 2 ? 155 : 0, value("last"));
    }
    assertEquals(0, rig.output());
    a.link.state = new Link.State(System.nanoTime() - 200 * Link.MS, 155, 1, 3, 2, "usb");
    a.frame(rig.page);
    assertEquals(0, value("last"));
    assertFalse(motor.isVibrating());
  }
}
