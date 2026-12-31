package com.dmrcassist.app;

import android.graphics.Color;
import java.io.FileOutputStream;
import java.io.File;
import android.net.Uri;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.content.ClipData;
import android.content.ActivityNotFoundException;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Switch;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int HOME = 0, MAP = 1, FARES = 2, SETTINGS = 3;
    private static final int ROOT = 0, ROUTES = 1, GUIDE = 2, STATION = 3, TRIP = 4;
    private static final String[] TABS = {"Home", "Map", "Fares", "Settings"};

    private static final class Screen {
        final int tab, type;
        String station;
        Router.Mode mode;
        Router.Route route;
        int scroll;
        Screen(int tab, int type) { this.tab = tab; this.type = type; }
    }

    private interface Picked { void on(String station); }

    private Metro metro;
    private Router router;
    private Store store;
    private Ui ui;
    private final List<Screen> stack = new ArrayList<Screen>();
    private String from = "", to = "", fareFrom = "", fareTo = "";
    private ScrollView scroller;
    private View shotHeader, shotContent;
    private static final String NO_SHOT = "noShot";
    private static final String GITHUB = "https://github.com/mandeep-sabharwal";
    private MapView map;
    private Platforms platforms;
    private List<Timing.Stop> trip;
    /** elapsedRealtime at which the current trip would have started, after any corrections. */
    private long tripStart;
    private int tripShown, tripAlerted;
    private final Handler clock = new Handler();
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (trip == null) return;
            int now = tripIndex();
            alert(now);
            if (top().type == TRIP && now != tripShown) refresh();
            clock.postDelayed(this, 3000);
        }
    };
    private SiteInfo siteInfo;
    private List<Router.Leg> mapRoute;
    /** Lines picked on the map; empty shows all. */
    private final Set<String> mapLines = new LinkedHashSet<String>();
    /** How the next render enters: 1 forward, -1 back, 2 tab change, 0 no animation. */
    private int motion = 2;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            metro = Metro.load(getAssets().open("network.txt"));
        } catch (IOException e) {
            throw new IllegalStateException("Bundled network data is missing", e);
        }
        router = new Router(metro);
        store = new Store(this);
        ui = new Ui(this);
        try {
            platforms = Platforms.load(getAssets().open("site_platforms.txt"), getAssets().open("platforms.txt"));
            siteInfo = SiteInfo.load(getAssets().open("site_info.txt"));
        } catch (IOException e) {
            throw new IllegalStateException("Bundled platform data is missing", e);
        }
        from = known(store.get("from"));
        to = known(store.get("to"));
        fareFrom = from;
        fareTo = to;
        stack.add(new Screen(HOME, ROOT));
        render();
    }

    private String known(String station) { return metro.stations.containsKey(station) ? station : ""; }

    private Screen top() { return stack.get(stack.size() - 1); }

    private void push(Screen s) {
        if (scroller != null) top().scroll = scroller.getScrollY();
        stack.add(s);
        motion = 1;
        render();
    }

    private void tab(int tab) {
        stack.clear();
        stack.add(new Screen(tab, ROOT));
        motion = 2;
        if (tab != MAP) mapRoute = null;
        render();
    }

    /** Redraws the current screen without losing the scroll position. */
    private void refresh() {
        if (scroller != null) top().scroll = scroller.getScrollY();
        render();
    }

    @Override public void onBackPressed() {
        if (stack.size() > 1) {
            Screen gone = stack.remove(stack.size() - 1);
            if (gone.tab == MAP && gone.type == ROOT) mapRoute = null;
            motion = -1;
            render();
        } else if (top().tab != HOME) {
            tab(HOME);
        } else {
            super.onBackPressed();
        }
    }

    private void render() {
        String size = textSize();
        ui.textScale = size.equals("large") ? 1.18f : size.equals("small") ? 0.9f : 1f;
        ui.theme(night(), accentChoice());
        getWindow().setStatusBarColor(ui.header);
        getWindow().setNavigationBarColor(ui.surface);
        getWindow().setBackgroundDrawable(new ColorDrawable(ui.bg));
        final Screen s = top();
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);
        LinearLayout header = ui.column();
        float r = ui.dp(22);
        GradientDrawable headerShape = new GradientDrawable();
        headerShape.setColor(ui.header);
        headerShape.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        header.setBackground(headerShape);
        header.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
        LinearLayout content = ui.column();
        shotHeader = header;
        shotContent = content;
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(24));
        if (stack.size() > 1) {
            LinearLayout back = ui.row();
            back.addView(ui.icon(R.drawable.ic_back, ui.mint, 20));
            TextView label = ui.text("  Back", 15, ui.mint, ui.regular);
            back.addView(label);
            back.setPadding(0, ui.dp(8), ui.dp(24), ui.dp(12));
            ui.click(back, new View.OnClickListener() {
                @Override public void onClick(View v) { onBackPressed(); }
            });
            back.setTag(NO_SHOT);
            header.addView(back, new LinearLayout.LayoutParams(-2, -2));
        }

        scroller = null;
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if (s.type == ROOT && s.tab == MAP) {
            mapScreen(header, root);
        } else {
            if (s.type == ROUTES) routes(header, content);
            else if (s.type == GUIDE) guide(header, content);
            else if (s.type == STATION) station(header, content, s.station);
            else if (s.type == TRIP) tripScreen(header, content);
            else if (s.tab == HOME) home(header, content);
            else if (s.tab == FARES) tickets(header, content);
            else settings(header, content);
            scroller = new ScrollView(this);
            scroller.addView(content);
            root.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1));
            final ScrollView sv = scroller;
            sv.post(new Runnable() {
                @Override public void run() { sv.scrollTo(0, s.scroll); }
            });
        }
        root.addView(nav(s.tab), new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        if (s.type == TRIP) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (motion != 0) enter(header, content);
        motion = 0;
    }

    /** Slides a new screen in and lets its cards rise one after another. */
    private void enter(View header, LinearLayout content) {
        header.setAlpha(0);
        header.animate().alpha(1).setDuration(220);
        if (motion != 2) {
            content.setTranslationX(ui.dp(48) * motion);
            content.setAlpha(0);
            content.animate().translationX(0).alpha(1).setDuration(240).setInterpolator(new DecelerateInterpolator());
            return;
        }
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            child.setAlpha(0);
            child.setTranslationY(ui.dp(28));
            child.animate().alpha(1).translationY(0).setStartDelay(Math.min(i, 7) * 45L).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator());
        }
    }

    private boolean night() {
        String choice = store.get("theme");
        if (choice.length() > 0) return choice.equals("dark");
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        refresh();
    }

    private View nav(int active) {
        int[] icons = {R.drawable.ic_home, R.drawable.ic_map, R.drawable.ic_ticket, R.drawable.ic_settings};
        LinearLayout bar = ui.row();
        bar.setBackgroundColor(ui.surface);
        bar.setPadding(ui.dp(4), ui.dp(6), ui.dp(4), ui.dp(6));
        for (int i = 0; i < TABS.length; i++) {
            final int index = i;
            boolean on = i == active;
            LinearLayout item = ui.column();
            item.setGravity(Gravity.CENTER);
            item.setMinimumHeight(ui.dp(54));
            FrameLayout halo = new FrameLayout(this);
            if (on) halo.setBackground(Ui.round(ui.tint, ui.dp(16), 0, 0));
            halo.addView(ui.icon(icons[i], on ? ui.tintText : ui.muted, 22),
                    new FrameLayout.LayoutParams(ui.dp(22), ui.dp(22), Gravity.CENTER));
            item.addView(halo, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(30)));
            TextView t = ui.text(TABS[i], 11, on ? ui.tintText : ui.muted, on ? ui.semi : ui.regular);
            t.setSingleLine();
            item.addView(t, new LinearLayout.LayoutParams(-2, -2));
            item.setSelected(on);
            item.setContentDescription(TABS[i]);
            ui.click(item, new View.OnClickListener() {
                @Override public void onClick(View v) { tab(index); }
            });
            if (on && motion == 2) {
                halo.setScaleX(0.4f);
                halo.animate().scaleX(1).setDuration(260).setInterpolator(new OvershootInterpolator());
            }
            ui.share(bar, item, 1, 0);
        }
        return bar;
    }

    private void title(LinearLayout header, String title, String sub) {
        header.addView(ui.text(title, 25, Ui.WHITE, ui.display));
        if (sub != null) ui.add(header, ui.text(sub, 13, ui.mint, ui.regular), 4);
    }

    // ---------------------------------------------------------------- Home

    private static String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 4 && h < 12 ? "Good morning" : h >= 12 && h < 17 ? "Good afternoon" : "Good evening";
    }

    private void home(LinearLayout header, LinearLayout body) {
        header.addView(ui.text("DMRC Assist \u00B7 " + greeting(), 14, ui.mint, ui.semi));
        ui.add(header, ui.text("Where to today?", 28, Ui.WHITE, ui.display), 4);

        LinearLayout search = ui.row();
        search.setBackground(Ui.round(0x22FFFFFF, ui.dp(14), 0, 0));
        search.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        search.addView(ui.icon(R.drawable.ic_search, ui.mint, 20));
        search.addView(ui.text("   Search any station", 15, 0xFFD5D9E0, ui.regular));
        ui.click(search, new View.OnClickListener() {
            @Override public void onClick(View v) {
                pick("Find a station", new Picked() {
                    @Override public void on(String station) { openStation(station); }
                });
            }
        });
        ui.add(header, search, 14);

        planner(body);
        if (trip != null)
            ui.add(body, ui.button("Resume trip to " + trip.get(trip.size() - 1).station, true, new View.OnClickListener() {
                @Override public void onClick(View v) { push(new Screen(HOME, TRIP)); }
            }), 12);
        if (!store.flag("hideFavourites")) favourites(body);
        if (!store.flag("hideSaved")) savedJourneys(body);
        if (!store.flag("hideRecent")) recentJourneys(body);
    }

    private void savedJourneys(LinearLayout body) {
        List<Store.Journey> saved = store.saved();
        ui.add(body, ui.heading("Saved journeys"), 22);
        if (saved.isEmpty()) {
            ui.add(body, ui.small("Plan a route and tap \u201cSave journey\u201d to keep it here."), 6);
            return;
        }
        ui.add(body, ui.small("Press and hold to remove."), 4);
        for (Store.Journey j : saved) journeyRow(body, j, true);
    }

    private void recentJourneys(LinearLayout body) {
        List<Store.Journey> recent = store.recent();
        if (recent.isEmpty()) return;
        LinearLayout head = ui.row();
        ui.share(head, ui.heading("Recent"), 1, 0);
        TextView clear = ui.text("Clear", 14, ui.accent, ui.semi);
        clear.setPadding(ui.dp(16), ui.dp(8), ui.dp(4), ui.dp(8));
        ui.click(clear, new View.OnClickListener() {
            @Override public void onClick(View v) {
                store.clearRecent();
                refresh();
            }
        });
        head.addView(clear);
        ui.add(body, head, 16);
        for (int i = 0; i < Math.min(4, recent.size()); i++) journeyRow(body, recent.get(i), false);
    }

    private TextView field(LinearLayout parent, String label, String value, final String prompt, final Picked onPick) {
        ui.add(parent, ui.small(label), 8);
        TextView f = ui.text(value.length() == 0 ? prompt : value, 16, value.length() == 0 ? ui.muted : ui.ink,
                value.length() == 0 ? ui.regular : ui.semi);
        f.setBackground(Ui.round(ui.bg, ui.dp(12), ui.border, ui.dp(1)));
        f.setPadding(ui.dp(14), ui.dp(13), ui.dp(14), ui.dp(13));
        f.setContentDescription(label + ": " + f.getText());
        ui.click(f, new View.OnClickListener() {
            @Override public void onClick(View v) { pick(prompt, onPick); }
        });
        ui.add(parent, f, 4);
        return f;
    }

    private void planner(LinearLayout body) {
        LinearLayout card = ui.card();
        field(card, "From", from, "Choose starting station", new Picked() {
            @Override public void on(String s) { from = s; store.put("from", s); refresh(); }
        });
        field(card, "To", to, "Choose destination", new Picked() {
            @Override public void on(String s) { to = s; store.put("to", s); refresh(); }
        });
        LinearLayout swap = ui.row();
        final ImageView arrows = ui.icon(R.drawable.ic_swap, ui.accent, 20);
        swap.addView(arrows);
        swap.addView(ui.text(" Swap", 14, ui.accent, ui.semi));
        swap.setPadding(ui.dp(12), ui.dp(10), ui.dp(8), ui.dp(10));
        ui.click(swap, new View.OnClickListener() {
            @Override public void onClick(View v) {
                arrows.animate().rotationBy(180).setDuration(200).withEndAction(new Runnable() {
                    @Override public void run() {
                        String x = from;
                        from = to;
                        to = x;
                        store.put("from", from);
                        store.put("to", to);
                        refresh();
                    }
                });
            }
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.gravity = Gravity.END;
        sp.topMargin = ui.dp(4);
        card.addView(swap, sp);
        ui.add(card, ui.button("Plan my journey", true, new View.OnClickListener() {
            @Override public void onClick(View v) { plan(from, to); }
        }), 4);
        ui.add(body, card, 14);
    }

    private void plan(String a, String b) {
        if (a.length() == 0 || b.length() == 0) {
            toast("Choose both stations first");
        } else if (a.equals(b)) {
            toast("Start and destination are the same station");
        } else {
            from = a;
            to = b;
            store.put("from", a);
            store.put("to", b);
            store.addRecent(a, b);
            Screen s = new Screen(HOME, ROUTES);
            s.mode = preferredMode();
            push(s);
        }
    }

    private void journeyRow(LinearLayout body, final Store.Journey j, boolean removable) {
        LinearLayout card = ui.card();
        LinearLayout row = ui.row();
        row.addView(ui.icon(removable ? R.drawable.ic_star : R.drawable.ic_route, ui.accent, 20));
        LinearLayout words = ui.column();
        String path = j.from + " \u2192 " + j.to;
        if (j.name.equals("-")) {
            words.addView(ui.body(path));
        } else {
            words.addView(ui.bold(j.name));
            ui.add(words, ui.small(path), 3);
        }
        ui.share(row, words, 1, 12);
        card.addView(row);
        ui.click(card, new View.OnClickListener() {
            @Override public void onClick(View v) { plan(j.from, j.to); }
        });
        if (removable) card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                popup("Remove \u201c" + j.name + "\u201d?", null, null, "Remove", new Runnable() {
                    @Override public void run() {
                        store.unsave(j.from, j.to);
                        refresh();
                    }
                });
                return true;
            }
        });
        ui.add(body, card, 10);
    }

    // ---------------------------------------------------------------- Routes and guide

    private void routes(LinearLayout header, LinearLayout body) {
        final Screen s = top();
        header.addView(ui.text(from + " \u2192 " + to, 21, Ui.WHITE, ui.display));

        String[] names = {"Fastest", "Fewest changes", "No Airport line"};
        LinearLayout chips = ui.row();
        for (int i = 0; i < names.length; i++) {
            final Router.Mode mode = Router.Mode.values()[i];
            boolean on = mode == s.mode;
            TextView chip = ui.text(names[i], 13, on ? ui.chipOnText : ui.ink, on ? ui.semi : ui.regular);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(44));
            chip.setBackground(Ui.round(on ? ui.chipOn : ui.surface, ui.dp(24), ui.border, on ? 0 : ui.dp(1)));
            chip.setSelected(on);
            ui.click(chip, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    s.mode = mode;
                    motion = 2;
                    refresh();
                }
            });
            ui.share(chips, chip, 1, i == 0 ? 0 : 8);
        }
        ui.add(body, chips, 12);

        Router.Route metroOnly = router.find(from, to, Router.Mode.METRO_ONLY);
        List<Router.Route> options = router.alternatives(from, to, s.mode, 4);
        if (options.isEmpty()) {
            ui.add(body, ui.small("No route without the Airport Express. Showing the fastest routes."), 12);
            options = router.alternatives(from, to, Router.Mode.FASTEST, 4);
        }
        for (int i = 0; i < options.size(); i++) {
            if (i == 1) ui.add(body, ui.heading("Other ways to get there"), 20);
            routeCard(body, options.get(i), metroOnly, i == 0);
        }
        if (options.size() == 1) ui.add(body, ui.small("There is no other sensible route for this trip."), 12);
        ui.add(body, iconButton(R.drawable.ic_star, "Save journey", new View.OnClickListener() {
            @Override public void onClick(View v) { askName(); }
        }), 12);
    }

    private static String money(double v) {
        return "\u20B9" + (v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.US, "%.2f", v));
    }

    private static String plural(int n, String word) { return n + " " + word + (n == 1 ? "" : "s"); }

    private static String summary(Router.Route r) {
        return "~" + Math.round(r.minutes) + " min \u00B7 " + plural(r.stops(), "stop") + " \u00B7 "
                + plural(Math.max(0, r.changes()), "change");
    }

    private void routeCard(LinearLayout body, final Router.Route r, Router.Route metroOnly, boolean recommended) {
        LinearLayout card = ui.card();
        if (recommended) {
            card.setBackground(Ui.round(ui.surface, ui.dp(18), ui.accent, ui.dp(2)));
            card.addView(ui.text("Recommended", 12, ui.accent, ui.semi));
        }
        Fares.Fare fare = Fares.of(r, metroOnly, Calendar.getInstance());
        boolean walkOnly = r.legs.isEmpty();
        LinearLayout head = ui.row();
        ui.share(head, ui.text("~" + Math.round(r.minutes) + " min", recommended ? 30 : 23, ui.ink, ui.display), 1, 0);
        boolean cardFirst = store.flag("cardFirst");
        head.addView(ui.text(walkOnly ? "Walk" : money(cardFirst ? fare.card : fare.token), 19, ui.ink, ui.semi));
        ui.add(card, head, 6);

        LinearLayout bar = ui.row();
        for (int i = 0; i < r.legs.size(); i++) {
            Router.Leg leg = r.legs.get(i);
            View seg = new View(this);
            seg.setBackground(Ui.round(leg.line.color, ui.dp(5), 0, 0));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ui.dp(10), Math.max(2, leg.hops()));
            p.leftMargin = i == 0 ? 0 : ui.dp(2);
            bar.addView(seg, p);
        }
        ui.add(card, bar, 8);
        bar.setPivotX(0);
        bar.setScaleX(motion == 0 ? 1 : 0);
        bar.animate().scaleX(1).setStartDelay(180).setDuration(450).setInterpolator(new DecelerateInterpolator());
        for (Router.Leg leg : r.legs)
            ui.add(card, ui.text(leg.line.label() + " \u00B7 " + plural(leg.hops(), "stop") + " to " + leg.to(), 13,
                    ui.ink, ui.regular), 6);

        StringBuilder change = new StringBuilder(plural(Math.max(0, r.changes()), "change"));
        for (int i = 0; i + 1 < r.legs.size(); i++)
            change.append(i == 0 ? " at " : ", ").append(r.legs.get(i).to());
        if (!walkOnly) change.append(" \u00B7 about ").append(money(cardFirst ? fare.token : fare.card))
                .append(cardFirst ? " by token or QR" : " with smart card");
        ui.add(card, ui.small(change.toString()), 8);
        for (int i = 0; i < r.legs.size(); i++) {
            String warning = warning(r, i);
            if (warning != null) {
                TextView w = ui.text(warning, 13, ui.ink, ui.semi);
                w.setBackground(Ui.round(ui.amber, ui.dp(8), 0, 0));
                w.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
                ui.add(card, w, 8);
                break;
            }
        }
        ui.add(card, ui.button("Start guide", recommended, new View.OnClickListener() {
            @Override public void onClick(View v) {
                Screen g = new Screen(HOME, GUIDE);
                g.route = r;
                push(g);
            }
        }), 12);
        ui.add(body, card, 12);
    }

    private void askName() {
        final EditText input = field("For example, Home to College",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        popup("Save journey", null, input, "Save", new Runnable() {
            @Override public void run() {
                String name = input.getText().toString().trim();
                store.save(name.length() == 0 ? "My journey" : name, from, to);
                toast("Journey saved");
            }
        });
    }

    private void guide(LinearLayout header, LinearLayout body) {
        final Router.Route r = top().route;
        title(header, "Your journey", summary(r));
        if (r.legs.isEmpty()) {
            walkCard(body, from, to);
            return;
        }
        LinearLayout actions = ui.row();
        ui.share(actions, iconButton(R.drawable.ic_map, "Show on map", new View.OnClickListener() {
            @Override public void onClick(View v) {
                mapRoute = r.legs;
                push(new Screen(MAP, ROOT));
            }
        }), 1, 0);
        ui.share(actions, iconButton(R.drawable.ic_share, "Share", new View.OnClickListener() {
            @Override public void onClick(View v) { share(r); }
        }), 1, 10);
        actions.setTag(NO_SHOT);
        ui.add(body, actions, 12);

        View trip = ui.button("Start trip mode", true, new View.OnClickListener() {
            @Override public void onClick(View v) { startTrip(r); }
        });
        trip.setTag(NO_SHOT);
        ui.add(body, trip, 10);

        if (!from.equals(r.legs.get(0).from())) walkCard(body, from, r.legs.get(0).from());
        for (int i = 0; i < r.legs.size(); i++) {
            final Router.Leg leg = r.legs.get(i);
            if (i > 0) {
                Router.Leg prev = r.legs.get(i - 1);
                if (!prev.to().equals(leg.from())) walkCard(body, prev.to(), leg.from());
                LinearLayout change = ui.card(ui.amber);
                LinearLayout head = ui.row();
                head.addView(ui.icon(R.drawable.ic_change, ui.ink, 22));
                ui.share(head, ui.bold("Change at " + leg.from()), 1, 10);
                change.addView(head);
                ui.add(change, ui.body("Follow the " + leg.line.label() + " signs to the platform for " + leg.towards + "."), 6);
                ui.add(body, change, 12);
            }
            LinearLayout card = ui.card();
            LinearLayout row = ui.row();
            View stripe = new View(this);
            stripe.setBackground(Ui.round(leg.line.color, ui.dp(4), 0, 0));
            row.addView(stripe, new LinearLayout.LayoutParams(ui.dp(7), -1));
            final LinearLayout text = ui.column();
            text.addView(ui.bold("Board at " + leg.from()));
            platformBadge(text, leg);
            String[] times = siteInfo.train(leg.from(), leg.line.name, leg.stops.get(1));
            if (times != null) ui.add(text, ui.small(timings(times)), 6);
            String warning = warning(r, i);
            if (warning != null) ui.add(text, ui.text(warning, 14, ui.accent, ui.semi), 6);
            ui.add(text, ui.body(leg.line.label() + " towards " + leg.towards), 8);
            ui.add(text, ui.small("Ride " + plural(leg.hops(), "stop") + " and get down at " + leg.to()), 4);
            final TextView stops = ui.small("");
            StringBuilder b = new StringBuilder();
            for (String s : leg.stops) b.append(b.length() == 0 ? "" : "\n").append("\u2022 ").append(s);
            stops.setText(b);
            stops.setVisibility(View.GONE);
            final TextView toggle = ui.text("Show all stops", 13, ui.accent, ui.semi);
            toggle.setPadding(0, ui.dp(8), ui.dp(24), ui.dp(4));
            ui.click(toggle, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    boolean show = stops.getVisibility() != View.VISIBLE;
                    stops.setVisibility(show ? View.VISIBLE : View.GONE);
                    if (show) {
                        stops.setAlpha(0);
                        stops.animate().alpha(1).setDuration(250);
                    }
                    toggle.setText(show ? "Hide stops" : "Show all stops");
                }
            });
            ui.add(text, toggle, 0);
            ui.add(text, stops, 0);
            ui.share(row, text, 1, 12);
            card.addView(row);
            ui.add(body, card, 12);
        }
        String last = r.legs.get(r.legs.size() - 1).to();
        if (!last.equals(to)) walkCard(body, last, to);
        ui.add(body, ui.button("See " + to + " station", true, new View.OnClickListener() {
            @Override public void onClick(View v) { openStation(to); }
        }), 14);
    }

    /** Bundled platform number, or the one the rider recorded; tapping lets them set or correct it. */
    private void platformBadge(LinearLayout parent, final Router.Leg leg) {
        final String next = leg.stops.get(1);
        final String key = "pf:" + Platforms.key(leg.from(), leg.line.name, next);
        String mine = store.get(key);
        String listed = platforms.find(leg.from(), leg.line.name, next);
        String value = mine.length() > 0 ? mine : listed;
        TextView badge = ui.text(value == null ? "+ Add platform" : "Platform " + value,
                value == null ? 13 : 18, value == null ? ui.muted : ui.tintText, value == null ? ui.regular : ui.display);
        badge.setBackground(Ui.round(value == null ? ui.bg : ui.tint, ui.dp(8), 0, 0));
        badge.setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6));
        ui.click(badge, new View.OnClickListener() {
            @Override public void onClick(View v) { askPlatform(key, leg.from()); }
        });
        if (value == null) badge.setTag(NO_SHOT);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = ui.dp(8);
        parent.addView(badge, p);
    }

    private void askPlatform(final String key, String station) {
        final EditText input = field("Platform number you saw", InputType.TYPE_CLASS_NUMBER);
        input.setText(store.get(key));
        popup("Platform at " + station, null, input, "Save", new Runnable() {
            @Override public void run() {
                store.put(key, input.getText().toString().trim());
                refresh();
            }
        });
    }

    /** Draws the whole journey, including the part scrolled off screen, into a picture and shares it. */
    private void share(Router.Route r) {
        try {
            File dir = new File(getCacheDir(), "share");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No cache folder");
            Bitmap shot = picture();
            FileOutputStream out = new FileOutputStream(new File(dir, ShareProvider.FILE));
            try {
                shot.compress(Bitmap.CompressFormat.PNG, 100, out);
            } finally {
                out.close();
                shot.recycle();
            }
        } catch (IOException | OutOfMemoryError e) {
            toast("Couldn't create the picture");
            return;
        }
        Uri uri = Uri.parse("content://" + getPackageName() + ".share/" + ShareProvider.FILE);
        Intent send = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri("Journey", uri));
        startActivity(Intent.createChooser(send, "Share journey")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private Bitmap picture() {
        View[] parts = {shotHeader, shotContent};
        List<View> hidden = new ArrayList<View>();
        for (View part : parts) hideForPicture(part, hidden);
        int width = shotContent.getWidth();
        int height = 0;
        for (View part : parts) {
            part.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            part.layout(part.getLeft(), part.getTop(), part.getLeft() + width, part.getTop() + part.getMeasuredHeight());
            height += part.getMeasuredHeight();
        }
        try {
            Bitmap shot = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(shot);
            canvas.drawColor(ui.bg);
            for (View part : parts) {
                part.draw(canvas);
                canvas.translate(0, part.getMeasuredHeight());
            }
            return shot;
        } finally {
            for (View v : hidden) v.setVisibility(View.VISIBLE);
            shotContent.getRootView().requestLayout();
        }
    }

    /** Buttons make no sense in a picture, so views tagged NO_SHOT are left out. */
    private void hideForPicture(View v, List<View> hidden) {
        if (NO_SHOT.equals(v.getTag()) && v.getVisibility() == View.VISIBLE) {
            v.setVisibility(View.GONE);
            hidden.add(v);
        } else if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) hideForPicture(group.getChildAt(i), hidden);
        }
    }

    private View iconButton(int icon, String label, View.OnClickListener on) {
        LinearLayout b = ui.row();
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(ui.dp(48));
        b.setBackground(Ui.round(ui.surface, ui.dp(12), ui.border, ui.dp(1)));
        b.addView(ui.icon(icon, ui.accent, 20));
        b.addView(ui.text("  " + label, 14, ui.accent, ui.semi));
        ui.click(b, on);
        return b;
    }

    private EditText field(String hint, int type) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine();
        input.setInputType(type);
        input.setTypeface(ui.regular);
        input.setTextSize(15 * ui.textScale);
        input.setTextColor(ui.ink);
        input.setHintTextColor(ui.muted);
        input.setBackground(Ui.round(ui.bg, ui.dp(12), ui.accent, ui.dp(1)));
        input.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12));
        return input;
    }

    /** The app's own popup, so it follows the theme, accent colour and fonts. */
    private void popup(String title, String message, EditText input, String action, final Runnable onConfirm) {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = ui.card();
        box.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(16));
        box.addView(ui.heading(title));
        if (message != null) ui.add(box, ui.body(message), 10);
        if (input != null) ui.add(box, input, 16);
        LinearLayout buttons = ui.row();
        ui.share(buttons, ui.button("Cancel", false, new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        }), 1, 0);
        ui.share(buttons, ui.button(action, true, new View.OnClickListener() {
            @Override public void onClick(View v) {
                dialog.dismiss();
                onConfirm.run();
            }
        }), 1, 10);
        ui.add(box, buttons, 18);
        dialog.setContentView(box);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (input != null) {
            input.requestFocus();
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        int screen = getResources().getDisplayMetrics().widthPixels;
        window.setLayout(Math.min(screen - ui.dp(40), ui.dp(420)), -2);
    }

    private void walkCard(LinearLayout body, String a, String b) {
        LinearLayout walk = ui.card(ui.amber);
        walk.addView(ui.bold("Walk to " + b));
        ui.add(walk, ui.body("Leave " + a + " and follow the walkway signs to " + b + " (about 10 min)."), 4);
        ui.add(body, walk, 12);
    }

    // ---------------------------------------------------------------- Favourites and train times

    private void favourites(LinearLayout body) {
        List<String[]> favs = store.favourites();
        ui.add(body, ui.heading("Favourite stations"), 22);
        if (favs.isEmpty()) {
            ui.add(body, ui.small("Open a station and tap \u201cAdd to favourites\u201d, for example Home or College."), 6);
            return;
        }
        ui.add(body, ui.small("Tap to go there. Press and hold to start from there."), 4);
        for (final String[] f : favs) {
            LinearLayout card = ui.card();
            LinearLayout row = ui.row();
            row.addView(ui.icon(R.drawable.ic_star, ui.accent, 20));
            LinearLayout words = ui.column();
            words.addView(ui.bold(f[0]));
            words.addView(ui.small(f[1]));
            ui.share(row, words, 1, 12);
            card.addView(row);
            ui.click(card, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    to = f[1];
                    store.put("to", to);
                    if (from.length() > 0 && !from.equals(to)) plan(from, to);
                    else {
                        toast("Now choose where you are starting from");
                        refresh();
                    }
                }
            });
            card.setOnLongClickListener(new View.OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    from = f[1];
                    store.put("from", from);
                    refresh();
                    return true;
                }
            });
            ui.add(body, card, 8);
        }
    }

    private void askFavourite(final String station) {
        final EditText input = field("Label, for example Home",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        popup("Favourite " + station, null, input, "Save", new Runnable() {
            @Override public void run() {
                String label = input.getText().toString().trim();
                store.addFavourite(label.length() == 0 ? station : label, station);
                refresh();
            }
        });
    }

    private static String timings(String[] t) {
        String first = t[0].equals("-") ? "" : "First train " + t[0];
        String last = t[1].equals("-") ? "" : "last train " + t[1];
        return first.length() > 0 && last.length() > 0 ? first + " \u00B7 " + last : first + last;
    }

    /** Checks the time you would reach this leg's platform against its first and last train. */
    private String warning(Router.Route r, int index) {
        Router.Leg leg = r.legs.get(index);
        String[] t = siteInfo.train(leg.from(), leg.line.name, leg.stops.get(1));
        if (t == null) return null;
        double before = 0;
        for (int i = 0; i < index; i++) {
            Router.Leg l = r.legs.get(i);
            before += l.km * (l.line.isAirport() ? 0.9 : 1.76) + 5;
        }
        Calendar now = Calendar.getInstance();
        return Timing.warning(leg.from(), t[0], t[1], Timing.serviceMinutes(now.get(Calendar.HOUR_OF_DAY),
                now.get(Calendar.MINUTE)) + (int) Math.round(before));
    }

    // ---------------------------------------------------------------- Trip mode

    private void startTrip(Router.Route r) {
        trip = Timing.stops(r, from, to);
        tripStart = SystemClock.elapsedRealtime();
        tripAlerted = 0;
        push(new Screen(HOME, TRIP));
        clock.removeCallbacks(tick);
        clock.post(tick);
    }

    private int tripIndex() { return Timing.reached(trip, (SystemClock.elapsedRealtime() - tripStart) / 60000.0); }

    /** Buzzes once when the next station is one where you have to act. */
    private void alert(int now) {
        int next = now + 1;
        if (next >= trip.size() || trip.get(next).action == null || tripAlerted == next) return;
        tripAlerted = next;
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v != null && !store.flag("quietTrip")) v.vibrate(new long[]{0, 500, 250, 500}, -1);
        toast("Next: " + trip.get(next).station + ". " + trip.get(next).action);
    }

    private void correct(int index) {
        tripStart = SystemClock.elapsedRealtime() - (long) (trip.get(index).at * 60000);
        alert(index);
        refresh();
    }

    private void tripScreen(LinearLayout header, LinearLayout body) {
        if (trip == null) {
            title(header, "Trip ended", null);
            return;
        }
        final int now = tripShown = tripIndex();
        boolean done = now == trip.size() - 1;
        title(header, "Trip mode", null);

        int act = now + 1;
        while (act < trip.size() - 1 && trip.get(act).action == null) act++;
        LinearLayout card = ui.card(!done && trip.get(now + 1).action != null ? ui.amber : ui.surface);
        card.addView(ui.small(done ? "Arrived at" : "Next station"));
        ui.add(card, ui.text(trip.get(done ? now : now + 1).station, 30, ui.ink, ui.display), 4);
        if (!done) {
            Timing.Stop target = trip.get(act);
            ui.add(card, ui.bold(plural(act - now, "stop") + " to " + target.station), 8);
            ui.add(card, ui.body(target.action), 4);
        }
        ui.add(body, card, 12);

        if (!done)
            ui.add(body, ui.button("I've reached " + trip.get(now + 1).station, true, new View.OnClickListener() {
                @Override public void onClick(View v) { correct(now + 1); }
            }), 12);
        if (now > 0)
            ui.add(body, ui.button("Not there yet: go back one", false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tripAlerted = 0;
                    correct(now - 1);
                }
            }), 8);

        LinearLayout list = ui.card();
        for (int i = 0; i < trip.size(); i++) {
            Timing.Stop s = trip.get(i);
            boolean here = i == now;
            ui.add(list, ui.text((i < now ? "\u2713  " : here ? "\u25CF  " : "\u25CB  ") + s.station, here ? 16 : 14,
                    here ? ui.accent : i < now ? ui.muted : ui.ink, here || s.action != null ? ui.semi : ui.regular), 8);
        }
        ui.add(body, list, 12);
        ui.add(body, ui.button("End trip", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                trip = null;
                clock.removeCallbacks(tick);
                onBackPressed();
            }
        }), 10);
    }

    @Override protected void onResume() {
        super.onResume();
        clock.removeCallbacks(tick);
        if (trip != null) clock.post(tick);
    }

    @Override protected void onPause() {
        clock.removeCallbacks(tick);
        super.onPause();
    }

    // ---------------------------------------------------------------- Station

    private void openStation(String name) {
        Screen s = new Screen(top().tab, STATION);
        s.station = name;
        push(s);
    }

    private void station(LinearLayout header, LinearLayout body, final String name) {
        title(header, name, null);
        LinearLayout pills = ui.row();
        for (Metro.Line l : metro.linesAt(name)) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.rightMargin = ui.dp(8);
            pills.addView(ui.pill(l.label(), l.color, Ui.onColor(l.color)), p);
        }
        ui.add(header, pills, 8);

        ui.add(body, ui.heading("Next stations"), 12);
        List<String> seen = new ArrayList<String>();
        for (int index : metro.stations.get(name)) {
            Metro.Line l = metro.lines.get(index);
            int at = l.stops.indexOf(name), n = l.stops.size();
            for (int step = -1; step <= 1; step += 2) {
                int next = at + step;
                if (l.loop) next = (next + n) % n;
                else if (next < 0 || next >= n) continue;
                final String neighbour = l.stops.get(next);
                if (seen.contains(l.name + neighbour)) continue;
                seen.add(l.name + neighbour);
                LinearLayout card = ui.card();
                card.addView(ui.bold(neighbour));
                ui.add(card, ui.small(l.label()), 3);
                String platform = store.get("pf:" + Platforms.key(name, l.name, neighbour));
                if (platform.length() == 0) platform = platforms.find(name, l.name, neighbour);
                String[] times = siteInfo.train(name, l.name, neighbour);
                if (platform != null) ui.add(card, ui.text("Platform " + platform, 14, ui.accent, ui.semi), 4);
                if (times != null) ui.add(card, ui.small(timings(times)), 3);
                ui.click(card, new View.OnClickListener() {
                    @Override public void onClick(View v) { openStation(neighbour); }
                });
                ui.add(body, card, 8);
            }
        }
        if (name.equals(Router.WALK_A) || name.equals(Router.WALK_B)) {
            String other = name.equals(Router.WALK_A) ? Router.WALK_B : Router.WALK_A;
            ui.add(body, ui.small("Walkway connection to " + other + "."), 8);
        }

        List<String[]> gates = siteInfo.gates(name);
        if (!gates.isEmpty()) {
            ui.add(body, ui.heading("Exit gates"), 20);
            LinearLayout list = ui.card();
            for (String[] g : gates) ui.add(list, ui.body("Gate " + g[0] + "  \u00B7  " + g[1]), 6);
            ui.add(body, list, 8);
        }

        ui.add(body, ui.heading("My exit note"), 20);
        ui.add(body, ui.small("Write down the exit that works for you."), 4);
        final EditText note = new EditText(this);
        note.setTypeface(ui.regular);
        note.setTextSize(15 * ui.textScale);
        note.setTextColor(ui.ink);
        note.setHintTextColor(ui.muted);
        note.setText(store.get("note:" + name));
        note.setHint("For example: Gate 2 for the bus stand");
        note.setBackground(Ui.round(ui.surface, ui.dp(10), ui.border, ui.dp(1)));
        note.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        note.addTextChangedListener(new Watcher() {
            @Override public void afterTextChanged(Editable e) { store.put("note:" + name, e.toString()); }
        });
        ui.add(body, note, 8);

        final boolean fav = store.isFavourite(name);
        ui.add(body, iconButton(R.drawable.ic_star, fav ? "Remove from favourites" : "Add to favourites",
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (fav) {
                            store.removeFavourite(name);
                            refresh();
                        } else {
                            askFavourite(name);
                        }
                    }
                }), 16);
        ui.add(body, ui.button("Start from here", true, new View.OnClickListener() {
            @Override public void onClick(View v) { from = name; store.put("from", name); tab(HOME); }
        }), 16);
        ui.add(body, ui.button("Go to here", false, new View.OnClickListener() {
            @Override public void onClick(View v) { to = name; store.put("to", name); tab(HOME); }
        }), 10);
    }

    private abstract static class Watcher implements TextWatcher {
        @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
        @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
    }

    // ---------------------------------------------------------------- Map, tickets, profile

    private void mapScreen(LinearLayout header, LinearLayout root) {
        title(header, "Metro map", "Drag, pinch or double-tap \u00B7 tap a station");
        // The map is kept so that zoom and position survive a visit to a station page.
        if (map == null) {
            map = new MapView(this, metro, ui.regular, new MapView.OnStation() {
                @Override public void open(String station) { openStation(station); }
            });
        } else if (map.getParent() != null) {
            ((ViewGroup) map.getParent()).removeView(map);
        }
        map.theme(ui.ink, ui.surface);
        map.show(mapRoute, mapLines);
        root.addView(map, new LinearLayout.LayoutParams(-1, 0, 1));
        if (mapRoute != null) {
            TextView all = ui.text("Showing your journey \u00B7 Show all lines", 14, ui.tintText, ui.semi);
            all.setGravity(Gravity.CENTER);
            all.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
            all.setBackgroundColor(ui.tint);
            ui.click(all, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    mapRoute = null;
                    render();
                }
            });
            root.addView(all, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout legend = ui.column();
        legend.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(8));
        List<Metro.Line> distinct = new ArrayList<Metro.Line>();
        List<String> names = new ArrayList<String>();
        for (Metro.Line l : metro.lines)
            if (!names.contains(l.name)) {
                names.add(l.name);
                distinct.add(l);
            }
        boolean all = mapRoute == null && mapLines.isEmpty();
        LinearLayout row = ui.row();
        ui.add(legend, row, 0);
        ui.share(row, filterChip("All", ui.chipOn, ui.chipOnText, all, null), 1, 0);
        for (int i = 0; i < distinct.size(); i++) {
            Metro.Line l = distinct.get(i);
            // Five chips to a row; "All" takes the first place.
            if ((i + 1) % 5 == 0) {
                row = ui.row();
                ui.add(legend, row, 6);
            }
            String label = l.isAirport() ? "Airport" : l.name;
            ui.share(row, filterChip(label, l.color, Ui.onColor(l.color), mapRoute == null && mapLines.contains(l.name),
                    l.name), 1, (i + 1) % 5 == 0 ? 0 : 6);
        }
        ui.add(legend, ui.small("Tap one or more lines to show only those."), 6);
        root.addView(legend, new LinearLayout.LayoutParams(-1, -2));
    }

    /** A toggle for one line, or for "All" when the line is null. */
    private View filterChip(String label, int color, int textColor, boolean on, final String line) {
        TextView chip = ui.text((on ? "\u2713 " : "") + label, 12, on ? textColor : ui.ink, ui.semi);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine();
        chip.setMinHeight(ui.dp(40));
        chip.setBackground(Ui.round(on ? color : ui.surface, ui.dp(20), line == null ? ui.border : color,
                on ? 0 : ui.dp(2)));
        chip.setSelected(on);
        ui.click(chip, new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Picking lines leaves journey view.
                mapRoute = null;
                if (line == null) mapLines.clear();
                else if (!mapLines.remove(line)) mapLines.add(line);
                render();
            }
        });
        return chip;
    }

    private void tickets(LinearLayout header, LinearLayout body) {
        title(header, "Fares", null);
        LinearLayout calc = ui.card();
        calc.addView(ui.heading("Fare calculator"));
        field(calc, "From", fareFrom, "Choose starting station", new Picked() {
            @Override public void on(String s) { fareFrom = s; refresh(); }
        });
        field(calc, "To", fareTo, "Choose destination", new Picked() {
            @Override public void on(String s) { fareTo = s; refresh(); }
        });
        Calendar now = Calendar.getInstance();
        if (fareFrom.length() > 0 && fareTo.length() > 0 && !fareFrom.equals(fareTo)) {
            Router.Route metroOnly = router.find(fareFrom, fareTo, Router.Mode.METRO_ONLY);
            // The metro fare when one exists; otherwise the route through the Airport Express.
            Router.Route r = metroOnly != null ? metroOnly : router.find(fareFrom, fareTo, Router.Mode.FASTEST);
            if (r.legs.isEmpty()) {
                ui.add(calc, ui.body("These stations are joined by a walkway."), 12);
            } else {
                Fares.Fare f = Fares.of(r, metroOnly, now);
                LinearLayout tiles = ui.row();
                priceTile(tiles, "Token / QR", money(f.token), ui.bg, 0);
                priceTile(tiles, "Smart card", money(f.card), ui.tint, 10);
                ui.add(calc, tiles, 14);
                Router.Route fast = router.find(fareFrom, fareTo, Router.Mode.FASTEST);
                if (metroOnly != null && fast.usesAirport())
                    ui.add(calc, ui.small("Faster by Airport Express: "
                            + money(Fares.of(fast, metroOnly, now).token)), 6);
            }
        }
        ui.add(body, calc, 12);

        LinearLayout info = ui.card();
        info.addView(ui.bold(Fares.isHoliday(now) ? "Today: Sunday or holiday fares" : "Today: regular fares"));
        ui.add(info, ui.body("Smart card: 10% off. Metro rides get another 10% off before 8 am, "
                + "12 to 5 pm and after 9 pm." + (Fares.isOffPeak(now) ? " Off-peak now." : "")), 6);
        String[] km = {"0\u20132 km", "2\u20135 km", "5\u201312 km", "12\u201321 km", "21\u201332 km", "Over 32 km"};
        double[] probe = {1, 3, 8, 15, 25, 40};
        for (int i = 0; i < km.length; i++) {
            LinearLayout row = ui.row();
            ui.share(row, ui.body(km[i]), 1, 0);
            row.addView(ui.body(money(Fares.slab(probe[i], Fares.isHoliday(now)))));
            ui.add(info, row, 8);
        }
        ui.add(info, ui.small("DMRC fares effective 25 August 2025."), 8);
        ui.add(body, info, 12);

    }

    private void priceTile(LinearLayout row, String label, String price, int fill, int left) {
        LinearLayout t = ui.card(fill);
        t.addView(ui.small(label));
        ui.add(t, ui.text(price, 26, ui.ink, ui.display), 2);
        ui.share(row, t, 1, left);
    }

    private String textSize() {
        String s = store.get("text");
        return s.length() == 0 && store.flag("largeText") ? "large" : s.length() == 0 ? "normal" : s;
    }

    private int accentChoice() {
        for (int i = 0; i < Ui.ACCENT_NAMES.length; i++) if (Ui.ACCENT_NAMES[i].equals(store.get("accent"))) return i;
        return 0;
    }

    private Router.Mode preferredMode() {
        for (Router.Mode m : Router.Mode.values()) if (m.name().equals(store.get("pref"))) return m;
        return store.get("pref").length() == 0 && store.flag("fewest") ? Router.Mode.FEWEST_CHANGES : Router.Mode.FASTEST;
    }

    /** A card of mutually exclusive choices; the chosen value is stored under the key. */
    private void choice(LinearLayout body, String title, final String key, String current, String[] labels,
                        final String[] values) {
        LinearLayout card = ui.card();
        card.addView(ui.bold(title));
        LinearLayout row = ui.row();
        for (int i = 0; i < values.length; i++) {
            final int index = i;
            boolean on = values[i].equals(current);
            TextView chip = ui.text(labels[i], 13, on ? Ui.WHITE : ui.ink, on ? ui.semi : ui.regular);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(ui.dp(44));
            chip.setBackground(Ui.round(on ? ui.teal : ui.bg, ui.dp(12), ui.border, on ? 0 : ui.dp(1)));
            chip.setSelected(on);
            ui.click(chip, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.put(key, values[index]);
                    refresh();
                }
            });
            ui.share(row, chip, 1, i == 0 ? 0 : 8);
        }
        ui.add(card, row, 10);
        ui.add(body, card, 10);
    }

    private void accentPicker(LinearLayout body) {
        LinearLayout card = ui.card();
        card.addView(ui.bold("Accent colour: " + Ui.ACCENT_NAMES[accentChoice()]));
        LinearLayout row = ui.row();
        for (int i = 0; i < Ui.ACCENT_NAMES.length; i++) {
            final String name = Ui.ACCENT_NAMES[i];
            boolean on = i == accentChoice();
            TextView dot = ui.text(on ? "\u2713" : "", 18, Ui.WHITE, ui.semi);
            dot.setGravity(Gravity.CENTER);
            GradientDrawable circle = Ui.round(Ui.swatch(i), ui.dp(22), ui.ink, on ? ui.dp(2) : 0);
            dot.setBackground(circle);
            dot.setContentDescription(name + (on ? ", selected" : ""));
            ui.click(dot, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    store.put("accent", name);
                    refresh();
                }
            });
            LinearLayout cell = ui.column();
            cell.setGravity(Gravity.CENTER);
            cell.addView(dot, new LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)));
            ui.share(row, cell, 1, 0);
        }
        ui.add(card, row, 12);
        ui.add(body, card, 10);
    }

    private void settings(LinearLayout header, LinearLayout body) {
        title(header, "Settings", "Make it yours");
        ui.add(body, ui.heading("Appearance"), 16);
        choice(body, "Theme", "theme", store.get("theme"), new String[]{"System", "Light", "Dark"},
                new String[]{"", "light", "dark"});
        accentPicker(body);
        choice(body, "Text size", "text", textSize(), new String[]{"Small", "Normal", "Large"},
                new String[]{"small", "normal", "large"});

        ui.add(body, ui.heading("Journeys"), 22);
        choice(body, "Recommend first", "pref", preferredMode().name(),
                new String[]{"Fastest", "Fewest changes", "No Airport"},
                new String[]{Router.Mode.FASTEST.name(), Router.Mode.FEWEST_CHANGES.name(), Router.Mode.METRO_ONLY.name()});
        LinearLayout card = ui.card();
        setting(card, "Show smart card fare first", "cardFirst", false);
        setting(card, "Vibrate in trip mode", "quietTrip", true);
        ui.add(body, card, 10);

        ui.add(body, ui.heading("Home screen"), 22);
        LinearLayout sections = ui.card();
        setting(sections, "Favourite stations", "hideFavourites", true);
        setting(sections, "Saved journeys", "hideSaved", true);
        setting(sections, "Recent searches", "hideRecent", true);
        ui.add(body, sections, 10);

        ui.add(body, iconButton(R.drawable.ic_change, "Reset all my data", new View.OnClickListener() {
            @Override public void onClick(View v) {
                popup("Reset everything?",
                        "This removes favourites, saved journeys, notes, added platforms and settings.", null,
                        "Reset", new Runnable() {
                            @Override public void run() {
                                store.reset();
                                from = to = fareFrom = fareTo = "";
                                refresh();
                            }
                        });
            }
        }), 22);

        LinearLayout about = ui.card(ui.tint);
        about.addView(ui.text("DMRC Assist " + version(), 14, ui.ink, ui.semi));
        ui.add(about, ui.small("Works fully offline."), 4);
        ui.add(body, about, 14);

        TextView credit = ui.text("Made with \u2764\uFE0F by Mandeep Singh\nGitHub: mandeep-sabharwal", 14,
                ui.accent, ui.semi);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(ui.dp(8), ui.dp(12), ui.dp(8), ui.dp(12));
        ui.click(credit, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB)));
                } catch (ActivityNotFoundException e) {
                    toast("No browser found on this phone");
                }
            }
        });
        ui.add(body, credit, 16);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /** A switch; "inverted" ones store true when the thing is turned off. */
    private void setting(LinearLayout card, String label, final String key, final boolean inverted) {
        Switch box = new Switch(this);
        box.setText(label);
        box.setTypeface(ui.regular);
        box.setTextSize(15 * ui.textScale);
        box.setTextColor(ui.ink);
        box.setMinHeight(ui.dp(48));
        box.setChecked(store.flag(key) != inverted);
        int[][] states = {{android.R.attr.state_checked}, {}};
        box.setThumbTintList(new ColorStateList(states, new int[]{ui.accent, 0xFFB7BCC5}));
        box.setTrackTintList(new ColorStateList(states, new int[]{(ui.accent & 0x00FFFFFF) | 0x66000000, 0x55808894}));
        box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean on) { store.flag(key, on != inverted); }
        });
        ui.add(card, box, 0);
    }

    // ---------------------------------------------------------------- Station picker

    private void pick(String title, final Picked done) {
        final Dialog dialog = new Dialog(this, ui.dark ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.bg);
        root.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), 0);
        root.addView(ui.heading(title));
        final EditText search = new EditText(this);
        search.setHint("Type a station name");
        search.setTextColor(ui.ink);
        search.setHintTextColor(ui.muted);
        search.setSingleLine();
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        ui.add(root, search, 8);

        final List<String> first = new ArrayList<String>();
        for (String[] f : store.favourites()) if (!first.contains(f[1])) first.add(f[1]);
        for (Store.Journey j : store.recent())
            for (String station : new String[]{j.from, j.to})
                if (first.size() < 6 && !first.contains(station)) first.add(station);
        final List<String> all = new ArrayList<String>();
        for (String station : first) if (metro.stations.containsKey(station)) all.add(station);
        for (String station : metro.sortedStations()) if (!all.contains(station)) all.add(station);
        final List<String> shown = new ArrayList<String>(all);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = ui.column();
                row.setPadding(ui.dp(4), ui.dp(12), ui.dp(4), ui.dp(12));
                row.addView(ui.body(shown.get(i)));
                SpannableStringBuilder lines = new SpannableStringBuilder();
                for (Metro.Line l : metro.linesAt(shown.get(i))) {
                    int at = lines.length();
                    lines.append("\u25CF ");
                    lines.setSpan(new ForegroundColorSpan(l.color), at, at + 1, 0);
                    lines.append(l.name).append("   ");
                }
                if (store.isFavourite(shown.get(i))) lines.append("\u2605 Favourite");
                TextView info = ui.small("");
                info.setText(lines);
                ui.add(row, info, 3);
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                InputMethodManager keys = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                keys.hideSoftInputFromWindow(search.getWindowToken(), 0);
                dialog.dismiss();
                done.on(shown.get(i));
            }
        });
        search.addTextChangedListener(new Watcher() {
            @Override public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.US);
                shown.clear();
                // Names that start with the query come before names that merely contain it.
                for (String s : all) if (s.toLowerCase(Locale.US).startsWith(q)) shown.add(s);
                for (String s : all) if (!shown.contains(s) && s.toLowerCase(Locale.US).contains(q)) shown.add(s);
                adapter.notifyDataSetChanged();
            }
        });
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        w.setLayout(-1, -1);
        w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        search.requestFocus();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
