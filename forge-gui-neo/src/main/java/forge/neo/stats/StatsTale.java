package forge.neo.stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.neo.NeoText;

/**
 * A game told in words: its key moments and what each one did in a turn.
 *
 * <p>Shared by the two screens (this one and the Android one), so that a game reads the same in both.
 */
public final class StatsTale {

    /** How many key moments are shown at first. */
    private static final int MOMENTS = 8;

    /** {@code hurts}: damage to you. {@code out}: somebody fell. */
    public record Line(String text, boolean hurts, boolean out) {
    }

    private StatsTale() {
    }

    /** "You", or who sits there. */
    public static String seat(final GameLog g, final int seat) {
        return seat == g.me ? NeoText.get("history.you")
                : seat < 0 || seat >= g.seats.size() ? "?" : StatsText.who(g.label(seat));
    }

    /**
     * What is shown at first, in order: all about your commander, who fell and the biggest hit; if there is room,
     * the commanders of the others and what was countered.
     */
    public static List<Moments.Moment> mostTelling(final List<Moments.Moment> all, final int me) {
        final Set<Moments.Moment> keep = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int pass = 0; pass < 3; pass++) {
            for (final Moments.Moment m : all) {
                final int rank = switch (m.what()) {
                    case OUT, HIT -> 0;
                    case COUNTERED -> 2;
                    default -> m.event().p == me ? 0 : 1;
                };
                if (rank == pass && (pass == 0 || keep.size() < MOMENTS)) {
                    keep.add(m);
                }
            }
        }
        final List<Moments.Moment> out = new ArrayList<>(all);
        out.removeIf(m -> !keep.contains(m));
        return out;
    }

    public static String moment(final GameLog g, final Moments.Moment m) {
        final GameLog.Event e = m.event();
        final boolean mine = e.p == g.me;
        final String who = seat(g, e.p);
        switch (m.what()) {
            case HIT -> {
                final String to = e.q == null ? "?" : e.q == g.me ? NeoText.get("history.you.object") : seat(g, e.q);
                return NeoText.get("history.moment.hit", e.c == null ? who : StatsText.card(e.c), e.n, to);
            }
            case OUT -> {
                return NeoText.get(mine ? "history.moment.youOut" : "history.moment.out", who);
            }
            case COUNTERED -> {
                return NeoText.get("history.moment.countered", StatsText.card(e.c));
            }
            default -> {
                // An opponent is often called by the commander already: not said twice.
                final String card = StatsText.card(e.c);
                final String face = m.face() == null ? null : StatsText.card(m.face());
                final String whose = mine ? NeoText.get("history.moment.yours", card)
                        : who.equals(card) || who.endsWith(" " + card) && who.startsWith("#") ? who
                        : NeoText.get("history.moment.theirs", card, who);
                return m.face() != null && m.what() != Moments.What.TURNS
                        ? NeoText.get("history.moment.ENTERS_AS", whose, face)
                        : NeoText.get("history.moment." + m.what(), whose, face);
            }
        }
    }

    /** Everything of a turn but the lands and spells of its owner, which are shown as cards. */
    public static List<Line> turn(final GameLog g, final TurnStory.Turn t) {
        final List<Line> out = new ArrayList<>();
        tell(g, t, t.owner, out);
        for (final int other : t.did.keySet()) {
            if (other != t.owner) {
                // Somebody else, in this turn: an instant, a blocker, something they lost.
                final List<TurnStory.Item> cast = t.items(other, TurnStory.What.CAST);
                if (!cast.isEmpty()) {
                    out.add(line("history.say.reply", seat(g, other), list(cast)));
                }
                tell(g, t, other, out);
            }
        }
        return out;
    }

    private static void tell(final GameLog g, final TurnStory.Turn t, final int seat, final List<Line> said) {
        final String who = seat(g, seat);
        final boolean own = seat == t.owner;
        final Map<TurnStory.What, List<TurnStory.Item>> did = t.did.getOrDefault(seat, Map.of());
        for (final TurnStory.What w : List.of(TurnStory.What.DREW, TurnStory.What.SEARCHED, TurnStory.What.ENTERED,
                TurnStory.What.COUNTERED, TurnStory.What.RETURNED, TurnStory.What.DISCARDED, TurnStory.What.DIED,
                TurnStory.What.LEFT)) {
            final List<TurnStory.Item> of = did.getOrDefault(w, List.of());
            if (!of.isEmpty()) {
                said.add(own ? line("history.say." + w, list(of)) : line("history.say.other." + w, who, list(of)));
            }
        }
        for (final TurnStory.Item i : did.getOrDefault(TurnStory.What.HIT, List.of())) {
            final String to = i.target == g.me ? NeoText.get("history.you.object") : seat(g, i.target);
            said.add(new Line(i.card == null ? NeoText.get("history.say.damage", to, i.amount)
                    : NeoText.get("history.say.hit", StatsText.card(i.card), to, i.amount), i.target == g.me, false));
        }
        if (!did.getOrDefault(TurnStory.What.OUT, List.of()).isEmpty()) {
            said.add(new Line(NeoText.get(seat == g.me ? "history.moment.youOut" : "history.moment.out", who), false, true));
        }
    }

    private static Line line(final String key, final Object... args) {
        return new Line(NeoText.get(key, args), false, false);
    }

    private static String list(final List<TurnStory.Item> of) {
        final List<String> names = new ArrayList<>();
        for (final TurnStory.Item i : of) {
            names.add(StatsText.card(i.card) + (i.times > 1 ? " \u00d7" + i.times : ""));
        }
        return String.join(" \u00b7 ", names);
    }
}
