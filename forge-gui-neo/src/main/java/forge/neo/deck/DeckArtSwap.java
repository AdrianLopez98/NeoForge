package forge.neo.deck;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.card.OwnImage;

/**
 * <b>Cambiar el arte de todo el mazo de golpe</b> (Reddit, 25-12-2026: un mazo
 * entero de Final Fantasy, o de una epoca, sin ir carta por carta). Se marcan
 * expansiones y cada carta que tenga impresion en alguna se pone la suya; las
 * demas <b>se quedan como estan</b>.
 *
 * <p>Se construye al abrir la ventana ({@link DeckEditor#artSwap()}) y mira
 * todo una vez: marcar una casilla solo cuenta sobre lo ya mirado.
 *
 * <p>Que impresion se pone si hay varias, siempre la misma: primero las
 * expansiones de verdad (antes que las de Commander, y estas antes que las
 * promos), de esas la mas nueva, y dentro de ella la normal: la que no es full
 * art, con el numero de arte mas bajo (<b>nunca</b> comparando el numero de
 * coleccion, que es un texto: ver {@code UniquePrints}).
 *
 * <p>No se tocan: la carta que ya va con una de las marcadas, y la que lleva
 * una imagen propia ({@link OwnImage}), que alguien la ha puesto a mano.
 *
 * <p>Lo usa Android por el jar: sin JavaFX ni nada de Java 11.
 */
public final class DeckArtSwap {

    /** Donde se cambia. Los planos, esquemas y conspiraciones se quedan como estan. */
    private static final DeckSection[] SECTIONS =
            {DeckSection.Main, DeckSection.Commander, DeckSection.Sideboard};

    /** Unas copias de una impresion y las que podria llevar, por expansion. */
    private static final class Row {
        final DeckSection section;
        final PaperCard card;
        final int copies;
        final Map<String, PaperCard> bySet;

        Row(final DeckSection section, final PaperCard card, final int copies, final Map<String, PaperCard> bySet) {
            this.section = section;
            this.card = card;
            this.copies = copies;
            this.bySet = bySet;
        }
    }

    /** Un cambio hecho: {@code copies} copias que eran {@code from} y ahora son {@code to}. */
    static final class Change {
        final DeckSection section;
        final PaperCard from;
        final PaperCard to;
        final int copies;

        Change(final DeckSection section, final PaperCard from, final PaperCard to, final int copies) {
            this.section = section;
            this.from = from;
            this.to = to;
            this.copies = copies;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Integer> copiesBySet = new java.util.HashMap<>();
    private final List<CardEdition> editions = new ArrayList<>();
    private int total;

    DeckArtSwap(final DeckEditor editor, final Deck deck) {
        final Map<String, CardEdition> seen = new LinkedHashMap<>();
        for (final DeckSection section : SECTIONS) {
            if (!deck.has(section)) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : deck.get(section)) {
                final PaperCard card = e.getKey();
                total += e.getValue();
                if (OwnImage.isOwn(card.getImageKey(false))) {
                    continue;
                }
                final Map<String, PaperCard> bySet = new LinkedHashMap<>();
                for (final PaperCard p : editor.printingsOf(card)) {
                    final CardEdition ed = edition(p.getEdition());
                    if (ed == null || ed.getDate() == null) {
                        continue;
                    }
                    seen.put(ed.getCode(), ed);
                    final PaperCard before = bySet.get(ed.getCode());
                    if (before == null || plainer(p, before)) {
                        bySet.put(ed.getCode(), p);
                    }
                }
                for (final String code : bySet.keySet()) {
                    copiesBySet.merge(code, e.getValue(), Integer::sum);
                }
                rows.add(new Row(section, card, e.getValue(), bySet));
            }
        }
        editions.addAll(seen.values());
        editions.sort(Comparator.comparing(CardEdition::getDate).thenComparing(CardEdition::getCode));
    }

    /** Las expansiones en las que hay alguna carta del mazo, de la mas vieja a la mas nueva. */
    public List<CardEdition> editions() {
        return editions;
    }

    /** Cuantas cartas del mazo (con sus copias) estan en esa expansion. */
    public int cardsIn(final String code) {
        return copiesBySet.getOrDefault(code, 0);
    }

    /** Las cartas del mazo, comandante y banquillo incluidos. */
    public int total() {
        return total;
    }

    /** Cuantas cambiarian con esas expansiones. */
    public int count(final Collection<String> codes) {
        int n = 0;
        for (final Change c : changes(codes)) {
            n += c.copies;
        }
        return n;
    }

    /**
     * Las marcadas y todas las que hay entre la mas vieja y la mas nueva de
     * ellas: el "desde Innistrad hasta Return to Ravnica", sin otro control.
     */
    public List<String> withBetween(final Collection<String> codes) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < editions.size(); i++) {
            if (codes.contains(editions.get(i).getCode())) {
                first = first < 0 ? i : first;
                last = i;
            }
        }
        final List<String> out = new ArrayList<>();
        for (int i = Math.max(0, first); i <= last; i++) {
            out.add(editions.get(i).getCode());
        }
        return out;
    }

    /** Que se cambia con esas expansiones. */
    List<Change> changes(final Collection<String> codes) {
        final List<Change> out = new ArrayList<>();
        if (codes == null || codes.isEmpty()) {
            return out;
        }
        final Set<String> wanted = new HashSet<>(codes);
        for (final Row row : rows) {
            if (wanted.contains(row.card.getEdition())) {
                continue;
            }
            PaperCard best = null;
            for (final Map.Entry<String, PaperCard> e : row.bySet.entrySet()) {
                if (wanted.contains(e.getKey()) && (best == null || goesBefore(e.getValue(), best))) {
                    best = e.getValue();
                }
            }
            if (best == null) {
                continue;
            }
            final PaperCard to = row.card.isFoil() ? best.getFoiled() : best.isFoil() ? best.getUnFoiled() : best;
            if (!to.equals(row.card)) {
                out.add(new Change(row.section, row.card, to, row.copies));
            }
        }
        return out;
    }

    /** Hace los cambios y devuelve los que de verdad se han hecho, para poder volver. */
    static List<Change> apply(final Deck deck, final List<Change> changes) {
        final List<Change> done = new ArrayList<>();
        for (final Change c : changes) {
            if (!deck.has(c.section)) {
                continue;
            }
            final CardPool pool = deck.get(c.section);
            final int n = Math.min(c.copies, pool.count(c.from));
            if (n > 0) {
                pool.remove(c.from, n);
                pool.add(c.to, n);
                done.add(new Change(c.section, c.from, c.to, n));
            }
        }
        return done;
    }

    /**
     * Lo contrario. Con tope en lo que queda: si entretanto se han quitado
     * copias, o se les ha cambiado el arte a mano, esas no vuelven.
     */
    static List<Change> back(final List<Change> done) {
        final List<Change> out = new ArrayList<>();
        for (final Change c : done) {
            out.add(new Change(c.section, c.to, c.from, c.copies));
        }
        return out;
    }

    /** Entre dos de la misma expansion, si {@code a} es la normal. */
    private static boolean plainer(final PaperCard a, final PaperCard b) {
        final boolean fullA = FullArt.is(a);
        if (fullA != FullArt.is(b)) {
            return !fullA;
        }
        return a.getArtIndex() < b.getArtIndex();
    }

    /** Entre dos de expansiones distintas, cual se pone. */
    private static boolean goesBefore(final PaperCard a, final PaperCard b) {
        final CardEdition ea = edition(a.getEdition());
        final CardEdition eb = edition(b.getEdition());
        final int byKind = Integer.compare(kind(ea), kind(eb));
        if (byKind != 0) {
            return byKind < 0;
        }
        final Date da = ea.getDate();
        final int byDate = eb.getDate().compareTo(da);
        return byDate != 0 ? byDate < 0 : ea.getCode().compareTo(eb.getCode()) < 0;
    }

    private static int kind(final CardEdition ed) {
        switch (ed.getType()) {
            case CORE:
            case EXPANSION:
                return 0;
            case PROMO:
            case ONLINE:
            case FUNNY:
            case OTHER:
            case UNKNOWN:
                return 2;
            default:
                return 1;
        }
    }

    private static CardEdition edition(final String code) {
        return FModel.getMagicDb().getEditions().get(code);
    }
}
