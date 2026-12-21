package dev.apexrelay;

import android.os.VibrationEffect;
import android.os.Vibrator;
import java.io.PrintWriter;
import java.util.List;

// Copied only to disposable test builds. Record actual one-shot effect fields at the API.
final class Probe {
  static long us;

  static long ns() {
    return (10000_000L + us) * 1000;
  }

  static long ms() {
    return ns() / 1000000;
  }

  static int arms, inhibits, pulses, clears, stops, cancels, emits, calls;
  static int input, scaled, amp, duration, prev;
  static long next, until, lastEmit, interval;
  static String result, run, stage;
  static PrintWriter api;

  static void reset(String label) {
    run = label;
    stage = "open";
    arms = inhibits = pulses = clears = stops = cancels = emits = calls = 0;
    lastEmit = -1;
    us = 0;
    begin();
  }

  static void begin() {
    input = scaled = amp = duration = prev = -1;
    next = until = interval = -1;
    result = "skipped";
  }

  static void apply(int v, int g, long n, long u, int l) {
    calls++;
    input = v;
    scaled = Math.min(255, Math.round(v * g / 100f));
    prev = l;
    next = n - ms();
    until = u - ms();
    result = scaled < 9 ? "below" : next > 0 ? "spacing" : "similar";
  }

  static void stop(int last) {
    stops++;
    if (api != null) api.println(run + "," + us + "," + stage + ",stop," + last + ",0");
  }

  static void cancel(Vibrator v) {
    v.cancel();
    cancels++;
    result = "cancel";
    if (api != null) api.println(run + "," + us + "," + stage + ",cancel,0,0");
  }

  static void emit(Vibrator v, VibrationEffect effect) {
    v.vibrate(effect);
    try {
      List<?> seg = (List<?>) effect.getClass().getMethod("getSegments").invoke(effect);
      if (seg.size() != 1) throw new AssertionError("expected one step");
      Object step = seg.get(0);
      float raw = ((Number) step.getClass().getMethod("getAmplitude").invoke(step)).floatValue();
      amp = raw < 0 ? -1 : Math.round(255 * raw);
      duration = ((Number) step.getClass().getMethod("getDuration").invoke(step)).intValue();
    } catch (Exception ex) {
      throw new AssertionError(ex);
    }
    emits++;
    result = "emit";
    interval = lastEmit < 0 ? -1 : us - lastEmit;
    lastEmit = us;
    if (api != null) api.println(run + "," + us + "," + stage + ",emit," + amp + "," + duration);
  }
}
