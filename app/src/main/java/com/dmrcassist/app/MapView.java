package com.dmrcassist.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Schematic network drawn on a canvas: drag to pan, pinch or double-tap to zoom. */
final class MapView extends View {
    interface OnStation { void open(String station); }

    private final Metro metro;
    private final float density;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG),
            label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private final List<String> byPriority = new ArrayList<String>();
    private float scale, minScale, tx, ty;
    private int ink = 0xFF14181F, paper = 0xFFFFFFFF;
    private List<Router.Leg> route;
    private float progress;
    private ValueAnimator train, zooming;
    /** Line names picked in the legend; empty means every line. */
    private final Set<String> only = new HashSet<String>();
    /** Stations on whatever is currently drawn. */
    private final Set<String> visible = new HashSet<String>();
    private String viewKey = "";

    void theme(int ink, int paper) {
        this.ink = ink;
        this.paper = paper;
        label.setColor(ink);
        setBackgroundColor(paper);
        invalidate();
    }

    /**
     * Draws either a journey on its own, or the picked lines (all of them if none is picked).
     * The view is refitted only when that choice changes, so pan and zoom otherwise survive.
     */
    void show(List<Router.Leg> legs, Set<String> lines) {
        String key = lines.toString() + (legs == null ? "" : String.valueOf(System.identityHashCode(legs)));
        route = legs;
        only.clear();
        only.addAll(lines);
        refreshVisible();
        if (!key.equals(viewKey)) {
            viewKey = key;
            if (getWidth() > 0) fit(getWidth(), getHeight());
        }
        if (train != null) train.cancel();
        train = null;
        if (legs != null && !legs.isEmpty()) startTrain();
        invalidate();
    }

    private boolean drawn(Metro.Line line) { return only.isEmpty() || only.contains(line.name); }

    private void refreshVisible() {
        visible.clear();
        if (route != null) {
            for (Router.Leg leg : route) visible.addAll(leg.stops);
        } else {
            for (Metro.Line line : metro.lines) if (drawn(line)) visible.addAll(line.stops);
        }
    }

    /** Scales and centres the picture on what is visible. */
    private void fit(int w, int h) {
        float[] all = bounds(metro.pos.keySet());
        float pad = 20 * density;
        minScale = Math.min((w - 2 * pad) / (all[2] - all[0]), (h - 2 * pad) / (all[3] - all[1]));
        float[] b = visible.isEmpty() ? all : bounds(visible);
        // A short line or journey is enlarged, but not without limit.
        scale = Math.min(minScale * 7, Math.min((w - 6 * pad) / Math.max(1, b[2] - b[0]),
                (h - 2 * pad) / Math.max(1, b[3] - b[1])));
        scale = Math.max(minScale, scale);
        tx = w / 2f - (b[0] + b[2]) / 2 * scale;
        ty = h / 2f - (b[1] + b[3]) / 2 * scale;
    }

    private float[] bounds(Iterable<String> stations) {
        float l = Float.MAX_VALUE, t = Float.MAX_VALUE, r = -Float.MAX_VALUE, b = -Float.MAX_VALUE;
        for (String s : stations) {
            float[] p = metro.pos.get(s);
            l = Math.min(l, p[0]);
            r = Math.max(r, p[0]);
            t = Math.min(t, p[1]);
            b = Math.max(b, p[1]);
        }
        return new float[]{l, t, r, b};
    }

    private void startTrain() {
        int hops = 0;
        for (Router.Leg l : route) hops += l.hops();
        train = ValueAnimator.ofFloat(0, 1);
        train.setDuration(Math.max(2500, Math.min(12000, hops * 320L)));
        train.setRepeatCount(ValueAnimator.INFINITE);
        train.setInterpolator(new LinearInterpolator());
        train.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                progress = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        train.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (train != null) train.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (route != null && !route.isEmpty() && (train == null || !train.isRunning())) startTrain();
    }

    MapView(Context c, final Metro metro, Typeface face, final OnStation listener) {
        super(c);
        this.metro = metro;
        density = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        label.setTypeface(face);
        label.setColor(ink);
        label.setTextSize(11 * density);
        for (String s : metro.pos.keySet()) if (metro.linesAt(s).size() > 1) byPriority.add(s);
        for (String s : metro.pos.keySet()) if (metro.linesAt(s).size() == 1) byPriority.add(s);
        visible.addAll(metro.pos.keySet());
        setContentDescription("Delhi Metro schematic map. Use the Stations list for a text version.");

        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoom(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                tx -= dx;
                ty -= dy;
                invalidate();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                final float x = e.getX(), y = e.getY(), start = scale;
                if (zooming != null) zooming.cancel();
                zooming = ValueAnimator.ofFloat(1, scale >= minScale * 7 ? minScale / scale : 2);
                zooming.setDuration(260);
                zooming.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        zoom(start * (Float) a.getAnimatedValue() / scale, x, y);
                    }
                });
                zooming.start();
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                String best = null;
                float bestD = 24 * density;
                for (Map.Entry<String, float[]> s : metro.pos.entrySet()) {
                    if (!visible.contains(s.getKey())) continue;
                    float d = (float) Math.hypot(sx(s.getValue()) - e.getX(), sy(s.getValue()) - e.getY());
                    if (d < bestD) {
                        bestD = d;
                        best = s.getKey();
                    }
                }
                if (best != null) listener.open(best);
                return true;
            }
        });
    }

    private void zoom(float factor, float fx, float fy) {
        float next = Math.max(minScale, Math.min(scale * factor, minScale * 14));
        float k = next / scale;
        tx = fx - (fx - tx) * k;
        ty = fy - (fy - ty) * k;
        scale = next;
        invalidate();
    }

    private float sx(float[] p) { return p[0] * scale + tx; }
    private float sy(float[] p) { return p[1] * scale + ty; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { fit(w, h); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        pinch.onTouchEvent(e);
        if (!pinch.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.clipRect(0, 0, getWidth(), getHeight());
        float zoom = scale / minScale;
        stroke.setStrokeWidth(Math.min(3 + zoom, 8) * density);
        for (Metro.Line line : metro.lines) {
            if (route != null || !drawn(line)) continue;
            stroke.setColor(line.color);
            stroke.setPathEffect(null);
            Path path = new Path();
            for (int i = 0; i < line.stops.size(); i++) {
                float[] p = metro.pos.get(line.stops.get(i));
                if (i == 0) path.moveTo(sx(p), sy(p));
                else path.lineTo(sx(p), sy(p));
            }
            if (line.loop) path.close();
            canvas.drawPath(path, stroke);
        }
        float[] a = metro.pos.get(Router.WALK_A), b = metro.pos.get(Router.WALK_B);
        stroke.setColor(0xFF8A919C);
        stroke.setStrokeWidth(2 * density);
        stroke.setPathEffect(new DashPathEffect(new float[]{4 * density, 4 * density}, 0));
        if (visible.contains(Router.WALK_A) && visible.contains(Router.WALK_B))
            canvas.drawLine(sx(a), sy(a), sx(b), sy(b), stroke);
        stroke.setPathEffect(null);
        if (route != null) drawRoute(canvas);

        for (String s : byPriority) {
            float[] p = metro.pos.get(s);
            boolean change = metro.linesAt(s).size() > 1;
            boolean focused = route != null || !only.isEmpty();
            if (!visible.contains(s) || (!change && !focused && zoom < 2)) continue;
            float radius = (change ? 4.5f : 2.5f) * density;
            fill.setColor(paper);
            canvas.drawCircle(sx(p), sy(p), radius, fill);
            stroke.setColor(ink);
            stroke.setStrokeWidth((change ? 2 : 1) * density);
            canvas.drawCircle(sx(p), sy(p), radius, stroke);
        }

        // Labels: interchanges first, and never drawn on top of one another.
        List<RectF> used = new ArrayList<RectF>();
        float h = label.getTextSize();
        for (String s : byPriority) {
            boolean focused = route != null || !only.isEmpty();
            if (!visible.contains(s) || (metro.linesAt(s).size() == 1 && !focused && zoom < 3)) continue;
            float[] p = metro.pos.get(s);
            float x = sx(p) + 8 * density, y = sy(p) + h / 3, w = label.measureText(s);
            if (x > getWidth() || y < 0 || y - h > getHeight()) continue;
            if (x + w > getWidth()) x = sx(p) - 8 * density - w;
            if (x + w < 0) continue;
            RectF box = new RectF(x - 2, y - h, x + w + 2, y + 4);
            boolean clash = false;
            for (RectF u : used) if (RectF.intersects(u, box)) { clash = true; break; }
            if (clash) continue;
            used.add(box);
            fill.setColor((paper & 0x00FFFFFF) | 0xD9000000);
            canvas.drawRect(box, fill);
            canvas.drawText(s, x, y, label);
        }
    }

    private void drawRoute(Canvas canvas) {
        List<float[]> points = new ArrayList<float[]>();
        float width = stroke.getStrokeWidth();
        for (Router.Leg leg : route) {
            Path path = new Path();
            for (int i = 0; i < leg.stops.size(); i++) {
                float[] p = metro.pos.get(leg.stops.get(i));
                points.add(p);
                if (i == 0) path.moveTo(sx(p), sy(p));
                else path.lineTo(sx(p), sy(p));
            }
            stroke.setColor(leg.line.color);
            stroke.setStrokeWidth(Math.min(5 + scale / minScale, 11) * density);
            canvas.drawPath(path, stroke);
        }
        stroke.setStrokeWidth(width);
        if (points.size() < 2) return;
        float at = progress * (points.size() - 1);
        int i = Math.min((int) at, points.size() - 2);
        float[] a = points.get(i), b = points.get(i + 1);
        float t = at - i, x = sx(a) + (sx(b) - sx(a)) * t, y = sy(a) + (sy(b) - sy(a)) * t;
        fill.setColor(ink);
        canvas.drawCircle(x, y, 9 * density, fill);
        fill.setColor(paper);
        canvas.drawCircle(x, y, 4 * density, fill);
    }
}
