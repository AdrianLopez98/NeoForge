package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.deck.CardPool;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>La impresion de una carta que NO depende de tus ajustes</b>, para sortear
 * en Ascenso. Nunca para ensenyarla.
 *
 * <p>17-12-2026: el mismo codigo de run daba otro mazo de salida y otros
 * premios segun el arte preferido de Ajustes. Los sorteos miraban la rareza de
 * la impresion por defecto ({@code getUniqueCards()}), y esa la mueven la
 * politica de arte, el idioma de las cartas, las impresiones excluidas y el
 * arte elegido a mano: la misma carta es comun en una expansion y rara en otra.
 * O sea que un codigo compartido, el reto del dia y el de la semana no eran la
 * misma run para todos.
 *
 * <p>Aqui la impresion sale SIEMPRE de la misma regla, la de fabrica de
 * NeoForge ({@code LATEST_ART_CORE_EXPANSIONS_REPRINT_ONLY}, y dentro de la
 * expansion la normal, como {@link forge.neo.card.UniquePrints}): quien no ha
 * tocado el ajuste tiene las rarezas de siempre. ⚠️ No es la rareza mas baja
 * ({@code NeoCommanderDuels.lowestRarity}): con esa salia de los premios toda
 * carta que alguna vez fue comun.
 *
 * <p>⚠️ <b>Y el ORDEN tambien es arte.</b> Un mazo ({@code ItemPool}) es un
 * {@code ConcurrentHashMap} y el {@code hashCode} de una {@code PaperCard}
 * lleva la expansion y el numero: recorrer {@code deck.getMain()} da otro orden
 * con otra impresion. Todo lo que sortee, recorte o desempate recorriendo un
 * mazo va por {@link #inOrder}.
 *
 * <p>Compartida con Android: nada de API que no tenga en la 26.
 */
final class StablePrint {

    private StablePrint() {
    }

    private static final Map<String, PaperCard> CACHE = new ConcurrentHashMap<>();

    private static final CardDb.CardArtPreference POLICY =
            CardDb.CardArtPreference.LATEST_ART_CORE_EXPANSIONS_REPRINT_ONLY;

    /** La impresion fija de esa carta; si no hay ninguna que valga, la que llega. */
    static PaperCard of(final PaperCard card) {
        if (card == null || card.getRules() == null) {
            return card;
        }
        final PaperCard known = CACHE.get(card.getName());
        if (known != null) {
            return known;
        }
        final PaperCard best = compute(card);
        if (best == null) {
            return card;
        }
        CACHE.put(card.getName(), best);
        return best;
    }

    /** La rareza de esa carta en Ascenso, sea cual sea el arte que tengas delante. */
    static CardRarity rarity(final PaperCard card) {
        return of(card).getRarity();
    }

    private static PaperCard compute(final PaperCard card) {
        final CardDb db = FModel.getMagicDb().getCommonCards();
        final List<PaperCard> prints = new ArrayList<>();
        for (final PaperCard p : db.getAllCards(card.getRules())) {
            if (p.getRarity() != CardRarity.Special && p.getName().equals(card.getName())) {
                prints.add(p);
            }
        }
        PaperCard best = null;
        for (final PaperCard p : prints) {
            if (best == null || compare(db, p, best) < 0) {
                best = p;
            }
        }
        if (best != null && best.getArtIndex() > 1) {
            for (final PaperCard p : prints) {
                if (p.getArtIndex() == 1 && p.getEdition().equals(best.getEdition())) {
                    return p;
                }
            }
        }
        return best;
    }

    /**
     * El criterio de {@code CardDb.getBestUniquePrint} con la politica fija, sin
     * idioma ni exclusiones, y con desempate hasta el final: el orden en que el
     * motor lee las expansiones no puede decidir nada.
     */
    private static int compare(final CardDb db, final PaperCard a, final PaperCard b) {
        final CardEdition ea = FModel.getMagicDb().getEditions().get(a.getEdition());
        final CardEdition eb = FModel.getMagicDb().getEditions().get(b.getEdition());
        final Date da = ea == null ? null : ea.getDate();
        final Date dd = eb == null ? null : eb.getDate();
        if (da == null || dd == null) {
            if (da != null || dd != null) {
                return da != null ? -1 : 1;
            }
        } else if (ea != eb) {
            final int c = POLICY.compare(ea, eb);
            if (c != 0) {
                return c;
            }
        }
        int c = Integer.compare(db.isTraditionalFramePrint(a) ? 0 : 1, db.isTraditionalFramePrint(b) ? 0 : 1);
        if (c == 0) {
            c = a.getCollectorNumber().compareTo(b.getCollectorNumber());
        }
        if (c == 0) {
            c = a.getEdition().compareTo(b.getEdition());
        }
        return c != 0 ? c : Integer.compare(a.getArtIndex(), b.getArtIndex());
    }

    /**
     * Las cartas de un mazo en un orden que solo depende de sus NOMBRES (ver la
     * cabecera). Revuelto y no alfabetico: con el alfabetico, los empates de
     * coste de {@code AscentSeedDeck.trim} los ganaria siempre la A.
     */
    static List<Map.Entry<PaperCard, Integer>> inOrder(final CardPool pool) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.add(new java.util.AbstractMap.SimpleImmutableEntry<>(e.getKey(), e.getValue()));
        }
        out.sort(Comparator.comparingInt((Map.Entry<PaperCard, Integer> e) -> scramble(e.getKey().getName()))
                .thenComparing(e -> e.getKey().getName())
                .thenComparing(e -> e.getKey().getEdition())
                .thenComparing(e -> e.getKey().getCollectorNumber()));
        return out;
    }

    private static int scramble(final String name) {
        final int h = name.hashCode() * 0x9E3779B9;
        return h ^ (h >>> 15);
    }
}
