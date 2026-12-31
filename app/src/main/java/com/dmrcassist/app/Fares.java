package com.dmrcassist.app;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/**
 * DMRC fares effective 25 August 2025. Metro fares use distance slabs; distance here is
 * estimated from average station spacing, so results near a slab edge can be one slab out.
 */
public final class Fares {
    private static final double[] EDGES = {2, 5, 12, 21, 32};
    private static final int[] WEEKDAY = {11, 21, 32, 43, 54, 64};
    private static final int[] HOLIDAY = {11, 11, 21, 32, 43, 54};

    private static final List<String> AIRPORT = Arrays.asList("New Delhi", "Shivaji Stadium", "Dhaula Kuan",
            "Delhi Aerocity", "Indira Gandhi International Airport", "Dwarka Sector 21", "Yashobhoomi Dwarka Sector 25");
    private static final int[][] AIRPORT_FARE = {
            {0, 21, 43, 54, 64, 64, 75},
            {21, 0, 21, 32, 54, 64, 75},
            {43, 21, 0, 21, 32, 54, 64},
            {54, 32, 21, 0, 21, 32, 43},
            {64, 54, 32, 21, 0, 21, 32},
            {64, 64, 54, 32, 21, 0, 21},
            {75, 75, 64, 43, 32, 21, 0}};

    public static final class Fare {
        public int token;
        public double card;
        public boolean nearEdge, airport, offPeak, holiday;
    }

    public static boolean isHoliday(Calendar c) {
        int m = c.get(Calendar.MONTH), d = c.get(Calendar.DAY_OF_MONTH);
        return c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                || (m == Calendar.JANUARY && d == 26)
                || (m == Calendar.AUGUST && d == 15)
                || (m == Calendar.OCTOBER && d == 2);
    }

    public static boolean isOffPeak(Calendar c) {
        int h = c.get(Calendar.HOUR_OF_DAY);
        return h < 8 || (h >= 12 && h < 17) || h >= 21;
    }

    public static int slab(double km, boolean holiday) {
        int i = 0;
        while (i < EDGES.length && km > EDGES[i]) i++;
        return (holiday ? HOLIDAY : WEEKDAY)[i];
    }

    /**
     * Metro fare depends on the shortest distance, not the route ridden, so it is priced from the
     * shortest metro-only route. Routes using the Airport Express add its own fare to the rest.
     */
    public static Fare of(Router.Route route, Router.Route shortestMetro, Calendar now) {
        Fare f = new Fare();
        f.holiday = isHoliday(now);
        f.offPeak = isOffPeak(now);
        int metro = 0, air = 0;
        if (!route.usesAirport()) {
            double km = shortestMetro == null ? route.km : Math.min(route.km, shortestMetro.km);
            metro = slab(km, f.holiday);
            f.nearEdge = nearEdge(km);
        } else {
            f.airport = true;
            double km = 0;
            for (Router.Leg l : route.legs) {
                if (l.line.isAirport()) {
                    air += AIRPORT_FARE[AIRPORT.indexOf(l.from())][AIRPORT.indexOf(l.to())];
                    if (km > 0) metro += slab(km, f.holiday);
                    km = 0;
                } else {
                    km += l.km;
                }
            }
            if (km > 0) metro += slab(km, f.holiday);
        }
        f.token = metro + air;
        f.card = metro * (f.offPeak ? 0.8 : 0.9) + air * 0.9;
        return f;
    }

    private static boolean nearEdge(double km) {
        for (double e : EDGES) if (Math.abs(km - e) <= Math.max(0.5, e * 0.08)) return true;
        return false;
    }
}
