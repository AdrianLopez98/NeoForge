package forge.neo.league;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.card.ColorSet;
import forge.card.MagicColor;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.quest.QuestEventDifficulty;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;
import forge.neo.ascent.AscentRun;
import forge.neo.deck.DeckEditor;
import forge.neo.draft.NeoSealed;
import forge.neo.quest.NeoCommanderDuels;

/**
 * Los mazos de la Liga. Los de los rivales de Estandar salen <b>como el tuyo</b>:
 * abren sobres de las mismas expansiones y montan lo mejor que les ha salido. Uno
 * de Leyenda es mejor porque ha abierto muchos mas, no porque haga trampas. En
 * Commander, donde cien cartas distintas no salen de unos sobres, usan el mismo
 * montador que los rivales de la Quest, con el nivel que les toque.
 *
 * <p>El montador de Forge para colecciones ({@code SealedDeckBuilder}) solo hace
 * mazos de 40, asi que el de 60 es este.
 */
public final class LeagueDecks {

    private static final byte[] COLOURS = {MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED,
            MagicColor.GREEN};
    private static final String[] BASICS = {"Plains", "Island", "Swamp", "Mountain", "Forest"};

    static final int STANDARD_SIZE = 60;
    static final int COMMANDER_SIZE = 99;
    private static final int COMMANDER_LANDS = 37;
    /** Por debajo de esta nota ({@link #value}), una comun es floja. */
    private static final int WEAK = 45;

    private LeagueDecks() {
    }

    // ------------------------------------------------------------------
    //  Los rivales
    // ------------------------------------------------------------------

    /** Cuantos sobres ha abierto uno con esa fuerza. Tu empiezas con {@link League#START_PACKS}. */
    static int packsFor(final double power) {
        return (int) Math.round(8 + 0.75 * power);
    }

    /** Cuantas copias tiene de cada carta que ha abierto: una en Bronce, el playset en Leyenda. */
    static int copiesFor(final double power) {
        return (int) Math.max(1, Math.min(4, 1 + power / 26));
    }

    /**
     * Cuanto se equivoca al elegir: el de Bronce mete cartas flojas y el de Diamante
     * ya no. Sin esto, un mazo de 14 sobres y uno de 70 jugaban casi igual (medido:
     * el bueno ganaba el 58 %).
     */
    static double clumsiness(final double power) {
        return Math.max(0, 62 - power) * 0.55;
    }

    static QuestEventDifficulty tierFor(final double power) {
        return power < 22 ? QuestEventDifficulty.EASY : power < 48 ? QuestEventDifficulty.MEDIUM
                : power < 78 ? QuestEventDifficulty.HARD : QuestEventDifficulty.EXPERT;
    }

    /** El mazo de ese rival con la fuerza que tiene ahora, o null si no ha salido. */
    static Deck forRival(final LeagueRival rival, final boolean commander, final AscentPool pool,
                         final List<CardEdition> sets, final Random rnd) {
        final Deck out = commander ? commanderDeck(rival, pool, rnd) : standardDeck(rival, sets, rnd);
        if (out != null) {
            out.setName(rival.name());
        }
        return out;
    }

    private static Deck standardDeck(final LeagueRival rival, final List<CardEdition> sets, final Random rnd) {
        final List<PaperCard> opened = new ArrayList<>();
        final int packs = packsFor(rival.power());
        // Dos sobres o tres de cada expansion que le toque: con uno de cada una
        // de trescientas no hay dos cartas iguales en todo el mazo.
        while (opened.size() < packs * 10 && !sets.isEmpty()) {
            final int before = opened.size();
            opened.addAll(NeoSealed.openBoosters(sets.get(rnd.nextInt(sets.size())), sets.size() > 8 ? 4 : 2));
            if (opened.size() == before && opened.isEmpty()) {
                return null;
            }
        }
        opened.removeIf(c -> c.getRules().getAiHints().getRemAIDecks());
        // Los de arriba llevan ademas las copias: es lo que mas se nota en la mesa.
        final List<PaperCard> owned = new ArrayList<>(opened);
        for (int i = 1; i < copiesFor(rival.power()); i++) {
            owned.addAll(opened);
        }
        final CardPool main = build(owned, rival.style(), null, clumsiness(rival.power()), rnd);
        if (main == null) {
            return null;
        }
        final Deck deck = new Deck(rival.name());
        deck.getMain().addAll(main);
        return deck;
    }

    private static Deck commanderDeck(final LeagueRival rival, final AscentPool pool, final Random rnd) {
        final PaperCard commander = FModel.getMagicDb().getCommonCards().getCard(rival.commander());
        if (commander == null) {
            return null;
        }
        final Deck made = NeoCommanderDuels.deckFor(commander, tierFor(rival.power()));
        final Deck deck = made == null ? null : pool.restrict(made, AscentRun.Mode.COMMANDER, rnd);
        if (deck == null || deck.getMain().isEmpty()) {
            return null;
        }
        weaken(deck, commander, pool, weakShare(rival.power()), rnd);
        return deck;
    }

    /**
     * Que parte del mazo de Commander son cartas flojas, segun lo buena que sea esa
     * IA. El nivel del montador solo casi no se nota en la mesa: medido, el que en
     * teoria ganaba el 72 % ganaba 45 de 88.
     */
    static double weakShare(final double power) {
        return Math.max(0, Math.min(0.7, (88 - power) / 88 * 0.75));
    }

    /** Cambia esa parte de las cartas por comunes flojas de sus colores y de coste parecido: la curva no se toca. */
    private static void weaken(final Deck deck, final PaperCard commander, final AscentPool pool, final double share,
                               final Random rnd) {
        final List<PaperCard> spells = new ArrayList<>();
        final Set<String> taken = new HashSet<>();
        for (final PaperCard c : deck.getMain().toFlatList()) {
            taken.add(c.getName());
            if (!c.getRules().getType().isLand()) {
                spells.add(c);
            }
        }
        final int howMany = (int) Math.round(spells.size() * share);
        if (howMany == 0) {
            return;
        }
        final ColorSet colours = commander.getRules().getColorIdentity();
        final Map<Integer, List<PaperCard>> weak = new HashMap<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            final CardRules rules = c.getRules();
            if (!rules.getType().isLand() && rules.getColorIdentity().hasNoColorsExcept(colours) && !taken.contains(c.getName())
                    && pool.allows(c) && !rules.getAiHints().getRemAIDecks() && !AscentPool.isAnte(c)
                    && DeckFormat.Commander.isLegalCard(c)) {
                final PaperCard here = pool.printing(c);
                if (here != null && here.getRarity() == CardRarity.Common && value(here) < WEAK) {
                    weak.computeIfAbsent(slot(here), k -> new ArrayList<>()).add(here);
                }
            }
        }
        weak.values().forEach(l -> Collections.shuffle(l, rnd));
        Collections.shuffle(spells, rnd);
        for (final PaperCard out : spells.subList(0, howMany)) {
            final List<PaperCard> some = weak.get(slot(out));
            if (some != null && !some.isEmpty()) {
                deck.getMain().remove(out);
                deck.getMain().add(some.remove(some.size() - 1));
            }
        }
    }

    private static int slot(final PaperCard c) {
        return Math.min(6, c.getRules().getManaCost().getCMC());
    }

    // ------------------------------------------------------------------
    //  Montar con lo que hay
    // ------------------------------------------------------------------

    /**
     * El mejor mazo que sale de esas cartas: uno o dos colores y 60 cartas, o la
     * identidad de {@code commanders} y 99. Las basicas son gratis.
     *
     * @return el principal, o null si no hay ni para empezar
     */
    static CardPool build(final List<PaperCard> cards, final LeagueRival.Style style, final List<PaperCard> commanders,
                          final Random rnd) {
        return build(cards, style, commanders, 0, rnd);
    }

    private static CardPool build(final List<PaperCard> cards, final LeagueRival.Style style,
                                  final List<PaperCard> commanders, final double clumsy, final Random rnd) {
        final boolean singleton = commanders != null && !commanders.isEmpty();
        final int size = singleton ? COMMANDER_SIZE + 1 - commanders.size() : STANDARD_SIZE;
        final int lands = singleton ? COMMANDER_LANDS
                : style == LeagueRival.Style.AGGRO ? 23 : style == LeagueRival.Style.BIG ? 25 : 24;
        final List<Spell> all = new ArrayList<>();
        final Map<String, Integer> copies = new HashMap<>();
        // Se equivoca con la carta, no con cada copia.
        final Map<String, Double> values = new HashMap<>();
        for (final PaperCard c : cards) {
            final boolean mine = singleton && commanders.stream().anyMatch(k -> k.getName().equals(c.getName()));
            if (!mine && copies.merge(c.getName(), 1, Integer::sum) <= (singleton ? 1 : 4)) {
                all.add(new Spell(c, values.computeIfAbsent(c.getName(),
                        n -> Math.max(1, valueFor(c, style, rnd) + rnd.nextGaussian() * clumsy))));
            }
        }
        all.sort(Comparator.comparingDouble((Spell s) -> -s.value).thenComparing(s -> s.card.getName()));
        byte best = 0;
        List<Spell> picked = List.of();
        if (singleton) {
            for (final PaperCard k : commanders) {
                best |= k.getRules().getColorIdentity().getColor();
            }
            picked = pick(all, best, style, size - lands, true);
        } else {
            double top = -1;
            for (int i = 0; i < COLOURS.length; i++) {
                for (int j = i; j < COLOURS.length; j++) {
                    final byte mask = (byte) (COLOURS[i] | COLOURS[j]);
                    final List<Spell> some = pick(all, mask, style, size - lands, false);
                    final double value = some.stream().mapToDouble(s -> s.value).sum();
                    if (value > top) {
                        top = value;
                        best = mask;
                        picked = some;
                    }
                }
            }
        }
        if (picked.isEmpty()) {
            return null;
        }
        final CardPool out = new CardPool();
        picked.forEach(s -> out.add(s.card));
        addLands(out, all, best, size - picked.size(), singleton);
        return out;
    }

    /** Si con esas cartas (sin tierras) sale un mazo que no sea casi todo tierras: dos colores, o un comandante. */
    static boolean enough(final List<PaperCard> spells, final List<PaperCard> commanders) {
        if (commanders != null) {
            return commanders.stream().anyMatch(k -> fitting(spells, k) >= 45);
        }
        for (int i = 0; i < COLOURS.length; i++) {
            for (int j = i; j < COLOURS.length; j++) {
                final ColorSet two = ColorSet.fromMask((byte) (COLOURS[i] | COLOURS[j]));
                if (spells.stream().filter(c -> c.getRules().getDeckbuildingColors().hasNoColorsExcept(two)).count() >= 30) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Cuantas distintas caben con ese comandante. */
    private static long fitting(final List<PaperCard> cards, final PaperCard commander) {
        final ColorSet id = commander.getRules().getColorIdentity();
        return cards.stream().filter(c -> !c.getRules().getType().isLand() && !c.getName().equals(commander.getName())
                && c.getRules().getColorIdentity().hasNoColorsExcept(id)).map(PaperCard::getName).distinct().count();
    }

    /** De esas cartas, el comandante con el que caben mas, o null si no hay ninguno. */
    static PaperCard commanderFor(final List<PaperCard> cards) {
        return cards.stream().filter(c -> c.getRules().canBeCommander()).distinct()
                .max(Comparator.comparingLong((PaperCard c) -> fitting(cards, c)).thenComparing(PaperCard::getName)).orElse(null);
    }

    private static final class Spell {
        final PaperCard card;
        final double value;
        final boolean land;
        final boolean creature;
        final int cost;

        Spell(final PaperCard card, final double value) {
            this.card = card;
            this.value = value;
            this.land = card.getRules().getType().isLand();
            this.creature = card.getRules().getType().isCreature();
            this.cost = card.getRules().getManaCost().getCMC();
        }
    }

    /** Las mejores de esos colores, sin pasarse de caras ni quedarse sin criaturas. */
    private static List<Spell> pick(final List<Spell> all, final byte mask, final LeagueRival.Style style,
                                    final int howMany, final boolean byIdentity) {
        final ColorSet colours = ColorSet.fromMask(mask);
        final int[] room = curve(style, howMany);
        int others = howMany - Math.round(howMany * creatureShare(style));
        final List<Spell> out = new ArrayList<>();
        final List<Spell> left = new ArrayList<>();
        for (final Spell s : all) {
            if (s.land || !(byIdentity ? s.card.getRules().getColorIdentity()
                    : s.card.getRules().getDeckbuildingColors()).hasNoColorsExcept(colours)) {
                continue;
            }
            final int slot = Math.max(0, Math.min(room.length - 1, s.cost - 1));
            if (out.size() < howMany && room[slot] > 0 && (s.creature || others > 0)) {
                room[slot]--;
                others -= s.creature ? 0 : 1;
                out.add(s);
            } else {
                left.add(s);
            }
        }
        // Si con el reparto no llega, lo que haya, lo barato antes.
        left.sort(Comparator.comparingDouble(s -> -s.value + Math.max(0, s.cost - 4) * 12));
        for (final Spell s : left) {
            if (out.size() >= howMany) {
                break;
            }
            out.add(s);
        }
        return out;
    }

    /** Cuantas caben de coste 1, 2, 3, 4, 5 y 6 o mas. */
    private static int[] curve(final LeagueRival.Style style, final int howMany) {
        final double[] share = style == LeagueRival.Style.AGGRO ? new double[] {.24, .36, .24, .14, .06, .02}
                : style == LeagueRival.Style.BIG ? new double[] {.14, .22, .2, .18, .16, .16}
                : new double[] {.16, .28, .24, .18, .12, .08};
        final int[] out = new int[share.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = (int) Math.ceil(share[i] * howMany);
        }
        return out;
    }

    private static float creatureShare(final LeagueRival.Style style) {
        switch (style) {
            case AGGRO:
                return .68f;
            case BIG:
                return .56f;
            case CONTROL:
                return .34f;
            default:
                return .5f;
        }
    }

    private static void addLands(final CardPool main, final List<Spell> all, final byte mask, final int howMany,
                                 final boolean singleton) {
        int left = howMany;
        int special = singleton ? 14 : 8;
        // Las que dan dos de tus colores; las de uno solo no aportan nada a una basica.
        for (final Spell s : all) {
            final byte id = s.card.getRules().getColorIdentity().getColor();
            if (s.land && !DeckEditor.isFreeBasic(s.card) && Integer.bitCount(id & 0xFF) >= 2 && (id & ~mask) == 0
                    && special > 0 && left > 5) {
                main.add(s.card);
                special--;
                left--;
            }
        }
        final int[] pips = new int[COLOURS.length];
        for (final Map.Entry<PaperCard, Integer> e : main) {
            final CardRules r = e.getKey().getRules();
            if (!r.getType().isLand()) {
                final int[] shards = r.getManaCost().getColorShardCounts();
                for (int i = 0; i < COLOURS.length; i++) {
                    if ((mask & COLOURS[i]) != 0) {
                        pips[i] += shards[i] * e.getValue();
                    }
                }
            }
        }
        addBasics(main, mask, pips, left);
    }

    /** Reparte las basicas segun los simbolos que pide el mazo; cada color, al menos cuatro. */
    private static void addBasics(final CardPool main, final byte mask, final int[] pips, final int howMany) {
        final int colours = Integer.bitCount(mask & 0xFF);
        if (howMany <= 0) {
            return;
        }
        if (colours == 0) {
            main.add(basic("Wastes"), howMany);
            return;
        }
        int total = 0;
        for (final int p : pips) {
            total += p;
        }
        final int floor = Math.min(4, howMany / colours);
        int left = howMany;
        int last = -1;
        for (int i = 0; i < COLOURS.length; i++) {
            if ((mask & COLOURS[i]) != 0) {
                final int n = Math.min(left, floor + (total == 0 ? 0 : (howMany - floor * colours) * pips[i] / total));
                if (n > 0) {
                    main.add(basic(BASICS[i]), n);
                }
                left -= n;
                if (last < 0 || pips[i] > pips[last]) {
                    last = i;
                }
            }
        }
        if (left > 0) {
            main.add(basic(BASICS[last]), left);
        }
    }

    private static PaperCard basic(final String name) {
        return FModel.getMagicDb().getCommonCards().getCard(name);
    }

    // ------------------------------------------------------------------
    //  Cuanto vale una carta
    // ------------------------------------------------------------------

    /**
     * Lo buena que es una carta, de 0 a 100: la nota de draft de Forge si esa
     * expansion la tiene; si no, por su rareza y por lo que da por su coste.
     */
    static double value(final PaperCard c) {
        final double ranked = CardRanker.getRawScore(c);
        if (ranked >= 0) {
            return ranked;
        }
        final CardRules r = c.getRules();
        double v = 42 + rarityBonus(c.getRarity());
        if (r.getType().isCreature()) {
            v += Math.max(-15, Math.min(15, (r.getIntPower() + r.getIntToughness() - 2 * r.getManaCost().getCMC()) * 4));
        } else if (isRemoval(c)) {
            v += 14;
        }
        return Math.max(1, Math.min(99, v));
    }

    private static double rarityBonus(final CardRarity r) {
        return r == CardRarity.MythicRare ? 22 : r == CardRarity.Rare || r == CardRarity.Special ? 16
                : r == CardRarity.Uncommon ? 7 : 0;
    }

    private static double valueFor(final PaperCard c, final LeagueRival.Style style, final Random rnd) {
        double v = value(c);
        final CardRules r = c.getRules();
        final int cost = r.getManaCost().getCMC();
        final boolean creature = r.getType().isCreature();
        switch (style) {
            case AGGRO:
                v += creature && cost <= 3 ? 10 : cost >= 5 ? -12 : 0;
                break;
            case CONTROL:
                v += isRemoval(c) || draws(c) ? 14 : creature && cost <= 2 ? -8 : 0;
                break;
            case BIG:
                v += creature && r.getIntPower() >= 5 ? 14 : 0;
                break;
            case WILD:
                v += rnd.nextInt(40) - 20 + (Integer.bitCount(r.getColor().getColor() & 0xFF) > 1 ? 12 : 0);
                break;
            default:
                break;
        }
        return Math.max(1, v);
    }

    /** Si quita algo de la mesa o lo contrarresta, segun su guion (no su texto, que puede estar traducido). */
    static boolean isRemoval(final PaperCard c) {
        return hasEffect(c, "Destroy", "DestroyAll", "DealDamage", "DamageAll", "Counter", "Fight");
    }

    static boolean draws(final PaperCard c) {
        return hasEffect(c, "Draw");
    }

    private static boolean hasEffect(final PaperCard c, final String... effects) {
        for (final String a : c.getRules().getMainPart().getAbilities()) {
            for (final String e : effects) {
                if (a.contains("SP$ " + e + " ") || a.contains("AB$ " + e + " ")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Las cartas de un mazo, una a una, sin basicas. */
    static List<PaperCard> cardsOf(final Deck deck) {
        final List<PaperCard> out = new ArrayList<>();
        if (deck != null) {
            for (final Map.Entry<DeckSection, CardPool> s : deck) {
                for (final Map.Entry<PaperCard, Integer> e : s.getValue()) {
                    for (int i = 0; i < e.getValue() && !DeckEditor.isFreeBasic(e.getKey()); i++) {
                        out.add(e.getKey());
                    }
                }
            }
        }
        return out;
    }
}
