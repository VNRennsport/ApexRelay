package dev.apexrelay;

import android.content.Context;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** All calls run on the UI thread. Never leave a repeating vibration behind. */
final class Haptics {
  private final Vibrator motor;
  final boolean available, amplitude;
  private long next, until;
  private int last;

  Haptics(Context context) {
    motor = context.getSystemService(Vibrator.class);
    available = motor != null && motor.hasVibrator();
    amplitude = available && motor.hasAmplitudeControl();
  }

  void stop() {
    if (available && last != 0) motor.cancel();
    last = 0;
    next = until = 0;
  }

  void test(int gain) {
    stop();
    if (!available || gain == 0) return;
    int level = Math.min(255, Math.max(1, Math.round(200 * gain / 100f)));
    motor.vibrate(
        VibrationEffect.createOneShot(165, amplitude ? level : VibrationEffect.DEFAULT_AMPLITUDE));
    last = level;
  }

  void apply(int value, int gain) {
    if (!available) return;
    int strength = Math.min(255, Math.round(value * gain / 100f));
    if (strength < 9) {
      stop();
      return;
    }
    long now = SystemClock.elapsedRealtime();
    if (now < next) return;
    if (amplitude) {
      if (now < until - 25 && Math.abs(last - strength) < 12) return;
      motor.vibrate(VibrationEffect.createOneShot(72, strength));
      until = now + 72;
      next = now + 22;
    } else {
      // A fixed-power motor conveys intensity by pulse duration and spacing.
      motor.vibrate(
          VibrationEffect.createOneShot(
              10 + strength * 50 / 255, VibrationEffect.DEFAULT_AMPLITUDE));
      next = now + 122 - strength * 52 / 255;
    }
    last = strength;
  }
}
