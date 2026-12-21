package dev.apexrelay;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.*;
import java.net.InetAddress;
import java.net.UnknownHostException;

public class MainActivity extends Activity {
  final Drive drive = new Drive();
  MotionSource motion;
  // A focus interruption preserves the reference, never the active controls.
  int resumeRotation = -1;
  boolean restartRequired;
  Haptics motor;
  Link link;
  boolean active, panel, playing;
  private SharedPreferences prefs;
  private Dashboard dashboard;
  private FullScreen surface;
  private View page;
  private String pin = "", ip = "";
  private boolean configuring, returnToDrive, offline;
  private int landscape = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
  private boolean paired;
  private long resumeGraceUntil;

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if (Build.VERSION.SDK_INT >= 28) {
      WindowManager.LayoutParams params = getWindow().getAttributes();
      params.layoutInDisplayCutoutMode =
          WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
      getWindow().setAttributes(params);
    }
    prefs = getSharedPreferences("driving", MODE_PRIVATE);
    Preferences.load(drive, prefs);
    motion = new MotionSource(this);
    if (!motion.hasMotion()) drive.touch = true;
    if (!motion.hasFusion()) drive.gyro = false;
    if (!motion.hasAccel() && motion.hasFusion()) drive.gyro = true;
    motor = new Haptics(this);
    dashboard = new Dashboard(this);
    surface = new FullScreen(this);
    if (Build.VERSION.SDK_INT >= 33)
      getOnBackInvokedDispatcher()
          .registerOnBackInvokedCallback(
              android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
    home();
  }

  private void show(View view) {
    page = view;
    if (view != surface)
      view.setOnApplyWindowInsetsListener(
          (v, insets) -> {
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
              android.view.DisplayCutout c = insets.getDisplayCutout();
              v.setPadding(
                  c.getSafeInsetLeft(),
                  c.getSafeInsetTop(),
                  c.getSafeInsetRight(),
                  c.getSafeInsetBottom());
            } else v.setPadding(0, 0, 0, 0);
            return insets;
          });
    setContentView(view);
    view.requestApplyInsets();
  }

  void home() {
    playing = configuring = returnToDrive = false;
    neutral();
    landscape = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
    enforceLandscape();
    show(new Home(this));
  }

  void play() {
    if (panel) return;
    neutral();
    resumeRotation = -1;
    restartRequired = false;
    playing = true;
    configuring = false;
    // Pin the selected landscape side through steering and task switches. Locking
    // the current display orientation can instead capture the portrait launcher.
    if (landscape == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
      int rotation = getWindowManager().getDefaultDisplay().getRotation();
      landscape =
          rotation == Surface.ROTATION_180 || rotation == Surface.ROTATION_270
              ? ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
              : ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
    }
    enforceLandscape();
    show(drive.full ? surface : dashboard);
    startMotion();
  }

  private void enforceLandscape() {
    setRequestedOrientation(landscape);
  }

  @Override
  public void onConfigurationChanged(Configuration config) {
    super.onConfigurationChanged(config);
    if (config.orientation == Configuration.ORIENTATION_PORTRAIT) enforceLandscape();
  }

  void settings() {
    if (panel || configuring) return;
    returnToDrive = playing;
    configuring = true;
    playing = false;
    neutral();
    show(new Setup(this));
  }

  void saveSetup() {
    Preferences.save(drive, prefs);
  }

  void finishSetup() {
    saveSetup();
    motor.stop();
    if (returnToDrive) play();
    else home();
  }

  @Override
  public void onBackPressed() {
    back();
  }

  private void back() {
    if (configuring) finishSetup();
    else if (playing) home();
    else finish();
  }

  void sensorNotice(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  private void startMotion() {
    if (!canDrive() || motion.running()) return;
    clearControls();
    // A listener belongs to one registration. Queued callbacks retain the old identity.
    motion = new MotionSource(this);
    motion.start();
  }

  private void neutral() {
    motion.stop();
    clearControls();
    if (!playing) {
      resumeRotation = -1;
      restartRequired = false;
      drive.reset();
    }
  }

  void clearControls() {
    dashboard.releaseAll();
    surface.releaseAll();
    drive.gas = drive.brake = drive.steering = 0;
    drive.buttons = 0;
    motor.stop();
  }

  @Override
  public void onWindowFocusChanged(boolean focus) {
    super.onWindowFocusChanged(focus);
    if (focus) {
      if (getRequestedOrientation() != landscape
          || getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT)
        enforceLandscape();
      if (Build.VERSION.SDK_INT >= 30) {
        WindowInsetsController ic = getWindow().getInsetsController();
        if (ic != null) {
          ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
          ic.hide(WindowInsets.Type.systemBars());
        }
      } else
        getWindow()
            .getDecorView()
            .setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
      if (playing && active && !panel) {
        startMotion();
        page.invalidate();
      }
    } else if (dashboard != null) neutral();
  }

  @Override
  protected void onResume() {
    super.onResume();
    enforceLandscape();
    active = true;
    // A deliberate pause closed the socket. Allow discovery to complete without
    // flashing a loss warning while we wait for the bridge's next beacon.
    if (paired) resumeGraceUntil = SystemClock.elapsedRealtime() + 1000;
    startLink();
    startMotion();
    page.invalidate();
  }

  @Override
  protected void onPause() {
    if (link != null && (link.receivedReply || link.state.at != 0)) paired = true;
    active = false;
    neutral();
    stopLink();
    if (configuring) saveSetup();
    super.onPause();
  }

  boolean canDrive() {
    return active && playing && !panel && hasWindowFocus();
  }

  void publish() {
    if (canDrive()) motion.publish();
  }

  void frame(View sender) {
    if (!active || panel || !playing || sender != page) return;
    if (canDrive()) motion.frame();
    Link.State s = link == null ? Link.State.OFF : link.state;
    if (hasWindowFocus()) motor.apply(motion.armed() && s.live() ? s.strength : 0, drive.gain);
    sender.postInvalidateOnAnimation();
  }

  // Only warn after a working connection. An offline drive and an initial
  // pairing attempt must leave the entire driving surface clear.
  boolean connectionLost(Link.State state) {
    if (state.at != 0 || (link != null && link.receivedReply)) {
      paired = true;
      resumeGraceUntil = 0;
    }
    return active
        && paired
        && !state.live()
        && (SystemClock.elapsedRealtime() >= resumeGraceUntil
            || (link != null && link.error != null));
  }

  private void stopLink() {
    if (link != null) link.close();
    link = null;
  }

  boolean automaticUsb() {
    return !offline && pin.isEmpty();
  }

  private void startLink() {
    stopLink();
    if (offline || !active) return;
    try {
      link = new Link(pin, ip.isEmpty() ? null : parseIP(ip), null);
      new Thread(link, "Apex-UDP").start();
    } catch (UnknownHostException ignored) {
      pin = "";
    }
  }

  static InetAddress parseIP(String value) throws UnknownHostException {
    String[] parts = value.split("\\.", -1);
    if (parts.length != 4) throw new UnknownHostException();
    byte[] raw = new byte[4];
    for (int i = 0; i < 4; i++) {
      if (!parts[i].matches("[0-9]{1,3}") || Integer.parseInt(parts[i]) > 255)
        throw new UnknownHostException();
      raw[i] = (byte) Integer.parseInt(parts[i]);
    }
    InetAddress addr = InetAddress.getByAddress(raw);
    if (addr.isAnyLocalAddress()
        || addr.isMulticastAddress()
        || addr.isLoopbackAddress()
        || (raw[0] & 255) >= 240) throw new UnknownHostException();
    return addr;
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable box(int color, int border) {
    GradientDrawable bg = new GradientDrawable();
    bg.setColor(color);
    bg.setCornerRadius(dp(15));
    bg.setStroke(dp(1), border);
    return bg;
  }

  private TextView label(String text, int size, int color) {
    TextView t = new TextView(this);
    t.setText(text);
    t.setTextSize(size);
    t.setTextColor(color);
    t.setTypeface(getResources().getFont(R.font.barlowsemibold));
    t.setPadding(0, dp(3), 0, dp(4));
    return t;
  }

  private TextView action(String name, boolean strong, Runnable onClick) {
    TextView v = label(name, 15, strong ? Dashboard.BLACK : Dashboard.WHITE);
    v.setGravity(Gravity.CENTER);
    v.setBackground(
        box(strong ? Dashboard.LIME : 0xff252e38, strong ? Dashboard.LIME : 0xff38444f));
    v.setMinHeight(dp(48));
    v.setOnClickListener(b -> onClick.run());
    return v;
  }

  private LinearLayout row() {
    LinearLayout r = new LinearLayout(this);
    r.setGravity(Gravity.CENTER_VERTICAL);
    r.setPadding(0, dp(5), 0, dp(4));
    return r;
  }

  private void item(LinearLayout row, View v, float weight) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, weight);
    if (row.getChildCount() > 0) lp.leftMargin = dp(10);
    row.addView(v, lp);
  }

  private final class Sheet {
    final Dialog dialog = new Dialog(MainActivity.this, R.style.Panel);
    final LinearLayout content = new LinearLayout(MainActivity.this);

    Sheet(String title) {
      panel = true;
      neutral();
      content.setOrientation(LinearLayout.VERTICAL);
      content.setPadding(dp(20), dp(13), dp(20), dp(13));
      LinearLayout header = row();
      TextView name = label(title, 23, Dashboard.WHITE);
      name.setTypeface(getResources().getFont(R.font.barlowbolditalic));
      item(header, name, 1);
      TextView close = label("×", 26, Dashboard.MUTED);
      close.setGravity(Gravity.CENTER);
      close.setContentDescription("Close");
      close.setOnClickListener(v -> dialog.dismiss());
      header.addView(close, dp(48), dp(44));
      content.addView(header);
      ScrollView scroller = new ScrollView(MainActivity.this);
      scroller.addView(content);
      scroller.setBackground(box(0xff141b23, 0xff36404c));
      dialog.setContentView(scroller);
      dialog.setOnDismissListener(
          d -> {
            motor.stop();
            panel = false;
            if (playing && active && hasWindowFocus()) startMotion();
            page.invalidate();
          });
    }

    void show() {
      dialog.show();
      Window w = dialog.getWindow();
      w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
      w.setLayout(Math.min(dp(540), getResources().getDisplayMetrics().widthPixels - dp(32)), -2);
    }
  }

  private EditText field(String hint, String value, boolean numeric) {
    EditText edit = new EditText(this);
    edit.setSingleLine();
    edit.setHint(hint);
    edit.setText(value);
    edit.setTextColor(Dashboard.WHITE);
    edit.setHintTextColor(0xff9caabb);
    edit.setTextSize(17);
    edit.setMinHeight(dp(50));
    if (numeric) edit.setInputType(InputType.TYPE_CLASS_NUMBER);
    else {
      edit.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789."));
      edit.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    }
    edit.setFilters(new InputFilter[] {new InputFilter.LengthFilter(numeric ? 6 : 15)});
    edit.setSelectAllOnFocus(true);
    return edit;
  }

  void pairing() {
    if (panel) return;
    Sheet s = new Sheet("CONNECTION");
    Link.State st = link == null ? Link.State.OFF : link.state;
    boolean manual = !pin.isEmpty();
    String message =
        st.live()
            ? "Connected to " + st.ip + "   /   " + Link.SOURCES[st.source]
            : offline
                ? "Offline. Choose how to connect to your PC."
                : manual
                    ? "Check the PIN and PC address shown in the bridge."
                    : "USB pairs automatically. Enable USB tethering and open Apex Relay Bridge on"
                        + " Windows.";
    s.content.addView(label(message, 15, Dashboard.MUTED));
    if (link != null && link.error != null)
      s.content.addView(label(link.error, 14, Dashboard.LIME));

    LinearLayout buttons = row();
    if (link != null)
      item(
          buttons,
          action(
              "Disconnect",
              false,
              () -> {
                offline = true;
                pin = ip = "";
                paired = false;
                resumeGraceUntil = 0;
                stopLink();
                s.dialog.dismiss();
              }),
          1);
    item(
        buttons,
        action(
            automaticUsb() ? "Retry USB" : "Auto USB",
            true,
            () -> {
              if (!automaticUsb()) paired = false;
              pin = ip = "";
              offline = false;
              resumeGraceUntil = 0;
              startLink();
              s.dialog.dismiss();
            }),
        1);
    LinearLayout fallback = new LinearLayout(this);
    fallback.setOrientation(LinearLayout.VERTICAL);
    fallback.setVisibility(manual ? View.VISIBLE : View.GONE);
    if (!manual)
      item(buttons, action("Use PIN", false, () -> fallback.setVisibility(View.VISIBLE)), 1);
    s.content.addView(buttons);
    fallback.addView(
        label(
            "For Wi-Fi or manual pairing, select the PC adapter by address and start the bridge.",
            14,
            Dashboard.MUTED));
    LinearLayout fields = row();
    EditText code = field("6-digit PIN", pin, true), address = field("PC IPv4", ip, false);
    item(fields, code, 3);
    item(fields, address, 4);
    item(
        fields,
        action(
            "Connect",
            true,
            () -> {
              String digits = code.getText().toString(), host = address.getText().toString().trim();
              if (!digits.matches("[0-9]{6}")) {
                code.setError("Enter six digits");
                return;
              }
              try {
                if (!host.isEmpty()) parseIP(host);
              } catch (UnknownHostException ex) {
                address.setError("Use an IPv4 address");
                return;
              }
              if (!digits.equals(pin) || !host.equals(ip)) paired = false;
              resumeGraceUntil = 0;
              offline = false;
              pin = digits;
              ip = host;
              startLink();
              s.dialog.dismiss();
            }),
        3);
    fallback.addView(fields);
    s.content.addView(fallback);
    s.show();
  }
}
