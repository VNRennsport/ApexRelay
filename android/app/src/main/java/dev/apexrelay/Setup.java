package dev.apexrelay;

import static dev.apexrelay.Dashboard.*;

import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Each tab is scrollable, while navigation and Done remain on screen. */
final class Setup extends PanelPage {
  private final LinearLayout tabs, body;
  private final ScrollView scroller;
  private static final String[] NAMES = {"Layout", "Steering", "Pedals", "Taps", "Vibration"};
  private int current = 0;

  private interface Change {
    void to(int value);
  }

  private interface Format {
    String show(int value);
  }

  Setup(MainActivity a) {
    super(a);
    LinearLayout header = line();
    padded(header, gap, compact ? 5 : 8);
    flex(header, title("SETTINGS", 23), 1, 0);
    header.addView(button("Done", true, a::finishSetup), dp(100), dp(45));
    addView(header);
    tabs = line();
    padded(tabs, gap, 0);
    addView(tabs);
    body = stack();
    padded(body, gap + 4, 12);
    scroller = scroll(body);
    grow(scroller);
    select(0);
  }

  private void select(int page) {
    host.motor.stop();
    current = page;
    tabs.removeAllViews();
    for (int i = 0; i < NAMES.length; i++) {
      int index = i;
      TextView tab = text(NAMES[i], 15, i == page ? LIME : DIM);
      tab.setGravity(Gravity.CENTER);
      tab.setMinHeight(dp(43));
      tab.setSelected(i == page);
      clickable(
          tab,
          i == page ? 0xff26321e : SURFACE,
          i == page ? 0xff566834 : RIM,
          11,
          () -> select(index));
      flex(tabs, tab, 1, i == 0 ? 0 : 6);
    }
    rebuild();
    scroller.scrollTo(0, 0);
  }

  private void rebuild() {
    body.removeAllViews();
    switch (current) {
      case 0:
        layoutPage();
        break;
      case 1:
        steeringPage();
        break;
      case 2:
        pedalsPage();
        break;
      case 3:
        tapsPage();
        break;
      case 4:
        vibrationPage();
        break;
    }
  }

  private void note(String s) {
    TextView note = text(s, 14, DIM);
    note.setLineSpacing(dp(2), 1);
    addBelow(body, note, 5);
  }

  private void section(String name) {
    TextView label = caption(name);
    addBelow(body, label, body.getChildCount() > 0 ? 17 : 1);
  }

  private void choose(
      String name, String[] options, int selected, Change update, boolean... allowed) {
    section(name);
    LinearLayout r = line();
    for (int i = 0; i < options.length; i++) {
      int index = i;
      boolean checked = selected == i, enabled = allowed.length == 0 || allowed[i];
      TextView t = text(options[i], 15, checked ? BLACK : WHITE);
      t.setGravity(Gravity.CENTER);
      t.setMinHeight(dp(45));
      t.setSelected(checked);
      clickable(
          t,
          checked ? LIME : SURFACE,
          checked ? 0 : RIM,
          11,
          () -> {
            update.to(index);
            host.saveSetup();
            rebuild();
          });
      t.setEnabled(enabled);
      if (!enabled) t.setAlpha(.35f);
      flex(r, t, 1, i == 0 ? 0 : 8);
    }
    addBelow(body, r, 7);
  }

  private void layoutPage() {
    section("DRIVING VIEW");
    LinearLayout cards = line();
    cards.setGravity(Gravity.TOP);
    for (int i = 0; i < 2; i++) {
      boolean full = i == 0, chosen = d.full == full;
      LinearLayout card = stack();
      padded(card, 15, 13);
      LinearLayout heading = line();
      flex(heading, title(full ? "Full screen" : "Dashboard", 21), 1, 0);
      TextView marker = text(chosen ? "●" : "○", 20, chosen ? LIME : DIM);
      heading.addView(marker);
      card.addView(heading);
      String blurb =
          full
              ? "Use the whole left side for braking and the right for throttle."
                  + (d.tapShifts ? " Tap either side to shift." : "")
              : "Use dedicated pedals, a steering dial, gear buttons, clutch and handbrake.";
      TextView help = text(blurb, 15, DIM);
      help.setLineSpacing(dp(1.5f), 1);
      addBelow(card, help, 6);
      card.setMinimumHeight(dp(compact ? 117 : 126));
      card.setSelected(chosen);
      clickable(
          card,
          chosen ? 0xff1c251d : SURFACE,
          chosen ? LIME : RIM,
          16,
          () -> {
            d.full = full;
            host.saveSetup();
            rebuild();
          });
      flex(cards, card, 1, i == 0 ? 0 : 12);
    }
    addBelow(body, cards, 7);
    note(
        d.full
            ? "Green shows throttle. Red shows brake. Yellow fills at full travel. White shows"
                + " steering."
            : "Dashboard keeps its original fixed pedal positions. Slide up to press and lift to"
                + " release.");
    note("Use Android Back to return home while driving.");
  }

  private void steeringPage() {
    choose(
        "STEERING SENSOR",
        new String[] {"Gyro + accel", "Accel only", "Touch"},
        d.touch ? 2 : d.gyro ? 0 : 1,
        value -> {
          d.touch = value == 2;
          d.gyro = value == 0;
        },
        host.motion.hasFusion(),
        host.motion.hasAccel(),
        true);
    if (!host.motion.hasFusion()) note("No gyroscope steering available on this device.");
    if (d.touch) {
      note(
          d.full
              ? "Drag horizontally anywhere to steer. A 25 mm drag gives full lock. Use a second"
                  + " finger for a pedal."
              : "Drag the steering dial horizontally. Release to center.");
    } else {
      slider(
          "Full lock per side",
          0,
          Drive.LAST_STEP,
          Drive.stepFor(d.lock),
          i -> Drive.degreesAt(i) + "°",
          i -> d.lock = Drive.degreesAt(i),
          true);
      note("Higher angles reduce sensitivity. Use − and + for exact steps.");
      LinearLayout jumps = line();
      for (int n : new int[] {90, 170, 180, 270, 360, 540, 720, 900, 1080}) {
        TextView t = text(n + "°", 13, d.lock == n ? LIME : DIM);
        t.setMinHeight(dp(40));
        t.setGravity(Gravity.CENTER);
        clickable(
            t,
            SURFACE,
            d.lock == n ? LIME : RIM,
            9,
            () -> {
              d.lock = n;
              host.saveSetup();
              rebuild();
            });
        flex(jumps, t, 1, n == 90 ? 0 : 4);
      }
      addBelow(body, jumps, 8);
      choose(
          "ZERO POSITION",
          new String[] {"Auto", "Screen up", "Facing you"},
          d.posture,
          v -> d.posture = v);
      note(
          d.posture == Drive.AUTO
              ? "Hold the phone level when starting. Auto adapts to your grip near center."
              : d.posture == Drive.FACE_UP
                  ? "Hold the screen facing the ceiling. Lower the right edge to steer right."
                  : "Hold the screen toward you. Turn it like a steering wheel.");
      slider("Dead zone", 0, 10, d.deadZone, n -> n + "°", n -> d.deadZone = n, true);
      if (d.deadZone >= d.lock)
        note(
            "Effective dead zone is capped at "
                + d.effectiveDeadZone()
                + "° for this steering range.");
    }
    toggle("Invert steering", d.invert, n -> d.invert = n == 1);
  }

  private void pedalsPage() {
    if (!d.full)
      note("These settings apply to Full screen. Dashboard pedals still use fixed positions.");
    slider("Full pedal travel", 1, 60, d.travel, n -> n + " mm", n -> d.travel = n, true);
    note(
        "Swipe this far for 100%. Lift to release. Distance uses Android’s reported screen"
            + " density.");
    String[] choices = {"Both ways", "Down only", "Up only"};
    choose("THROTTLE   /   RIGHT HALF", choices, d.gasDirection, n -> d.gasDirection = n);
    choose("BRAKE   /   LEFT HALF", choices, d.brakeDirection, n -> d.brakeDirection = n);
  }

  private void tapsPage() {
    if (!d.full) note("Tap gestures apply to Full screen. Dashboard has dedicated shift buttons.");
    toggle("Tap to shift gears", d.tapShifts, v -> d.tapShifts = v == 1);
    note("Tap the left half to shift down or the right half to shift up. A swipe cancels the tap.");
    slider(
        "Maximum tap travel",
        1,
        50,
        d.tapTenths,
        n -> String.format(Locale.US, "%.1f mm", n / 10f),
        n -> d.tapTenths = n,
        true);
    if (d.tapTenths > d.travel * 5)
      note("Effective tap travel is limited to half of the selected pedal travel.");
    slider(
        "Maximum tap time", 2, 40, d.tapMs / 25, n -> n * 25 + " ms", n -> d.tapMs = 25 * n, false);
    note("Increase tap travel if a small finger movement is being read as a swipe.");
  }

  private void vibrationPage() {
    slider("Vibration strength", 0, 150, d.gain, n -> n + "%", v -> d.gain = v, false);
    note(
        !host.motor.available
            ? "No vibration motor detected."
            : host.motor.amplitude
                ? "This phone supports variable vibration strength."
                : "This phone uses timed pulses to vary vibration.");
    if (host.motor.available)
      addBelow(body, button("Test vibration", false, () -> host.motor.test(d.gain)), 14);
    note("Both driving views use the same game force feedback.");
  }

  private void toggle(String name, boolean value, Change update) {
    Switch sw = new Switch(host);
    sw.setText(name);
    sw.setTextSize(16);
    sw.setTypeface(font);
    sw.setTextColor(WHITE);
    sw.setMinHeight(dp(46));
    sw.setChecked(value);
    sw.setOnCheckedChangeListener(
        (v, on) -> {
          update.to(on ? 1 : 0);
          host.saveSetup();
        });
    addBelow(body, sw, 6);
  }

  private void slider(
      String title, int min, int max, int value, Format fmt, Change update, boolean rebuildAfter) {
    LinearLayout r = line();
    TextView name = text(title, 15, WHITE);
    flex(r, name, 3.7f, 0);
    SeekBar bar = new SeekBar(host);
    bar.setMax(max - min);
    bar.setProgress(value - min);
    bar.setContentDescription(title);
    TextView minus = button("−", false, () -> bar.setProgress(bar.getProgress() - 1));
    TextView plus = button("+", false, () -> bar.setProgress(bar.getProgress() + 1));
    minus.setContentDescription("Decrease " + title);
    plus.setContentDescription("Increase " + title);
    r.addView(minus, dp(45), dp(43));
    flex(r, bar, 6, 0);
    r.addView(plus, dp(45), dp(43));
    TextView read = text(fmt.show(value), 16, LIME);
    read.setGravity(Gravity.END);
    r.addView(read, dp(78), -2);
    bar.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          @Override
          public void onStartTrackingTouch(SeekBar b) {}

          @Override
          public void onStopTrackingTouch(SeekBar b) {
            if (rebuildAfter) rebuild();
          }

          @Override
          public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
            update.to(progress + min);
            read.setText(fmt.show(progress + min));
            host.saveSetup();
            if (!fromUser && rebuildAfter) rebuild();
          }
        });
    addBelow(body, r, body.getChildCount() > 0 ? 12 : 3);
  }
}
