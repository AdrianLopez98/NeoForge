package forge.neo.lute;

import java.util.List;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameOutcome;
import forge.game.GameRules;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.neo.lute.LuteMatchSeries.Outcome;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.SafeAi;

/**
 * Un partido entre dos rivales, jugado de verdad por el motor y sin pantalla: entre uno y
 * tres segundos en un PC. Uno detras de otro, nunca a la vez. El que no quiera esperar
 * tiene {@link LuteQuickResult}.
 */
public final class LuteAiSimulation {

    private LuteAiSimulation() {
    }

    /** Null si no llega a un resultado: interrumpido, o lo ha roto el motor. */
    public static LuteTournament.Result play(final LutePracticeSession session, final LuteTournament.Match pairing) {
        final var format = session.tournament().settings().matchFormat();
        final LuteSeating seats = new LuteSeating(session, pairing.first(), pairing.second());
        final RegisteredPlayer a = seats.opponent(0, new Deck(session.players().get(pairing.first()).deck()), 2);
        final RegisteredPlayer b = seats.opponent(1, new Deck(session.players().get(pairing.second()).deck()), 2);
        a.setPlayer(seats.player(0, null));
        b.setPlayer(seats.player(1, null));
        final GameRules rules = new GameRules(NeoFormat.SELLADO.getGameType());
        rules.setGamesPerMatch(format == LuteMatchSeries.Format.BO1 ? 1 : format == LuteMatchSeries.Format.BO2 ? 2 : 3);
        rules.setAppliedVariants(seats.variants());
        NeoGame.applyNeoRules(rules);
        // Lo que se juegan es su mazo: sin cartas en juego del motor y sin cambiar de banquillo.
        rules.setPlayForAnte(false);
        rules.setAISideboardingEnabled(false);
        rules.setSideboardForAI(false);
        final Match match = new Match(rules, List.of(a, b), "L.U.T.E.");
        final LuteMatchSeries series = new LuteMatchSeries(format);
        while (series.result().isEmpty()) {
            if (Thread.currentThread().isInterrupted()) {
                return null;
            }
            final Game game = match.createGame();
            game.setNoGUIUser();
            match.startGame(game, () -> SafeAi.protect(game));
            final GameOutcome outcome = match.getOutcomeById(game.getId());
            if (!game.isGameOver() || outcome == null) {
                return null;
            }
            final RegisteredPlayer winner = outcome.getWinningPlayer();
            if (winner == null && !outcome.isDraw()) {
                return null;
            }
            series.game(winner == a ? Outcome.FIRST : winner == b ? Outcome.SECOND : Outcome.DRAW);
        }
        return LuteTournament.Result.played(pairing, series);
    }
}
