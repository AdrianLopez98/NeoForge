package forge.neo.lute;

import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.SafeAi;
import forge.player.GamePlayerUtil;
import java.util.List;

/** Plays real AI-vs-AI games using Forge's headless Match API. No GUI playback,
 * coin flips, score estimates, or timeout-as-draw fabrication. Run serially. */
public final class LuteAiSimulation {
    private LuteAiSimulation() {}

    public static LuteTournament.Result play(LuteTournament.Match pairing,
            LuteMatchSeries.Format format, Deck first, Deck second) {
        return play(pairing,format,first,second,first.getName(),second.getName());
    }

    public static LuteTournament.Result play(LuteTournament.Match pairing,
            LuteMatchSeries.Format format, Deck first, Deck second,String firstName,String secondName) {
        return play(pairing,format,first,second,firstName,secondName,"Default","Default");
    }
    public static LuteTournament.Result play(LuteTournament.Match pairing,
            LuteMatchSeries.Format format, Deck first, Deck second,String firstName,String secondName,
            String firstProfile,String secondProfile) {
        var seating = new LuteSeating();
        RegisteredPlayer a = seating.opponent(0, new Deck(first), 2);
        RegisteredPlayer b = seating.opponent(1, new Deck(second), 2);
        a.setPlayer(GamePlayerUtil.createAiPlayer(firstName, 0, firstProfile));
        b.setPlayer(GamePlayerUtil.createAiPlayer(secondName, 1, secondProfile));
        var rules = new GameRules(NeoFormat.SELLADO.getGameType());
        rules.setGamesPerMatch(format == LuteMatchSeries.Format.BO1 ? 1 : format == LuteMatchSeries.Format.BO2 ? 2 : 3);
        rules.setAppliedVariants(seating.variants());
        NeoGame.applyNeoRules(rules);
        seating.configureRules(rules);
        var match = new Match(rules, List.of(a,b), "L.U.T.E. AI match");
        var series = new LuteMatchSeries(format);
        // Never create a result from an incomplete game or an artificial draw.
        // BO3 draws can extend play, but the alpha guards against endless series.
        while (series.result().isEmpty()) {
            if (Thread.currentThread().isInterrupted() || series.games().size() >= 32) return null;
            var game = match.createGame();
            game.setNoGUIUser();
            match.startGame(game, () -> SafeAi.protect(game));
            var outcome = match.getOutcomeById(game.getId());
            if (!game.isGameOver() || outcome == null) return null;
            var winner = outcome.getWinningPlayer();
            if (winner == a) series.game(LuteMatchSeries.Outcome.FIRST);
            else if (winner == b) series.game(LuteMatchSeries.Outcome.SECOND);
            else if (outcome.isDraw()) series.game(LuteMatchSeries.Outcome.DRAW);
            else return null;
        }
        return LuteTournament.Result.played(pairing, series);
    }
}
