package dev.apexrelay;

import java.net.*;
import java.nio.ByteBuffer;
import java.security.*;
import java.security.spec.AlgorithmParameterSpec;
import java.util.concurrent.*;
import javax.crypto.*;

// A test-only JCA wrapper blocks the first input signature. The same SunJCE
// implementation supplies all tags. This runs in an isolated desktop JVM.
public class SendWindow {
  static final CountDownLatch signing = new CountDownLatch(1), resume = new CountDownLatch(1);
  public static final class BlockOnce extends MacSpi {
    final Mac mac;
    public BlockOnce() throws Exception { mac = Mac.getInstance("HmacSHA256", "SunJCE"); }
    protected int engineGetMacLength(){return mac.getMacLength();}
    protected void engineInit(Key key, AlgorithmParameterSpec spec)
        throws InvalidKeyException, InvalidAlgorithmParameterException {mac.init(key,spec);}
    protected void engineUpdate(byte b){mac.update(b);}
    protected void engineUpdate(byte[] b,int off,int n){
      if(n==24 && b[off+3]=='I' && signing.getCount()>0) {
        signing.countDown();
        try {
          if(!resume.await(3,TimeUnit.SECONDS))throw new AssertionError("latch");
        } catch(InterruptedException e){throw new AssertionError(e);}
      }
      mac.update(b,off,n);
    }
    protected byte[] engineDoFinal(){return mac.doFinal();}
    protected void engineReset(){mac.reset();}
  }
  static final long bits = 0x0000ffff00000002L;
  static final String key = "123456";
  public static void main(String[] args) throws Exception {
    InetAddress pc = InetAddress.getByName("127.0.0.1"), phone = InetAddress.getByName("127.0.0.2");
    Link.Codec verifier = new Link.Codec(key);
    Provider blocker = new Provider("Pause","1.0","test delay") {};
    blocker.put("Mac.HmacSHA256",BlockOnce.class.getName());
    Security.insertProviderAt(blocker,1);
    try(DatagramSocket peer = new DatagramSocket(Link.PORT,pc);
        Link link = new Link(key,pc,phone)){
      peer.setSoTimeout(2500);
      new Thread(link).start();
      ByteBuffer buf=ByteBuffer.allocate(40);
      DatagramPacket packet=new DatagramPacket(buf.array(),40);
      peer.receive(packet);
      if(buf.get(3)!='H'||!verifier.verify(buf.array())) throw new AssertionError();
      long t=System.nanoTime();
      Link.Output out=new Link.Output(t);
      if(!out.offer(bits,t,t+Link.EXPIRY,t+Link.EXPIRY)) throw new AssertionError();
      link.attach(out);
      verifier.write(buf,'B',234,0,0);
      peer.send(packet);
      if(!signing.await(1,TimeUnit.SECONDS)) throw new AssertionError("signing did not start");
      if(args.length==0) out.invalidate();
      else {
        long delay = t+Link.EXPIRY+2*Link.MS-System.nanoTime();
        if(delay>0) TimeUnit.NANOSECONDS.sleep(delay);
      }
      long safe=link.safeControls(System.nanoTime());
      if(safe!=0) throw new AssertionError("generation still live");
      System.out.printf("%s safe=0 at %.2f ms%n",args.length==0?"invalidate":"expiry",(System.nanoTime()-t)/1e6);
      resume.countDown();
      for(int i=1;i<=2;i++){
        peer.receive(packet);
        if(!verifier.verify(buf.array())||buf.get(3)!='I'||buf.getInt(12)!=i
            ||buf.getLong(4)!=234) throw new AssertionError("bad frame");
        long payload=buf.getLong(16);
        System.out.printf("received valid input seq=%d bits=%016x at %.2f ms%n",i,payload,(System.nanoTime()-t)/1e6);
        if(payload!=(i==1?bits:0L))throw new AssertionError("unexpected trace");
      }
    } finally {resume.countDown(); Security.removeProvider("Pause");}
  }
}
