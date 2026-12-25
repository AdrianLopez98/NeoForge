package forge.neo.quest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.gamemodes.limited.SealedDeckBuilder;
import forge.item.BoosterPack;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.ascent.AscentPool;
import forge.util.MyRandom;

/**
 * EMPEZAR UNA QUEST ABRIENDO SOBRES (Discord, 24-12-2026: <i>"i wish you could
 * start with a sealed pool instead of picking colours. But instead opening
 * packs"</i>). Otra forma de elegir el mazo de salida, no otro modo: la Quest
 * que sale es la de siempre. Seis sobres, como un sellado; el motor monta con
 * ellos el primer mazo de 40, y <b>todas</b> las cartas entran en la coleccion.
 *
 * <p>Solo en Estandar: de seis sobres no salen cien cartas para un comandante.
 * Sin JavaFX: Android usa esto mismo por el jar.
 */
public final class QuestSealedStart {

    /** Los de un sellado de verdad. */
    public static final int PACKS = 6;

    /** Hasta cuantas expansiones se reparten los sobres; con mas, una al azar. */
    private static final int MAX_SETS = 3;

    private final Deck deck;
    private final List<PaperCard> cards;
    private final String sets;

    private QuestSealedStart(final Deck deck, final List<PaperCard> cards, final String sets) {
        this.deck = deck;
        this.cards = cards;
        this.sets = sets;
    }

    /** El mazo que ha montado el motor, con sus basicas. */
    public Deck getDeck() {
        return deck;
    }

    /** Todo lo que ha salido, en el orden de los sobres. */
    public List<PaperCard> getCards() {
        return Collections.unmodifiableList(cards);
    }

    /** De que expansiones eran: "Zendikar, Worldwake". */
    public String getSets() {
        return sets;
    }

    public String openedTitle() {
        return NeoText.get("questNew.packs.opened", PACKS, sets);
    }

    public String openedDetail() {
        return NeoText.get("questNew.packs.openedDetail", cards.size());
    }

    /** De donde saldran los sobres, para decirlo ANTES de empezar. */
    public static String describe(final String worldName, final AscentPool pool) {
        final AscentPool from = NeoQuestWorlds.starterPool(worldName, pool);
        if (from == null || from.isAll()) {
            return NeoText.get("questNew.packs.fromAny");
        }
        final List<CardEdition> sets = candidates(from);
        return sets.size() > MAX_SETS || sets.isEmpty()
                ? NeoText.get("questNew.packs.fromOneOf", sets.size())
                : NeoText.get("questNew.packs.fromSets", namesOf(sets));
    }

    /**
     * Abre los sobres y monta el mazo. Tarda: fuera del hilo de interfaz.
     *
     * @return null si no ha salido un mazo jugable
     */
    public static QuestSealedStart open(final String worldName, final AscentPool pool) {
        final AscentPool from = NeoQuestWorlds.starterPool(worldName, pool);
        final List<CardEdition> sets = candidates(from);
        // Con una expansion al azar, si la que toca no da para un mazo (las hay
        // con sobres de ocho cartas), se prueba con otra.
        final boolean draw = sets.size() > MAX_SETS;
        Collections.shuffle(sets, MyRandom.getRandom());
        for (int i = 0; i < (draw ? Math.min(8, sets.size()) : 2); i++) {
            final List<CardEdition> chosen = draw ? List.of(sets.get(i)) : byDate(sets);
            final QuestSealedStart made = build(chosen);
            if (made != null) {
                return made;
            }
        }
        return null;
    }

    private static QuestSealedStart build(final List<CardEdition> sets) {
        if (sets.isEmpty()) {
            return null;
        }
        try {
            final List<PaperCard> all = new ArrayList<>();
            for (int i = 0; i < PACKS; i++) {
                // Uno NUEVO cada vez: un sobre memoriza su contenido.
                final BoosterPack pack = NeoQuestShop.boosterOf(sets.get(i * sets.size() / PACKS));
                if (pack == null) {
                    return null;
                }
                all.addAll(pack.getCards());
            }
            final Deck built = new SealedDeckBuilder(new ArrayList<>(all)).buildDeck();
            final Deck deck = new Deck(NeoText.get("questNew.packs.deckName"));
            // Solo el principal: el montador deja las sobras en el banquillo, y
            // en la Quest eso ya es la coleccion (NeoQuest.dropSideboards).
            deck.getMain().addAll(built.getMain());
            NeoQuest.finishStarter(deck);
            int spells = 0;
            for (final PaperCard c : deck.getMain().toFlatList()) {
                if (!c.getRules().getType().isLand()) {
                    spells++;
                }
            }
            if (spells < 18) {
                return null;
            }
            return new QuestSealedStart(deck, all, namesOf(sets));
        } catch (final RuntimeException e) {
            System.out.println("[quest] no ha salido el sellado de salida de " + namesOf(sets) + ": " + e);
            return null;
        }
    }

    /** Las que no caben en el mazo: lo que falta para que TODO lo abierto sea tuyo. */
    List<PaperCard> leftovers() {
        final List<PaperCard> out = new ArrayList<>(cards);
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck.get(DeckSection.Main)) {
            for (int i = 0; i < e.getValue() && out.remove(e.getKey()); i++) {
                // las del mazo ya entran con el
            }
        }
        return out;
    }

    /** Las expansiones con sobres de donde puede salir. */
    private static List<CardEdition> candidates(final AscentPool from) {
        final List<CardEdition> out = new ArrayList<>();
        if (from == null || from.isAll()) {
            for (final CardEdition ed : AscentPool.editions()) {
                if (ed.hasBoosterTemplate() && (ed.getType() == CardEdition.Type.CORE
                        || ed.getType() == CardEdition.Type.EXPANSION)) {
                    out.add(ed);
                }
            }
            return out;
        }
        final List<CardEdition> built = new ArrayList<>();
        for (final String code : from.codes()) {
            final CardEdition ed = forge.model.FModel.getMagicDb().getEditions().get(code);
            if (ed != null && ed.hasBoosterTemplate()) {
                out.add(ed);
            } else if (ed != null && NeoQuestShop.hasBuiltPack(ed)) {
                built.add(ed);
            }
        }
        // Las de Commander, con el sobre que les monta la tienda, solo si no hay otra cosa.
        return byDate(out.isEmpty() ? built : out);
    }

    private static List<CardEdition> byDate(final List<CardEdition> sets) {
        final List<CardEdition> out = new ArrayList<>(sets);
        out.sort(java.util.Comparator.comparing(CardEdition::getDate));
        return out;
    }

    private static String namesOf(final List<CardEdition> sets) {
        final List<String> names = new ArrayList<>();
        for (final CardEdition ed : byDate(sets)) {
            names.add(ed.getName());
        }
        return String.join(", ", names);
    }
}
