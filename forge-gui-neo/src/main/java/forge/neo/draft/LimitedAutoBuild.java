package forge.neo.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.limited.SealedDeckBuilder;
import forge.item.PaperCard;

/**
 * Montar un mazo de 40 con un pool de limitado, <b>solo si el jugador lo pide</b>.
 *
 * <p>Hasta el 23-09-2026 el draft y el sellado montaban el mazo solos al
 * terminar, sin preguntar y sin forma de apagarlo. Reportado en itch.io por
 * alguien que juega limitado a diario: <i>"no one ever asked for this"</i> — y
 * como no habia boton de vaciar, antes de construir habia que sacar las 23
 * cartas una a una. Tenia razon: en limitado montar el mazo ES el juego. Ahora
 * el pool llega entero a la banda y esto solo corre desde el boton "Montar
 * solo" del editor.
 *
 * <p>Se usa {@code SealedDeckBuilder} y no {@code LimitedDeckBuilder}: el
 * segundo necesita que le digas los dos colores, y su clase de colores no es
 * publica fuera de su paquete. El de sellado los elige solo.
 */
public final class LimitedAutoBuild {

    private LimitedAutoBuild() {
    }

    /**
     * El mazo principal que montaria el motor con ese pool, o null si no puede.
     *
     * <p>Las cartas que no son basicas se devuelven <b>con la impresion que
     * hay en el pool</b>. El motor a veces contesta con otra impresion de la
     * misma carta, y entonces al sacarla de la banda no se encontraba: la
     * carta quedaba a la vez en el mazo y en el pool, y el pool crecia solo.
     */
    public static CardPool build(final List<PaperCard> pool, final String landSetCode) {
        final CardPool all = tryBuild(pool, landSetCode);
        if (all != null || pool == null) {
            return all;
        }
        // El montador de Forge revienta si el mazo que elige no tiene color: no
        // sabe que tierras ponerle ("Add Lands to empty deck list!"). Pasa con
        // pozos llenos de artefactos, como los de Antiquities. Solo con las de color.
        final List<PaperCard> coloured = new ArrayList<>(pool);
        coloured.removeIf(c -> c.getRules().getColor().isColorless());
        return coloured.size() == pool.size() ? null : tryBuild(coloured, landSetCode);
    }

    /** De cuantas cartas se monta un mazo: unos treinta sobres, de sobra para dos colores. */
    private static final int ENOUGH = 400;
    /** Un sellado no pasa de aqui: doce sobres de Commander, de veinte cartas, son 240. */
    private static final int LIMITED = 300;

    /**
     * Lo mejor de la coleccion de una serie, que crece con cajas enteras. El montador de Forge esta hecho para seis sobres: mete
     * <b>todos</b> los planeswalkers que haya, y con miles de cartas salian mazos de 8
     * tierras y tardaba segundos. Las notas son las suyas, las de draft.
     *
     * @param commander con todos los que puedan ser comandante: dejar fuera a uno flojo
     *                  puede ser dejar el mazo sin quien lo lleve
     */
    public static List<PaperCard> best(final List<PaperCard> pool, final boolean commander) {
        final List<PaperCard> sorted = new ArrayList<>(pool);
        sorted.sort(Comparator.comparingDouble((PaperCard c) -> -CardRanker.getRawScore(c)));
        final Map<String, Integer> copies = new HashMap<>();
        final List<PaperCard> out = new ArrayList<>();
        int walkers = 0;
        for (final PaperCard c : sorted) {
            if (commander && c.getRules().canBeCommander()) {
                out.add(c);
                continue;
            }
            final boolean walker = c.getRules().getType().isPlaneswalker();
            if (out.size() < ENOUGH && copies.merge(c.getName(), 1, Integer::sum) <= 4 && (!walker || walkers++ < 2)) {
                out.add(c);
            }
        }
        return out;
    }

    /** El pozo tal cual si es de un draft o de un sellado; si es de una serie, {@link #best}. */
    static List<PaperCard> trim(final List<PaperCard> pool, final boolean commander) {
        return pool.size() <= LIMITED ? pool : best(pool, commander);
    }

    private static CardPool tryBuild(final List<PaperCard> pool, final String landSetCode) {
        if (pool == null || pool.isEmpty()) {
            return null;
        }
        final Deck built;
        try {
            built = landSetCode == null
                    ? new SealedDeckBuilder(new ArrayList<>(pool)).buildDeck()
                    : new SealedDeckBuilder(new ArrayList<>(pool)).buildDeck(landSetCode);
        } catch (final RuntimeException e) {
            System.err.println("[limitado] no se ha podido montar el mazo: " + e);
            return null;
        }
        if (built == null || built.getMain().isEmpty()) {
            return null;
        }
        final CardPool out = fromPool(built.getMain(), new ArrayList<>(pool));
        return out.isEmpty() ? null : out;
    }

    /**
     * Lo que ha elegido el montador, pero con las cartas que de verdad hay: a
     * veces contesta con otra impresion. Se van sacando de {@code left}, y las
     * basicas no, que son gratis.
     */
    public static CardPool fromPool(final CardPool chosen, final List<PaperCard> left) {
        final CardPool out = new CardPool();
        for (final Map.Entry<PaperCard, Integer> e : chosen) {
            final PaperCard card = e.getKey();
            for (int i = 0; i < e.getValue(); i++) {
                if (DraftDeckContext.isBasic(card)) {
                    out.add(card);
                    continue;
                }
                final PaperCard mine = takeSame(left, card);
                if (mine != null) {
                    out.add(mine);
                }
            }
        }
        return out;
    }

    /** Saca del pool esa impresion, o si no esta, otra de la misma carta. */
    private static PaperCard takeSame(final List<PaperCard> left, final PaperCard card) {
        final int exact = left.indexOf(card);
        if (exact >= 0) {
            return left.remove(exact);
        }
        final String name = DraftDeckContext.normalizedName(card.getName());
        for (int i = 0; i < left.size(); i++) {
            if (DraftDeckContext.normalizedName(left.get(i).getName()).equals(name)) {
                return left.remove(i);
            }
        }
        return null;
    }

    /** Las cartas del pool que no son basicas, mazo y banda juntos. */
    public static List<PaperCard> poolOf(final Deck deck) {
        final List<PaperCard> out = new ArrayList<>();
        if (deck == null) {
            return out;
        }
        for (final CardPool section : new CardPool[] {
                deck.get(forge.deck.DeckSection.Sideboard), deck.getMain(),
                deck.get(forge.deck.DeckSection.Conspiracy)}) {
            if (section == null) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : section) {
                if (DraftDeckContext.isBasic(e.getKey())) {
                    continue;
                }
                for (int i = 0; i < e.getValue(); i++) {
                    out.add(e.getKey());
                }
            }
        }
        return out;
    }
}
