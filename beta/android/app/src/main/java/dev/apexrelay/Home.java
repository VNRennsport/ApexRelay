package dev.apexrelay;

import static dev.apexrelay.Dashboard.*;

import android.view.*;
import android.widget.*;

final class Home extends PanelPage {
  private final TextView status, connect, detail;
  private final LinearLayout intro;
  private String lastStatus = "";
  private final Runnable poll =
      new Runnable() {
        @Override
        public void run() {
          if (host.active) refresh();
          postDelayed(this, 300);
        }
      };

  Home(MainActivity a) {
    super(a);
    LinearLayout top = line();
    padded(top, gap, compact ? 5 : 9);
    ImageView icon = new ImageView(a);
    icon.setImageResource(R.drawable.icon);
    top.addView(icon, dp(49), dp(49));
    LinearLayout brand = line();
    brand.addView(title("APEX ", 22));
    TextView relay = title("RELAY", 22);
    relay.setTextColor(LIME);
    brand.addView(relay);
    flex(top, brand, 1, 3);
    status = text("", 13, MUTED);
    status.setGravity(Gravity.CENTER);
    status.setPadding(dp(14), dp(8), dp(14), dp(8));
    top.addView(status);
    spacer(top, 12);
    top.addView(button("Settings", false, a::settings), dp(106), dp(46));
    addView(top);
    LinearLayout info = line();
    info.setGravity(Gravity.TOP);
    info.setPadding(dp(gap), dp(3), dp(gap), dp(3));
    intro = stack();
    intro.setBackground(box(SURFACE, RIM, 18));
    padded(intro, 18, compact ? 12 : 16);
    intro.addView(caption("CONNECTION"));
    detail = title("Automatic USB", compact ? 23 : 27);
    addBelow(intro, detail, 5);
    flex(info, intro, 1.05f, 0);
    LinearLayout controls = stack();
    padded(controls, 12, compact ? 12 : 16);
    controls.addView(caption("DRIVING VIEW"));
    addBelow(controls, title(d.full ? "Full screen" : "Dashboard", compact ? 23 : 27), 5);
    String hint =
        d.full
            ? "Brake on the left, throttle on the right. "
                + (d.brakeDirection == d.gasDirection
                    ? "Swipe " + direction(d.gasDirection) + "."
                    : "Swipe "
                        + direction(d.brakeDirection)
                        + " for brake and "
                        + direction(d.gasDirection)
                        + " for gas.")
            : "Slide up the left or right pedal. Use the shift buttons above them.";
    if (d.full && d.tapShifts) hint += " Tap left or right to shift.";
    hint +=
        d.touch
            ? (d.full ? " Swipe sideways to steer." : " Drag the dial to steer.")
            : " Tilt to steer.";
    TextView help = text(hint, 15, DIM);
    help.setLineSpacing(dp(2), 1);
    addBelow(controls, help, 9);
    TextView summary =
        text(a.motion.description() + (d.touch ? "" : "   ·   " + d.lock + "° per side"), 14, LIME);
    addBelow(controls, summary, 10);
    addBelow(controls, text("Android Back returns here.", 13, MUTED), 5);
    flex(info, controls, 1, 6);
    ScrollView body = scroll(info);
    grow(body);
    LinearLayout actions = line();
    padded(actions, gap, compact ? 8 : 13);
    connect = button("Link setup", false, a::pairing);
    flex(actions, connect, 1, 0);
    flex(actions, button("Start Playing   →", true, a::play), 1.3f, 12);
    addView(actions);
    refresh();
  }

  private void pairingSteps() {
    step("1", "Connect a USB data cable to your PC.");
    step("2", "Enable USB tethering in Android settings.");
    step("3", "Open Apex Relay Bridge. USB pairs automatically.");
  }

  private String direction(int mode) {
    return mode == Drive.DOWN ? "down" : mode == Drive.UP ? "up" : "up or down";
  }

  private void step(String n, String value) {
    LinearLayout row = line();
    TextView badge = text(n, 13, LIME);
    badge.setGravity(Gravity.CENTER);
    badge.setBackground(box(0xff263121, 0, 12));
    row.addView(badge, dp(23), dp(23));
    flex(row, text(value, 14.5f, WHITE), 1, 10);
    addBelow(intro, row, compact ? 8 : 11);
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    post(poll);
  }

  @Override
  protected void onDetachedFromWindow() {
    removeCallbacks(poll);
    super.onDetachedFromWindow();
  }

  void refresh() {
    Link.State s = host.link == null ? Link.State.OFF : host.link.state;
    boolean live = s.live();
    boolean broken = host.connectionLost(s);
    String state =
        live
            ? (s.usb() ? "USB connected" : "PC connected")
            : broken
                ? "Connection lost"
                : host.link == null
                    ? "Offline"
                    : host.link.error != null
                        ? "Check link"
                        : !host.automaticUsb()
                            ? "Pairing…"
                            : host.link.usbAvailable ? "Looking for PC" : "Waiting for USB";
    if (!status.getText().toString().equals("●   " + state)) {
      status.setText("●   " + state);
      status.setTextColor(
          live ? LIME : broken ? ConnectionWarning.LIGHT : host.link == null ? MUTED : 0xffffbe58);
      status.setBackground(box(live ? 0xff202c1c : 0xff151c24, live ? 0xff374b27 : RIM, 24));
      connect.setText(live ? "Connection" : "Link setup");
    }
    String key = state + s.ip + host.automaticUsb() + host.active;
    if (!key.equals(lastStatus)) {
      lastStatus = key;
      while (intro.getChildCount() > 2) intro.removeViewAt(2);
      if (live) {
        detail.setText("Ready to drive");
        addBelow(intro, text("PC    " + s.ip, 15, WHITE), 10);
        addBelow(
            intro,
            text("Keep the bridge open. Start Playing sends your controls to Windows.", 15, DIM),
            9);
      } else if (broken) {
        detail.setText("Reconnect your PC");
        step("1", "Check the USB cable and tethering.");
        step("2", "Make sure ApexBridge is running.");
        step(
            "3",
            host.automaticUsb()
                ? "USB reconnects automatically. Check Link setup if needed."
                : "Check your PIN and PC address in Link setup.");
      } else if (host.link == null && host.active) {
        detail.setText("Offline practice");
        addBelow(intro, text("Tap Link setup and choose Auto USB to reconnect.", 15, DIM), 10);
      } else if (host.automaticUsb()) {
        detail.setText("Automatic USB");
        pairingSteps();
      } else {
        detail.setText("Manual pairing");
        addBelow(
            intro,
            text(
                "Check the PIN and PC address in Link setup, or choose Auto USB to switch back.",
                15,
                DIM),
            10);
      }
    }
  }
}
