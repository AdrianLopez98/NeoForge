package forge.neo.deck;

import java.util.Map;

import forge.LobbyPlayer;
import forge.ai.LobbyPlayerAi;
import forge.game.GameEndReason;
import forge.game.GameOutcome;
import forge.game.Match;
import forge.game.player.GameLossReason;
import forge.game.player.PlayerStatistics;
import forge.game.player.RegisteredPlayer;
import forge.neo.NeoSettings;
import forge.neo.match.NeoFormat;

/**
 * <b>El record de cada mazo</b> en las partidas sueltas: ganadas y perdidas
 * (Discord, 24-12-2026).
 *
 * <p>Por formato y NOMBRE, como la marca de bracket ({@link DeckBracket}) y la
 * de {@link RivalDecks}: Android trabaja con resumenes, no con el Deck. Dos
 * mazos que se llamen igual en el mismo formato comparten record.
 *
 * <p>Solo la partida suelta que juegas tu contra la IA. Quest, Ascenso, draft,
 * torneos... llevan su propio marcador, y con dos personas en un ordenador no
 * hay un "tu". Un partido al mejor de 3 cuenta una vez. Los empates no cuentan.
 *
 * <p>Pura y compartida con Android por el jar.
 */
public final class DeckRecord {

    private final int won;
    private final int lost;

    private DeckRecord(final int won, final int lost) {
        this.won = won;
        this.lost = lost;
    }

    public int won() {
        return won;
    }

    public int lost() {
        return lost;
    }

    public boolean isEmpty() {
        return won == 0 && lost == 0;
    }

    private static String key(final NeoFormat format, final String deckName) {
        return "deckRecord." + format.name() + "." + deckName;
    }

    private static boolean valid(final NeoFormat format, final String deckName) {
        return format != null && deckName != null && !deckName.isEmpty();
    }

    /** Nunca null; sin partidas (o con lo guardado roto), a cero. */
    public static DeckRecord of(final NeoFormat format, final String deckName) {
        if (valid(format, deckName)) {
            final String s = NeoSettings.get(key(format, deckName), "");
            final int dash = s.indexOf('-');
            if (dash > 0) {
                try {
                    return new DeckRecord(Math.max(0, Integer.parseInt(s.substring(0, dash))),
                            Math.max(0, Integer.parseInt(s.substring(dash + 1))));
                } catch (final NumberFormatException e) {
                    // Tocado a mano: a cero.
                }
            }
        }
        return new DeckRecord(0, 0);
    }

    /**
     * El que se ENSENYA: null si no hay partidas o si el jugador ha apagado
     * verlo (Ajustes; Discord, 30-12-2026). Es lo que piden las pantallas, la
     * pastilla y el "poner a cero". Por debajo se sigue contando: al volver a
     * encenderlo no falta nada.
     */
    public static DeckRecord shown(final NeoFormat format, final String deckName) {
        if (!NeoSettings.getBool(NeoSettings.SHOW_DECK_RECORDS, true)) {
            return null;
        }
        final DeckRecord r = of(format, deckName);
        return r.isEmpty() ? null : r;
    }

    private static void put(final NeoFormat format, final String deckName, final int won, final int lost) {
        NeoSettings.set(key(format, deckName), won == 0 && lost == 0 ? null : won + "-" + lost);
        NeoSettings.save();
    }

    /** Apunta una partida. Con {@code youWon} a null (empate, a medias) no hace nada. */
    public static void add(final NeoFormat format, final String deckName, final Boolean youWon) {
        if (youWon == null || !valid(format, deckName)) {
            return;
        }
        final DeckRecord now = of(format, deckName);
        put(format, deckName, now.won + (youWon ? 1 : 0), now.lost + (youWon ? 0 : 1));
    }

    /** A cero: lo pide el jugador, o se ha borrado el mazo. */
    public static void clear(final NeoFormat format, final String deckName) {
        if (valid(format, deckName) && !of(format, deckName).isEmpty()) {
            put(format, deckName, 0, 0);
        }
    }

    /** Al renombrar el mazo, su record se va con el. */
    public static void rename(final NeoFormat format, final String from, final String to) {
        if (!valid(format, from) || !valid(format, to) || from.equals(to)) {
            return;
        }
        final DeckRecord had = of(format, from);
        if (!had.isEmpty()) {
            put(format, from, 0, 0);
            put(format, to, had.won, had.lost);
        }
    }

    /**
     * Si ese asiento ha ganado el partido (TRUE), lo ha perdido (FALSE) o no
     * cuenta (null: empate, cortado sin rendirse, o mas de una persona).
     *
     * <p>Se mira el asiento y no el nombre del ganador: por equipos ganas
     * aunque el ultimo golpe lo diera tu companyero. Salir a medias es
     * rendirse, que es como lo anota el motor.
     */
    public static Boolean outcome(final Match m, final RegisteredPlayer seat) {
        if (m == null || seat == null) {
            return null;
        }
        int people = 0;
        for (final RegisteredPlayer p : m.getPlayers()) {
            final LobbyPlayer who = p.getPlayer();
            people += who instanceof LobbyPlayerAi ? 0 : 1;
        }
        if (people > 1) {
            return null;
        }
        final int need = Math.max(1, m.getRules().getGamesToWinMatch());
        int wins = 0;
        GameOutcome last = null;
        for (final GameOutcome o : m.getOutcomes()) {
            last = o;
            wins += o.isWinner(seat) ? 1 : 0;
        }
        if (last == null) {
            return null;
        }
        if (wins >= need) {
            return Boolean.TRUE;
        }
        if (m.isMatchOver()) {
            return Boolean.FALSE;
        }
        // Sin ganador del partido: o empate, o te fuiste. Eliminado en una mesa
        // de cuatro y saliendo sin esperar al final tampoco lo hay, y es perder.
        final GameLossReason why = lossOf(last, seat);
        if (why == null || why == GameLossReason.IntentionalDraw || last.getWinCondition() == GameEndReason.Draw) {
            return null;
        }
        return need == 1 || why == GameLossReason.Conceded ? Boolean.FALSE : null;
    }

    private static GameLossReason lossOf(final GameOutcome game, final RegisteredPlayer seat) {
        for (final Map.Entry<RegisteredPlayer, PlayerStatistics> e : game) {
            if (e.getKey() == seat && e.getValue() != null && e.getValue().getOutcome() != null) {
                return e.getValue().getOutcome().lossState;
            }
        }
        return null;
    }
}
