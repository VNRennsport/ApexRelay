package dev.apexrelay;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DashboardTest {
  private MainActivity a;
  private Link startup;

  @org.junit.After
  public void stopNetwork() {
    if (startup != null) startup.close();
    if (a != null && a.link != null) a.link.close();
  }

  private Dashboard v;

  @Before
  public void init() throws Exception {
    a = Robolectric.buildActivity(MainActivity.class).setup().get();
    startup = a.link;
    a.drive.full = false;
    a.play();
    v = (Dashboard) ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
    a.drive.touch = false;
  }

  void capture(View view, int w, int h, String name) throws Exception {
    view.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    view.layout(0, 0, w, h);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    view.draw(new Canvas(b));
    File folder = new File("build/screens");
    folder.mkdirs();
    try (FileOutputStream stream = new FileOutputStream(new File(folder, name + ".png"))) {
      assertTrue(b.compress(Bitmap.CompressFormat.PNG, 100, stream));
    }
  }

  @Test
  public void layouts() throws Exception {
    capture(v, 1600, 800, "ready");
    capture(v, 646, 400, "small");
    a.link = new Link("123456", null, null);
    a.drive.steering = .55f;
    a.drive.gas = .78f;
    a.drive.brake = .15f;
    a.link.state = new Link.State(System.nanoTime(), 155, 1, 3, 6, "192.168.42.101");
    capture(v, 1800, 800, "example");
    a.drive.touch = true;
    capture(v, 800, 400, "touch");
    a.settings();
    assertTrue(((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0) instanceof Setup);
    a.finishSetup();
    assertFalse(a.panel);
    a.pairing();
    assertTrue(ShadowDialog.getLatestDialog().isShowing());
  }

  private void event(int action, float... xy) {
    int n = xy.length / 2;
    MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[n];
    MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[n];
    for (int i = 0; i < n; i++) {
      props[i] = new MotionEvent.PointerProperties();
      props[i].id = i;
      coords[i] = new MotionEvent.PointerCoords();
      coords[i].x = xy[i * 2];
      coords[i].y = xy[i * 2 + 1];
    }
    MotionEvent e = MotionEvent.obtain(0, 1, action, n, props, coords, 0, 0, 1, 1, 0, 0, 0, 0);
    assertTrue(v.onTouchEvent(e));
    e.recycle();
  }

  @Test
  public void pedalsShiftsAndRelease() throws Exception {
    capture(v, 800, 400, "before");
    event(0, 700, 160);
    event(5 | (1 << 8), 700, 160, 100, 240);
    assertEquals(1f, a.drive.gas, 0);
    assertEquals(.48f, a.drive.brake, .01f);
    event(5 | (2 << 8), 700, 160, 100, 240, 702, 120);
    assertEquals(2, a.drive.buttons);
    event(6 | (1 << 8), 700, 190, 100, 240, 702, 120);
    assertEquals(0, a.drive.brake, 0);
    assertEquals(.83f, a.drive.gas, .01f);
    event(3, 700, 190);
    assertEquals(0L, a.drive.pack());
    a.drive.touch = true;
    event(0, 290, 220);
    assertEquals(-1f, a.drive.steering, 0);
    event(2, 455, 230);
    assertEquals(.5f, a.drive.steering, 0);
    event(1, 455, 230);
    assertEquals(0L, a.drive.pack());
    event(0, 100, 110);
    assertEquals(1, a.drive.buttons);
    a.onWindowFocusChanged(false);
    assertEquals(0L, a.drive.pack());
  }
}
