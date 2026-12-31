package forge.neo.stats;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventGameOutcome;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.gamemodes.net.client.NeoStatsReplayFeed;
import forge.gamemodes.replay.ReplayStore;
import forge.gui.FThreads;
import forge.gui.interfaces.IGuiGame;
import forge.neo.deck.DeckCollections;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoMatchUI;
import forge.trackable.TrackableCollection;
import forge.util.Localizer;

/**
 * Recovers the games of the replays kept by Forge (the last twenty), from before there were statistics.
 *
 * <p>A replay is what a spectator on your side would have received, so it goes through Forge's own network client into
 * a table nobody sees, and {@link GameScribe} writes it down as it does with a live game. What it does not have:
 * <ul>
 *   <li>the deck. It is worked out from the cards seen; when several of yours fit, the player is asked;</li>
 *   <li>the counterspells, and in a few cases whether a card was drawn or searched for: the engine's answer is not in
 *       there, so it goes by how many cards you had drawn.</li>
 * </ul>
 * A replay of another version may not open at all: then it is counted as unreadable and nothing is written.
 */
public final class ReplayImporter {

    /** Two records this close in time are the same game. */
    private static final long SAME_GAME_MS = 5_000;

    /** Goes up when replays start being read better: those read before are read again, if they are still there. */
    static final int READER = 3;

    /** Where the identity of a deck says its format, for those that are not yours. */
    private static final String INCLUDED = "included";

    /** A deck of yours the game could have been played with. */
    public static final class Candidate {
        public final Deck deck;
        public final NeoFormat format;
        /** One you built or saved; if not, it comes with NeoForge or was downloaded. */
        public final boolean mine;
        private java.util.Map<String, Integer> cards;
        private java.util.Map<String, Integer> withSideboard;
        private Set<String> commanders;

        Candidate(final Deck deck, final NeoFormat format, final boolean mine) {
            this.deck = deck;
            this.format = format;
            this.mine = mine;
        }

        private Set<String> commanders() {
            if (commanders == null) {
                commanders = new TreeSet<>();
                deck.getCommanders().forEach(c -> commanders.add(c.getName()));
            }
            return commanders;
        }

        private java.util.Map<String, Integer> cards() {
            if (cards == null) {
                cards = DeckIdentity.cards(deck);
            }
            return cards;
        }

        private java.util.Map<String, Integer> withSideboard() {
            if (withSideboard == null) {
                withSideboard = new java.util.HashMap<>(cards());
                final forge.deck.CardPool pool = deck.get(forge.deck.DeckSection.Sideboard);
                if (pool != null) {
                    pool.forEach(e -> withSideboard.merge(e.getKey().getName(), e.getValue(), Integer::sum));
                }
            }
            return withSideboard;
        }
    }

    /** A game read from a replay, not saved yet. */
    public static final class Found {
        public final GameLog log;
        public final List<Candidate> candidates;

        Found(final GameLog log, final List<Candidate> candidates) {
            this.log = log;
            this.candidates = candidates;
        }

        public boolean needsAnswer() {
            return candidates.size() > 1;
        }
    }

    public static final class Report {
        public final List<Found> found = new ArrayList<>();
        public int already;
        public int unreadable;
        /** Left within the first turns. A replay does not say whether it was a tournament, where that is a defeat. */
        public final List<Found> early = new ArrayList<>();
        /** Not for the statistics, at least for now: puzzles, and games left at once. */
        public int skipped;
    }

    private ReplayImporter() {
    }

    /** How many replays there are whose game is not in the statistics. */
    public static int pending(final Collection<GameLog> known) {
        int n = 0;
        for (final ReplayStore.Info i : ReplayStore.list()) {
            n += isKnown(i.startMillis, known) ? 0 : 1;
        }
        return n;
    }

    /**
     * Reads again the games that an older version of this took from a replay, and saves them. The deck stays: you may
     * have said which one it was. Slow: never from the interface thread.
     */
    public static List<GameLog> refresh(final List<GameLog> games, final GameStore store) {
        final List<GameLog> out = new ArrayList<>(games);
        if (games.stream().noneMatch(ReplayImporter::isOld)) {
            return out;
        }
        final java.util.Map<String, File> files = replays(games);
        for (int i = 0; i < out.size(); i++) {
            final GameLog old = out.get(i);
            final File file = files.get(old.id);
            if (!isOld(old) || file == null) {
                continue;
            }
            try {
                final GameLog again = read(file, old.start);
                if ("live".equals(old.source)) {
                    if (again != null) {
                        complete(old, again);
                    }
                    old.reader = READER;
                    store.save(old);
                } else if (again != null) {
                    again.id = old.id;
                    again.deck = old.deck;
                    again.format = old.format;
                    again.mode = old.mode;
                    store.save(again);
                    out.set(i, again);
                }
            } catch (final IOException | RuntimeException e) {
                System.err.println("[stats] " + file.getName() + " could not be read again: " + e);
            }
        }
        return out;
    }

    private static boolean isOld(final GameLog g) {
        return g.reader < READER && ("replay".equals(g.source) || g.detailed && !g.hasCounts());
    }

    /** Adds to a game recorded live, before these existed, how many cards each one had and which damage was of combat. */
    static void complete(final GameLog live, final GameLog replay) {
        if (live.turns != replay.turns || live.seats.size() != replay.seats.size() || live.me != replay.me) {
            return;
        }
        for (final GameLog.Event e : replay.events) {
            if (e.k == GameLog.Kind.COUNT) {
                live.events.add(e);
            }
        }
        live.events.sort(java.util.Comparator.comparingInt(e -> e.t)); // the rest keeps its order
        final List<GameLog.Event> mine = live.events.stream().filter(e -> e.k == GameLog.Kind.HIT).toList();
        final List<GameLog.Event> theirs = replay.events.stream().filter(e -> e.k == GameLog.Kind.HIT).toList();
        for (int i = 0; i < Math.min(mine.size(), theirs.size()); i++) {
            final GameLog.Event a = mine.get(i);
            final GameLog.Event b = theirs.get(i);
            if (a.t == b.t && a.p == b.p && a.n == b.n && java.util.Objects.equals(a.q, b.q)) {
                a.combat = b.combat;
            }
        }
    }

    /** The replays that can still be watched, by the {@link GameLog#id} of their game. */
    public static java.util.Map<String, File> replays(final Collection<GameLog> known) {
        final java.util.Map<String, File> out = new java.util.HashMap<>();
        final List<ReplayStore.Info> all = ReplayStore.list();
        for (final GameLog g : known) {
            // The closest: quitting at once and starting another leaves two a couple of seconds apart.
            long best = SAME_GAME_MS + 1;
            for (final ReplayStore.Info i : all) {
                final long apart = Math.abs(g.start - i.startMillis);
                if (apart < best) {
                    best = apart;
                    out.put(g.id, i.file);
                }
            }
        }
        return out;
    }

    private static boolean isKnown(final long start, final Collection<GameLog> known) {
        for (final GameLog g : known) {
            if (Math.abs(g.start - start) <= SAME_GAME_MS) {
                return true;
            }
        }
        return false;
    }

    /** Reads every replay whose game is missing. Slow: never from the interface thread. */
    public static Report scan(final Collection<GameLog> known, final java.util.function.IntConsumer progress) {
        final Report r = new Report();
        final List<Candidate> decks = allDecks();
        int done = 0;
        for (final ReplayStore.Info i : ReplayStore.list()) {
            if (isKnown(i.startMillis, known)) {
                r.already++;
            } else {
                try {
                    final GameLog g = read(i.file, i.startMillis);
                    if (g == null) {
                        r.skipped++;
                    } else {
                        final List<Candidate> fit = fitting(g, decks);
                        if (fit.size() == 1) {
                            assign(g, fit.get(0));
                        }
                        if (g.leftEarly) {
                            r.skipped++;
                        }
                        (g.leftEarly ? r.early : r.found).add(new Found(g, fit));
                    }
                } catch (final IOException | RuntimeException e) {
                    r.unreadable++;
                    System.err.println("[stats] " + i.file.getName() + " could not be read: " + e);
                }
            }
            progress.accept(++done);
        }
        return r;
    }

    /** Says which deck it was, and leaves the game ready to be saved. */
    public static void assign(final GameLog g, final Candidate c) {
        final List<String> commanders = g.deck.commanders;
        g.deck = DeckIdentity.describe(c.deck, c.mine ? DeckIdentity.claim(c.deck, c.format)
                : DeckIdentity.byName(c.deck.getName(), INCLUDED));
        g.deck.guessed = true;
        if (g.deck.commanders.isEmpty()) {
            g.deck.commanders = commanders;
        }
        if (c.mine) {
            g.format = c.format.toString(); // an included deck is in several formats, and the replay does not say which
        }
    }

    /** Whether nobody knows yet which deck this game was played with. */
    public static boolean isUnknown(final GameLog g) {
        return "replay".equals(g.source) && g.deck.guessed && g.deck.id.startsWith(DeckIdentity.byName("", "replay"));
    }

    /** The decks it could have been: yours first, then those that come with NeoForge or were downloaded. Slow. */
    public static List<Candidate> candidates(final GameLog g) {
        return isUnknown(g) ? fitting(g, allDecks()) : List.of();
    }

    /**
     * Finds the deck of the games imported without one, when only one can be, and saves them. Included decks are also
     * joined with the games recorded live with them. Slow: never from the interface thread.
     */
    public static void findDecks(final List<GameLog> games, final GameStore store) {
        List<Candidate> decks = null;
        for (final GameLog g : games) {
            if (!isUnknown(g) && !lacksOpponents(g)) {
                continue;
            }
            if (decks == null) {
                decks = allDecks();
            }
            boolean changed = false;
            if (isUnknown(g)) {
                final List<Candidate> fit = fitting(g, decks);
                if (fit.size() == 1) {
                    assign(g, fit.get(0));
                    changed = true;
                }
            }
            if (lacksOpponents(g) && !decks.isEmpty()) {
                LOOKED.add(g.id);
                changed |= findOpponents(g, decks);
            }
            if (changed) {
                try {
                    store.save(g);
                } catch (final IOException e) {
                    System.err.println("[stats] the deck of " + g.id + " could not be saved: " + e);
                }
            }
        }
        final java.util.Map<String, String> live = new java.util.HashMap<>();
        for (final GameLog g : games) {
            if (!g.deck.guessed) {
                live.put(g.deck.name + "|" + g.deck.version, g.deck.id);
            }
        }
        for (final GameLog g : games) {
            if (g.deck.guessed && g.deck.id.startsWith(DeckIdentity.byName("", INCLUDED))) {
                g.deck.id = live.getOrDefault(g.deck.name + "|" + g.deck.version, g.deck.id);
            }
        }
    }

    /** Those looked at since the game was opened: again next time, there may be more decks to compare with. */
    private static final Set<String> LOOKED = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Whether the deck of some opponent is still to be told. With a commander, that says who it was. */
    private static boolean lacksOpponents(final GameLog g) {
        return g.detailed && StatsMode.namesDecks(g.mode) && !LOOKED.contains(g.id)
                && g.opponents().stream().anyMatch(s -> !s.knowsDeck() && s.commanders.isEmpty());
    }

    /** Fewer different cards than these, basic lands apart, could be of anybody. */
    private static final int ENOUGH_CARDS = 4;

    /** Two lists that share this much are the same deck: a copy with a couple of changes, or a slip in one of them. */
    private static final double SAME_DECK = 0.9;

    /**
     * From what each one played; left empty when that does not point to one deck only.
     *
     * @return whether there is anything new to save
     */
    static boolean findOpponents(final GameLog g, final List<Candidate> decks) {
        boolean changed = false;
        for (int i = 0; i < g.seats.size(); i++) {
            final GameLog.Seat s = g.seats.get(i);
            if (i == g.me || s.knowsDeck() || !s.commanders.isEmpty()) {
                continue;
            }
            final java.util.Map<String, Set<Integer>> played = new java.util.HashMap<>();
            for (final GameLog.Event e : g.events) {
                if (e.p == i && e.c != null && (e.k == GameLog.Kind.CAST || e.k == GameLog.Kind.LAND)) {
                    played.computeIfAbsent(e.c, k -> new java.util.HashSet<>()).add(e.i);
                }
            }
            final java.util.Map<String, Integer> seen = new java.util.HashMap<>();
            played.forEach((c, ids) -> seen.put(c, ids.size()));
            List<Candidate> fit = List.of();
            if (seen.keySet().stream().filter(c -> !forge.card.MagicColor.Constant.BASIC_LANDS.contains(c)).count()
                    >= ENOUGH_CARDS) {
                fit = fitting(Set.of(), seen, decks);
            }
            final String name = oneName(fit);
            if (name.isEmpty() && !fit.isEmpty()) {
                System.err.println("[stats] " + g.id + ": " + s.name + " could have played any of these: "
                        + fit.stream().limit(6).map(c -> c.deck.getName()).toList());
            }
            changed |= !name.equals(s.deck);
            s.deck = name;
        }
        return changed;
    }

    /** The name of the deck, if they all are the same one; that of the original before that of a copy of yours. */
    private static String oneName(final List<Candidate> fit) {
        if (fit.isEmpty()) {
            return "";
        }
        final Candidate one = fit.stream().filter(c -> !c.mine).findFirst().orElse(fit.get(0));
        final boolean same = fit.stream().allMatch(c -> c.deck.getName().equals(one.deck.getName())
                || alike(c.cards(), one.cards()) >= SAME_DECK);
        return same ? one.deck.getName() : "";
    }

    /** The part of the bigger list that is also in the other. */
    private static double alike(final java.util.Map<String, Integer> a, final java.util.Map<String, Integer> b) {
        final int shared = a.entrySet().stream().mapToInt(e -> Math.min(e.getValue(), b.getOrDefault(e.getKey(), 0))).sum();
        final int all = Math.max(a.values().stream().mapToInt(n -> n).sum(), b.values().stream().mapToInt(n -> n).sum());
        return all == 0 ? 0 : shared / (double) all;
    }

    private static List<Candidate> allDecks() {
        final List<Candidate> out = new ArrayList<>();
        final Set<Object> stores = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (final NeoFormat f : NeoFormat.values()) {
            if (!DeckCollections.isSupported(f)) {
                continue;
            }
            try {
                // Several formats share a folder: each deck once.
                if (stores.add(f.storage())) {
                    f.storage().forEach(d -> out.add(new Candidate(d, f, true)));
                    for (final String c : DeckCollections.list(f)) {
                        DeckCollections.decks(f, c).forEach(d -> out.add(new Candidate(d, f, true)));
                    }
                }
            } catch (final RuntimeException e) {
                System.err.println("[stats] decks of " + f + ": " + e);
            }
        }
        include(out, NeoFormat.ESTANDAR, NeoFormat::precons);
        include(out, NeoFormat.OLD_SCHOOL, forge.neo.match.OldSchool::decks);
        include(out, NeoFormat.COMMANDER, forge.model.FModel.getDecks()::getCommanderPrecons);
        final Set<Object> types = new java.util.HashSet<>();
        for (final NeoFormat f : NeoFormat.values()) {
            if (DeckCollections.isSupported(f) && types.add(f.getGameType())) {
                include(out, f, () -> forge.neo.deck.NetDecks.cached(f.getGameType()));
            }
        }
        return out;
    }

    private static void include(final List<Candidate> to, final NeoFormat format,
                                final java.util.function.Supplier<? extends Iterable<Deck>> decks) {
        try {
            decks.get().forEach(d -> to.add(new Candidate(d, format, false)));
        } catch (final RuntimeException e) {
            System.err.println("[stats] included decks of " + format + ": " + e);
        }
    }

    /**
     * The decks that have every card you were seen with, and the same commander. The sideboard only counts if no deck
     * fits without it, and the same list twice is one deck: yours, if one of them is.
     */
    private static List<Candidate> fitting(final GameLog g, final List<Candidate> decks) {
        if (g.deck.cards.isEmpty()) {
            return List.of();
        }
        return fitting(new TreeSet<>(g.deck.commanders), g.deck.cards, decks);
    }

    private static List<Candidate> fitting(final Set<String> commanders, final java.util.Map<String, Integer> seen,
                                           final List<Candidate> decks) {
        final java.util.Map<String, Candidate> main = new LinkedHashMap<>();
        final java.util.Map<String, Candidate> side = new LinkedHashMap<>();
        for (final Candidate c : decks) {
            if (!c.commanders().equals(commanders)) {
                continue;
            }
            if (covers(c.cards(), seen)) {
                main.putIfAbsent(DeckIdentity.fingerprint(c.cards()), c);
            } else if (covers(c.withSideboard(), seen)) {
                side.putIfAbsent(DeckIdentity.fingerprint(c.cards()), c);
            }
        }
        return new ArrayList<>((main.isEmpty() ? side : main).values());
    }

    private static boolean covers(final java.util.Map<String, Integer> deck, final java.util.Map<String, Integer> seen) {
        return seen.entrySet().stream().allMatch(e -> deck.getOrDefault(e.getKey(), 0) >= e.getValue());
    }

    /**
     * Reads one replay. The deck is left as the cards that were seen.
     *
     * @return null if it is not a game for the statistics
     */
    public static GameLog read(final File file, final long start) throws IOException {
        final Listener listener = new Listener(start);
        final int lasted = NeoStatsReplayFeed.run(file, asGui(listener));
        // Everything is applied on the interface thread, in order: once this passes, the rest has.
        final CountDownLatch applied = new CountDownLatch(1);
        FThreads.invokeInEdtLater(applied::countDown);
        try {
            if (!applied.await(60, TimeUnit.SECONDS)) {
                throw new IOException("timed out");
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
        return listener.close(lasted);
    }

    /** Only what builds the game gets through; prompts, sounds and the rest of the table are ignored. */
    private static final Set<String> LET_THROUGH = Set.of("setGameView", "getGameView", "applyDelta", "openView",
            "setNetGame", "isNetGame", "handleGameEvent", "handleGameEvents", "hashCode", "equals", "toString");

    private static IGuiGame asGui(final Listener to) {
        return (IGuiGame) Proxy.newProxyInstance(ReplayImporter.class.getClassLoader(), new Class<?>[] {IGuiGame.class},
                (proxy, m, args) -> {
                    if (LET_THROUGH.contains(m.getName())) {
                        try {
                            return m.invoke(to, args);
                        } catch (final InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
                    final Class<?> r = m.getReturnType();
                    return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : null;
                });
    }

    private static final class Listener extends NeoMatchUI implements GameScribe.Source {
        private final GameLog log = new GameLog();
        private GameScribe scribe;
        private PlayerView me;
        private List<PlayerView> seats = List.of();
        private boolean ended;
        private boolean playing;
        private int drawnBefore;
        private int drawsLeft;
        private RuntimeException broken;

        Listener(final long start) {
            super(Mode.AUTO_PLAY, false);
            log.id = "r" + Long.toHexString(start);
            log.start = start;
            log.source = "replay";
            log.reader = READER;
        }

        @Override
        public void openView(final TrackableCollection<PlayerView> mine) {
            final GameView gv = getGameView();
            if (gv == null || mine == null || mine.isEmpty() || scribe != null) {
                return;
            }
            me = mine.iterator().next();
            seats = new ArrayList<>();
            for (final PlayerView p : gv.getPlayers()) {
                if (p.getId() == me.getId()) {
                    log.me = seats.size();
                    me = p;
                }
                seats.add(p);
                final GameLog.Seat s = new GameLog.Seat();
                s.name = p.getName();
                log.seats.add(s);
            }
            final GameType type = gv.getGameType();
            log.format = String.valueOf(type);
            log.mode = type == GameType.Quest ? StatsMode.QUEST
                    : type == GameType.PlanarConquest ? StatsMode.CONQUEST
                    : type == GameType.Draft || type == GameType.Sealed || type == GameType.CommanderDraft
                    ? StatsMode.LIMITED : StatsMode.NORMAL;
            scribe = new GameScribe(log, seats, this);
        }

        @Override
        public void handleGameEvent(final GameEvent event) {
            handleGameEvents(List.of(event));
        }

        @Override
        public void handleGameEvents(final List<GameEvent> events) {
            if (scribe == null || broken != null) {
                return;
            }
            try {
                countDraws(events);
                for (final GameEvent e : events) {
                    if (e instanceof GameEventGameOutcome o) {
                        outcome(o);
                    } else if (!ended) {
                        scribe.receive(e);
                    }
                }
            } catch (final RuntimeException e) {
                broken = e;
            }
        }

        /**
         * The batch arrives with the table as it was at its end. How many cards you have drawn this turn says how many
         * of those that reached your hand in it were draws.
         */
        private void countDraws(final List<GameEvent> events) {
            int arrived = 0;
            boolean newTurn = false;
            for (final GameEvent e : events) {
                if (e instanceof GameEventTurnBegan) {
                    playing = true;
                    newTurn = true;
                } else if (playing && e instanceof GameEventCardChangeZone z && z.from() != null && z.to() != null
                        && z.from().zoneType() == ZoneType.Library && z.to().zoneType() == ZoneType.Hand
                        && z.to().player() != null && z.to().player().getId() == me.getId()) {
                    arrived++;
                }
            }
            final int now = me.getNumDrawnThisTurn();
            // The count starts again every turn; a batch across two turns cannot be told apart, so they are draws.
            drawsLeft = newTurn && now < arrived ? arrived : now >= drawnBefore ? now - drawnBefore : now;
            drawnBefore = now;
        }

        @Override
        public boolean wasDrawn(final CardView card) {
            return drawsLeft-- > 0;
        }

        @Override
        public boolean isBeingCountered(final CardView card) {
            return false; // not in the recording
        }

        private void outcome(final GameEventGameOutcome o) {
            if (ended) {
                return;
            }
            ended = true;
            scribe.finish(me.getHand());
            log.turns = Math.max(log.turns, o.lastTurnNumber());
            if (o.winners() == null) {
                // Recorded before Forge changed this event (30-12-2026): it says nobody won, which is not a draw.
                broken = new IllegalStateException("recorded by another version: it does not say who won");
                return;
            }
            // Several in teams.
            final Set<String> winners = new java.util.HashSet<>();
            o.winners().forEach(w -> winners.add(w.getName()));
            final String quit = Localizer.getInstance().getMessage("lblConceded");
            boolean conceded = false;
            for (final String s : o.outcomeStrings()) {
                conceded |= s.startsWith(me.getName()) && s.contains(quit);
            }
            log.result = winners.isEmpty() ? GameLog.Result.DRAW
                    : winners.contains(me.getName()) ? GameLog.Result.WON
                    : conceded ? GameLog.Result.CONCEDED : GameLog.Result.LOST;
            for (final GameLog.Seat s : log.seats) {
                s.won = winners.contains(s.name);
            }
        }

        GameLog close(final int lasted) throws IOException {
            if (broken != null) {
                throw new IOException(broken);
            }
            if (scribe == null) {
                throw new IOException("no game inside");
            }
            if (!ended) {
                throw new IOException("the recording has no ending");
            }
            if (getGameView().getGameType() == GameType.Puzzle) {
                return null;
            }
            log.leftEarly = log.result == GameLog.Result.CONCEDED && log.myTurns <= GameRecorder.IGNORE_QUIT_TURNS;
            log.end = log.start + lasted;
            for (int i = 0; i < seats.size(); i++) {
                final List<CardView> commanders = seats.get(i).getCommanders();
                if (commanders != null) {
                    for (final CardView c : commanders) {
                        log.seats.get(i).commanders.add(GameScribe.nameOf(c));
                    }
                }
            }
            seenDeck();
            return log;
        }

        /** Until a deck is chosen: the cards of yours that showed up. */
        private void seenDeck() {
            final Map<String, Set<Integer>> seen = new LinkedHashMap<>();
            for (final GameLog.Event e : log.events) {
                if (e.p == log.me && e.c != null
                        && (e.k == GameLog.Kind.OPENING || e.k == GameLog.Kind.DRAW || e.k == GameLog.Kind.MULLIGAN)) {
                    seen.computeIfAbsent(e.c, k -> new TreeSet<>()).add(e.i);
                }
                if (e.k == GameLog.Kind.LAND && e.p == log.me && !log.deck.lands.contains(e.c)) {
                    log.deck.lands.add(e.c);
                }
            }
            seen.forEach((name, ids) -> log.deck.cards.put(name, ids.size()));
            log.deck.commanders = new ArrayList<>(log.mySeat().commanders);
            log.deck.commanders.forEach(c -> log.deck.cards.putIfAbsent(c, 1));
            log.deck.guessed = true;
            DeckIdentity.findLands(log.deck);
            log.deck.name = log.deck.commanders.isEmpty() ? "Unknown deck" : String.join(" + ", log.deck.commanders);
            log.deck.id = DeckIdentity.byName(log.deck.name, "replay");
        }
    }
}
