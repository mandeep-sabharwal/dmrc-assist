package com.dmrcassist.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Train timings and exit gates gathered by tools/scrape.py from an unofficial website. */
public final class SiteInfo {
    private final Map<String, String[]> trains = new HashMap<String, String[]>();
    private final Map<String, List<String[]>> gates = new HashMap<String, List<String[]>>();

    public static SiteInfo load(InputStream in) throws IOException {
        SiteInfo info = new SiteInfo();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String row;
        while ((row = r.readLine()) != null) {
            String[] f = row.split("\\|");
            if (f.length == 6 && f[0].equals("train")) {
                info.trains.put(Platforms.key(f[1], f[2], f[3]), new String[]{f[4], f[5]});
            } else if (f.length == 4 && f[0].equals("gate")) {
                List<String[]> list = info.gates.get(f[1]);
                if (list == null) info.gates.put(f[1], list = new ArrayList<String[]>());
                list.add(new String[]{f[2], f[3]});
            }
        }
        return info;
    }

    /** {first, last} or null. */
    public String[] train(String station, String line, String next) { return trains.get(Platforms.key(station, line, next)); }

    /** {gate, landmark} pairs; empty when unknown. */
    public List<String[]> gates(String station) {
        List<String[]> list = gates.get(station);
        return list == null ? new ArrayList<String[]>() : list;
    }
}
