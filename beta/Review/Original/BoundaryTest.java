package dev.apexrelay;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import android.hardware.*;
import android.os.*;
import android.view.*;
import java.lang.reflect.Field;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

// Characterization tests. Passing means the described behavior was observed.
@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35},qualifiers="w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BoundaryTest {
  MotionFaultTest r=new MotionFaultTest();
  MainActivity a;
  long down;
  @Before public void start(){r.setup();a=r.a;}
  @After public void stop(){r.stop();r.activity.pause().stop().destroy();}
  long now(){return SystemClock.uptimeMillis();}
  void step(int ms){ShadowSystemClock.advanceBy(ms,TimeUnit.MILLISECONDS);}
  void playTouch(boolean full){a.drive.touch=true;r.play(full);step(3);a.frame(r.page);}
  PointerCoords[] coords(float... triples){
    PointerCoords[] q=new PointerCoords[triples.length/3];
    for(int i=0;i<q.length;i++){
      q[i]=new PointerCoords();q[i].x=triples[3*i+1];q[i].y=triples[3*i+2];
      q[i].pressure=1;q[i].size=.5f;
    }
    return q;
  }
  MotionEvent make(long t,int action,int flags,float... triples){
    if(action==ACTION_DOWN) down=t;
    PointerProperties[] p=new PointerProperties[triples.length/3];
    for(int i=0;i<p.length;i++){
      p[i]=new PointerProperties();p[i].id=(int)triples[3*i];p[i].toolType=TOOL_TYPE_FINGER;
    }
    return MotionEvent.obtain(down,t,action,p.length,p,coords(triples),0,0,1,1,0,0,
       InputDevice.SOURCE_TOUCHSCREEN,flags);
  }
  void send(MotionEvent m){try{assertTrue(r.page.onTouchEvent(m));}finally{m.recycle();}}
  void event(int action,float... xyz){step(4);send(make(now(),action,0,xyz));}
  float px(){android.util.DisplayMetrics d=r.page.getResources().getDisplayMetrics();
    return FullScreen.perMm(d.xdpi,d.densityDpi);}
  void pending(){
    event(ACTION_DOWN,24,480,110);
    event(ACTION_POINTER_DOWN|(1<<8),24,480,110,3,220,110);
  }
  @Test public void indexTieAndChronology(){
    playTouch(true);
    for(boolean lead:new boolean[]{false,true})for(boolean rev:new boolean[]{false,true}){
      pending();
      float x=480+15*px(), y=220-10*px();
      float histA=480+2*px(),histB=lead?220:220-2*px();
      step(5);
      MotionEvent m=rev?make(now(),ACTION_MOVE,0,3,histB,110,24,histA,110):
          make(now(),ACTION_MOVE,0,24,histA,110,3,histB,110);
      step(8);
      m.addBatch(now(),rev?coords(3,y,110,24,x,110):coords(24,x,110,3,y,110),0);
      assertEquals(1,m.getHistorySize());send(m);
      System.out.printf("older qualifies alone=%b reversed=%b steer=%.3f wire=%d%n",
            lead,rev,a.drive.steering,(short)(r.output()>>48));
      assertEquals(lead||!rev?.6:-.4,a.drive.steering,.001);
      event(ACTION_CANCEL,24,x,110,3,y,110);
    }
  }
  @Test public void canceledPointerConsumesWheel(){
    playTouch(true);
    for(boolean jump:new boolean[]{false,true}){
      pending();step(4);
      send(make(now(),ACTION_POINTER_UP|(1<<8),FLAG_CANCELED,
        24,480,110,3,220+(jump?px():0),110));
      event(ACTION_MOVE,24,480+15*px(),110);
      System.out.printf("canceled moves=%b survivor steering=%.3f buttons=%d%n",jump,a.drive.steering,a.drive.buttons);
      assertEquals(jump?0:.6,a.drive.steering,.001);
      assertEquals(0,a.drive.buttons);
      event(ACTION_CANCEL,24,480,110);
    }
  }
  @Test public void oldTimeFinalUp(){
    for(boolean full:new boolean[]{false,true}){
      playTouch(full);
      event(ACTION_DOWN,10,700,290);
      event(ACTION_MOVE,10,700,150);
      assertTrue(a.drive.gas>.9f);
      send(make(now()-1,ACTION_UP,0,10,700,150));
      for(int i=0;i<20;i++){step(30);r.page.draw(r.canvas);}
      System.out.printf("older final UP full=%b gas at 600ms=%.3f%n",full,a.drive.gas);
      assertTrue((r.output()>>>32&65535)>59000);
      event(ACTION_CANCEL,10,700,150);assertEquals(0,r.output());a.home();
    }
  }
  @Test public void noDrawTap(){
    playTouch(true);
    event(ACTION_DOWN,0,610,120);event(ACTION_UP,0,610,120);
    java.lang.reflect.Method beat;
    try {
      beat=MotionSource.class.getDeclaredMethod("heartbeat");beat.setAccessible(true);
      for(int i=0;i<6;i++){step(60);beat.invoke(a.motion);}
    }catch(Exception e){throw new AssertionError(e);}
    assertEquals(2,r.output()&15);
    r.page.draw(r.canvas);assertEquals(0,r.output()&15);
  }
  @Test public void queuedTapCanReassertAfterDraw(){
    playTouch(true);
    event(ACTION_DOWN,0,610,120);event(ACTION_UP,0,610,120);
    long last=now();step(95);r.page.draw(r.canvas);assertEquals(0,r.output()&15);
    send(make(last+86,ACTION_DOWN,0,0,610,120));
    assertEquals(2,r.output()&15);
    r.page.draw(r.canvas);assertEquals(0,r.output()&15);
  }
  void raw(Sensor s,int ageMs,float x,float y,float z){
    SensorEvent e=ShadowSensorManager.createSensorEvent(3,s.getType());
    e.sensor=s;e.timestamp=SystemClock.elapsedRealtimeNanos()-ageMs*Link.MS;
    e.values[0]=x;e.values[1]=y;e.values[2]=z;a.motion.onSensorChanged(e);
  }
  @Test public void skewedRawStreams(){
    for(boolean skew:new boolean[]{false,true}){
      r.play(true);r.tick(810);
      assertTrue(r.manager.hasListener(a.motion,r.gyro));
      raw(r.accel,0,8.496f,4.905f,0);
      assertTrue(a.motion.armed());
      for(int i=1;i<=19;i++){
        step(10);
        if(!skew)raw(r.accel,2,8.496f,4.905f,0);
        raw(r.gyro,0,0,0,0);
        if(skew)raw(r.accel,2,8.496f,4.905f,0);
        a.frame(r.page);
      }
      System.out.printf("gyro first=%b armed=%b wire=%d warning=%s%n",skew,a.motion.armed(),(short)(r.output()>>48),a.motion.warning());
      assertEquals(!skew,a.motion.armed());
      if(skew)assertEquals(0,r.output());a.home();
    }
  }
  @Test public void skewedStartup(){
    r.play(true);r.tick(810);
    for(int i=0;i<100;i++){
      step(10);raw(r.gyro,0,0,0,0);raw(r.accel,2,9.81f,0,0);a.frame(r.page);
    }
    assertFalse(a.motion.armed());assertEquals(MotionSource.Warning.MISSING,a.motion.warning());
  }
  @Test public void rawEqualTimesCanCountTwoSensorTypesOnlyOnce(){
    r.play(true);r.tick(810);
    for(int i=0;i<40;i++){
      step(10);raw(r.gyro,0,0,0,.001f);raw(r.accel,0,9.81f,0,0);a.frame(r.page);
      assertTrue(a.motion.armed());
    }
  }
  long field(String name)throws Exception{
    Field f=MotionSource.class.getDeclaredField(name);f.setAccessible(true);return f.getLong(a.motion);
  }
  @Test public void crossedClocks()throws Exception{
    r.turn(true);
    step(181);a.frame(r.page);
    assertFalse(a.motion.armed());
    Thread.sleep(225);
    for(int i=0;i<3;i++){step(10);r.tilt(0);}
    System.out.printf("after 3 samples UI overdue %.1f ms, Android age %.1f ms, armed=%b%n",
        (System.nanoTime()-field("uiUntil"))/1e6,(SystemClock.elapsedRealtimeNanos()-field("uiAt"))/1e6,a.motion.armed());
    assertTrue(System.nanoTime()>field("uiUntil"));
    assertFalse(a.motion.armed());assertEquals(0,r.output());
    a.frame(r.page);
    for(int i=0;i<3;i++){step(10);r.tilt(0);}
    assertTrue(a.motion.armed());assertEquals(0,r.output());
  }
  @Test public void skewedPointerUpWithLiveMotion(){
    for(boolean full:new boolean[]{true,false}){
      a.drive.touch=false;a.drive.lock=170;a.drive.deadZone=0;a.drive.posture=Drive.AUTO;
      r.play(full);step(10);r.tilt(0);
      event(ACTION_DOWN,10,700,290);
      event(ACTION_POINTER_DOWN|(1<<8),10,700,290,4,80,290);
      event(ACTION_MOVE,10,700,230,4,80,235);
      step(4);
      MotionEvent batch=make(now(),ACTION_MOVE,0,10,700,190,4,80,220);
      step(2);batch.addBatch(now(),coords(10,700,155,4,80,212),0);
      send(batch);
      long moveTime=now();step(6);
      send(make(moveTime-1,ACTION_POINTER_UP,0,10,700,155,4,80,212));
      float early=a.drive.gas;
      event(ACTION_MOVE,4,80,197);
      event(ACTION_UP,4,80,197);
      for(int i=0;i<100;i++){step(10);r.tilt(0);a.frame(r.page);}
      System.out.printf("gyro full=%b afterPointerUp=%.3f gas1s=%.3f wireGas=%d brake=%.3f armed=%b%n",
        full,early,a.drive.gas,(r.output()>>>32)&65535,a.drive.brake,a.motion.armed());
      assertEquals(0,a.drive.brake,0);
      assertTrue(a.motion.armed());
      assertEquals(early,a.drive.gas,0);
      assertEquals(Math.round(early*65535),(r.output()>>>32)&65535);
      a.home();
    }
  }
}
