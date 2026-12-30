package forge.neo.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventCardDamaged;
import forge.game.event.GameEventLandPlayed;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.neo.stats.GameLog.Kind;

/**
 * Turns the engine's events into the events of a {@link GameLog}.
 *
 * <p>The same class listens to a game being played ({@link GameRecorder}) and to an old replay ({@link ReplayImporter}),
 * so both are counted by the same rules. What each one knows in its own way is asked through {@link Source}.
 *
 * <p>Only your own cards are followed into the hand: what the opponents hold is hidden information. How many they hold
 * is not, and that is counted.
 */
public final class GameScribe {

    /** What the events do not say. */
    public interface Source {
        /** If the card that has just reached your hand from the library was a real draw. Asked one event later. */
        boolean wasDrawn(CardView card);

        /** If something else is taking this card off the stack (a counterspell). */
        boolean isBeingCountered(CardView card);
    }

    private static final class Arrival {
        final CardView card;
        final int turn;

        Arrival(final CardView card, final int turn) {
            this.card = card;
            this.turn = turn;
        }
    }

    private final GameLog log;
    private final Source source;
    private final Map<Integer, Integer> seatOf = new HashMap<>();
    private final Map<Integer, PlayerView> views = new LinkedHashMap<>();
    private final Map<Integer, Integer> life = new HashMap<>();
    private final Map<Integer, Integer> lifeWritten = new HashMap<>();
    private final List<Integer> out = new ArrayList<>();

    /** The hand while mulligans last, and what has gone back to the library since the last draw. */
    private final Map<Integer, String> hand = new LinkedHashMap<>();
    private final Map<Integer, String> leaving = new LinkedHashMap<>();
    /** Who controls each card and which ones are tokens: a replay often says only the number and name of a card. */
    private final Map<Integer, Integer> controller = new java.util.HashMap<>();
    /** Who each card belongs to, once it has been seen in a hand, a library or a graveyard. */
    private final Map<Integer, Integer> owners = new HashMap<>();
    private final java.util.Set<Integer> tokens = new java.util.HashSet<>();
    /** Which face each card on the battlefield shows. */
    private final Map<Integer, String> face = new java.util.HashMap<>();
    /** The cards of each seat in the zones that are counted. */
    private final Map<ZoneType, Map<Integer, Map<Integer, CardView>>> inZone = new HashMap<>();
    private final Map<String, Integer> countWritten = new HashMap<>();
    private int unread;
    private boolean playing;
    private int turn;
    private Arrival arrival;

    public GameScribe(final GameLog log, final List<PlayerView> seats, final Source source) {
        this.log = log;
        this.source = source;
        for (int i = 0; i < seats.size(); i++) {
            seatOf.put(seats.get(i).getId(), i);
            views.put(i, seats.get(i));
        }
    }

    /** One event that cannot be read is one line less in the history of the game, never the whole game. */
    public void receive(final GameEvent ev) {
        try {
            read(ev);
        } catch (final RuntimeException e) {
            lost(ev.getClass().getSimpleName(), e);
        }
    }

    private void lost(final String what, final RuntimeException e) {
        if (++unread <= 3) {
            System.err.println("[stats] " + what + " in turn " + turn + " could not be read, the rest goes on: " + e);
            e.printStackTrace();
        }
    }

    /** Events that failed: for the checks. */
    int unread() {
        return unread;
    }

    private void read(final GameEvent ev) {
        settleArrival();
        if (ev instanceof GameEventTurnBegan t) {
            turnBegan(t);
        } else if (ev instanceof GameEventCardChangeZone z) {
            moved(z);
        } else if (ev instanceof GameEventSpellAbilityCast c) {
            if (c.sa() != null && c.sa().isSpell() && c.sa().getHostCard() != null) {
                final CardView card = c.sa().getHostCard();
                final int by = c.si() == null ? -1 : seat(c.si().getActivatingPlayer());
                final int who = by >= 0 ? by : holder(card);
                controller.put(card.getId(), who);
                write(Kind.CAST, who, card, 0);
            }
        } else if (ev instanceof GameEventLandPlayed l) {
            write(Kind.LAND, seat(l.player()), l.land(), 0);
            if (l.land() != null) {
                controller.put(l.land().getId(), seat(l.player()));
            }
        } else if (ev instanceof GameEventPlayerDamaged d) {
            if (d.amount() > 0 && d.target() != null) {
                final int by = d.source() == null ? -1 : holder(d.source());
                final GameLog.Event hit = write(Kind.HIT, by, d.source(), d.amount());
                hit.q = seat(d.target());
                hit.combat = d.combat();
            }
        } else if (ev instanceof GameEventCardDamaged d) {
            if (d.amount() > 0 && d.source() != null) {
                write(Kind.HIT_CARD, holder(d.source()), d.source(), d.amount());
            }
        } else if (ev instanceof forge.game.event.GameEventZone z) {
            zoneChanged(z);
        } else if (ev instanceof GameEventPlayerLivesChanged l) {
            life.put(seat(l.player()), l.newLives());
        } else if (ev instanceof forge.game.event.GameEventCardStatsChanged s && s.cards() != null) {
            for (final CardView c : s.cards()) {
                if (c != null && face.containsKey(c.getId())) {
                    turned(c, holder(c), 0);
                }
            }
        }
    }

    private void zoneChanged(final forge.game.event.GameEventZone z) {
        final ZoneType zone = z.zoneType();
        final int seat = seat(z.player());
        if (z.card() == null || seat < 0 || zone != ZoneType.Hand && zone != ZoneType.Battlefield
                && zone != ZoneType.Graveyard && zone != ZoneType.Exile) {
            return;
        }
        final Map<Integer, CardView> cards = inZone.computeIfAbsent(zone, k -> new HashMap<>())
                .computeIfAbsent(seat, k -> new HashMap<>());
        if (z.mode() == forge.game.event.EventValueChangeType.Added) {
            cards.put(z.card().getId(), z.card());
        } else if (z.mode() == forge.game.event.EventValueChangeType.Removed) {
            cards.remove(z.card().getId());
        }
    }

    private void writeCounts() {
        for (final int seat : views.keySet()) {
            // Whoever falls takes their cards along: the last thing known is what they had before.
            if (!out.contains(seat)) {
                writeCount(GameLog.Count.HAND, seat, count(ZoneType.Hand, seat));
                writeCount(GameLog.Count.LANDS, seat, lands(seat));
                writeCount(GameLog.Count.GRAVEYARD, seat, count(ZoneType.Graveyard, seat));
                writeCount(GameLog.Count.EXILE, seat, count(ZoneType.Exile, seat));
            }
        }
    }

    private void writeCount(final GameLog.Count what, final int seat, final int n) {
        final Integer before = countWritten.put(what + " " + seat, n);
        if (before == null || before != n) {
            final GameLog.Event e = new GameLog.Event(Kind.COUNT, turn, seat, null, 0, n);
            e.x = what.name();
            log.events.add(e);
        }
    }

    private java.util.Collection<CardView> cards(final ZoneType zone, final int seat) {
        return inZone.getOrDefault(zone, Map.of()).getOrDefault(seat, Map.of()).values();
    }

    /** Without tokens: the engine says that they arrive, but they are gone at once. */
    private int count(final ZoneType zone, final int seat) {
        return (int) cards(zone, seat).stream().filter(c -> !c.isToken() && !tokens.contains(c.getId())).count();
    }

    /** As they are now: an effect can turn anything into a land, or a land into something else. */
    private int lands(final int seat) {
        final Map<Integer, CardView> now = new HashMap<>();
        views.get(seat).getBattlefield().forEach(c -> now.put(c.getId(), c));
        int n = 0;
        for (final CardView c : cards(ZoneType.Battlefield, seat)) {
            final CardView there = now.get(c.getId());
            final boolean known = there != null && there.getCurrentState() != null
                    && there.getCurrentState().getType() != null && !there.getCurrentState().getType().isEmpty();
            n += (known ? there.getCurrentState().isLand() : isLand(c)) ? 1 : 0;
        }
        return n;
    }

    /** By the face it shows: some lands are the back of something else. */
    private boolean isLand(final CardView card) {
        final forge.item.IPaperCard paper = tokens.contains(card.getId()) ? null : paperOf(card);
        if (paper == null) {
            return card.getCurrentState() != null && card.getCurrentState().isLand();
        }
        final forge.card.ICardFace other = paper.getRules().getOtherPart();
        final boolean back = other != null && other.getName().equals(face.get(card.getId()));
        return (back ? other : paper.getRules().getMainPart()).getType().isLand();
    }

    private void turnBegan(final GameEventTurnBegan t) {
        beginPlay(t.turnOwner());
        writeLife();
        writeCounts();
        turn = t.turnNumber();
        log.turns = Math.max(log.turns, turn);
        log.events.add(new GameLog.Event(Kind.TURN, turn, seat(t.turnOwner()), null, 0, 0));
        if (seat(t.turnOwner()) == log.me) {
            log.myTurns++;
        }
    }

    /** The first turn starts: the hand you have is the one you kept. */
    private void beginPlay(final PlayerView first) {
        if (playing) {
            return;
        }
        playing = true;
        final int f = seat(first);
        if (f >= 0 && f < log.seats.size()) {
            log.seats.get(f).first = true;
        }
        hand.forEach((id, name) -> log.events.add(new GameLog.Event(Kind.OPENING, 0, log.me, name, id, 0)));
        leaving.forEach((id, name) -> log.events.add(new GameLog.Event(Kind.BOTTOM, 0, log.me, name, id, 0)));
        for (final Map.Entry<Integer, PlayerView> v : views.entrySet()) {
            life.put(v.getKey(), v.getValue().getLife());
        }
        writeLife();
    }

    private void moved(final GameEventCardChangeZone z) {
        final CardView card = z.card();
        if (card == null) {
            return;
        }
        final ZoneType from = z.from() == null ? null : z.from().zoneType();
        final ZoneType to = z.to() == null ? null : z.to().zoneType();
        if (from == to) {
            return;
        }
        final int before = z.from() == null ? -1 : seat(z.from().player());
        final int after = z.to() == null ? -1 : seat(z.to().player());
        int owner = seat(card.getOwner() != null ? card.getOwner() : card.getController());
        if (owner < 0) {
            // Hands, libraries and graveyards are always of the owner of the card; the battlefield, of who controls it.
            final int sure = after >= 0 && to != ZoneType.Battlefield && to != ZoneType.Stack ? after
                    : before >= 0 && from != ZoneType.Battlefield && from != ZoneType.Stack ? before : -1;
            if (sure >= 0) {
                owners.put(card.getId(), sure);
            }
            owner = owners.containsKey(card.getId()) ? owners.get(card.getId())
                    : after >= 0 ? after : before >= 0 ? before : controller.getOrDefault(card.getId(), -1);
        }
        if (to == ZoneType.Battlefield) {
            controller.put(card.getId(), after >= 0 ? after : owner);
            if (from == null) {
                tokens.add(card.getId());
            }
        }
        final boolean mine = owner == log.me;

        if (!playing) {
            if (mine) {
                beforePlay(card, from, to);
            }
            return;
        }
        if (to == ZoneType.Hand && mine) {
            if (from == ZoneType.Library) {
                arrival = new Arrival(card, turn);
            } else {
                write(Kind.RETURN, owner, card, 0);
            }
        } else if (from == ZoneType.Hand && to == ZoneType.Graveyard && mine) {
            write(Kind.DISCARD, owner, card, 0);
        }
        if (to == ZoneType.Battlefield) {
            write(Kind.ENTER, owner, card, 0);
            face.put(card.getId(), frontOf(card));
            turned(card, owner, 1);
        } else if (from == ZoneType.Battlefield) {
            write(Kind.LEAVE, owner, card, 0).x = to == ZoneType.Graveyard ? "dies"
                    : to == ZoneType.Exile ? "exile" : to == ZoneType.Hand ? "hand" : null;
            face.remove(card.getId());
        } else if (from == ZoneType.Stack && to != ZoneType.Stack && source.isBeingCountered(card)) {
            write(Kind.COUNTERED, owner, card, 0);
        }
    }

    /**
     * Mulligans. The engine says "mulligan" only after the new hand is drawn, so it is read from the cards: a hand that
     * goes back whole was sent back; the ones that go back leaving others in hand went to the bottom.
     */
    private void beforePlay(final CardView card, final ZoneType from, final ZoneType to) {
        if (from == ZoneType.Library && to == ZoneType.Hand) {
            hand.put(card.getId(), nameOf(card));
        } else if (from == ZoneType.Hand && to == ZoneType.Library && hand.containsKey(card.getId())) {
            leaving.put(card.getId(), hand.remove(card.getId()));
            if (hand.isEmpty()) {
                log.mulligans++;
                leaving.forEach((id, name) ->
                        log.events.add(new GameLog.Event(Kind.MULLIGAN, 0, log.me, name, id, log.mulligans)));
                leaving.clear();
            }
        }
        // From the hand to the battlefield before turn one (a Leyline): it was in the opening hand all the same.
    }

    /** Writes it down if a card with two faces shows another one than before. The engine only says that it changed. */
    private void turned(final CardView card, final int seat, final int entering) {
        final forge.item.IPaperCard paper = paperOf(card);
        if (paper == null || paper.getRules().getOtherPart() == null) {
            return;
        }
        final String now = card.getName();
        final boolean isFace = paper.getRules().getMainPart().getName().equals(now)
                || paper.getRules().getOtherPart().getName().equals(now);
        if (isFace && !now.equals(face.put(card.getId(), now))) {
            write(Kind.FLIP, seat, card, entering).x = now;
        }
    }

    private static String frontOf(final CardView card) {
        final forge.item.IPaperCard paper = paperOf(card);
        return paper == null ? "" : paper.getRules().getMainPart().getName();
    }

    /** One event later the engine has already said whether it was a draw. */
    private void settleArrival() {
        final Arrival a = arrival;
        if (a == null) {
            return;
        }
        arrival = null;
        final GameLog.Event e = new GameLog.Event(source.wasDrawn(a.card) ? Kind.DRAW : Kind.FETCH,
                a.turn, log.me, nameOf(a.card), a.card.getId(), 0);
        log.events.add(e);
    }

    private void writeLife() {
        for (final Map.Entry<Integer, Integer> l : life.entrySet()) {
            if (l.getKey() >= 0 && !l.getValue().equals(lifeWritten.put(l.getKey(), l.getValue()))) {
                log.events.add(new GameLog.Event(Kind.LIFE, turn, l.getKey(), null, 0, l.getValue()));
            }
        }
        for (final Map.Entry<Integer, PlayerView> v : views.entrySet()) {
            if (!out.contains(v.getKey()) && v.getValue().getHasLost()) {
                out.add(v.getKey());
                log.events.add(new GameLog.Event(Kind.OUT, turn, v.getKey(), null, 0, 0));
            }
        }
    }

    /** The game is over. {@code left} are the cards still in your hand. */
    public void finish(final Iterable<CardView> left) {
        try {
            end(left);
        } catch (final RuntimeException e) {
            lost("the ending", e);
        }
    }

    private void end(final Iterable<CardView> left) {
        settleArrival();
        writeLife();
        if (playing) {
            writeCounts();
        }
        if (left != null && playing) {
            for (final CardView c : left) {
                write(Kind.LEFT_IN_HAND, log.me, c, 0);
            }
        }
    }

    private GameLog.Event write(final Kind k, final int seat, final CardView card, final int n) {
        final GameLog.Event e = new GameLog.Event(k, turn, seat, card == null ? null : nameOf(card),
                card == null ? 0 : card.getId(), n);
        // Tokens have no name in a deck, but what they do is still theirs: kept, and marked.
        if (card != null && (card.isToken() || tokens.contains(card.getId()))) {
            e.x = "token";
        }
        log.events.add(e);
        return e;
    }

    /** Whose card it is now, as well as it can be known. */
    private int holder(final CardView card) {
        final int known = seat(card.getController());
        return known >= 0 ? known : controller.getOrDefault(card.getId(), seat(card.getOwner()));
    }

    private int seat(final PlayerView p) {
        return p == null ? -1 : seatOf.getOrDefault(p.getId(), -1);
    }

    /**
     * The name of the card as it is in a deck. A double-faced card that has turned over says the name of its back, so
     * the front's is asked for.
     */
    static String nameOf(final CardView card) {
        final forge.item.IPaperCard paper = paperOf(card);
        if (paper != null) {
            return paper.getName();
        }
        final String oracle = card.getOracleName();
        return oracle == null || oracle.isEmpty() ? card.getName() : oracle;
    }

    private static final Map<String, forge.item.IPaperCard> PAPER = new java.util.concurrent.ConcurrentHashMap<>();

    private static final java.util.Set<String> UNKNOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static forge.item.IPaperCard paperOf(final CardView card) {
        // In a replay there may be only the name on the card, which can be another one of the same card.
        final String oracle = card.getOracleName();
        final String name = oracle == null || oracle.isEmpty() ? card.getName() : oracle;
        if (name == null || name.isEmpty() || card.isToken()) {
            return null;
        }
        // Asked first whether it exists: for an unknown name (an effect, for example) the catalogue complains in the log.
        final forge.item.IPaperCard known = PAPER.get(name);
        if (known != null || UNKNOWN.contains(name)) {
            return known;
        }
        final forge.item.IPaperCard c = forge.model.FModel.getMagicDb().getCommonCards().contains(name)
                ? forge.model.FModel.getMagicDb().getCommonCards().getCard(name)
                : forge.model.FModel.getMagicDb().getCommonCards().getUniqueByName(name);
        if (c != null) {
            PAPER.put(name, c);
        } else {
            UNKNOWN.add(name);
        }
        return c;
    }
}
