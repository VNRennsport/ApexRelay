package dev.apexrelay;

import static org.junit.Assert.*;

import org.junit.Test;

public class OutputTest {
  private static final long START = 500 * Link.MS;

  @Test
  public void freshUIIsNotFreshMotion() {
    Link.Output out = new Link.Output(START);
    long stop = START + 180 * Link.MS;
    for (int i = 0; i < 180; i++) {
      long t = START + i * Link.MS;
      assertTrue(out.offer(-1L, t, t + Link.EXPIRY, stop));
      assertEquals(-1L, out.read(t));
    }
    assertEquals(0, out.read(stop));
    assertFalse(out.offer(-1L, stop, stop + Link.EXPIRY, stop + Link.EXPIRY));
  }

  @Test
  public void freshMotionIsNotFreshUI() {
    Link.Output out = new Link.Output(START);
    long end = START + Link.EXPIRY;
    assertTrue(out.offer(17, end - 1, end, end + Link.EXPIRY));
    assertEquals(17, out.read(end - 1));
    assertFalse(out.offer(43, end, end + Link.EXPIRY, end + Link.EXPIRY));
    assertEquals(0, out.read(end));
  }

  @Test
  public void oldProducerCannotRevive() {
    Link link = new Link("123456", null, null);
    Link.Output old = new Link.Output(START);
    link.attach(old);
    assertTrue(old.offer(5, START, START + Link.EXPIRY, START + Link.EXPIRY));
    assertEquals(5, link.safeControls(START));
    old.invalidate();
    Link.Output next = new Link.Output(START);
    link.attach(next);
    assertFalse(old.offer(9, START, START + Link.EXPIRY, START + Link.EXPIRY));
    assertEquals(0, link.safeControls(START));
    assertTrue(next.offer(6, START, START + Link.EXPIRY, START + Link.EXPIRY));
    assertEquals(6, link.safeControls(START));
    link.close();
    assertEquals(0, link.safeControls(START));
  }
}
