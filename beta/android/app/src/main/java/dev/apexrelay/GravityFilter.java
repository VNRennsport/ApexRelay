package dev.apexrelay;

/**
 * Complementary filter for hardware with a gyro but no Android game rotation vector. Track the unit
 * gravity vector in the rotating phone frame, slowly correcting drift with trustworthy
 * accelerometer samples.
 */
final class GravityFilter {
  float x, y, z;
  private long lastGyro, lastAccel;
  boolean initialized;

  long gravityTime() {
    return lastAccel;
  }

  void reset() {
    lastGyro = lastAccel = 0;
    initialized = false;
  }

  boolean accel(float ax, float ay, float az, long time) {
    if (time <= lastAccel || time < lastGyro) return false;
    float length = (float) Math.sqrt(ax * ax + ay * ay + az * az);
    if (!Float.isFinite(length) || length < 7.5f || length > 12f) return false;
    float dt = (time - lastAccel) * 1e-9f;
    boolean gyroFresh = lastGyro != 0 && Math.abs(time - lastGyro) < 120_000_000L;
    float factor =
        (!initialized || dt > .3f)
            ? 1
            : (float) (1 - Math.exp(-Math.max(.001f, dt) / (gyroFresh ? .35 : .018)));
    x += (ax / length - x) * factor;
    y += (ay / length - y) * factor;
    z += (az / length - z) * factor;
    lastAccel = time;
    initialized = true;
    normalize();
    return true;
  }

  boolean gyro(float wx, float wy, float wz, long time) {
    if (time <= lastGyro || time < lastAccel) return false;
    double speed = Math.sqrt(wx * wx + wy * wy + wz * wz);
    if (!Double.isFinite(speed)) return false;
    float dt = (time - lastGyro) * 1e-9f;
    boolean skip = lastGyro == 0 || !initialized || dt <= 0 || dt > .1f;
    lastGyro = time;
    // A stationary gyro is available, but it supplies no new absolute gravity.
    if (skip || speed < 1e-6) return false;
    // Exact rotation through -omega*dt, including simultaneous changes of pitch.
    double c = Math.cos(speed * dt), s = Math.sin(speed * dt) / speed;
    double projection = (x * wx + y * wy + z * wz) * (1 - c) / (speed * speed);
    float vx = (float) (x * c + (y * wz - z * wy) * s + wx * projection);
    float vy = (float) (y * c + (z * wx - x * wz) * s + wy * projection);
    float vz = (float) (z * c + (x * wy - y * wx) * s + wz * projection);
    x = vx;
    y = vy;
    z = vz;
    normalize();
    return true;
  }

  private void normalize() {
    float n = (float) Math.sqrt(x * x + y * y + z * z);
    if (n < .01f) {
      reset();
      return;
    }
    x /= n;
    y /= n;
    z /= n;
  }
}
