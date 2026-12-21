package dev.apexrelay;

import static java.lang.Math.*;

import android.graphics.*;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;

/** A landscape, two-thumb control surface. Drawing and hit tests share a coordinate system. */
final class Dashboard extends View {
  static final int BLACK = 0xff090d12, WHITE = 0xfff3f7fa, MUTED = 0xffa1afbe, LIME = 0xffd6ff48;
  private static final int RED = 0xffff685c, EDGE = 0xff35404a, SOFT = 0xff657382;
  private static final int DOWN = 1, UP = 2, CLUTCH = 4, HAND = 8, BRAKE = 16, GAS = 32, STEER = 64;
  private static final int SETTINGS = 128, PAIR = 129, CENTER = 130;
  private int pendingId = -1, pendingTarget;
  private final MainActivity host;
  private final Drive d;
  private final ConnectionWarning warning;
  private final SparseIntArray owners = new SparseIntArray();
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final Path path = new Path();
  private final RectF area = new RectF();
  private final Typeface bold, italic, condensed;
  private final String[] percentages = new String[101];
  private final String[] degrees = new String[1081];
  private final Shader[] pedalLight = new Shader[2];
  private final Shader[] pedalBed = new Shader[2];
  private final Shader face =
      new RadialGradient(0, 0, 116, 0xff18232d, 0xff0c1117, Shader.TileMode.CLAMP);
  private final Shader button =
      new LinearGradient(0, 0, 0, 62, 0xff252f3a, 0xff151d26, Shader.TileMode.CLAMP);
  private final double[] ticks = new double[122];
  private float scale, ox, oy, w, cx, side, aux;
  private int latency = -1;
  private String latencyText = "";
  private long centered;
  private Canvas canvas;

  Dashboard(MainActivity h) {
    super(h);
    host = h;
    d = h.drive;
    warning = new ConnectionWarning(this, false);
    setFocusable(true);
    setContentDescription(
        "Racing controller. Link setup at top right. Brake left and throttle right.");
    bold = getResources().getFont(R.font.barlowsemibold);
    italic = getResources().getFont(R.font.barlowbolditalic);
    condensed = getResources().getFont(R.font.barlowcondensedsemibolditalic);
    for (int i = 0; i <= 100; i++) percentages[i] = i + "%";
    for (int i = 0; i < degrees.length; i++) degrees[i] = i + "°";
    for (int i = 0; i <= 60; i++) {
      double a = toRadians(-210 + 4 * i);
      ticks[i * 2] = cos(a);
      ticks[i * 2 + 1] = sin(a);
    }
    for (int i = 0; i < 2; i++) {
      int color = i == 0 ? RED : LIME;
      pedalLight[i] =
          new LinearGradient(
              0, 0, 0, 223, alpha(color, 45), alpha(color, 8), Shader.TileMode.CLAMP);
      pedalBed[i] =
          new LinearGradient(
              0, 0, 0, 225, alpha(color, 15), alpha(color, 65), Shader.TileMode.CLAMP);
    }
  }

  private static int alpha(int color, int a) {
    return (color & 0xffffff) | (a << 24);
  }

  private void paint(int color, float stroke) {
    p.setColor(color);
    p.setStyle(stroke == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
    p.setStrokeWidth(stroke);
    p.setStrokeCap(Paint.Cap.ROUND);
  }

  private void round(
      float x, float y, float width, float height, float r, int color, float stroke) {
    paint(color, stroke);
    canvas.drawRoundRect(x, y, x + width, y + height, r, r, p);
  }

  private void shade(float x, float y, float width, float height, float r, Shader shader) {
    paint(WHITE, 0);
    p.setShader(shader);
    canvas.drawRoundRect(x, y, x + width, y + height, r, r, p);
    p.setShader(null);
  }

  private void line(float x, float y, float u, float v, int color, float thickness) {
    paint(color, thickness);
    canvas.drawLine(x, y, u, v, p);
  }

  private void circle(float x, float y, float radius, int color, float stroke) {
    paint(color, stroke);
    canvas.drawCircle(x, y, radius, p);
  }

  private void text(
      String s, float x, float y, float size, Typeface face, int color, float tracking) {
    paint(color, 0);
    p.setTypeface(face);
    p.setTextSize(size);
    p.setTextAlign(Paint.Align.CENTER);
    p.setLetterSpacing(tracking);
    canvas.drawText(s, x, y - (p.ascent() + p.descent()) * .5f, p);
  }

  private void logo() {
    path.rewind();
    path.moveTo(26, 43);
    path.lineTo(43, 19);
    path.lineTo(52, 19);
    path.lineTo(40.5f, 35.5f);
    path.lineTo(51, 35.5f);
    path.lineTo(50, 28);
    path.lineTo(56, 19);
    path.lineTo(61, 43);
    path.close();
    paint(LIME, 0);
    canvas.drawPath(path, p);
    path.rewind();
    path.moveTo(20, 36);
    path.lineTo(32, 19);
    path.lineTo(39, 19);
    path.lineTo(27, 36);
    path.close();
    paint(WHITE, 0);
    canvas.drawPath(path, p);
    text("APEX", 94, 31, 21, italic, WHITE, 0);
    text("RELAY", 151, 31, 21, italic, LIME, 0);
  }

  private void usb(float x, float y, int color) {
    line(x, y + 10, x, y - 9, color, 1.6f);
    line(x - 2, y - 6, x, y - 9, color, 1.6f);
    line(x + 2, y - 6, x, y - 9, color, 1.6f);
    line(x, y + 5, x - 6, y + 1, color, 1.6f);
    line(x - 6, y + 1, x - 6, y - 3, color, 1.6f);
    line(x, y + 2, x + 6, y - 2, color, 1.6f);
    line(x + 6, y - 2, x + 6, y - 6, color, 1.6f);
    circle(x - 6, y - 3, 1.6f, color, 0);
    circle(x, y + 9, 2, color, 0);
    round(x + 4.4f, y - 7, 3.2f, 3.2f, .4f, color, 0);
  }

  private void header(Link.State s, boolean live, boolean lost) {
    logo();
    line(20, 61, w - 20, 61, 0xff232d37, 1);
    boolean looking = host.link != null;
    String source =
        live
            ? Link.SOURCES[s.source]
            : lost
                ? "DISCONNECTED"
                : !looking ? "OFFLINE" : host.link.error != null ? "CHECK LINK" : "SEARCHING";
    int light = live ? LIME : lost ? ConnectionWarning.LIGHT : !looking ? SOFT : 0xffffbe58;
    float statusX = cx - 14;
    text(source, statusX, 31, 12, bold, live ? WHITE : lost ? ConnectionWarning.LIGHT : MUTED, .1f);
    float dot = statusX - p.measureText(source) / 2 - 12;
    circle(dot, 31, 6, alpha(light, 32), 0);
    circle(dot, 31, 3, light, 0);
    round(w - 207, 11, 133, 40, 12, live ? 0xff18221c : LIME, 0);
    int ink = live ? LIME : BLACK;
    if (live) round(w - 207, 11, 133, 40, 12, 0xff40512e, 1);
    usb(w - 186, 31, ink);
    if (live && s.latency != latency) {
      latency = s.latency;
      latencyText = latency + " ms";
    }
    text(
        live ? (s.usb() ? "USB  " : "IP  ") + latencyText : "LINK SETUP",
        w - 128,
        31,
        13,
        bold,
        ink,
        .035f);
    round(w - 63, 11, 43, 40, 12, 0xff1b222b, 0);
    round(w - 63, 11, 43, 40, 12, EDGE, 1);
    for (int i = -1; i <= 1; i++) {
      float y = 31 + i * 7;
      line(w - 51, y, w - 32, y, WHITE, 1.6f);
      circle(w - (i == 0 ? 37 : 46), y, 2.6f, 0xff1b222b, 0);
      circle(w - (i == 0 ? 37 : 46), y, 2.2f, WHITE, 1.5f);
    }
  }

  private void shift(float x, boolean up) {
    boolean pressed = (d.buttons & (up ? UP : DOWN)) != 0;
    canvas.save();
    canvas.translate(x, 77);
    round(0, 3, side, 59, 16, 0xff030507, 0);
    if (pressed) round(0, 0, side, 58, 16, LIME, 0);
    else shade(0, 0, side, 58, 16, button);
    round(0, 0, side, 58, 16, pressed ? LIME : EDGE, 1);
    float mid = side * .5f;
    int fg = pressed ? BLACK : WHITE;
    float sign = mid + (up ? 32 : -32);
    text("SHIFT", mid + (up ? -14 : 14), 29, 17, italic, fg, .05f);
    line(sign - 8, 29, sign + 8, 29, fg, 2.8f);
    if (up) line(sign, 21, sign, 37, fg, 2.8f);
    canvas.restore();
  }

  private void pedal(float x, boolean gas, float level) {
    int k = gas ? 1 : 0, accent = gas ? LIME : RED;
    canvas.save();
    canvas.translate(x, 147);
    round(0, 3, side, 234, 20, 0xff030507, 0);
    round(0, 0, side, 234, 20, 0xff10161d, 0);
    shade(0, 0, side, 234, 20, pedalLight[k]);
    round(0, 0, side, 234, 20, alpha(accent, level > 0 ? 220 : 110), level > 0 ? 1.7f : 1);
    float center = side / 2;
    text(gas ? "THROTTLE" : "BRAKE", center, 26, 18, italic, accent, .045f);
    float margin = max(14, side * .105f);
    round(margin, 48, side - 2 * margin, 130, 12, 0xff0c1117, 0);
    shade(margin, 48, side - 2 * margin, 130, 12, pedalBed[k]);
    for (int i = 0; i < 9; i++) {
      float l = margin + 10, r = side - l, y = 160 - i * 12;
      float fill = Drive.unit(level * 9 - i);
      int off = alpha(accent, gas ? 43 : 52);
      round(l, y, r - l, 7, 3.5f, off, 0);
      if (fill > 0) round(l, y, r - l, 7, 3.5f, alpha(accent, (int) (fill * 255)), 0);
    }
    for (int i = 0; i < 5; i++) {
      float y = 64 + i * 24, left = margin / 2;
      line(left - 1.5f, y, left + 1.5f, y, alpha(accent, 145), 1.2f);
      line(side - left - 1.5f, y, side - left + 1.5f, y, alpha(accent, 145), 1.2f);
    }
    text(
        percentages[Math.round(level * 100)],
        center,
        204,
        31,
        condensed,
        level > 0 ? accent : WHITE,
        0);
    canvas.restore();
  }

  private void meter(float r, float start, float sweep, int color, float stroke) {
    area.set(-r, -r, r, r);
    paint(color, stroke);
    canvas.drawArc(area, start, sweep, false, p);
  }

  private void dial(boolean lost) {
    canvas.save();
    canvas.translate(cx, 211);
    paint(WHITE, 0);
    p.setShader(face);
    canvas.drawCircle(0, 0, 114, p);
    p.setShader(null);
    circle(0, 0, 106, 0xff27323d, 1);
    circle(0, 0, 101, 0xff11171e, 2);
    meter(116, -210, 240, 0xff2c3845, 6);
    float sweep = 120 * d.steering;
    if (abs(sweep) > .1f) meter(116, -90, sweep, LIME, 6);
    for (int i = 0; i <= 60; i++) {
      float dx = (float) ticks[2 * i], dy = (float) ticks[2 * i + 1];
      float r = i % 5 == 0 ? 94 : 99;
      int color = i == 30 ? LIME : i % 5 == 0 ? MUTED : 0xff475563;
      line(dx * r, dy * r, dx * 103, dy * 103, color, i % 5 == 0 ? 1.9f : 1.1f);
    }
    canvas.save();
    canvas.rotate(sweep);
    round(-6, -130, 12, 27, 6, alpha(LIME, 28), 0);
    round(-3, -127, 6, 21, 3, LIME, 0);
    canvas.restore();
    // Wheel glyph follows the calibrated output angle.
    canvas.save();
    canvas.translate(0, -57);
    canvas.rotate(d.steering * d.lock);
    circle(0, 0, 12, LIME, 2);
    circle(0, 0, 3, LIME, 1.9f);
    line(-11, -3, -3, -1, LIME, 2);
    line(11, -3, 3, -1, LIME, 2);
    line(0, 3, 0, 11, LIME, 2);
    canvas.restore();
    if (!warning.draw(canvas, lost, host.motion.warning(), 0, 0, 1)) {
      int angle = Math.round(d.steering * d.lock);
      text(
          degrees[abs(angle)],
          -3,
          -9,
          abs(angle) >= 1000 ? 50 : abs(angle) >= 100 ? 61 : 69,
          condensed,
          WHITE,
          0);
      text(d.touch ? "DRAG TO STEER" : "TILT STEERING", 0, 33, 11, bold, MUTED, .13f);
    }
    if (!d.touch) {
      boolean done = System.nanoTime() < centered;
      round(-62, 53, 124, 37, 18.5f, done ? LIME : 0xff1d2731, 0);
      round(-62, 53, 124, 37, 18.5f, done ? LIME : 0xff42505e, 1);
      int fg = done ? BLACK : WHITE;
      circle(-42, 71.5f, 5.5f, fg, 1.4f);
      line(-42, 63, -42, 67, fg, 1.4f);
      line(-42, 76, -42, 80, fg, 1.4f);
      line(-50.5f, 71.5f, -46.5f, 71.5f, fg, 1.4f);
      line(-37.5f, 71.5f, -33.5f, 71.5f, fg, 1.4f);
      text(done ? "CENTERED" : "RECENTER", 9, 71.5f, 12, bold, fg, .045f);
    } else {
      round(-73, 62, 146, 6, 3, EDGE, 0);
      circle(67 * d.steering * (d.invert ? -1 : 1), 65, 9, LIME, 0);
    }
    canvas.restore();
  }

  private void auxiliary(float x, int bit, String title) {
    boolean down = (d.buttons & bit) != 0;
    round(x, 326, aux, 55, 15, down ? LIME : 0xff19212b, 0);
    round(x, 326, aux, 55, 15, down ? LIME : EDGE, 1);
    text(title, x + aux / 2, 353, 13, bold, down ? BLACK : WHITE, .02f);
  }

  private void footer(int strength) {
    auxiliary(32 + side, CLUTCH, "CLUTCH");
    auxiliary(w - 32 - side - aux, HAND, "H-BRAKE");
    text(d.gain == 0 ? "FFB OFF" : "FEEDBACK", cx, 342, 10.5f, bold, MUTED, .1f);
    for (int i = 0; i < 13; i++) {
      float height = 6 + 10 * (1 - abs(i - 6) / 6f);
      round(
          cx + (i - 6) * 6 - 1.7f,
          363 - height / 2,
          3.4f,
          height,
          1.7f,
          i * 255 < strength * 13 ? LIME : EDGE,
          0);
    }
  }

  @Override
  protected void onDraw(Canvas c) {
    canvas = c;
    c.drawColor(BLACK);
    int width = getWidth() - getPaddingLeft() - getPaddingRight();
    int height = getHeight() - getPaddingTop() - getPaddingBottom();
    if (width <= 0 || height <= 0) return;
    scale = min(height / 400f, width / 646f);
    w = min(width / scale, 1010);
    cx = w / 2;
    ox = getPaddingLeft() + (width - w * scale) / 2;
    oy = getPaddingTop() + (height - 400 * scale) / 2;
    side = min(224, (w - 340) / 2);
    aux = min(120, (w - 64 - side * 2 - 100) / 2);
    c.save();
    c.translate(ox, oy);
    c.scale(scale, scale);
    Link.State s = host.link == null ? Link.State.OFF : host.link.state;
    boolean live = s.live();
    boolean lost = host.connectionLost(s);
    header(s, live, lost);
    shift(20, false);
    shift(w - 20 - side, true);
    pedal(20, false, d.brake);
    pedal(w - 20 - side, true, d.gas);
    dial(lost);
    int level = live ? s.strength : 0;
    footer(d.gain == 0 ? 0 : level);
    c.restore();
    host.frame(this);
  }

  private float x(MotionEvent e, int i) {
    return (e.getX(i) - ox) / scale;
  }

  private float y(MotionEvent e, int i) {
    return (e.getY(i) - oy) / scale;
  }

  private int hit(float x, float y) {
    if (y < 66) {
      if (y < 0 || x > w) return 0;
      if (x >= w - 68) return SETTINGS;
      if (x >= w - 216) return PAIR;
    } else if (x <= side + 26) return y < 141 ? DOWN : BRAKE;
    else if (x >= w - 26 - side) return y < 141 ? UP : GAS;
    else if (y >= 316 && x <= 38 + side + aux) return CLUTCH;
    else if (y >= 316 && x >= w - 38 - side - aux) return HAND;
    else if (abs(x - cx) < 136 && y < 316) {
      if (d.touch) return STEER;
      if (y >= 257 && abs(x - cx) <= 68) return CENTER;
    }
    return 0;
  }

  private void update(int target, float x, float y) {
    float level = Drive.unit((310 - y) / 145);
    switch (target) {
      case BRAKE:
        d.brake = level;
        break;
      case GAS:
        d.gas = level;
        break;
      case STEER:
        d.steering = max(-1, min(1, (x - cx) / 110)) * (d.invert ? -1 : 1);
        break;
      default:
        d.buttons |= target;
    }
  }

  private void release(int target) {
    switch (target) {
      case BRAKE:
        d.brake = 0;
        break;
      case GAS:
        d.gas = 0;
        break;
      case STEER:
        d.steering = 0;
        break;
      default:
        d.buttons &= ~target;
    }
  }

  // Once the original target is left, returning to it cannot revive the tap.
  private boolean inside(MotionEvent e) {
    int i = e.findPointerIndex(pendingId);
    if (i < 0 || hit(x(e, i), y(e, i)) != pendingTarget) return false;
    for (int h = 0; h < e.getHistorySize(); h++) {
      float hx = (e.getHistoricalX(i, h) - ox) / scale;
      float hy = (e.getHistoricalY(i, h) - oy) / scale;
      if (hit(hx, hy) != pendingTarget) return false;
    }
    return true;
  }

  private void releaseOwners() {
    pendingId = -1;
    for (int j = 0; j < owners.size(); j++) release(owners.valueAt(j));
    owners.clear();
  }

  void releaseAll() {
    releaseOwners();
    host.publish();
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (host.panel || !host.playing || d.full || scale <= 0) return false;
    if (!host.motion.accepts(e)) return true;
    int a = e.getActionMasked();
    if (a == MotionEvent.ACTION_CANCEL) {
      releaseAll();
      invalidate();
      return true;
    }
    int i = e.getActionIndex(), id = e.getPointerId(i);
    int commit = 0;
    if (a == MotionEvent.ACTION_DOWN) releaseOwners();
    if (pendingId != -1 && !inside(e)) pendingId = -1;
    if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
      int target = hit(x(e, i), y(e, i));
      if (target >= SETTINGS) {
        if (pendingId == -1) {
          pendingId = id;
          pendingTarget = target;
        }
      } else if (target != 0 && owners.indexOfValue(target) < 0) {
        owners.put(id, target);
      }
    }
    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
      boolean cancelled = MotionSource.cancelledPointer(e);
      if (pendingId == id) {
        if (!cancelled) commit = pendingTarget;
        pendingId = -1;
      }
      release(owners.get(id));
      owners.delete(id);
      if (a == MotionEvent.ACTION_UP && !cancelled) performClick();
    }
    // Navigation neutralizes and detaches the drive. Never republish from this event afterwards.
    if (commit == SETTINGS) {
      host.settings();
      return true;
    }
    if (commit == PAIR) {
      host.pairing();
      return true;
    }
    if (commit == CENTER) {
      d.center();
      centered = System.nanoTime() + 650 * Link.MS;
    }
    for (int j = 0; j < e.getPointerCount(); j++) {
      int control = owners.get(e.getPointerId(j));
      if (control != 0) update(control, x(e, j), y(e, j));
    }
    host.publish();
    invalidate();
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
