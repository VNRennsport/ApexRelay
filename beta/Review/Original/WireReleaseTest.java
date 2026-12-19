package dev.apexrelay;

import static android.view.MotionEvent.*;
import static org.junit.Assert.*;
import android.view.MotionEvent;
import java.net.*;
import java.nio.ByteBuffer;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

// Run on loopback without other users of UDP 40193. Assert packet validity.
// Print the result so the same test can characterize B1 and B2.
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w800dp-h400dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WireReleaseTest {
  @Test public void ordinaryUp() throws Exception {streamAfterRelease(false);}
  @Test public void earlierUp() throws Exception {streamAfterRelease(true);}
  private void streamAfterRelease(boolean skew) throws Exception {
      BoundaryTest b=new BoundaryTest();
      b.start();
      MotionFaultTest r=b.r; MainActivity a=r.a;
      a.link.close();
      InetAddress pc=InetAddress.getByName("127.0.0.1"),phone=InetAddress.getByName("127.0.0.2");
      Link.Codec verifier=new Link.Codec("123456");
      try(DatagramSocket peer=new DatagramSocket(Link.PORT,pc)){
        peer.setSoTimeout(2000);
        ByteBuffer buf=ByteBuffer.allocate(40);
        DatagramPacket pkt=new DatagramPacket(buf.array(),40);
        a.link=new Link("123456",pc,phone);
        a.drive.lock=170;a.drive.deadZone=0;a.drive.posture=Drive.AUTO;
        r.play(true);
        // Warm native graphics, time and MotionEvent paths before measuring on the JVM.
        b.step(10);r.tilt(0);b.event(ACTION_DOWN,10,700,290);
        b.event(ACTION_MOVE,10,700,155);b.event(ACTION_CANCEL,10,700,155);
        a.home();r.play(true);
        verifier.write(buf,'B',234,0,0);assertTrue(verifier.verify(buf.array()));
        Thread udp=new Thread(a.link);
        udp.start();
        try {
          peer.receive(pkt);
          assertTrue(verifier.verify(pkt.getData()));assertEquals('H',buf.get(3));
          a.frame(r.page);b.step(10);r.tilt(0);
          b.event(ACTION_DOWN,10,700,290);
          b.event(ACTION_POINTER_DOWN|(1<<8),10,700,290,4,80,290);
          b.event(ACTION_MOVE,10,700,230,4,80,235);
          b.step(4);
          MotionEvent batch=b.make(b.now(),ACTION_MOVE,0,10,700,190,4,80,220);
          b.step(2);batch.addBatch(b.now(),b.coords(10,700,155,4,80,212),0);b.send(batch);
          long move=b.now();
          verifier.write(buf,'B',234,0,0);peer.send(pkt);
          int full=0,zero=0;
          for(int i=1;i<=41;i++){
            peer.receive(pkt);assertTrue(verifier.verify(buf.array()));assertEquals('I',buf.get(3));
            assertEquals(234,buf.getLong(4));assertEquals(i,buf.getInt(12));
            int gas=Short.toUnsignedInt(buf.getShort(18));
            if(i==1){
              assertEquals(65535,gas);
              b.step(6);b.send(b.make(move+(skew?-1:1),ACTION_POINTER_UP,0,10,700,155,4,80,212));
              b.event(ACTION_MOVE,4,80,197);b.event(ACTION_UP,4,80,197);
            }
            if(i>=12){
              if(gas==65535)full++;else if(gas==0)zero++;else fail("partial gas");
              assertEquals(0,buf.getShort(20));assertEquals(0,buf.getShort(22));
            }
            b.step(10);r.tilt(0);a.frame(r.page);assertTrue("disarmed at seq="+i+" "+a.motion.warning(),a.motion.armed());
            verifier.write(buf,'F',234,i,((long)i<<32)|0x00010000L);peer.send(pkt);
          }
          System.out.printf("UP offset=%+dms, signed input seq 12-41 fullGas=%d zeroGas=%d%n",
             skew?-1:1,full,zero);
          if(!skew) assertEquals(30,zero);
        } finally {a.link.close();udp.join(1500);}
      } finally {b.stop();}
  }
}
