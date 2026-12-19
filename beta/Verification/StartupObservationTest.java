package dev.apexrelay;
import static org.junit.Assert.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.util.ReflectionHelpers;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35},qualifiers="w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StartupObservationTest {
  @Test public void startupObservation() {
    BoundaryTest b = new BoundaryTest();
    b.start();
    try {
      b.step(500);
      b.a.drive.touch=true;
      long start=b.now();
      b.r.play(true);
      long cutoff=ReflectionHelpers.getField(b.a.motion,"rejectDownBefore");
      System.out.println("IR-03 observation: start="+start+" now="+b.now()+" cutoff="+cutoff+" delta="+(cutoff-start));
      assertTrue(b.a.motion.armed());
      assertEquals(0,b.r.output());
    } finally { b.stop(); }
  }
}
