package forge.neo.stats;

import java.util.ArrayList;
import java.util.List;

/** One thing that can be told turn by turn for everybody at the table: life, cards in hand, damage dealt... */
public final class TurnSeries {

    public enum Metric {
        LIFE, LANDS, HAND, GRAVEYARD, EXILE,
        /** Combat damage to players, dealt and received. */
        DEALT, TAKEN;

        /** Added up over each round, instead of how things stand at the end of each turn. */
        public boolean perRound() {
            return this == DEALT || this == TAKEN;
        }
    }

    public final Metric metric;
    /** For each seat, turn of the table and the value from then on; empty when it is added up by rounds. */
    private final List<List<int[]>> steps = new ArrayList<>();
    /** For each seat, by round; the first one is number 1. */
    private final int[][] sums;
    private final int most;
    /** The last turn of the table with something to tell about each seat. */
    private final int[] last;

    public TurnSeries(final GameLog g, final Metric metric, final TurnOrder order) {
        this.metric = metric;
        final int rounds = rounds(order);
        sums = new int[g.seats.size()][rounds + 1];
        for (int i = 0; i < g.seats.size(); i++) {
            steps.add(new ArrayList<>());
        }
        last = new int[g.seats.size()];
        java.util.Arrays.fill(last, Math.max(1, order.turns()));
        int max = 0;
        for (final GameLog.Event e : g.events) {
            final int seat = metric == Metric.TAKEN ? e.q == null ? -1 : e.q : e.p;
            if (seat < 0 || seat >= sums.length) {
                continue;
            }
            if (e.k == GameLog.Kind.OUT && metric != Metric.LIFE && !metric.perRound()) {
                last[seat] = Math.min(last[seat], e.t);
            }
            if (metric.perRound()) {
                if (e.k == GameLog.Kind.HIT && Boolean.TRUE.equals(e.combat) && e.t >= 1) {
                    final int round = Math.min(rounds, Math.max(1, order.round(e.t)));
                    sums[seat][round] += e.n;
                    max = Math.max(max, sums[seat][round]);
                }
            } else if (metric == Metric.LIFE ? e.k == GameLog.Kind.LIFE
                    : e.k == GameLog.Kind.COUNT && metric.name().equals(e.x)) {
                steps.get(seat).add(new int[] {e.t, e.n});
                max = Math.max(max, e.n);
            }
        }
        most = max;
    }

    /** Games recorded before the rest was written only have the life. */
    public static boolean has(final GameLog g, final Metric metric) {
        return metric == Metric.LIFE || g.hasCounts();
    }

    public static int rounds(final TurnOrder order) {
        int n = 1;
        for (int t = 1; t <= order.turns(); t++) {
            n = Math.max(n, order.round(t));
        }
        return n;
    }

    public List<int[]> steps(final int seat) {
        return steps.get(seat);
    }

    /** Whoever is out has no cards any more; their life does stay at what it was. */
    public int last(final int seat) {
        return last[seat];
    }

    public int most() {
        return most;
    }

    /** At the end of that turn of the table; what comes before the first value known is taken as equal to it. */
    public int at(final int seat, final int turn) {
        final List<int[]> of = steps.get(seat);
        int v = of.isEmpty() ? 0 : of.get(0)[1];
        for (final int[] s : of) {
            if (s[0] <= turn) {
                v = s[1];
            }
        }
        return v;
    }

    public int inRound(final int seat, final int round) {
        return round < 1 || round >= sums[seat].length ? 0 : sums[seat][round];
    }
}
