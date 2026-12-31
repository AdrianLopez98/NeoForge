package forge.neo.stats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import com.google.common.eventbus.Subscribe;

import forge.StaticData;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameOutcome;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventGameOutcome;
import forge.game.player.GameLossReason;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.neo.NeoSettings;
import forge.neo.match.NeoFormat;

/**
 * Writes down every game you play, for the statistics.
 *
 * <p>It is attached in {@code NeoMatchUI.openView}, where every game of every mode goes through, and it only watches:
 * it changes nothing of the game, and whatever fails in here is said in the log and forgotten. A game must never break
 * because of its statistics.
 *
 * <p>Left out: watching the AI play, replays, and tables with several people on this computer (whose would it be?).
 */
public final class GameRecorder {

    /**
     * Quit a casual game within your first turns and it never happened: a bad hand or a wrong deck is not a defeat.
     * Where the result counts for something (a tournament, a draft, Quest...) it is one, however soon.
     */
    public static final int IGNORE_QUIT_TURNS = 2;

    /** Only to not record a game twice. Without the recorder: it holds the game, and the game would never be let go. */
    private static final Set<Game> RECORDED = Collections.newSetFromMap(new WeakHashMap<>());

    private final Game game;
    private final Player me;
    private final GameLog log = new GameLog();
    private final GameScribe scribe;
    private final boolean mayIgnore;
    private final BooleanSupplier restarting;
    private boolean closed;
    /** Nanoseconds spent on the thread of the game: to start, reading events, and the longest of them. */
    private long starting;
    private long reading;
    private long longest;
    private int events;

    /**
     * Starts recording, if it is a game to be recorded and is not being recorded already.
     *
     * @param me     your player
     * @param mode   which part of NeoForge it belongs to (NORMAL, QUEST...)
     * @param format the format if the mode knows it, or null
     * @param chosen your deck before any sideboarding, or null if it is the one in play
     * @param restarting if you are leaving to start the same game again: that is not a defeat, as in {@code DeckRecord}
     */
    public static void attach(final Game game, final Player me, final String mode, final NeoFormat format,
                              final Deck chosen, final BooleanSupplier restarting) {
        if (game == null || me == null || !enabled()) {
            return;
        }
        try {
            synchronized (RECORDED) {
                if (!RECORDED.add(game)) {
                    return;
                }
                final long t0 = System.nanoTime();
                final GameRecorder r = new GameRecorder(game, me, mode, format, chosen, restarting);
                r.starting = System.nanoTime() - t0;
                game.subscribeToEvents(r);
            }
        } catch (final RuntimeException e) {
            System.err.println("[stats] this game will not be recorded: " + e);
        }
    }

    /** The player's switch (Settings). Off, nothing is written: neither the game nor the mark in the deck. */
    public static boolean enabled() {
        return NeoSettings.getBool(NeoSettings.RECORD_STATS, true);
    }

    private GameRecorder(final Game game, final Player me, final String mode, final NeoFormat format,
                         final Deck chosen, final BooleanSupplier restarting) {
        this.game = game;
        this.me = me;
        this.mayIgnore = StatsMode.casual(mode);
        this.restarting = restarting;
        log.id = UUID.randomUUID().toString().substring(0, 8);
        log.start = System.currentTimeMillis();
        log.mode = mode;
        log.format = format != null ? format.toString() : String.valueOf(game.getRules().getGameType());
        log.smoothedHands = StaticData.instance().getFilteredHandsEnabled();
        final Deck deck = me.getRegisteredPlayer().getDeck();
        final Deck whole = chosen != null ? chosen : deck;
        log.deck = DeckIdentity.describe(deck, StatsMode.withYourDeck(mode)
                ? DeckIdentity.claim(whole, format) : DeckIdentity.of(whole, mode));
        log.deck.name = whole.getName() == null ? "" : whole.getName();
        // Its cards are those of this game; its version, that of the deck: sideboarding is not changing the deck.
        log.deck.version = DeckIdentity.fingerprint(DeckIdentity.cards(whole));

        final List<PlayerView> seats = new ArrayList<>();
        for (final Player p : game.getRegisteredPlayers()) {
            if (p == me) {
                log.me = seats.size();
            }
            seats.add(p.getView());
            final GameLog.Seat s = new GameLog.Seat();
            s.name = p.getName();
            final Deck theirs = p.getRegisteredPlayer() == null ? null : p.getRegisteredPlayer().getDeck();
            if (theirs != null) {
                theirs.getCommanders().forEach(c -> s.commanders.add(c.getName()));
                if (p != me && StatsMode.namesDecks(mode)) {
                    s.deck = theirs.getName() == null ? "" : theirs.getName();
                }
            }
            log.seats.add(s);
        }
        scribe = new GameScribe(log, seats, new Live());
    }

    @Subscribe
    public void receive(final GameEvent ev) {
        final long t0 = System.nanoTime();
        try {
            synchronized (this) {
                if (closed) {
                    return;
                }
                if (ev instanceof GameEventGameOutcome) {
                    closed = true;
                    finish();
                } else {
                    scribe.receive(ev);
                }
            }
        } catch (final RuntimeException e) {
            System.err.println("[stats] THIS GAME WAS NOT WRITTEN: " + e);
            e.printStackTrace();
        }
        final long took = System.nanoTime() - t0;
        reading += took;
        longest = Math.max(longest, took);
        events++;
    }

    private void finish() {
        final List<CardView> left = new ArrayList<>();
        try {
            for (final Card c : me.getCardsIn(ZoneType.Hand)) {
                left.add(c.getView());
            }
        } catch (final RuntimeException e) {
            System.err.println("[stats] the hand at the end could not be read: " + e);
        }
        scribe.finish(left);
        log.end = System.currentTimeMillis();
        log.turns = Math.max(log.turns, game.getPhaseHandler().getTurn());
        log.result = resultOf(game, me);
        for (int i = 0; i < log.seats.size(); i++) {
            log.seats.get(i).won = hasWon(game.getRegisteredPlayers().get(i));
        }
        if (log.result == GameLog.Result.CONCEDED && restarting != null && restarting.getAsBoolean()) {
            System.out.println("[stats] started again: not counted");
            return;
        }
        if (mayIgnore && log.result == GameLog.Result.CONCEDED && log.myTurns <= IGNORE_QUIT_TURNS) {
            System.out.println("[stats] left in turn " + log.myTurns + ": not counted");
            return;
        }
        System.out.printf(java.util.Locale.ROOT, "[stats] recording cost the game %.1f ms over %d events (longest %.1f ms), and %.1f ms to start%n",
                reading / 1e6, events, longest / 1e6, starting / 1e6);
        GameStore.mine().saveLater(log);
    }

    static GameLog.Result resultOf(final Game game, final Player me) {
        if (hasWon(me)) {
            return GameLog.Result.WON;
        }
        final GameOutcome o = game.getOutcome();
        boolean somebody = false;
        boolean ally = false;
        for (final Player p : game.getRegisteredPlayers()) {
            if (hasWon(p)) {
                somebody = true;
                ally |= p != me && me.getTeam() >= 0 && !me.isOpponentOf(p);
            }
        }
        final boolean quit = me.getOutcome() != null && me.getOutcome().lossState == GameLossReason.Conceded;
        if (ally && !quit) {
            return GameLog.Result.WON; // in teams the team wins, even if you had fallen
        }
        if (quit) {
            return GameLog.Result.CONCEDED;
        }
        return o == null || o.isDraw() || !somebody ? GameLog.Result.DRAW : GameLog.Result.LOST;
    }

    private static boolean hasWon(final Player p) {
        return p.getOutcome() != null && p.getOutcome().hasWon();
    }

    /** The answers when the game is right here. */
    private final class Live implements GameScribe.Source {
        @Override
        public boolean wasDrawn(final CardView card) {
            final Card c = game.findById(card.getId());
            return c == null || c.getDrawnThisTurn();
        }

        /**
         * While something resolves, any OTHER card that leaves the stack is being taken off by it: the same reading as
         * {@code GameStats}, since the engine has no event for countering.
         */
        @Override
        public boolean isBeingCountered(final CardView card) {
            if (!game.getStack().isResolving()) {
                return false;
            }
            // Not peekAbility(): what resolves may have left the stack already, and with nothing under it that fails.
            final SpellAbility by = game.getStack().getResolvingAbility();
            return by != null && by.getHostCard() != null && by.getHostCard().getId() != card.getId();
        }
    }
}
