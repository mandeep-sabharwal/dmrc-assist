import com.dmrcassist.app.*;
import java.io.FileInputStream;
import java.util.*;

public class LogicTest {
    static int fails;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }

    public static void main(String[] a) throws Exception {
        Metro m = Metro.load(new FileInputStream("app/src/main/assets/network.txt"));
        Router r = new Router(m);
        System.out.println("stations=" + m.stations.size());
        Map<String, Set<String>> per = new LinkedHashMap<String, Set<String>>();
        for (Metro.Line l : m.lines) {
            if (!per.containsKey(l.name)) per.put(l.name, new HashSet<String>());
            per.get(l.name).addAll(l.stops);
            check(new HashSet<String>(l.stops).size() == l.stops.size(), "duplicate stop on " + l.id);
        }
        for (Map.Entry<String, Set<String>> e : per.entrySet()) System.out.println("  " + e.getKey() + " " + e.getValue().size());
        for (String s : m.stations.keySet()) check(m.pos.containsKey(s), "no map position: " + s);

        List<String> all = m.sortedStations();
        int pairs = 0;
        for (String x : all) for (String y : all) {
            if (x.equals(y)) continue;
            Router.Route f = r.find(x, y, Router.Mode.FASTEST), c = r.find(x, y, Router.Mode.FEWEST_CHANGES);
            if (f == null || c == null) { check(false, "no route " + x + " > " + y); continue; }
            pairs++;
            check(c.changes() <= f.changes(), "fewest has more changes " + x + " > " + y);
            check(f.minutes <= c.minutes + 1e-9, "fastest is slower " + x + " > " + y);
            if (f.legs.isEmpty()) continue; // walkway-only pair
            for (Router.Leg l : f.legs) check(l.towards.length() > 0, "no direction " + x + " > " + y);
        }
        System.out.println("pairs routed=" + pairs);

        String[][] show = {{"New Delhi", "Botanical Garden"}, {"Vaishali", "Dwarka Sector 21"},
                {"Noida Electronic City", "Vaishali"}, {"Noida City Centre", "Rajiv Chowk"},
                {"Noida City Centre", "Dwarka Sector 21"}, {"Krishna Park Extension", "Hauz Khas"},
                {"Rithala", "Raja Nahar Singh (Ballabhgarh)"}};
        Calendar weekday = new GregorianCalendar(2026, Calendar.DECEMBER, 29, 10, 0);
        for (String[] p : show) for (Router.Mode mode : Router.Mode.values()) {
            Router.Route x = r.find(p[0], p[1], mode);
            Fares.Fare f = Fares.of(x, r.find(p[0], p[1], Router.Mode.METRO_ONLY), weekday);
            StringBuilder s = new StringBuilder(p[0] + " > " + p[1] + " [" + mode + "] " + Math.round(x.minutes) + "min Rs" + f.token + " |");
            for (Router.Leg l : x.legs) s.append(" ").append(l.line.name).append(" ").append(l.from()).append(">").append(l.to()).append(" (").append(l.hops()).append(", to ").append(l.towards).append(");");
            System.out.println(s);
        }
        Platforms pf = Platforms.load(new FileInputStream("app/src/main/assets/platforms.txt"));
        SiteInfo si = SiteInfo.load(new FileInputStream("app/src/main/assets/site_info.txt"));
        check(si.gates("Nawada").size() == 3 && si.train("Nawada", "Blue", "Uttam Nagar West") != null, "site info");
        check("3".equals(pf.find("Rajiv Chowk", "Blue", "Barakhamba Road")), "Rajiv Chowk platform");
        check("2".equals(pf.find("Rajiv Chowk", "Yellow", "New Delhi")), "Rajiv Chowk northbound");
        int withAlt = 0, sampled = 0;
        for (int i = 0; i < all.size(); i += 3) for (int j = 1; j < all.size(); j += 5) {
            if (all.get(i).equals(all.get(j))) continue;
            for (Router.Mode mode : Router.Mode.values()) {
                Router.Route best = r.find(all.get(i), all.get(j), mode);
                List<Router.Route> alts = r.alternatives(all.get(i), all.get(j), mode, 4);
                check(best == null ? alts.isEmpty() : alts.get(0).signature().equals(best.signature()), "best first");
                for (int k = 1; k < alts.size(); k++) check(!alts.get(k).doublesBack(), "doubles back");
                if (mode == Router.Mode.METRO_ONLY) for (Router.Route x : alts) check(!x.usesAirport(), "airport in metro-only");
                if (mode == Router.Mode.FASTEST) { sampled++; if (alts.size() > 1) withAlt++; }
            }
        }
        System.out.println("alternatives offered on " + withAlt + " of " + sampled + " sampled trips");
        for (String[] p : new String[][]{{"New Delhi", "Botanical Garden"}, {"Kashmere Gate", "Hauz Khas"}, {"Rajouri Garden", "Lajpat Nagar"}})
            for (Router.Route x : r.alternatives(p[0], p[1], Router.Mode.FASTEST, 4)) {
                StringBuilder b = new StringBuilder("  " + p[0] + " > " + p[1] + ": " + Math.round(x.minutes) + "min");
                for (Router.Leg l : x.legs) b.append(" | ").append(l.line.name).append(" ").append(l.from()).append(">").append(l.to()).append(" pf=").append(pf.find(l.from(), l.line.name, l.stops.get(1)));
                System.out.println(b);
            }
        check(Timing.warning("X", "5:04", "22:44", Timing.serviceMinutes(22, 50)).contains("probably left"), "gone");
        check(Timing.warning("X", "5:04", "22:44", Timing.serviceMinutes(22, 20)).startsWith("Last train"), "soon");
        check(Timing.warning("X", "5:04", "0:22", Timing.serviceMinutes(23, 50)).startsWith("Last train"), "after midnight");
        check(Timing.warning("X", "5:04", "22:44", Timing.serviceMinutes(4, 0)).startsWith("First train"), "early");
        check(Timing.warning("X", "5:04", "22:44", Timing.serviceMinutes(10, 0)) == null, "midday");
        check(Timing.warning("X", "-", "-", Timing.serviceMinutes(23, 0)) == null, "unknown");
        for (String x : all) {
            if (x.equals("New Delhi")) continue;
            Router.Route trip = r.find("New Delhi", x, Router.Mode.FASTEST);
            List<Timing.Stop> st = Timing.stops(trip, "New Delhi", x);
            if (st.isEmpty()) continue;
            check(st.get(st.size() - 1).station.equals(x) && st.get(st.size() - 1).action != null, "trip end " + x);
            check(Math.abs(st.get(st.size() - 1).at - trip.minutes) < 0.01, "trip time " + x + " " + st.get(st.size() - 1).at + " " + trip.minutes);
            for (int i = 1; i < st.size(); i++) check(st.get(i).at > st.get(i - 1).at && !st.get(i).station.equals(st.get(i - 1).station), "trip order " + x);
            check(st.get(0).station.equals("New Delhi"), "trip start " + x);
            Router.Route back = r.find(x, "New Delhi", Router.Mode.FASTEST);
            List<Timing.Stop> bs = Timing.stops(back, x, "New Delhi");
            check(bs.get(0).station.equals(x) && Math.abs(bs.get(bs.size() - 1).at - back.minutes) < 0.01, "trip back " + x);
            check(Timing.reached(st, 0) == 0 && Timing.reached(st, 999) == st.size() - 1, "reached");
        }
        check(Fares.slab(1.9, false) == 11 && Fares.slab(2.1, false) == 21 && Fares.slab(33, false) == 64, "weekday slabs");
        check(Fares.slab(4, true) == 11 && Fares.slab(40, true) == 54, "holiday slabs");
        System.out.println("platform entries=" + pf.size());
        System.out.println(fails == 0 ? "ALL CHECKS PASSED" : fails + " failures");
        if (fails > 0) System.exit(1);
    }
}
