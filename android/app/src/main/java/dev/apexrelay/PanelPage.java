package dev.apexrelay;

import static dev.apexrelay.Dashboard.*;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.*;
import android.widget.*;

/** Common landscape layout primitives for the two non-driving pages. */
abstract class PanelPage extends LinearLayout {
  static final int SURFACE = 0xff151d26, RIM = 0xff2c3743, DIM = 0xffaab6c5;
  final MainActivity host;
  final Drive d;
  final Typeface font, display;
  final boolean compact;
  final int gap;

  PanelPage(MainActivity host) {
    super(host);
    this.host = host;
    d = host.drive;
    font = getResources().getFont(R.font.barlowsemibold);
    display = getResources().getFont(R.font.barlowbolditalic);
    setOrientation(VERTICAL);
    setBackgroundColor(BLACK);
    compact = getResources().getConfiguration().screenHeightDp < 370;
    gap = compact ? 12 : 18;
  }

  int dp(float value) {
    return Math.round(getResources().getDisplayMetrics().density * value);
  }

  LinearLayout stack() {
    LinearLayout l = new LinearLayout(host);
    l.setOrientation(VERTICAL);
    return l;
  }

  LinearLayout line() {
    LinearLayout l = new LinearLayout(host);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  TextView text(String s, float size, int color) {
    TextView v = new TextView(host);
    v.setText(s);
    v.setTextSize(size);
    v.setTypeface(font);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    return v;
  }

  TextView title(String s, float size) {
    TextView v = text(s, size, WHITE);
    v.setTypeface(display);
    return v;
  }

  TextView caption(String s) {
    TextView v = text(s, 11, MUTED);
    v.setLetterSpacing(.11f);
    return v;
  }

  GradientDrawable box(int color, int border, int radius) {
    GradientDrawable a = new GradientDrawable();
    a.setCornerRadius(dp(radius));
    a.setColor(color);
    if (border != 0) a.setStroke(dp(1), border);
    return a;
  }

  void clickable(View v, int base, int edge, int r, Runnable callback) {
    v.setBackground(
        new RippleDrawable(ColorStateList.valueOf(0x24ffffff), box(base, edge, r), null));
    v.setOnClickListener(x -> callback.run());
    v.setFocusable(true);
  }

  TextView button(String name, boolean bright, Runnable run) {
    TextView v = text(name, 16, bright ? BLACK : WHITE);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(48));
    v.setPadding(dp(12), dp(5), dp(12), dp(5));
    clickable(v, bright ? LIME : 0xff212b37, bright ? 0 : RIM, 13, run);
    return v;
  }

  void flex(LinearLayout row, View view, float weight, int left) {
    LayoutParams lp = new LayoutParams(0, -2, weight);
    lp.leftMargin = dp(left);
    row.addView(view, lp);
  }

  void addBelow(LinearLayout col, View v, int top) {
    LayoutParams lp = new LayoutParams(-1, -2);
    lp.topMargin = dp(top);
    col.addView(v, lp);
  }

  void spacer(LinearLayout row, int width) {
    row.addView(new Space(host), dp(width), 1);
  }

  ScrollView scroll(View v) {
    ScrollView s = new ScrollView(host);
    s.addView(v, new ScrollView.LayoutParams(-1, -2));
    s.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
    return s;
  }

  void grow(View v) {
    addView(v, new LayoutParams(-1, 0, 1));
  }

  void padded(LinearLayout v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }
}
