package forge.neo.match;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import forge.card.CardStateName;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardFaceView;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * <b>"Nombra una carta", con las de ESTA partida primero</b> (Discord,
 * 29-11-2026, con Conundrum Sphinx: <i>"only display card names that are
 * actually in your library"</i> ... <i>"Arena ... has a 'show all'
 * tickbox"</i>).
 *
 * <p>El motor manda los ~35.000 nombres ({@code chooseSingleCardFace}). El
 * dialogo ensenya de fabrica solo los que salen en la partida, y una casilla
 * "Ver todas" devuelve la lista entera: hay cartas que piden nombrar una que
 * NO esta (Demonic Consultation, Thassa's Oracle con Consultation).
 *
 * <p>Que cuenta como "de la partida", sin ensenyar nada oculto:
 * <ul>
 *   <li>de TU asiento, todas tus cartas (biblioteca incluida: tu lista la
 *       conoces);</li>
 *   <li>de los demas, lo que esta a la vista: campo, cementerio, exilio,
 *       mando y pila, y nada boca abajo.</li>
 * </ul>
 *
 * <p>Lee la partida: solo desde su hilo ({@link EngineThread}). Fuera de el,
 * o sin partida (invitado en red), null, y el dialogo sale como siempre. Sin
 * JavaFX: Android lo usa por el jar.
 */
public final class NamesInGame {

    private NamesInGame() {
    }

    /** A partir de cuantas opciones se filtra: solo la lista de TODOS los nombres. */
    public static final int FROM = 1000;

    private static final ZoneType[] SEEN = {
        ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Exile, ZoneType.Command, ZoneType.Stack,
    };

    /**
     * Si la eleccion es la de "nombra una carta" (los nombres de todas las
     * cartas, como {@link CardFaceView}).
     */
    public static boolean isCardNameChoice(final List<?> options) {
        return options != null && options.size() >= FROM && options.get(0) instanceof CardFaceView;
    }

    /**
     * Los nombres de la partida, o null si no se puede saber.
     *
     * @param mine si un jugador es de esta pantalla (se ven todas sus cartas)
     */
    public static Set<String> of(final Game game, final Predicate<Player> mine) {
        if (game == null || !EngineThread.check("NamesInGame")) {
            return null;
        }
        final Set<String> out = new HashSet<>();
        try {
            for (final Player p : game.getPlayers()) {
                final boolean own = mine.test(p);
                for (final Card c : own ? p.getAllCards() : p.getCardsIn(SEEN)) {
                    if (!own && c.isFaceDown()) {
                        continue;
                    }
                    add(out, c);
                }
            }
            for (final Card c : game.getStackZone().getCards()) {
                if (!c.isFaceDown()) {
                    add(out, c);
                }
            }
        } catch (final RuntimeException e) {
            return null;
        }
        return out.isEmpty() ? null : out;
    }

    /** Todas sus caras: una de dos caras o partida se nombra por cualquiera. */
    private static void add(final Set<String> out, final Card c) {
        if (c.isToken()) {
            return;
        }
        for (final CardStateName s : c.getStates()) {
            final String n = c.getState(s).getName();
            if (n != null && !n.isEmpty()) {
                out.add(n);
            }
        }
    }

    /** Si una opcion de la lista es de la partida. */
    public static boolean contains(final Set<String> names, final Object option) {
        return option instanceof CardFaceView && names.contains(((CardFaceView) option).getName());
    }
}
