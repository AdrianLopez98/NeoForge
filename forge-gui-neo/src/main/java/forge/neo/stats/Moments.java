package forge.neo.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What stands out in a game: the comings and goings of the commanders, the biggest hit, what was countered, who fell. */
public final class Moments {

    public enum What { ENTERS, ENTERS_AGAIN, TURNS, DIES, EXILED, TO_HAND, LEAVES, COUNTERED, HIT, OUT }

    /** {@code event} is the one in the history; {@code face}, the one a commander shows, if it is not the front. */
    public record Moment(What what, GameLog.Event event, String face) {
    }

    private Moments() {
    }

    /** In the order they happened. */
    public static List<Moment> of(final GameLog g) {
        final List<Moment> out = new ArrayList<>();
        final GameLog.Event hit = Overview.biggestHit(g, false);
        final Map<String, Integer> times = new HashMap<>();
        final Map<Integer, String> owner = new HashMap<>();
        for (int i = 0; i < g.events.size(); i++) {
            final GameLog.Event e = g.events.get(i);
            if (e == hit) {
                out.add(new Moment(What.HIT, e, null));
            }
            if (e.p < 0 || e.p >= g.seats.size()) {
                continue;
            }
            switch (e.k) {
                case OUT -> out.add(new Moment(What.OUT, e, null));
                case COUNTERED -> out.add(new Moment(What.COUNTERED, e, null));
                case ENTER -> {
                    if (isCommander(g, e)) {
                        owner.put(e.i, e.c);
                        // Straight onto its other face: said once, not as entering and then turning.
                        final GameLog.Event next = i + 1 < g.events.size() ? g.events.get(i + 1) : null;
                        final boolean back = next != null && next.k == GameLog.Kind.FLIP && next.i == e.i && next.n == 1;
                        out.add(new Moment(times.merge(e.p + e.c, 1, Integer::sum) == 1 ? What.ENTERS : What.ENTERS_AGAIN,
                                e, back ? next.x : null));
                        i += back ? 1 : 0;
                    }
                }
                case FLIP -> {
                    if (owner.containsKey(e.i)) {
                        out.add(new Moment(What.TURNS, e, e.x));
                    }
                }
                case LEAVE -> {
                    if (owner.remove(e.i) != null) {
                        out.add(new Moment("dies".equals(e.x) ? What.DIES : "exile".equals(e.x) ? What.EXILED
                                : "hand".equals(e.x) ? What.TO_HAND : What.LEAVES, e, null));
                    }
                }
                default -> {
                }
            }
        }
        return out;
    }

    private static boolean isCommander(final GameLog g, final GameLog.Event e) {
        return !"token".equals(e.x) && g.seats.get(e.p).commanders.contains(e.c);
    }
}
