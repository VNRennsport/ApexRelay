package dev.apexrelay;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26,32},qualifiers = "w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LegacyTouchTest {
  BoundaryTest b = new BoundaryTest();
  @Before public void start() { b.start(); }
  @After public void stop() { b.stop(); }

  @Test public void legacyLiftAndCancel() {
    for (boolean full : new boolean[]{true,false}) {
      b.playTouch(full);
      for (int action : new int[]{ACTION_UP, ACTION_CANCEL}) {
        b.event(ACTION_DOWN,10,700,290);
        b.event(ACTION_MOVE,10,700,155);
        assertEquals(1,b.a.drive.gas,0);
        assertNotEquals(0,b.r.output());
        b.send(b.make(b.now()-1,action,0,10,700,155));
        assertEquals(0,b.r.output());
        assertEquals(0,b.a.drive.pack());
      }
      b.a.home();
    }
  }
}
