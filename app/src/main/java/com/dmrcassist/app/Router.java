package com.dmrcassist.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Dijkstra over (station, service) states, so that changing trains has a cost. */
public final class Router {
    public enum Mode { FASTEST, FEWEST_CHANGES, METRO_ONLY }

    private static final double CHANGE_MIN = 5, WALK_MIN = 10;
    private static final double METRO_MIN_PER_KM = 1.76, AIRPORT_MIN_PER_KM = 0.9;
    /** Separate stations joined by a walkway. */
    static final String WALK_A = "Dhaula Kuan", WALK_B = "Durgabai Deshmukh South Campus";

    public static final class Leg {
        public Metro.Line line;
        public final List<String> stops = new ArrayList<String>();
        public String towards = "";
        public double km;
        public String from() { return stops.get(0); }
        public String to() { return stops.get(stops.size() - 1); }
        public int hops() { return stops.size() - 1; }
    }

    public static final class Route {
        public final List<Leg> legs = new ArrayList<Leg>();
        public double minutes, km;
        public int changes() { return legs.size() - 1; }
        public int stops() {
            int n = 0;
            for (Leg l : legs) n += l.hops();
            return n;
        }
        public boolean usesAirport() {
            for (Leg l : legs) if (l.line.isAirport()) return true;
            return false;
        }
        /** Two routes with the same key are the same choice to a rider. */
        String lineKey() {
            StringBuilder b = new StringBuilder();
            for (Leg l : legs) b.append(l.line.name).append(':').append(l.from()).append(';');
            return b.toString();
        }
        /** True if the route passes through a station a second time. */
        public boolean doublesBack() {
            Set<String> seen = new HashSet<String>();
            for (int i = 0; i < legs.size(); i++) {
                List<String> st = legs.get(i).stops;
                int start = i > 0 && st.get(0).equals(legs.get(i - 1).to()) ? 1 : 0;
                for (int k = start; k < st.size(); k++) if (!seen.add(st.get(k))) return true;
            }
            return false;
        }
        public String signature() {
            StringBuilder b = new StringBuilder();
            for (Leg l : legs) b.append(l.line.name).append(':').append(l.from()).append('>').append(l.to()).append(';');
            return b.toString();
        }
    }

    private static final class Node implements Comparable<Node> {
        final String station;
        final int line;
        double cost = Double.MAX_VALUE, minutes, km;
        Node prev;
        boolean done;
        Node(String s, int l) { station = s; line = l; }
        public int compareTo(Node o) { return Double.compare(cost, o.cost); }
    }

    private static final class Entry implements Comparable<Entry> {
        final Node node;
        final double cost;
        Entry(Node n) { node = n; cost = n.cost; }
        public int compareTo(Entry o) { return Double.compare(cost, o.cost); }
    }

    private final Metro metro;

    public Router(Metro metro) { this.metro = metro; }

    /**
     * The best route for the mode first, then other sensible ways of making the trip, quickest first.
     * Found by closing one stretch or interchange of the best routes at a time and searching again.
     */
    public List<Route> alternatives(String from, String to, Mode mode, int max) {
        List<Route> out = new ArrayList<Route>();
        Route best = find(from, to, mode);
        if (best == null) return out;
        out.add(best);
        List<Route> seeds = new ArrayList<Route>();
        seeds.add(best);
        for (Mode m : Mode.values()) {
            Route r = find(from, to, m);
            if (r != null) seeds.add(r);
        }
        List<Route> found = new ArrayList<Route>(seeds);
        Mode search = mode == Mode.METRO_ONLY ? Mode.METRO_ONLY : Mode.FASTEST;
        for (Route seed : new ArrayList<Route>(seeds)) {
            for (int i = 0; i < seed.legs.size(); i++) {
                Leg leg = seed.legs.get(i);
                int mid = leg.hops() / 2;
                Route r = find(from, to, search, edge(leg.stops.get(mid), leg.stops.get(mid + 1)));
                if (r != null) found.add(r);
                if (i > 0) {
                    r = find(from, to, search, "@" + leg.from());
                    if (r != null) found.add(r);
                }
            }
        }
        Collections.sort(found, new Comparator<Route>() {
            @Override public int compare(Route a, Route b) { return Double.compare(a.minutes, b.minutes); }
        });
        double limit = out.get(0).minutes * 1.6 + 10;
        List<String> seen = new ArrayList<String>();
        seen.add(best.lineKey());
        for (Route r : found) {
            if (out.size() >= max) break;
            if ((mode == Mode.METRO_ONLY && r.usesAirport()) || r.minutes > limit || r.changes() > best.changes() + 2 || r.doublesBack() || seen.contains(r.lineKey()))
                continue;
            seen.add(r.lineKey());
            out.add(r);
        }
        return out;
    }

    private static String edge(String a, String b) { return a.compareTo(b) < 0 ? a + ">" + b : b + ">" + a; }

    /** Returns null when no route exists under the given mode. */
    public Route find(String from, String to, Mode mode) { return find(from, to, mode, null); }

    private Route find(String from, String to, Mode mode, String closed) {
        if (from.equals(to)) return null;
        Map<String, Node> nodes = new HashMap<String, Node>();
        PriorityQueue<Entry> queue = new PriorityQueue<Entry>();
        for (int li : metro.stations.get(from)) {
            if (mode == Mode.METRO_ONLY && metro.lines.get(li).isAirport()) continue;
            Node n = node(nodes, from, li);
            n.cost = 0;
            queue.add(new Entry(n));
        }
        while (!queue.isEmpty()) {
            Node cur = queue.poll().node;
            if (cur.done) continue;
            cur.done = true;
            if (cur.station.equals(to)) return build(cur);
            Metro.Line line = metro.lines.get(cur.line);
            int n = line.stops.size(), at = line.stops.indexOf(cur.station);
            for (int step = -1; step <= 1; step += 2) {
                int next = at + step;
                if (line.loop) next = (next + n) % n;
                else if (next < 0 || next >= n) continue;
                if (closed != null && closed.equals(edge(cur.station, line.stops.get(next)))) continue;
                double min = line.hopKm * (line.isAirport() ? AIRPORT_MIN_PER_KM : METRO_MIN_PER_KM);
                relax(queue, cur, node(nodes, line.stops.get(next), cur.line), min, line.hopKm, 0, mode);
            }
            if (closed != null && closed.equals("@" + cur.station) && cur.prev != null) continue;
            for (int li : metro.stations.get(cur.station)) {
                if (li == cur.line || (mode == Mode.METRO_ONLY && metro.lines.get(li).isAirport())) continue;
                relax(queue, cur, node(nodes, cur.station, li), CHANGE_MIN, 0, 1, mode);
            }
            String other = cur.station.equals(WALK_A) ? WALK_B : cur.station.equals(WALK_B) ? WALK_A : null;
            if (other != null) {
                for (int li : metro.stations.get(other)) {
                    if (mode == Mode.METRO_ONLY && metro.lines.get(li).isAirport()) continue;
                    relax(queue, cur, node(nodes, other, li), WALK_MIN, 0, 1, mode);
                }
            }
        }
        return null;
    }

    private static Node node(Map<String, Node> nodes, String station, int line) {
        String key = station + "#" + line;
        Node n = nodes.get(key);
        if (n == null) nodes.put(key, n = new Node(station, line));
        return n;
    }

    private static void relax(PriorityQueue<Entry> q, Node a, Node b, double min, double km, int change, Mode mode) {
        // FEWEST_CHANGES: a change outweighs any amount of riding time.
        double cost = a.cost + min + (mode == Mode.FEWEST_CHANGES ? change * 1000 : 0);
        if (b.done || cost >= b.cost) return;
        b.cost = cost;
        b.minutes = a.minutes + min;
        b.km = a.km + km;
        b.prev = a;
        q.add(new Entry(b));
    }

    private Route build(Node end) {
        List<Node> path = new ArrayList<Node>();
        for (Node n = end; n != null; n = n.prev) path.add(n);
        Collections.reverse(path);
        Route r = new Route();
        r.minutes = end.minutes;
        r.km = end.km;
        Leg leg = null;
        Node prev = null;
        for (Node n : path) {
            boolean sameTrain = prev != null && prev.line == n.line && !prev.station.equals(n.station);
            if (sameTrain) {
                if (leg == null) {
                    leg = new Leg();
                    leg.line = metro.lines.get(n.line);
                    leg.stops.add(prev.station);
                    r.legs.add(leg);
                }
                leg.stops.add(n.station);
                leg.km += n.km - prev.km;
            } else {
                leg = null;
            }
            prev = n;
        }
        for (Leg l : r.legs) l.towards = towards(l);
        return r;
    }

    /** What the platform signs will say. Lists every terminus that covers this leg. */
    private String towards(Leg leg) {
        List<String> ends = new ArrayList<String>();
        for (Metro.Line l : metro.lines) {
            if (!l.name.equals(leg.line.name)) continue;
            int a = l.stops.indexOf(leg.stops.get(0)), b = l.stops.indexOf(leg.stops.get(1));
            if (a < 0 || b < 0 || !l.stops.containsAll(leg.stops)) continue;
            if (l.loop) return leg.stops.get(1) + " (ring line)";
            if (Math.abs(a - b) != 1) continue;
            String end = l.stops.get(b > a ? l.stops.size() - 1 : 0);
            if (!ends.contains(end)) ends.add(end);
        }
        StringBuilder s = new StringBuilder();
        for (String e : ends) s.append(s.length() == 0 ? "" : " or ").append(e);
        return s.toString();
    }
}
