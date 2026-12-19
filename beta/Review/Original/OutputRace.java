package dev.apexrelay;

import java.util.concurrent.CyclicBarrier;

public final class OutputRace {
  static final int COUNT=10000;
  static final long t=12345*Link.MS, deadline=t+Link.EXPIRY;
  static final CyclicBarrier phase=new CyclicBarrier(2);
  static volatile Link.Output gen;
  static volatile boolean offered;
  static void sync(){try{phase.await();}catch(Exception e){throw new AssertionError(e);}}
  public static void main(String[] args)throws Exception {
    Thread producer=new Thread(()->{
      for(int i=0;i<COUNT;i++){
        sync();
        offered=gen.offer(-1L,deadline-1,deadline+10,deadline+10);
        sync();
      }
    });
    producer.setDaemon(true);producer.start();
    int decided=0,success=0;
    for(int i=0;i<COUNT;i++){
      gen=new Link.Output(t);
      if(!gen.offer(13,t,deadline,deadline))throw new AssertionError();
      sync();
      if((i&1)==0)gen.invalidate();
      else {
        long read=gen.read(deadline);
        if(read==0)decided++;
        else if(read!=-1L)throw new AssertionError("invalid sample");
      }
      sync();
      if(offered)success++;
      if((i&1)==0 && gen.read(deadline)!=0)throw new AssertionError("revived");
      if(gen.read(deadline+10)!=0 || gen.offer(23,t,deadline,deadline))
          throw new AssertionError("terminal state reversed");
    }
    producer.join();
    System.out.printf("%d races, %d offers won CAS, %d of 5000 deadline reads saw zero. No terminal reversal.%n",COUNT,success,decided);
    // If nobody retired the old sample, an overlapping offer can still win.
    Link.Output open=new Link.Output(t);
    if(!open.offer(33,deadline-1,deadline+100,deadline+100) || open.read(deadline+2)!=33)
      throw new AssertionError();
  }
}
