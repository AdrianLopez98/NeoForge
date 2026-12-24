package forge.neo.match;

import forge.game.Game;
import forge.neo.NeoSettings;

/**
 * <b>"La IA prueba varias jugadas antes de decidir"</b> (24-12-2026, auditoria):
 * el Flat Monte Carlo de Forge, que copia la partida y juega varias
 * continuaciones de cada opcion. Medido en una partida a cuatro en el PC: casi
 * el 40 % del trabajo del motor. Encendido de fabrica, como en Forge; apagado,
 * la IA decide solo con sus reglas de siempre: mas rapida y algo peor.
 *
 * <p>Solo APAGA: con el ajuste encendido manda lo que diga la preferencia de
 * Forge ({@code MATCH_AI_FLAT_MONTE_CARLO}), que ni se lee ni se escribe aqui.
 * Va en el gancho de todas las partidas ({@link SafeAi#hook}), despues de que
 * {@code HostedMatch} lo haya puesto y antes de que nadie juegue.
 */
public final class AiLookahead {

    private AiLookahead() {
    }

    /** En cada partida. */
    static void install(final Game game) {
        if (game != null && !NeoSettings.getBool(NeoSettings.AI_LOOKAHEAD, true)) {
            game.AI_FLAT_MONTE_CARLO = false;
        }
    }
}
