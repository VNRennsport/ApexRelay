package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.*;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MotionFaultTest {
  MainActivity a;
  ActivityController<MainActivity> activity;
  ShadowSensorManager manager;
  Sensor game, accel, gyro;
  View page;
  Canvas canvas;

  @Before
  public void setup() {
    manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager.class));
    manager.addSensor(game = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR));
    manager.addSensor(accel = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER));
    manager.addSensor(gyro = ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE));
    activity = Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true);
    a = activity.get();
    a.link.close();
    a.link = new Link("123456", null, null);
    a.drive.touch = false;
    a.drive.gyro = true;
    a.drive.posture = Drive.UPRIGHT;
    a.drive.lock = 90;
    a.drive.deadZone = 0;
    shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(Surface.ROTATION_90);
  }

  @After
  public void stop() {
    if (a.link != null) a.link.close();
  }

  void play(boolean full) {
    a.drive.full = full;
    a.play();
    page = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
    page.measure(
        View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY));
    page.layout(0, 0, 800, 400);
    canvas = new Canvas(Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888));
    page.draw(canvas);
  }

  void tick(int ms) {
    shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS);
  }

  long output() {
    return a.link.safeControls(System.nanoTime());
  }

  SensorEvent event(double angle) {
    SensorEvent e = ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR);
    e.sensor = game;
    e.timestamp = SystemClock.elapsedRealtimeNanos();
    if (Double.isNaN(angle)) e.values[3] = 1; // Flat, no projection in upright mode.
    else {
      e.values[0] = (float) (Math.sin(Math.toRadians(angle)) / Math.sqrt(2));
      e.values[1] = (float) (-Math.cos(Math.toRadians(angle)) / Math.sqrt(2));
      e.values[3] = (float) Math.sqrt(.5);
    }
    return e;
  }

  void tilt(double angle) {
    manager.sendSensorEventToListeners(event(angle));
  }

  void turn(boolean full) {
    play(full);
    tick(10);
    tilt(45);
    assertEquals(16384, (short) (output() >> 48));
  }

  @Test
  public void noRedrawMayExtendMotion() {
    turn(true);
    for (int i = 0; i < 60; i++) {
      tick(16);
      page.draw(canvas);
    }
    assertEquals(0, output());
  }

  @Test
  public void invalidProjectionCannotRefreshAnyControl() {
    turn(false);
    for (int i = 0; i < 15; i++) {
      tick(16);
      tilt(Double.NaN);
      a.drive.gas = 1;
      a.drive.brake = .5f;
      a.drive.buttons = 15;
      a.publish();
      page.draw(canvas);
    }
    assertEquals(0, output());
  }

  @Test
  public void watchdogCannotBeUndoneByPainting() {
    turn(true);
    assertEquals(0, a.link.safeControls(System.nanoTime() + 181 * Link.MS));
    page.draw(canvas);
    assertEquals(0, output());
  }

  @Test
  public void invalidFirstPoseDoesNotSuppressFallback() {
    play(true);
    tick(10);
    tilt(Double.NaN);
    tick(801);
    assertFalse(manager.hasListener(a.motion, game));
    assertTrue(manager.hasListener(a.motion, accel));
  }

  @Test
  public void oldTimestampCannotSteer() {
    turn(true);
    SensorEvent wrong = event(-45);
    wrong.timestamp -= Link.MS;
    manager.sendSensorEventToListeners(wrong);
    assertEquals(.5, a.drive.steering, .00001);
  }

  @Test
  public void futureTimestampCannotSteer() {
    turn(true);
    SensorEvent wrong = event(-45);
    wrong.timestamp += 250 * Link.MS;
    manager.sendSensorEventToListeners(wrong);
    assertEquals(.5, a.drive.steering, .00001);
  }

  @Test
  public void obsoleteListenerCannotEnterNextDrive() {
    turn(false);
    MotionSource old = a.motion;
    a.home();
    play(false);
    tick(10);
    old.onSensorChanged(event(-90));
    assertEquals(0, output());
  }

  @Test
  public void unknownBranchRequiresDeliberateRestart() {
    a.drive.lock = 540;
    play(true);
    for (int i = 0; i <= 350; i += 5) {
      tick(10);
      tilt(i);
    }
    assertTrue(a.drive.steering > .62);
    for (int i = 0; i < 120; i++) {
      tick(16);
      a.frame(page);
    }
    for (int i = 0; i < 12; i++) {
      tick(10);
      tilt(0);
    }
    assertEquals(0, output());
    a.home();
    play(true);
    tick(10);
    tilt(0);
    tick(10);
    tilt(15);
    assertTrue(output() != 0);
  }

  @Test
  public void startupBeforeFirstMeasurementIsNeutral() {
    play(true);
    a.drive.gas = 1;
    a.publish();
    assertEquals(0, output());
  }

  @Test
  public void noAccelerationMeansNoContinuedPrediction() {
    play(true);
    tick(810);
    assertTrue(manager.hasListener(a.motion, gyro));
    for (int i = 0; i < 60; i++) {
      tick(10);
      SensorEvent e =
          ShadowSensorManager.createSensorEvent(
              3, i == 0 ? Sensor.TYPE_ACCELEROMETER : Sensor.TYPE_GYROSCOPE);
      e.sensor = i == 0 ? accel : gyro;
      e.timestamp = SystemClock.elapsedRealtimeNanos();
      if (i == 0) e.values[0] = 9.81f;
      else e.values[2] = -1;
      manager.sendSensorEventToListeners(e);
      a.frame(page);
      if (i == 10) assertNotEquals(0, output());
    }
    assertEquals(0, output());
  }
}
