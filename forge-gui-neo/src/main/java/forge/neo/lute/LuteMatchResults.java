package forge.neo.lute;

import forge.neo.match.NeoGame;
import static forge.neo.lute.LuteMatchSeries.Outcome;

/** Convert only real, fully reported Forge games into a scheduler result.
 * Human seat zero may be second in the scheduler's pairing. */
public final class LuteMatchResults {
    private LuteMatchResults() {}
    public static LuteTournament.Result fromEngine(LuteMatchSeries.Format format,
            LuteTournament.Match pairing, NeoGame.Result engine, boolean reverse, boolean human) {
        if (!engine.completed) return null;
        if (human && engine.luteMatchForfeited)
            return LuteTournament.Result.forfeit(pairing, reverse ? Outcome.FIRST : Outcome.SECOND);
        var series = new LuteMatchSeries(format);
        for (int seat : engine.gameWinners) {
            if (seat < -1 || seat > 1 || series.result().isPresent()) return null;
            series.game(seat == -1 ? Outcome.DRAW : (seat == 0) != reverse ? Outcome.FIRST : Outcome.SECOND);
        }
        if (series.result().isPresent()) return LuteTournament.Result.played(pairing, series);
        return null;
    }
}
