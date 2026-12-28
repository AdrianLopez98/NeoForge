package forge.neo.league;

import java.util.List;
import java.util.Locale;
import java.util.Random;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.GameRules;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.neo.ascent.AscentPool;
import forge.neo.match.SafeAi;

/**
 * Cuanto manda la fuerza de verdad: N partidas entre dos IAs con cada diferencia,
 * para que simular un partido salga como verlo. Tarda; no va en la bateria.
 */
final class LeagueMeasure {

    private LeagueMeasure() {
    }

    /** Una partida sin mesa ni pausas. El nombre del que gana, o null si empatan o no acaba. */
    private static String play(final LeagueSeating seats, final Deck first, final Deck second) {
        final List<RegisteredPlayer> seated = List.of(seats.opponent(0, first, 2), seats.opponent(1, second, 2));
        seated.get(0).setPlayer(seats.player(0, null));
        seated.get(1).setPlayer(seats.player(1, null));
        final GameRules rules = new GameRules(seats.variants().iterator().next());
        rules.setGamesPerMatch(1);
        rules.setAppliedVariants(seats.variants());
        rules.setWarnAboutAICards(false);
        final Game game = new Match(rules, seated, "Liga").createGame();
        final Thread t = new Thread(() -> {
            try {
                game.getMatch().startGame(game, () -> SafeAi.protect(game));
            } catch (final RuntimeException e) {
                System.err.println("[liga] partida rota: " + e);
            }
        }, "Game-league-measure");
        t.setDaemon(true);
        t.start();
        try {
            t.join(60_000);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (t.isAlive()) {
            game.setGameOver(GameEndReason.Draw);
            return null;
        }
        return game.getOutcome() == null || game.getOutcome().getWinningLobbyPlayer() == null ? null
                : game.getOutcome().getWinningLobbyPlayer().getName();
    }

    static void run(final int games) {
        final boolean commander = Boolean.getBoolean("neo.league.commander");
        final AscentPool pool = System.getProperty("neo.league.sets") == null ? AscentPool.ALL
                : AscentPool.sets(List.of(System.getProperty("neo.league.sets").split(",")));
        final League l = League.create(pool, false,
                commander ? forge.neo.ascent.AscentSeedDeck.randomCommander(pool) : null);
        try {
            for (final String gap : System.getProperty("neo.league.gaps", "8:25,8:42,25:59,42:93").split(",")) {
                final double low = Double.parseDouble(gap.split(":")[0]);
                final double high = Double.parseDouble(gap.split(":")[1]);
                int won = 0;
                int played = 0;
                final long t = System.currentTimeMillis();
                final Random rnd = new Random();
                for (int i = 0; i < games; i++) {
                    final LeagueRival a = l.rival(1 + rnd.nextInt(23));
                    final LeagueRival b = l.rival(24 + rnd.nextInt(23));
                    a.power = low;
                    b.power = high;
                    a.deckPower = b.deckPower = -1;
                    final Deck da = l.deckOf(a);
                    final Deck db = l.deckOf(b);
                    if (da == null || db == null) {
                        continue;
                    }
                    // Una sentado primero y otra segundo: empezar tambien cuenta.
                    final String who = i % 2 == 0 ? play(new LeagueSeating(l, a, b), da, db) : play(new LeagueSeating(l, b, a), db, da);
                    if (who != null) {
                        played++;
                        won += who.equals(b.name()) ? 1 : 0;
                    }
                }
                System.out.printf(Locale.ROOT, "  medida: %.0f contra %.0f: gana el mejor %d de %d (la cuenta dice %.0f%%), %.1f s por partida%n",
                        low, high, won, played, 100 * League.chance(high, low, commander),
                        (System.currentTimeMillis() - t) / 1000.0 / Math.max(1, games));
            }
        } finally {
            l.delete();
        }
    }
}
