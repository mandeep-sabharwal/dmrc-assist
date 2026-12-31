package com.dmrcassist.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view builders so screens read like the design. */
final class Ui {
    static final int WHITE = 0xFFFFFFFF;
    static final String[] ACCENT_NAMES = {"Teal", "Blue", "Purple", "Orange", "Pink"};
    /** light fill, dark fill, bright (on dark), light tint, dark tint, text on light tint */
    private static final int[][] ACCENTS = {
            {0xFF0B6E69, 0xFF12867F, 0xFF7FD6CF, 0xFFE2F0EF, 0xFF16302F, 0xFF084F4B},
            {0xFF1D5FBF, 0xFF2F73D9, 0xFF9CC3FF, 0xFFE4EDFB, 0xFF172A45, 0xFF12407F},
            {0xFF6A3FA0, 0xFF8259BE, 0xFFCDB1F5, 0xFFEEE7F7, 0xFF2A2040, 0xFF482A70},
            {0xFFB45309, 0xFFBD5E0C, 0xFFFFC48A, 0xFFFBEBDD, 0xFF3A2712, 0xFF7A3806},
            {0xFFB0185E, 0xFFC92F75, 0xFFFF9EC6, 0xFFFBE4EE, 0xFF3D1A2B, 0xFF7C1042}};
    static int swatch(int i) { return ACCENTS[i][0]; }
    int mint;
    boolean dark;
    int ink, muted, bg, surface, header, border, teal, accent, tint, tintText, amber, chipOn, chipOnText;

    void theme(boolean night, int choice) {
        int[] a = ACCENTS[choice];
        mint = a[2];
        dark = night;
        ink = night ? 0xFFECEEF2 : 0xFF14181F;
        muted = night ? 0xFFA2A9B4 : 0xFF5B616B;
        bg = night ? 0xFF0E1116 : 0xFFF3F3F1;
        surface = night ? 0xFF1A1F27 : 0xFFFFFFFF;
        header = night ? 0xFF161B23 : 0xFF14181F;
        border = night ? 0xFF363D49 : 0xFFD5D7DB;
        teal = night ? a[1] : a[0];
        accent = night ? a[2] : a[0];
        tint = night ? a[4] : a[3];
        tintText = night ? a[2] : a[5];
        amber = night ? 0xFF352C14 : 0xFFFFF3D6;
        chipOn = night ? 0xFFECEEF2 : 0xFF14181F;
        chipOnText = night ? 0xFF14181F : 0xFFFFFFFF;
    }

    final Context c;
    final Typeface regular, semi, display;
    float textScale = 1f;

    Ui(Context c) {
        this.c = c;
        theme(false, 0);
        regular = Typeface.createFromAsset(c.getAssets(), "fonts/inter_400.ttf");
        semi = Typeface.createFromAsset(c.getAssets(), "fonts/inter_600.ttf");
        display = Typeface.createFromAsset(c.getAssets(), "fonts/grotesk_700.ttf");
    }

    int dp(float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    TextView text(String s, float sp, int color, Typeface face) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp * textScale);
        t.setTextColor(color);
        t.setTypeface(face);
        return t;
    }

    TextView body(String s) { return text(s, 15, ink, regular); }
    TextView bold(String s) { return text(s, 16, ink, semi); }
    TextView small(String s) { return text(s, 13, muted, regular); }
    TextView heading(String s) { return text(s, 19, ink, display); }

    static GradientDrawable round(int fill, float radius, int stroke, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) d.setStroke(strokeWidth, stroke);
        return d;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card(int fill) {
        LinearLayout l = column();
        l.setBackground(round(fill, dp(18), 0, 0));
        l.setElevation(dp(2));
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        return l;
    }

    LinearLayout card() { return card(surface); }

    TextView button(String label, boolean filled, View.OnClickListener on) {
        TextView t = text(label, 16, filled ? WHITE : accent, semi);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(50));
        t.setBackground(filled ? round(teal, dp(12), 0, 0) : round(surface, dp(12), accent, dp(1)));
        click(t, on);
        return t;
    }

    void click(View v, View.OnClickListener on) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(on);
        Drawable base = v.getBackground();
        if (!(base instanceof RippleDrawable))
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x40FFFFFF : 0x2A000000), base,
                    base == null ? round(WHITE, dp(12), 0, 0) : null));
    }

    ImageView icon(int res, int color, int size) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setColorFilter(color);
        i.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return i;
    }

    TextView pill(String label, int fill, int color) {
        TextView t = text(label, 12, color, semi);
        t.setBackground(round(fill, dp(30), 0, 0));
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        return t;
    }

    static int onColor(int line) { return line == 0xFFF2C200 ? 0xFF14181F : WHITE; }

    /** Adds a full-width child with a top margin. */
    <T extends View> T add(LinearLayout parent, T child, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        parent.addView(child, p);
        return child;
    }

    /** Adds a child that shares a row equally with its siblings. */
    <T extends View> T share(LinearLayout row, T child, float weight, int left) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, weight);
        p.leftMargin = dp(left);
        row.addView(child, p);
        return child;
    }
}
