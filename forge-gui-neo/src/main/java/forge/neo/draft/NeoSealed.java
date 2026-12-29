package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.gamemodes.limited.SealedDeckBuilder;
import forge.item.BoosterPack;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * El sellado.
 *
 * <p>Es el mismo evento que el draft — tu pool, siete rivales con el suyo, dos
 * derrotas y se acaba — con una diferencia: <b>los sobres no se pasan</b>. Te
 * los dan, los abres todos de golpe y montas con lo que salga. No hay
 * decisiones de pick, hay una sola decision grande: que dos colores juegas.
 *
 * <p><b>Casi todo esto ya estaba, y en dos sitios distintos.</b> El motor tiene
 * {@code SealedCardPoolGenerator.generateSealedDeck}, que hace el pool entero
 * y los siete rivales... pero preguntando por {@code SGuiChoose} y
 * {@code SOptionPane}, o sea levantando cuatro dialogos del motor, incluido un
 * {@code getInteger} que <b>repite la pregunta en bucle</b> (ver la trampa de
 * {@code showInputDialog} en {@code las notas de diseño}). Y nosotros ya tenemos, del
 * draft, la parte que de verdad importa: montar un mazo jugable con un pool
 * ({@code SealedDeckBuilder}).
 *
 * <p>Asi que aqui no se pregunta nada: se recibe la expansion y cuantos sobres,
 * se abren, y se monta. La eleccion se hace en la pantalla, que es donde tiene
 * que hacerse.
 *
 * <p>El resultado es un {@link DeckGroup} en el almacen de sellados de Forge,
 * exactamente con la misma forma que uno de draft — por eso
 * {@link DraftRun.Kind} lo lleva sin cambiar nada mas.
 */
public final class NeoSealed {

    private NeoSealed() {
    }

    /** Cuantos sobres trae un sellado de verdad. */
    public static final int DEFAULT_BOOSTERS = 6;

    /**
     * Y uno de Commander: seis de Commander Legends son 120 cartas, o sea ocho de
     * quince. Con cuatro, a la mitad de los rivales les faltan cartas de su
     * identidad y llevan mas de treinta tierras (medido con cmdsetscheck).
     */
    public static final int COMMANDER_BOOSTERS = 8;

    /** Cuantos rivales, como en el draft. */
    public static final int OPPONENTS = 7;

    /** Las expansiones de las que se puede montar un sellado. */
    public static List<CardEdition> editions() {
        final List<CardEdition> out = new ArrayList<>();
        for (final CardEdition e : FModel.getMagicDb().getEditions()) {
            if (e != null && e.hasBoosterTemplate()) {
                out.add(e);
            }
        }
        out.sort(java.util.Comparator.comparing(CardEdition::getDate).reversed());
        return out;
    }

    /**
     * Abre N sobres de esa expansion.
     *
     * <p>Uno nuevo cada vez, y no es un detalle: {@code SealedProduct.getCards()}
     * <b>memoriza</b> — genera el contenido la primera vez y luego devuelve
     * siempre el mismo. Reutilizar el objeto daria seis sobres identicos.
     */
    public static List<PaperCard> openBoosters(final CardEdition edition, final int howMany) {
        final List<PaperCard> out = new ArrayList<>();
        if (edition == null) {
            return out;
        }
        for (int i = 0; i < Math.max(1, howMany); i++) {
            try {
                final BoosterPack pack = BoosterPack.fromSet(edition);
                if (pack != null) {
                    final List<PaperCard> cards = new ArrayList<>(pack.getCards());
                    // Las cartas creadas, si el jugador ha pedido que salgan (apagado de fabrica).
                    forge.neo.custom.CustomEverywhere.intoPack(cards);
                    out.addAll(cards);
                }
            } catch (final RuntimeException e) {
                System.err.println("[sellado] no se ha podido abrir un sobre de "
                        + edition.getCode() + ": " + e);
            }
        }
        return out;
    }

    /**
     * Monta el evento entero y lo guarda.
     *
     * <p>Tu pool va a la <b>banda</b> ({@code DeckSection.Sideboard}), que es
     * como Forge representa "las cartas de las que aun tienes que sacar el
     * mazo", y el principal sale <b>vacio</b>: en limitado montar el mazo es
     * el juego. Quien no quiera, tiene "Montar solo" en el editor
     * ({@link LimitedAutoBuild}).
     *
     * <p>Los siete rivales abren <b>sus propios</b> sobres de la misma
     * expansion. Es lo que hace que un sellado tenga sentido: te enfrentas a
     * pools del mismo tamanyo y de las mismas cartas, no a preconstruidos.
     *
     * @return el evento guardado, o null si no se ha podido
     */
    public static DeckGroup create(final String name, final CardEdition edition,
                                   final int boosters) {
        return edition == null ? null : create(name, PackMix.of(edition, boosters));
    }

    /** Los sobres de una mezcla ({@link PackMix}), en su orden. */
    public static List<PaperCard> openBoosters(final PackMix mix) {
        final List<PaperCard> out = new ArrayList<>();
        for (final java.util.Map.Entry<CardEdition, Integer> e : mix.entries()) {
            out.addAll(openBoosters(e.getKey(), e.getValue()));
        }
        return out;
    }

    /**
     * Monta el evento con sobres de VARIAS expansiones (pedido en itch.io el
     * 29-09-2026). Los siete rivales abren la MISMA mezcla: sigue siendo un
     * sellado entre pools iguales.
     */
    public static DeckGroup create(final String name, final PackMix mix) {
        return create(name, mix, false);
    }

    /**
     * Igual, y con {@code commander} es un <b>sellado de Commander</b> (Discord,
     * 27-12-2026): ademas de los sobres, cada uno abre uno de comandantes
     * ({@link CommanderPacks}), y el mazo es de 60 con las reglas de
     * {@link CommanderSetDraft}. Los rivales igual.
     */
    public static DeckGroup create(final String name, final PackMix mix, final boolean commander) {
        if (name == null || name.isBlank() || mix == null || mix.isEmpty()) {
            return null;
        }
        // Una sola expansion: sus tierras, como siempre. Una mezcla: las del
        // bloque, o las de la primera expansion que las tenga.
        final CardEdition lands = mix.entries().size() == 1 && mix.block() == null
                ? mix.first() : mix.landSet();
        final String landCode = lands == null ? mix.first().getCode() : lands.getCode();
        final List<CardEdition> sets = new ArrayList<>();
        for (final java.util.Map.Entry<CardEdition, Integer> e : mix.entries()) {
            sets.add(e.getKey());
        }
        return create(name, () -> openBoosters(mix), landCode, mix.label() + " (" + mix.total() + ")",
                commander ? CommanderPacks.of(sets) : null);
    }

    /**
     * Un sellado de CUBO (Discord, 25-10-2026, con los de CubeCobra): cada
     * jugador abre sus sobres del cubo entero. Singleton DENTRO de cada pool,
     * no entre jugadores: un cubo de 540 no da para ocho pools de seis sobres.
     * Tierras basicas, las que tenga el cubo puestas o las de siempre.
     */
    public static DeckGroup createCube(final String name, final forge.gamemodes.limited.CustomLimited cube,
                                       final int boosters) {
        return createCube(name, cube, boosters, false);
    }

    /** Con {@code commander}, un sellado de Commander: el sobre de comandantes, primero los del cubo. */
    public static DeckGroup createCube(final String name, final forge.gamemodes.limited.CustomLimited cube,
                                       final int boosters, final boolean commander) {
        if (cube == null || boosters <= 0) {
            return null;
        }
        final DeckGroup made = create(name, () -> {
            final forge.item.generation.UnOpenedProduct product = new forge.item.generation.UnOpenedProduct(
                    cube.getSealedProductTemplate(), cube.getCardPool());
            product.setLimitedPool(cube.isSingleton());
            final List<PaperCard> out = new ArrayList<>();
            for (int i = 0; i < boosters; i++) {
                out.addAll(product.get());
            }
            return out;
        }, cube.getLandSetCode(), cube.getName() + " (" + boosters + ")",
                commander ? CommanderPacks.among(cube.getCardPool().toFlatList()) : null);
        if (made != null) {
            DraftRun.saveProduct(name, DraftRun.Kind.SEALED, cube.getName());
        }
        return made;
    }

    /**
     * Lo comun: tu pool, los siete rivales con el suyo, y guardado.
     *
     * @param commanders los comandantes de esos sobres si es de Commander, o null
     */
    private static DeckGroup create(final String name, final java.util.function.Supplier<List<PaperCard>> boosters,
                                    final String landCode, final String label, final List<PaperCard> commanders) {
        if (name == null || name.trim().isEmpty()) {
            return null;
        }
        final CommanderPacks first = commanders == null ? null : CommanderPacks.deal(commanders, OPPONENTS + 1);
        final java.util.function.Supplier<List<PaperCard>> open = first == null ? boosters : () -> {
            final List<PaperCard> cards = first.get();
            cards.addAll(boosters.get());
            return cards;
        };
        final List<PaperCard> mine = open.get();
        if (mine.isEmpty()) {
            return null;
        }

        final Deck deck = new Deck(name);
        final CardPool pool = deck.getOrCreate(DeckSection.Sideboard);
        for (final PaperCard c : mine) {
            pool.add(c);
        }
        if (commanders != null) {
            deck.getTags().add(CommanderDraft.TAG);
            deck.getTags().add(CommanderDraft.PARTNERS_TAG);
        }

        final DeckGroup group = new DeckGroup(name);
        group.setHumanDeck(deck);
        for (int i = 0; i < OPPONENTS; i++) {
            final List<PaperCard> theirs = open.get();
            if (theirs.isEmpty()) {
                break;
            }
            try {
                final Deck ai = commanders == null ? new SealedDeckBuilder(theirs).buildDeck(landCode)
                        : CommanderAutoBuild.build(theirs, null, landCode);
                if (ai == null) {
                    continue;
                }
                // SealedDeckBuilder bautiza el mazo con el toString() de su
                // objeto de colores, o sea "DeckColors@3c1f2651". Eso acaba en
                // la pantalla, delante del jugador, como nombre del rival.
                ai.setName("Rival " + (i + 1));
                if (commanders != null) {
                    ai.getTags().add(CommanderDraft.PARTNERS_TAG);
                }
                group.addAiDeck(ai);
            } catch (final RuntimeException e) {
                System.err.println("[sellado] el rival " + (i + 1) + " no se ha podido montar: " + e);
            }
        }

        // Los rivales, del peor al mejor: la primera ronda tiene que ser la
        // mas facil o el evento se acaba en la primera partida. Es lo que hace
        // el motor con los suyos.
        try {
            group.rankAiDecks(new forge.gamemodes.limited.LimitedDeckEvaluator.LimitedDeckComparer());
        } catch (final RuntimeException e) {
            System.err.println("[sellado] no se han podido ordenar los rivales: " + e);
        }

        DraftRun.Kind.SEALED.storage().add(group);
        System.out.printf(Locale.ROOT,
                "[sellado] %s: %d cartas de %s, %d rivales%n",
                name, mine.size(), label, group.getAiDecks().size());
        return group;
    }

    /**
     * Un sellado de JUMPSTART ({@link Jumpstart}): dos sobres tematicos para
     * ti, los que elijas (null = al azar), y dos al azar para cada rival.
     *
     * <p>Dos sobres de Jumpstart <b>son</b> un mazo de 40, tierras incluidas:
     * asi se juega Jumpstart de verdad, "baraja los dos y a jugar". Por eso van
     * al <b>principal</b> y no a la banda como en el sellado normal, y los
     * rivales juegan sus dos sobres tal cual, sin {@code SealedDeckBuilder}.
     * En el editor se pueden retocar igual.
     */
    public static DeckGroup createJumpstart(final String name, final Jumpstart.Product product,
                                            final Jumpstart.Theme first, final Jumpstart.Theme second) {
        if (name == null || name.trim().isEmpty() || product == null) {
            return null;
        }
        final java.util.Random rnd = forge.util.MyRandom.getRandom();
        final List<Jumpstart.Theme> mineThemes = Jumpstart.pick(product, first, second, rnd);
        final Deck deck = jumpstartDeck(name, mineThemes);
        if (deck.getMain().isEmpty()) {
            return null;
        }
        final DeckGroup group = new DeckGroup(name);
        group.setHumanDeck(deck);
        for (int i = 0; i < OPPONENTS; i++) {
            final Deck ai = jumpstartDeck("Rival " + (i + 1), Jumpstart.pick(product, null, null, rnd));
            if (!ai.getMain().isEmpty()) {
                group.addAiDeck(ai);
            }
        }
        try {
            group.rankAiDecks(new forge.gamemodes.limited.LimitedDeckEvaluator.LimitedDeckComparer());
        } catch (final RuntimeException e) {
            System.err.println("[sellado] no se han podido ordenar los rivales: " + e);
        }
        DraftRun.Kind.SEALED.storage().add(group);
        System.out.printf(Locale.ROOT, "[sellado] %s: Jumpstart %s, %s + %s (%d cartas), %d rivales%n",
                name, product.code, mineThemes.get(0).name, mineThemes.get(1).name,
                deck.getMain().countAll(), group.getAiDecks().size());
        return group;
    }

    /** Los dos sobres abiertos, al principal; los temas, apuntados en el comentario. */
    private static Deck jumpstartDeck(final String name, final List<Jumpstart.Theme> themes) {
        final Deck deck = new Deck(name);
        final StringBuilder about = new StringBuilder();
        for (final Jumpstart.Theme t : themes) {
            try {
                deck.getMain().add(Jumpstart.open(t));
            } catch (final RuntimeException e) {
                System.err.println("[sellado] no se ha podido abrir el tema " + t.template + ": " + e);
            }
            if (about.length() > 0) {
                about.append(" + ");
            }
            about.append(t.name);
        }
        deck.setComment(about.toString());
        return deck;
    }

    /** Los sellados guardados. */
    public static Iterable<DeckGroup> saved() {
        return DraftRun.Kind.SEALED.storage();
    }

    /** Un nombre libre para el siguiente. */
    public static String nextName() {
        for (int i = 1; i < 500; i++) {
            final String candidate = "Sellado " + i;
            boolean taken = false;
            for (final DeckGroup g : saved()) {
                if (g.getName().equals(candidate)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return candidate;
            }
        }
        return "Sellado";
    }
}
