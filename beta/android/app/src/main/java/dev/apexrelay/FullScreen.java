package dev.apexrelay;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;

/** A completely unobstructed surface. System Back returns to the garage. */
final class FullScreen extends View {
  static final int NAVY = 0xff111132, GREEN = 0xff32aa00, RED = 0xffff0033, YELLOW = 0xffffff00;
  private final MainActivity host;
  private final Drive d;
  private final SwipeControls input;
  private final Paint fill = new Paint();
  private final ConnectionWarning warning;
  private float xPixels, yPixels;

  FullScreen(MainActivity host) {
    super(host);
    this.host = host;
    d = host.drive;
    input = new SwipeControls(d);
    warning = new ConnectionWarning(this, true);
    setContentDescription("Swipe left half for brake, right half for throttle. Back to home.");
    setFocusable(true);
    configureDensity();
  }

  private void configureDensity() {
    DisplayMetrics m = getResources().getDisplayMetrics();
    xPixels = perMm(m.xdpi, m.densityDpi);
    yPixels = perMm(m.ydpi, m.densityDpi);
  }

  static float perMm(float dpi, int densityDpi) {
    return (dpi >= 70 && dpi <= 1100 ? dpi : densityDpi) / 25.4f;
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    configureDensity();
    releaseAll();
  }

  private void move(MotionEvent e, int history) {
    for (int i = 0; i < e.getPointerCount(); i++) {
      float x = history < 0 ? e.getX(i) : e.getHistoricalX(i, history);
      float y = history < 0 ? e.getY(i) : e.getHistoricalY(i, history);
      input.move(e.getPointerId(i), x / xPixels, y / yPixels);
    }
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (host.panel || !host.playing || !d.full) return false;
    if (!host.motion.accepts(e)) return true;
    int a = e.getActionMasked(), i = e.getActionIndex();
    if (a == MotionEvent.ACTION_CANCEL) {
      releaseAll();
      return true;
    }
    if (a == MotionEvent.ACTION_DOWN) input.releaseFingers();
    if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
      input.begin(
          e.getPointerId(i),
          e.getX(i) >= getWidth() / 2f,
          e.getX(i) / xPixels,
          e.getY(i) / yPixels,
          e.getEventTime());
    }
    for (int h = 0; h < e.getHistorySize(); h++) move(e, h);
    move(e, -1);
    if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_POINTER_UP) {
      if (MotionSource.cancelledPointer(e)) {
        input.release(e.getPointerId(i));
      } else {
        input.end(e.getPointerId(i), e.getEventTime());
        if (a == MotionEvent.ACTION_UP) performClick();
      }
    }
    input.apply(e.getEventTime());
    host.publish();
    invalidate();
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }

  void releaseAll() {
    input.cancel();
    host.publish();
  }

  private static void band(Canvas c, Paint p, float l, float r, float level, int color) {
    if (level <= 0) return;
    float height = c.getHeight(), line = height * .7f * level;
    p.setColor(color);
    c.drawRect(l, 0, r, line, p);
    p.setColor(YELLOW);
    c.drawRect(l, line, r, level >= 1 ? height : line + Math.max(2, height * .013f), p);
  }

  static void drawFeedback(Canvas c, Paint p, float brake, float gas, float steering) {
    float width = c.getWidth();
    c.drawColor(NAVY);
    band(c, p, 0, gas > 0 ? width / 2 : width, brake, RED);
    band(c, p, brake > 0 ? width / 2 : 0, width, gas, GREEN);
    float edge = .30f * width * Math.abs(steering);
    p.setColor(0xffffffff);
    if (steering > 0) c.drawRect(width - edge, 0, width, c.getHeight(), p);
    else if (steering < 0) c.drawRect(0, 0, edge, c.getHeight(), p);
  }

  @Override
  protected void onDraw(Canvas canvas) {
    input.apply(SystemClock.uptimeMillis());
    drawFeedback(canvas, fill, d.brake, d.gas, d.steering);
    Link.State state = host.link == null ? Link.State.OFF : host.link.state;
    float scale = Math.min(getWidth() / 350f, getHeight() / 315f);
    warning.draw(
        canvas,
        host.connectionLost(state),
        host.motion.warning(),
        getWidth() * .5f,
        getHeight() * .5f,
        scale);
    host.frame(this);
  }
}
