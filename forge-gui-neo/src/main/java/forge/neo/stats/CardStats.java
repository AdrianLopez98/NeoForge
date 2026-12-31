package forge.neo.stats;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How one card has done in the games of the decks that carry it.
 *
 * <p>"Games" counts games, not copies: with four Lightning Bolts in hand, the game counts once. The {@code times*}
 * numbers do count every copy.
 */
public final class CardStats {

    public final String name;
    public boolean land;

    /** Every detailed game with the card in the deck. */
    public final Tally inDeck = new Tally();
    public final Tally opening = new Tally();
    /** In hand at any moment: opening hand, drawn or fetched. */
    public final Tally seen = new Tally();
    public final Tally cast = new Tally();
    public final Tally neverSeen = new Tally();

    public int timesOpening;
    public int timesSentBack;
    public int timesDrawn;
    public int timesFetched;
    public int timesCast;
    public int timesCountered;
    public int timesDied;
    public int timesDiscarded;
    public int timesLeftInHand;
    public long damage;
    public long damageToPlayers;

    private long castTurns;
    private long heldTurns;
    private int heldCount;
    private int copies;

    private CardStats(final String name) {
        this.name = name;
    }

    /** Average turn (your own turns) it was cast on; 0 if never. */
    public double castTurn() {
        return timesCast == 0 ? 0 : castTurns / (double) timesCast;
    }

    /** Average of your own turns from reaching the hand to being cast; -1 if never. */
    public double held() {
        return heldCount == 0 ? -1 : heldTurns / (double) heldCount;
    }

    /** Of the copies that reached the hand, how many were still there at the end (0..1). */
    public double stuckRate() {
        final int reached = timesOpening + timesDrawn + timesFetched;
        return reached == 0 ? 0 : Math.min(1, timesLeftInHand / (double) reached);
    }

    /** Copies of it in the deck, on average. */
    public double copies() {
        return inDeck.games() == 0 ? 0 : copies / (double) inDeck.games();
    }

    /** All the cards of your decks in these games. Games without detail are left out. */
    public static List<CardStats> of(final Collection<GameLog> games) {
        final Map<String, CardStats> all = new LinkedHashMap<>();
        for (final GameLog g : games) {
            if (g.detailed) {
                add(all, g);
            }
        }
        return new ArrayList<>(all.values());
    }

    private static void add(final Map<String, CardStats> all, final GameLog g) {
        final Set<String> lands = new HashSet<>(g.deck.lands);
        // A guessed or missing list still has the cards that were seen.
        final Map<String, Integer> deck = new LinkedHashMap<>(g.deck.cards);
        for (final GameLog.Event e : g.events) {
            if (e.p == g.me && e.c != null && reachesHand(e.k)) {
                deck.putIfAbsent(e.c, 1);
            }
        }
        final Set<String> inOpening = new HashSet<>();
        final Set<String> inHand = new HashSet<>();
        final Set<String> played = new HashSet<>();
        final Map<Integer, Integer> since = new HashMap<>();
        final TurnOrder turns = TurnOrder.of(g);
        for (final GameLog.Event e : g.events) {
            if (e.p != g.me || e.c == null || !deck.containsKey(e.c)) {
                continue; // somebody else's, a token, or a card that is not from your deck
            }
            final CardStats s = all.computeIfAbsent(e.c, CardStats::new);
            switch (e.k) {
                case OPENING -> {
                    s.timesOpening++;
                    inOpening.add(e.c);
                    inHand.add(e.c);
                    since.put(e.i, 0);
                }
                case MULLIGAN -> s.timesSentBack++;
                case DRAW -> {
                    s.timesDrawn++;
                    inHand.add(e.c);
                    since.put(e.i, turns.round(e.t));
                }
                case FETCH -> {
                    s.timesFetched++;
                    inHand.add(e.c);
                    since.put(e.i, turns.round(e.t));
                }
                case RETURN -> since.put(e.i, turns.round(e.t));
                case CAST, LAND -> {
                    s.timesCast++;
                    s.castTurns += turns.round(e.t);
                    played.add(e.c);
                    final Integer from = since.remove(e.i);
                    if (from != null) {
                        s.heldTurns += Math.max(0, turns.round(e.t) - from);
                        s.heldCount++;
                    }
                }
                case COUNTERED -> s.timesCountered++;
                case DISCARD -> {
                    s.timesDiscarded++;
                    since.remove(e.i);
                }
                case LEAVE -> {
                    if ("dies".equals(e.x)) {
                        s.timesDied++;
                    }
                }
                case HIT -> {
                    s.damage += e.n;
                    s.damageToPlayers += e.n;
                }
                case HIT_CARD -> s.damage += e.n;
                case LEFT_IN_HAND -> s.timesLeftInHand++;
                default -> {
                }
            }
        }
        for (final Map.Entry<String, Integer> c : deck.entrySet()) {
            final CardStats s = all.computeIfAbsent(c.getKey(), CardStats::new);
            s.land |= lands.contains(c.getKey());
            s.copies += c.getValue();
            s.inDeck.add(g);
            if (inOpening.contains(c.getKey())) {
                s.opening.add(g);
            }
            if (inHand.contains(c.getKey())) {
                s.seen.add(g);
            } else if (!played.contains(c.getKey())) {
                s.neverSeen.add(g);
            }
            if (played.contains(c.getKey())) {
                s.cast.add(g);
            }
        }
    }

    private static boolean reachesHand(final GameLog.Kind k) {
        return k == GameLog.Kind.OPENING || k == GameLog.Kind.DRAW;
    }

    /** From turns of the table to turns of one player: turn 9 of four players is their third, if nobody is out yet. */
    public static int own(final int turn, final int seats) {
        return turn <= 0 ? 0 : (turn + seats - 1) / seats;
    }
}
