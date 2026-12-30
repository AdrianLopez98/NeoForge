package forge.neo.stats;

import java.util.Arrays;

/**
 * Whose turn each turn of the table was, and which of that player's turns: the engine numbers the turns of the whole
 * table, and a player says "my turn 5".
 *
 * <p>Newer games have it written ({@link GameLog.Kind#TURN}). For the others it is worked out: the players go round in
 * order, those who are out are skipped, and whoever plays a land is the one whose turn it is, which also puts it right
 * again after an extra turn.
 */
public final class TurnOrder {

    private final int[] owner;
    private final int[] round;

    private TurnOrder(final int turns) {
        owner = new int[turns + 1];
        round = new int[turns + 1];
    }

    public static TurnOrder of(final GameLog g) {
        final int seats = g.seats.size();
        int last = Math.max(0, g.turns);
        for (final GameLog.Event e : g.events) {
            last = Math.max(last, e.t);
        }
        final TurnOrder o = new TurnOrder(last);
        o.owner[0] = -1;
        if (seats == 0) {
            Arrays.fill(o.owner, -1);
            for (int t = 1; t <= last; t++) {
                o.round[t] = t;
            }
            return o;
        }
        final int[] written = new int[last + 1];
        final int[] land = new int[last + 1];
        final int[] out = new int[seats];
        Arrays.fill(written, -1);
        Arrays.fill(land, -1);
        Arrays.fill(out, Integer.MAX_VALUE);
        for (final GameLog.Event e : g.events) {
            if (e.p < 0 || e.p >= seats || e.t < 0) {
                continue;
            }
            if (e.k == GameLog.Kind.TURN) {
                written[e.t] = e.p;
            } else if (e.k == GameLog.Kind.LAND && land[e.t] < 0) {
                land[e.t] = e.p;
            } else if (e.k == GameLog.Kind.OUT) {
                out[e.p] = Math.min(out[e.p], e.t);
            }
        }
        int turnOf = 0;
        for (int s = 0; s < seats; s++) {
            if (g.seats.get(s).first) {
                turnOf = s;
            }
        }
        final int[] had = new int[seats];
        for (int t = 1; t <= last; t++) {
            for (int i = 0; i < seats && out[turnOf] < t; i++) {
                turnOf = (turnOf + 1) % seats;
            }
            if (written[t] >= 0) {
                turnOf = written[t];
            } else if (land[t] >= 0) {
                turnOf = land[t];
            }
            o.owner[t] = turnOf;
            o.round[t] = ++had[turnOf];
            turnOf = (turnOf + 1) % seats;
        }
        return o;
    }

    public int turns() {
        return owner.length - 1;
    }

    /** The seat whose turn it was; -1 before the first turn or if it is not known. */
    public int owner(final int turn) {
        return turn < 0 || turn >= owner.length ? -1 : owner[turn];
    }

    /** Which turn of that player it was: 1, 2...; 0 before the first turn. */
    public int round(final int turn) {
        return turn <= 0 || round.length == 1 ? 0 : round[Math.min(turn, round.length - 1)];
    }
}
