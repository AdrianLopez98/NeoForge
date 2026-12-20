package forge.neo.draft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.gamemodes.limited.CardRanker;
import forge.item.PaperCard;

/**
 * <b>Un mazo de limitado sin basicas gratis</b> ("desert cube"; Discord,
 * 29-11-2026): se monta <b>solo</b> con lo drafteado, tierras incluidas.
 *
 * <p>Hace falta uno propio porque el de Forge ({@code LimitedDeckBuilder}) no
 * sabe: pone al menos dos basicas de cada color y rellena con basicas hasta 40.
 * Lo usan los rivales ({@link NoBasicsDraft}) y "Montar solo" del editor.
 *
 * <p>Elige los colores mirando a la vez las cartas y <b>las tierras que los
 * pagan</b>: un mazo con las mejores cartas y sin como lanzarlas no es un mazo.
 */
public final class NoBasicsDeck {

    /** La marca en el mazo humano del evento, como {@link CommanderDraft#TAG}. */
    public static final String TAG = "NoBasicsDraft";

    static final int SIZE = 40;
    static final int LANDS = 17;

    private NoBasicsDeck() {
    }

    public static boolean is(final Deck deck) {
        return deck != null && deck.getTags().contains(TAG);
    }

    // ------------------------------------------------------------------
    //  Que colores da una tierra
    // ------------------------------------------------------------------

    static boolean isLand(final PaperCard c) {
        return c.getRules().getType().isLand();
    }

    /**
     * Los colores (mascara WUBRG) que da esa tierra en un mazo sin basicas. Una
     * que busca "una basica" a secas no da nada: no hay ninguna que buscar.
     */
    static int produces(final PaperCard land) {
        final String text = land.getRules().getOracleText() == null ? ""
                : land.getRules().getOracleText().toLowerCase(Locale.ROOT);
        if (text.contains("any color") || text.contains("any one color")
                || text.contains("any combination of colors") || text.contains("any type")) {
            return 31;
        }
        return land.getRules().getDeckbuildingColors().getColor() & 31;
    }

    private static int colours(final PaperCard spell) {
        return spell.getRules().getDeckbuildingColors().getColor() & 31;
    }

    private static int cmc(final PaperCard c) {
        return c.getRules().getManaCost().getCMC();
    }

    private static double score(final PaperCard c) {
        // Las que no estan en ninguna lista salen con un valor absurdo: son flojas, no veneno.
        return Math.max(10, CardRanker.getRawScore(c));
    }

    // ------------------------------------------------------------------
    //  El mazo
    // ------------------------------------------------------------------

    /** El mazo de un rival: principal, banda y conspiraciones. */
    static Deck forRival(final List<PaperCard> pool) {
        final Deck out = new Deck("Draft");
        final List<PaperCard> left = new ArrayList<>(pool);
        for (final PaperCard c : build(pool, true)) {
            out.getMain().add(c);
            left.remove(c);
        }
        for (final PaperCard c : left) {
            out.getOrCreate(c.getRules().getType().isConspiracy()
                    ? DeckSection.Conspiracy : DeckSection.Sideboard).add(c);
        }
        out.getOrCreate(DeckSection.Sideboard);
        return out;
    }

    /** "Montar solo": el principal sacado de ese pool, o null si no hay cartas. */
    public static CardPool autoBuild(final List<PaperCard> pool) {
        final CardPool out = new CardPool();
        if (pool != null) {
            out.add(build(pool, false));
        }
        return out.isEmpty() ? null : out;
    }

    /**
     * Las 40 cartas (o todas, si el pool no llega).
     *
     * @param ai el mazo lo va a jugar la IA: las cartas que no sabe jugar, las ultimas
     */
    private static List<PaperCard> build(final List<PaperCard> pool, final boolean ai) {
        final List<PaperCard> lands = new ArrayList<>();
        final List<PaperCard> spells = new ArrayList<>();
        final List<PaperCard> last = new ArrayList<>();
        for (final PaperCard c : pool) {
            if (c.getRules().getType().isConspiracy()) {
                continue;
            }
            if (isLand(c)) {
                lands.add(c);
            } else if (ai && forge.card.CardAiHints.isRemovedFromAiDecks(c.getRules())) {
                last.add(c);
            } else {
                spells.add(c);
            }
        }
        final Map<PaperCard, Double> scores = new HashMap<>();
        for (final PaperCard c : spells) {
            scores.put(c, score(c));
        }
        spells.sort(Comparator.comparingDouble((PaperCard c) -> scores.get(c)).reversed());

        int best = 0;
        double bestValue = -1;
        for (int mask = 1; mask < 32; mask++) {
            if (Integer.bitCount(mask) <= 3) {
                final double v = value(mask, spells, scores, lands);
                if (v > bestValue) {
                    bestValue = v;
                    best = mask;
                }
            }
        }

        final List<PaperCard> castable = castable(best, spells);
        final List<PaperCard> deck = new ArrayList<>(chooseSpells(castable, SIZE - LANDS));
        deck.addAll(chooseLands(best, lands, deck, LANDS));

        // Lo que falte hasta 40, de lo mas util a lo menos: mas cartas de sus
        // colores, mas tierras que den sus colores, lo que pise algun color suyo
        // y, al final, lo que haya. Una basica gratis, nunca.
        final List<PaperCard> rest = new ArrayList<>(pool);
        for (final PaperCard c : deck) {
            rest.remove(c);
        }
        rest.removeIf(c -> c.getRules().getType().isConspiracy());
        final int colours = best;
        Collections.sort(rest, Comparator.comparingInt((PaperCard c) -> filler(c, colours, last)));
        for (final PaperCard c : rest) {
            if (deck.size() >= SIZE) {
                break;
            }
            deck.add(c);
        }
        return deck;
    }

    /** Lo primero que entra a rellenar, el numero mas bajo. */
    private static int filler(final PaperCard c, final int mask, final List<PaperCard> last) {
        if (isLand(c)) {
            return (produces(c) & mask) != 0 ? 1 : 3;
        }
        if (last.contains(c)) {
            return 5;
        }
        final int off = Integer.bitCount(colours(c) & ~mask);
        return off == 0 ? 0 : (colours(c) & mask) != 0 ? 2 : 4;
    }

    private static List<PaperCard> castable(final int mask, final List<PaperCard> spells) {
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : spells) {
            if ((colours(c) & ~mask) == 0) {
                out.add(c);
            }
        }
        return out;
    }

    /** Lo que vale jugar esos colores: sus cartas, rebajadas por lo mal que se paguen. */
    private static double value(final int mask, final List<PaperCard> spells,
                                final Map<PaperCard, Double> scores, final List<PaperCard> lands) {
        final List<PaperCard> play = castable(mask, spells);
        double total = 0;
        final int n = Math.min(SIZE - LANDS, play.size());
        for (int i = 0; i < n; i++) {
            total += scores.get(play.get(i));
        }
        final List<PaperCard> top = play.subList(0, n);
        final List<PaperCard> mana = chooseLands(mask, lands, top, LANDS);
        final int[] have = sources(mana);
        final double[] share = share(mask, top);
        double bad = 0;
        int useful = 0;
        for (final PaperCard l : mana) {
            useful += (produces(l) & mask) != 0 ? 1 : 0;
        }
        for (int i = 0; i < 5; i++) {
            if (share[i] > 0) {
                bad += Math.max(0, wanted(share[i]) - have[i]) * 0.05;
            }
        }
        bad += Math.max(0, LANDS - 2 - useful) * 0.03;
        return total * Math.max(0.1, 1 - bad);
    }

    /** Cuantas fuentes pide un color segun el peso que tiene en los costes. */
    private static int wanted(final double share) {
        return share > 0.75 ? 15 : share > 0.4 ? 10 : share > 0.2 ? 8 : 5;
    }

    private static int[] sources(final List<PaperCard> lands) {
        final int[] out = new int[5];
        for (final PaperCard l : lands) {
            final int p = produces(l);
            for (int i = 0; i < 5; i++) {
                out[i] += p >> i & 1;
            }
        }
        return out;
    }

    /** Que parte de los simbolos de mana de esas cartas es de cada color. */
    private static double[] share(final int mask, final List<PaperCard> spells) {
        final double[] out = new double[5];
        double all = 0;
        for (final PaperCard c : spells) {
            for (final forge.card.mana.ManaCostShard s : c.getRules().getManaCost()) {
                final int m = s.getColorMask() & 31 & mask;
                if (m == 0) {
                    continue;
                }
                for (int i = 0; i < 5; i++) {
                    if ((m >> i & 1) != 0) {
                        out[i] += 1.0 / Integer.bitCount(m);
                    }
                }
                all++;
            }
        }
        for (int i = 0; i < 5 && all > 0; i++) {
            out[i] /= all;
        }
        return out;
    }

    /** Las mejores, sin pasarse de caras ni quedarse sin criaturas; luego, las que sigan. */
    private static List<PaperCard> chooseSpells(final List<PaperCard> castable, final int count) {
        final List<PaperCard> out = new ArrayList<>();
        final List<PaperCard> later = new ArrayList<>();
        int six = 0;
        int five = 0;
        int others = 0;
        for (final PaperCard c : CardRanker.rankCardsInDeck(castable)) {
            final int cost = cmc(c);
            final boolean creature = c.getRules().getType().isCreature();
            final boolean fits = out.size() < count && !(cost >= 6 && six >= 2)
                    && !(cost == 5 && five >= 4) && !(!creature && others >= 10);
            if (!fits) {
                later.add(c);
                continue;
            }
            out.add(c);
            six += cost >= 6 ? 1 : 0;
            five += cost == 5 ? 1 : 0;
            others += creature ? 0 : 1;
        }
        for (final PaperCard c : later) {
            if (out.size() >= count) {
                break;
            }
            out.add(c);
        }
        return out;
    }

    /** Las tierras que mejor tapan lo que falta de cada color, una a una. */
    private static List<PaperCard> chooseLands(final int mask, final List<PaperCard> lands,
                                               final List<PaperCard> spells, final int count) {
        final double[] share = share(mask, spells);
        final List<PaperCard> left = new ArrayList<>(lands);
        final List<PaperCard> out = new ArrayList<>();
        final int[] have = new int[5];
        while (out.size() < count && !left.isEmpty()) {
            PaperCard best = null;
            double bestValue = -1;
            for (final PaperCard l : left) {
                final int p = produces(l) & mask;
                double v = p == 0 ? 0 : 0.5;
                for (int i = 0; i < 5; i++) {
                    if ((p >> i & 1) != 0) {
                        v += share[i] + Math.max(0, wanted(share[i]) - have[i]) * share[i];
                    }
                }
                if (v > bestValue) {
                    bestValue = v;
                    best = l;
                }
            }
            // Las que no dan ningun color suyo, dos como mucho: pagan lo
            // generico. Si faltan, entran mas al rellenar.
            if (bestValue == 0 && out.size() >= count - 2) {
                break;
            }
            left.remove(best);
            out.add(best);
            final int p = produces(best);
            for (int i = 0; i < 5; i++) {
                have[i] += p >> i & 1;
            }
        }
        return out;
    }
}
