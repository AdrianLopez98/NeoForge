package forge.neo.stats;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.common.eventbus.Subscribe;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameLogEntryType;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventLandPlayed;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.game.zone.ZoneView;
import forge.gamemodes.replay.ReplayStore;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.stats.GameLog.Kind;
import forge.neo.stats.GameLog.Result;
import forge.trackable.TrackableProperty;

/**
 * <b>The automated tests of the statistics.</b> For developers only: nothing in here runs while you play.
 *
 * <p>Like the other checkers of this project ({@code deckcheck}, {@code draftcheck}...), it is started from the command
 * line, without a window, and fails if any test does:
 * <ul>
 *   <li>{@code statscheck quick}: made-up games whose right numbers are known. Run it after every change;</li>
 *   <li>{@code statscheck games}: real Commander games, compared with a separate count of the same game and with the
 *       same game read back from its replay;</li>
 *   <li>{@code statscheck match}: a best of three;</li>
 *   <li>{@code statscheck flips}: commanders with two faces;</li>
 *   <li>{@code statscheck quits}: which games count when you give up;</li>
 *   <li>{@code statscheck ai}: the AI in both chairs, for what the automatic player does not do;</li>
 *   <li>{@code statscheck}: all of them.</li>
 * </ul>
 * The statistics are written to a temporary folder, so the player's own are not touched.
 */
public final class StatsCheck {

    private static int good;
    private static int bad;

    private StatsCheck() {
    }

    /**
     * Runs the tests, and throws an exception at the end if any of them failed.
     *
     * @param part which ones, see above; anything else runs them all. {@code sample} tests nothing: it writes invented
     *             games to look at the screen with (see {@link StatsSample})
     * @param how  only for {@code sample}: how many games
     */
    public static void run(final String part, final String how) {
        if ("sample".equals(part)) {
            try {
                StatsSample.write(Integer.parseInt(how));
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
        good = 0;
        bad = 0;
        try {
            final File dir = Files.createTempDirectory("neo-stats").toFile();
            System.setProperty("neo.stats.dir", dir.getPath());
            if (!List.of("games", "match", "ai", "quits", "flips").contains(part)) {
                mulligans();
                survives();
                drawsAndTutors();
                sums();
                files(new File(dir, "files"));
                decks();
                modes();
            }
            final boolean everything = !List.of("quick", "games", "match", "ai", "quits", "flips").contains(part);
            if (everything || "games".equals(part)) {
                realGames(dir);
            }
            if (everything || "match".equals(part)) {
                matches(dir);
            }
            if (everything || "flips".equals(part)) {
                flips(dir);
            }
            if (everything || "quits".equals(part)) {
                quits(dir);
            }
            if (everything || "ai".equals(part)) {
                aiGames(dir);
            }
        } catch (final IOException e) {
            check(false, "temporary folder: " + e);
        } finally {
            System.clearProperty("neo.stats.dir");
            System.clearProperty("neo.stats.force");
        }
        System.out.printf("%n  %d good, %d bad%n", good, bad);
        if (bad > 0) {
            throw new IllegalStateException(bad + " statistics check(s) failed");
        }
    }

    // --- made-up games -------------------------------------------------

    /** A table of two, with your library and hand, that says what the engine would. */
    private static final class Bench implements GameScribe.Source {
        final PlayerView me = new PlayerView(0, null);
        final PlayerView foe = new PlayerView(1, null);
        final GameLog log = new GameLog();
        final GameScribe scribe;
        boolean drawn = true;

        Bench() {
            log.seats.add(new GameLog.Seat());
            log.seats.add(new GameLog.Seat());
            scribe = new GameScribe(log, List.of(me, foe), this);
        }

        CardView card(final int id, final String name) {
            final CardView c = new CardView(id, null, name);
            c.set(TrackableProperty.Owner, me);
            c.set(TrackableProperty.Controller, me);
            return c;
        }

        void move(final CardView c, final ZoneType from, final ZoneType to) {
            scribe.receive(new GameEventCardChangeZone(c, new ZoneView(me, from), new ZoneView(me, to), null));
        }

        @Override
        public boolean wasDrawn(final CardView card) {
            return drawn;
        }

        @Override
        public boolean isBeingCountered(final CardView card) {
            if (breaks) {
                throw new IllegalStateException("on purpose, for the check");
            }
            return false;
        }

        boolean breaks;
    }

    /** An event that cannot be read costs that event, not the game. */
    private static void survives() {
        final Bench b = new Bench();
        b.scribe.receive(new GameEventTurnBegan(b.me, 1));
        b.breaks = true;
        b.move(b.card(1, "Alpha"), ZoneType.Stack, ZoneType.Graveyard);
        b.scribe.receive(new GameEventLandPlayed(b.me, b.card(9, "Land")));
        b.scribe.receive(new GameEventTurnBegan(b.foe, 2));
        b.scribe.finish(List.of(b.card(2, "Beta")));
        final Map<Kind, Integer> n = count(b.log);
        check(b.scribe.unread() == 1 && n.getOrDefault(Kind.LAND, 0) == 1 && b.log.turns == 2
                && n.getOrDefault(Kind.LEFT_IN_HAND, 0) == 1, "an event that breaks does not stop the recording");
    }

    private static void mulligans() {
        System.out.println("  Mulligans");
        final Bench b = new Bench();
        final List<CardView> cards = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            cards.add(b.card(i + 1, "Card " + (i + 1)));
        }
        cards.subList(0, 7).forEach(c -> b.move(c, ZoneType.Library, ZoneType.Hand));
        cards.subList(0, 7).forEach(c -> b.move(c, ZoneType.Hand, ZoneType.Library));
        // The new hand shares a card with the old one, and one of them goes to the bottom.
        cards.subList(6, 13).forEach(c -> b.move(c, ZoneType.Library, ZoneType.Hand));
        b.move(cards.get(6), ZoneType.Hand, ZoneType.Library);
        b.scribe.receive(new GameEventTurnBegan(b.foe, 1));
        final Map<Kind, Integer> n = count(b.log);
        check(b.log.mulligans == 1, "one mulligan counted: " + b.log.mulligans);
        check(n.getOrDefault(Kind.MULLIGAN, 0) == 7, "seven cards sent back: " + n.get(Kind.MULLIGAN));
        check(n.getOrDefault(Kind.OPENING, 0) == 6, "six kept: " + n.get(Kind.OPENING));
        check(n.getOrDefault(Kind.BOTTOM, 0) == 1, "one to the bottom: " + n.get(Kind.BOTTOM));
        check(b.log.seats.get(1).first && !b.log.seats.get(0).first, "the opponent went first");
        check(b.log.myTurns == 0, "their turn is not yours");
    }

    private static void drawsAndTutors() {
        System.out.println("  Drawing is not searching");
        final Bench b = new Bench();
        b.scribe.receive(new GameEventTurnBegan(b.me, 1));
        b.move(b.card(1, "Alpha"), ZoneType.Library, ZoneType.Hand);
        b.scribe.receive(new GameEventLandPlayed(b.me, b.card(9, "Land")));
        b.drawn = false;
        b.move(b.card(2, "Beta"), ZoneType.Library, ZoneType.Hand);
        b.scribe.finish(List.of(b.card(2, "Beta")));
        b.log.deck.cards.put("Alpha", 1);
        b.log.deck.cards.put("Beta", 1);
        b.log.deck.cards.put("Gamma", 1);
        b.log.result = Result.WON;
        final List<CardStats> s = CardStats.of(List.of(b.log));
        check(of(s, "Alpha").timesDrawn == 1 && of(s, "Alpha").timesFetched == 0, "a draw is a draw");
        check(of(s, "Beta").timesDrawn == 0 && of(s, "Beta").timesFetched == 1, "a tutored card is not");
        check(of(s, "Beta").timesLeftInHand == 1, "and it was left in hand");
        check(of(s, "Gamma").neverSeen.games() == 1, "the third one never showed up");
        check(b.log.events.stream().anyMatch(e -> e.k == Kind.LAND && "Land".equals(e.c)), "the land was played");
    }

    private static void sums() {
        System.out.println("  Sums");
        final long day = 86_400_000L;
        final List<GameLog> games = new ArrayList<>();
        final Result[] results = {Result.WON, Result.LOST, Result.DRAW, Result.CONCEDED, Result.WON, Result.WON};
        for (int i = 0; i < results.length; i++) {
            final GameLog g = game("A", results[i], day * (1 + i / 2) + 13 * 3_600_000L);
            if (i >= 3) {
                g.deck.version = "two";
                g.deck.cards.put("New card", 1);
            }
            games.add(g);
        }
        final Overview o = new Overview(games, ZoneId.of("UTC"));
        check(o.tally.games() == 6 && o.tally.won() == 3 && o.tally.lost() == 2 && o.tally.draws() == 1,
                "6 games: 3 won, 2 lost (one by quitting), 1 draw");
        check(o.streak == 2 && o.bestStreak == 2, "two wins in a row");
        check(o.days.size() == 3 && o.partOfDay[2] == 6, "three days, all in the afternoon");
        final DeckStats d = DeckStats.of(games).get(0);
        check(d.versions.size() == 2 && d.versions.get(1).firstGame == 3
                && d.versions.get(1).added.equals(List.of("New card")), "the change of the deck is seen, in game 4");
        check(Overview.rolling(games, 3).size() == 4, "win rate over the last three");
        final Tally none = new Tally();
        check(none.percent() == 0 && none.interval()[1] == 1, "no games, no division by zero");
        final Tally all = new Tally();
        for (int i = 0; i < 5; i++) {
            all.add(true, false);
        }
        check(all.interval()[0] > 0.5 && all.interval()[0] < 0.6 && !all.enough(),
                "5 of 5 is not a sure 100%: from " + Math.round(all.interval()[0] * 100) + "%");
        check(CardStats.own(9, 4) == 3 && CardStats.own(8, 4) == 2 && CardStats.own(0, 4) == 0,
                "turn 9 at a table of four is your third");
        turns();
    }

    /** Whose turn it was, and the game told turn by turn. */
    private static void turns() {
        System.out.println("  Turn by turn");
        final GameLog g = game("T", Result.WON, 1_700_000_300_000L);
        g.seats.add(new GameLog.Seat()); // three players; the second one starts and the third falls in turn 5
        g.seats.get(1).first = true;
        g.turns = 9;
        g.events.add(new GameLog.Event(Kind.LIFE, 0, 1, null, 0, 40));
        g.events.add(new GameLog.Event(Kind.DRAW, 3, 0, "Old card", 1, 0));
        g.events.add(new GameLog.Event(Kind.CAST, 3, 0, "Old card", 1, 0));
        g.events.add(new GameLog.Event(Kind.ENTER, 3, 0, "Old card", 1, 0));
        g.events.add(new GameLog.Event(Kind.ENTER, 3, 0, "Zombie", 8, 0));
        g.events.add(new GameLog.Event(Kind.ENTER, 3, 0, "Zombie", 9, 0));
        for (int i = 0; i < 2; i++) {
            final GameLog.Event hit = new GameLog.Event(Kind.HIT, 3, 0, "Zombie", 8 + i, 2);
            hit.q = 1;
            g.events.add(hit);
        }
        g.events.add(new GameLog.Event(Kind.LIFE, 3, 1, null, 0, 36));
        g.events.add(new GameLog.Event(Kind.OUT, 5, 2, null, 0, 0));
        final TurnOrder o = TurnOrder.of(g);
        final StringBuilder owners = new StringBuilder();
        for (int t = 1; t <= 9; t++) {
            owners.append(o.owner(t)).append('.').append(o.round(t)).append(' ');
        }
        check(owners.toString().equals("1.1 2.1 0.1 1.2 2.2 0.2 1.3 0.3 1.4 "), "who is out has no more turns: " + owners);
        g.events.add(new GameLog.Event(Kind.LAND, 7, 0, "Forest", 5, 0)); // an extra turn
        check(TurnOrder.of(g).owner(7) == 0 && TurnOrder.of(g).owner(8) == 1, "an extra turn is seen by its land");
        final TurnStory.Turn t = TurnStory.of(g).get(2);
        check(t.owner == 0 && t.count(0, TurnStory.What.CAST) == 1 && t.items(0, TurnStory.What.ENTERED).size() == 1
                && t.count(0, TurnStory.What.ENTERED) == 2, "what is cast and enters is told once; two Zombies, in one line");
        check(t.damage(0) == 4 && t.items(0, TurnStory.What.HIT).get(0).target == 1
                && java.util.Arrays.equals(t.life.get(1), new int[] {40, 36}), "4 damage, from 40 to 36");
        twoNames();
        texts();
        commanderMoments();
        becomesLand();
        enteredForAnother();
        includedDecks();
        faced();
    }

    /** A replay of a deck that comes with NeoForge: from the cards seen in some eight turns, which deck it was. */
    private static void includedDecks() {
        final List<Deck> all = new ArrayList<>(NeoFormat.precons());
        final java.util.Random rnd = new java.util.Random(7);
        final long t0 = System.nanoTime();
        int one = 0;
        int right = 0;
        int asked = 0;
        final List<GameLog> games = new ArrayList<>();
        final List<Deck> played = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            final Deck d = all.get(rnd.nextInt(all.size()));
            final List<forge.item.PaperCard> cards = new ArrayList<>(d.getMain().toFlatList());
            Collections.shuffle(cards, rnd);
            final GameLog g = game("inc" + i, Result.WON, System.currentTimeMillis());
            g.id = "inc" + i;
            g.source = "replay";
            g.deck = new GameLog.DeckRef();
            g.deck.name = "Unknown deck";
            g.deck.id = DeckIdentity.byName(g.deck.name, "replay");
            g.deck.guessed = true;
            cards.subList(0, Math.min(15, cards.size())).forEach(c -> g.deck.cards.merge(c.getName(), 1, Integer::sum));
            games.add(g);
            played.add(d);
        }
        for (int i = 0; i < 40; i++) {
            final GameLog g = games.get(i);
            final String version = DeckIdentity.fingerprint(DeckIdentity.cards(played.get(i)));
            final List<ReplayImporter.Candidate> fit = i < 6 ? ReplayImporter.candidates(g) : List.of();
            if (i < 6) {
                asked += fit.stream().anyMatch(c -> DeckIdentity.fingerprint(DeckIdentity.cards(c.deck)).equals(version))
                        ? 1 : 0;
            }
        }
        final java.io.File tmp = new java.io.File(System.getProperty("java.io.tmpdir"), "neo-stats-included-" + System.nanoTime());
        ReplayImporter.findDecks(games, new GameStore(tmp));
        for (int i = 0; i < 40; i++) {
            if (!ReplayImporter.isUnknown(games.get(i))) {
                one++;
                right += games.get(i).deck.version.equals(DeckIdentity.fingerprint(DeckIdentity.cards(played.get(i))))
                        ? 1 : 0;
            }
        }
        final int saved = new GameStore(tmp).load().size();
        forge.util.FileUtil.deleteDirectory(tmp);
        check(asked == 6, "the deck played is always among those offered: " + asked + " of 6");
        check(one >= 30 && right == one, "included decks found from 15 cards: " + one + " of 40, right: " + right
                + "  (" + (System.nanoTime() - t0) / 1_000_000 + " ms)");
        check(saved == one, "and they stay found: " + saved);
        // Joined with the games of the same deck recorded live.
        final GameLog known = games.stream().filter(g -> !ReplayImporter.isUnknown(g)).findFirst().orElseThrow();
        final GameLog live = game("live", Result.WON, 5);
        live.deck = new GameLog.DeckRef();
        live.deck.name = known.deck.name;
        live.deck.version = known.deck.version;
        live.deck.id = DeckIdentity.byName(known.deck.name, "PREMODERN");
        ReplayImporter.findDecks(new ArrayList<>(List.of(known, live)), new GameStore(tmp));
        check(known.deck.id.equals(live.deck.id), "one history with the games recorded live");
    }

    /** Whom you faced: from the cards they played when nobody wrote it down, and commanders apart from decks. */
    private static void faced() {
        final List<Deck> all = new ArrayList<>(NeoFormat.precons());
        final java.util.Random rnd = new java.util.Random(11);
        final List<GameLog> games = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            final Deck d = all.get(rnd.nextInt(all.size()));
            final List<forge.item.PaperCard> cards = new ArrayList<>(d.getMain().toFlatList());
            Collections.shuffle(cards, rnd);
            final GameLog g = game("faced" + i, Result.WON, System.currentTimeMillis());
            g.id = "faced" + i;
            g.me = 0;
            g.detailed = true;
            g.seats.clear();
            g.seats.add(new GameLog.Seat());
            g.seats.add(new GameLog.Seat());
            g.seats.get(1).name = "Rita";
            g.events.clear();
            for (int c = 0; c < Math.min(i == 0 ? 2 : 14, cards.size()); c++) {
                g.events.add(new GameLog.Event(Kind.CAST, 1 + c, 1, cards.get(c).getName(), c, 0));
            }
            games.add(g);
            names.add(d.getName());
        }
        final File tmp = new File(System.getProperty("java.io.tmpdir"), "neo-stats-faced-" + System.nanoTime());
        ReplayImporter.findDecks(games, new GameStore(tmp));
        int told = 0;
        int wrong = 0;
        for (int i = 0; i < 40; i++) {
            final GameLog.Seat s = games.get(i).seats.get(1);
            told += s.knowsDeck() ? 1 : 0;
            wrong += s.knowsDeck() && !s.deck.equals(names.get(i)) ? 1 : 0;
        }
        check(wrong == 0 && told >= 20, "decks of opponents from their cards: " + told + " of 40 told, " + wrong + " wrong");
        check("".equals(games.get(0).seats.get(1).deck) && new GameStore(tmp).load().size() == 40,
                "two cards are not enough");
        // Two real ones that were not told at first.
        final Map<String, Map<String, Integer>> real = new java.util.TreeMap<>();
        real.put("Celestial Assault", Map.of("Dispersing Orb", 1, "Gustcloak Harrier", 1, "Island", 4, "Pearlspear Courier", 1,
                "Piety Charm", 1, "Plains", 2, "Sandskin", 2, "Screaming Seahawk", 1, "Seaside Haven", 1));
        real.put("Morph Mayhem", Map.of("Aven Redeemer", 1, "Deftblade Elite", 1, "Imagecrafter", 1, "Improvised Armor", 1,
                "Island", 4, "Master of the Veil", 1, "Pacifism", 1, "Plains", 2, "Voidmage Apprentice", 1));
        real.forEach((name, cards) -> {
            final GameLog g = game("real" + name.length(), Result.WON, 1);
            g.id = "real" + name;
            g.me = 0;
            g.detailed = true;
            g.seats.clear();
            g.seats.add(new GameLog.Seat());
            g.seats.add(new GameLog.Seat());
            g.events.clear();
            final int[] id = new int[1];
            cards.forEach((c, times) -> {
                for (int k = 0; k < times; k++) {
                    g.events.add(new GameLog.Event(Kind.CAST, 1, 1, c, id[0]++, 0));
                }
            });
            ReplayImporter.findDecks(List.of(g), new GameStore(tmp));
            check(name.equals(g.seats.get(1).deck), name + ": " + g.seats.get(1).deck);
            // With a copy that has three other cards it is still the same; with another deck that also fits, nobody knows.
            final Deck original = all.stream().filter(d -> name.equals(d.getName())).findFirst().orElseThrow();
            final Deck copy = new Deck(original, "My copy");
            final Deck other = new Deck("Another");
            original.getMain().forEach(e -> {
                if (cards.containsKey(e.getKey().getName())) {
                    other.getMain().add(e.getKey(), e.getValue());
                }
            });
            other.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Forest"), 30);
            copy.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Forest"), 3);
            final ReplayImporter.Candidate a = new ReplayImporter.Candidate(original, NeoFormat.ESTANDAR, false);
            final ReplayImporter.Candidate b = new ReplayImporter.Candidate(copy, NeoFormat.ESTANDAR, true);
            final ReplayImporter.Candidate c = new ReplayImporter.Candidate(other, NeoFormat.ESTANDAR, false);
            g.seats.get(1).deck = "";
            final boolean asCopy = ReplayImporter.findOpponents(g, List.of(b, a)) && name.equals(g.seats.get(1).deck);
            g.seats.get(1).deck = "";
            check(asCopy && !ReplayImporter.findOpponents(g, List.of(b, a, c)) && g.seats.get(1).deck.isEmpty(),
                    "a copy is the same deck, another one is not");
        });
        final GameLog edh = game("facedEdh", Result.LOST, 1);
        edh.me = 0;
        edh.seats.clear();
        for (int i = 0; i < 3; i++) {
            final GameLog.Seat s = new GameLog.Seat();
            s.commanders.add("Boss " + (i + 1) / 2);
            s.deck = "never shown";
            edh.seats.add(s);
        }
        final List<GameLog> both = List.of(edh, games.get(0), games.get(1));
        check(DeckStats.commandersFaced(both).keySet().equals(java.util.Set.of("Boss 1"))
                && DeckStats.decksFaced(both).keySet().equals(java.util.Set.of(names.get(1)))
                && DeckStats.matchups(both).size() == 2,
                "commanders and decks apart, and no deck that is not known: " + DeckStats.commandersFaced(both).keySet() + " "
                        + DeckStats.decksFaced(both).keySet());
    }

    /** The commander comes, turns around, dies, and comes back on its other face; another card of yours does not count. */
    private static void commanderMoments() {
        final GameLog g = game("moments", Result.WON, 1);
        g.me = 0;
        g.seats.clear();
        for (int i = 0; i < 2; i++) {
            final GameLog.Seat s = new GameLog.Seat();
            s.commanders.add(i == 0 ? "Boss" : "Foe");
            g.seats.add(s);
        }
        g.events.clear();
        final Object[][] all = {{Kind.CAST, 1, "Boss", null}, {Kind.ENTER, 1, "Boss", null}, {Kind.FLIP, 1, "Boss", "Boss B"},
            {Kind.LEAVE, 1, "Boss", "dies"}, {Kind.ENTER, 5, "Other", null}, {Kind.LEAVE, 5, "Other", "dies"},
            {Kind.ENTER, 6, "Boss", "token"}, {Kind.LEAVE, 6, "Boss", null}, {Kind.ENTER, 1, "Boss", null},
            {Kind.LAND, 7, "Land", null}, {Kind.FLIP, 1, "Boss", "Boss B"}, {Kind.FLIP, 1, "Boss", "Boss"},
            {Kind.LEAVE, 1, "Boss", "exile"}};
        for (int i = 0; i < all.length; i++) {
            final GameLog.Event e = new GameLog.Event((Kind) all[i][0], i, 0, (String) all[i][2], (Integer) all[i][1], 0);
            e.x = (String) all[i][3];
            e.n = i == 2 ? 1 : 0;
            g.events.add(e);
        }
        final List<String> got = new ArrayList<>();
        Moments.of(g).forEach(m -> got.add(m.what() + (m.face() == null ? "" : ":" + m.face())));
        check(got.equals(List.of("ENTERS:Boss B", "DIES", "ENTERS_AGAIN", "TURNS:Boss B", "TURNS:Boss", "EXILED")),
                "the commander comes and goes: " + got);
    }

    /** As a replay tells it, without saying who owns the card: it enters under the control of somebody else. */
    private static void enteredForAnother() {
        final Bench b = new Bench();
        b.scribe.receive(new GameEventTurnBegan(b.me, 1));
        final CardView c = new CardView(7, null, "Wild Growth");
        b.scribe.receive(new GameEventCardChangeZone(c, new ZoneView(b.foe, ZoneType.Hand), new ZoneView(b.foe, ZoneType.Stack), null));
        b.scribe.receive(new GameEventCardChangeZone(c, new ZoneView(b.foe, ZoneType.Stack), new ZoneView(b.me, ZoneType.Battlefield), null));
        check(b.log.events.stream().anyMatch(e -> e.k == Kind.ENTER && e.p == 1), "a card is of its owner, whoever controls it");
    }

    /** What an effect turns into a land counts as one. */
    private static void becomesLand() {
        final Bench b = new Bench();
        final CardView c = b.card(5, "Grizzly Bears");
        b.scribe.receive(new GameEventTurnBegan(b.me, 1));
        b.scribe.receive(new forge.game.event.GameEventZone(ZoneType.Battlefield, b.me,
                forge.game.event.EventValueChangeType.Added, c, null));
        b.scribe.receive(new GameEventTurnBegan(b.foe, 2));
        c.getCurrentState().set(TrackableProperty.Type, forge.card.CardType.parse("Land Forest", false));
        final forge.trackable.TrackableCollection<CardView> there = new forge.trackable.TrackableCollection<>();
        there.add(c);
        b.me.set(TrackableProperty.Battlefield, there);
        b.scribe.receive(new GameEventTurnBegan(b.me, 3));
        final TurnSeries lands = new TurnSeries(b.log, TurnSeries.Metric.LANDS, TurnOrder.of(b.log));
        check(lands.at(0, 1) == 0 && lands.at(0, 2) == 1, "a creature turned into a land counts as a land");
    }

    /** Every kind of thing a turn can tell has its text: without one, the screen would show the name of the key. */
    private static void texts() {
        final List<String> missing = new ArrayList<>();
        final List<String> keys = new ArrayList<>(List.of("history.game.turns", "history.game.watch", "history.turns.how",
                "history.turns.round", "history.turns.life", "history.turns.gone", "history.turns.nothing",
                "history.turns.left", "history.menu.read", "history.game.whichDeck", "history.early", "history.earlyText", "history.earlyGame", "history.earlyGo", "history.included", "history.noDeckFits", "history.menu.stats", "history.menu.noStats",
                "history.commander", "history.commanders", "history.commander.open", "history.card.command",
                "history.card.uncast", "history.card.won.uncast", "history.say.reply", "history.say.hit", "history.say.damage"));
        for (final TurnStory.What w : List.of(TurnStory.What.DREW, TurnStory.What.SEARCHED, TurnStory.What.ENTERED,
                TurnStory.What.COUNTERED, TurnStory.What.RETURNED, TurnStory.What.DISCARDED, TurnStory.What.DIED,
                TurnStory.What.LEFT)) {
            keys.add("history.say." + w);
            keys.add("history.say.other." + w);
        }
        for (final Moments.What w : Moments.What.values()) {
            keys.add(w == Moments.What.OUT ? "history.moment.out" : w == Moments.What.HIT ? "history.moment.hit"
                    : w == Moments.What.COUNTERED ? "history.moment.countered" : "history.moment." + w);
        }
        for (final TurnSeries.Metric m : TurnSeries.Metric.values()) {
            keys.add("history.chart." + m);
        }
        keys.addAll(List.of("history.game.chart", "history.chart.onlyLife", "history.moment.yours", "history.moment.theirs", "history.moment.ENTERS_AS", "history.faced.commanders", "history.faced.decks", "history.moment.all"));
        for (final String k : keys) {
            if (forge.neo.NeoText.get(k).equals(k)) {
                missing.add(k);
            }
        }
        check(missing.isEmpty(), "every text of the turns is there " + missing);
    }

    /**
     * What is written on disk as the mode can never be changed later, so each route has to say its own: Planar Conquest
     * ends like Rogue Commander, and a Horde inside Ascent is Ascent.
     */
    private static void modes() {
        final java.util.Set<String> said = new java.util.TreeSet<>();
        for (final String m : StatsMode.ALL) {
            final GameLog g = new GameLog();
            g.mode = m;
            g.format = NeoFormat.COMMANDER.toString();
            final String label = StatsMode.label(g);
            check(!label.contains("history.") && !label.contains("menu."), "the mode " + m + " has a name: " + label);
            said.add(label);
        }
        check(said.size() == StatsMode.ALL.size(), "and each one a different one " + said);
        for (final NeoMatchUI.Ending e : NeoMatchUI.Ending.values()) {
            // Online says its own mode (NeoAppNet, LobbyGuest), and a replay is not a game.
            if (e != NeoMatchUI.Ending.NET && e != NeoMatchUI.Ending.REPLAY) {
                check(StatsMode.of(null, e.name(), NeoFormat.COMMANDER).equals(e.name()), "a game of " + e + " is written as such");
            }
        }
        check(StatsMode.of(null, null, NeoFormat.DRAFT).equals(StatsMode.LIMITED)
                && StatsMode.of(null, null, NeoFormat.SELLADO).equals(StatsMode.LIMITED), "draft and sealed are limited");
        final NeoGame.Seating walk = (NeoGame.Seating) java.lang.reflect.Proxy.newProxyInstance(
                StatsCheck.class.getClassLoader(), new Class<?>[] {NeoGame.Seating.class},
                (self, method, args) -> "gameType".equals(method.getName()) ? forge.game.GameType.PlanarConquest : null);
        check(StatsMode.of(walk, StatsMode.ROGUE, NeoFormat.COMMANDER).equals(StatsMode.CONQUEST),
                "Planar Conquest is not Rogue Commander");
        StatsMode.playing(StatsMode.SERIES);
        check(StatsMode.of(null, null, NeoFormat.SELLADO).equals(StatsMode.SERIES), "a series says it is one");
        StatsMode.playing(null);
        check(StatsMode.of(null, null, NeoFormat.COMMANDER).equals(StatsMode.NORMAL), "and stops saying it");
        check(StatsText.who("#2 Kraum + Tymna").startsWith("#2 ") && StatsText.who("Ana").equals("Ana"),
                "a player keeps the name");
    }

    /** The same card printed under two names is one card, also when a replay only brings the name. */
    private static void twoNames() {
        final forge.game.card.CardView v = new forge.game.card.CardView(1, null);
        final boolean known = FModel.getMagicDb().getCommonCards().getUniqueByName("Baldin, Century Herdmaster") != null;
        try {
            final java.lang.reflect.Method set = forge.trackable.TrackableObject.class.getDeclaredMethod("set",
                    forge.trackable.TrackableProperty.class, Object.class);
            set.setAccessible(true);
            set.invoke(v, forge.trackable.TrackableProperty.Name, "Baldin, Century Herdmaster");
            set.invoke(v.getCurrentState(), forge.trackable.TrackableProperty.Name, "Baldin, Century Herdmaster");
        } catch (final ReflectiveOperationException e) {
            check(false, "the view can be made: " + e);
            return;
        }
        check(known && GameScribe.nameOf(v).equals("E. Honda, Sumo Champion"), "a card with two names: " + GameScribe.nameOf(v));
    }

    /** In a real game: the turns worked out are the ones written, and nothing gets lost in the telling. */
    private static void told(final GameLog g) {
        final TurnOrder written = TurnOrder.of(g);
        final GameLog old = game("old", g.result, g.start);
        old.turns = g.turns;
        old.seats = g.seats;
        old.me = g.me;
        g.events.stream().filter(e -> e.k != Kind.TURN).forEach(old.events::add);
        final TurnOrder guessed = TurnOrder.of(old);
        int wrong = 0;
        for (int t = 1; t <= g.turns; t++) {
            wrong += written.owner(t) == guessed.owner(t) ? 0 : 1;
        }
        final Map<Kind, Integer> n = count(g);
        check(n.getOrDefault(Kind.TURN, 0) == g.turns && written.owner(g.turns) >= 0, "every turn has its owner");
        check(wrong == 0, "and without having it written it is worked out the same: " + wrong + " wrong of " + g.turns);
        check(g.events.stream().filter(e -> e.k == Kind.TURN && e.p == g.me).count() == g.myTurns, "yours, " + g.myTurns);
        final Map<TurnStory.What, Integer> told = new EnumMap<>(TurnStory.What.class);
        int damage = 0;
        for (final TurnStory.Turn t : TurnStory.of(g)) {
            for (final Map<TurnStory.What, List<TurnStory.Item>> m : t.did.values()) {
                m.forEach((w, l) -> l.forEach(i -> told.merge(w, i.times, Integer::sum)));
            }
            for (final int seat : t.did.keySet()) {
                damage += t.damage(seat);
            }
        }
        check(told.getOrDefault(TurnStory.What.CAST, 0).equals(n.getOrDefault(Kind.CAST, 0))
                && told.getOrDefault(TurnStory.What.LAND, 0).equals(n.getOrDefault(Kind.LAND, 0))
                && told.getOrDefault(TurnStory.What.DREW, 0).equals(n.getOrDefault(Kind.DRAW, 0))
                && damage == g.events.stream().filter(e -> e.k == Kind.HIT).mapToInt(e -> e.n).sum(),
                "told turn by turn, nothing is missing: " + told);
    }

    private static void files(final File dir) throws IOException {
        System.out.println("  Files");
        final GameStore store = new GameStore(dir);
        final GameLog g = game("Ñandú \"x\"", Result.DRAW, 1_700_000_000_000L);
        g.events.add(new GameLog.Event(Kind.DRAW, 3, 0, "Æther Vial", 7, 0));
        store.save(g);
        store.save(g);
        List<GameLog> back = store.load();
        check(back.size() == 1, "saved twice, there once");
        check(back.get(0).deck.name.equals(g.deck.name) && back.get(0).events.get(0).c.equals("Æther Vial")
                && back.get(0).result == Result.DRAW, "it comes back the same");
        final GameLog other = game("B", Result.WON, 1_700_000_100_000L);
        final File f = store.save(other);
        final byte[] all = Files.readAllBytes(f.toPath());
        try (FileOutputStream half = new FileOutputStream(f)) {
            half.write(all, 0, all.length / 2);
        }
        Files.writeString(new File(dir, "junk" + GameStore.EXTENSION).toPath(), "not a game");
        final GameLog future = game("C", Result.WON, 1_700_000_200_000L);
        future.v = GameLog.FORMAT + 1;
        store.save(future);
        back = store.load();
        check(back.size() == 1, "cut, junk and future files are skipped without losing the good one: " + back.size());
        check(new GameStore(new File(dir, "nothing")).load().isEmpty(), "with no folder there are no games");
    }

    private static void decks() {
        System.out.println("  Decks");
        final Deck precon = FModel.getDecks().getCommanderPrecons().iterator().next();
        final NeoFormat format = NeoFormat.COMMANDER;
        check(DeckIdentity.markOf(precon) == null && DeckIdentity.claim(precon, format).startsWith("name:")
                && DeckIdentity.markOf(precon) == null, "a deck that is not yours is not touched");
        final String name = "neo-stats-check";
        final String renamed = name + "-2";
        final String copied = name + "-3";
        try {
            format.storage().add(new Deck(precon, name));
            final Deck played = new Deck(format.storage().get(name), name);
            final String id = DeckIdentity.claim(played, format);
            check(!id.startsWith("name:") && id.equals(DeckIdentity.markOf(format.storage().get(name))),
                    "yours gets its mark, also in storage");
            check(id.equals(DeckIdentity.claim(new Deck(format.storage().get(name), name), format)),
                    "and keeps it the next time");
            final String error = forge.neo.deck.DeckCollections.renameDeck(format, null,
                    format.storage().get(name), renamed);
            check(error == null && id.equals(DeckIdentity.markOf(format.storage().get(renamed))),
                    "renamed, it is still the same deck");
            final String error2 = forge.neo.deck.DeckCollections.duplicateDeck(format, null, true,
                    format.storage().get(renamed), copied);
            check(error2 == null && DeckIdentity.markOf(format.storage().get(copied)) == null
                    && id.equals(DeckIdentity.markOf(format.storage().get(renamed))), "a copy is another deck");
        } finally {
            for (final String n : List.of(name, renamed, copied)) {
                if (format.storage().contains(n)) {
                    format.storage().delete(n);
                }
            }
        }
    }

    // --- real games ----------------------------------------------------

    /** Counts on its own, straight from the engine, to compare. */
    private static final class Witness {
        final Game game;
        final int me;
        boolean playing;
        int toHand;
        int lands;
        int turns;
        /** What the engine itself counts as each turn ends: hand, lands, graveyard and exile of whoever is still playing. */
        final Map<Integer, List<int[]>> counts = new java.util.TreeMap<>();

        Witness(final Game game, final int me) {
            this.game = game;
            this.me = me;
        }

        @Subscribe
        public void receive(final GameEvent e) {
            if (e instanceof GameEventTurnBegan t) {
                playing = true;
                turns += t.turnOwner().getId() == me ? 1 : 0;
                final List<int[]> now = new ArrayList<>();
                for (final forge.game.player.Player p : game.getRegisteredPlayers()) {
                    now.add(p.hasLost() ? null : new int[] {p.getCardsIn(ZoneType.Hand).size(),
                        (int) p.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand()).count(),
                        p.getCardsIn(ZoneType.Graveyard).size(), p.getCardsIn(ZoneType.Exile).size()});
                }
                counts.put(t.turnNumber() - 1, now);
            } else if (e instanceof GameEventLandPlayed l && l.player().getId() == me) {
                lands++;
            } else if (playing && e instanceof GameEventCardChangeZone z && z.from() != null && z.to() != null
                    && z.from().zoneType() == ZoneType.Library && z.to().zoneType() == ZoneType.Hand
                    && z.to().player().getId() == me) {
                toHand++;
            }
        }
    }

    private static void realGames(final File dir) {
        System.setProperty("neo.stats.force", "true");
        final boolean recorded = NeoSettings.recordReplays();
        NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, true);
        try {
            int n = 0;
            for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
                if (++n > 2) {
                    break;
                }
                if (!"4".equals(System.getProperty("neo.stats.check.seats")) || n == 2) {
                    realGame(dir, d, NeoFormat.COMMANDER, n == 2 ? 3 : 1);
                }
            }
        } finally {
            NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, recorded);
        }
    }

    /** A commander that keeps turning around, with a deck of others that do. */
    private static void flips(final File dir) {
        System.setProperty("neo.stats.force", "true");
        final boolean recorded = NeoSettings.recordReplays();
        NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, true);
        try {
            final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();
            final Deck d = new Deck("neo-stats-check-flips");
            d.getOrCreate(forge.deck.DeckSection.Commander).add(db.getCard("Tovolar, Dire Overlord"));
            d.getMain().add(db.getCard("Forest"), 22);
            d.getMain().add(db.getCard("Mountain"), 20);
            for (final String c : List.of("Reckless Waif", "Village Messenger", "Mayor of Avabruck", "Duskwatch Recruiter",
                    "Hinterland Logger", "Gatstaf Arsonists", "Villagers of Estwald", "Village Ironsmith")) {
                d.getMain().add(db.getCard(c), 7);
            }
            realGame(dir, d, NeoFormat.COMMANDER, 1);
            final List<GameLog> all = new GameStore(dir).load();
            final GameLog g = all.get(all.size() - 1);
            check(count(g).getOrDefault(Kind.FLIP, 0) > 0, "cards that turn around are written");
            Moments.of(g).forEach(m -> System.out.println("    T" + m.event().t + " " + m.event().p + " " + m.what() + " "
                    + m.event().c + (m.face() == null ? "" : " -> " + m.face())));
        } finally {
            NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, recorded);
        }
    }

    /** Games in a row given up at different moments, as in a tournament: which ones are written. */
    private static void quits(final File dir) {
        System.out.println("  Giving up, sooner or later");
        System.setProperty("neo.stats.force", "true");
        final Deck deck = FModel.getDecks().getCommanderPrecons().iterator().next();
        // 109: turn 9, but to start again. 209: turn 9 with the switch of Settings off.
        for (final int how : new int[] {4, -4, 9, 109, 209}) {
            final int quitAt = how % 100;
            final NeoMatchUI.Exit exit = how == 109 ? NeoMatchUI.Exit.RESTART : NeoMatchUI.Exit.MENU;
            forge.neo.NeoSettings.setBool(forge.neo.NeoSettings.RECORD_STATS, how != 209);
            DeckIdentity.forget(deck);
            NeoGame.setOnUiForTest(ui -> ui.setOnOpened(() -> ui.getGameView().getGame().subscribeToEvents(new Object() {
                @Subscribe
                public void turn(final forge.game.event.GameEventTurnBegan e) {
                    if (e.turnNumber() == Math.abs(quitAt)) {
                        new Thread(() -> ui.leaveMatch(exit)).start();
                    }
                }
            })));
            StatsMode.playing(quitAt < 0 ? StatsMode.TOURNAMENT : null);
            final int before = new GameStore(dir).load().size();
            try {
                NeoGame.play(deck, 1, NeoMatchUI.Mode.AUTO_PLAY, 200, false, null, null, true, NeoFormat.COMMANDER,
                        List.of(deck), 1);
            } catch (final Exception e) {
                check(false, "the game broke: " + e);
            } finally {
                NeoGame.setOnUiForTest(null);
            }
            GameStore.flush();
            final List<GameLog> all = new GameStore(dir).load();
            final GameLog g = all.size() == before ? null : all.get(all.size() - 1);
            StatsMode.playing(null);
            if (how > 100) {
                check(g == null, how == 109 ? "left to start again: does not count" : "switched off: nothing is written");
                check(how == 109 || deck.getTags().stream().noneMatch(t -> t.startsWith(DeckIdentity.TAG)),
                        "switched off: the deck is not marked either");
                continue;
            }
            check(quitAt == 4 ? g == null : g != null && g.result == Result.CONCEDED, "left in turn " + Math.abs(quitAt)
                    + (quitAt < 0 ? " of a tournament: counts" : quitAt == 4 ? ", casual: does not count" : ": counts"));
        }
        forge.neo.NeoSettings.setBool(forge.neo.NeoSettings.RECORD_STATS, true);
    }

    /** Best of three quitting the first game at once; and a replay that finds its way to the deck it was played with. */
    private static void matches(final File dir) {
        System.out.println("  Best of three, quitting the first one at once");
        System.setProperty("neo.stats.force", "true");
        System.setProperty("neo.bo3.auto", "true");
        System.setProperty("neo.bo3.concedeFirst", "true");
        final boolean recorded = NeoSettings.recordReplays();
        NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, true);
        final NeoFormat format = NeoFormat.ESTANDAR;
        final String name = "neo-stats-check-match";
        try {
            Deck std = null;
            for (final forge.item.PreconDeck p : forge.gamemodes.quest.QuestController.getPrecons()) {
                if (p.getDeck() != null && p.getDeck().getMain().countAll() >= 60) {
                    std = p.getDeck();
                    break;
                }
            }
            format.storage().add(new Deck(std, name));
            // The games of the checks before this one are in the same folder.
            final int earlier = new GameStore(dir).load().size();
            final long t0 = System.currentTimeMillis();
            // As if you had sideboarded after the first game: one more copy of a card.
            final boolean[] done = new boolean[1];
            NeoGame.setOnUiForTest(ui -> ui.setOnOpened(() -> {
                final Game g = ui.getGameView().getGame();
                final Deck inPlay = g.getPlayer(ui.localPlayerView()).getRegisteredPlayer().getDeck();
                g.subscribeToEvents(new Object() {
                    @Subscribe
                    public void over(final forge.game.event.GameEventGameFinished e) {
                        if (!done[0]) {
                            done[0] = true;
                            inPlay.getMain().add(inPlay.getMain().get(0), 1);
                        }
                    }
                });
            }));
            final NeoGame.Result r = NeoGame.play(format.storage().get(name), 1, NeoMatchUI.Mode.AUTO_PLAY, 300, false,
                    null, null, true, format, List.of(std), 3);
            GameStore.flush();
            final List<GameLog> loaded = new GameStore(dir).load();
            final List<GameLog> all = loaded.subList(earlier, loaded.size());
            check(all.size() == r.games - 1, "games of the match: " + r.games + ", counted: " + all.size());
            final String mark = DeckIdentity.markOf(format.storage().get(name));
            check(mark != null && all.stream().allMatch(g -> g.deck.id.equals(mark)), "all with the same deck");
            check(DeckStats.of(all).size() == 1, "one deck, one history");
            final String theirs = std.getName();
            check(DeckStats.decksFaced(all).keySet().equals(java.util.Set.of(theirs)), "against " + theirs + ": "
                    + DeckStats.decksFaced(all).keySet());
            final java.util.Map<String, Integer> whole = DeckIdentity.cards(format.storage().get(name));
            check(all.stream().allMatch(g -> !g.deck.cards.equals(whole)
                    && g.deck.version.equals(DeckIdentity.fingerprint(whole))),
                    "sideboarded between games: the cards played are written, and it is still the same version");
            // As if there had been no statistics yet: only this match's replays are new.
            final List<GameLog> others = new ArrayList<>();
            for (final ReplayStore.Info i : ReplayStore.list()) {
                if (i.startMillis < t0 - 1000) {
                    others.add(game("old", Result.WON, i.startMillis));
                }
            }
            final ReplayImporter.Report rep = ReplayImporter.scan(others, n -> { });
            check(rep.found.size() == all.size() && rep.skipped == 1 && rep.unreadable == 0, "from the replays: "
                    + rep.found.size() + " games, " + rep.skipped + " skipped, " + rep.unreadable + " unreadable");
            check(rep.found.stream().allMatch(f -> !f.needsAnswer() && f.log.deck.id.equals(mark)),
                    "and each one knows its deck");
            check(ReplayImporter.scan(join(others, all), n -> { }).found.isEmpty(),
                    "what was recorded live is not imported again");
        } catch (final Exception e) {
            e.printStackTrace();
            check(false, "the match broke: " + e);
        } finally {
            NeoGame.setOnUiForTest(null);
            System.clearProperty("neo.bo3.auto");
            System.clearProperty("neo.bo3.concedeFirst");
            NeoSettings.setBool(NeoSettings.RECORD_REPLAYS, recorded);
            if (format.storage().contains(name)) {
                format.storage().delete(name);
            }
        }
    }

    private static List<GameLog> join(final List<GameLog> a, final List<GameLog> b) {
        final List<GameLog> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static void realGame(final File dir, final Deck deck, final NeoFormat format, final int opponents) {
        System.out.println("  Real game: " + deck.getName() + ", " + opponents + " opponent(s)");
        final Witness[] w = new Witness[1];
        NeoGame.setOnUiForTest(ui -> ui.setOnOpened(() -> {
            final Game g = ui.getGameView().getGame();
            w[0] = new Witness(g, ui.localPlayerView().getId());
            g.subscribeToEvents(w[0]);
        }));
        final int before = new GameStore(dir).load().size();
        final long t0 = System.currentTimeMillis();
        try {
            NeoGame.play(deck, opponents, NeoMatchUI.Mode.AUTO_PLAY, 600, false, null, null, true, format,
                    Collections.nCopies(opponents, deck), 1);
        } catch (final Exception e) {
            check(false, "the game broke: " + e);
            return;
        } finally {
            NeoGame.setOnUiForTest(null);
        }
        GameStore.flush();
        final List<GameLog> all = new GameStore(dir).load();
        if (!check(all.size() == before + 1, "it was written, once")) {
            return;
        }
        final GameLog g = all.get(all.size() - 1);
        final Map<Kind, Integer> n = count(g);
        System.out.println("    " + g.result + " in turn " + g.turns + ", " + g.events.size() + " events: " + n);
        check(g.seats.size() == opponents + 1 && g.mySeat() != null, "everybody has a seat");
        check(g.seats.stream().noneMatch(s -> s.commanders.isEmpty()), "with their commanders");
        check(g.seats.stream().filter(s -> s.first).count() == 1, "one went first");
        check(g.won() == g.mySeat().won, "result and winner agree");
        check(n.getOrDefault(Kind.OPENING, 0) + n.getOrDefault(Kind.BOTTOM, 0) == 7, "seven cards to begin with");
        if (w[0] != null) {
            check(n.getOrDefault(Kind.DRAW, 0) + n.getOrDefault(Kind.FETCH, 0) == w[0].toHand,
                    "cards that reached the hand: " + w[0].toHand);
            check(g.myTurns == w[0].turns, "your turns: " + w[0].turns);
            sameCounts(g, w[0]);
            check(g.events.stream().filter(e -> e.k == Kind.LAND && e.p == g.me).count() == w[0].lands,
                    "lands played: " + w[0].lands);
            final long inLog = w[0].game.getGameLog().getLogEntries(null).stream()
                    .filter(e -> e.type() == GameLogEntryType.LAND && e.sourceCard() != null).count();
            if (inLog != n.getOrDefault(Kind.LAND, 0)) {
                w[0].game.getGameLog().getLogEntries(null).stream().filter(e -> e.type() == GameLogEntryType.LAND)
                        .forEach(e -> System.out.println("      " + e.message()));
            }
            check(n.getOrDefault(Kind.LAND, 0) == inLog, "and those of the whole table, as in Forge's log: " + inLog);
        } else {
            check(false, "the witness saw the game");
        }
        final List<String> strangers = new ArrayList<>();
        for (final GameLog.Event e : g.events) {
            if (e.p == g.me && (e.k == Kind.OPENING || e.k == Kind.DRAW) && !g.deck.cards.containsKey(e.c)) {
                strangers.add(e.c);
            }
        }
        check(strangers.isEmpty(), "every card drawn is in the deck " + strangers);
        told(g);
        replay(g, t0);
    }

    /**
     * The AI in both chairs, recorded from one of them: unlike the script that plays for you above, it plays lands,
     * casts, searches its library and counters. How many cards it really drew is asked of the engine every turn.
     */
    private static void aiGames(final File dir) {
        final int offset = Integer.getInteger("neo.stats.check.offset", 0);
        int n = 0;
        int searched = 0;
        for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
            if (n++ % 9 != offset) {
                continue;
            }
            if (n > 10 + offset) {
                break;
            }
            System.out.println("  AI game: " + d.getName());
            final Witness[] w = new Witness[1];
            final int[] drawn = new int[1];
            final boolean[] over = new boolean[1];
            NeoGame.setOnUiForTest(ui -> ui.setOnOpened(() -> {
                final Game g = ui.getGameView().getGame();
                final forge.game.player.Player p = g.getPlayers().get(0);
                g.subscribeToEvents(new Object() {
                    @Subscribe
                    public void ended(final forge.game.event.GameEventGameOutcome e) {
                        over[0] = true;
                    }
                });
                w[0] = new Witness(g, p.getId());
                g.subscribeToEvents(w[0]);
                // The engine's own count, which starts again every turn: watched at every event.
                g.subscribeToEvents(new Object() {
                    private int last;

                    @Subscribe
                    public void any(final GameEvent e) {
                        final int now = p.getNumDrawnThisTurn();
                        drawn[0] += now >= last ? now - last : now;
                        last = now;
                    }
                });
                GameRecorder.attach(g, p, "AI", NeoFormat.COMMANDER, null, null);
            }));
            final int before = new GameStore(dir).load().size();
            try {
                NeoGame.play(d, 1, NeoMatchUI.Mode.OBSERVE, 400, false, null, null, true, NeoFormat.COMMANDER,
                        List.of(d), 1);
            } catch (final Exception e) {
                check(false, "the game broke: " + e);
                continue;
            } finally {
                NeoGame.setOnUiForTest(null);
            }
            GameStore.flush();
            final List<GameLog> all = new GameStore(dir).load();
            if (all.size() == before) {
                check(!over[0], "a game that ended is written");
                System.out.println("    not finished in time: nothing to compare");
                continue;
            }
            final GameLog g = all.get(all.size() - 1);
            final Map<Kind, Integer> k = count(g);
            System.out.println("    " + g.result + " in turn " + g.turns + ": " + k);
            searched += k.getOrDefault(Kind.FETCH, 0);
            check(k.getOrDefault(Kind.DRAW, 0) == drawn[0], "drawn, as the engine says: " + drawn[0]
                    + " / " + k.get(Kind.DRAW));
            check(k.getOrDefault(Kind.DRAW, 0) + k.getOrDefault(Kind.FETCH, 0) == w[0].toHand,
                    "drawn and searched: " + w[0].toHand);
            check(g.events.stream().filter(e -> e.k == Kind.LAND && e.p == g.me).count() == w[0].lands,
                    "lands played: " + w[0].lands);
            final List<String> strangers = new ArrayList<>();
            for (final GameLog.Event e : g.events) {
                if (e.p == g.me && (e.k == Kind.OPENING || e.k == Kind.DRAW || e.k == Kind.FETCH || e.k == Kind.LAND)
                        && !g.deck.cards.containsKey(e.c)) {
                    strangers.add(e.k + " " + e.c);
                }
            }
            // The AI can play with somebody else's cards; what it draws can only be its own.
            strangers.removeIf(x -> x.startsWith("LAND"));
            check(strangers.isEmpty(), "every card is in the deck " + strangers);
            told(g);
        }
        System.out.println("  Cards searched for in all of them: " + searched);
    }

    /** The same game, from its replay. */
    private static void replay(final GameLog live, final long since) {
        ReplayStore.Info info = null;
        for (final ReplayStore.Info i : ReplayStore.list()) {
            if (i.startMillis >= since - 1000) {
                info = i;
            }
        }
        if (!check(info != null, "it has a replay")) {
            return;
        }
        try {
            final GameLog r = ReplayImporter.read(info.file, info.startMillis);
            if (!check(r != null, "the replay is read")) {
                return;
            }
            check(Math.abs(r.start - live.start) < 5000 && ReplayImporter.pending(List.of(live)) < ReplayStore.list().size(),
                    "it is recognized as the same game");
            check(r.result == live.result && r.turns == live.turns && r.myTurns == live.myTurns,
                    "same ending: " + r.result + " in turn " + r.turns);
            check(r.mySeat().commanders.equals(live.mySeat().commanders), "same commander: " + r.mySeat().commanders);
            final Map<Kind, Integer> a = count(live);
            final Map<Kind, Integer> b = count(r);
            for (final Kind k : List.of(Kind.OPENING, Kind.DRAW, Kind.FETCH, Kind.CAST, Kind.LAND, Kind.HIT,
                    Kind.ENTER, Kind.LEAVE, Kind.LEFT_IN_HAND, Kind.TURN)) {
                check(Objects.equals(a.get(k), b.get(k)), "same " + k + ": " + a.get(k) + " / " + b.get(k));
            }
            // A replay shows the table after a handful of events: turning around and back within one is not in it.
            final List<String> here = byPlayer(live);
            final List<String> there = byPlayer(r);
            here.removeIf(x -> x.startsWith("FLIP"));
            there.removeIf(x -> x.startsWith("FLIP"));
            check(here.equals(there), "each thing by the same player " + diff(here, there));
            final int flips = a.getOrDefault(Kind.FLIP, 0);
            check(Math.abs(flips - b.getOrDefault(Kind.FLIP, 0)) <= Math.max(2, flips / 5), "and nearly every card that turned around: "
                    + flips + " / " + b.getOrDefault(Kind.FLIP, 0));
            check(byPlayer(r).stream().noneMatch(s -> s.contains(" -1 ")), "nobody's: nothing");
            // As one recorded before the counts existed, completed with its replay.
            final List<GameLog.Event> whole = new ArrayList<>(live.events);
            final List<String> wanted = byPlayer(live);
            live.events.removeIf(e -> e.k == Kind.COUNT);
            live.events.forEach(e -> e.combat = null);
            final boolean without = !live.hasCounts();
            ReplayImporter.complete(live, r);
            check(without && live.events.size() == whole.size() && byPlayer(live).equals(wanted),
                    "an older game completed with its replay " + diff(byPlayer(live), wanted));
            check(names(live).equals(names(r)), "and the same cards of yours, by name " + diff(names(live), names(r)));
        } catch (final IOException | RuntimeException e) {
            e.printStackTrace();
            check(false, "the replay is read: " + e);
        }
    }

    /** The cards of everybody at the end of each turn, against what the engine says. */
    private static void sameCounts(final GameLog g, final Witness w) {
        final TurnOrder order = TurnOrder.of(g);
        final List<TurnSeries> all = new ArrayList<>();
        for (final GameLog.Count c : GameLog.Count.values()) {
            all.add(new TurnSeries(g, TurnSeries.Metric.valueOf(c.name()), order));
        }
        final List<String> wrong = new ArrayList<>();
        int right = 0;
        for (final Map.Entry<Integer, List<int[]>> t : w.counts.entrySet()) {
            for (int s = 0; s < g.seats.size(); s++) {
                final int[] real = t.getValue().get(s);
                for (int c = 0; real != null && c < real.length; c++) {
                    final int ours = all.get(c).at(s, t.getKey());
                    if (ours == real[c]) {
                        right++;
                    } else {
                        wrong.add("T" + t.getKey() + " seat " + s + " " + GameLog.Count.values()[c] + " " + ours + ", not " + real[c]);
                    }
                }
            }
        }
        check(wrong.isEmpty() && right > 0, "cards in each zone at the end of each turn: " + right + " right, " + wrong.size()
                + " wrong " + wrong.stream().limit(6).toList());
        final int combat = g.events.stream().filter(e -> e.k == Kind.HIT && Boolean.TRUE.equals(e.combat)).mapToInt(e -> e.n).sum();
        for (final TurnSeries.Metric m : List.of(TurnSeries.Metric.DEALT, TurnSeries.Metric.TAKEN)) {
            final TurnSeries series = new TurnSeries(g, m, order);
            int sum = 0;
            for (int s = 0; s < g.seats.size(); s++) {
                for (int r = 1; r <= TurnSeries.rounds(order); r++) {
                    sum += series.inRound(s, r);
                }
            }
            check(sum == combat, "combat damage, " + m + ": " + sum + " of " + combat);
        }
    }

    /** What happened, by whom and with which card. */
    private static List<String> byPlayer(final GameLog g) {
        final List<String> out = new ArrayList<>();
        for (final GameLog.Event e : g.events) {
            if (e.k == Kind.CAST || e.k == Kind.LAND || e.k == Kind.ENTER || e.k == Kind.LEAVE || e.k == Kind.HIT
                    || e.k == Kind.HIT_CARD || e.k == Kind.FLIP || e.k == Kind.DISCARD || e.k == Kind.RETURN || e.k == Kind.COUNT) {
                // A replay shows the table after a handful of events: what turns around as a turn starts may fall in the last.
                out.add((e.k == Kind.FLIP ? "" : e.t + " ") + e.k + " " + e.p + " " + e.c + " " + e.n + " " + e.q + " " + e.x
                        + " " + e.combat);
            }
        }
        Collections.sort(out);
        return out;
    }

    private static List<String> names(final GameLog g) {
        final List<String> out = new ArrayList<>();
        for (final GameLog.Event e : g.events) {
            if (e.p == g.me && (e.k == Kind.OPENING || e.k == Kind.DRAW || e.k == Kind.CAST || e.k == Kind.LAND)) {
                out.add(e.k + " " + e.c);
            }
        }
        Collections.sort(out);
        return out;
    }

    private static List<String> diff(final List<String> a, final List<String> b) {
        final List<String> out = new ArrayList<>(a);
        b.forEach(out::remove);
        final List<String> more = new ArrayList<>(b);
        a.forEach(more::remove);
        out.addAll(more);
        return out;
    }

    // -------------------------------------------------------------------

    private static GameLog game(final String deck, final Result r, final long start) {
        final GameLog g = new GameLog();
        g.id = "t" + start % 100_000_007L;
        g.start = start;
        g.end = start + 600_000L;
        g.result = r;
        g.turns = 10;
        g.myTurns = 5;
        g.deck.id = deck;
        g.deck.name = deck;
        g.deck.version = "one";
        g.deck.cards.put("Old card", 1);
        g.seats.add(new GameLog.Seat());
        g.seats.add(new GameLog.Seat());
        return g;
    }

    private static Map<Kind, Integer> count(final GameLog g) {
        final Map<Kind, Integer> n = new EnumMap<>(Kind.class);
        g.events.forEach(e -> n.merge(e.k, 1, Integer::sum));
        return n;
    }

    private static CardStats of(final List<CardStats> all, final String name) {
        return all.stream().filter(c -> c.name.equals(name)).findFirst().orElseThrow();
    }

    private static boolean check(final boolean ok, final String what) {
        System.out.println("  [" + (ok ? "OK " : "MAL") + "] " + what);
        if (ok) {
            good++;
        } else {
            bad++;
        }
        return ok;
    }
}
