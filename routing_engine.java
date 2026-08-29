import java.util.*;

class EVRoutingSolverV2 {

    // ---------------------- Domain model ----------------------
    static class PriceWindow {
        final int startTime, endTime;   
        final double buyPrice, sellPrice;

        PriceWindow(int startTime, int endTime, double buyPrice, double sellPrice) {
            this.startTime = startTime; this.endTime = endTime;
            this.buyPrice = buyPrice; this.sellPrice = sellPrice;
        }
    }

    static final int DAY_MINUTES = 24 * 60;

    static class Station {
        final int id;
        final String name;
        final List<PriceWindow> windows = new ArrayList<>();

        Station(int id, String name) { this.id = id; this.name = name; }

        void addWindow(int start, int end, double buy, double sell) {
            windows.add(new PriceWindow(start, end, buy, sell));
        }

        void addHourlySchedule(double[] hourlyBuy, double[] hourlySell) {
            if (hourlyBuy.length != 24 || hourlySell.length != 24)
                throw new IllegalArgumentException("Expected exactly 24 hourly prices.");
            for (int h = 0; h < 24; h++) addWindow(h * 60, (h + 1) * 60, hourlyBuy[h], hourlySell[h]);
        }

        PriceWindow priceAt(int time) {
            int t = ((time % DAY_MINUTES) + DAY_MINUTES) % DAY_MINUTES; 
            for (PriceWindow w : windows) if (t >= w.startTime && t < w.endTime) return w;
            return null;
        }
    }

    static class Edge {
        final int to, energyCost, travelTime;
        Edge(int to, int energyCost, int travelTime) {
            this.to = to; this.energyCost = energyCost; this.travelTime = travelTime;
        }
    }

    static class Label {
        final int station, battery, time;
        final double profit;
        final Label prev;
        final int tradedAmount; 

        Label(int station, int battery, int time, double profit, Label prev, int tradedAmount) {
            this.station = station; this.battery = battery; this.time = time;
            this.profit = profit; this.prev = prev; this.tradedAmount = tradedAmount;
        }
    }

    // ---------------------- Graph storage ----------------------
    final int n;
    final List<Station> stations = new ArrayList<>();
    final List<List<Edge>> adj = new ArrayList<>();
    final int batteryCapacity = 100;
    int minReserve = 0;

    public EVRoutingSolverV2(int n) {
        this.n = n;
        for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
    }

    public void addStation(Station s) { stations.add(s); }
    public void addEdge(int from, int to, int energyCost, int travelTime) {
        adj.get(from).add(new Edge(to, energyCost, travelTime));
    }

    private List<Integer> topoSort() {
        int[] indeg = new int[n];
        for (int u = 0; u < n; u++) for (Edge e : adj.get(u)) indeg[e.to]++;
        Deque<Integer> q = new ArrayDeque<>();
        for (int i = 0; i < n; i++) if (indeg[i] == 0) q.add(i);
        List<Integer> order = new ArrayList<>();
        while (!q.isEmpty()) {
            int u = q.poll(); order.add(u);
            for (Edge e : adj.get(u)) if (--indeg[e.to] == 0) q.add(e.to);
        }
        if (order.size() != n) throw new IllegalStateException("Graph has a cycle.");
        return order;
    }

    private double tradeDelta(Station s, int time, int amount) {
        if (amount == 0) return 0;
        PriceWindow w = s.priceAt(time);
        if (w == null) return Double.NEGATIVE_INFINITY;
        return amount > 0 ? -amount * w.buyPrice : -amount * w.sellPrice;
    }

    // ---------------------- Pareto-frontier maintenance ----------------------
    private boolean dominatesOrEqual(Label a, Label b) {
        return a.time <= b.time && a.profit >= b.profit;
    }

    private void insertPareto(List<Label> frontier, Label candidate) {
        for (Label existing : frontier) if (dominatesOrEqual(existing, candidate)) return; 
        frontier.removeIf(existing -> dominatesOrEqual(candidate, existing));
        frontier.add(candidate);
    }

    // ---------------------- Core multi-objective DP ----------------------
    public List<Label> solve(int source, int dest, int startBattery, int startTime, boolean allowSellAtDest) {
        List<Map<Integer, List<Label>>> arrive = new ArrayList<>();
        List<Map<Integer, List<Label>>> depart = new ArrayList<>();
        for (int i = 0; i < n; i++) { arrive.add(new HashMap<>()); depart.add(new HashMap<>()); }
        arrive.get(source).computeIfAbsent(startBattery, k -> new ArrayList<>())
              .add(new Label(source, startBattery, startTime, 0.0, null, 0));

        for (int v : topoSort()) {
            Map<Integer, List<Label>> arrivals = arrive.get(v);
            if (arrivals.isEmpty()) continue;
            Station s = stations.get(v);
            Map<Integer, List<Label>> departHere = depart.get(v);
            boolean sellAllowedHere = (v != dest) || allowSellAtDest;

            // TRADE step
            for (List<Label> labs : arrivals.values()) {
                for (Label lab : labs) {
                    for (int bOut = minReserve; bOut <= batteryCapacity; bOut++) {
                        int amount = bOut - lab.battery;
                        if (amount < 0 && !sellAllowedHere) continue;
                        double delta = tradeDelta(s, lab.time, amount);
                        if (delta == Double.NEGATIVE_INFINITY) continue;
                        Label candidate = new Label(v, bOut, lab.time, lab.profit + delta, lab, amount);
                        insertPareto(departHere.computeIfAbsent(bOut, k -> new ArrayList<>()), candidate);
                    }
                }
            }

            // TRAVEL step
            for (Map.Entry<Integer, List<Label>> entry : departHere.entrySet()) {
                int bOut = entry.getKey();
                for (Label dep : entry.getValue()) {
                    for (Edge e : adj.get(v)) {
                        if (bOut < e.energyCost) continue;
                        int newBattery = bOut - e.energyCost;
                        int newTime = dep.time + e.travelTime;
                        Label candidate = new Label(e.to, newBattery, newTime, dep.profit, dep, 0);
                        insertPareto(arrive.get(e.to).computeIfAbsent(newBattery, k -> new ArrayList<>()), candidate);
                    }
                }
            }
        }

        List<Label> finalFrontier = new ArrayList<>();
        for (List<Label> labs : depart.get(dest).values())
            for (Label l : labs) insertPareto(finalFrontier, l);
        finalFrontier.sort(Comparator.comparingInt(l -> l.time));
        return finalFrontier;
    }

    // ---------------------- Selection policies ----------------------
    public Label pickFastest(List<Label> frontier) {
        Label best = null;
        for (Label l : frontier)
            if (best == null || l.time < best.time || (l.time == best.time && l.profit > best.profit)) best = l;
        return best;
    }

    public Label pickMostProfitable(List<Label> frontier) {
        Label best = null;
        for (Label l : frontier)
            if (best == null || l.profit > best.profit || (l.profit == best.profit && l.time < best.time)) best = l;
        return best;
    }
}
