package forge.neo.lute;

import forge.neo.league.LeagueMatch;
import forge.neo.lute.LuteMatchSeries.Outcome;

/**
 * Del marcador de la mesa al resultado del torneo. El marcador es el de la Liga
 * ({@link LeagueMatch}), que ya sabe que irse a mitad es perder y que un partido roto
 * por el motor no cuenta para nadie.
 */
public final class LuteMatchResults {

    private LuteMatchResults() {
    }

    /** @param m tu marcador; eres el primero o el segundo del emparejamiento. Null si lo ha roto el motor */
    public static LuteTournament.Result of(final LuteTournament.Settings rules, final LuteTournament.Match pairing,
            final LeagueMatch m) {
        if (m == null) {
            return null;
        }
        return of(rules, pairing, m.yourGames, m.theirGames, pairing.first() == 0);
    }

    /**
     * @param a partidas de uno y {@code b} del otro
     * @param straight {@code a} es el primero del emparejamiento
     */
    static LuteTournament.Result of(final LuteTournament.Settings rules, final LuteTournament.Match pairing, final int a,
            final int b, final boolean straight) {
        final LuteMatchSeries series = new LuteMatchSeries(rules.matchFormat());
        final Outcome winner = (a > b) == straight ? Outcome.FIRST : Outcome.SECOND;
        final Outcome loser = winner == Outcome.FIRST ? Outcome.SECOND : Outcome.FIRST;
        if (a == b) {
            if (rules.format() == LuteTournament.Format.ELIMINATION) {
                return null;
            }
            while (series.result().isEmpty()) {
                series.game(Outcome.DRAW);
            }
            return LuteTournament.Result.played(pairing, series);
        }
        for (int i = 0; i < Math.min(a, b); i++) {
            series.game(loser);
        }
        while (series.result().isEmpty()) {
            series.game(winner);
        }
        return LuteTournament.Result.played(pairing, series);
    }

    /** Te has ido: lo pierdes. */
    public static LuteTournament.Result conceded(final LuteTournament.Match pairing) {
        return LuteTournament.Result.forfeit(pairing, pairing.first() == 0 ? Outcome.SECOND : Outcome.FIRST);
    }
}
