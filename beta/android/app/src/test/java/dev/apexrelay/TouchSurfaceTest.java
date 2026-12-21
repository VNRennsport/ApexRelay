package dev.apexrelay;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;

import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {34, 35},
    qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TouchSurfaceTest {
  private final MotionFaultTest r = new MotionFaultTest();
  private MainActivity a;
  private long down;

  @Before
  public void start() {
    r.setup();
    a = r.a;
  }

  @After
  public void stop() {
    if (a.panel && ShadowDialog.getLatestDialog() != null) ShadowDialog.getLatestDialog().dismiss();
    r.stop();
    r.activity.pause().stop().destroy();
  }

  private View page() {
    return ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
  }

  private MotionEvent event(long since, int action, int flags, float... pts) {
    int n = pts.length / 3;
    PointerProperties[] props = new PointerProperties[n];
    PointerCoords[] coords = new PointerCoords[n];
    for (int i = 0; i < n; i++) {
      props[i] = new PointerProperties();
      props[i].id = (int) pts[3 * i];
      props[i].toolType = TOOL_TYPE_FINGER;
      coords[i] = new PointerCoords();
      coords[i].x = pts[3 * i + 1];
      coords[i].y = pts[3 * i + 2];
    }
    return MotionEvent.obtain(
        since, SystemClock.uptimeMillis(), action, n, props, coords, 0, 0, 1, 1, 0, 0, 0, flags);
  }

  private void send(MotionEvent e) {
    try {
      assertTrue(r.page.onTouchEvent(e));
    } finally {
      e.recycle();
    }
  }

  private void touch(int action, float... pts) {
    if (action == ACTION_DOWN) down = SystemClock.uptimeMillis();
    send(event(down, action, 0, pts));
  }

  private void dashboard() {
    r.turn(false);
    assertEquals(.5, a.drive.steering, .001);
  }

  private void gasAndAction(float x, float y) {
    touch(ACTION_DOWN, 17, 700, 160);
    touch(ACTION_POINTER_DOWN, 4, x, y, 17, 700, 160);
  }

  private void unchanged() {
    assertSame(r.page, page());
    assertFalse(a.panel);
    assertEquals(.5, a.drive.steering, .001);
    assertEquals(1, a.drive.gas, 0);
    assertEquals(a.drive.pack(), r.output());
  }

  private void action(float x, float y) {
    dashboard();
    gasAndAction(x, y);
    unchanged();
    touch(ACTION_POINTER_UP, 17, 700, 160, 4, x, y);
    assertSame(r.page, page());
    assertFalse(a.panel);
    assertEquals(0, a.drive.gas, 0);
    assertEquals(.5, a.drive.steering, .001);
    touch(ACTION_UP, 4, x, y);
  }

  @Test
  public void settingsOnlyOnOwningUp() {
    action(760, 30);
    assertTrue(page() instanceof Setup);
    assertEquals(0, r.output());
  }

  @Test
  public void pairingOnlyOnOwningUp() {
    action(650, 30);
    assertTrue(a.panel);
    assertTrue(ShadowDialog.getLatestDialog().isShowing());
    assertEquals(0, r.output());
  }

  @Test
  public void recenterOnlyOnOwningUp() {
    action(400, 280);
    assertSame(r.page, page());
    assertEquals(0, a.drive.steering, 0);
    r.tick(10);
    r.tilt(45);
    assertEquals(0, r.output());
  }

  @Test
  public void exitReentryHistoryAndCancel() {
    dashboard();
    for (float[] xy : new float[][] {{760, 30}, {650, 30}, {400, 280}}) {
      float x = xy[0], y = xy[1];
      gasAndAction(x, y);
      unchanged();
      touch(ACTION_MOVE, 17, 700, 160, 4, 300, 30);
      touch(ACTION_MOVE, 4, x, y, 17, 700, 160);
      touch(ACTION_POINTER_UP | (1 << 8), 17, 700, 160, 4, x, y);
      unchanged();
      touch(ACTION_UP, 17, 700, 160);
      touch(ACTION_DOWN, 4, x, y);
      MotionEvent batch = event(down, ACTION_MOVE, 0, 4, 300, 30);
      batch.addBatch(SystemClock.uptimeMillis(), x, y, 1, 1, 0);
      assertEquals(1, batch.getHistorySize());
      send(batch);
      touch(ACTION_UP, 4, x, y);
      gasAndAction(x, y);
      touch(ACTION_CANCEL, 4, x, y, 17, 700, 160);
      assertEquals(0, a.drive.gas, 0);
      assertEquals(.5, a.drive.steering, .001);
      assertSame(r.page, page());
      assertFalse(a.panel);
      gasAndAction(x, y);
      send(event(down, ACTION_POINTER_UP, FLAG_CANCELED, 4, x, y, 17, 700, 160));
      unchanged();
      touch(ACTION_UP, 17, 700, 160);
      gasAndAction(x, y);
      touch(ACTION_POINTER_UP, 4, 300, 30, 17, 700, 160);
      unchanged();
      touch(ACTION_UP, 17, 700, 160);
    }
  }

  @Test
  public void pointerActionCommitsWithPedalHeld() {
    dashboard();
    gasAndAction(400, 280);
    unchanged();
    touch(ACTION_POINTER_UP, 4, 400, 280, 17, 700, 160);
    assertEquals(0, a.drive.steering, 0);
    assertEquals(1, a.drive.gas, 0);
    assertEquals(a.drive.pack(), r.output());
    touch(ACTION_UP, 17, 700, 160);
    gasAndAction(760, 30);
    touch(ACTION_POINTER_UP | (1 << 8), 17, 700, 160, 4, 760, 30);
    assertTrue(page() instanceof Setup);
    assertEquals(0, a.drive.pack());
    assertEquals(0, r.output());
  }

  @Test
  public void focusLossDiscardsAllCandidates() {
    for (float[] pos : new float[][] {{650, 30}, {400, 280}, {760, 30}}) {
      dashboard();
      gasAndAction(pos[0], pos[1]);
      unchanged();
      r.activity.windowFocusChanged(false);
      assertEquals(0, a.drive.pack());
      r.tick(10);
      r.activity.windowFocusChanged(true);
      for (int i = 0; i < 3; i++) {
        r.tick(10);
        r.tilt(0);
      }
      assertTrue(a.motion.armed());
      r.tick(10);
      r.tilt(45);
      float angle = a.drive.steering;
      touch(ACTION_POINTER_UP, 4, pos[0], pos[1], 17, 700, 160);
      touch(ACTION_UP, 17, 700, 160);
      assertEquals(angle, a.drive.steering, 0);
      assertEquals(0, a.drive.gas, 0);
      assertFalse(a.panel);
      assertSame(r.page, page());
      a.home();
    }
  }

  @Test
  public void dashboardImmediateAndExclusive() {
    a.drive.touch = true;
    r.play(false);
    touch(ACTION_DOWN, 29, 455, 220);
    touch(ACTION_POINTER_DOWN, 3, 290, 220, 29, 455, 220);
    assertEquals(.5, a.drive.steering, .001);
    touch(ACTION_POINTER_UP | (1 << 8), 3, 290, 220, 29, 455, 220);
    touch(ACTION_MOVE, 3, 320, 220);
    assertEquals(0, r.output());
    touch(ACTION_UP, 3, 320, 220);
    for (int[] b : new int[][] {{100, 110, 1}, {700, 110, 2}, {290, 350, 4}, {510, 350, 8}}) {
      touch(ACTION_DOWN, 21, b[0], b[1]);
      assertEquals(b[2], r.output() & 15);
      touch(ACTION_MOVE, 21, 400, 280);
      assertEquals(b[2], r.output() & 15);
      touch(ACTION_UP, 21, 400, 280);
      assertEquals(0, r.output());
    }
    touch(ACTION_DOWN, 31, 100, 160);
    touch(ACTION_POINTER_DOWN, 7, 700, 160, 31, 100, 160);
    touch(ACTION_MOVE, 31, 700, 160, 7, 100, 237.5f);
    assertEquals(1, a.drive.brake, 0);
    assertEquals(.5, a.drive.gas, .001);
    touch(ACTION_CANCEL, 31, 700, 160, 7, 100, 237);
    assertEquals(0, r.output());
  }

  @Test
  public void fullScreenR2PointerPermutation() {
    a.drive.touch = true;
    r.play(true);
    android.util.DisplayMetrics m = r.page.getResources().getDisplayMetrics();
    float px = FullScreen.perMm(m.xdpi, m.densityDpi), py = FullScreen.perMm(m.ydpi, m.densityDpi);
    for (int wheel : new int[] {2, 26})
      for (boolean wheelFirst : new boolean[] {false, true}) {
        int brake = 28 - wheel;
        float x = 500 + 15 * px, y = 120 + 20 * py;
        touch(ACTION_DOWN, wheel, 500, 120);
        touch(ACTION_MOVE, wheel, x, 120);
        touch(ACTION_POINTER_DOWN, brake, 120, 120, wheel, x, 120);
        touch(ACTION_MOVE, wheel, x, 120, brake, 120 + px, 120 + .1f * py);
        touch(ACTION_MOVE, brake, 120, y, wheel, x, 120);
        assertEquals(.6, a.drive.steering, .001);
        assertEquals(1, a.drive.brake, .001);
        touch(ACTION_POINTER_DOWN | (2 << 8), brake, 120, y, wheel, x, 120, 31, 700, 120);
        touch(ACTION_MOVE, 31, 100, y, brake, 700, y, wheel, x, 120);
        assertEquals(1, a.drive.gas, .001);
        assertEquals(1, a.drive.brake, .001);
        assertEquals(.6, a.drive.steering, .001);
        touch(
            ACTION_POINTER_UP | ((wheelFirst ? 0 : 1) << 8),
            wheel,
            x,
            120,
            brake,
            700,
            y,
            31,
            100,
            y);
        assertEquals(wheelFirst ? 0 : .6, a.drive.steering, .001);
        assertEquals(wheelFirst ? 1 : 0, a.drive.brake, .001);
        assertEquals(1, a.drive.gas, .001);
        touch(ACTION_CANCEL, 31, 100, y, wheelFirst ? brake : wheel, 500, 120);
        assertEquals(0, r.output());
      }
  }

  @Test
  public void cancelledPointerCannotTap() {
    a.drive.touch = true;
    r.play(true);
    touch(ACTION_DOWN, 9, 610, 20);
    touch(ACTION_MOVE, 9, 610, 160);
    touch(ACTION_POINTER_DOWN, 3, 100, 100, 9, 610, 160);
    send(event(down, ACTION_POINTER_UP, FLAG_CANCELED, 3, 100, 100, 9, 610, 160));
    assertEquals(0, a.drive.buttons);
    assertTrue(a.drive.gas > 0);
    touch(ACTION_UP, 9, 610, 160);
    assertEquals(0, r.output());
  }

  @Test
  public void retiredUpCannotReleaseNewFinger() {
    for (boolean full : new boolean[] {false, true}) {
      a.drive.touch = true;
      r.play(full);
      touch(ACTION_DOWN, 12, 700, 160);
      touch(ACTION_MOVE, 12, 700, 30);
      assertNotEquals(0, r.output());
      long old = down;
      a.link.safeControls(System.nanoTime() + 181 * Link.MS);
      a.frame(r.page);
      assertFalse(a.motion.armed());
      touch(ACTION_UP, 12, 700, 30);
      a.frame(r.page);
      r.tick(5);
      assertTrue(a.motion.armed());
      touch(ACTION_DOWN, 12, 700, 160);
      touch(ACTION_MOVE, 12, 700, 30);
      long held = r.output();
      assertNotEquals(0, held);
      send(event(old, ACTION_UP, 0, 12, 700, 160));
      assertEquals(held, r.output());
      touch(ACTION_CANCEL, 12, 700, 30);
      assertEquals(0, r.output());
      a.home();
    }
  }

  @Test
  public void orphanPointerAfterCancelCannotStartControl() {
    for (boolean full : new boolean[] {false, true}) {
      a.drive.touch = true;
      r.play(full);
      touch(ACTION_DOWN, 17, 700, 160);
      touch(ACTION_CANCEL, 17, 700, 160);
      touch(ACTION_POINTER_DOWN, 4, 100, 160, 17, 700, 160);
      touch(ACTION_MOVE, 4, 100, 10, 17, 700, 160);
      assertEquals(0, r.output());
      a.home();
    }
  }

  @Test
  public void replacementDownDropsAbandonedControls() {
    for (boolean full : new boolean[] {true, false}) {
      a.drive.touch = true;
      r.play(full);
      touch(ACTION_DOWN, 6, 700, 160);
      touch(ACTION_MOVE, 6, 700, 25);
      assertTrue(a.drive.gas > 0);
      r.tick(4);
      touch(ACTION_DOWN, 13, 100, 160);
      assertEquals(0, a.drive.gas, 0);
      touch(ACTION_CANCEL, 13, 100, 160);
      assertEquals(0, r.output());
      a.home();
    }
  }

  @Test
  public void tapSurvivesNewDownUntilOriginalDeadline() {
    a.drive.touch = true;
    r.play(true);
    touch(ACTION_DOWN, 6, 700, 160);
    touch(ACTION_UP, 6, 700, 160);
    r.tick(20);
    touch(ACTION_DOWN, 6, 700, 160);
    assertEquals(2, r.output() & 15);
    r.tick(69);
    r.page.draw(r.canvas);
    assertEquals(2, r.output() & 15);
    r.tick(1);
    r.page.draw(r.canvas);
    assertEquals(0, r.output() & 15);
    touch(ACTION_CANCEL, 6, 700, 160);
  }

  @Test
  public void sensorExpiryDiscardsRecenterAndRetiredStream() {
    dashboard();
    gasAndAction(400, 280);
    long old = down;
    r.tick(180);
    a.frame(r.page);
    assertFalse(a.motion.armed());
    assertEquals(0, r.output());
    touch(ACTION_POINTER_UP, 4, 400, 280, 17, 700, 160);
    touch(ACTION_UP, 17, 700, 160);
    for (int i = 0; i < 3; i++) {
      r.tick(10);
      r.tilt(0);
    }
    assertTrue(a.motion.armed());
    r.tick(10);
    r.tilt(45);
    float angle = a.drive.steering;
    assertTrue(angle > .3f);
    touch(ACTION_DOWN, 17, 700, 160);
    send(event(old, ACTION_POINTER_DOWN, 0, 4, 760, 30, 17, 700, 160));
    send(event(old, ACTION_POINTER_UP, 0, 4, 760, 30, 17, 700, 160));
    assertSame(r.page, page());
    assertEquals(angle, a.drive.steering, 0);
    assertEquals(1, a.drive.gas, 0);
    touch(ACTION_UP, 17, 700, 160);
  }

  @Test
  public void dashboardAccountsForInsetsAndScale() {
    dashboard();
    r.page.setPadding(40, 40, 120, 40);
    r.page.draw(r.canvas);
    // 640 x 320 drawable pixels, with virtual Settings at (760,30).
    touch(ACTION_DOWN, 4, 648, 64);
    touch(ACTION_MOVE, 4, 695, 64);
    touch(ACTION_UP, 4, 648, 64);
    assertSame(r.page, page());
    touch(ACTION_DOWN, 4, 648, 64);
    assertSame(r.page, page());
    touch(ACTION_UP, 4, 648, 64);
    assertTrue(page() instanceof Setup);
  }

  @Test
  public void gainSliderAndPersistenceAreExact() {
    a.drive.gain = 100;
    a.settings();
    View label = find(page(), "Vibration");
    assertTrue(label.performClick());
    assertNotNull(find(page(), "100%"));
    for (int expected : new int[] {101, 100}) {
      String key = (expected == 101 ? "Increase" : "Decrease") + " Vibration strength";
      assertTrue(find(page(), key).performClick());
      assertNotNull(find(page(), expected + "%"));
      assertEquals(expected, a.drive.gain);
      Drive copy = new Drive();
      Preferences.load(copy, a.getSharedPreferences("driving", 0));
      assertEquals(expected, copy.gain);
    }
  }

  private View find(View node, String text) {
    if (text.equals(node.getContentDescription())
        || node instanceof android.widget.TextView
            && text.contentEquals(((android.widget.TextView) node).getText())) return node;
    if (node instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) node;
      for (int i = 0; i < g.getChildCount(); i++) {
        View v = find(g.getChildAt(i), text);
        if (v != null) return v;
      }
    }
    return null;
  }
}
