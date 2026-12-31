package forge.neo.deck;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import forge.item.PaperCard;
import forge.neo.ascent.AscentSynergy;

/**
 * <b>Lo mas jugado con tu comandante</b>: el orden {@link DeckEditor.Sort#PLAYED}
 * del catalogo (Discord, 30-12-2026: ayuda para montar un mazo sin depender del
 * boca a boca).
 *
 * <p>Los datos son los de Forge ({@link AscentSynergy}: cuantos mazos reales de ese
 * comandante llevan cada carta), que ya van en el paquete: <b>sin internet</b>. Dos
 * criterios seguidos: cuantos mazos de ESTE comandante la llevan y, a igualdad,
 * cuantos de Commander en total. El segundo es lo que hace que sirva siempre: de
 * los comandantes jugables, Forge solo conoce unos mil, y con uno desconocido (o
 * sin elegir ninguno) salen las mas jugadas de sus colores en vez de nada.
 *
 * <p>La primera consulta carga 12 MB de disco: por eso {@link #warm} va fuera del
 * hilo de la interfaz antes de poner el orden. Compartida con Android.
 */
public final class PlayedWith {

    /** Lo de "en total", por nombre. No cambia: se calcula una vez. */
    private static volatile Map<String, Integer> overall;

    private final Map<String, Integer> withThese = new HashMap<>();

    private PlayedWith(final Collection<PaperCard> commanders) {
        for (final PaperCard c : commanders) {
            for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.poolOf(c)) {
                withThese.merge(e.getKey().getName(), e.getValue(), Integer::sum);
            }
        }
    }

    /** Carga los datos. Tarda: fuera del hilo de la interfaz. */
    public static void warm() {
        overall();
    }

    /** Si ya se puede preguntar sin esperar. */
    public static boolean isReady() {
        return overall != null;
    }

    private static Map<String, Integer> overall() {
        Map<String, Integer> all = overall;
        if (all == null) {
            all = new HashMap<>();
            for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.popularity()) {
                all.put(e.getKey().getName(), e.getValue());
            }
            overall = all;
        }
        return all;
    }

    private static PlayedWith last;
    private static List<String> lastOf;

    /** El de estos comandantes. Se guarda el ultimo: se pide en cada tecla del buscador. */
    public static synchronized PlayedWith of(final Collection<PaperCard> commanders) {
        final List<String> names = new ArrayList<>();
        for (final PaperCard c : commanders) {
            names.add(c.getName());
        }
        if (last == null || !names.equals(lastOf)) {
            last = new PlayedWith(commanders);
            lastOf = names;
        }
        return last;
    }

    /** Cuantos mazos de estos comandantes la llevan; 0 si ninguno o si Forge no los conoce. */
    public int decksWith(final PaperCard card) {
        return withThese.getOrDefault(card.getName(), 0);
    }

    /** Cuantos mazos de Commander la llevan, sea cual sea el comandante. */
    public static int decksOverall(final PaperCard card) {
        return overall().getOrDefault(card.getName(), 0);
    }
}
