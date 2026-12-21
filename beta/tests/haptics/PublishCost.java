package dev.apexrelay;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

// Supplemental single-thread HotSpot estimate. No claims about Android object layout or timings.
public class PublishCost {
  public static void main(String[] args) throws Exception {
    Link link = new Link("123456", null, null);
    ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    long tid = Thread.currentThread().getId();
    final int count = 50000;
    System.out.println("trial,count,ns_per_publish_and_read,bytes_per_pair");
    for (int trial = -8; trial < 15; trial++) {
      /*INIT*/
      long bytes = bean.getThreadAllocatedBytes(tid);
      long start = System.nanoTime();
      for (int i = 1; i <= count; i++) {
        /*PUBLISH*/
        if (link.safeControls(System.nanoTime()) != i) throw new AssertionError("lost input");
      }
      long elapsed = System.nanoTime() - start;
      long allocated = bean.getThreadAllocatedBytes(tid) - bytes;
      if (trial >= 0) System.out.println(trial + "," + count + "," + (elapsed / (double) count) + "," + (allocated / (double) count));
    }
    link.close();
  }
}
