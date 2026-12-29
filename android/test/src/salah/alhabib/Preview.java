package salah.alhabib;

import android.app.Activity;
import android.appwidget.*;
import android.content.ComponentName;
import android.os.Bundle;
import android.text.Layout;
import android.util.Log;
import android.view.*;
import android.widget.*;

/** Test only: draws the widgets at given sizes and at a given time, and logs any text that does not fit. */
public class Preview extends Activity {
  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    float d = getResources().getDisplayMetrics().density;
    LinearLayout all = new LinearLayout(this);
    all.setOrientation(LinearLayout.VERTICAL);
    all.setPadding((int) (12 * d), (int) (40 * d), 0, 0);
    all.setBackgroundColor(0xFFC9B49A);
    setContentView(all);
    if (getIntent().getBooleanExtra("host", false)) { // a real widget, through the system
      AppWidgetHost h = new AppWidgetHost(this, 7);
      AppWidgetManager m = AppWidgetManager.getInstance(this);
      for (Class<?> k : Widget.ALL) {
        int id = h.allocateAppWidgetId(), hh = k == Widget.Large.class ? 340 : 160, w = k == Widget.Small.class ? 165 : 350;
        Bundle o = new Bundle();
        o.putInt("appWidgetMinWidth", w); o.putInt("appWidgetMaxWidth", w); o.putInt("appWidgetMinHeight", hh); o.putInt("appWidgetMaxHeight", hh);
        o.putParcelableArrayList("appWidgetSizes", new java.util.ArrayList<>(java.util.Arrays.asList(new android.util.SizeF(w, hh))));
        boolean ok = m.bindAppWidgetIdIfAllowed(id, new ComponentName(this, k), o);
        Log.i("PREVIEW", "bound " + k.getSimpleName() + " " + ok);
        if (ok) all.addView(h.createView(getApplicationContext(), id, m.getAppWidgetInfo(id)), params(w, hh, d));
      }
      h.startListening();
      return;
    }
    Times.fake = Times.at(java.time.LocalDate.parse(getIntent().getStringExtra("day")), getIntent().getIntExtra("min", 0));
    for (String s : getIntent().getStringExtra("sizes").split(",")) {
      String[] wh = s.split("x");
      int w = Integer.parseInt(wh[0]), hh = Integer.parseInt(wh[1]);
      View v = Widget.build(this, new Times(this), Widget.kind(w, hh)).apply(this, all);
      all.addView(v, params(w, hh, d));
      v.postDelayed(() -> check(v, s + " " + getIntent().getStringExtra("day") + " " + getIntent().getIntExtra("min", 0)), 700);
    }
  }
  private static LinearLayout.LayoutParams params(int w, int h, float d) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) (w * d), (int) (h * d));
    p.bottomMargin = (int) (8 * d);
    return p;
  }
  private void check(View v, String where) {
    if (v.getVisibility() != View.VISIBLE) return;
    if (v instanceof TextView && ((TextView) v).length() > 0) {
      TextView t = (TextView) v;
      Layout l = t.getLayout();
      boolean cut = l == null || l.getHeight() > t.getHeight() + 1 || l.getEllipsisCount(l.getLineCount() - 1) > 0;
      View p = (View) t.getParent();
      if (cut || t.getBottom() > p.getHeight() + 1 || t.getRight() > p.getWidth() + 1 || t.getTop() < -1) Log.w("PREVIEW", "BAD " + where + " \"" + t.getText() + "\"");
    }
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        View c = g.getChildAt(i);
        if (c.getVisibility() == View.VISIBLE && c.getBottom() > g.getHeight() + 1) Log.w("PREVIEW", "BAD " + where + " part " + i + " is below the edge");
        check(c, where);
      }
      if (v.getId() == android.R.id.background) Log.i("PREVIEW", "checked " + where);
    }
  }
}
