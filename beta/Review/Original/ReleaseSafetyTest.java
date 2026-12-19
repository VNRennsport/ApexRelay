package dev.apexrelay;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import android.view.MotionEvent;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

// Safety oracle. This deliberately fails on B2. Uses helpers from BoundaryTest only.
// Gradle --tests dev.apexrelay.ReleaseSafetyTest selects these checks in isolation.
@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35},qualifiers="w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReleaseSafetyTest {
  final BoundaryTest b=new BoundaryTest();
  @Before public void start(){b.start();}
  @After public void stop(){b.stop();}

  private void assertRelease(boolean full,int offset){
    MainActivity a=b.a;
    MotionFaultTest r=b.r;
    a.drive.lock=170;a.drive.deadZone=0;a.drive.posture=Drive.AUTO;
    r.play(full);b.step(10);r.tilt(0);
    b.event(ACTION_DOWN,10,700,290);
    b.event(ACTION_POINTER_DOWN|(1<<8),10,700,290,4,80,290);
    b.event(ACTION_MOVE,10,700,230,4,80,235);
    b.step(4);
    MotionEvent move=b.make(b.now(),ACTION_MOVE,0,10,700,190,4,80,220);
    b.step(2);move.addBatch(b.now(),b.coords(10,700,155,4,80,212),0);b.send(move);
    long stamp=b.now();
    assertEquals(65535,(r.output()>>>32)&65535);
    float brake=a.drive.brake;
    assertTrue(brake>0);
    b.step(6);
    b.send(b.make(stamp+offset,ACTION_POINTER_UP,0,10,700,155,4,80,212));
    long onLift=(r.output()>>>32)&65535;
    assertEquals(brake,a.drive.brake,.001f);
    b.event(ACTION_MOVE,4,80,197);
    b.event(ACTION_UP,4,80,197);
    for(int i=0;i<100;i++){b.step(10);r.tilt(0);a.frame(r.page);}
    assertTrue(a.motion.armed());
    assertEquals("gas remained after both contacts ended",0,(r.output()>>>32)&65535);
    assertEquals("gas remained on pointer lift",0,onLift);
    assertEquals("brake or shift remained",0,r.output()&0xffffffffL);
  }
  @Test public void fullEarlier(){assertRelease(true,-1);}
  @Test public void dashboardEarlier(){assertRelease(false,-1);}
  @Test public void fullEqual(){assertRelease(true,0);}
  @Test public void dashboardEqual(){assertRelease(false,0);}
  @Test public void fullLater(){assertRelease(true,1);}
  @Test public void dashboardLater(){assertRelease(false,1);}
}
