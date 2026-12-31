package forge.neo.stats;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/** The numbers of the first tab, over any set of games (oldest first). */
public final class Overview {

    public final List<GameLog> games;
    public final Tally tally = new Tally();
    public final TreeMap<LocalDate, List<GameLog>> days = new TreeMap<>();
    /** Night, morning, afternoon, evening: six hours each from midnight. */
    public final int[] partOfDay = new int[4];
    /** Of the latest games: wins if positive, losses if negative. A draw ends it. */
    public final int streak;
    public final int bestStreak;
    public final double averageTurns;
    public final double averageMinutes;

    public Overview(final Collection<GameLog> some) {
        this(some, ZoneId.systemDefault());
    }

    public Overview(final Collection<GameLog> some, final ZoneId zone) {
        this.games = List.copyOf(some);
        int run = 0;
        int best = 0;
        long turns = 0;
        long minutes = 0;
        for (final GameLog g : games) {
            tally.add(g);
            final ZonedDateTime at = Instant.ofEpochMilli(g.start).atZone(zone);
            days.computeIfAbsent(at.toLocalDate(), d -> new ArrayList<>()).add(g);
            partOfDay[at.getHour() / 6]++;
            run = g.draw() ? 0 : g.won() ? Math.max(0, run) + 1 : Math.min(0, run) - 1;
            best = Math.max(best, run);
            turns += rounds(g);
            minutes += g.minutes();
        }
        this.streak = run;
        this.bestStreak = best;
        this.averageTurns = games.isEmpty() ? 0 : turns / (double) games.size();
        this.averageMinutes = games.isEmpty() ? 0 : minutes / (double) games.size();
    }

    /** Win rate of the last {@code window} games at each game; starts once there are that many. */
    public static List<Double> rolling(final List<GameLog> games, final int window) {
        final List<Double> out = new ArrayList<>();
        int won = 0;
        for (int i = 0; i < games.size(); i++) {
            won += games.get(i).won() ? 1 : 0;
            if (i >= window) {
                won -= games.get(i - window).won() ? 1 : 0;
            }
            if (i >= window - 1) {
                out.add(won / (double) window);
            }
        }
        return out;
    }

    /** By mode, by format...: most played first. */
    public Map<String, Tally> by(final Function<GameLog, String> key) {
        final Map<String, Tally> all = new LinkedHashMap<>();
        for (final GameLog g : games) {
            all.computeIfAbsent(key.apply(g), k -> new Tally()).add(g);
        }
        final Map<String, Tally> out = new LinkedHashMap<>();
        all.entrySet().stream().sorted((a, b) -> b.getValue().games() - a.getValue().games())
                .forEach(e -> out.put(e.getKey(), e.getValue()));
        return out;
    }

    /** The win in the fewest of your own turns, or null. */
    public GameLog fastestWin() {
        GameLog best = null;
        for (final GameLog g : games) {
            if (g.won() && g.turns > 0 && (best == null || rounds(g) < rounds(best))) {
                best = g;
            }
        }
        return best;
    }

    public GameLog longest() {
        GameLog best = null;
        for (final GameLog g : games) {
            if (best == null || rounds(g) > rounds(best)) {
                best = g;
            }
        }
        return best;
    }

    /** The game with your biggest single hit to a player, or null. */
    public GameLog biggestHitGame() {
        GameLog best = null;
        int most = 0;
        for (final GameLog g : games) {
            final GameLog.Event e = biggestHit(g, true);
            if (e != null && e.n > most) {
                most = e.n;
                best = g;
            }
        }
        return best;
    }

    /** The biggest hit to a player in a game, yours or anybody's; null if there was none. */
    public static GameLog.Event biggestHit(final GameLog g, final boolean onlyMine) {
        GameLog.Event best = null;
        for (final GameLog.Event e : g.events) {
            if (e.k == GameLog.Kind.HIT && (!onlyMine || e.p == g.me && (e.q == null || e.q != g.me))
                    && (best == null || e.n > best.n)) {
                best = e;
            }
        }
        return best;
    }

    /** Turns each player had: what people mean by "turn 5". */
    public static int rounds(final GameLog g) {
        return g.events.isEmpty() ? CardStats.own(g.turns, Math.max(1, g.seats.size())) : TurnOrder.of(g).round(g.turns);
    }
}
