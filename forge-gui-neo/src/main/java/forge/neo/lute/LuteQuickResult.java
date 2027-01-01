package forge.neo.lute;

import java.util.Random;

import forge.neo.lute.LuteMatchSeries.Outcome;

/**
 * El partido entre dos rivales que nadie mira, en el acto: a cara o cruz.
 *
 * <p>Parece poco y es lo honesto. Con mazos de sobres, la nota de un mazo
 * ({@link LuteAiEvaluator#deckScore}) no dice quien gana: en 90 partidas de verdad entre
 * rivales ({@code lutecheck -Dneo.lute.measure=30}, 01-01-2027) gano el de mas nota 38. Una
 * formula con pinta de saber algo seria peor. Jugarlos todos de verdad son dos o tres
 * segundos por partida en un PC y mucho mas en un movil: el que quiera, puede verlos.
 */
public final class LuteQuickResult {

    private LuteQuickResult() {
    }

    static LuteTournament.Result of(final LutePracticeSession s, final LuteTournament.Match m) {
        final Random rnd = LuteEvent.random(s, m);
        final LuteMatchSeries series = new LuteMatchSeries(s.tournament().settings().matchFormat());
        while (series.result().isEmpty()) {
            series.game(rnd.nextBoolean() ? Outcome.FIRST : Outcome.SECOND);
        }
        return LuteTournament.Result.played(m, series);
    }
}
