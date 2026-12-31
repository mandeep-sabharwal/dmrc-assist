package com.dmrcassist.app;

import java.util.ArrayList;
import java.util.List;

/** Clock and journey-progress arithmetic. Plain Java so it can be tested off-device. */
public final class Timing {
    private Timing() { }

    /** Minutes into the metro's day, which runs past midnight until 3 am. */
    public static int serviceMinutes(int hour, int minute) { return (hour < 3 ? hour + 24 : hour) * 60 + minute; }

    private static int parse(String t) {
        String[] p = t.split(":");
        return serviceMinutes(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
    }

    /** A warning about boarding at this station at about this time, or null. "-" means unknown. */
    public static String warning(String station, String first, String last, int board) {
        if (!last.equals("-")) {
            int left = parse(last) - board;
            if (left < 0) return "The last train from " + station + " (" + last + ") has probably left.";
            if (left <= 45) return "Last train from " + station + " leaves at " + last + ".";
        }
        if (!first.equals("-") && board < parse(first))
            return "First train from " + station + " is at " + first + ".";
        return null;
    }

    public static final class Stop {
        public final String station;
        /** Estimated minutes after setting off. */
        public final double at;
        /** What to do on arriving here, or null to stay on board. */
        public String action;
        Stop(String station, double at) { this.station = station; this.at = at; }
    }

    public static List<Stop> stops(Router.Route route, String from, String to) {
        List<Stop> out = new ArrayList<Stop>();
        double clock = 0;
        // A journey can begin or end with the walkway, which is not a train leg.
        if (route.legs.isEmpty() || !route.legs.get(0).from().equals(from)) {
            out.add(new Stop(from, 0));
            if (!route.legs.isEmpty()) {
                out.add(new Stop(route.legs.get(0).from(), clock = 10));
            }
        }
        for (int i = 0; i < route.legs.size(); i++) {
            Router.Leg leg = route.legs.get(i);
            double hop = leg.line.hopKm * (leg.line.isAirport() ? 0.9 : 1.76);
            if (i == 0) {
                if (out.isEmpty()) out.add(new Stop(leg.from(), 0));
            } else {
                Stop end = out.get(out.size() - 1);
                boolean walk = !end.station.equals(leg.from());
                end.action = walk ? "Get down and walk to " + leg.from()
                        : "Change to the " + leg.line.label() + " towards " + leg.towards;
                clock += walk ? 10 : 5;
                if (walk) out.add(new Stop(leg.from(), clock));
            }
            for (int k = 1; k < leg.stops.size(); k++) out.add(new Stop(leg.stops.get(k), clock += hop));
        }
        Stop end = out.get(out.size() - 1);
        if (!end.station.equals(to)) {
            end.action = "Get down and walk to " + to;
            out.add(new Stop(to, clock + 10));
        }
        out.get(out.size() - 1).action = "Get down: you have arrived";
        return out;
    }

    /** Index of the last stop that should have been reached after this many minutes. */
    public static int reached(List<Stop> stops, double minutes) {
        int i = 0;
        while (i + 1 < stops.size() && stops.get(i + 1).at <= minutes + 1e-9) i++;
        return i;
    }
}
