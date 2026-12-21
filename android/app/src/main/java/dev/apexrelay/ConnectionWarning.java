package dev.apexrelay;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Painted on the control surface so the warning never takes focus or intercepts a finger. */
final class ConnectionWarning {
  static final int RED = 0xffb91f36;
  static final int LIGHT = 0xffff746e;
  private static final String TITLE = "PC connection lost";
  private final String hint;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final View owner;
  private boolean visible;

  ConnectionWarning(View owner, boolean fullScreen) {
    this.owner = owner;
    hint = fullScreen ? "Press Back for connection help." : "Open Link Setup or press Back.";
    paint.setTypeface(owner.getResources().getFont(R.font.barlowsemibold));
    paint.setTextAlign(Paint.Align.CENTER);
    paint.setStrokeCap(Paint.Cap.ROUND);
  }

  void draw(Canvas c, boolean lost, float x, float y, float scale) {
    if (lost && !visible) owner.announceForAccessibility(TITLE + ". " + hint);
    visible = lost;
    if (!lost) return;
    c.save();
    c.translate(x, y);
    c.scale(scale, scale);
    paint.setColor(0x55000000);
    c.drawRoundRect(-140, -34, 140, 39, 14, 14, paint);
    paint.setColor(RED);
    c.drawRoundRect(-140, -37, 140, 37, 14, 14, paint);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1.4f);
    paint.setColor(LIGHT);
    c.drawRoundRect(-140, -37, 140, 37, 14, 14, paint);
    paint.setColor(Color.WHITE);
    paint.setStrokeWidth(2.4f);
    c.drawCircle(-108, 0, 15, paint);
    paint.setStrokeWidth(3.3f);
    c.drawLine(-108, -7, -108, 1, paint);
    paint.setStyle(Paint.Style.FILL);
    c.drawCircle(-108, 7, 1.8f, paint);
    paint.setTextSize(22);
    c.drawText(TITLE, 21, -2, paint);
    paint.setTextSize(15);
    c.drawText(hint, 21, 19, paint);
    c.restore();
  }
}
