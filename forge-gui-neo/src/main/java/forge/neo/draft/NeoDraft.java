package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import forge.card.CardEdition;
import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.CommanderDeckColors;
import forge.gamemodes.limited.CommanderDraftDeckBuilder;
import forge.gamemodes.limited.CommanderLimitedPlayerAI;
import forge.gamemodes.limited.DraftPack;
import forge.gamemodes.limited.IBoosterDraft;
import forge.gamemodes.limited.LimitedPlayer;
import forge.gamemodes.limited.LimitedPlayerAI;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;
import forge.model.CardBlock;
import forge.model.FModel;

/**
 * Un draft en curso.
 *
 * <p>Es el equivalente de {@link forge.neo.match.NeoFormat} para el draft: la
 * tabla que enchufa lo que ya trae Forge, <b>sin una sola regla propia</b>. El
 * motor tiene el draft entero hecho — 31 clases en
 * {@code forge.gamemodes.limited} — detras de una interfaz de cinco metodos:
 *
 * <pre>
 *   pool = draft.nextChoice()   el sobre que tienes delante
 *   draft.setChoice(carta)      eliges una; los 7 rivales eligen a la vez
 *   draft.hasNextChoice()       queda algo por elegir
 *   draft.postDraftActions()    cierre
 *   draft.getComputerDecks()    con que van a jugar los rivales
 * </pre>
 *
 * <p>Lo que faltaba no era el draft: era la <b>pantalla de picks</b>. Esta clase
 * existe para que esa pantalla no tenga que saber nada de {@code IBoosterDraft},
 * y para que el camino se pueda probar sin abrir una ventana
 * ({@code run.cmd draftcheck}).
 *
 * <p>Cero JavaFX aqui dentro, a proposito.
 */
public final class NeoDraft implements PackSource {

    private final IBoosterDraft draft;
    private CardPool pack;
    private int packSize;

    /** De que es y con que semilla, para su codigo ({@link DraftSeed}); null en un torneo de la Quest. */
    private String spec;
    private Long seed;
    private String code;
    /** Cuantas veces se ha llamado al motor: cada una lleva su azar. */
    private int step;

    private NeoDraft(final IBoosterDraft draft) {
        this(draft, null, null);
    }

    private NeoDraft(final IBoosterDraft draft, final String spec, final Long seed) {
        this.draft = draft;
        this.spec = spec;
        this.seed = seed;
        // Los asientos (DraftSeats): tus rivales a tu lado y nombre para los
        // demas. Un torneo de la Quest (of) no: alli los pone la Quest.
        List<DraftSeats.Seat> dealt;
        try {
            dealt = DraftSeats.deal(draft.getOpposingPlayers().length, forge.neo.look.NeoLook.playerName());
        } catch (final RuntimeException e) {
            dealt = java.util.Collections.emptyList();
        }
        this.seats = dealt;
        // Los asientos, antes y con su azar de siempre: son nombres, y no viajan en el codigo.
        seeded(() -> {
            advance(true);
            return null;
        });
        if (seed != null) {
            code = DraftSeed.encode(spec, seed, printCards());
        }
    }

    /** Lo que se le pide al motor, con el azar de este paso si el draft lleva semilla. */
    private <T> T seeded(final java.util.function.Supplier<T> body) {
        return seed == null ? body.get() : DraftSeed.with(seed, ++step, body);
    }

    /** El codigo para repetir estos sobres ({@link DraftSeed}), o null si no lleva (la Quest). */
    @Override
    public String code() {
        return code;
    }

    /** De que dia es, si es el draft del dia ({@link DailyDraft}); null si no. */
    private java.time.LocalDate daily;

    void setDaily(final java.time.LocalDate day) {
        daily = day;
    }

    public java.time.LocalDate daily() {
        return daily;
    }

    /** Quien se sienta en cada asiento, uno por rival; vacio en un torneo de la Quest. */
    private List<DraftSeats.Seat> seats;

    public List<DraftSeats.Seat> seats() {
        return seats;
    }

    /**
     * Sienta a estos rivales en vez de repartirlos de nuevo: los de una
     * temporada ({@link DraftSeason}) son los mismos en todos sus drafts. Solo
     * si cuadran con los asientos del motor; si no, se quedan los repartidos.
     */
    public void useSeats(final List<DraftSeats.Seat> fixed) {
        if (fixed != null && !fixed.isEmpty() && seats != null && fixed.size() == seats.size()) {
            seats = new java.util.ArrayList<>(fixed);
        }
    }

    @Override
    public boolean noBasics() {
        return draft instanceof NoBasicsDraft;
    }

    @Override
    public String passNote() {
        // En el sobre de comandantes hace mas falta saber que se elige, y que con
        // uno de un solo color cabe otro.
        return draft instanceof CommanderSetDraft && round() == 1 ? forge.neo.NeoText.get("draft.commanderPack")
                : DraftSeats.passNote(seats, round());
    }

    /** "Dos cartas por turno", o null en un draft normal ({@link PickNote}). */
    @Override
    public String pickNote() {
        return PickNote.of(draft, pickNumber());
    }

    /**
     * Empieza un draft.
     *
     * @param type de donde salen los sobres: {@code Full} son todas las cartas
     *             de Forge, {@code Block} un bloque concreto, {@code Chaos}
     *             sobres de ediciones al azar
     * @return null si el motor no ha podido generar el producto
     */
    /**
     * Envuelve un draft que ha creado otro: el torneo de draft de la Quest
     * ({@code forge.neo.quest.NeoQuestDrafts}), que lo abre con los sobres de
     * su evento y cobra la entrada antes.
     */
    public static NeoDraft of(final IBoosterDraft draft, final String productName) {
        if (draft == null) {
            return null;
        }
        final NeoDraft neo = new NeoDraft(draft);
        neo.productName = productName == null ? "" : productName;
        neo.seats = java.util.Collections.emptyList();
        return neo;
    }

    public static NeoDraft start(final LimitedPoolType type) {
        return mixMine(start(type, DraftSeed.fresh()));
    }

    static NeoDraft start(final LimitedPoolType type, final long seed) {
        final BoosterDraft d = DraftSeed.with(seed, 0, () -> BoosterDraft.createDraft(type));
        return d == null ? null : new NeoDraft(d, DraftSeason.SPEC_ALL, type == LimitedPoolType.Full ? seed : null);
    }

    /**
     * Empieza un draft de UNA expansion: tres sobres de la misma.
     *
     * <p>Con {@code LimitedPoolType.Full} — lo que habia — cada sobre sale de
     * la nada: son cartas de todo Magic metidas en una plantilla generica, asi
     * que en el mismo sobre conviven una carta de 1994 y una de este anyo. Eso
     * no es un draft de verdad: lo que se draftea es un <b>set</b>, con su
     * curva, sus arquetipos y sus comunes buenas.
     *
     * <p>El motor lo tiene hecho y publicado —
     * {@code BoosterDraft.createDraft(tipo, bloque, sobres)} — pero por el
     * camino de siempre ({@code generateProduct} con {@code Block}) lo pregunta
     * con dos {@code SGuiChoose} seguidos, o sea dos dialogos del motor
     * levantados desde donde no toca. Esta sobrecarga es justo la que existe
     * para saltarse eso: se le da el bloque y los tres sobres ya elegidos, y no
     * pregunta nada. Es la misma decision que en {@link NeoSealed}.
     *
     * @param edition de que expansion son los tres sobres
     * @return null si esa expansion no tiene sobre
     */
    public static NeoDraft start(final CardEdition edition) {
        return mixMine(start(edition, DraftSeed.fresh()));
    }

    static NeoDraft start(final CardEdition edition, final long seed) {
        if (edition == null || !edition.hasBoosterTemplate()) {
            return null;
        }
        final String code = edition.getCode();
        final BoosterDraft d = DraftSeed.with(seed, 0, () -> BoosterDraft.createDraft(LimitedPoolType.Block,
                blockFor(edition), new String[] {code, code, code}));
        if (d == null) {
            return null;
        }
        final NeoDraft neo = new NeoDraft(d, DraftSeason.specOf(edition), seed);
        neo.productName = edition.getName() + " (" + code + ")";
        return neo;
    }

    /**
     * Empieza un draft con sobres de VARIAS expansiones ({@link PackMix}): un
     * codigo por sobre, en el orden en que se abren. Es la misma llamada que la
     * de una expansion — {@code createDraft} ya recibe un codigo por sobre —
     * con otra lista. El bloque (de donde salen las tierras basicas) es el de
     * la mezcla si vino de un bloque de Forge, o el de su primera expansion.
     *
     * @return null si la mezcla esta vacia o el motor no ha podido abrirla
     */
    public static NeoDraft start(final PackMix mix) {
        return mixMine(start(mix, DraftSeed.fresh()));
    }

    static NeoDraft start(final PackMix mix, final long seed) {
        if (mix == null || mix.isEmpty()) {
            return null;
        }
        final CardBlock block = mix.block() != null && mix.block().getLandSet() != null
                ? mix.block() : blockFor(mix.first());
        final BoosterDraft d = DraftSeed.with(seed, 0,
                () -> BoosterDraft.createDraft(LimitedPoolType.Block, block, mix.codes()));
        if (d == null) {
            return null;
        }
        final NeoDraft neo = new NeoDraft(d, DraftSeason.specOf(mix), seed);
        neo.productName = nameOf(mix);
        return neo;
    }

    /** Un Commander Draft de esa expansion, o de todas las cartas con null ({@link CommanderSetDraft}). */
    public static NeoDraft startCommander(final CardEdition edition) {
        return mixMine(DraftSeason.startDraft(DraftSeason.commander(DraftSeason.specOf(edition))));
    }

    /** Lo mismo con una mezcla. */
    public static NeoDraft startCommander(final PackMix mix) {
        return mix == null || mix.isEmpty() ? null
                : mixMine(DraftSeason.startDraft(DraftSeason.commander(DraftSeason.specOf(mix))));
    }

    /** El de un producto apuntado ({@link DraftSeason#startDraft}): "all", "set:DOM" o "mix:...". */
    static NeoDraft startCommander(final String product, final long seed) {
        final BoosterDraft d;
        if (DraftSeason.SPEC_ALL.equals(product)) {
            d = DraftSeed.with(seed, 0, CommanderSetDraft::all);
        } else {
            final PackMix mix = product.startsWith("mix:") ? DraftSeason.mixOf(product)
                    : PackMix.of(FModel.getMagicDb().getEditions().get(product.substring(4)), DRAFT_PACKS);
            if (mix == null || mix.isEmpty() || !mix.first().hasBoosterTemplate()) {
                return null;
            }
            final CardBlock block = mix.block() != null && mix.block().getLandSet() != null
                    ? mix.block() : blockFor(mix.first());
            d = DraftSeed.with(seed, 0, () -> CommanderSetDraft.of(block, CommanderPacks.codes(mix.codes())));
        }
        final NeoDraft neo = new NeoDraft(d, DraftSeason.COMMANDER + product, seed);
        neo.productName = DraftSeason.nameOf(product);
        return neo;
    }

    /** Los sobres de ese draft, sin contar el de comandantes: lo dice la pantalla antes de abrirlos. */
    public static int commanderBoosters(final CardEdition edition) {
        return CommanderPacks.boosters(edition == null ? null : PackMix.of(edition, DRAFT_PACKS));
    }

    public static int commanderBoosters(final PackMix mix) {
        return CommanderPacks.boosters(mix);
    }

    private static final int DRAFT_PACKS = 3;

    /** El draft del motor: lo miran las pruebas. */
    IBoosterDraft engineForTest() {
        return draft;
    }

    /** Las cartas de la huella del codigo: tu primer sobre, o la mesa entera en {@link CommanderSetDraft}. */
    List<PaperCard> printCards() {
        return draft instanceof CommanderSetDraft c ? c.opened() : currentCards();
    }

    static String nameOf(final PackMix mix) {
        return mix.entries().size() == 1
                ? mix.first().getName() + " (" + mix.first().getCode() + ")"
                : mix.label();
    }

    /**
     * El bloque al que pertenece una expansion.
     *
     * <p>Se busca primero entre los que Forge trae escritos
     * ({@code res/blockdata/blocks.txt}): ahi esta la expansion de tierras
     * basicas que le corresponde y cualquier particularidad de sus sobres. Solo
     * si no aparece en ninguno se monta uno de una sola expansion, que es lo
     * que pasa con los sets que no forman bloque.
     *
     * <p>El bloque <b>no puede tener la expansion de tierras a null</b>:
     * {@code CardBlock.equals} la desreferencia sin comprobarla.
     */
    public static CardBlock blockFor(final CardEdition edition) {
        for (final CardBlock b : FModel.getBlocks()) {
            if (b.getCntBoostersDraft() > 0 && b.getLandSet() != null
                    && b.getSets().contains(edition)) {
                return b;
            }
        }
        CardEdition lands = CardEdition.Predicates.hasBasicLands.test(edition)
                ? edition : CardEdition.Predicates.getPreferredArtEditionWithAllBasicLands();
        if (lands == null) {
            lands = edition;
        }
        return new CardBlock(0, edition.getName(), List.of(edition),
                new ArrayList<>(), lands, 3, 6);
    }

    /**
     * Los cubos que trae Forge — {@code res/cube/*.dck} con su ficha en
     * {@code res/draft/*.draft} — ordenados por nombre.
     *
     * <p>Es nuestra propia lectura de esos ficheros: {@code BoosterDraft}
     * tiene el equivalente ({@code loadCustomDrafts}) pero es {@code private},
     * y el camino publico que lo usa ({@code createDraft(Custom)}) pregunta
     * por dialogo cual quieres — ver {@link #startCube}. Aqui solo se listan,
     * asi que basta con {@code CustomLimited.parse}, que si es publico.
     */
    public static List<forge.gamemodes.limited.CustomLimited> cubes() {
        final List<forge.gamemodes.limited.CustomLimited> out = new ArrayList<>();
        final java.io.File folder = new java.io.File(forge.localinstance.properties.ForgeConstants.DRAFT_DIR);
        final String[] files = folder.list();
        for (final String name : files == null ? new String[0] : files) {
            if (!name.endsWith(BoosterDraft.FILE_EXT)) {
                continue;
            }
            try {
                final List<String> lines = forge.util.FileUtil.readFile(
                        forge.localinstance.properties.ForgeConstants.DRAFT_DIR + name);
                out.add(forge.gamemodes.limited.CustomLimited.parse(lines, FModel.getDecks().getCubes()));
            } catch (final RuntimeException e) {
                System.err.println("[neo] no se ha podido leer el cubo " + name + ": " + e);
            }
        }
        out.sort(java.util.Comparator.comparing(forge.gamemodes.limited.CustomLimited::getName,
                String.CASE_INSENSITIVE_ORDER));
        // Los importados de CubeCobra, delante: son los que ha traido el
        // jugador (Discord, 25-10-2026). Ver CubeCobra.
        final java.util.Set<String> taken = new java.util.HashSet<>();
        for (final forge.gamemodes.limited.CustomLimited c : out) {
            taken.add(c.getName());
        }
        final List<forge.gamemodes.limited.CustomLimited> mine = CubeCobra.imported(taken);
        mine.sort(java.util.Comparator.comparing(forge.gamemodes.limited.CustomLimited::getName,
                String.CASE_INSENSITIVE_ORDER));
        out.addAll(0, mine);
        return out;
    }

    /**
     * Empieza un draft de UN CUBO concreto, sin preguntar nada.
     *
     * <p>El camino de siempre —{@code BoosterDraft.createDraft(Custom)}— hace
     * exactamente lo que hace falta (lee el cubo, monta los sobres, reparte
     * entre ocho jugadores), pero por dentro pregunta "qué cubo" con un
     * {@code SGuiChoose.oneOrNone}, o sea un diálogo del motor levantado
     * desde donde no toca — la elección ya se hizo en nuestra pantalla. Se
     * <b>contesta esa pregunta antes de que se haga</b>: un elegidor de
     * usar-y-tirar que sólo sabe devolver ESTE cubo, instalado justo para
     * esta llamada y quitado en el {@code finally} pase lo que pase — si se
     * quedara puesto, la siguiente pregunta de fuera de partida (la aventura,
     * por ejemplo) se contestaría sola sin que nadie lo supiera.
     *
     * @return null si el cubo no existe o el motor no ha podido generar el
     *         producto
     */
    public static NeoDraft startCube(final String cubeName) {
        return startCube(cubeName, CubeOptions.DEFAULT);
    }

    /**
     * Igual, y con {@code commander} el cubo se draftea como Commander Draft
     * ({@link CommanderCubeDraft}): los rivales buscan comandante y el evento
     * sale con la marca, como uno de Commander Legends.
     */
    public static NeoDraft startCube(final String cubeName, final boolean commander) {
        return startCube(cubeName, new CubeOptions(commander, 0, false));
    }

    /** Igual, con los jugadores de la mesa y sin basicas gratis si se piden ({@link CubeOptions}). */
    public static NeoDraft startCube(final String cubeName, final CubeOptions options) {
        return startCube(cubeName, options, DraftSeed.fresh());
    }

    static NeoDraft startCube(final String cubeName, final CubeOptions options, final long seed) {
        // Antes de sembrar: la primera vez, el motor lee sus cubos con varios
        // hilos a la vez, que HEREDAN el azar y lo gastan cada vez en un orden.
        BoosterDraft.loadCustomDrafts();
        forge.gamemodes.limited.CustomLimited match = null;
        for (final forge.gamemodes.limited.CustomLimited c : cubes()) {
            if (c.getName().equals(cubeName)) {
                match = c;
                break;
            }
        }
        if (match == null) {
            return null;
        }
        final forge.gamemodes.limited.CustomLimited chosen = match;
        // Siempre, no solo cuando se pide: un cubo pequenyo abierto para ocho
        // se queda sin cartas a mitad de los sobres y el motor revienta.
        chosen.setNumPlayers(options.playersFor(chosen));
        final forge.neo.platform.NeoGuiBase.Chooser previous = forge.neo.platform.NeoGuiBase.getChooser();
        forge.neo.platform.NeoGuiBase.setChooser(new forge.neo.platform.NeoGuiBase.Chooser() {
            @Override
            public <T> List<T> choose(final String message, final int min, final int max,
                                      final List<T> options, final List<T> preselected,
                                      final java.util.function.Function<T, String> display) {
                return List.of((T) chosen);
            }
        });
        try {
            final BoosterDraft d = DraftSeed.with(seed, 0, () -> options.commander ? CommanderCubeDraft.create(chosen)
                    : options.noBasics ? NoBasicsDraft.create(chosen)
                    : CubeProduct.Draft.create(chosen));
            if (d == null) {
                return null;
            }
            final NeoDraft neo = new NeoDraft(d, DraftSeason.specOfCube(chosen.getName(), options), seed);
            neo.productName = chosen.getName();
            return neo;
        } finally {
            forge.neo.platform.NeoGuiBase.setChooser(previous);
        }
    }

    /**
     * De que se estan abriendo los sobres, para poder decirlo en pantalla.
     *
     * <p>Se apunta aqui y no se le pregunta al motor: la sobrecarga de
     * {@code createDraft} que recibe el bloque ya hecho <b>no rellena</b> su
     * {@code productName}, asi que preguntarselo devolveria null.
     */
    public String productName() {
        return productName;
    }

    private String productName = "";

    /** El sobre que hay delante ahora mismo, o null si el draft ha terminado. */
    public CardPool currentPack() {
        return pack;
    }

    /** Las cartas del sobre, una por copia y en orden estable. */
    public List<PaperCard> currentCards() {
        final List<PaperCard> out = new ArrayList<>();
        if (pack != null) {
            for (final Map.Entry<PaperCard, Integer> e : pack) {
                for (int i = 0; i < e.getValue(); i++) {
                    out.add(e.getKey());
                }
            }
        }
        return out;
    }

    /** Ronda de sobres: 1, 2 o 3 en un draft normal. */
    public int round() {
        return draft.getRound();
    }

    /** Los sobres de verdad: el Twobert son cinco de nueve cartas, no tres. */
    @Override
    public int packs() {
        return draft instanceof forge.gamemodes.limited.BoosterDraft bd && bd.getNumRounds() > 0
                ? bd.getNumRounds() : 3;
    }

    /** Que numero de pick es este dentro del sobre, empezando en 1. */
    public int pickNumber() {
        return packSize <= 0 ? 1 : packSize - (pack == null ? 0 : pack.countAll()) + 1;
    }

    /** Cuantas cartas quedan en el sobre. */
    public int cardsLeft() {
        return pack == null ? 0 : pack.countAll();
    }

    public boolean isDone() {
        return pack == null;
    }

    /** Lo que llevas cogido, en el orden en que lo cogiste. */
    public List<PaperCard> picked() {
        return new ArrayList<>(picked);
    }

    private final List<PaperCard> picked = new ArrayList<>();

    /** Lo que el jugador quiere en el mazo, ver {@link PackSource#planMain}. */
    private final List<PaperCard> plannedMain = new ArrayList<>();

    @Override
    public void planMain(final List<PaperCard> main) {
        plannedMain.clear();
        if (main != null) {
            plannedMain.addAll(main);
        }
    }

    /**
     * Coge una carta del sobre.
     *
     * <p>La comprobacion rara del principio no es nuestra: el Archdemon of
     * Paliano te obliga a coger una al azar. Las cartas que te hacen saltarte
     * picks (Agent of Acquisitions) no llegan aqui: los sobres que no puedes
     * coger los pasa {@link #waitForPack} sin ensenyartelos.
     *
     * @return la carta que de verdad se ha cogido, que puede no ser la pedida
     */
    public PaperCard pick(final PaperCard wanted) {
        if (pack == null || wanted == null) {
            return null;
        }
        return seeded(() -> pickNow(wanted));
    }

    private PaperCard pickNow(final PaperCard wanted) {
        final LimitedPlayer me = draft.getHumanPlayer();
        PaperCard chosen = wanted;
        if (me.hasArchdemonCurse()) {
            chosen = me.pickFromArchdemonCurse(me.nextChoice());
        }
        final boolean passed = draft.setChoice(chosen);
        picked.add(chosen);
        advance(passed);
        return chosen;
    }

    /** Pasar sin coger nada. Alguna carta del propio draft lo provoca. */
    public void skip() {
        if (pack != null) {
            seeded(() -> {
                draft.skipChoice();
                advance(true);
                return null;
            });
        }
    }

    /**
     * Pide el siguiente sobre. Si no queda ninguno, cierra el draft.
     *
     * @param passed false si una carta te deja seguir cogiendo de ESTE sobre
     *               (Agent of Acquisitions, Leovold's Operative, Cogwork
     *               Librarian): entonces no hay nada que esperar ni que pasar
     */
    private void advance(final boolean passed) {
        if (draft instanceof BoosterDraft d) {
            final DraftPack mine = d.getHumanPlayer().nextChoice();
            if (passed || mine == null || mine.isEmpty()) {
                waitForPack(d);
            }
        }
        final CardPool next = draft.hasNextChoice() ? draft.nextChoice() : null;
        if (next == null || next.isEmpty()) {
            pack = null;
            return;
        }
        // Sobre NUEVO, que no es lo mismo que "otro objeto": el motor devuelve
        // un CardPool distinto en cada llamada, asi que comparar referencias
        // reiniciaba la cuenta en cada pick y el contador se quedaba en "pick 1"
        // los quince picks. Dentro de un sobre el numero de cartas solo puede
        // BAJAR (te lo pasa el de al lado con una menos); si sube, es otro sobre.
        final int size = next.countAll();
        final boolean opened = pack == null || size > pack.countAll();
        if (opened) {
            packSize = size;
        }
        pack = next;
        if (opened && mine) {
            mixPacks();
        }
    }

    /** Con "que salgan en todos lados": tus cartas creadas, tambien en estos sobres. */
    private boolean mine;

    /**
     * Mete las cartas creadas en un draft que empiezas tu. Entonces no lleva codigo: quien
     * lo recibiera no tiene tus cartas. Con el ajuste apagado (de fabrica) no hace nada.
     */
    private static NeoDraft mixMine(final NeoDraft d) {
        if (d != null && d.pack != null && forge.neo.custom.CustomEverywhere.active()) {
            d.mine = true;
            d.code = null;
            d.mixPacks();
        }
        return d;
    }

    /** El sobre que cada uno tiene delante, recien abierto. */
    private void mixPacks() {
        if (!(draft instanceof BoosterDraft d)) {
            return;
        }
        for (final forge.gamemodes.limited.LimitedPlayer p : d.getAllPlayers()) {
            final DraftPack open = p.nextChoice();
            if (open != null) {
                forge.neo.custom.CustomEverywhere.intoPack(open);
            }
        }
        final DraftPack own = d.getHumanPlayer().nextChoice();
        if (own != null) {
            pack = new CardPool();
            pack.addAllFlat(own);
        }
    }

    /**
     * Mueve los sobres de los rivales hasta que te llegue uno o se acabe la
     * ronda: lo que hace {@code BoosterDraft.nextChoice()} llamandose a si
     * mismo, pero con final.
     *
     * <p>Por que (17-12-2026, 11 de cada 150 drafts de Conspiracy): hay sobres
     * que <b>nadie puede coger</b>. Quien usa Agent of Acquisitions se lleva un
     * sobre entero y no elige mas en esa ronda; si ademas tiene Canal Dredger,
     * la ultima carta de cada sobre va a el, no la coge y se la vuelve a pasar a
     * si mismo. Y sin Dredger, con dos cartas por sobre
     * ({@code DoublePick.ALWAYS}), {@code keepsPackAfterPick} le deja el sobre
     * para siempre si lleva cogido un numero impar. La ronda no se acaba nunca,
     * el motor recurre hasta {@code StackOverflowError} y el draft se pierde.
     *
     * <p>Lo mismo si quien usa Agent of Acquisitions <b>eres tu</b>: los sobres
     * que te lleguen esa ronda los pasa el, sin ensenyartelos. Antes cada clic
     * te dejaba el mismo delante y el draft no se podia acabar.
     *
     * <p>Solo da vueltas cuando no tienes un sobre del que coger a media ronda
     * (en un draft sin cartas raras, nunca). Cada vuelta es la del motor, paso por paso: los
     * rivales cogen ({@link #rivalsPick}) y se pasan los sobres. Si en una vuelta
     * entera a la mesa nadie ha cogido nada, los que quedan estan atascados y
     * los mueve {@link #releasePacks}.
     *
     * <p>Al salir, el turno de los rivales sigue pendiente, que es como lo deja
     * {@code passPacks} dentro del motor: de eso se ocupa {@code nextChoice}.
     */
    private static void waitForPack(final BoosterDraft d) {
        final LimitedPlayer me = d.getHumanPlayer();
        int idle = 0;
        int releases = 0;
        while (!d.isRoundOver()) {
            final DraftPack mine = me.nextChoice();
            if (mine != null && mine.isEmpty()) {
                // Un sobre agotado en tus manos: se pasa y ya esta.
                d.skipChoice();
                continue;
            }
            // Una sola pregunta por sobre: shouldSkipThisPick gasta el salto.
            if (mine != null && !me.shouldSkipThisPick()) {
                return;
            }
            if (rivalsPick(d)) {
                idle = 0;
                releases = 0;
            } else {
                idle++;
            }
            if (idle > d.getPodSize()) {
                releases++;
                releasePacks(d, releases > d.getPodSize());
                idle = 0;
            } else {
                d.passPacks();
            }
        }
    }

    /** {@code BoosterDraft.computerChoose}, que es {@code protected}. @return si alguno ha cogido algo */
    private static boolean rivalsPick(final BoosterDraft d) {
        boolean any = false;
        for (final LimitedPlayer p : d.getOpposingPlayers()) {
            if (p.shouldSkipThisPick()) {
                continue;
            }
            Boolean passes;
            do {
                final PaperCard card = p.chooseCard();
                passes = p.draftCard(card);
                any |= passes != null;
            } while (passes != null && !passes);
        }
        return any;
    }

    /**
     * Suelta los sobres atascados: todos estan en manos de alguien que no elige
     * mas en esta ronda. La ultima carta de un sobre es de quien tiene Canal
     * Dredger, y si el no la puede coger <b>se queda sin draftear</b>; los demas
     * sobres van al de al lado, como los pasaria cualquiera.
     *
     * @param nobody la mesa entera se ha saltado la ronda: se retiran todos
     */
    private static void releasePacks(final BoosterDraft d, final boolean nobody) {
        final Map<DraftPack, LimitedPlayer> moved = new java.util.IdentityHashMap<>();
        int left = 0;
        for (final LimitedPlayer p : d.getAllPlayers()) {
            for (int n = p.getPackQueueSize(); n > 0; n--) {
                final DraftPack pack = p.passPack();
                if (pack == null || pack.isEmpty()) {
                    continue;
                }
                if (nobody || pack.size() == 1 && p.hasCanalDredger()) {
                    left += pack.size();
                } else {
                    moved.put(pack, d.getNeighbor(p, d.getRound() % 2 == 1));
                }
            }
        }
        moved.forEach((pack, to) -> to.receiveOpenedPack(pack));
        System.out.println("[draft] ronda " + d.getRound() + ", sobres que nadie podia coger: "
                + moved.size() + " pasan al siguiente y " + left + " cartas se quedan sin draftear");
    }

    /**
     * Cierra el draft y lo guarda con las cartas de los ocho jugadores.
     *
     * <p>El resultado NO es un mazo, es un {@link DeckGroup}: tu pool y los
     * siete mazos que los rivales han draftado a la vez que tu. Eso es lo que
     * hace que jugar un draft tenga sentido — te enfrentas a lo que se llevaron
     * ellos, no a un preconstruido cualquiera.
     *
     * <p>Tus cartas llegan a la <b>banda</b> ({@code DeckSection.Sideboard}),
     * que es como Forge representa "el pool del que aun tienes que montar el
     * mazo", y al principal pasa solo lo que el jugador fue poniendo en el
     * mazo durante el draft ({@link #planMain}). Nada se monta solo.
     */
    public DeckGroup save(final String name) {
        final DeckGroup group = toGroup(name);
        // El mazo sale VACIO: montarlo es cosa del jugador (o del boton "Montar
        // solo" del editor). Ver LimitedAutoBuild.
        DraftRun.markSplit(name, DraftRun.Kind.DRAFT);
        DraftRun.saveSeats(name, seats);
        DraftRun.saveProduct(name, DraftRun.Kind.DRAFT, productName());
        DraftRun.saveCode(name, DraftRun.Kind.DRAFT, code());
        FModel.getDecks().getDraft().add(group);
        if (daily != null) {
            DailyDraft.saved(name, daily);
        }
        return group;
    }

    /**
     * Lo mismo que {@link #save}, sin guardarlo en ningun sitio: el grupo con
     * tu pool y los siete mazos de los rivales. El torneo de la Quest lo
     * guarda en la Quest, no en los drafts de siempre.
     */
    public DeckGroup toGroup(final String name) {
        // Un paso fijo, y no el siguiente: "Aceptar" y "Cancelar" del nombre
        // guardan los dos, y los mazos de los rivales tienen que ser los mismos.
        final Deck[] ai = seed == null ? closeAndBuild() : DraftSeed.with(seed, DraftSeed.DECKS, this::closeAndBuild);
        final LimitedPlayer[] rivals = draft.getOpposingPlayers();
        for (int i = 0; i < ai.length && i < rivals.length; i++) {
            ai[i].setDraftNotes(rivals[i].getSerializedDraftNotes());
        }

        final LimitedPlayer me = draft.getHumanPlayer();
        final Deck mine = (Deck) me.getDeck().copyTo(name);
        for (final PaperCard removed : me.getRemovedFromCardPool()) {
            // Cartas que otra carta del draft te ha quitado del pool.
            mine.get(DeckSection.Sideboard).remove(removed);
        }
        mine.setDraftNotes(me.getSerializedDraftNotes());
        // Lo que el jugador fue poniendo en el mazo durante el draft pasa de
        // la banda al principal. Mazo y banda son disjuntos: se MUEVE.
        final CardPool side = mine.get(DeckSection.Sideboard);
        for (final PaperCard card : plannedMain) {
            if (side.count(card) > 0) {
                side.remove(card, 1);
                mine.getMain().add(card, 1);
            }
        }
        // COMMANDER DRAFT, como Forge (CEditorDraftingProcess): los sobres de
        // Commander Legends y compania ya se draftean "de dos en dos" y los
        // rivales montan mazo de Commander; el humano lleva la marca, que es
        // lo que lee DraftDeckContext y la partida.  El comandante gratis ya
        // no va en otra marca: desde Forge #12919 lo deduce el motor del pool
        // (CommanderDraft.freeCommanders).
        if (draft instanceof forge.gamemodes.limited.BoosterDraft bd && bd.isCommanderDraft()) {
            mine.getTags().add(CommanderDraft.TAG);
        }
        if (draft instanceof CommanderSetDraft) {
            mine.getTags().add(CommanderDraft.PARTNERS_TAG);
            for (final Deck d : ai) {
                d.getTags().add(CommanderDraft.PARTNERS_TAG);
            }
        }
        if (noBasics()) {
            mine.getTags().add(NoBasicsDeck.TAG);
        }
        final DeckGroup group = new DeckGroup(name);
        group.setHumanDeck(mine);
        group.addAiDecks(ai);
        return group;
    }

    private Deck[] closeAndBuild() {
        draft.postDraftActions();
        return rivalDecks(draft);
    }

    /**
     * Los mazos de los rivales, <b>uno a uno</b>: lo mismo que
     * {@code getComputerDecks()}, pero si el motor no sabe montar el de UN
     * asiento, ese asiento lleva otro mazo hecho con su pool y el draft se
     * guarda igual.
     *
     * <p>Por que (24-11-2026, cerrando la 1.0.65): en un Commander Draft la IA
     * se queda con el primer legendario que pueda ser comandante y fija sus
     * colores a su identidad. Si es <b>incoloro</b> (un artefacto legendario:
     * pasa en el Legendary Cube o en cualquier cubo con artefactos), el
     * constructor de Forge solo admite cartas incoloras, cuenta cero simbolos
     * de color y {@code LimitedDeckBuilder.addLands} revienta con
     * "Add Lands to empty deck list!" (su propio TODO lo dice). Y
     * {@code getComputerDecks} monta los siete de un tiron: un asiento roto
     * tiraba los siete — y con ellos el guardado entero, o sea los 45 picks
     * del jugador, porque "Aceptar" y "Cancelar" del nombre llaman los dos a
     * {@link #save} y fallaban igual una y otra vez. Ver las trampas conocidas.
     *
     * <p>El orden es el de {@code getOpposingPlayers()}, el mismo que el de
     * {@code getComputerDecks()} (y del que depende {@link DraftSeats}).
     */
    static Deck[] rivalDecks(final IBoosterDraft draft) {
        final LimitedPlayer[] rivals = draft.getOpposingPlayers();
        for (final LimitedPlayer p : rivals) {
            if (!(p instanceof LimitedPlayerAI)) {
                return draft.getComputerDecks();
            }
        }
        final CardEdition land = IBoosterDraft.LAND_SET_CODE[0];
        final String landCode = land == null ? null : land.getCode();
        final Deck[] out = new Deck[rivals.length];
        for (int i = 0; i < rivals.length; i++) {
            out[i] = rivalDeck((LimitedPlayerAI) rivals[i], landCode, i + 1);
        }
        return out;
    }

    /** El mazo de un rival: el del motor, y si revienta, {@link #fallbackDeck}. Nunca null. */
    static Deck rivalDeck(final LimitedPlayerAI seat, final String landCode, final int seatNo) {
        try {
            final Deck built = seat.buildDeck(landCode);
            if (built != null && !built.getMain().isEmpty()) {
                return built;
            }
        } catch (final RuntimeException e) {
            FALLBACKS.incrementAndGet();
            System.err.println("[draft] el motor no ha podido montar el mazo del rival " + seatNo
                    + " (" + e.getMessage() + "): se le monta otro con su pool");
        }
        return fallbackDeck(seat, landCode);
    }

    /** Cuantas veces ha hecho falta {@link #fallbackDeck}: lo mira CommanderDraftCheck. */
    static final java.util.concurrent.atomic.AtomicInteger FALLBACKS = new java.util.concurrent.atomic.AtomicInteger();

    private static final int CMD_DECK = 60;
    private static final int CMD_LANDS = 24;

    /**
     * Un mazo para el asiento cuyo mazo no ha sabido montar el motor, con
     * <b>sus</b> cartas: sigues jugando contra lo que draftearon a tu lado.
     *
     * <ol>
     * <li>Commander Draft: otro comandante <b>con color</b> de su pool, y el
     *     mazo lo monta el propio motor alrededor de el.</li>
     * <li>Si no hay ninguno (un pool todo incoloro), a mano: su comandante,
     *     las cartas de su identidad y tierras basicas — Yermos si es incoloro.</li>
     * <li>Sin Commander: el "Montar solo" del editor ({@link LimitedAutoBuild}).</li>
     * </ol>
     */
    static Deck fallbackDeck(final LimitedPlayerAI seat, final String landCode) {
        final List<PaperCard> pool = new ArrayList<>(seat.getDeck().getOrCreate(DeckSection.Sideboard).toFlatList());
        if (seat instanceof CommanderLimitedPlayerAI cmd) {
            int tries = 0;
            for (final PaperCard cand : colouredCommanders(pool)) {
                if (tries++ >= 5) {
                    break;
                }
                final List<PaperCard> rest = new ArrayList<>(pool);
                rest.remove(cand);
                try {
                    final Deck d = new CommanderDraftDeckBuilder(rest, new CommanderDeckColors(), cand, null)
                            .buildDeck(landCode);
                    if (d != null && !d.getMain().isEmpty()) {
                        return d;
                    }
                } catch (final RuntimeException ignored) {
                    // el siguiente candidato
                }
            }
            return handBuiltCommanderDeck(cmd, pool, landCode);
        }
        final Deck d = new Deck("Draft");
        final CardPool main = LimitedAutoBuild.build(pool, landCode);
        final List<PaperCard> side = new ArrayList<>(pool);
        if (main != null) {
            for (final Map.Entry<PaperCard, Integer> e : main) {
                d.getMain().add(e.getKey(), e.getValue());
                for (int i = 0; i < e.getValue(); i++) {
                    side.remove(e.getKey());
                }
            }
        } else {
            d.getMain().add(pool);
            side.clear();
            addBasics(d.getMain(), ColorSet.WUBRG, 17, landCode);
        }
        d.getOrCreate(DeckSection.Sideboard).add(side);
        return d;
    }

    /** Los comandantes con color del pool, el que mas cartas del pool admite primero. */
    private static List<PaperCard> colouredCommanders(final List<PaperCard> pool) {
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : pool) {
            if (c.getRules().canBeCommander() && !c.getRules().getColorIdentity().isColorless() && !out.contains(c)) {
                out.add(c);
            }
        }
        out.sort((a, b) -> Integer.compare(fits(pool, b.getRules().getColorIdentity()),
                fits(pool, a.getRules().getColorIdentity())));
        return out;
    }

    private static int fits(final List<PaperCard> pool, final ColorSet identity) {
        int n = 0;
        for (final PaperCard c : pool) {
            if (identity.containsAllColorsFrom(c.getRules().getColorIdentity().getColor())) {
                n++;
            }
        }
        return n;
    }

    private static Deck handBuiltCommanderDeck(final CommanderLimitedPlayerAI seat, final List<PaperCard> pool,
                                               final String landCode) {
        PaperCard commander = seat.getCommander();
        final PaperCard partner = seat.getPartner();
        if (commander == null) {
            for (final PaperCard c : pool) {
                if (c.getRules().canBeCommander()) {
                    commander = c;
                    break;
                }
            }
        }
        final Deck d = new Deck(commander == null ? "Commander Draft" : commander.getName() + " Commander Draft");
        final List<PaperCard> rest = new ArrayList<>(pool);
        ColorSet identity = ColorSet.WUBRG;
        int target = CMD_DECK;
        if (commander != null) {
            rest.remove(commander);
            d.getOrCreate(DeckSection.Commander).add(commander);
            identity = commander.getRules().getColorIdentity();
            target--;
            if (partner != null) {
                rest.remove(partner);
                d.getOrCreate(DeckSection.Commander).add(partner);
                identity = ColorSet.combine(identity, partner.getRules().getColorIdentity());
                target--;
            }
        }
        final CardPool main = d.getMain();
        int spells = 0;
        for (final java.util.Iterator<PaperCard> it = rest.iterator(); it.hasNext() && spells < target - CMD_LANDS;) {
            final PaperCard c = it.next();
            if (!c.getRules().getType().isBasicLand()
                    && identity.containsAllColorsFrom(c.getRules().getColorIdentity().getColor())) {
                main.add(c);
                it.remove();
                spells++;
            }
        }
        addBasics(main, identity, target - spells, landCode);
        d.getOrCreate(DeckSection.Sideboard).add(rest);
        return d;
    }

    /**
     * {@code count} basicas repartidas entre los colores; sin color, Yermos
     * (y si la base no los tuviera, Llanuras: un coste generico se paga con
     * cualquier cosa).
     */
    static void addBasics(final CardPool main, final ColorSet colours, final int count, final String landCode) {
        final List<PaperCard> basics = new ArrayList<>();
        for (final forge.card.MagicColor.Color c : colours.getOrderedColors()) {
            final PaperCard b = basic(c.getBasicLandType(), landCode);
            if (b != null) {
                basics.add(b);
            }
        }
        if (basics.isEmpty()) {
            final PaperCard wastes = basic("Wastes", landCode);
            basics.add(wastes != null ? wastes : basic("Plains", landCode));
        }
        for (int i = 0; i < count; i++) {
            main.add(basics.get(i % basics.size()));
        }
    }

    private static PaperCard basic(final String name, final String landCode) {
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();
        PaperCard p = landCode == null ? null : db.getCard(name, landCode);
        if (p == null) {
            p = db.getCard(name);
        }
        return p;
    }

    /**
     * Lo que se llevo cada rival del draft.
     *
     * <p>Existe para poder <b>comprobarlo</b>: la pregunta razonable de quien
     * juega un draft es si los siete rivales llevan de verdad lo que draftearon
     * a su lado o un mazo inventado. Sus mazos los monta el motor
     * ({@code LimitedPlayerAI.buildDeck} → {@code BoosterDeckBuilder}) a partir
     * de este mismo pool y de los colores que fueron acumulando pick a pick, y
     * {@code DraftCheck} lo verifica carta por carta.
     *
     * @return una lista por rival, en el mismo orden que
     *         {@code getComputerDecks()}
     */
    public List<CardPool> rivalPools() {
        final List<CardPool> out = new ArrayList<>();
        for (final LimitedPlayer p : draft.getOpposingPlayers()) {
            final Deck theirs = p.getDeck();
            out.add(theirs == null ? new CardPool() : theirs.get(DeckSection.Sideboard));
        }
        return out;
    }

    /** Los drafts ya guardados. */
    public static Iterable<DeckGroup> saved() {
        return FModel.getDecks().getDraft();
    }
}
