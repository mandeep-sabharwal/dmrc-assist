package com.dmrcassist.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Platform numbers, keyed by station, line and the next station the train will call at. */
public final class Platforms {
    private final Map<String, String> map = new HashMap<String, String>();

    public static String key(String station, String line, String next) { return station + "|" + line + "|" + next; }

    /** Later files win over earlier ones. */
    public static Platforms load(InputStream... files) throws IOException {
        Platforms p = new Platforms();
        for (InputStream in : files) p.read(in);
        return p;
    }

    private void read(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String row;
        while ((row = r.readLine()) != null) {
            if (row.length() == 0 || row.startsWith("#")) continue;
            int cut = row.lastIndexOf('|');
            map.put(row.substring(0, cut), row.substring(cut + 1));
        }
    }

    /** Returns null when the platform is not in the bundled list. */
    public String find(String station, String line, String next) { return map.get(key(station, line, next)); }

    public int size() { return map.size(); }
}
