package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.hardware.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.*;
import java.util.concurrent.TimeUnit;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h360dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FlowTest {
  private MainActivity a;
  private Link startup;

  @org.junit.After
  public void stopNetwork() {
    if (startup != null) startup.close();
    if (a != null && a.link != null) a.link.close();
  }

  private ActivityController<MainActivity> controller;
  private ShadowSensorManager manager;
  private Sensor accel, game, gyro;

  @Before
  public void start() {
    manager = shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager.class));
    accel = ShadowSensor.newInstance(Sensor.TYPE_ACCELEROMETER);
    gyro = ShadowSensor.newInstance(Sensor.TYPE_GYROSCOPE);
    game = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR);
    manager.addSensor(accel);
    manager.addSensor(gyro);
    manager.addSensor(game);
    controller = Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true);
    a = controller.get();
    startup = a.link;
  }

  private View page() {
    return ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
  }

  private View find(View v, String key) {
    if (v instanceof android.widget.EditText && key.equals(((TextView) v).getHint())) return v;
    if (v instanceof TextView && ((TextView) v).getText().toString().equals(key)) return v;
    if (key.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()))
      return v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        View child = find(g.getChildAt(i), key);
        if (child != null) return child;
      }
    }
    return null;
  }

  private SeekBar firstBar(View v) {
    if (v instanceof SeekBar) return (SeekBar) v;
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) {
        SeekBar bar = firstBar(group.getChildAt(i));
        if (bar != null) return bar;
      }
    }
    return null;
  }

  private void tap(String text) {
    View t = find(page(), text);
    assertNotNull(text, t);
    while (!t.isClickable()) t = (View) t.getParent();
    assertTrue(text, t.isEnabled());
    assertTrue(t.performClick());
  }

  private Bitmap snap(String name, int w, int h) throws Exception {
    View v = page();
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    File folder = new File("build/screens");
    folder.mkdirs();
    try (FileOutputStream stream = new FileOutputStream(new File(folder, name + ".png"))) {
      assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, stream));
    }
    return b;
  }

  @Test
  public void launchSettingsAndPlay() throws Exception {
    assertTrue(page() instanceof Home);
    assertTrue(a.drive.full);
    assertTrue(a.drive.gyro);
    assertFalse(manager.hasListener(a.motion));
    snap("home", 800, 360);
    snap("small-home", 620, 315);
    tap("Settings");
    assertTrue(page() instanceof Setup);
    snap("settings", 800, 360);
    tap("Steering");
    snap("steering", 800, 360);
    tap("1080°");
    assertEquals(1080, a.drive.lock);
    tap("Decrease Full lock per side");
    assertEquals(900, a.drive.lock);
    firstBar(page()).setProgress(179);
    tap("Increase Full lock per side");
    assertEquals(270, a.drive.lock);
    tap("Pedals");
    snap("pedals", 800, 360);
    tap("Down only");
    assertEquals(Drive.DOWN, a.drive.gasDirection);
    assertEquals(Drive.EITHER, a.drive.brakeDirection);
    tap("Taps");
    snap("taps", 800, 360);
    tap("Vibration");
    snap("motor", 800, 360);
    tap("Done");
    assertTrue(page() instanceof Home);
    Drive copy = new Drive();
    Preferences.load(copy, a.getSharedPreferences("driving", 0));
    assertEquals(270, copy.lock);
    assertEquals(Drive.DOWN, copy.gasDirection);
    tap("Start Playing   →");
    assertTrue(page() instanceof FullScreen);
    a.onBackPressed();
    assertTrue(page() instanceof Home);
    tap("Settings");
    tap("Dashboard");
    tap("Done");
    tap("Start Playing   →");
    assertTrue(page() instanceof Dashboard);
    a.drive.lock = 1080;
    a.drive.steering = -1;
    snap("large-lock", 800, 360);
    a.onBackPressed();
    assertEquals(0L, a.drive.pack());
  }

  @Config(qualifiers = "w832dp-h384dp-land-xhdpi")
  @Test
  public void connectedAndLarge() throws Exception {
    a.link = new Link("123456", null, null);
    a.link.state = new Link.State(System.nanoTime(), 50, 1, 3, 7, "192.168.42.104");
    ((Home) page()).refresh();
    snap("connected", 1664, 768);
    tap("Settings");
    tap("Steering");
    snap("gyro", 1664, 768);
  }

  private void finger(int action, float x, float y) {
    long now = SystemClock.uptimeMillis();
    MotionEvent e = MotionEvent.obtain(now, now, action, x, y, 0);
    assertTrue(page().onTouchEvent(e));
    e.recycle();
  }

  @Test
  public void feedbackFrames() throws Exception {
    a.play();
    float mm = FullScreen.perMm(a.getResources().getDisplayMetrics().ydpi, 160);
    int w = 840, h = 360;
    assertEquals(FullScreen.NAVY, snap("coast", w, h).getPixel(50, 70));
    for (int i = 0; i < 2; i++) {
      int x = i == 0 ? 750 : 95, color = i == 0 ? FullScreen.GREEN : FullScreen.RED;
      finger(MotionEvent.ACTION_DOWN, x, 180);
      finger(MotionEvent.ACTION_MOVE, x, 180 + (i == 0 ? 10 : -10) * mm);
      Bitmap half = snap(i == 0 ? "half-gas" : "half-brake", w, h);
      assertEquals(color, half.getPixel(50, 110));
      assertEquals(FullScreen.YELLOW, half.getPixel(50, 128));
      assertEquals(FullScreen.NAVY, half.getPixel(50, 260));
      finger(MotionEvent.ACTION_MOVE, x, 180 + (i == 0 ? 21 : -21) * mm);
      Bitmap full = snap(i == 0 ? "full-gas" : "full-brake", w, h);
      assertEquals(color, full.getPixel(700, 210));
      assertEquals(FullScreen.YELLOW, full.getPixel(700, 320));
      finger(MotionEvent.ACTION_UP, x, 180);
      assertEquals(0L, a.drive.pack());
    }
    a.drive.steering = 1;
    Bitmap right = snap("right", w, h);
    assertEquals(0xffffffff, right.getPixel(800, 30));
    assertEquals(FullScreen.NAVY, right.getPixel(500, 30));
    a.drive.steering = -1;
    Bitmap left = snap("left", w, h);
    assertEquals(0xffffffff, left.getPixel(25, 120));
    assertEquals(FullScreen.NAVY, left.getPixel(500, 120));
    a.onBackPressed();
    assertEquals(0L, a.drive.pack());
  }

  @Test
  public void fusedSensorProducesSteeringAndStaysSelected() {
    a.play();
    assertTrue(a.canDrive());
    a.drive.lock = 90;
    a.drive.deadZone = 0;
    Display display = a.getWindowManager().getDefaultDisplay();
    shadowOf(display).setRotation(Surface.ROTATION_90);
    SensorEvent event = ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR);
    event.sensor = game;
    // A device held upright in landscape with its native X axis vertical.
    for (int i = 0; i <= 12; i++) {
      // 90 degrees from face-up, with the right edge lowered 30 degrees after the first sample.
      double theta = i == 0 ? 0 : Math.PI / 6;
      event.values[0] = (float) (Math.sin(theta) / Math.sqrt(2));
      event.values[1] = (float) (-Math.cos(theta) / Math.sqrt(2));
      event.values[2] = 0;
      event.values[3] = (float) Math.sqrt(.5);
      // Event timestamps and the simulated main loop share Android elapsed realtime.
      shadowOf(android.os.Looper.getMainLooper()).idleFor(10, TimeUnit.MILLISECONDS);
      event.timestamp = SystemClock.elapsedRealtimeNanos();
      manager.sendSensorEventToListeners(event);
      if (i == 0) assertEquals(0, a.drive.steering, 1e-4);
    }
    assertEquals(1 / 3f, a.drive.steering, 1e-4);
    shadowOf(android.os.Looper.getMainLooper()).idleFor(900, TimeUnit.MILLISECONDS);
    assertTrue(manager.hasListener(a.motion, game));
    a.onWindowFocusChanged(false);
    assertEquals(0L, a.drive.pack());
    assertFalse(manager.hasListener(a.motion));
  }

  @Test
  public void gyroRouteAndFallback() {
    a.play();
    assertTrue(manager.hasListener(a.motion, game));
    assertFalse(manager.hasListener(a.motion, accel));
    shadowOf(android.os.Looper.getMainLooper()).idleFor(900, TimeUnit.MILLISECONDS);
    assertFalse(manager.hasListener(a.motion, game));
    assertTrue(manager.hasListener(a.motion, gyro));
    assertTrue(manager.hasListener(a.motion, accel));
    a.home();
    assertFalse(manager.hasListener(a.motion));
    a.drive.gyro = false;
    a.play();
    assertFalse(manager.hasListener(a.motion, gyro));
    assertTrue(manager.hasListener(a.motion, accel));
    a.home();
  }

  @Test
  public void motorAndNeutralInBothLayouts() {
    ShadowVibrator vibrator = shadowOf(a.getSystemService(android.os.Vibrator.class));
    assertTrue(a.motor.available);
    a.link = new Link("317421", null, null);
    for (boolean full : new boolean[] {true, false}) {
      a.drive.full = full;
      a.play();
      // A valid face-up sample arms motion before testing the motor and pedal.
      SensorEvent neutral =
          ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR);
      neutral.sensor = game;
      neutral.values[3] = 1;
      neutral.timestamp = SystemClock.elapsedRealtimeNanos();
      manager.sendSensorEventToListeners(neutral);
      a.drive.gas = .5f;
      a.link.state = new Link.State(System.nanoTime(), 155, 1, 3, 6, "192.168.42.101");
      a.frame(page());
      assertTrue(vibrator.isVibrating());
      assertNotEquals(0L, a.link.safeControls(System.nanoTime()));
      a.home();
      assertFalse(vibrator.isVibrating());
      assertEquals(0L, a.link.safeControls(System.nanoTime()));
      assertEquals(0L, a.drive.pack());
    }
  }

  @Test
  public void oldSettingsMigrate() {
    android.content.SharedPreferences p = a.getSharedPreferences("old", 0);
    p.edit().putInt("range", 110).putInt("gain", 108).putBoolean("invert", true).apply();
    Drive copy = new Drive();
    Preferences.load(copy, p);
    assertEquals(110, copy.lock);
    assertEquals(108, copy.gain);
    assertTrue(copy.invert);
    assertTrue(copy.full);
    assertEquals(0, copy.brakeDirection);
    assertEquals(0, copy.gasDirection);
  }

  private void switchTasks(int expected) {
    View current = page();
    controller.windowFocusChanged(false).pause().stop();
    // Emulate a portrait launcher and an orientation override during the switch.
    a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(Surface.ROTATION_0);
    controller.restart().start().resume().visible().windowFocusChanged(true);
    assertSame(current, page());
    assertEquals(expected, a.getRequestedOrientation());
  }

  @Config(sdk = {34, 35})
  @Test
  public void resumeInLandscapeFromBothDrivingLayouts() {
    for (boolean full : new boolean[] {true, false}) {
      for (int rotation : new int[] {Surface.ROTATION_90, Surface.ROTATION_270}) {
        a.drive.full = full;
        shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(rotation);
        int expected =
            rotation == Surface.ROTATION_90
                ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
        a.play();
        assertEquals(expected, a.getRequestedOrientation());
        switchTasks(expected);
        assertEquals(full, page() instanceof FullScreen);
        a.onBackPressed();
        assertTrue(page() instanceof Home);
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, a.getRequestedOrientation());
      }
    }
  }

  @Test
  public void enforceLandscapeOnMenusAndConfigurationChanges() {
    int expected = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
    assertEquals(expected, a.getRequestedOrientation());
    switchTasks(expected);
    a.settings();
    switchTasks(expected);
    a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    android.content.res.Configuration portrait =
        new android.content.res.Configuration(a.getResources().getConfiguration());
    portrait.orientation = android.content.res.Configuration.ORIENTATION_PORTRAIT;
    a.onConfigurationChanged(portrait);
    assertEquals(expected, a.getRequestedOrientation());
    a.finishSetup();
    a.drive.full = false;
    a.play();
    int locked = a.getRequestedOrientation();
    a.settings();
    switchTasks(locked);
    a.finishSetup();
    assertEquals(locked, a.getRequestedOrientation());
  }

  private Link.State reply(long ageMs) {
    return new Link.State(System.nanoTime() - ageMs * Link.MS, 0, 0, 2, 4, "192.168.42.101");
  }

  private void warningTest(boolean full) throws Exception {
    a.drive.full = full;
    a.play();
    String tag = full ? "full" : "dashboard";
    int w = 800, h = 360;
    int row = full ? h / 2 : 190;
    assertNotEquals(ConnectionWarning.RED, snap(tag + "-offline", w, h).getPixel(w / 2, row));
    a.link = new Link("123456", null, null);
    assertFalse(a.connectionLost(a.link.state));
    a.link.state = reply(0);
    // A healthy connection can have no active game or vibration.
    assertFalse(a.connectionLost(a.link.state));
    a.link.state = reply(210);
    assertTrue(a.connectionLost(a.link.state));
    a.link.state = Link.State.OFF;
    Bitmap warning = snap(tag + "-lost", w, h);
    assertEquals(ConnectionWarning.RED, warning.getPixel(w / 2, row));
    // The warning never steals touches or prevents a release.
    finger(MotionEvent.ACTION_DOWN, 690, 180);
    finger(MotionEvent.ACTION_MOVE, 690, 100);
    assertTrue(a.drive.gas > 0);
    finger(MotionEvent.ACTION_UP, 690, 100);
    assertEquals(0, a.drive.gas, 0);
    a.link.state = reply(0);
    assertNotEquals(ConnectionWarning.RED, snap(tag + "-recovered", w, h).getPixel(w / 2, row));
    a.link.state = Link.State.OFF;
    a.link.error = "UDP unavailable";
    a.onBackPressed();
    assertNotNull(find(page(), "Reconnect your PC"));
    assertNotNull(find(page(), "Link setup"));
    snap("reconnect", 800, 360);
    a.link.error = null;
    a.link.state = reply(0);
    ((Home) page()).refresh();
    assertNotNull(find(page(), "Ready to drive"));
    assertNull(find(page(), "Reconnect your PC"));
  }

  @Test
  public void dashboardWarningAndRecovery() throws Exception {
    warningTest(false);
  }

  @Test
  public void fullScreenWarningAndRecovery() throws Exception {
    warningTest(true);
  }

  @Test
  public void intentionalDisconnectClearsLossHistory() {
    a.link = new Link("123456", null, null);
    a.link.receivedReply = true;
    assertTrue(a.connectionLost(Link.State.OFF));
    a.pairing();
    android.app.Dialog dialog = ShadowDialog.getLatestDialog();
    assertTrue(find(dialog.getWindow().getDecorView(), "Disconnect").performClick());
    assertNull(a.link);
    assertFalse(a.connectionLost(Link.State.OFF));
  }

  @Test
  public void resumeGraceExpiresIfPcIsMissing() {
    a.link = new Link("123456", null, null);
    a.link.state = reply(0);
    a.play();
    int target = a.getRequestedOrientation();
    switchTasks(target);
    assertFalse(a.connectionLost(Link.State.OFF));
    shadowOf(android.os.Looper.getMainLooper()).idleFor(1100, TimeUnit.MILLISECONDS);
    assertTrue(a.connectionLost(Link.State.OFF));
    assertFalse(a.connectionLost(reply(0)));
    assertTrue(a.connectionLost(Link.State.OFF));
  }

  @Test
  public void autoUsbAndDeliberateStop() {
    assertTrue(a.automaticUsb());
    assertNotNull(a.link);
    assertNotNull(find(page(), "Automatic USB"));
    tap("Link setup");
    View panel = ShadowDialog.getLatestDialog().getWindow().getDecorView();
    assertTrue(find(panel, "Disconnect").performClick());
    shadowOf(android.os.Looper.getMainLooper()).idle();
    assertNull(a.link);
    assertFalse(a.automaticUsb());
    switchTasks(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    assertNull(a.link);
    ((Home) page()).refresh();
    assertNotNull(find(page(), "Offline practice"));
    tap("Link setup");
    panel = ShadowDialog.getLatestDialog().getWindow().getDecorView();
    assertTrue(find(panel, "Auto USB").performClick());
    shadowOf(android.os.Looper.getMainLooper()).idle();
    assertTrue(a.automaticUsb());
    assertNotNull(a.link);
    assertNotSame(startup, a.link);
  }

  @Test
  public void pinOnlyWhenRequested() {
    tap("Link setup");
    View panel = ShadowDialog.getLatestDialog().getWindow().getDecorView();
    View connect = find(panel, "Connect");
    assertFalse(connect.isShown());
    assertTrue(find(panel, "Use PIN").performClick());
    assertTrue(connect.isShown());
    assertTrue(connect.performClick());
    assertTrue(a.automaticUsb());
    assertSame(startup, a.link);
    android.widget.EditText code = (android.widget.EditText) find(panel, "6-digit PIN");
    code.setText("521837");
    assertTrue(connect.performClick());
    shadowOf(android.os.Looper.getMainLooper()).idle();
    assertFalse(a.automaticUsb());
    assertNotSame(startup, a.link);
    assertNotNull(a.link);
    a.pairing();
    assertTrue(
        find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Auto USB").performClick());
    assertTrue(a.automaticUsb());
    assertNotNull(a.link);
  }
}
