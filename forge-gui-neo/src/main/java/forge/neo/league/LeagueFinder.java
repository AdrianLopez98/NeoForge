package forge.neo.league;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardEdition;
import forge.card.CardType;
import forge.item.PaperCard;
import forge.neo.quest.PackContents;
import forge.util.CardTranslation;

/**
 * Encontrar una carta en la Liga: en que sobres sale y los filtros de la fabrica
 * (Discord, 31-12-2026: <i>"that way we can search all sets for the cards we need"</i>).
 * Sin JavaFX: lo usa tambien Android.
 */
public final class LeagueFinder {

    /** Con menos letras salen casi todas las expansiones. */
    private static final int LETTERS = 3;
    /** El ultimo boton del coste es "7 o mas". */
    public static final int TOP_COST = 7;

    private LeagueFinder() {
    }

    /** De que tipo es la carta. {@link #key} es su texto. */
    public enum Kind {
        ALL("league.rarity.all"), CREATURE("group.creatures"), SPELL("group.spells"), ARTIFACT("group.artifacts"),
        ENCHANTMENT("group.enchantments"), PLANESWALKER("group.planeswalkers"), LAND("group.lands");

        public final String key;

        Kind(final String key) {
            this.key = key;
        }

        public boolean is(final PaperCard c) {
            final CardType t = c.getRules().getType();
            return switch (this) {
                case ALL -> true;
                case CREATURE -> t.isCreature();
                case SPELL -> t.isInstant() || t.isSorcery();
                case ARTIFACT -> t.isArtifact();
                case ENCHANTMENT -> t.isEnchantment();
                case PLANESWALKER -> t.isPlaneswalker();
                case LAND -> t.isLand();
            };
        }
    }

    /** @param cost -1 = cualquiera; {@link #TOP_COST} = ese o mas */
    public static boolean costs(final PaperCard c, final int cost) {
        // Las tierras no cuestan 0: no se lanzan.
        return cost < 0 || !(c.getRules().getType().isLand() && c.getRules().getManaCost().isNoCost())
                && Math.min(TOP_COST, c.getRules().getManaCost().getCMC()) == cost;
    }

    /** Una expansion que casa: por su nombre ({@code card} null) o porque en su sobre sale esa carta. */
    public record Hit(CardEdition set, PaperCard card, double perPack) {
        public int oneIn() {
            return PackContents.oneIn(perPack);
        }
    }

    /** Las que se llaman asi, en su orden de siempre. Inmediato. */
    public static List<Hit> byName(final List<CardEdition> sets, final String text) {
        final String q = clean(text);
        final List<Hit> out = new ArrayList<>();
        for (final CardEdition e : sets) {
            if (q.isEmpty() || e.getName().toLowerCase(Locale.ROOT).contains(q) || e.getCode().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(new Hit(e, null, 0));
            }
        }
        return out;
    }

    /**
     * Las de {@link #byName} y, detras, aquellas en cuyo sobre sale una carta que se llama asi: la que
     * mejor casa y, entre iguales, donde sale mas a menudo. La primera vez monta todos los sobres:
     * fuera del hilo de la pantalla.
     */
    public static List<Hit> find(final List<CardEdition> sets, final String text) {
        final String q = clean(text);
        final List<Hit> out = byName(sets, text);
        if (q.length() < LETTERS) {
            return out;
        }
        final Map<String, Integer> ranks = new HashMap<>();
        final Map<Hit, Integer> found = new HashMap<>();
        for (final CardEdition e : sets) {
            if (out.stream().anyMatch(h -> h.set() == e)) {
                continue;
            }
            // Una carta con varias impresiones en el sobre suma las de todas.
            final Map<String, Hit> inPack = new HashMap<>();
            for (final PackContents.Pull p : PackContents.of(e)) {
                final PaperCard c = p.getCard();
                if (ranks.computeIfAbsent(c.getName(), n -> rank(n, q)) < 3) {
                    inPack.merge(c.getName(), new Hit(e, c, p.getPerPack()), (a, b) -> new Hit(e, a.card(), a.perPack() + b.perPack()));
                }
            }
            inPack.values().stream().min(Comparator.comparingInt((Hit h) -> ranks.get(h.card().getName()))
                    .thenComparingDouble(h -> -h.perPack()).thenComparing(h -> h.card().getName()))
                    .ifPresent(h -> found.put(h, ranks.get(h.card().getName())));
        }
        found.keySet().stream().sorted(Comparator.comparingInt((Hit h) -> found.get(h))
                .thenComparingDouble(h -> -h.perPack()).thenComparing(h -> h.set().getName())).forEach(out::add);
        return out;
    }

    /** 0 se llama asi, 1 empieza asi, 2 lo lleva dentro, 3 no. En ingles y en tu idioma. */
    private static int rank(final String name, final String q) {
        return Math.min(rankOf(name, q), rankOf(CardTranslation.getTranslatedName(name), q));
    }

    private static int rankOf(final String name, final String q) {
        final String n = name.toLowerCase(Locale.ROOT);
        return n.equals(q) ? 0 : n.startsWith(q) ? 1 : n.contains(q) ? 2 : 3;
    }

    private static String clean(final String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}
