package forge.neo.draft;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.item.PaperCard;
import forge.item.SealedTemplate;
import forge.item.generation.IUnOpenedProduct;
import forge.model.FModel;
import forge.neo.ascent.AscentSeedDeck;
import forge.util.MyRandom;

/**
 * <b>El sobre de comandantes</b>: lo que se abre primero en un Commander Draft (o
 * un sellado de Commander) de una expansion que no se hizo para eso.
 *
 * <p>Pedido en Discord el 27-12-2026. Un sobre normal casi no trae legendarias:
 * de las 203 expansiones con sobre, 30 no tienen ni un comandante y 90 no llegan
 * a diez. Sin comandante no hay mazo, y la IA draftea a cinco colores hasta que
 * ve uno. Con este sobre delante, los ocho empiezan eligiendolo.
 *
 * <p><b>Que trae.</b> {@link #SIZE} comandantes distintos de uno a tres colores.
 * Primero los de las propias expansiones, que son los que casan con las cartas
 * que vienen despues; si no llegan para la mesa, de todo Magic. No se repite
 * ninguno en la mesa. Fuera los incoloros (el constructor de Forge no sabe hacer
 * su mazo, ver {@link NeoDraft#rivalDeck}), los de cuatro o cinco colores (un
 * draft no da esa mana), los de broma y los prohibidos.
 *
 * <p>Se reparte con el azar de quien llama ({@link MyRandom}) sobre listas por
 * nombre, y la impresion es siempre la primera que hubo: ni el arte preferido ni
 * el orden en que el motor lea las cartas cambian lo que sale con un codigo
 * ({@link DraftSeed}).
 *
 * <p>Compartida con Android: nada de API que no tenga en la 26.
 */
public final class CommanderPacks implements IUnOpenedProduct {

    /** Par: se cogen de dos en dos. Ocho sobres dan 48 comandantes, y tu ves doce. */
    static final int SIZE = 6;

    static final int MAX_COLOURS = 3;

    private final List<PaperCard> cards;
    private int next;

    private CommanderPacks(final List<PaperCard> cards) {
        this.cards = cards;
    }

    /** Un sobre por jugador, con los propios repartidos por igual. */
    static CommanderPacks deal(final Collection<PaperCard> own, final int packs) {
        final Random rnd = MyRandom.getRandom();
        final int wanted = packs * SIZE;
        final List<PaperCard> all = new ArrayList<>(own);
        Collections.shuffle(all, rnd);
        if (all.size() < wanted) {
            final Set<String> names = new HashSet<>();
            for (final PaperCard c : own) {
                names.add(c.getName());
            }
            final List<PaperCard> rest = new ArrayList<>(anywhere());
            Collections.shuffle(rest, rnd);
            for (final PaperCard c : rest) {
                if (all.size() >= wanted) {
                    break;
                }
                if (!names.contains(c.getName())) {
                    all.add(c);
                }
            }
        }
        final List<PaperCard> out = new ArrayList<>();
        for (int p = 0; p < packs; p++) {
            for (int i = 0; i < SIZE; i++) {
                out.add(all.get(p + i * packs));
            }
        }
        return new CommanderPacks(out);
    }

    @Override
    public List<PaperCard> get() {
        final List<PaperCard> out = new ArrayList<>(cards.subList(next, next + SIZE));
        next = (next + SIZE) % cards.size();
        return out;
    }

    // ------------------------------------------------------------------
    //  De donde salen
    // ------------------------------------------------------------------

    /** Los comandantes de esas expansiones, por nombre. */
    public static List<PaperCard> of(final Collection<CardEdition> editions) {
        final List<PaperCard> all = new ArrayList<>();
        for (final CardEdition e : new LinkedHashSet<>(editions)) {
            if (e != null) {
                all.addAll(FModel.getMagicDb().getCommonCards().getAllCards(e));
            }
        }
        return among(all);
    }

    /** Los que valen de esas cartas, una vez cada uno y por nombre. */
    static List<PaperCard> among(final Iterable<PaperCard> cards) {
        final TreeMap<String, PaperCard> first = new TreeMap<>();
        for (final PaperCard c : cards) {
            // Sin rareza son las que aun no tienen expansion (upcoming/): el motor las
            // mete en la siguiente en salir o en ninguna segun la fecha y segun esten
            // sueltas o en el zip, y con una de mas el codigo de otro ya no vale.
            if (c.getRarity() == CardRarity.Special || c.getRarity() == CardRarity.Unknown || !fits(c)) {
                continue;
            }
            final PaperCard known = first.get(c.getName());
            if (known == null || OLDEST.compare(c, known) < 0) {
                first.put(c.getName(), c);
            }
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : first.values()) {
            if (AscentSeedDeck.seriousAndLegal(c)) {
                out.add(c);
            }
        }
        return out;
    }

    private static boolean fits(final PaperCard c) {
        final CardRules r = c.getRules();
        if (r == null || r.isCustom() || !r.canBeCommander() || r.canBeBackground() || c.getName().startsWith("A-")) {
            return false;
        }
        final int colours = r.getColorIdentity().countColors();
        return colours >= 1 && colours <= MAX_COLOURS;
    }

    private static final Comparator<PaperCard> OLDEST = Comparator.comparing(CommanderPacks::date)
            .thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber)
            .thenComparingInt(PaperCard::getArtIndex);

    private static Date date(final PaperCard c) {
        final CardEdition e = FModel.getMagicDb().getEditions().get(c.getEdition());
        return e == null || e.getDate() == null ? new Date(Long.MAX_VALUE) : e.getDate();
    }

    private static List<PaperCard> anywhere;

    /**
     * Todos los de Magic. Con la impresion de una expansion normal: las de
     * Commander Draft traen sus reglas consigo ({@code DeckFormat} las deduce de
     * la expansion de cada carta) y una sola suelta le daria a su duenyo un
     * comandante gratis que los demas no tienen. Y sin las que la IA no sabe jugar.
     */
    static synchronized List<PaperCard> anywhere() {
        if (anywhere == null) {
            final EnumSet<CardEdition.Type> kinds = EnumSet.of(CardEdition.Type.CORE, CardEdition.Type.EXPANSION,
                    CardEdition.Type.DRAFT, CardEdition.Type.REPRINT, CardEdition.Type.COMMANDER);
            final List<PaperCard> all = new ArrayList<>();
            for (final PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards()) {
                final CardEdition e = FModel.getMagicDb().getEditions().get(c.getEdition());
                if (e != null && kinds.contains(e.getType()) && !CommanderDraft.isNative(e)
                        && !forge.card.CardAiHints.isRemovedFromAiDecks(c.getRules())) {
                    all.add(c);
                }
            }
            anywhere = among(all);
        }
        return anywhere;
    }

    // ------------------------------------------------------------------
    //  Cuantos sobres
    // ------------------------------------------------------------------

    /** Las cartas que coge cada uno en Commander Legends: tres sobres de veinte. */
    static final int POOL = 60;
    /** Con cartas de todo Magic, uno mas de los que tocan (cuatro): sin arquetipos se aprovechan menos. */
    static final int ALL_CARDS = 5;

    /**
     * Los sobres que se abren si se pide draftear esos: los mismos, dando la
     * vuelta, hasta juntar {@link #POOL} cartas. Cuatro si son de quince, cinco si
     * son de catorce... y nunca menos de los que se han pedido.
     */
    static String[] codes(final String[] asked) {
        final List<String> out = new ArrayList<>();
        int cards = 0;
        for (int i = 0; i < asked.length || cards < POOL && i < 20; i++) {
            final String code = asked[i % asked.length];
            out.add(code);
            cards += size(code);
        }
        return out.toArray(new String[0]);
    }

    /** Cuantos sobres abre cada uno ademas del de comandantes; con null, de todas las cartas. */
    static int boosters(final PackMix mix) {
        return mix == null || mix.isEmpty() ? ALL_CARDS : codes(mix.codes()).length;
    }

    private static int size(final String code) {
        final SealedTemplate t = FModel.getMagicDb().getBoosters().get(code);
        int size = 0;
        if (t != null) {
            for (final org.apache.commons.lang3.tuple.Pair<String, Integer> slot : t.getSlots()) {
                size += slot.getRight();
            }
        }
        return size <= 0 ? 15 : size;
    }
}
