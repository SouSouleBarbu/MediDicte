package org.diclair.ime;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Ui {
  static final int PAPER = 0xFFF1F6F5,
      INK = 0xFF103C40,
      MUTED = 0xFF476569,
      JADE = 0xFF006E64,
      PALE = 0xFFD9EFEB,
      WHITE = Color.WHITE,
      RED = 0xFFAC323D;

  static int dp(Context c, int v) {
    return Math.round(v * c.getResources().getDisplayMetrics().density);
  }

  static GradientDrawable bg(Context c, int color, int r) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(c, r));
    return g;
  }

  static void pad(View v, int x, int y) {
    int h = dp(v.getContext(), x), w = dp(v.getContext(), y);
    v.setPadding(h, w, h, w);
  }

  static LinearLayout col(Context c) {
    LinearLayout l = new LinearLayout(c);
    l.setOrientation(LinearLayout.VERTICAL);
    return l;
  }

  static LinearLayout row(Context c) {
    LinearLayout l = new LinearLayout(c);
    l.setGravity(Gravity.CENTER_VERTICAL);
    return l;
  }

  static void space(LinearLayout parent, int n) {
    int d = dp(parent.getContext(), n);
    parent.addView(new Space(parent.getContext()), d, d);
  }

  static TextView label(Context c, String s, int sp, int color, boolean bold) {
    TextView t = new TextView(c);
    t.setText(s);
    t.setTextColor(color);
    t.setTextSize(sp);
    t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
    t.setIncludeFontPadding(false);
    t.setLineSpacing(dp(c, 2), 1);
    return t;
  }

  static Button btn(Context c, String s, boolean strong, View.OnClickListener action) {
    Button b = new Button(c);
    b.setAllCaps(false);
    b.setTextSize(15);
    b.setMinimumHeight(0);
    b.setMinHeight(0);
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setText(s);
    b.setGravity(Gravity.CENTER);
    pad(b, 12, 8);
    b.setStateListAnimator(null);
    b.setOnClickListener(action);
    tint(b, strong ? JADE : PALE, strong ? WHITE : INK);
    return b;
  }

  static void tint(Button b, int bg, int fg) {
    b.setTextColor(fg);
    b.setBackground(
        new RippleDrawable(ColorStateList.valueOf(0x3371A7A0), bg(b.getContext(), bg, 18), null));
  }

  static void full(LinearLayout l, View v, int h) {
    l.addView(v, MATCH_PARENT, dp(l.getContext(), h));
  }

  static void flex(LinearLayout l, View v, int h, float weight) {
    l.addView(v, new LinearLayout.LayoutParams(0, h > 0 ? dp(l.getContext(), h) : h, weight));
  }

  static LinearLayout brand(Context c, boolean small) {
    LinearLayout l = row(c);
    addLogo(l,small);
    space(l, 10);
    l.addView(label(c, c.getString(R.string.app_name), small ? 18 : 25, INK, true));
    return l;
  }
  static void addLogo(LinearLayout l,boolean small){
    Context c=l.getContext();
    ImageView i = new ImageView(c);
    i.setImageResource(R.drawable.ic_medidicte);
    int d = dp(c, small ? 30 : 42);
    i.setBackground(bg(c, INK, small ? 10 : 14));
    i.setClipToOutline(true);
    l.addView(i, d, d);
  }
}
