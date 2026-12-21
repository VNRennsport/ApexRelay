package dev.apexrelay;

import android.content.SharedPreferences;

final class Preferences {
  static void load(Drive d, SharedPreferences p) {
    d.lock = Drive.degreesAt(Drive.stepFor(p.getInt("range", 170)));
    d.deadZone = clamp(p.getInt("dead", 2), 0, 10);
    d.gain = clamp(p.getInt("gain", 75), 0, 150);
    d.invert = p.getBoolean("invert", false);
    d.touch = p.getBoolean("touch", false);
    d.full = p.getBoolean("full", true);
    d.gyro = p.getBoolean("gyro", true);
    d.posture = clamp(p.getInt("posture", Drive.AUTO), 0, 2);
    d.travel = clamp(p.getInt("travel", 20), 1, 60);
    d.gasDirection = clamp(p.getInt("gasDirection", Drive.EITHER), 0, 2);
    d.brakeDirection = clamp(p.getInt("brakeDirection", Drive.EITHER), 0, 2);
    d.tapTenths = clamp(p.getInt("tapTenths", 5), 1, 50);
    d.tapMs = clamp(p.getInt("tapMs", 250), 50, 1000);
    d.tapShifts = p.getBoolean("tapShifts", true);
  }

  static int clamp(int n, int min, int max) {
    return Math.max(min, Math.min(n, max));
  }

  static void save(Drive d, SharedPreferences p) {
    p.edit()
        .putInt("range", d.lock)
        .putInt("dead", d.deadZone)
        .putInt("gain", d.gain)
        .putBoolean("invert", d.invert)
        .putBoolean("touch", d.touch)
        .putBoolean("full", d.full)
        .putBoolean("gyro", d.gyro)
        .putInt("posture", d.posture)
        .putInt("travel", d.travel)
        .putInt("gasDirection", d.gasDirection)
        .putInt("brakeDirection", d.brakeDirection)
        .putInt("tapTenths", d.tapTenths)
        .putInt("tapMs", d.tapMs)
        .putBoolean("tapShifts", d.tapShifts)
        .apply();
  }
}
