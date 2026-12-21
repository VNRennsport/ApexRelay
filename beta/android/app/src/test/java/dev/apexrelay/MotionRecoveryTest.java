package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.os.SystemClock;
import android.os.Vibrator;
import android.view.MotionEvent;
import android.view.Surface;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSensorManager;
import org.robolectric.shadows.ShadowSystemClock;

@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {34, 35},
    qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MotionRecoveryTest {
  private final MotionFaultTest r = new MotionFaultTest();
  private MainActivity a;
  private long down;

  @Before
  public void setup() {
    r.setup();
    a = r.a;
  }

  @After
  public void stop() {
    r.stop();
  }

  private void finger(int action, int y) {
    long now = SystemClock.uptimeMillis();
    if (action == MotionEvent.ACTION_DOWN) down = now;
    send(action, y, down);
  }

  private void send(int action, int y, long since) {
    MotionEvent e = MotionEvent.obtain(since, SystemClock.uptimeMillis(), action, 700, y, 0);
    assertTrue(r.page.onTouchEvent(e));
    e.recycle();
  }

  private void samples(double angle, int n) {
    for (int i = 0; i < n; i++) {
      r.tick(10);
      r.tilt(angle);
    }
  }

  private void raw(Sensor sensor, float x, float y, float z) {
    SensorEvent e = ShadowSensorManager.createSensorEvent(3, sensor.getType());
    e.sensor = sensor;
    e.timestamp = SystemClock.elapsedRealtimeNanos();
    e.values[0] = x;
    e.values[1] = y;
    e.values[2] = z;
    a.motion.onSensorChanged(e);
  }

  @Test
  public void bothSurfacesWarnAndRecoverWithoutRevivingAContact() throws Exception {
    for (boolean full : new boolean[] {false, true}) {
      r.turn(full);
      finger(MotionEvent.ACTION_DOWN, 240);
      finger(MotionEvent.ACTION_MOVE, 160);
      assertTrue(a.drive.gas > 0);
      long old = down;
      r.tick(119);
      assertNull(a.motion.warning());
      r.tick(1);
      assertEquals(MotionSource.Warning.DELAY, a.motion.warning());
      r.tick(59);
      assertNotEquals(0, r.output());
      r.tick(1);
      assertEquals(MotionSource.Warning.RELEASE, a.motion.warning());
      assertEquals(0, r.output());
      samples(0, 5);
      assertFalse(a.motion.armed());
      finger(MotionEvent.ACTION_MOVE, 100);
      finger(MotionEvent.ACTION_UP, 100);
      assertEquals(0, a.drive.pack());
      assertEquals(MotionSource.Warning.ALIGN, a.motion.warning());
      Bitmap b = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888);
      r.page.draw(new Canvas(b));
      assertEquals(ConnectionWarning.RED, b.getPixel(400, full ? 200 : 210));
      File path = new File("build/screens");
      path.mkdirs();
      try (FileOutputStream out =
          new FileOutputStream(new File(path, full ? "motion-full.png" : "motion-dashboard.png"))) {
        assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, out));
      }
      samples(0, 2);
      assertFalse(a.motion.armed());
      samples(0, 1);
      assertTrue(a.motion.armed());
      assertNull(a.motion.warning());
      assertEquals(0, r.output());
      r.tick(10);
      send(MotionEvent.ACTION_DOWN, 240, old);
      send(MotionEvent.ACTION_MOVE, 160, old);
      send(MotionEvent.ACTION_UP, 160, old);
      assertEquals(0, r.output());
      finger(MotionEvent.ACTION_DOWN, 240);
      finger(MotionEvent.ACTION_MOVE, 160);
      assertNotEquals(0, r.output());
      finger(MotionEvent.ACTION_CANCEL, 160);
      assertEquals(0, r.output());
      a.home();
    }
  }

  @Test
  public void manualCentreSurvivesSilenceAndBadRecoverySamples() {
    r.play(false);
    samples(7, 3);
    a.drive.center();
    samples(40, 4);
    assertTrue(a.drive.steering > .34f);
    r.tick(185);
    assertEquals(MotionSource.Warning.ALIGN, a.motion.warning());
    samples(0, 4);
    samples(25, 3);
    assertEquals(0, r.output());
    assertFalse(a.motion.armed());
    samples(7, 2);
    samples(Double.NaN, 1);
    samples(7, 2);
    assertFalse(a.motion.armed());
    samples(7, 1);
    assertEquals(0, r.output());
    samples(16, 8);
    assertEquals(.1, a.drive.steering, .0001);
  }

  @Test
  public void threeAdvancingSamplesMustSpanTwentyMilliseconds() {
    r.turn(true);
    r.tick(180);
    a.frame(r.page);
    SensorEvent old = r.event(0);
    old.timestamp -= 5 * Link.MS;
    a.motion.onSensorChanged(old);
    r.tick(10);
    r.tilt(0);
    r.tilt(0);
    r.tick(2);
    r.tilt(0);
    r.tick(7);
    r.tilt(0);
    assertFalse(a.motion.armed());
    r.tick(11);
    r.tilt(0);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
  }

  @Test
  public void tinyLockDoesNotGainNewDeadZone() {
    a.drive.lock = 1;
    r.play(true);
    samples(.25, 3);
    assertEquals(.25, a.drive.steering, .0001);
    r.tick(185);
    a.frame(r.page);
    samples(.08, 6);
    assertFalse(a.motion.armed());
    r.tick(2010);
    assertEquals(MotionSource.Warning.HELP, a.motion.warning());
    samples(.01, 3);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
    samples(.01, 5);
    assertEquals(.01, a.drive.steering, .0001);
    assertEquals(0, a.drive.effectiveDeadZone());
  }

  @Test
  public void lostTurnsAndSeamRemainLatchedAcrossFocus() {
    for (int end : new int[] {179, -179, 350, -350, 720, -720}) {
      a.drive.lock = Math.abs(end) == 179 ? 180 : 1080;
      r.play(true);
      for (int i = 0; i <= Math.abs(end); i += 5) samples(Math.signum(end) * i, 1);
      samples(end, 4);
      assertTrue(Math.abs(a.drive.steering) > .25f);
      r.tick(190);
      assertEquals(MotionSource.Warning.RESTART, a.motion.warning());
      r.activity.windowFocusChanged(false).windowFocusChanged(true);
      samples(0, 5);
      assertFalse(a.motion.armed());
      assertEquals(0, r.output());
      assertEquals(MotionSource.Warning.RESTART, a.motion.warning());
      a.home();
    }
  }

  @Test
  public void activeTransportLossDoesNotBreakTheMeasuredBranch() {
    a.drive.lock = 540;
    r.play(true);
    for (int i = 0; i <= 365; i += 5) {
      a.link.state =
          i > 150 && i < 345
              ? Link.State.OFF
              : new Link.State(System.nanoTime(), 0, 1, 3, 1, "usb");
      samples(i, 1);
      a.frame(r.page);
      assertTrue(a.motion.armed());
      assertEquals(i / 540f, a.drive.steering, .004);
    }
    assertTrue(a.drive.steering > .66f);
  }

  @Test
  public void delayedFocusHasItsOwnStartupWindowAndRetiredListener() {
    r.activity.windowFocusChanged(false);
    r.play(false);
    r.tick(1000);
    assertFalse(r.manager.hasListener(a.motion));
    r.activity.windowFocusChanged(true);
    MotionSource original = a.motion;
    a.onWindowFocusChanged(true);
    assertSame(original, a.motion);
    r.tick(799);
    assertTrue(r.manager.hasListener(original, r.game));
    assertNull(a.motion.warning());
    r.tick(1);
    assertTrue(r.manager.hasListener(original, r.accel));
    assertEquals(MotionSource.Warning.MISSING, a.motion.warning());
    r.activity.windowFocusChanged(false).windowFocusChanged(true);
    assertNotSame(original, a.motion);
    original.onSensorChanged(r.event(40));
    assertEquals(0, r.output());
    assertFalse(a.motion.armed());
    samples(20, 1);
    assertTrue(a.motion.armed());
    shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(Surface.ROTATION_270);
    samples(20, 1);
    assertEquals(MotionSource.Warning.RESTART, a.motion.warning());
    assertEquals(0, r.output());
  }

  @Test
  public void stationaryHoldAndMotorAtOwnerSettings() {
    a.drive.lock = 170;
    a.drive.deadZone = 0;
    a.drive.gain = 100;
    a.drive.posture = Drive.AUTO;
    r.play(true);
    samples(0, 1);
    samples(.17, 5);
    assertEquals(.001, a.drive.steering, .00001);
    samples(-.17, 5);
    assertEquals(-.001, a.drive.steering, .00001);
    samples(34, 10);
    finger(MotionEvent.ACTION_DOWN, 240);
    finger(MotionEvent.ACTION_MOVE, 160);
    float gas = a.drive.gas;
    assertTrue(gas > .1);
    boolean pulsed = false;
    // Simulated elapsed time and regularly scheduled frames, without 6000 bitmap draws.
    for (int i = 0; i < 6000; i++) {
      ShadowSystemClock.advanceBy(10, TimeUnit.MILLISECONDS);
      r.tilt(i < 3000 ? 34 : 34 + .12 * Math.sin(i * .7));
      if (i % 2 == 0) {
        a.link.state = new Link.State(System.nanoTime(), 180, 1, 3, 2, "usb");
        a.frame(r.page);
        pulsed |= shadowOf(a.getSystemService(Vibrator.class)).isVibrating();
      }
      assertNull(a.motion.warning());
      assertTrue(a.motion.armed());
      assertEquals(.2, a.drive.steering, .001);
      assertEquals(gas, a.drive.gas, 0);
      assertNotEquals(0, r.output());
    }
    assertTrue(pulsed);
  }

  @Test
  public void touchUsesOnlyUIAndFreshContacts() {
    a.drive.touch = true;
    r.play(true);
    assertFalse(r.manager.hasListener(a.motion));
    finger(MotionEvent.ACTION_DOWN, 180);
    finger(MotionEvent.ACTION_MOVE, 80);
    long held = r.output();
    assertNotEquals(0, held);
    r.tick(610);
    assertEquals(held, r.output());
    a.frame(r.page);
    long start = System.nanoTime();
    assertEquals(held, a.link.safeControls(start + 179 * Link.MS));
    assertEquals(0, a.link.safeControls(start + 180 * Link.MS));
    assertEquals(0, a.link.safeControls(start + 500 * Link.MS));
    a.frame(r.page);
    assertFalse(a.motion.armed());
    finger(MotionEvent.ACTION_MOVE, 220);
    assertEquals(0, r.output());
    finger(MotionEvent.ACTION_UP, 220);
    a.frame(r.page);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
    r.tick(2);
    finger(MotionEvent.ACTION_DOWN, 180);
    finger(MotionEvent.ACTION_MOVE, 80);
    assertEquals(held, r.output());
  }

  @Test
  public void watchdogDropsShiftAndRejectsQueuedSensorBacklog() {
    r.turn(true);
    finger(MotionEvent.ACTION_DOWN, 180);
    finger(MotionEvent.ACTION_UP, 180);
    assertEquals(2, r.output() & 15);
    SensorEvent queued = r.event(0);
    ShadowSystemClock.advanceBy(500, TimeUnit.MILLISECONDS);
    a.motion.onSensorChanged(queued);
    a.frame(r.page);
    assertEquals(0, r.output());
    assertEquals(0, a.drive.pack());
    assertFalse(a.motion.armed());
    samples(0, 3);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
  }

  @Test
  public void nonfiniteAndRepeatedSamplesCannotExtendHealth() {
    r.turn(false);
    SensorEvent duplicate = r.event(-45);
    for (int i = 0; i < 19; i++) {
      r.tick(10);
      a.motion.onSensorChanged(duplicate);
      SensorEvent bad = r.event(30);
      bad.values[1] = (i % 2 == 0 ? Float.NaN : Float.POSITIVE_INFINITY);
      a.motion.onSensorChanged(bad);
      a.motion.onSensorChanged(null);
    }
    assertFalse(a.motion.armed());
    assertEquals(0, r.output());
  }

  @Test
  public void bothRawRoutesStayLiveWithFreshGravityAndNoGyro() {
    for (boolean allowGyro : new boolean[] {false, true}) {
      a.drive.gyro = allowGyro;
      r.play(true);
      if (allowGyro) r.tick(810);
      for (int i = 0; i < 60; i++) {
        r.tick(10);
        raw(r.accel, 8.496f, 4.905f, 0);
        if (allowGyro && i < 5) raw(r.gyro, 0, 0, 0);
        assertTrue(a.motion.armed());
        assertEquals(1f / 3, a.drive.steering, .001);
      }
      r.tick(181);
      a.frame(r.page);
      assertEquals(0, r.output());
      for (int i = 0; i < 3; i++) {
        r.tick(10);
        raw(r.accel, 9.81f, 0, 0);
      }
      assertTrue(a.motion.armed());
      assertEquals(0, r.output());
      a.home();
    }
  }

  @Test
  public void noRawRenewalFromAFilteredInvalidAbsolutePose() {
    r.play(true);
    r.tick(810);
    raw(r.accel, 8.496f, 4.905f, 0);
    assertTrue(a.motion.armed());
    for (int i = 0; i < 20; i++) {
      r.tick(10);
      raw(r.gyro, 0, 0, 0);
      raw(r.accel, 0, 0, 9.81f);
      a.frame(r.page);
    }
    assertEquals(0, r.output());
    assertFalse(a.motion.armed());
  }

  @Test
  public void focusRecoveryRecognizesHealthyOffCentrePreferredSensor() {
    r.play(true);
    samples(7, 3);
    a.drive.center();
    samples(20, 3);
    r.activity.windowFocusChanged(false).windowFocusChanged(true);
    samples(20, 85);
    assertTrue(r.manager.hasListener(a.motion, r.game));
    assertFalse(a.motion.armed());
    samples(7, 3);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
    samples(16, 8);
    assertEquals(.1, a.drive.steering, .0001);
  }

  @Test
  public void callbackDelayAlreadyConsumesFreshnessBudget() {
    r.play(false);
    r.tick(10);
    SensorEvent packet = r.event(45);
    r.tick(150);
    // Robolectric ticks Android elapsed time. Pass the matching elapsed
    // duration explicitly to the independent JVM socket clock.
    long before = System.nanoTime();
    a.motion.onSensorChanged(packet);
    long after = System.nanoTime();
    assertEquals(MotionSource.Warning.DELAY, a.motion.warning());
    r.tick(29);
    assertNotEquals(0, a.link.safeControls(before + 29 * Link.MS));
    r.tick(1);
    assertEquals(0, a.link.safeControls(after + 30 * Link.MS));
    assertEquals(0, r.output());
    a.frame(r.page);
    assertFalse(a.motion.armed());
  }

  @Test
  public void sameTickAccelAndGyroAndBriefNoiseKeepSteeringLive() {
    r.play(true);
    r.tick(810);
    for (int i = 0; i < 70; i++) {
      r.tick(10);
      raw(r.gyro, 0, 0, .001f);
      raw(r.accel, 8.496f, 4.905f, 0);
      assertTrue(a.motion.armed());
      assertEquals(1f / 3, a.drive.steering, .002);
    }
    for (int i = 0; i < 8; i++) {
      r.tick(10);
      raw(r.gyro, 0, 0, Float.NaN);
      raw(r.accel, 18, 0, 0);
      assertTrue(a.motion.armed());
    }
    r.tick(10);
    raw(r.accel, 8.496f, 4.905f, 0);
    assertNull(a.motion.warning());
  }

  @Test
  public void startupPedalCannotSlipThroughFirstPose() {
    r.play(true);
    finger(MotionEvent.ACTION_DOWN, 240);
    finger(MotionEvent.ACTION_MOVE, 160);
    assertEquals(0, r.output());
    samples(0, 6);
    assertFalse(a.motion.armed());
    assertEquals(0, r.output());
    finger(MotionEvent.ACTION_CANCEL, 160);
    samples(0, 3);
    assertTrue(a.motion.armed());
    assertEquals(0, r.output());
  }

  @Test
  public void shortGapsDoNotAddFilteringOrRearmSteps() {
    a.drive.lock = 170;
    r.play(true);
    samples(34, 5);
    r.tick(130);
    assertEquals(MotionSource.Warning.DELAY, a.motion.warning());
    assertTrue(a.motion.armed());
    r.tilt(-34);
    assertTrue(a.motion.armed());
    assertNull(a.motion.warning());
    assertEquals(-.2, a.drive.steering, .00001);
  }
}
