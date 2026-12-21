package dev.apexrelay;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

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
  private long lastGame, lastAccel, startedAt;

  // Android timestamps use elapsed realtime. Only durations are translated to the
  // socket's nanoTime domain. Publishing a frame never re-dates a motion sample.
  private long usableAt, motionUntil, uiAt, uiUntil;
  private Link.Output output;
  private boolean contact;
  private long contactDown, lastTouch;
  private long rejectDownBefore, recoverAfter, firstNeutral, lastNeutral;
  private int neutralCount;

  private enum Phase {
    STOPPED,
    WAITING,
    ACTIVE,
    LOST,
    RESTART
  }

  private Phase phase = Phase.STOPPED;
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

  boolean running() {
    return phase != Phase.STOPPED;
  }

  boolean armed() {
    return phase == Phase.ACTIVE;
  }

  enum Warning {
    DELAY("Motion delayed", "Check your phone position."),
    MISSING("No motion signal", "Check grip or choose Touch."),
    ALIGN("Motion paused", "Release controls. Hold level."),
    HELP("Still paused", "Back, then Start Playing level."),
    RESTART("Restart steering", "Back, then Start Playing level."),
    RELEASE("Input paused", "Lift all fingers to continue.");
    final String title, hint;

    Warning(String title, String hint) {
      this.title = title;
      this.hint = hint;
    }
  }

  Warning warning() {
    long now = SystemClock.elapsedRealtimeNanos();
    check(now);
    if (phase == Phase.RESTART) return Warning.RESTART;
    if (phase == Phase.LOST) {
      if (contact || drive.touch) return Warning.RELEASE;
      return now - recoverAfter >= 2000 * Link.MS ? Warning.HELP : Warning.ALIGN;
    }
    if (phase == Phase.WAITING && now - startedAt >= 800 * Link.MS) return Warning.MISSING;
    if (armed() && !drive.touch && now - usableAt >= 120 * Link.MS) return Warning.DELAY;
    return null;
  }

  // An independently scheduled main-loop pulse also protects a stationary touch.
  // It never supplies sensor evidence or changes a shift deadline.
  private final Runnable pulse = this::heartbeat;

  private void heartbeat() {
    if (!running() || !host.canDrive()) return;
    frame();
    handler.postDelayed(pulse, 60);
  }

  void frame() {
    long now = SystemClock.elapsedRealtimeNanos();
    check(now);
    uiAt = now;
    uiUntil = System.nanoTime() + Link.EXPIRY;
    if (phase == Phase.LOST && drive.touch && !contact) rearm();
    publish();
  }

  private void arm() {
    phase = Phase.ACTIVE;
    output = new Link.Output(System.nanoTime());
  }

  private void rearm() {
    rejectDownBefore = SystemClock.uptimeMillis() + 1;
    arm();
  }

  // Android 13 added per-pointer cancellation, distinct from whole-stream ACTION_CANCEL.
  static boolean cancelledPointer(MotionEvent event) {
    return android.os.Build.VERSION.SDK_INT >= 33
        && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
  }

  // During a fault observe only the lifetime of the contact stream. No hit tests,
  // gear taps or pedal updates until its final UP/CANCEL and a fresh gesture.
  boolean accepts(MotionEvent event) {
    if (host.motion != this || !host.playing || (!running() && startedAt != 0)) return false;
    check(SystemClock.elapsedRealtimeNanos());
    int action = event.getActionMasked();
    long down = event.getDownTime();
    // Contact tracking belongs to this registration. A reused pointer ID alone
    // cannot identify a gesture. CANCEL may be synthesized with a new down time.
    if (action == MotionEvent.ACTION_CANCEL) {
      contact = false;
    } else {
      if (down < rejectDownBefore || event.getEventTime() < lastTouch) return false;
      if (action == MotionEvent.ACTION_DOWN) {
        contactDown = down;
        contact = true;
      } else if (!contact || down != contactDown) {
        return false;
      }
      lastTouch = event.getEventTime();
      if (action == MotionEvent.ACTION_UP) contact = false;
    }
    if (phase == Phase.LOST || phase == Phase.RESTART) {
      neutralCount = 0;
      return false;
    }
    return true;
  }

  private void inhibit() {
    if (output != null) output.invalidate();
    if (!drive.touch && drive.needsRestart()) host.restartRequired = true;
    phase = host.restartRequired ? Phase.RESTART : Phase.LOST;
    recoverAfter = SystemClock.elapsedRealtimeNanos();
    neutralCount = 0;
    fallback.reset();
    host.clearControls();
  }

  private void check(long now) {
    if (armed()
        && (now - uiAt >= Link.EXPIRY
            || (!drive.touch && now - usableAt >= Link.EXPIRY)
            || !output.active(System.nanoTime()))) inhibit();
  }

  void publish() {
    check(SystemClock.elapsedRealtimeNanos());
    if (!armed()) return;
    if (!output.offer(
        drive.pack(), System.nanoTime(), uiUntil, drive.touch ? uiUntil : motionUntil)) {
      inhibit();
      return;
    }
    if (host.link != null) host.link.attach(output);
  }

  private final Runnable onStartupTimeout = this::fallbackToRaw;

  private void fallbackToRaw() {
    if (running() && phase != Phase.RESTART && host.canDrive() && !received && usingGame) {
      sensors.unregisterListener(this);
      usingGame = false;
      startRaw();
    }
  }

  void start() {
    if (host.motion != this || !host.canDrive() || running()) return;
    phase = Phase.WAITING;
    startedAt = SystemClock.elapsedRealtimeNanos();
    rejectDownBefore = SystemClock.uptimeMillis();
    if (host.restartRequired) {
      phase = Phase.RESTART;
      return;
    }
    if (host.resumeRotation != -1 && !drive.touch) {
      rotation = host.resumeRotation;
      phase = Phase.LOST;
      recoverAfter = startedAt;
    } else drive.resetMotion();
    lastGame = lastAccel = 0;
    if (drive.touch) arm();
    heartbeat();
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
      host.sensorNotice("Motion unavailable. Choose Touch in Settings.");
      return;
    }
    usingRaw = drive.gyro && gyro != null && sensors.registerListener(this, gyro, PERIOD_US, 0);
    if (drive.gyro && !usingRaw) host.sensorNotice("Gyroscope unavailable. Using accelerometer.");
  }

  void stop() {
    if (host.playing && received && !drive.touch) {
      host.resumeRotation = rotation;
      host.restartRequired |= drive.needsRestart();
    }
    phase = Phase.STOPPED;
    if (output != null) output.invalidate();
    handler.removeCallbacks(pulse);
    handler.removeCallbacks(onStartupTimeout);
    sensors.unregisterListener(this);
    usingRaw = usingGame = received = false;
    rotation = -1;
    fallback.reset();
  }

  @Override
  public void onSensorChanged(SensorEvent e) {
    if (!running() || host.motion != this || !host.canDrive() || drive.touch) return;
    long now = SystemClock.elapsedRealtimeNanos();
    check(now);
    if (phase == Phase.RESTART
        || e == null
        || e.sensor == null
        || e.values == null
        || e.timestamp < startedAt
        || e.timestamp < recoverAfter
        || e.timestamp > now
        || now - e.timestamp >= Link.EXPIRY) return;
    int screen = host.getWindowManager().getDefaultDisplay().getRotation();
    if (screen != rotation) {
      if (received || phase == Phase.LOST) {
        host.restartRequired = true;
        inhibit();
        return;
      }
      rotation = screen;
      drive.resetMotion();
      fallback.reset();
    }
    float[] a = e.values;
    if (a.length < 3) {
      neutralCount = 0;
      return;
    }
    if (usingGame) {
      if (e.sensor != game || e.timestamp <= lastGame) return;
      if (!validVector(a)) {
        neutralCount = 0;
        return;
      }
      lastGame = e.timestamp;
      SensorManager.getRotationMatrixFromVector(matrix, a);
      measure(matrix[6], matrix[7], matrix[8], e.timestamp, true);
    } else if (usingRaw) {
      // The slow complementary correction can still look projectable long
      // after the accelerometer itself has lost the wheel plane.
      if (e.sensor == accel
          && received
          && !Float.isFinite(drive.fixedPose(a[0], a[1], a[2], screen))) {
        neutralCount = 0;
        return;
      }
      if (phase == Phase.LOST) {
        // During alignment inspect each measured gravity vector directly. Never
        // count predictions or a slowly decaying estimate as neutral evidence.
        if (e.sensor != accel || e.timestamp <= fallback.gravityTime()) return;
        fallback.reset();
      }
      boolean updated =
          e.sensor == gyro
              ? fallback.gyro(a[0], a[1], a[2], e.timestamp)
              : e.sensor == accel && fallback.accel(a[0], a[1], a[2], e.timestamp);
      if (!updated) {
        if (e.sensor == accel) neutralCount = 0;
        return;
      }
      if (now - fallback.gravityTime() >= Link.EXPIRY) return;
      measure(fallback.x, fallback.y, fallback.z, e.timestamp, true);
    } else if (e.sensor == accel) {
      if (e.timestamp <= lastAccel) return;
      lastAccel = e.timestamp;
      measure(a[0], a[1], a[2], e.timestamp, false);
    }
  }

  private void measure(float x, float y, float z, long time, boolean fused) {
    if (phase == Phase.LOST) {
      float pose = drive.fixedPose(x, y, z, rotation);
      // A working preferred sensor may be off-centre. Keep it selected.
      if (Float.isFinite(pose)) received = true;
      if (contact || !drive.nearCentre(pose)) {
        neutralCount = 0;
        return;
      }
      if (time - lastNeutral >= Link.EXPIRY) neutralCount = 0;
      if (neutralCount++ == 0) firstNeutral = time;
      lastNeutral = time;
      if (neutralCount < 3 || time - firstNeutral < 20 * Link.MS) return;
      drive.resumeAt(pose, time);
      rearm();
    } else {
      if (!drive.gravity(x, y, z, rotation, time, fused)) {
        neutralCount = 0;
        return;
      }
      if (phase == Phase.WAITING) {
        // A gesture begun before the first usable pose cannot start the car.
        float steering = drive.steering;
        host.clearControls();
        if (contact) {
          phase = Phase.LOST;
          recoverAfter = time;
        } else {
          drive.steering = steering;
          arm();
        }
      }
    }
    received = true;
    usableAt = usingRaw ? Math.min(time, fallback.gravityTime()) : time;
    long anchor = System.nanoTime();
    motionUntil = anchor + Link.EXPIRY - (SystemClock.elapsedRealtimeNanos() - usableAt);
    publish();
  }

  private static boolean validVector(float[] v) {
    // Android may omit the real component. Accuracy, if present, isn't part of the quaternion.
    float square = 0;
    for (int i = 0; i < Math.min(4, v.length); i++) square += v[i] * v[i];
    return Float.isFinite(square) && square <= 1.01f && (v.length == 3 || square >= .99f);
  }

  @Override
  public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
