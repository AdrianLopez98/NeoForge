package forge.neo.deck;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * <b>Que cambia de un mazo a otro</b> (Discord, 18-12-2026: <i>"Display which
 * cards have been added or removed between the two decklists"</i>). Sin JavaFX,
 * para que lo pueda usar tambien Android por el jar.
 *
 * <p>Se compara <b>por nombre de carta</b>, no por impresion: cambiar el arte de
 * un Sol Ring no es cambiar el mazo, y eso es lo que se quiere ver. Cada seccion
 * por su lado (comandante, mazo, banquillo, y las raras si alguno las trae), y
 * una carta que pasa del mazo al banquillo sale en las dos: es lo que ha pasado.
 */
public final class DeckDiff {

    /** Una carta y cuantas copias: positivo en "anyadidas", positivo tambien en "quitadas". */
    public record Change(String name, int count) { }

    /** Lo que cambia en una seccion. Las listas van por nombre. */
    public record Section(DeckSection section, List<Change> removed, List<Change> added) {
        public boolean isEmpty() {
            return removed.isEmpty() && added.isEmpty();
        }
    }

    private final List<Section> sections;
    private final int common;
    private final int removedCopies;
    private final int addedCopies;

    private DeckDiff(final List<Section> sections, final int common,
                     final int removedCopies, final int addedCopies) {
        this.sections = sections;
        this.common = common;
        this.removedCopies = removedCopies;
        this.addedCopies = addedCopies;
    }

    /**
     * Lo que hay que quitarle a {@code from} y anyadirle para tener {@code to}.
     * Un mazo null cuenta como vacio.
     */
    public static DeckDiff of(final Deck from, final Deck to) {
        final List<Section> out = new ArrayList<>();
        int common = 0;
        int removedCopies = 0;
        int addedCopies = 0;
        for (final DeckSection s : ORDER) {
            final Map<String, Integer> a = counts(from, s);
            final Map<String, Integer> b = counts(to, s);
            if (a.isEmpty() && b.isEmpty()) {
                continue;
            }
            final List<Change> removed = new ArrayList<>();
            final List<Change> added = new ArrayList<>();
            final Map<String, Integer> names = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            names.putAll(a);
            names.putAll(b);
            for (final String name : names.keySet()) {
                final int was = a.getOrDefault(name, 0);
                final int now = b.getOrDefault(name, 0);
                common += Math.min(was, now);
                if (was > now) {
                    removed.add(new Change(name, was - now));
                    removedCopies += was - now;
                } else if (now > was) {
                    added.add(new Change(name, now - was));
                    addedCopies += now - was;
                }
            }
            final Section section = new Section(s, Collections.unmodifiableList(removed),
                    Collections.unmodifiableList(added));
            if (!section.isEmpty()) {
                out.add(section);
            }
        }
        return new DeckDiff(Collections.unmodifiableList(out), common, removedCopies, addedCopies);
    }

    /** El comandante primero: es lo primero que se mira de un mazo de Commander. */
    private static final List<DeckSection> ORDER;

    static {
        final List<DeckSection> order = new ArrayList<>();
        order.add(DeckSection.Commander);
        for (final DeckSection s : DeckSection.values()) {
            if (s != DeckSection.Commander) {
                order.add(s);
            }
        }
        ORDER = Collections.unmodifiableList(order);
    }

    /** Copias por nombre de esa seccion, sin distinguir mayusculas (los .dck a mano). */
    static Map<String, Integer> counts(final Deck deck, final DeckSection section) {
        final Map<String, Integer> out = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        final CardPool pool = deck == null || !deck.has(section) ? null : deck.get(section);
        if (pool == null) {
            return out;
        }
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0) {
                continue;
            }
            out.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        }
        return out;
    }

    /** Las secciones con algun cambio: comandante, mazo, banquillo y las raras, en el orden de Forge. */
    public List<Section> sections() {
        return sections;
    }

    /** Si los dos mazos llevan exactamente las mismas cartas. */
    public boolean isSame() {
        return sections.isEmpty();
    }

    /** Copias que estan en los dos (en la misma seccion). */
    public int common() {
        return common;
    }

    public int removedCopies() {
        return removedCopies;
    }

    public int addedCopies() {
        return addedCopies;
    }
}
