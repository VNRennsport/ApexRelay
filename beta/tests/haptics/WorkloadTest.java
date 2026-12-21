package dev.apexrelay;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.*;
import android.hardware.*;
import android.os.*;
import android.view.*;
import java.io.*;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WorkloadTest {
  private Object bean;
  private Method allocation;

  long allocated() throws Exception {
    return ((Number) allocation.invoke(bean, Thread.currentThread().getId())).longValue();
  }

  // Host-JVM proxy only. Unmodified app under simulated 100 Hz motion, 60 Hz redraw,
  // 50 Hz feedback. Time each callback, not generation of stimuli or file output.
  @Test
  public void measure() throws Exception {
    bean =
        Class.forName("java.lang.management.ManagementFactory")
            .getMethod("getThreadMXBean")
            .invoke(null);
    allocation =
        Class.forName("com.sun.management.ThreadMXBean")
            .getMethod("getThreadAllocatedBytes", long.class);
    Method pulse = null;
    try {
      pulse = MotionSource.class.getDeclaredMethod("heartbeat");
      pulse.setAccessible(true);
    } catch (NoSuchMethodException none) {
    }
    ShadowSensorManager mgr =
        shadowOf(RuntimeEnvironment.getApplication().getSystemService(SensorManager.class));
    Sensor game = ShadowSensor.newInstance(Sensor.TYPE_GAME_ROTATION_VECTOR);
    mgr.addSensor(game);
    MainActivity a =
        Robolectric.buildActivity(MainActivity.class).setup().windowFocusChanged(true).get();
    if (a.link != null) a.link.close();
    a.link = new Link("123456", null, null);
    shadowOf(a.getWindowManager().getDefaultDisplay()).setRotation(Surface.ROTATION_90);
    shadowOf(a.getSystemService(Vibrator.class)).setHasAmplitudeControl(true);
    a.motor = new Haptics(a);
    a.drive.full = true;
    a.drive.gyro = true;
    a.drive.touch = false;
    a.drive.gain = 100;
    a.drive.deadZone = 0;
    a.drive.lock = 170;
    a.play();
    SensorEvent e = ShadowSensorManager.createSensorEvent(4, Sensor.TYPE_GAME_ROTATION_VECTOR);
    e.sensor = game;
    e.values[1] = (float) -Math.sqrt(.5);
    e.values[3] = (float) Math.sqrt(.5);
    View page = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
    page.measure(
        View.MeasureSpec.makeMeasureSpec(800, 1073741824),
        View.MeasureSpec.makeMeasureSpec(400, 1073741824));
    page.layout(0, 0, 800, 400);
    Canvas c = new Canvas(Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888));
    File out = new File("build/workload.csv");
    try (PrintWriter log = new PrintWriter(out)) {
      log.println("block,kind,ns,bytes");
      // 15 s virtual warmup, three 15 s measured blocks. Host time is independent.
      int last = 0;
      for (int i = 0; i < 18000; i++) {
        int block = i / 4500, ms = i * 10 / 3;
        if (ms != last) ShadowSystemClock.advanceBy(ms - last, TimeUnit.MILLISECONDS);
        last = ms;
        if (i % 6 == 0)
          a.link.state =
              new Link.State(System.nanoTime(), (i % 30 == 0 ? 166 : 44), 1, 3, 1, "usb");
        if (i % 3 == 0) {
          e.timestamp = SystemClock.elapsedRealtimeNanos();
          long b = allocated(), s = System.nanoTime();
          a.motion.onSensorChanged(e);
          long dt = System.nanoTime() - s, mem = allocated() - b;
          if (block > 0) log.println(block + ",sensor," + dt + "," + mem);
        }
        if (i % 18 == 0) {
          long b = allocated(), s = System.nanoTime();
          if (pulse != null) pulse.invoke(a.motion);
          long dt = System.nanoTime() - s, mem = allocated() - b;
          if (block > 0) log.println(block + ",heartbeat," + dt + "," + mem);
        }
        if (i % 5 == 0) {
          long b = allocated(), s = System.nanoTime();
          page.draw(c);
          long dt = System.nanoTime() - s, mem = allocated() - b;
          if (block > 0) log.println(block + ",draw," + dt + "," + mem);
        }
        if (i % 3 == 0) {
          long b = allocated(), s = System.nanoTime();
          a.link.safeControls(s);
          long dt = System.nanoTime() - s, mem = allocated() - b;
          if (block > 0) log.println(block + ",read," + dt + "," + mem);
        }
      }
    } finally {
      a.home();
      a.link.close();
    }
  }
}
