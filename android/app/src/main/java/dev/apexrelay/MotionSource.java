package dev.apexrelay;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;

/** Prefer the platform's gyro + accelerometer fusion, without a magnetic north dependency. */
final class MotionSource implements SensorEventListener {
  private final MainActivity host;
  private final Drive drive;
  private final SensorManager sensors;
  private final Sensor accel, gyro, game;
  private final GravityFilter fallback = new GravityFilter();
  private final float[] matrix = new float[9];
  private final Handler handler = new Handler(Looper.getMainLooper());
  private boolean usingGame, usingRaw, received;
  private int rotation = -1;
  static final int PERIOD_US = 10_000;

  MotionSource(MainActivity host) {
    this.host = host;
    drive = host.drive;
    sensors = host.getSystemService(SensorManager.class);
    accel = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
    gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    game = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
  }

  boolean hasAccel() {
    return accel != null;
  }

  boolean hasFusion() {
    return game != null || (gyro != null && hasAccel());
  }

  boolean hasMotion() {
    return hasAccel() || hasFusion();
  }

  String description() {
    if (drive.touch) return "Touch steering";
    if (drive.gyro && hasFusion()) return "Gyro + accelerometer";
    return "Accelerometer";
  }

  private final Runnable onStartupTimeout = this::fallbackToRaw;

  private void fallbackToRaw() {
    if (!received && usingGame) {
      sensors.unregisterListener(this);
      usingGame = false;
      startRaw();
    }
  }

  void start() {
    stop();
    drive.resetMotion();
    if (drive.touch) return;
    if (drive.gyro && game != null) {
      usingGame = sensors.registerListener(this, game, PERIOD_US, 0);
      if (usingGame) {
        handler.postDelayed(onStartupTimeout, 800);
        return;
      }
    }
    startRaw();
  }

  private void startRaw() {
    if (accel == null || !sensors.registerListener(this, accel, PERIOD_US, 0)) {
      drive.touch = true;
      host.sensorNotice("Motion sensor unavailable. Touch steering is active.");
      return;
    }
    usingRaw = drive.gyro && gyro != null && sensors.registerListener(this, gyro, PERIOD_US, 0);
    if (drive.gyro && !usingRaw) host.sensorNotice("Gyroscope unavailable. Using accelerometer.");
  }

  void stop() {
    handler.removeCallbacks(onStartupTimeout);
    sensors.unregisterListener(this);
    usingRaw = usingGame = received = false;
    rotation = -1;
    fallback.reset();
  }

  @Override
  public void onSensorChanged(SensorEvent e) {
    if (!host.canDrive() || drive.touch) return;
    int screen = host.getWindowManager().getDefaultDisplay().getRotation();
    if (screen != rotation) {
      rotation = screen;
      drive.resetMotion();
      fallback.reset();
    }
    float[] a = e.values;
    if (usingGame) {
      if (e.sensor != game) return;
      SensorManager.getRotationMatrixFromVector(matrix, a);
      drive.gravity(matrix[6], matrix[7], matrix[8], screen, e.timestamp, true);
    } else if (usingRaw) {
      boolean updated =
          e.sensor == gyro
              ? fallback.gyro(a[0], a[1], a[2], e.timestamp)
              : e.sensor == accel && fallback.accel(a[0], a[1], a[2], e.timestamp);
      if (!updated) return;
      drive.gravity(fallback.x, fallback.y, fallback.z, screen, e.timestamp, true);
    } else if (e.sensor == accel) {
      drive.gravity(a[0], a[1], a[2], screen, e.timestamp, false);
    } else return;
    received = true;
    host.publish();
  }

  @Override
  public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
