package forge.neo.quest;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import forge.deck.Deck;
import forge.gamemodes.quest.QuestController;
import forge.gamemodes.quest.QuestEventDifficulty;
import forge.gamemodes.quest.QuestEventChallenge;
import forge.gamemodes.quest.QuestEventDuel;
import forge.gamemodes.quest.QuestMode;
import forge.gamemodes.quest.QuestWorld;
import forge.gamemodes.quest.StartingPoolPreferences;
import forge.gamemodes.quest.data.DeckConstructionRules;
import forge.gamemodes.quest.data.QuestData;
import forge.gamemodes.quest.data.QuestPreferences;
import forge.gamemodes.quest.io.QuestDataIO;
import forge.item.PaperCard;
import forge.util.ItemPool;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

/**
 * La aventura: una partida de Quest en curso.
 *
 * <p>Es a {@code QuestController} lo que {@link forge.neo.draft.NeoDraft} es al
 * draft: la tabla que enchufa lo que Forge ya tiene, <b>sin una regla propia</b>.
 * El motor trae la aventura entera — 72 clases en {@code forge.gamemodes.quest}:
 * coleccion, creditos, tienda, sobres, duelos por dificultad, subidas de nivel,
 * desbloqueo de ediciones y el guardado. Lo que no trae es la pantalla.
 *
 * <p>Las dos modalidades que se pidieron NO son cosa nuestra: el motor las tiene
 * como {@link DeckConstructionRules}. En {@code Commander} la aventura entera se
 * juega con mazos de comandante y 40 vidas, y lo aplica el propio
 * {@code QuestUtil} al montar cada duelo.
 *
 * <p>El progreso se guarda en {@code %APPDATA%\\Forge\\quest\\<nombre>.dat}, que
 * es donde lo guarda tambien la instalacion normal de Forge: una aventura
 * empezada aqui se puede seguir alli y al reves.
 *
 * <p>Cero JavaFX a proposito: asi el bucle entero se puede probar sin abrir una
 * ventana ({@code run.cmd questcheck}).
 */
public final class NeoQuest {

    private NeoQuest() {
    }

    /** Con que reglas se juega toda la aventura. */
    public enum Modalidad {
        ESTANDAR("Estandar", DeckConstructionRules.Default,
                "Mazos de 60 cartas y 20 vidas, como una partida normal"),
        COMMANDER("Commander", DeckConstructionRules.Commander,
                "Toda la aventura con mazos de comandante y 40 vidas");

        private final String label;
        private final DeckConstructionRules rules;
        private final String description;

        Modalidad(final String label, final DeckConstructionRules rules, final String description) {
            this.label = label;
            this.rules = rules;
            this.description = description;
        }

        public String getLabel() {
            return forge.neo.NeoText.get("quest.mode." + name() + ".label");
        }

        public String getDescription() {
            return forge.neo.NeoText.get("quest.mode." + name() + ".desc");
        }

        public DeckConstructionRules getRules() {
            return rules;
        }

        public static Modalidad of(final DeckConstructionRules rules) {
            return rules == DeckConstructionRules.Commander ? COMMANDER : ESTANDAR;
        }
    }

    /** Lo dificil que se pone. Son los cuatro niveles del motor. */
    public enum Dificultad {
        FACIL("Facil", 0), NORMAL("Normal", 1), DIFICIL("Dificil", 2), EXPERTA("Experta", 3);

        private final String label;
        private final int index;

        Dificultad(final String label, final int index) {
            this.label = label;
            this.index = index;
        }

        public String getLabel() {
            return forge.neo.NeoText.get("quest.difficulty." + name());
        }

        public int getIndex() {
            return index;
        }
    }

    // ---------------------------------------------------------------
    // Empezar eligiendo solo los colores
    // ---------------------------------------------------------------

    /*
     * Discord, 13-10-2026: "what if we have another mode that we only choose
     * the starting color just like ascension? ... too many option is not
     * freeing, it's limitating". Con 505 preconstruidos (173 en Commander) y
     * ~10.800 comandantes, elegir el mazo era la parte dura de empezar.
     *
     * Es una tercera forma de elegir el mazo de salida, no un modo nuevo: la
     * Quest que sale es la de siempre. En Estandar, el mazo flojo de Ascenso
     * por colores a 60 cartas (AscentSeedDeck.questStarter). En Commander, un
     * comandante al azar de ESOS colores exactos, y su mazo como al elegirlo
     * (NeoCommanderDuels.starter). Compartido con Android por el jar.
     */

    /**
     * Un comandante al azar cuya identidad son exactamente esos colores, del
     * pozo de la Quest; con {@code NO_COLOURS}, uno cualquiera. Null si no hay
     * ninguno (un pozo de pocas expansiones puede no tener de esos colores).
     */
    public static PaperCard commanderOfColours(final byte colours,
                                               final forge.neo.ascent.AscentPool pool) {
        final forge.neo.ascent.AscentPool p = pool == null ? forge.neo.ascent.AscentPool.ALL : pool;
        if (colours == forge.neo.ascent.AscentSeedDeck.NO_COLOURS) {
            return forge.neo.ascent.AscentSeedDeck.randomCommander(p);
        }
        final List<PaperCard> fit = new ArrayList<>();
        for (final PaperCard c : forge.neo.ascent.AscentSeedDeck.commanderPool(p)) {
            if (c.getRules().getColorIdentity().getColor() == colours) {
                fit.add(c);
            }
        }
        return fit.isEmpty() ? null : fit.get(forge.util.MyRandom.getRandom().nextInt(fit.size()));
    }

    /**
     * El mazo de salida de una Quest de Estandar con esos colores (o al azar),
     * o null si no ha salido. Tarda: llamarlo fuera del hilo de interfaz.
     *
     * @param name como se llama el mazo (lo pone quien llama, en su idioma)
     */
    public static Deck colourStarter(final String name, final byte colours,
                                     final forge.neo.ascent.AscentPool pool) {
        try {
            final Deck d = forge.neo.ascent.AscentSeedDeck.questStarter(name, colours, pool);
            return d == null || d.getMain().countAll() == 0 ? null : d;
        } catch (final RuntimeException e) {
            System.out.println("[quest] no ha salido el mazo por colores: " + e);
            return null;
        }
    }

    // ---------------------------------------------------------------
    // Empezar, cargar, guardar, abandonar
    // ---------------------------------------------------------------

    /**
     * Empieza una aventura nueva y la deja cargada.
     *
     * <p>Los parametros que van a null son deliberados: sin formato de premios
     * ni de pool inicial, la aventura usa TODAS las cartas de Forge, que es lo
     * que hace que abrir un sobre pueda darte cualquier cosa. Es el equivalente
     * de "Unrestricted" en la pantalla vieja.
     */
    public static void start(final String name, final Modalidad modalidad,
                             final Dificultad dificultad) {
        start(name, modalidad, dificultad, null);
    }

    /**
     * Empieza una aventura con un mazo concreto de partida.
     *
     * <p>Esto es lo que hace que la aventura tenga cuesta arriba: empiezas con
     * un <b>preconstruido</b> — un mazo de verdad, jugable y bastante malo — en
     * vez de con trescientas cartas sueltas, y lo vas mejorando con lo que
     * salga de los sobres. Es la diferencia entre "monta un mazo con este pool"
     * y "toma este mazo, hazlo mejor".
     *
     * <p>El motor lo soporta de serie: {@code newGame} con {@code startingCards}
     * mete el mazo entero en tu coleccion Y te lo deja montado, asi que puedes
     * jugar el primer duelo sin pasar por el constructor.
     *
     * @param startingDeck el mazo con el que empiezas, o null para un pool suelto
     */
    public static void start(final String name, final Modalidad modalidad,
                             final Dificultad dificultad, final Deck startingDeck) {
        start(name, modalidad, dificultad, startingDeck, QuestWorld.MAINWORLDNAME);
    }

    /**
     * Y en el mundo que se elija.
     *
     * <p>El mundo <b>no es un decorado</b>: cada uno trae su lista de
     * expansiones y de prohibidas, y ademas su propia carpeta de rivales y de
     * desafios. Empezar en Zendikar significa que la tienda solo vende sobres
     * de Zendikar y que los rivales son los de esa carpeta. Ver
     * {@link NeoQuestWorlds}.
     *
     * @param worldName el mundo, o null para el principal
     */
    public static void start(final String name, final Modalidad modalidad,
                             final Dificultad dificultad, final Deck startingDeck,
                             final String worldName) {
        start(name, modalidad, dificultad, startingDeck, worldName, null);
    }

    /**
     * Y solo con unas expansiones (Discord, 03-10-2026: <i>"something similar
     * for Quest (choosing sets by year)"</i>). El mismo pozo que Ascenso
     * ({@link forge.neo.ascent.AscentPool}: todas, desde/hasta o las que se
     * elijan), y se cumple por tres sitios:
     *
     * <ul>
     *   <li><b>El formato de la Quest</b> ({@code newGame(..., formatPrizes,
     *       ...)}): es lo que hace el "formato a medida" del Forge de
     *       siempre. Con el, el motor ya limita las sueltas de la tienda, los
     *       preconstruidos, las cajas, los premios en cartas y los drafts. Y se
     *       pueden DESBLOQUEAR mas con victorias ({@link NeoQuestUnlock},
     *       desde el 23-10-2026): opcional, quien quiere ese bloque no las
     *       gasta.</li>
     *   <li><b>Lo nuestro</b>: los sobres, el de colector, el sobre de premio
     *       y Secret Lair preguntan a {@link #allowsSet}.</li>
     *   <li><b>El mazo de salida</b>, convertido como los rivales de Ascenso
     *       ({@code AscentPool.restrict}): un preconstruido o el mazo de tu
     *       comandante siguen siendo un mazo jugable desde el primer duelo.</li>
     * </ul>
     *
     * <p><b>Los rivales no cambian</b>: son los mazos de Forge, como en el
     * Forge de siempre con un formato a medida. Y un pozo no se combina con un
     * mundo (los dos dicen con que expansiones se juega): con pozo, el
     * principal.
     *
     * @param pool las expansiones, o null / {@code AscentPool.ALL} para todas
     */
    public static void start(final String name, final Modalidad modalidad,
                             final Dificultad dificultad, final Deck startingDeck,
                             final String worldName, final forge.neo.ascent.AscentPool pool) {
        Deck deck = startingDeck;
        if (pool != null && !pool.isAll() && deck != null) {
            deck = pool.restrictStarter(deck, modalidad == Modalidad.COMMANDER
                    ? forge.neo.ascent.AscentRun.Mode.COMMANDER : forge.neo.ascent.AscentRun.Mode.STANDARD,
                    new java.util.Random(name == null ? 0 : name.hashCode()));
        }
        create(name, modalidad, dificultad, deck, worldName, pool);
    }

    /**
     * Empieza una Quest de Estandar con lo que ha salido de los sobres
     * ({@link QuestSealedStart}): el mazo montado, y todo lo demas en la
     * coleccion. El mazo entra TAL CUAL, sin {@code pool.restrict}: un sobre
     * trae a veces cartas de otra expansion (las laminas de regalo) y se
     * cambiarian por otras que no te han tocado.
     */
    public static void startSealed(final String name, final Dificultad dificultad,
                                   final QuestSealedStart opened, final String worldName,
                                   final forge.neo.ascent.AscentPool pool) {
        create(name, Modalidad.ESTANDAR, dificultad, opened.getDeck(), worldName, pool);
        FModel.getQuest().getCards().addAllCards(opened.leftovers());
        FModel.getQuest().getCards().resetNewList();
        save();
    }

    /** Lo ultimo de un mazo de salida: el maximo de copias y el minimo de cartas. */
    static void finishStarter(final Deck deck) {
        final forge.deck.DeckFormat format = forge.game.GameType.Quest.getDeckFormat();
        trimCopies(deck.getMain(), format);
        fillWithBasics(deck, format.getMainRange().getMinimum());
    }

    private static void create(final String name, final Modalidad modalidad,
                               final Dificultad dificultad, final Deck deck,
                               final String worldName, final forge.neo.ascent.AscentPool pool) {
        // Una Quest nueva con el nombre de otra: lo que aquella dejo junto a la
        // partida (los rivales del Coliseo, el sobre del dia) no es de esta.
        NeoColosseum.deleteSaved(name);
        NeoQuestCup.deleteSaved(name);
        NeoDailyPack.deleteSaved(name);
        QuestAcquired.deleteSaved(name);
        QuestCovers.deleteSaved(name);
        QuestDeckTags.deleteSaved(name);
        QuestLowLife.deleteSaved(name);
        QuestRivalSets.deleteSaved(name);
        NeoQuestRotation.deleteSaved(name);
        QuestClassicRivals.deleteSaved(name);
        NeoQuestTrophies.deleteSaved(name);
        NeoQuestJumpstart.deleteSaved(name);
        QuestUpgradeLevels.deleteSaved(name);
        QuestPurchases.deleteSaved(name);
        final boolean limited = pool != null && !pool.isAll();
        final forge.game.GameFormat format = limited ? formatOf(pool) : null;
        final StartingPoolPreferences prefs = new StartingPoolPreferences(
                StartingPoolPreferences.PoolType.BALANCED,
                Collections.emptyList(),   // sin colores preferidos: que salga de todo
                true,                      // con artefactos
                false,                     // sin edicion completa de regalo
                false,                     // sin duplicados
                0);

        // El mundo hay que decirlo. Con null, QuestController.resetDuelsManager
        // se queda con su variable inicializada a DEFAULT_CHALLENGES_DIR y acaba
        // sacando los "duelos" de la carpeta de DESAFIOS: rivales que no son los
        // que tocan y con la dificultad mal. Con "Main world" usa
        // res/quest/duels, que trae 238 rivales faciles.
        final String world = limited || worldName == null || worldName.isBlank()
                ? QuestWorld.MAINWORLDNAME : worldName;
        // Las cartas sueltas de salida, de las expansiones del MUNDO si tiene
        // (Discord, 07-10-2026: "I just created a new Quest game and selected
        // to start with random cards (no deck). The cards I got were not from
        // Shandalar"). Es lo que hace el Forge de siempre
        // (CSubmenuQuestStart: fmtStartPool = worldFormat). Solo el pozo de
        // salida: los premios siguen como estaban, que el mundo ya los limita
        // mientras estas en el.
        forge.game.GameFormat startFormat = format;
        if (!limited && worldName != null && !worldName.isBlank()) {
            final QuestWorld w = FModel.getWorlds().get(worldName);
            if (w != null && w.getFormat() != null) {
                startFormat = w.getFormat();
            }
        }
        // Con expansiones elegidas, se pueden DESBLOQUEAR mas con victorias
        // (Discord, 23-10-2026, como el Forge de siempre: NeoQuestUnlock). Es
        // opcional: quien quiere ESE bloque, no gasta los desbloqueos. El
        // formato lo guarda al crearse: las Quest de antes se quedan sin.
        FModel.getQuest().newGame(name, dificultad.getIndex(), QuestMode.Classic,
                format, true, deck, startFormat, world, prefs,
                modalidad.getRules());
        if (deck != null) {
            // newGame lo mete en la coleccion y en tus mazos, pero no lo deja
            // ELEGIDO: sin esto el primer duelo te dice que no tienes mazo.
            setCurrentDeck(deck.getName());
        }
        oneGamePerDuel();
        dropSideboards();
        forgetDuels();
        forgetChallenges();
        save();
        remember(name);
    }

    /** El formato de Forge con las expansiones de ese pozo. */
    private static forge.game.GameFormat formatOf(final forge.neo.ascent.AscentPool pool) {
        final List<String> codes = new java.util.ArrayList<>(pool.codes());
        java.util.Collections.sort(codes);
        return new forge.game.GameFormat("NeoForge", codes, null);
    }

    /**
     * Las expansiones a las que se limito ESTA Quest al crearla, o null si se
     * juega con todas.
     *
     * <p>Es el formato propio de la Quest ({@code getMainFormat}), no el del
     * mundo: las Quest de siempre lo tienen a null y para ellas no cambia
     * nada. Lo que hacen los mundos con la tienda es otra historia.
     */
    public static java.util.Set<String> chosenSets() {
        if (!isActive()) {
            return null;
        }
        try {
            final forge.gamemodes.quest.data.GameFormatQuest f = engine().getMainFormat();
            final List<String> codes = f == null ? null : f.getAllowedSetCodes();
            return codes == null || codes.isEmpty() ? null : new java.util.HashSet<>(codes);
        } catch (final RuntimeException ex) {
            return null;
        }
    }

    /**
     * Si alguna expansion del pozo tiene sobres. Sin ninguna, la tienda de
     * sobres y el sobre de premio de la Quest se quedan vacios: la pantalla de
     * Quest nueva no deja empezar asi (PC y Android).
     */
    public static boolean hasPacks(final forge.neo.ascent.AscentPool pool) {
        if (pool == null || pool.isAll()) {
            return true;
        }
        for (final String code : pool.codes()) {
            try {
                final forge.card.CardEdition ed = FModel.getMagicDb().getEditions().get(code);
                // Un set de Commander tambien vale: la tienda le monta su
                // sobre (NeoQuestShop.isCommanderSet, 09-10-2026).
                if (ed != null && (ed.hasBoosterTemplate() || NeoQuestShop.hasBuiltPack(ed))) {
                    return true;
                }
            } catch (final RuntimeException ex) {
                // se mira la siguiente
            }
        }
        return false;
    }

    /** Si en esta Quest se puede conseguir algo de esa expansion. */
    /**
     * Ajuste: los sobres de la tienda y el sobre de premio, solo del MUNDO en
     * que estas (Discord, 06-10-2026: <i>"limit prize packs and boosters in the
     * shop to the currently selected world ... travel to Ravnica for guild
     * stuff"</i>). <b>Encendido de fabrica</b> desde el 08-10-2026 (itch.io:
     * <i>"I won a free pack and they were all outside of the world I chose
     * (Shandalar)"</i>): quien empieza en un mundo espera sus sobres, y apagado
     * nadie sabia que existia el ajuste.
     */
    public static final String WORLD_SHOP = "quest.worldShop";

    /**
     * Las expansiones del mundo en que estas, si el ajuste esta puesto y ese
     * mundo las tiene (Ravnica: RAV, GPT, DIS, RTR, GTC, DGM); si no, null. El
     * mundo principal y los "Random ..." no las tienen.
     */
    public static java.util.Set<String> worldSets() {
        if (!isActive() || !forge.neo.NeoSettings.getBool(WORLD_SHOP, true)) {
            return null;
        }
        try {
            final forge.gamemodes.quest.data.GameFormatQuest f = engine().getWorldFormat();
            final List<String> codes = f == null ? null : f.getAllowedSetCodes();
            return codes == null || codes.isEmpty() ? null : new java.util.HashSet<>(codes);
        } catch (final RuntimeException ex) {
            return null;
        }
    }

    public static boolean allowsSet(final String code) {
        final java.util.Set<String> sets = chosenSets();
        return sets == null || sets.contains(code);
    }

    /** Deja cargada una aventura ya guardada. */
    public static boolean load(final String name) {
        final File file = fileOf(name);
        if (!file.isFile()) {
            return false;
        }
        try {
            final forge.gamemodes.quest.data.QuestData data = QuestDataIO.loadData(file);
            // Guardar va a <nombre INTERNO>.dat, y se ha leido <name>.dat: si no
            // coinciden, cada duelo se guardaria en OTRO fichero y al volver a
            // abrir esta Quest saldria siempre como estaba (15-10-2026).
            final boolean aligned = alignName(data, name);
            FModel.getQuest().load(data);
            // Forge no guarda la portada de los mazos de la Quest: va aparte.
            QuestCovers.restore();
            // Ni sus etiquetas: la funda, el arte de sus fichas...
            QuestDeckTags.restore();
            QuestAcquired.forget();
            oneGamePerDuel();
            // Las cuatro arreglan algo guardado mal; las cuatro, antes de guardar.
            final boolean renamed = repairDeckNames();
            final boolean restored = QuestUpgradeLevels.restoreFixed();
            if (dropSideboards() | renamed | aligned | restored) {
                save();
            }
            // Ya, con lo que hay: si esperase al primer guardado, ese seria el del
            // primer sobre que abras y sus cartas contarian como de antes.
            QuestAcquired.sync();
            forgetDuels();
            remember(name);
            return true;
        } catch (final IOException e) {
            System.err.println("[neo] no se ha podido cargar la aventura: " + e);
            return false;
        }
    }

    /** Vuelve a dejar cargada la ultima aventura que se estuviera jugando. */
    public static boolean resume() {
        final String saved = FModel.getQuestPreferences()
                .getPref(QuestPreferences.QPref.CURRENT_QUEST);
        if (saved != null && !saved.isBlank()) {
            final String name = saved.endsWith(".dat")
                    ? saved.substring(0, saved.length() - 4) : saved;
            if (load(name)) {
                return true;
            }
        }
        // La preferencia puede apuntar a una aventura borrada, o venir de la
        // instalacion normal de Forge sin haberse tocado nunca. Si hay alguna
        // guardada, se abre esa antes que mandar al jugador a crear otra: sus
        // aventuras viejas viven en la MISMA carpeta.
        final List<String> all = saves();
        return !all.isEmpty() && load(all.get(0));
    }

    /**
     * En la aventura los mazos no tienen banquillo.
     *
     * <p>Tres cosas, y las tres apuntan al mismo sitio. El editor de NeoForge
     * <b>no ensenya el banquillo</b> — no existe el concepto en ninguna
     * pantalla. Cada duelo es <b>una sola partida</b> ({@link
     * #oneGamePerDuel()}), asi que no se cambia nada entre juegos y el
     * banquillo no llega a usarse jamas. Y sin embargo el motor <b>si lo
     * cuenta</b> para el limite de copias: {@code getAllCardsInASinglePool}
     * suma principal y banquillo antes de mirar si te pasas de cuatro.
     *
     * <p>Juntando las tres sale el fallo que se reporto: adoptas el
     * preconstruido <i>Cavalcade Charge</i>, que trae 3 Experimental Frenzy en
     * un banquillo que no puedes ver, metes 3 en el principal porque el
     * catalogo te deja, y el cuartel general te dice que no puedes jugar con un
     * mazo en el que solo ves tres copias.
     *
     * <p><b>No se pierde nada al quitarlo.</b> Las cartas del banquillo entran
     * en tu coleccion al adoptar el mazo ({@code QuestUtilCards.addDeck} suma
     * {@code getAllCardsInASinglePool}), o sea que siguen ahi para meterlas en
     * el principal cuando quieras. Lo unico que desaparece es una zona
     * invisible que solo servia para hacer ilegal el mazo.
     *
     * @return true si habia algo que quitar (o sea, si hay que guardar)
     */
    /**
     * Que la Quest cargada se llame como el fichero del que se ha leido.
     *
     * <p>El motor guarda en {@code <nombre interno>.dat}
     * ({@code QuestDataIO.saveData}) y nosotros leemos del fichero que sale en
     * la lista. Si alguna vez no coinciden (un fichero copiado o renombrado
     * fuera, una copia de seguridad restaurada con otro nombre, una
     * sincronizacion), cada duelo se guardaria en otro fichero: la Quest de la
     * lista no avanzaria nunca. Discord, 15-10-2026, "Android Quest no
     * rewards". El campo es privado y no tiene setter que no mueva ficheros
     * ({@code QuestData.rename} mueve el del nombre interno, que podria ser el
     * de OTRA Quest), asi que se pone directamente.
     *
     * @return true si se ha corregido (hay que guardar)
     */
    static boolean alignName(final forge.gamemodes.quest.data.QuestData data, final String fileName) {
        if (data == null || fileName == null || fileName.equals(data.getName())) {
            return false;
        }
        try {
            final java.lang.reflect.Field f = forge.gamemodes.quest.data.QuestData.class.getDeclaredField("name");
            f.setAccessible(true);
            System.out.println("[quest] la Quest \"" + fileName + "\" se llamaba por dentro \""
                    + data.getName() + "\": se guardaba en otro fichero. Corregido.");
            f.set(data, fileName);
            return true;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            System.err.println("[quest] no se ha podido corregir el nombre de la Quest: " + e);
            return false;
        }
    }

    /**
     * Repara los mazos cuyo NOMBRE no es el de su clave en el almacen.
     *
     * <p>Lo dejaba "Guardar una copia" hasta el 15-10-2026: guardar metia el
     * mismo objeto que se seguia editando, y la copia le cambiaba el nombre al
     * ORIGINAL ("Abzan Armor [TDC] [2025]" guardado como "... (2)"). El
     * almacen busca por la clave y el selector ensenya el nombre, asi que al
     * elegirlo no se encontraba ("No deck picked"). Se le devuelve el nombre de
     * su clave, que es el que tenia; si el mazo elegido era el nombre roto,
     * pasa a ser ese mazo. Y si dos claves comparten el mismo objeto, la
     * segunda se queda con una copia suya.
     *
     * @return true si se ha cambiado algo (o sea, si hay que guardar)
     */
    public static boolean repairDeckNames() {
        final QuestController q = FModel.getQuest();
        if (q == null || q.getMyDecks() == null) {
            return false;
        }
        final forge.util.storage.IStorage<Deck> decks = q.getMyDecks();
        final String current = q.getCurrentDeck();
        String newCurrent = null;
        final java.util.Map<Deck, String> seen = new java.util.IdentityHashMap<>();
        final List<Deck> fixed = new ArrayList<>();
        for (final String key : new ArrayList<>(decks.getItemNames())) {
            final Deck d = decks.get(key);
            if (d == null || key == null) {
                continue;
            }
            if (!key.equals(d.getName()) || seen.containsKey(d)) {
                if (current != null && current.equals(d.getName()) && decks.get(current) == null) {
                    newCurrent = key;
                }
                fixed.add(new Deck(d, key));
            } else {
                seen.put(d, key);
            }
        }
        for (final Deck d : fixed) {
            decks.add(d);
        }
        if (newCurrent != null) {
            q.setCurrentDeck(newCurrent);
        }
        if (!fixed.isEmpty()) {
            System.out.println("[quest] mazos con el nombre cambiado, reparados: " + fixed.size()
                    + (newCurrent == null ? "" : " (el elegido vuelve a ser \"" + newCurrent + "\")"));
        }
        return !fixed.isEmpty();
    }

    public static boolean dropSideboards() {
        final QuestController q = FModel.getQuest();
        if (q == null || q.getMyDecks() == null) {
            return false;
        }
        // Se recogen primero y se sustituyen despues: anyadir al almacen
        // mientras se recorre lo revienta.
        final List<Deck> fixed = new ArrayList<>();
        for (final Deck deck : q.getMyDecks()) {
            final forge.deck.CardPool side = deck.get(forge.deck.DeckSection.Sideboard);
            if (side != null && !side.isEmpty()) {
                // COPIA, no vaciar el original: el mazo que el motor mete en
                // tus mazos al comprar un preconstruido es el MISMO objeto que
                // tiene la tienda en su catalogo. Vaciarlo ahi le quitaria el
                // banquillo al preconstruido para el resto de la sesion.
                // Menos el COMPANERO: va en el banquillo porque asi lo pide el
                // motor, y el editor de la Quest lo deja poner. Vaciarlo entero
                // se lo llevaba al volver a cargar la Quest (15-10-2026).
                final List<PaperCard> companions = new ArrayList<>();
                for (final java.util.Map.Entry<PaperCard, Integer> e : side) {
                    if (forge.neo.deck.DeckEditor.isCompanionCard(e.getKey())) {
                        companions.add(e.getKey());
                    }
                }
                if (companions.size() == 1 && side.countAll() == 1) {
                    continue;
                }
                final Deck copy = new Deck(deck, deck.getName());
                copy.get(forge.deck.DeckSection.Sideboard).clear();
                if (!companions.isEmpty()) {
                    copy.get(forge.deck.DeckSection.Sideboard).add(companions.get(0), 1);
                }
                fixed.add(copy);
            }
        }
        for (final Deck deck : fixed) {
            q.getMyDecks().add(deck);
        }
        return !fixed.isEmpty();
    }

    /**
     * Cada duelo es UNA partida, no un match al mejor de tres.
     *
     * <p>No es solo ritmo: {@code QuestWinLoseController} solo reparte
     * recompensas y anota la victoria <b>cuando el MATCH se acaba</b>
     * ({@code isMatchOver}). Con el valor de fabrica (3 partidas) ganabas el
     * duelo, volvias al cuartel general y no habia cobrado nada ni subido el
     * marcador — sintoma exacto: "15-0 -> 15-0, creditos 200 -> 200".
     */
    private static void oneGamePerDuel() {
        FModel.getQuest().setMatchLength("1");
    }

    public static void save() {
        FModel.getQuest().save();
        // Cuando entro cada carta, para "lo ultimo primero" (QuestAcquired).
        QuestAcquired.sync();
        // Y la portada de cada mazo, que el .dat de Forge pierde (QuestCovers).
        QuestCovers.sync();
        QuestDeckTags.sync();
    }

    /** true si hay una aventura cargada ahora mismo. */
    public static boolean isActive() {
        final QuestController q = FModel.getQuest();
        return q != null && q.getAssets() != null && q.getName() != null && !q.getName().isBlank();
    }

    public static QuestController engine() {
        return FModel.getQuest();
    }

    /**
     * Borra una aventura del disco.
     *
     * <p>Se pidio poder "volver a empezar cuando quieras". Aqui no hay vuelta
     * atras, asi que quien lo llame tiene que preguntar antes.
     */
    public static void delete(final String name) {
        final File dat = fileOf(name);
        final File bak = new File(ForgeConstants.QUEST_SAVE_DIR, name + ".dat.bak");
        if (dat.isFile()) {
            dat.delete();
        }
        if (bak.isFile()) {
            bak.delete();
        }
        NeoColosseum.deleteSaved(name);
        NeoQuestCup.deleteSaved(name);
        NeoDailyPack.deleteSaved(name);
        QuestAcquired.deleteSaved(name);
        QuestCovers.deleteSaved(name);
        QuestDeckTags.deleteSaved(name);
        QuestLowLife.deleteSaved(name);
        QuestClassicRivals.deleteSaved(name);
        NeoQuestTrophies.deleteSaved(name);
        NeoQuestJumpstart.deleteSaved(name);
        QuestUpgradeLevels.deleteSaved(name);
        QuestPurchases.deleteSaved(name);
        final String current = FModel.getQuestPreferences()
                .getPref(QuestPreferences.QPref.CURRENT_QUEST);
        if (current != null && current.equals(name + ".dat")) {
            remember("");
        }
    }

    /** Lo que se le cuelga al nombre de una Quest, aparte de su .dat y su .dat.bak. */
    private static final String[] SIDE_FILES = {".coliseo", ".sobre", ".neo-adquiridas", ".neo-vida-baja", ".torneo", ".vitrina", ".jumpstart", ".neo-mejoras", ".neo-compras", QuestRivalSets.SUFFIX, NeoQuestRotation.SUFFIX, QuestClassicRivals.SUFFIX, QuestCovers.SUFFIX, QuestDeckTags.SUFFIX};

    /** Lo que no puede llevar un nombre de fichero en Windows (y una Quest es un fichero). */
    private static final java.util.regex.Pattern BAD_NAME = java.util.regex.Pattern.compile("[\\\\/:*?\"<>|]");

    /**
     * Cambia el nombre de una Quest (Discord, 23-10-2026: <i>"The ability to
     * rename a campaign"</i>).
     *
     * <p>No deja ponerle el de otra que ya exista, sin mirar mayusculas: en
     * Windows "Mi campanya" y "mi campanya" son el MISMO fichero, y la segunda
     * se comeria a la primera. Lo de Forge lo mueve {@code QuestData.rename}
     * (el .dat y el .dat.bak, y guarda con el nombre nuevo); lo nuestro se
     * mueve aqui ({@link #SIDE_FILES}: el Coliseo, el sobre del dia, lo ultimo
     * conseguido, la vida baja y la Copa), y la marca de "la Quest en curso". Si era la
     * que estaba cargada, se vuelve a cargar con su nombre nuevo: la de memoria
     * guardaria en el fichero viejo.
     *
     * @return null si se ha cambiado, o la clave del texto que dice por que no
     *         ({@code questPick.rename.empty}, {@code .invalid}, {@code .taken},
     *         {@code .failed})
     */
    public static String rename(final String oldName, final String requested) {
        final String name = requested == null ? "" : requested.trim();
        if (name.isEmpty()) {
            return "questPick.rename.empty";
        }
        if (BAD_NAME.matcher(name).find() || name.endsWith(".") || name.length() > 80) {
            return "questPick.rename.invalid";
        }
        if (name.equals(oldName)) {
            return null;
        }
        for (final String other : saves()) {
            if (!other.equals(oldName) && other.equalsIgnoreCase(name)) {
                return "questPick.rename.taken";
            }
        }
        final forge.gamemodes.quest.data.QuestData data = peek(oldName);
        if (data == null) {
            return "questPick.rename.failed";
        }
        final boolean wasLoaded = oldName.equals(name());
        final String current = FModel.getQuestPreferences().getPref(QuestPreferences.QPref.CURRENT_QUEST);
        try {
            // El nombre de dentro tiene que ser el del fichero, o rename moveria otro.
            alignName(data, oldName);
            data.rename(name);
        } catch (final RuntimeException e) {
            System.err.println("[quest] no se ha podido renombrar " + oldName + ": " + e);
            return "questPick.rename.failed";
        }
        if (!fileOf(name).isFile()) {
            return "questPick.rename.failed";
        }
        for (final String suffix : SIDE_FILES) {
            final File from = new File(ForgeConstants.QUEST_SAVE_DIR, oldName + suffix);
            if (from.isFile()) {
                final File to = new File(ForgeConstants.QUEST_SAVE_DIR, name + suffix);
                if (!from.renameTo(to)) {
                    System.err.println("[quest] no se ha podido mover " + from.getName());
                }
            }
        }
        if (current != null && current.equals(oldName + ".dat")) {
            remember(name);
        }
        if (wasLoaded) {
            load(name);
        }
        System.out.println("[quest] renombrada \"" + oldName + "\" -> \"" + name + "\"");
        return null;
    }

    /** Las aventuras guardadas, por nombre. */
    /**
     * Lo que se sabe de una aventura guardada SIN abrirla.
     *
     * <p>Hace falta para poder elegir: con tres partidas guardadas, una lista
     * de nombres no dice cual es la de Commander y cual la de Estandar, que es
     * justo lo que hay que saber para escoger.
     */
    public static final class SaveInfo {
        private final String name;
        private final boolean commander;
        private final int wins;
        private final int losses;
        private final long credits;
        private final int level;
        private final boolean readable;

        SaveInfo(final String name, final boolean commander, final int wins, final int losses,
                 final long credits, final int level, final boolean readable) {
            this.name = name;
            this.commander = commander;
            this.wins = wins;
            this.losses = losses;
            this.credits = credits;
            this.level = level;
            this.readable = readable;
        }

        public String getName() {
            return name;
        }

        /** Si se juega con mazos de comandante. */
        public boolean isCommander() {
            return commander;
        }

        public int getWins() {
            return wins;
        }

        public int getLosses() {
            return losses;
        }

        public long getCredits() {
            return credits;
        }

        public int getLevel() {
            return level;
        }

        /** Si el fichero se ha podido leer. Uno roto sale, pero solo con su nombre. */
        public boolean isReadable() {
            return readable;
        }
    }

    /**
     * Las aventuras guardadas, con sus datos.
     *
     * <p>Cada una se lee del disco con {@code QuestDataIO.loadData}, que NO la
     * instala en el motor: solo devuelve los datos. Son ficheros pequenyos y
     * son tres o cuatro, asi que leerlos para pintar la lista no se nota.
     *
     * <p>Una partida que no se pueda leer <b>sigue saliendo en la lista</b>,
     * con su nombre y marcada como ilegible. Esconderla seria lo peor que se
     * puede hacer: es justamente la que el jugador va a querer borrar.
     */
    public static List<SaveInfo> saveInfos() {
        final List<SaveInfo> out = new ArrayList<>();
        for (final String name : saves()) {
            out.add(infoOf(name));
        }
        return out;
    }

    private static SaveInfo infoOf(final String name) {
        try {
            final forge.gamemodes.quest.data.QuestData data =
                    forge.gamemodes.quest.io.QuestDataIO.loadData(fileOf(name));
            if (data == null) {
                return new SaveInfo(name, false, 0, 0, 0, 0, false);
            }
            final boolean commander = data.deckConstructionRules
                    == forge.gamemodes.quest.data.DeckConstructionRules.Commander;
            int wins = 0;
            int losses = 0;
            int level = 0;
            if (data.getAchievements() != null) {
                wins = data.getAchievements().getWin();
                losses = data.getAchievements().getLost();
                level = data.getAchievements().getLevel();
            }
            final long credits = data.getAssets() == null ? 0 : data.getAssets().getCredits();
            return new SaveInfo(name, commander, wins, losses, credits, level, true);
        } catch (final Exception e) {
            System.err.println("[neo] no se ha podido leer la aventura " + name + ": " + e);
            return new SaveInfo(name, false, 0, 0, 0, 0, false);
        }
    }

    public static List<String> saves() {
        final List<String> out = new ArrayList<>();
        final File dir = new File(ForgeConstants.QUEST_SAVE_DIR);
        final File[] files = dir.listFiles();
        if (files != null) {
            for (final File f : files) {
                if (f.isFile() && f.getName().endsWith(".dat")) {
                    out.add(f.getName().substring(0, f.getName().length() - 4));
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    /** Lee una aventura guardada sin cargarla, para poder listarla con datos. */
    public static QuestData peek(final String name) {
        try {
            return QuestDataIO.loadData(fileOf(name));
        } catch (final IOException | RuntimeException e) {
            return null;
        }
    }

    private static File fileOf(final String name) {
        return new File(ForgeConstants.QUEST_SAVE_DIR, name + ".dat");
    }

    /** Deja anotado cual es la aventura en curso, para reanudarla al abrir. */
    private static void remember(final String name) {
        FModel.getQuestPreferences().setPref(QuestPreferences.QPref.CURRENT_QUEST,
                name.isEmpty() ? "" : name + ".dat");
        FModel.getQuestPreferences().save();
    }

    // ---------------------------------------------------------------
    // Como voy
    // ---------------------------------------------------------------

    public static String name() {
        return isActive() ? FModel.getQuest().getName() : null;
    }

    public static Modalidad modalidad() {
        return Modalidad.of(FModel.getQuest().getDeckConstructionRules());
    }

    public static long credits() {
        return FModel.getQuest().getAssets().getCredits();
    }

    public static int level() {
        return FModel.getQuest().getLevel();
    }

    /** El titulo del nivel ("Level 3 - Mana Adept"...). Lo escribe el motor, en ingles. */
    public static String rank() {
        return FModel.getQuest().getRank();
    }

    /**
     * El mismo titulo, en el idioma del jugador.
     *
     * <p>Los rangos son una lista fija de Forge ({@code QuestController.RANK_TITLES}),
     * 27 frases en ingles que ninguna tabla de Forge traduce. Aqui van en
     * {@code quest.rank.N}; hasta el 20 llevan "Nivel N" delante, igual que alli, y
     * de ahi en adelante son solo la frase. Pasado el ultimo se queda en el ultimo,
     * que es lo que hace {@code getRank}.
     */
    public static String rankLabel() {
        final int level = Math.max(0, level());
        final int last = QuestController.RANK_TITLES.length - 1;
        final int i = Math.min(level, last);
        final String title = forge.neo.NeoText.get("quest.rank." + i);
        if (title.startsWith("quest.rank.")) {
            return rank(); // sin traduccion: lo del motor antes que la clave
        }
        return i <= 20 ? forge.neo.NeoText.get("quest.rankLevel", i, title) : title;
    }

    /**
     * El nombre del mundo para ensenyarlo. El principal se llama "Main world" en
     * Forge; el resto son nombres propios (Zendikar, Jamuraa) y se quedan.
     */
    public static String worldLabel(final QuestWorld world) {
        if (world == null || QuestWorld.MAINWORLDNAME.equals(world.getName())) {
            // Una Quest limitada a unas expansiones no es "Todo Magic": se dice
            // cuales (hasta tres por su nombre; mas, cuantas).
            final java.util.Set<String> sets = chosenSets();
            if (sets != null) {
                final List<String> codes = forge.neo.ascent.AscentPool.sets(sets).sets;
                if (codes.size() > 3) {
                    return forge.neo.NeoText.get("quest.block.many", codes.size());
                }
                final List<String> names = new ArrayList<>();
                for (final String c : codes) {
                    final forge.card.CardEdition ed = FModel.getMagicDb().getEditions().get(c);
                    names.add(ed == null ? c : ed.getName());
                }
                return String.join(", ", names);
            }
            return forge.neo.NeoText.get("questNew.worldMain");
        }
        return world.getName();
    }

    /**
     * Si es el rival SORPRESA: el que no ensenya quien es. Forge lo marca de tres
     * maneras segun el gestor de duelos, y se miran las tres.
     */
    public static boolean isSurprise(final forge.gamemodes.quest.QuestEvent event) {
        if (!(event instanceof QuestEventDuel duel)) {
            return false;
        }
        return !duel.showDifficulty() || duel.getIsRandomMatch()
                || "Random Opponent".equalsIgnoreCase(duel.getTitle());
    }

    /**
     * Cuantos creditos da GANAR este duelo, sin los extras que dependen de como
     * se gane (ganar pronto, por veneno, con mucha vida...): la cuenta de
     * {@code QuestWinLoseController.awardEventCredits}, tal cual, para
     * ensenyarla en la casilla del duelo.
     *
     * <p>Discord, 19-10-2026: <i>"easier AI you'll gain less credit from winning
     * ... if you choose to fight expert AI, if you win you gain even more"</i>.
     * El motor ya lo hace — cada dificultad multiplica la base (x1, x1,5, x2,
     * x3), el sorpresa la dobla, cada victoria anterior suma 0,3 (hasta 300) y
     * las fincas del bazar un 10-20 % —, pero no se veia en ningun sitio, asi
     * que elegir rival no era una decision. Lleva el extra de ganar sin perder
     * ninguna partida, que en un duelo a una partida es siempre.
     *
     * @return los creditos, o -1 si no hay Quest o no se puede calcular
     */
    public static int duelCredits(final QuestEventDuel duel) {
        if (duel == null || !isActive()) {
            return -1;
        }
        try {
            final QuestController q = FModel.getQuest();
            final QuestPreferences prefs = FModel.getQuestPreferences();
            int credits = (int) (prefs.getPrefInt(QuestPreferences.QPref.REWARDS_BASE)
                    * duel.getDifficulty().getMultiplier());
            if (duel.getIsRandomMatch()) {
                credits += credits;
            }
            final int wins = Math.min(q.getAchievements().getWin(),
                    prefs.getPrefInt(QuestPreferences.QPref.REWARDS_WINS_MULTIPLIER_MAX));
            credits += (int) (Double.parseDouble(prefs.getPref(QuestPreferences.QPref.REWARDS_WINS_MULTIPLIER)) * wins);
            credits += prefs.getPrefInt(QuestPreferences.QPref.REWARDS_UNDEFEATED);
            final double estates = switch (q.getAssets().getItemLevel(
                    forge.gamemodes.quest.bazaar.QuestItemType.ESTATES)) {
                case 1 -> .1;
                case 2 -> .15;
                case 3 -> .2;
                default -> 0;
            };
            return credits + (int) (estates * credits);
        } catch (final RuntimeException e) {
            return -1;
        }
    }

    /** El titulo de un rival para ensenyarlo: el sorpresa, traducido. */
    public static String titleOf(final forge.gamemodes.quest.QuestEvent event) {
        if (event == null) {
            return "";
        }
        return isSurprise(event) ? forge.neo.NeoText.get("quest.surpriseTitle")
                : event.getTitle() == null ? "" : event.getTitle();
    }

    /**
     * La descripcion de un rival para ensenyarla. La del sorpresa y la de los
     * mazos de Commander generados las escribe el codigo en ingles ("Generated X
     * commander deck."), asi que se traducen; las de los ficheros de duelo de
     * Forge son texto de ambientacion suyo y se dejan.
     */
    public static String descriptionOf(final forge.gamemodes.quest.QuestEvent event) {
        if (event == null) {
            return "";
        }
        if (isSurprise(event)) {
            return forge.neo.NeoText.get("quest.surpriseDesc");
        }
        if (event instanceof forge.gamemodes.quest.QuestEventCommanderDuel) {
            return forge.neo.NeoText.get("quest.generatedDesc", event.getTitle());
        }
        return event.getDescription() == null ? "" : event.getDescription();
    }

    public static int wins() {
        return FModel.getQuest().getAchievements().getWin();
    }

    public static int losses() {
        return FModel.getQuest().getAchievements().getLost();
    }

    /**
     * Con cuantas vidas empiezas los duelos, con las mejoras del bazar ya
     * sumadas, y la vida baja si se marco al crearla ({@link QuestLowLife}).
     */
    public static int life() {
        return Math.max(1, FModel.getQuest().getAssets().getLife(FModel.getQuest().getMode())
                - QuestLowLife.drop());
    }

    /** Tu coleccion entera. */
    public static ItemPool<PaperCard> collection() {
        return FModel.getQuest().getAssets().getCardPool();
    }

    /** Tus cartas sin las de una expansion retirada: con lo que se monta un mazo solo. */
    private static List<PaperCard> playable() {
        final List<PaperCard> out = new ArrayList<>(collection().toFlatList());
        out.removeIf(NeoQuestRotation.out());
        return out;
    }

    /** Cuantas cartas distintas llevas. */
    public static int collectionSize() {
        return collection() == null ? 0 : collection().countAll();
    }

    /**
     * El mismo mazo pero con 12 cartas. <b>Herramienta de prueba.</b>
     *
     * <p>Sirve para que un duelo termine en un minuto en vez de en veinte: el
     * rival se queda sin biblioteca y pierde. Es la unica forma de recorrer el
     * camino de VICTORIA sin jugar la partida a mano, y ese camino — cobrar,
     * subir de nivel, el sobre de premio, la pantalla del botin — es justo el
     * que importa.
     *
     * <p>Se RECORTA el suyo en vez de fabricar uno de montanyas porque en la
     * aventura de Commander el asiento se registra con
     * {@code RegisteredPlayer.forCommander}, y un mazo sin comandante deja la
     * partida sin arrancar: se queda colgada sin decir nada.
     */
    public static Deck tinyCopyOf(final Deck original) {
        final Deck small = (Deck) original.copyTo("neo-tiny");
        final List<forge.item.PaperCard> keep = small.getMain().toFlatList();
        small.getMain().clear();

        // ⚠️ Las TIERRAS primero, y no las doce primeras cartas del mazo.
        //
        // Recortar por orden dejaba el rig a suerte: si esas doce traian
        // amenazas, el rival montaba mesa y MATABA al humano — que en AUTO_PLAY
        // se queda mirando, con la mesa a cero — antes de quedarse sin
        // biblioteca. Y entonces el camino de victoria, que es justo el que
        // esta prueba existe para recorrer, no se recorria.
        //
        // Medido el 30-08-2026: tres corridas de questcheck sobre el mismo
        // binario dieron verde, ROJO y verde. En la roja el rival llego a ocho
        // permanentes y bajo al humano de 20 a 0 en once turnos; en las verdes
        // le toco un rival que no hizo nada. O sea que dependia de a quien
        // emparejara el azar, no del codigo.
        //
        // Con las tierras delante el rival no puede hacer nada y se queda sin
        // cartas, que es lo que se buscaba. La lista se ordena en vez de
        // filtrarse para que un mazo con menos de doce tierras siga saliendo
        // con doce cartas: encogerlo es lo que hace que el duelo dure un minuto.
        // Y SOLO BASICAS (03-12-2026): una tierra tambien mata. Firestorm, con
        // sus doce tierras, bajo al humano de 20 a 4 sin lanzar un hechizo
        // (las que hacen dano o se vuelven criatura). Doce basicas, sacadas
        // de su mazo si las tiene; si no, Llanuras.
        final List<forge.item.PaperCard> basicas = new ArrayList<>();
        for (final forge.item.PaperCard c : keep) {
            if (c.getRules().getType().isBasicLand() && !basicas.contains(c)) {
                basicas.add(c);
            }
        }
        if (basicas.isEmpty()) {
            final forge.item.PaperCard plains = FModel.getMagicDb().getCommonCards().getCard("Plains");
            if (plains != null) {
                basicas.add(plains);
            }
        }
        for (int i = 0; i < 12 && !basicas.isEmpty(); i++) {
            small.getMain().add(basicas.get(i % basicas.size()));
        }
        // ⚠️ Y SIN COMANDANTE. En una Quest de Commander el rival lo lanzaba
        // desde la zona de mando igual: Jaws o Vivien Reid mataban al humano
        // (que en AUTO_PLAY no hace nada) por dano de comandante antes de
        // quedarse sin biblioteca. questcheck rojo el 02 y el 03-12-2026.
        if (small.has(forge.deck.DeckSection.Commander)) {
            small.get(forge.deck.DeckSection.Commander).clear();
        }
        return small;
    }

    /** Los mazos que has montado en esta aventura. */
    public static List<Deck> decks() {
        final List<Deck> out = new ArrayList<>();
        FModel.getQuest().getMyDecks().forEach(out::add);
        return out;
    }

    /** El mazo con el que juegas los duelos, o null si no has elegido. */
    public static Deck currentDeck() {
        final String name = FModel.getQuest().getCurrentDeck();
        if (name == null) {
            return null;
        }
        return FModel.getQuest().getMyDecks().get(name);
    }

    public static void setCurrentDeck(final String deckName) {
        FModel.getQuest().setCurrentDeck(deckName);
        save();
    }

    /**
     * Una copia de un mazo de la aventura, con otro nombre libre ("Nombre (2)",
     * "(3)"...), y el original sin tocar. Tal cual: cada impresion, cada foil,
     * el banquillo y el comandante. No cuesta cartas: en la aventura un mazo es
     * una lista sobre tu coleccion.
     *
     * <p>Discord, 16-10-2026: con varios mazos no habia forma de partir de uno
     * para probar otra cosa sin perderlo.
     *
     * @return el nombre de la copia, o null si no se ha podido
     */
    public static String duplicateDeck(final String deckName) {
        final Deck original = deckName == null ? null : FModel.getQuest().getMyDecks().get(deckName);
        if (original == null) {
            return null;
        }
        final String base = deckName.replaceAll(" \\(\\d+\\)$", "");
        int n = 2;
        while (FModel.getQuest().getMyDecks().get(base + " (" + n + ")") != null) {
            n++;
        }
        final String name = base + " (" + n + ")";
        FModel.getQuest().getMyDecks().add(forge.neo.stats.DeckIdentity.forget(new Deck(original, name)));
        save();
        return FModel.getQuest().getMyDecks().get(name) != null ? name : null;
    }

    /**
     * Borra un mazo de la aventura. Devuelve true si de verdad se ha ido.
     *
     * <p>Las cartas <b>no</b> se pierden: en la aventura el mazo es una lista
     * sobre tu coleccion, y la coleccion es lo que se gana y se compra. Borrar
     * un mazo solo deshace el montaje.
     *
     * <p>Si era el mazo con el que juegas, se pasa a otro que quede. Quedarse
     * apuntando a uno que ya no existe deja el cuartel diciendo "sin mazo" y
     * los duelos sin arrancar, que es un callejon sin salida a un click de
     * distancia.
     */
    public static boolean deleteDeck(final String deckName) {
        if (deckName == null || FModel.getQuest().getMyDecks().get(deckName) == null) {
            return false;
        }
        FModel.getQuest().getMyDecks().delete(deckName);
        if (deckName.equals(FModel.getQuest().getCurrentDeck())) {
            final List<Deck> left = decks();
            FModel.getQuest().setCurrentDeck(left.isEmpty() ? null : left.get(0).getName());
        }
        save();
        return FModel.getQuest().getMyDecks().get(deckName) == null;
    }

    /**
     * Los mazos con los que se puede empezar la aventura.
     *
     * <p>Son los preconstruidos que trae Forge: 173 de Commander y 505 del
     * resto. Estan pensados justo para esto — son mazos completos, tematicos y
     * de potencia baja, o sea con sitio para mejorar.
     */
    public static List<Deck> starterDecks(final Modalidad modalidad) {
        final List<Deck> out = new ArrayList<>();
        if (modalidad == Modalidad.COMMANDER) {
            FModel.getDecks().getCommanderPrecons().forEach(out::add);
        } else {
            try {
                for (final forge.item.PreconDeck precon : QuestController.getPrecons()) {
                    if (precon.getDeck() != null) {
                        out.add(precon.getDeck());
                    }
                }
            } catch (final RuntimeException e) {
                System.err.println("[neo] no se han podido leer los preconstruidos: " + e);
            }
        }
        return out;
    }

    /**
     * Un mazo de Commander deliberadamente flojo: <b>bracket 1</b>.
     *
     * <p>Se pidio poder empezar con algo "muy malo" para ir mejorandolo. El
     * bracket es la escala de potencia oficial de Commander y el motor la
     * calcula ({@code CommanderBracketCalculator}), asi que se le pide un mazo
     * de bracket 1 y punto: nosotros no decidimos que carta es fuerte.
     *
     * @return el mazo, o null si el motor no ha podido generarlo
     */
    public static Deck bracketOneDeck() {
        final List<PaperCard> commanders = new ArrayList<>();
        for (final PaperCard pc : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (pc.getRules() != null
                    && forge.deck.DeckFormat.Commander.isLegalCommander(pc.getRules())) {
                commanders.add(pc);
            }
        }
        if (commanders.isEmpty()) {
            return null;
        }
        Collections.shuffle(commanders);
        try {
            final Deck deck = forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                    commanders.get(0), forge.deck.DeckFormat.Commander, false, false, 1);
            // Sin Gleemox, que el generador mete a veces: ver GeneratedDecks.
            forge.neo.deck.GeneratedDecks.fixCopyLimits(deck, forge.deck.DeckFormat.Commander);
            return deck;
        } catch (final RuntimeException e) {
            System.err.println("[neo] no se ha podido generar un mazo de bracket 1: " + e);
            return null;
        }
    }

    /**
     * Monta un mazo jugable con las cartas que tienes, y lo deja elegido.
     *
     * <p>Sin esto la aventura no arranca: empiezas con 300 cartas sueltas y
     * ningun mazo, y sin mazo no hay duelo. Es ademas lo que quiere el 90% de
     * las veces quien acaba de abrir tres sobres — montarlo a mano es una
     * opcion, no una obligacion.
     *
     * <p>Lo monta el motor con TU coleccion, no con todas las cartas de Forge:
     * {@code SealedDeckBuilder} para Estandar (elige dos colores del mejor
     * tercio del pool) y {@code CardThemedCommanderDeckBuilder} para Commander.
     * Nosotros solo elegimos el comandante, y eso tambien lo decide el motor:
     * {@code DeckFormat.Commander.isLegalCommander}.
     *
     * @return el mazo, o null si el pool no da para uno legal
     */
    public static Deck buildStarterDeck(final String deckName) {
        return buildStarterDeck(deckName, null);
    }

    /**
     * Igual, con el comandante elegido (Android: "Montar uno con lo que tengo"
     * pregunta cual; itch.io, 23-10-2026). {@code null} = uno al azar de
     * {@link #commanderCandidates()}: antes era siempre el PRIMERO de la
     * coleccion, y con la misma coleccion salia siempre el mismo (Smaug).
     *
     * <p><b>Una carta por nombre.</b> El montador de Forge va en singleton,
     * pero cuenta cada IMPRESION como una carta distinta: con cuatro Sol Ring
     * de cuatro expansiones metia los cuatro. Asi que el pool entra con una
     * impresion por nombre, y a la salida se recorta igual por si acaso (al
     * maximo de copias del formato: 1 en Commander, 4 en la Quest normal). Lo
     * que falte para el minimo se completa con basicas de sus colores, que en
     * la Quest no hace falta tener ({@link #missingCards}).
     */
    public static Deck buildStarterDeck(final String deckName, final PaperCard chosen) {
        final List<PaperCard> pool = playable();
        if (pool.isEmpty()) {
            return null;
        }
        Deck deck;
        final forge.deck.DeckFormat format;
        if (modalidad() == Modalidad.COMMANDER) {
            format = forge.deck.DeckFormat.Commander;
            final PaperCard commander = chosen != null ? chosen : pickCommander(pool);
            if (commander == null) {
                return null;
            }
            final List<PaperCard> rest = new ArrayList<>();
            final java.util.Set<String> seen = new java.util.HashSet<>();
            seen.add(commander.getName());
            for (final PaperCard pc : pool) {
                if (pc.isVeryBasicLand() || seen.add(pc.getName())) {
                    if (!pc.getName().equals(commander.getName())) {
                        rest.add(pc);
                    }
                }
            }
            final forge.deck.generation.DeckGeneratorBase gen =
                    new forge.gamemodes.limited.CardThemedCommanderDeckBuilder(
                            commander, null, rest, false, forge.deck.DeckFormat.Commander);
            gen.setSingleton(true);
            final forge.deck.CardPool cards = gen.getDeck(
                    forge.deck.DeckFormat.Commander.getMainRange().getMaximum(), false);
            deck = new Deck(deckName);
            deck.getMain().addAll(cards);
            deck.getOrCreate(forge.deck.DeckSection.Commander).add(commander);
        } else {
            format = forge.game.GameType.Quest.getDeckFormat();
            deck = (Deck) new forge.gamemodes.limited.SealedDeckBuilder(pool)
                    .buildDeck().copyTo(deckName);
        }
        // El montador de sellado deja las sobras en el banquillo, y en la
        // aventura eso solo sirve para pasarse del limite de copias sin que se
        // vea. Ver dropSideboards(): las cartas siguen en tu coleccion.
        final forge.deck.CardPool side = deck.get(forge.deck.DeckSection.Sideboard);
        if (side != null) {
            side.clear();
        }
        trimCopies(deck.getMain(), format);
        fillWithBasics(deck, format.getMainRange().getMinimum());
        FModel.getQuest().getMyDecks().add(deck);
        setCurrentDeck(deckName);
        return deck;
    }

    /** Los comandantes legales de tu coleccion, uno por nombre y por orden alfabetico. */
    public static List<PaperCard> commanderCandidates() {
        final java.util.Map<String, PaperCard> out = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (!isActive()) {
            return new ArrayList<>();
        }
        for (final PaperCard pc : playable()) {
            if (pc != null && pc.getRules() != null
                    && forge.deck.DeckFormat.Commander.isLegalCommander(pc.getRules())) {
                out.putIfAbsent(forge.neo.card.CardText.nameOf(pc), pc);
            }
        }
        return new ArrayList<>(out.values());
    }

    /** Cada nombre al maximo de copias del formato (las basicas, sin tope). */
    private static void trimCopies(final forge.deck.CardPool main, final forge.deck.DeckFormat format) {
        final java.util.Map<String, Integer> kept = new java.util.HashMap<>();
        final List<java.util.Map.Entry<PaperCard, Integer>> entries = new ArrayList<>();
        for (final java.util.Map.Entry<PaperCard, Integer> e : main) {
            entries.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), e.getValue()));
        }
        for (final java.util.Map.Entry<PaperCard, Integer> e : entries) {
            final PaperCard pc = e.getKey();
            final int max = format.getMaxCardCopies(pc);
            if (pc.isVeryBasicLand() || max <= 0 || max == Integer.MAX_VALUE) {
                continue;
            }
            final int already = kept.getOrDefault(pc.getName(), 0);
            final int keep = Math.max(0, Math.min(e.getValue(), max - already));
            if (keep < e.getValue()) {
                main.remove(pc, e.getValue() - keep);
            }
            kept.put(pc.getName(), already + keep);
        }
    }

    /**
     * Hasta el minimo del formato con basicas de los colores del mazo (los del
     * comandante si lo hay), repartidas a partes iguales.
     */
    private static void fillWithBasics(final Deck deck, final int minimum) {
        int missing = minimum - deck.getMain().countAll();
        if (missing <= 0) {
            return;
        }
        final forge.deck.CardPool cmd = deck.get(forge.deck.DeckSection.Commander);
        final forge.card.ColorSet colors = cmd != null && !cmd.isEmpty()
                ? forge.card.ColorSet.fromMask(cmd.toFlatList().stream()
                        .mapToInt(c -> c.getRules().getColorIdentity().getColor()).reduce(0, (a, b) -> a | b))
                : forge.card.ColorSet.fromMask(deck.getMain().toFlatList().stream()
                        .filter(c -> !c.getRules().getType().isLand())
                        .mapToInt(c -> c.getRules().getColor().getColor()).reduce(0, (a, b) -> a | b));
        final List<String> names = new ArrayList<>();
        final String[] basics = {"Plains", "Island", "Swamp", "Mountain", "Forest"};
        final byte[] masks = {forge.card.MagicColor.WHITE, forge.card.MagicColor.BLUE,
                forge.card.MagicColor.BLACK, forge.card.MagicColor.RED, forge.card.MagicColor.GREEN};
        for (int i = 0; i < basics.length; i++) {
            if (colors.hasAnyColor(masks[i])) {
                names.add(basics[i]);
            }
        }
        if (names.isEmpty()) {
            names.add("Wastes");
        }
        for (int i = 0; missing > 0; i++, missing--) {
            final PaperCard land = FModel.getMagicDb().getCommonCards().getCard(names.get(i % names.size()));
            if (land == null) {
                return;
            }
            deck.getMain().add(land);
        }
    }

    /** Un candidato a comandante al azar. Legal lo decide el motor. */
    private static PaperCard pickCommander(final List<PaperCard> pool) {
        final List<PaperCard> legal = new ArrayList<>();
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (final PaperCard pc : pool) {
            if (pc.getRules() != null && seen.add(pc.getName())
                    && forge.deck.DeckFormat.Commander.isLegalCommander(pc.getRules())) {
                legal.add(pc);
            }
        }
        return legal.isEmpty() ? null : legal.get(forge.util.MyRandom.getRandom().nextInt(legal.size()));
    }

    /**
     * Que le pasa a este mazo para no poder jugarlo, o null si esta bien.
     *
     * <p>Lo contesta el motor con las reglas de ESTA aventura (las de Quest, y
     * ademas las de Commander si la modalidad lo es). Aqui no se comprueba
     * nada a mano.
     */
    /**
     * <b>Si esta carta esta prohibida en los mazos de ESTA Quest</b> (Discord,
     * 02-12-2026: un draft de Unlimited le dejo elegir Ancestral Recall de
     * premio, y luego no podia meterlo en el mazo).
     *
     * <p>Mira lo mismo que {@code QuestUtil.getDeckConformanceProblemsBeforeGame}
     * mira de cada carta: en una Quest de Commander, la lista de Commander (la
     * tuya, si la has editado: {@code forge.neo.deck.BanList}); y con las reglas
     * del mundo activas, las prohibidas del formato de la Quest. Solo
     * <b>prohibidas</b>: lo de expansiones permitidas no, que un draft de una
     * expansion vieja se quedaria sin premio.
     */
    public static boolean bannedHere(final PaperCard pc) {
        final QuestController q = FModel.getQuest();
        if (pc == null || q == null || q.getAssets() == null) {
            return false;
        }
        try {
            if (q.getDeckConstructionRules() == DeckConstructionRules.Commander
                    && !forge.deck.DeckFormat.Commander.isLegalCard(pc)) {
                return true;
            }
            if (FModel.getQuestPreferences().getPrefInt(QuestPreferences.QPref.WORLD_RULES_CONFORMANCE) == 1
                    && q.getFormat() != null
                    && q.getFormat().getBannedCardNames().contains(pc.getName())) {
                return true;
            }
        } catch (final RuntimeException e) {
            System.out.println("[quest] no se sabe si " + pc.getName() + " esta prohibida: " + e);
        }
        return false;
    }

    /**
     * Las cartas de un premio a elegir, sin las prohibidas en esta Quest
     * ({@link #bannedHere}). Si lo estuvieran todas, la lista tal cual: un premio
     * vacio seria peor que uno que no se puede jugar.
     */
    public static List<PaperCard> withoutBanned(final List<PaperCard> choices) {
        if (choices == null || choices.isEmpty()) {
            return choices;
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard pc : choices) {
            if (!bannedHere(pc)) {
                out.add(pc);
            }
        }
        return out.isEmpty() ? choices : out;
    }

    public static String problemWith(final Deck deck) {
        if (deck == null) {
            return forge.neo.NeoText.get("quest.noDeck");
        }
        // Traducido, como en el editor: el motor compone estas frases a mano y
        // sin Localizer, asi que llegan en ingles en los once idiomas. Aqui se
        // leen en el cuartel general, que es donde te enteras de que no puedes
        // jugar. Lo que DeckProblem no reconoce pasa tal cual.
        final String rules = forge.neo.deck.DeckProblem.translate(
                forge.gamemodes.quest.QuestUtil.getDeckConformanceProblemsBeforeGame(deck));
        if (rules != null) {
            return rules;
        }
        // Las de una expansion que has retirado tu (30-12-2026).
        final PaperCard out = NeoQuestRotation.firstOut(deck);
        if (out != null) {
            return forge.neo.NeoText.get("rotation.card",
                    forge.util.CardTranslation.getTranslatedName(out.getName()));
        }
        // Y las cartas que no tienes: un mazo de la Quest puede llevarlas (la
        // lista de deseos, Discord 15-10-2026), pero no jugarse hasta tenerlas.
        // Como se mira aqui, en cada pantalla y cada vez, el mazo vale SOLO en
        // cuanto las consigues: no hay nada que apuntar ni que refrescar.
        return missingText(missingCards(deck));
    }

    /**
     * Las cartas del mazo que NO tienes, de una en una: la carta (la del mazo)
     * y cuantas copias faltan. Se cuenta por NOMBRE, como el constructor
     * ({@code QuestDeckContext}): el Sol Ring de otra edicion vale. Cuentan el
     * principal, la zona de mando y el BANQUILLO: el motor lo carga, y de ahi
     * salen el companero y lo que busca un Wish. Las basicas normales no: el motor las da por gratis y no las quita de un
     * mazo al venderlas ({@code QuestUtilCards.removeCard}), asi que un mazo de
     * hoy no puede quedarse bloqueado por ellas.
     */
    /**
     * Lo que te falta en tus mazos, por nombre (en minusculas) y cuantas copias
     * como mucho: las copias se comparten entre mazos, asi que vale el que mas
     * pide. Lo usa la tienda (Discord, 15-10-2026: "ping the user whenever a
     * card that is not owned, but it is inside one of the decks, is available
     * in the shop") para marcar esas sueltas y ponerlas las primeras.
     */
    public static java.util.Map<String, Integer> wantedByName() {
        final java.util.Map<String, Integer> out = new java.util.HashMap<>();
        if (!isActive()) {
            return out;
        }
        // Solo lo que vale con CUALQUIER arte: si lo que falta es un arte
        // deseado, comprar otro no lo arregla (eso es wantedArts).
        final java.util.Map<String, Integer> byName = new java.util.HashMap<>();
        if (collection() != null) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : collection()) {
                if (e.getKey() != null) {
                    byName.merge(e.getKey().getName().toLowerCase(java.util.Locale.ROOT), e.getValue(), Integer::sum);
                }
            }
        }
        final java.util.function.ToIntFunction<PaperCard> exact = exactCounts();
        for (final Deck d : decks()) {
            for (final PaperCard c : missingCards(d).keySet()) {
                final String k = c.getName().toLowerCase(java.util.Locale.ROOT);
                final int general = forge.neo.deck.ArtWishes.missing(d, c.getName(),
                        byName.getOrDefault(k, 0), exact)[0];
                if (general > 0) {
                    out.merge(k, general, Math::max);
                }
            }
        }
        return out;
    }

    /**
     * Como {@link #wantedByName}, pero con <b>que mazos</b> la echan de menos
     * (nombre en minusculas -> nombres de mazo, en el orden de la lista). Lo usa
     * la apertura de sobres (Discord, 21-10-2026: <i>"a booster pack can tell
     * you if it give a card missing from one of your decks"</i>). Se mira ANTES
     * de comprar: despues la carta ya esta en la coleccion y no falta en ninguno.
     */
    public static java.util.Map<String, List<String>> wantedDecksByName() {
        final java.util.Map<String, List<String>> out = new java.util.HashMap<>();
        if (!isActive()) {
            return out;
        }
        final java.util.Map<String, Integer> byName = new java.util.HashMap<>();
        if (collection() != null) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : collection()) {
                if (e.getKey() != null) {
                    byName.merge(e.getKey().getName().toLowerCase(java.util.Locale.ROOT), e.getValue(), Integer::sum);
                }
            }
        }
        final java.util.function.ToIntFunction<PaperCard> exact = exactCounts();
        for (final Deck d : decks()) {
            for (final PaperCard c : missingCards(d).keySet()) {
                final String k = c.getName().toLowerCase(java.util.Locale.ROOT);
                if (forge.neo.deck.ArtWishes.missing(d, c.getName(), byName.getOrDefault(k, 0), exact)[0] > 0) {
                    out.computeIfAbsent(k, x -> new ArrayList<>()).add(d.getName());
                }
            }
        }
        return out;
    }

    public static java.util.LinkedHashMap<PaperCard, Integer> missingCards(final Deck deck) {
        final java.util.LinkedHashMap<PaperCard, Integer> out = new java.util.LinkedHashMap<>();
        if (deck == null || !isActive() || collection() == null) {
            return out;
        }
        final java.util.Map<String, Integer> owned = new java.util.HashMap<>();
        for (final java.util.Map.Entry<PaperCard, Integer> e : collection()) {
            if (e.getKey() != null) {
                owned.merge(e.getKey().getName().toLowerCase(java.util.Locale.ROOT), e.getValue(), Integer::sum);
            }
        }
        final java.util.Map<String, Integer> need = new java.util.LinkedHashMap<>();
        final java.util.Map<String, PaperCard> shown = new java.util.HashMap<>();
        for (final forge.deck.DeckSection section : new forge.deck.DeckSection[] {
                forge.deck.DeckSection.Commander, forge.deck.DeckSection.Main,
                forge.deck.DeckSection.Sideboard}) {
            final forge.deck.CardPool pool = deck.get(section);
            if (pool == null) {
                continue;
            }
            for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
                final PaperCard c = e.getKey();
                if (c == null || (c.isVeryBasicLand() && !c.isFoil())) {
                    continue;
                }
                final String k = c.getName().toLowerCase(java.util.Locale.ROOT);
                need.merge(k, e.getValue(), Integer::sum);
                shown.putIfAbsent(k, c);
            }
        }
        final java.util.function.ToIntFunction<PaperCard> exact = exactCounts();
        for (final java.util.Map.Entry<String, Integer> e : need.entrySet()) {
            // Las de arte deseado necesitan su impresion (ArtWishes).
            final int[] m = forge.neo.deck.ArtWishes.missing(deck, shown.get(e.getKey()).getName(),
                    owned.getOrDefault(e.getKey(), 0), exact);
            final int miss = m[0] + m[1];
            if (miss > 0) {
                out.put(shown.get(e.getKey()), miss);
            }
        }
        return out;
    }

    /** Cuantas tienes de cada impresion exacta de tu coleccion. */
    private static java.util.function.ToIntFunction<PaperCard> exactCounts() {
        final java.util.Map<String, Integer> exact = new java.util.HashMap<>();
        if (collection() != null) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : collection()) {
                if (e.getKey() != null) {
                    exact.merge(forge.neo.deck.ArtWishes.printKey(e.getKey()), e.getValue(), Integer::sum);
                }
            }
        }
        return c -> exact.getOrDefault(forge.neo.deck.ArtWishes.printKey(c), 0);
    }

    /**
     * Los ARTES deseados que te faltan en tus mazos ({@code ArtWishes.printKey}):
     * esas impresiones, y solo esas, desbloquean sus copias. La tienda las marca
     * igual que lo que te falta por carta.
     */
    public static java.util.Set<String> wantedArts() {
        final java.util.Set<String> out = new java.util.HashSet<>();
        if (!isActive()) {
            return out;
        }
        final java.util.function.ToIntFunction<PaperCard> exact = exactCounts();
        for (final Deck d : decks()) {
            for (final forge.deck.DeckSection section : new forge.deck.DeckSection[] {
                    forge.deck.DeckSection.Commander, forge.deck.DeckSection.Main,
                    forge.deck.DeckSection.Sideboard}) {
                final forge.deck.CardPool pool = d.get(section);
                if (pool == null) {
                    continue;
                }
                for (final java.util.Map.Entry<PaperCard, Integer> e : pool) {
                    if (forge.neo.deck.ArtWishes.isWished(d, e.getKey())
                            && exact.applyAsInt(e.getKey()) < e.getValue()) {
                        out.add(forge.neo.deck.ArtWishes.printKey(e.getKey()));
                    }
                }
            }
        }
        return out;
    }

    /** "Te faltan N cartas: A, B, C..." o null si no falta ninguna. */
    private static String missingText(final java.util.Map<PaperCard, Integer> missing) {
        if (missing.isEmpty()) {
            return null;
        }
        int total = 0;
        for (final int n : missing.values()) {
            total += n;
        }
        final StringBuilder names = new StringBuilder();
        int i = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : missing.entrySet()) {
            if (i == 4) {
                names.append(", \u2026");
                break;
            }
            if (i > 0) {
                names.append(", ");
            }
            names.append(forge.neo.card.CardText.nameOf(e.getKey()));
            if (e.getValue() > 1) {
                names.append(" \u00d7").append(e.getValue());
            }
            i++;
        }
        return total == 1
                ? forge.neo.NeoText.get("quest.missing.one", names.toString())
                : forge.neo.NeoText.get("quest.missing.many", total, names.toString());
    }

    // ---------------------------------------------------------------
    // Los duelos
    // ---------------------------------------------------------------

    /**
     * Contra que clase de rival estas jugando ahora.
     *
     * <p><b>Esto es lo que hace que la aventura sea una aventura.</b> El motor
     * escala los rivales con tus VICTORIAS, no con el reloj. En Commander los
     * mazos de cada nivel los monta {@link NeoCommanderDuels} (el reparto de
     * Forge, 30% / 60% / entero de la version experta, nunca llegaba a usar esa
     * version). En Estandar el motor elige los duelos de la carpeta por
     * dificultad.
     *
     * <p>Los umbrales son del motor ({@code DifficultyPrefs.WINS_*AI}) y
     * dependen de la dificultad que elegiste. Aqui solo se LEEN, para poder
     * ensenyar por donde vas.
     */
    public static QuestEventDifficulty tier() {
        final int wins = wins();
        final int idx = FModel.getQuest().getAchievements().getDifficulty();
        final QuestPreferences prefs = FModel.getQuestPreferences();
        if (wins >= prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_EXPERTAI, idx)) {
            return QuestEventDifficulty.EXPERT;
        }
        if (wins >= prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_HARDAI, idx)) {
            return QuestEventDifficulty.HARD;
        }
        if (wins >= prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_MEDIUMAI, idx)) {
            return QuestEventDifficulty.MEDIUM;
        }
        return QuestEventDifficulty.EASY;
    }

    /** Cuantas victorias faltan para que los rivales suban de nivel. 0 si ya estas arriba. */
    public static int winsToNextTier() {
        final int wins = wins();
        final int idx = FModel.getQuest().getAchievements().getDifficulty();
        final QuestPreferences prefs = FModel.getQuestPreferences();
        for (final QuestPreferences.DifficultyPrefs step : new QuestPreferences.DifficultyPrefs[] {
                QuestPreferences.DifficultyPrefs.WINS_MEDIUMAI,
                QuestPreferences.DifficultyPrefs.WINS_HARDAI,
                QuestPreferences.DifficultyPrefs.WINS_EXPERTAI}) {
            final int need = prefs.getPrefInt(step, idx);
            if (wins < need) {
                return need - wins;
            }
        }
        return 0;
    }

    /**
     * Con cuantas victorias empezo el escalon actual.
     *
     * <p>Solo sirve para pintar la barra de progreso: sin esto, la barra
     * contaria desde cero y en el escalon dos ya saldria casi llena sin haber
     * ganado nada nuevo.
     */
    public static int tierStartedAt() {
        final int idx = FModel.getQuest().getAchievements().getDifficulty();
        final QuestPreferences prefs = FModel.getQuestPreferences();
        switch (tier()) {
            case EXPERT: return prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_EXPERTAI, idx);
            case HARD: return prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_HARDAI, idx);
            case MEDIUM: return prefs.getPrefInt(QuestPreferences.DifficultyPrefs.WINS_MEDIUMAI, idx);
            default: return 0;
        }
    }

    /** El nivel de rival en castellano, para la pantalla. */
    public static String tierLabel() {
        switch (tier()) {
            case MEDIUM: return forge.neo.NeoText.get("quest.tier.medium");
            case HARD: return forge.neo.NeoText.get("quest.tier.hard");
            case EXPERT: return forge.neo.NeoText.get("quest.tier.expert");
            default: return forge.neo.NeoText.get("quest.tier.easy");
        }
    }

    /**
     * Los duelos que tienes disponibles ahora mismo.
     *
     * <p>Los genera el motor segun tu nivel y tu racha, y cada uno trae su
     * dificultad, su mazo y su recompensa. Se renuevan al ganar.
     */
    public static List<QuestEventDuel> duels() {
        final QuestController q = FModel.getQuest();
        if (q == null || q.getDuelsManager() == null) {
            return new ArrayList<>();
        }
        // OJO: getAllDuels() son TODOS los duelos posibles — cientos. Los que
        // te tocan hoy los elige generateDuels() a partir de tus victorias, y
        // son cuatro.
        final int stamp = wins() * 1000 + losses();
        if (currentDuels == null || duelsStamp != stamp) {
            currentDuels = generateDuels(q);
            duelsStamp = stamp;
        }
        return currentDuels == null ? new ArrayList<>() : new ArrayList<>(currentDuels);
    }

    /**
     * Los duelos nuevos. En una Quest de Commander los monta
     * {@link NeoCommanderDuels} y no el motor: el de Forge da mazos al azar en
     * todos los niveles (ver alli por que).
     */
    public static List<QuestEventDuel> generateDuels(final QuestController q) {
        if (q.getDuelsManager() instanceof forge.gamemodes.quest.QuestEventCommanderDuelManager cmd) {
            // Rivales clasicos, marcado al crear la Quest: los de Forge tal cual.
            return QuestClassicRivals.isOn() ? cmd.generateDuels() : NeoCommanderDuels.generate(cmd);
        }
        final List<QuestEventDuel> out = q.getDuelsManager().generateDuels();
        // EL SORPRESA PAGA EL DOBLE, como dice (Discord, 04-11-2026: "does the
        // random opponent just not pay out the double credits like it says?").
        // QuestWinLoseController lo dobla si getIsRandomMatch(), pero en la
        // Quest normal lo crea QuestEventDuel.getRandomOpponent, que nunca pone
        // la marca (solo la de Commander lo hace). Tambien en el Forge de
        // siempre. Se reconoce como lo ensenya la pantalla: sin dificultad.
        if (out != null) {
            for (final QuestEventDuel d : out) {
                if (d != null && !d.showDifficulty() && !d.getIsRandomMatch()) {
                    d.setIsRandomMatch(true);
                }
            }
        }
        return out;
    }

    /**
     * Los duelos de hoy, y con que marcador se generaron.
     *
     * <p>Se guardan porque la pantalla se repinta muchas veces y volver a
     * generarlos en cada repintado te cambiaria las opciones delante de las
     * narices. Se renuevan cuando cambia el marcador, o sea despues de cada
     * duelo, que es exactamente cuando toca.
     */
    private static List<QuestEventDuel> currentDuels;
    private static int duelsStamp = -1;

    /** Olvida los duelos de hoy. Al cambiar de aventura son otros. */
    public static void forgetDuels() {
        currentDuels = null;
        duelsStamp = -1;
    }

    // ===============================================================
    // Los desafios
    // ===============================================================

    /**
     * Los desafios que tienes abiertos ahora mismo.
     *
     * <p>Un desafio no es un duelo mas: es una <b>situacion preparada</b>. El
     * fichero trae el mazo del rival, cuanta vida tiene (a menudo mucha mas),
     * las cartas con las que uno u otro <b>empieza en la mesa</b>, y una
     * recompensa fija. Forge trae 37 en {@code res/quest/challenges} y no se
     * habian abierto nunca.
     *
     * <p>Se desbloquean con victorias, y de eso se encarga el motor entero:
     * {@code regenerateChallenges()} mira cuantas llevas, cuantos desafios has
     * jugado ya y cuales piden mas victorias de las que tienes, y deja como
     * mucho <b>cinco</b> abiertos. Cada cuantas victorias llega uno nuevo lo
     * dice {@code getTurnsToUnlockChallenge()}, que ademas <b>baja con el
     * bazar</b> (el mapa lo acorta un turno, el zepelin dos).
     *
     * <p>Y un detalle que cambia como se presentan: los que <b>no</b> son
     * repetibles se juegan UNA vez en toda la aventura. Eso hay que decirlo
     * antes, no despues.
     */
    public static List<QuestEventChallenge> challenges() {
        final QuestController q = FModel.getQuest();
        if (q == null) {
            return new ArrayList<>();
        }
        final int stamp = wins() * 1000 + losses();
        if (currentChallenges == null || challengeStamp != stamp) {
            try {
                // Las dos llamadas hacen falta, y en este orden: la primera
                // decide CUALES estan abiertos hoy y lo apunta en la partida
                // guardada; la segunda los saca de ahi. Pedir la lista sin
                // regenerar devuelve la de la sesion anterior.
                q.regenerateChallenges();
                final List<QuestEventChallenge> out = new ArrayList<>();
                for (final String id : q.getAchievements().getCurrentChallenges()) {
                    final QuestEventChallenge c = q.getChallenges().get(id);
                    if (c != null) {
                        out.add(c);
                    }
                }
                currentChallenges = out;
            } catch (final RuntimeException e) {
                System.err.println("[aventura] no se han podido leer los desafios: " + e);
                currentChallenges = new ArrayList<>();
            }
            challengeStamp = stamp;
        }
        return new ArrayList<>(currentChallenges);
    }

    private static List<QuestEventChallenge> currentChallenges;
    private static int challengeStamp = -1;

    /** Cada cuantas victorias se abre un desafio nuevo. */
    public static int winsPerChallenge() {
        final QuestController q = FModel.getQuest();
        return q == null ? 0 : q.getTurnsToUnlockChallenge();
    }

    /** Cuantos desafios llevas jugados. */
    public static int challengesPlayed() {
        final QuestController q = FModel.getQuest();
        return q == null ? 0 : q.getAchievements().getChallengesPlayed();
    }

    /**
     * Cuantas victorias faltan para el siguiente desafio.
     *
     * <p>Es la misma cuenta que hace {@code regenerateChallenges}, al reves:
     * uno cada {@code winsPerChallenge()} victorias, menos los que ya has
     * jugado. Sin esto la pantalla solo puede decir "no hay ninguno", que no
     * explica nada.
     */
    public static int winsToNextChallenge() {
        final int every = winsPerChallenge();
        if (every <= 0) {
            return 0;
        }
        final int earned = wins() / every - challengesPlayed();
        if (earned > 0) {
            return 0;
        }
        final int needed = (challengesPlayed() + 1) * every;
        return Math.max(0, needed - wins());
    }

    /** Olvida los desafios de hoy. */
    public static void forgetChallenges() {
        currentChallenges = null;
        challengeStamp = -1;
    }
}
