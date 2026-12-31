package com.dmrcassist.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Everything the user keeps, stored only on the phone. */
final class Store {
    static final class Journey {
        final String name, from, to;
        Journey(String n, String f, String t) { name = n; from = f; to = t; }
    }

    private final SharedPreferences p;

    Store(Context c) { p = c.getSharedPreferences("dmrc", Context.MODE_PRIVATE); }

    String get(String key) { return p.getString(key, ""); }
    void put(String key, String value) { p.edit().putString(key, value).apply(); }
    boolean flag(String key) { return p.getBoolean(key, false); }
    void flag(String key, boolean v) { p.edit().putBoolean(key, v).apply(); }

    /** One record per line, fields separated by tabs. */
    private List<Journey> list(String key) {
        List<Journey> out = new ArrayList<Journey>();
        for (String row : get(key).split("\n")) {
            String[] f = row.split("\t");
            if (f.length == 3) out.add(new Journey(f[0], f[1], f[2]));
        }
        return out;
    }

    private void write(String key, List<Journey> items) {
        StringBuilder b = new StringBuilder();
        for (Journey j : items) b.append(j.name).append('\t').append(j.from).append('\t').append(j.to).append('\n');
        put(key, b.toString());
    }

    List<Journey> saved() { return list("saved"); }
    List<Journey> recent() { return list("recent"); }

    void save(String name, String from, String to) {
        List<Journey> l = saved();
        remove(l, from, to);
        l.add(0, new Journey(name.replace('\t', ' ').replace('\n', ' '), from, to));
        write("saved", l);
    }

    void unsave(String from, String to) {
        List<Journey> l = saved();
        remove(l, from, to);
        write("saved", l);
    }

    void addRecent(String from, String to) {
        List<Journey> l = recent();
        remove(l, from, to);
        l.add(0, new Journey("-", from, to));
        write("recent", l.size() > 8 ? l.subList(0, 8) : l);
    }

    void clearRecent() { put("recent", ""); }
    void reset() { p.edit().clear().apply(); }

    /** {label, station} pairs, one per station. */
    List<String[]> favourites() {
        List<String[]> out = new ArrayList<String[]>();
        for (String row : get("fav").split("\n")) {
            String[] f = row.split("\t");
            if (f.length == 2) out.add(f);
        }
        return out;
    }

    boolean isFavourite(String station) {
        for (String[] f : favourites()) if (f[1].equals(station)) return true;
        return false;
    }

    void addFavourite(String label, String station) {
        removeFavourite(station);
        put("fav", get("fav") + label.replace('\t', ' ').replace('\n', ' ') + "\t" + station + "\n");
    }

    void removeFavourite(String station) {
        StringBuilder b = new StringBuilder();
        for (String[] f : favourites()) if (!f[1].equals(station)) b.append(f[0]).append('\t').append(f[1]).append('\n');
        put("fav", b.toString());
    }

    private static void remove(List<Journey> l, String from, String to) {
        for (int i = l.size() - 1; i >= 0; i--)
            if (l.get(i).from.equals(from) && l.get(i).to.equals(to)) l.remove(i);
    }
}
