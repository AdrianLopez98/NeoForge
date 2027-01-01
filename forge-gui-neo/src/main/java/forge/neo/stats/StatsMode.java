package forge.neo.stats;

import java.util.Set;

import forge.game.GameType;
import forge.neo.NeoText;
import forge.neo.horde.HordeBattle;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;

/**
 * De que modo es una partida, para las estadisticas.
 *
 * <p>⚠️ <b>Se escribe en el disco del jugador</b> ({@link GameLog#mode}): un nombre
 * de estos no se cambia nunca. Un modo nuevo trae el suyo, y su texto en
 * {@link #label} ({@code statscheck} lo mira).
 *
 * <p>No vale con el {@code Ending} de la pantalla final: la Horda de Ascenso y
 * Planar Conquest acaban con la de Rogue Commander porque el boton es el mismo.
 * Java puro: lo usa Android por el jar.
 */
public final class StatsMode {

    public static final String NORMAL = "NORMAL";
    public static final String ONLINE = "ONLINE";
    public static final String HORDE = "HORDE";
    public static final String TOURNAMENT = "TOURNAMENT";
    public static final String LIMITED = "LIMITED";
    public static final String SERIES = "SERIES";
    public static final String QUEST = "QUEST";
    public static final String ASCENT = "ASCENT";
    public static final String ROGUE = "ROGUE";
    public static final String CONQUEST = "CONQUEST";
    public static final String LEAGUE = "LEAGUE";
    public static final String ADVENTURE = "ADVENTURE";
    public static final String LUTE = "LUTE";

    /** Todos. */
    public static final Set<String> ALL = Set.of(NORMAL, ONLINE, HORDE, TOURNAMENT, LIMITED, SERIES, QUEST, ASCENT,
            ROGUE, CONQUEST, LEAGUE, ADVENTURE, LUTE);

    private StatsMode() {
    }

    /** Los que se juegan igual que otro y solo el que los monta sabe cual es: el torneo y la serie. */
    private static volatile String playing;

    /** El modo de las partidas que vienen, o null para deducirlo. Quien lo pone lo quita al acabar. */
    public static void playing(final String mode) {
        playing = mode;
    }

    /**
     * El de una partida que montan {@link NeoGame#play} o el lanzador de Android.
     *
     * @param ending el nombre de {@code NeoMatchUI.Ending} si lo hay, o null. El nombre y no el enum: Android no tiene
     *               esa pantalla
     */
    public static String of(final NeoGame.Seating seating, final String ending, final NeoFormat format) {
        final String said = playing;
        if (said != null) {
            return said;
        }
        if (seating instanceof HordeBattle horde) {
            return horde.isRaid() ? ASCENT : HORDE;
        }
        if (seating != null && seating.gameType() == GameType.PlanarConquest) {
            return CONQUEST;
        }
        if (seating instanceof forge.neo.lute.LuteSeating) {
            return LUTE;
        }
        if (ending != null && !NORMAL.equals(ending) && ALL.contains(ending)) {
            return ending;
        }
        return format == NeoFormat.DRAFT || format == NeoFormat.SELLADO ? LIMITED : NORMAL;
    }

    /** Se juega con un mazo de tu lista, asi que cuenta para ese mazo. En los demas el mazo es del modo. */
    static boolean withYourDeck(final String mode) {
        return NORMAL.equals(mode) || ONLINE.equals(mode) || HORDE.equals(mode) || TOURNAMENT.equals(mode);
    }

    /** Salir en los primeros turnos no es perder: ver {@link GameRecorder#IGNORE_QUIT_TURNS}. */
    static boolean casual(final String mode) {
        return NORMAL.equals(mode) || ONLINE.equals(mode) || HORDE.equals(mode);
    }

    /** Como se llama en pantalla: el formato en una partida suelta, el nombre del menu en los demas. */
    public static String label(final GameLog g) {
        final String key = switch (g.mode == null ? "" : g.mode) {
            case LIMITED, ONLINE, SERIES -> "history.mode." + g.mode;
            case HORDE, TOURNAMENT, QUEST, ASCENT, ROGUE, CONQUEST, LEAGUE, ADVENTURE, LUTE ->
                    "menu." + g.mode.toLowerCase(java.util.Locale.ROOT);
            default -> null;
        };
        if (key != null) {
            return NeoText.get(key);
        }
        try {
            return NeoFormat.valueOf(g.format).getLabel();
        } catch (final IllegalArgumentException | NullPointerException e) {
            return String.valueOf(g.format);
        }
    }

    /** Los mazos de draft no tienen un nombre que contar, y como llame otra persona al suyo es cosa suya. */
    static boolean namesDecks(final String mode) {
        return !LIMITED.equals(mode) && !SERIES.equals(mode) && !LUTE.equals(mode) && !ONLINE.equals(mode);
    }
}
