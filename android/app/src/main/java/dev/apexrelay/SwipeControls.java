package dev.apexrelay;

/**
 * Per-finger gesture state. All distances are in millimetres and times in monotonic milliseconds.
 * Each finger keeps its original side after crossing.
 */
final class SwipeControls {
  private static final int NONE = 0, PEDAL = 1, WHEEL = 2;

  private static final class Finger {
    int mode;
    boolean held, right, moved;
    float x, y, amount;
    long down;
  }

  private final Drive d;
  private final Finger[] fingers = new Finger[32];
  private final long[] releaseAt = new long[2];

  SwipeControls(Drive d) {
    this.d = d;
    for (int i = 0; i < fingers.length; i++) fingers[i] = new Finger();
  }

  void begin(int id, boolean right, float x, float y, long time) {
    Finger f = fingers[id];
    f.held = true;
    f.moved = false;
    f.right = right;
    f.x = x;
    f.y = y;
    f.down = time;
    f.mode = NONE;
    f.amount = 0;
  }

  void move(int id, float x, float y) {
    Finger f = fingers[id];
    if (!f.held) return;
    float dx = x - f.x, dy = y - f.y;
    float threshold = Math.min(d.tapTenths * .1f, d.travel * .5f);
    if (dx * dx + dy * dy > threshold * threshold) f.moved = true;
    if (!f.moved) return;
    if (f.mode == NONE) {
      if (d.touch && Math.abs(dx) > Math.abs(dy)) f.mode = WHEEL;
      else if (Math.abs(dy) > threshold) f.mode = PEDAL;
    }
    if (f.mode == WHEEL) {
      f.amount = (d.invert ? -1 : 1) * Math.max(-1, Math.min(1, dx / 25));
    } else if (f.mode == PEDAL) {
      int direction = f.right ? d.gasDirection : d.brakeDirection;
      float travel = direction == Drive.UP ? -dy : direction == Drive.DOWN ? dy : Math.abs(dy);
      // No trigger below the tap threshold. Full stroke stays at exactly d.travel.
      f.amount = Drive.unit(travel / d.travel);
    }
  }

  void end(int id, long time) {
    Finger f = fingers[id];
    if (f.held && d.tapShifts && !f.moved && time >= f.down && time - f.down <= d.tapMs)
      releaseAt[f.right ? 1 : 0] = time + 90;
    f.held = false;
  }

  void apply(long now) {
    d.gas = d.brake = 0;
    if (d.touch) d.steering = 0;
    for (Finger f : fingers) {
      if (!f.held) continue;
      if (f.mode == PEDAL) {
        if (f.right) d.gas = Math.max(d.gas, f.amount);
        else d.brake = Math.max(d.brake, f.amount);
      } else if (f.mode == WHEEL && d.touch) d.steering = f.amount;
    }
    d.buttons = (now < releaseAt[0] ? 1 : 0) | (now < releaseAt[1] ? 2 : 0);
  }

  void cancel() {
    for (Finger f : fingers) f.held = false;
    releaseAt[0] = releaseAt[1] = 0;
    apply(0);
  }
}
