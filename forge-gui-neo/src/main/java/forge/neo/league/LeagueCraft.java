package forge.neo.league;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.deck.DeckFormat;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;
import forge.neo.deck.DeckEditor;

/**
 * El polvo: deshaces lo que no usas y fabricas lo que te falta. Una carta que lleva
 * uno de tus mazos no se puede deshacer, ni suelta ni con "lo que sobra".
 *
 * <p>Deshacer da la cuarta parte de lo que cuesta fabricar una igual: se puede
 * cambiar de mazo, pero no convertir la coleccion entera en otra.
 */
public final class LeagueCraft {

    /** Cuantas copias de una carta sirven de algo en un mazo de 60. */
    private static final int PLAYSET = 4;

    private LeagueCraft() {
    }

    public static int gain(final CardRarity r) {
        return cost(r) / 4;
    }

    public static int cost(final CardRarity r) {
        switch (r) {
            case MythicRare:
                return 1600;
            case Rare:
            case Special:
                return 600;
            case Uncommon:
                return 120;
            default:
                return 40;
        }
    }

    /** Una copia de la lista: deshacer la cambia mientras se recorre. */
    private static List<Map.Entry<PaperCard, Integer>> entries(final League l) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : l.cards()) {
            out.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
        }
        return out;
    }

    /** Cuantas copias de esa impresion puedes deshacer. */
    public static int spare(final League l, final PaperCard c) {
        return Math.max(0, l.cards().count(c) - l.usedIn(c));
    }

    /** Deshace esas copias. Devuelve el polvo que da, o 0 si no se puede. */
    public static int breakUp(final League l, final PaperCard c, final int howMany) {
        final int gain = gain(c.getRarity()) * howMany;
        if (!l.breakUp(c, howMany, gain)) {
            return 0;
        }
        l.save();
        return gain;
    }

    /** Lo que pasa de cuatro copias (una en Commander) y no lleva ningun mazo: {cartas, polvo}. */
    public static int[] extras(final League l) {
        return extras(l, false);
    }

    /** Deshace todo lo de {@link #extras}. Devuelve {cartas, polvo}. */
    public static int[] breakExtras(final League l) {
        return extras(l, true);
    }

    private static int[] extras(final League l, final boolean really) {
        final int keep = l.isCommander() ? 1 : PLAYSET;
        final Map<String, Integer> byName = new java.util.HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : l.cards()) {
            byName.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        }
        int cards = 0;
        int dust = 0;
        for (final Map.Entry<PaperCard, Integer> e : entries(l)) {
            final PaperCard c = e.getKey();
            // De una carta que puedes llevar en cualquier cantidad no sobra ninguna.
            if (DeckFormat.canHaveAnyNumberOf(c)) {
                continue;
            }
            final int n = Math.min(spare(l, c), byName.get(c.getName()) - keep);
            if (n > 0) {
                byName.merge(c.getName(), -n, Integer::sum);
                cards += n;
                dust += gain(c.getRarity()) * n;
                if (really) {
                    l.breakUp(c, n, gain(c.getRarity()) * n);
                }
            }
        }
        if (really && cards > 0) {
            l.save();
        }
        return new int[] {cards, dust};
    }

    /**
     * Las cartas que se pueden fabricar: una por nombre, de las expansiones de tu liga
     * tengan sobres o no ({@link League#craftSets}), con la impresion mas nueva de ellas.
     */
    public static List<PaperCard> craftable(final League l, final String text, final Predicate<PaperCard> filter) {
        final String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        final Set<String> seen = new HashSet<>();
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : all(l)) {
            if (!seen.contains(c.getName()) && (filter == null || filter.test(c)) && (q.isEmpty() || matches(c, q))) {
                seen.add(c.getName());
                out.add(c);
            }
        }
        // Buscando, delante la que se llama ASI y luego las que empiezan asi:
        // "Opt" salia la duodecima, detras de "Optimistic Ensign".
        if (!q.isEmpty()) {
            final java.util.Map<PaperCard, Integer> rank = new java.util.HashMap<>();
            out.forEach(c -> rank.put(c, rank(c, q)));
            out.sort(java.util.Comparator.comparingInt(rank::get));
        }
        return out;
    }

    /** 0, se llama asi; 1, empieza asi; 2, lo lleva dentro; 3, nada. En ingles o en el idioma del jugador. */
    private static int rank(final PaperCard c, final String q) {
        final String mine = forge.util.CardTranslation.getTranslatedName(c.getName());
        return Math.min(rank(c.getName(), q), mine == null ? 3 : rank(mine, q));
    }

    private static int rank(final String name, final String q) {
        final String n = name.toLowerCase(Locale.ROOT);
        return n.equals(q) ? 0 : n.startsWith(q) ? 1 : n.contains(q) ? 2 : 3;
    }

    private static boolean matches(final PaperCard c, final String q) {
        return rank(c, q) < 3;
    }

    private static String cachedFor;
    private static List<PaperCard> cached = List.of();

    private static synchronized List<PaperCard> all(final League l) {
        final String key = l.pool().serialize();
        if (key.equals(cachedFor)) {
            return cached;
        }
        final Set<String> seen = new HashSet<>();
        final List<PaperCard> out = new ArrayList<>();
        for (final CardEdition e : l.craftSets()) {
            for (final CardEdition.EditionEntry in : e.getObtainableCards()) {
                if (!seen.add(in.name())) {
                    continue;
                }
                // La primera del fichero, que es la normal. Sin pedirla, el motor da la primera
                // CON LA IMAGEN YA BAJADA, y salian sin marco o de ficha de coleccion.
                PaperCard c = FModel.getMagicDb().getCommonCards().getCard(in.name(), e.getCode(), 1);
                if (c == null) {
                    c = FModel.getMagicDb().getCommonCards().getCard(in.name(), e.getCode());
                }
                if (c != null && c.getEdition().equals(e.getCode()) && !DeckEditor.isFreeBasic(c)
                        && !c.getName().startsWith("A-") && !AscentPool.isAnte(c)) {
                    out.add(c);
                } else {
                    seen.remove(in.name());
                }
            }
        }
        out.sort(java.util.Comparator.comparing(PaperCard::getName));
        cached = out;
        cachedFor = key;
        return out;
    }

    /**
     * Las impresiones entre las que se elige al fabricar (Discord, 30-12-2026): las de las
     * expansiones de tu liga, en el orden de {@link League#craftSets}, y dentro de cada una
     * la normal delante. La primera es la que sale en {@link #craftable}. El precio es el de
     * la rareza de la que elijas: cobrar la de otra daria polvo al deshacerla.
     */
    public static List<PaperCard> printings(final League l, final PaperCard card) {
        final List<PaperCard> out = new ArrayList<>();
        final List<PaperCard> known = FModel.getMagicDb().getCommonCards().getAllCards(card.getName(),
                c -> c.getName().equals(card.getName()));
        for (final CardEdition e : l.craftSets()) {
            final Set<String> numbers = new HashSet<>();
            known.stream().filter(c -> c.getEdition().equals(e.getCode()))
                    .sorted(java.util.Comparator.comparingInt(PaperCard::getArtIndex)).forEach(c -> {
                        if (numbers.isEmpty()) {
                            // Las conjuradas de Arena estan en la expansion, pero no se consiguen.
                            e.getObtainableCards().stream().filter(in -> in.name().equals(c.getName()))
                                    .forEach(in -> numbers.add(String.valueOf(in.collectorNumber())));
                        }
                        if (numbers.contains(String.valueOf(c.getCollectorNumber()))) {
                            out.add(c);
                        }
                    });
        }
        if (!out.contains(card)) {
            out.add(0, card);
        }
        return out;
    }

    /** Cual es, en corto: {@code FDN #123 (2 / 5)}. */
    public static String printingLabel(final List<PaperCard> all, final PaperCard c) {
        final String n = c.getCollectorNumber();
        return c.getEdition() + (n == null || n.isEmpty() || PaperCard.NO_COLLECTOR_NUMBER.equals(n) ? "" : " #" + n)
                + "  (" + (all.indexOf(c) + 1) + " / " + all.size() + ")";
    }

    /** Fabrica una. Devuelve las misiones que se completan, o null si no te llega el polvo. */
    public static List<LeagueMission> craft(final League l, final PaperCard c) {
        return l.craft(c, cost(c.getRarity()));
    }
}
