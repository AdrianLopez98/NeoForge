package forge.neo.stats;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.deck.Deck;
import forge.model.FModel;
import forge.neo.stats.GameLog.Event;
import forge.neo.stats.GameLog.Kind;

/**
 * <b>Writes invented games, to try out the statistics screen without having to play hundreds of real ones.</b> For
 * developers only: nothing in here runs while you play. It tests nothing by itself; the tests are in {@link StatsCheck}.
 *
 * <p>To use it, start NeoForge twice with the same new, empty folder:
 * <ol>
 *   <li>with {@code -Dneo.stats.dir=<folder>} and the arguments {@code statscheck sample 2000}, to write 2000 games;</li>
 *   <li>with {@code -Dneo.stats.dir=<folder>} and the argument {@code ui}, to open NeoForge and look at them.</li>
 * </ol>
 * Without {@code neo.stats.dir} it writes nothing and fails, so that invented games do not end up among the real ones.
 *
 * <p>The games are Commander games with Forge's preconstructed decks, spread over up to 600 days. The cards are real, but
 * what happens is made of random numbers: good for looking at charts and lists, not for checking that the numbers are right.
 */
final class StatsSample {

    private StatsSample() {
    }

    static void write(final int howMany) throws IOException {
        if (System.getProperty("neo.stats.dir") == null) {
            throw new IllegalStateException("-Dneo.stats.dir is needed: the sample does not go with the real games");
        }
        final GameStore store = GameStore.mine();
        final Random r = new Random(7);
        final List<Deck> decks = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
            decks.add(d);
        }
        Collections.shuffle(decks, r);
        final long day = 86_400_000L;
        final long now = System.currentTimeMillis();
        final int span = Math.min(600, Math.max(3, howMany));
        for (int i = 0; i < howMany; i++) {
            final int which = (int) Math.min(7, Math.abs(r.nextGaussian() * 3));
            final GameLog g = new GameLog();
            g.id = String.format("s%07x", i);
            final long back = (long) (Math.pow(r.nextDouble(), 1.3) * span);
            final long at = now - back * day;
            g.start = at - at % day + (long) ((19 + r.nextGaussian() * 3) * 3_600_000L);
            g.format = "COMMANDER";
            g.mode = r.nextInt(7) == 0 ? "QUEST" : "NORMAL";
            final Deck mine = decks.get(which);
            g.deck = DeckIdentity.describe(mine, "sample" + which);
            if (back < span / 3 && which < 3) {
                final String out = g.deck.cards.keySet().stream().filter(c -> !g.deck.lands.contains(c)
                        && !g.deck.commanders.contains(c)).findFirst().orElseThrow();
                g.deck.cards.remove(out);
                g.deck.cards.put("Sol Ring", 1);
                g.deck.version = DeckIdentity.fingerprint(g.deck.cards);
            }
            final int seats = r.nextInt(3) == 0 ? 2 : 4;
            for (int s = 0; s < seats; s++) {
                final GameLog.Seat seat = new GameLog.Seat();
                final Deck d = s == 0 ? mine : decks.get(8 + (int) Math.min(11, Math.abs(r.nextGaussian() * 5)));
                seat.name = s == 0 ? "You" : "AI " + s;
                d.getCommanders().forEach(c -> seat.commanders.add(c.getName()));
                g.seats.add(seat);
            }
            g.seats.get(r.nextInt(seats)).first = true;
            final int rounds = 4 + r.nextInt(10);
            g.turns = rounds * seats;
            g.myTurns = rounds;
            g.end = g.start + rounds * 150_000L;
            final boolean won = r.nextDouble() < 0.62 - which * 0.05;
            g.result = won ? GameLog.Result.WON : r.nextInt(25) == 0 ? GameLog.Result.DRAW
                    : r.nextInt(8) == 0 ? GameLog.Result.CONCEDED : GameLog.Result.LOST;
            g.seats.get(won ? 0 : 1).won = g.result != GameLog.Result.DRAW;
            play(g, r, rounds, seats, won);
            g.myTurns = (int) g.events.stream().filter(e -> e.k == Kind.TURN && e.p == g.me).count();
            store.save(g);
        }
    }

    private static void play(final GameLog g, final Random r, final int rounds, final int seats, final boolean won) {
        final List<String> library = new ArrayList<>();
        for (final Map.Entry<String, Integer> c : g.deck.cards.entrySet()) {
            if (!g.deck.commanders.contains(c.getKey())) {
                library.addAll(Collections.nCopies(c.getValue(), c.getKey()));
            }
        }
        Collections.shuffle(library, r);
        int id = 1;
        final List<Event> hand = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            final Event e = new Event(Kind.OPENING, 0, 0, library.remove(0), id++, 0);
            hand.add(e);
            g.events.add(e);
        }
        final int[] life = new int[seats];
        for (int s = 0; s < seats; s++) {
            life[s] = 40;
            g.events.add(new Event(Kind.LIFE, 0, s, null, 0, 40));
        }
        int who = 0;
        for (int s = 0; s < seats; s++) {
            who = g.seats.get(s).first ? s : who;
        }
        for (int t = 1; t <= rounds * seats; t++) {
            for (int i = 0; i < seats && life[who] == 0; i++) {
                who = (who + 1) % seats;
            }
            g.events.add(new Event(Kind.TURN, t, who, null, 0, 0));
            if (who == 0) {
                final Event e = new Event(r.nextInt(15) == 0 ? Kind.FETCH : Kind.DRAW, t, 0, library.remove(0), id++, 0);
                hand.add(e);
                g.events.add(e);
                boolean land = false;
                for (final Event c : new ArrayList<>(hand)) {
                    final boolean isLand = g.deck.lands.contains(c.c);
                    if (isLand && !land || !isLand && r.nextInt(5) == 0) {
                        land |= isLand;
                        hand.remove(c);
                        g.events.add(new Event(isLand ? Kind.LAND : Kind.CAST, t, 0, c.c, c.i, 0));
                    }
                }
                if (t / seats == 4 && !g.deck.commanders.isEmpty()) {
                    g.events.add(new Event(Kind.CAST, t, 0, g.deck.commanders.get(0), 900, 0));
                }
            }
            if (t > 2 * seats) {
                int to = r.nextInt(seats);
                to = to == who ? (to + 1) % seats : to;
                final boolean mine = who == 0;
                final int n = 1 + r.nextInt(mine == won ? 14 : 7);
                final List<Event> mineOnes = g.events.stream().filter(e -> e.k == Kind.CAST).toList();
                final Event hit = new Event(Kind.HIT, t, who, mine && !mineOnes.isEmpty()
                        ? mineOnes.get(r.nextInt(mineOnes.size())).c : null, 0, n);
                hit.q = to;
                if (life[to] > 0) {
                    g.events.add(hit);
                    life[to] = Math.max(won && to == 0 ? 3 : 0, life[to] - n);
                    g.events.add(new Event(Kind.LIFE, t, to, null, 0, life[to]));
                    if (life[to] == 0) {
                        g.events.add(new Event(Kind.OUT, t, to, null, 0, 0));
                    }
                }
            }
            who = (who + 1) % seats;
        }
        for (final Event c : hand) {
            g.events.add(new Event(Kind.LEFT_IN_HAND, rounds * seats, 0, c.c, c.i, 0));
        }
    }
}
