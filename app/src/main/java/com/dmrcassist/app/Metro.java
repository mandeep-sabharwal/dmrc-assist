package com.dmrcassist.app;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/** The network loaded from assets/network.txt. Plain Java so it can be tested off-device. */
public final class Metro {
    public static final class Line {
        public String id, name;
        public int color;
        public double hopKm;
        public boolean loop;
        public final List<String> stops = new ArrayList<String>();

        public boolean isAirport() { return id.equals("airport"); }
        /** "Blue Line", "Airport Express" */
        public String label() { return isAirport() ? name : name + " Line"; }
    }

    public final List<Line> lines = new ArrayList<Line>();
    /** Station name -> indexes of the services that call there. */
    public final Map<String, List<Integer>> stations = new LinkedHashMap<String, List<Integer>>();
    /** Station name -> map position {x, y}. */
    public final Map<String, float[]> pos = new LinkedHashMap<String, float[]>();

    public static Metro load(InputStream in) throws IOException {
        Metro m = new Metro();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String row;
        while ((row = r.readLine()) != null) {
            if (row.length() == 0 || row.startsWith("#")) continue;
            String[] f = row.split("\\|");
            Line l = new Line();
            l.id = f[0];
            l.name = f[1];
            l.color = 0xFF000000 | Integer.parseInt(f[2].substring(1), 16);
            l.hopKm = Double.parseDouble(f[3]);
            l.loop = f[4].equals("1");
            for (String s : f[5].split(";")) {
                int at = s.indexOf('@');
                String name = at < 0 ? s : s.substring(0, at);
                if (at >= 0 && !m.pos.containsKey(name)) {
                    String[] xy = s.substring(at + 1).split(",");
                    m.pos.put(name, new float[]{Float.parseFloat(xy[0]), Float.parseFloat(xy[1])});
                }
                l.stops.add(name);
                List<Integer> at2 = m.stations.get(name);
                if (at2 == null) m.stations.put(name, at2 = new ArrayList<Integer>());
                at2.add(m.lines.size());
            }
            m.lines.add(l);
        }
        for (Line l : m.lines) m.interpolate(l);
        return m;
    }

    /** Stations without a pinned position are spread evenly between pinned neighbours. */
    private void interpolate(Line l) {
        int n = l.stops.size(), end = l.loop ? n : n - 1, last = -1;
        for (int i = 0; i <= end; i++) {
            if (!pos.containsKey(l.stops.get(i % n))) continue;
            if (last >= 0 && i - last > 1) {
                float[] a = pos.get(l.stops.get(last % n)), b = pos.get(l.stops.get(i % n));
                for (int k = last + 1; k < i; k++) {
                    if (pos.containsKey(l.stops.get(k % n))) continue;
                    float t = (k - last) / (float) (i - last);
                    pos.put(l.stops.get(k % n), new float[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
                }
            }
            last = i;
        }
    }

    public List<String> sortedStations() {
        List<String> out = new ArrayList<String>(stations.keySet());
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Distinct line names serving a station. */
    public List<Line> linesAt(String station) {
        List<Line> out = new ArrayList<Line>();
        List<String> seen = new ArrayList<String>();
        for (int i : stations.get(station)) {
            Line l = lines.get(i);
            if (!seen.contains(l.name)) {
                seen.add(l.name);
                out.add(l);
            }
        }
        return out;
    }
}
