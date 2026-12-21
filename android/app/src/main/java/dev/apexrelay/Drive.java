package dev.apexrelay;

/** Device-independent steering output, preferences and wire quantization. */
final class Drive {
  static final int AUTO = 0, FACE_UP = 1, UPRIGHT = 2;
  static final int EITHER = 0, DOWN = 1, UP = 2;
  private static final int[] EXTRA = {270, 360, 540, 720, 900, 1080};
  static final int LAST_STEP = 179 + EXTRA.length;

  int lock = 170, deadZone = 2, gain = 75, posture = AUTO;
  int travel = 20, tapTenths = 5, tapMs = 250, gasDirection = EITHER, brakeDirection = EITHER;
  boolean invert, touch, gyro = true, full = true, tapShifts = true;
  float steering, gas, brake;
  int buttons;
  private float centre, angle, pitchY, pitchZ;
  private boolean ready;
  private long lastTime;

  static int degreesAt(int index) {
    return index < 180 ? Math.max(0, index) + 1 : EXTRA[Math.min(index, LAST_STEP) - 180];
  }

  static int stepFor(int degrees) {
    if (degrees <= 180) return Math.max(0, degrees - 1);
    for (int i = 0; i < EXTRA.length; i++) if (degrees <= EXTRA[i]) return i + 180;
    return LAST_STEP;
  }

  int effectiveDeadZone() {
    return Math.min(deadZone, lock - 1);
  }

  // Gravity projected onto the user's steering plane. A landscape device may
  // have a native portrait or landscape display. All axes here are in device
  // coordinates, with +Z pointing out of the screen.
  void gravity(float x, float y, float z, int rotation, long time, boolean fused) {
    if (touch) return;
    float norm = (float) Math.sqrt(x * x + y * y + z * z);
    if (!Float.isFinite(norm) || norm < .1f) return;
    float right, up;
    switch (rotation) {
      // Surface.ROTATION_90 has the phone's native +X pointing up.
      case 1:
        right = -y;
        up = x;
        break;
      case 2:
        right = -x;
        up = -y;
        break;
      case 3:
        right = y;
        up = -x;
        break;
      default:
        right = x;
        up = y;
    }
    right /= norm;
    up /= norm;
    z /= norm;
    float dt = lastTime == 0 ? .01f : Math.max(.001f, Math.min(.1f, (time - lastTime) * 1e-9f));
    float yz = (float) Math.hypot(up, z);
    if (!ready) {
      pitchY = 1;
      pitchZ = 0;
      if (posture == FACE_UP) {
        pitchY = 0;
        pitchZ = 1;
      } else if (posture == AUTO && yz > .2f) {
        pitchY = Math.abs(up) / yz;
        pitchZ = Math.abs(z) / yz;
      }
    } else if (posture == AUTO
        && Math.abs(right) < .35f
        && yz > .8f
        && Math.abs(wrap(angle)) < 30
        && (up * pitchY + z * pitchZ) > -.05f) {
      // Follow a change of grip close to level without ever learning a held
      // steering angle as the new zero. Freeze the plane through large turns.
      float rate = (float) (1 - Math.exp(-dt / .12));
      pitchY += (up / yz - pitchY) * rate;
      pitchZ += (z / yz - pitchZ) * rate;
      float length = (float) Math.hypot(pitchY, pitchZ);
      pitchY /= length;
      pitchZ /= length;
    }
    float vertical = up * pitchY + z * pitchZ;
    if (right * right + vertical * vertical < .04f) return;
    float raw = (float) Math.toDegrees(Math.atan2(-right, vertical));
    if (!ready) {
      angle = raw;
      ready = true;
    } else {
      // Unwrap before filtering. A move from +179 to -179 is a 2 degree turn.
      float alpha = (float) (1 - Math.exp(-dt / (fused ? .006 : .021)));
      angle += wrap(raw - angle) * alpha;
    }
    lastTime = time;
    float delta = angle - centre;
    int dead = effectiveDeadZone();
    float value = unit((Math.abs(delta) - dead) / (lock - dead));
    steering = (invert ? -1 : 1) * Math.copySign(value, delta);
  }

  static float wrap(float a) {
    return ((a + 180) % 360 + 360) % 360 - 180;
  }

  static float unit(float x) {
    return Math.min(1, Math.max(0, x));
  }

  void center() {
    centre = angle;
    steering = 0;
  }

  void resetMotion() {
    ready = false;
    lastTime = 0;
    angle = centre = steering = 0;
  }

  void reset() {
    resetMotion();
    gas = brake = 0;
    buttons = 0;
  }

  long pack() {
    return ((long) Math.round(steering * 32767) << 48)
        | ((long) Math.round(gas * 65535) << 32)
        | ((long) Math.round(brake * 65535) << 16)
        | (buttons & 15);
  }
}
