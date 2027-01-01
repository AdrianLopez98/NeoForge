package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Pantalla de inicio: elegir mazo y empezar a jugar.
 *
 * <p>Copia la idea de Arena: <b>el mazo se elige mirando, no leyendo</b>. Cada
 * mazo se presenta con la carta de su comandante a buen tamano, que es como
 * todo el mundo lo recuerda ("el de Sephiroth"), en vez de con una lista de
 * nombres. El resto de ajustes son una sola fila abajo, porque se tocan una vez
 * y ya.
 *
 * <p>Lo que se elige aqui se guarda en {@link NeoSettings}, asi que la proxima
 * vez la pantalla se abre tal y como la dejaste y solo hay que dar a JUGAR.
 */
public class HomeScreen extends javafx.scene.layout.StackPane {

    /** Perfiles de IA que trae Forge en {@code forge-gui/res/ai/}. */
    /**
     * Las formas de jugar de Forge y "Al azar" (de un pozo que se elige en
     * Personalizar -> Rivales). Cada rival puede llevar ademas la suya: ver
     * {@link forge.neo.look.RivalSetup}.
     */
    private static final String[] AI_PROFILES = {"Cautious", "Default", "Reckless", "Experimental",
            forge.neo.look.RivalSetup.RANDOM};

    /**
     * Las filas del selector de IA: la de siempre ({@link #AI_PROFILES}) y,
     * debajo, los perfiles que haya traido el jugador
     * ({@link forge.neo.look.AiProfiles}), de cinco en cinco. En otra fila
     * para que la de siempre no cambie, y en tantas como hagan falta para que
     * ninguno se quede fuera (principio 5).
     */
    static List<List<String>> aiRows(final List<String> first) {
        final List<List<String>> rows = new ArrayList<>();
        rows.add(first);
        final List<String> custom = forge.neo.look.AiProfiles.custom();
        for (int i = 0; i < custom.size(); i += 5) {
            rows.add(custom.subList(i, Math.min(custom.size(), i + 5)));
        }
        return rows;
    }

    /** Que hacer al pulsar JUGAR. */
    public interface StartHandler {
        /**
         * @param opponentDecks un mazo por rival; un hueco a null significa
         *                      "el que sea", y lo elige la propia pantalla
         * @param teams         el equipo de cada asiento, el tuyo primero, o
         *                      null si es todos contra todos (ver NeoTeams)
         */
        void start(Deck deck, int opponents, String aiProfile, boolean watch,
                   List<Deck> opponentDecks, int[] teams);
    }

    /**
     * Abrir el deck builder.
     *
     * <p>{@code deck} viene a null cuando se quiere empezar uno de cero. Es la
     * misma pantalla en los dos casos: montar y retocar son lo mismo.
     */
    public interface EditHandler {
        /**
         * @param where donde se guarda: el formato, o la coleccion en la que
         *              vive el mazo (o la pestanya abierta, si es nuevo)
         */
        void edit(Deck deck, forge.neo.deck.DeckContext where);
    }

    private final List<Deck> decks;
    private final List<DeckTile> tiles = new ArrayList<>();

    /**
     * Filtrar por formato y por epoca (Discord, 12-10-2026: <i>"more granular
     * filtering for the deck selection page. Like how Forge has: Formats, but
     * also by set"</i>). Solo en construido ({@link forge.neo.deck.DeckEra#appliesTo}).
     * La posicion 0 es "cualquiera"; las demas, {@link #formatChoices} y
     * {@link #eraChoices} en el mismo orden.
     */
    private final javafx.scene.control.ComboBox<String> formatFilter = new javafx.scene.control.ComboBox<>();
    private final javafx.scene.control.ComboBox<String> eraFilter = new javafx.scene.control.ComboBox<>();
    /**
     * El filtro por bracket de Commander ({@link forge.neo.deck.DeckBracket};
     * Discord, 19-11-2026). Solo en los formatos de comandante. Sus posiciones
     * son {@code DeckBracket.filterValues()}.
     */
    private final javafx.scene.control.ComboBox<String> bracketFilter = new javafx.scene.control.ComboBox<>();
    private static int lastBracket;
    private final List<forge.neo.match.NeoFormat> formatChoices = new ArrayList<>();
    private final List<forge.card.CardEdition> eraChoices = new ArrayList<>();
    private final double tileWidth;

    /**
     * Los mazos partidos en dos: los tuyos y los que trae Forge.
     *
     * <p>Con los preconstruidos dentro son cientos, y tus dos mazos quedaban
     * ahogados en medio. Son dos cosas distintas — lo que has montado tu y el
     * catalogo que viene de serie — y se buscan de forma distinta.
     */
    private final List<Deck> mine = new ArrayList<>();
    private final List<Deck> stock = new ArrayList<>();

    /**
     * Y los que te has bajado de internet.
     *
     * <p>Van en su propia pestanya y no mezclados con los tuyos: no los has
     * montado tu, viven en otra carpeta ({@code decks
et}) y no se tocan.
     * Para quedarte con uno, se abre en el constructor y se guarda con tu
     * nombre — que es cuando pasa a ser tuyo de verdad.
     */
    private final List<Deck> net = new ArrayList<>();

    /**
     * Y las colecciones que te hayas montado: "Sets de 2010", "Estandar de
     * ahora"... Cada una es una carpeta dentro de la del formato (ver
     * {@link forge.neo.deck.DeckCollections}) y va en su propia pestanya,
     * entre "Mis mazos" y los de Forge. Pedido en itch.io el 27-09-2026.
     *
     * <p>"Mis mazos" son los que estan sueltos, fuera de toda coleccion: un
     * mazo esta en un sitio o en otro, nunca en los dos.
     */
    private final java.util.Map<String, List<Deck>> collections = new java.util.TreeMap<>(
            String.CASE_INSENSITIVE_ORDER);

    /** Que pestanya se esta mirando. */
    private enum Tab { MINE, STOCK, NET, COLLECTION }

    private Tab showing = Tab.MINE;

    /** Con {@code showing == COLLECTION}, cual. */
    private String collection;

    /**
     * La ultima pestanya que se miro, mientras dure la sesion.
     *
     * <p>Al volver del constructor la pantalla se rehace entera, y abrirla
     * por la pestanya del ultimo mazo elegido te sacaba de la coleccion en la
     * que estabas — justo despues de montar un mazo nuevo en ella.
     */
    private static forge.neo.match.NeoFormat lastViewFormat;
    private static Tab lastViewTab;
    private static String lastViewCollection;

    /**
     * Y lo que tenias filtrado, mientras dure la sesion y por formato (Discord,
     * 17-10-2026: <i>"if we then back out, the filter we had set is reset ...
     * if I want to view different precon decks in say Premodern, I have to
     * keep going back and entering the filter each time"</i>). Al volver del
     * constructor la pantalla se rehace entera: sin esto, la busqueda, los
     * colores, el formato, la epoca y la pagina volvian a cero.
     */
    private static forge.neo.match.NeoFormat lastFilterFor;
    private static String lastSearch = "";
    private static int lastColours;
    private static forge.neo.match.NeoFormat lastLegalIn;
    private static String lastEraCode;
    private static int lastFirstItem;

    /** Hasta que se han repuesto los filtros, {@link #fillGrid} no los apunta. */
    private boolean filtersRestored;
    private final java.util.Map<Integer, Button> colourButtonByBit = new java.util.LinkedHashMap<>();

    /** Cuantos mazos por pagina. Con cientos de golpe, la rejilla se arrastra. */
    private static final int MAX_TILES = 60;

    private final javafx.scene.control.TextField search = new javafx.scene.control.TextField();

    /**
     * EL FILTRO DE COLOR (Discord, 16-10-2026: "in the android version ... you
     * can filter by w,b,u,g ... I cant find those same filters in the desktop
     * version"). Mascara de {@code MagicColor}; 0 = sin filtro. Como en
     * Android: los mazos que tienen TODOS los colores marcados.
     */
    private int colourFilter;
    /** Los colores de cada mazo, calculados una vez (son cientos y se filtra al teclear). */
    private final java.util.Map<Deck, Integer> colourCache = new java.util.IdentityHashMap<>();

    /**
     * Los colores de un mazo: en Commander, la identidad de sus comandantes —
     * la regla que decide que puede entrar—; sin comandante, los colores de sus
     * cartas (las tierras no cuentan: una dual no hace bicolor a un mazo).
     */
    private int coloursOf(final Deck deck) {
        return colourCache.computeIfAbsent(deck, d -> {
            int mask = 0;
            try {
                final List<forge.item.PaperCard> commanders = d.getCommanders();
                if (commanders != null && !commanders.isEmpty()) {
                    for (final forge.item.PaperCard c : commanders) {
                        mask |= c.getRules().getColorIdentity().getColor() & 0xFF;
                    }
                    return mask;
                }
                if (d.getMain() != null) {
                    for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : d.getMain()) {
                        if (!e.getKey().getRules().getType().isLand()) {
                            mask |= e.getKey().getRules().getColor().getColor() & 0xFF;
                        }
                    }
                }
            } catch (final RuntimeException ex) {
                // Un mazo raro no tumba la lista: sale como incoloro.
            }
            return mask;
        });
    }

    /** Los cinco botones de color, junto al buscador. */
    private HBox colourButtons() {
        final HBox row = new HBox(4);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMinWidth(Region.USE_PREF_SIZE);
        final String[] letters = {"W", "U", "B", "R", "G"};
        final byte[] masks = {forge.card.MagicColor.WHITE, forge.card.MagicColor.BLUE,
                forge.card.MagicColor.BLACK, forge.card.MagicColor.RED, forge.card.MagicColor.GREEN};
        final javafx.css.PseudoClass selectedState = javafx.css.PseudoClass.getPseudoClass("selected");
        // -Dneo.home.colours=bg: ya marcados, para capturarlo.
        final String preset = System.getProperty("neo.home.colours");
        for (int i = 0; i < letters.length; i++) {
            final int bit = masks[i] & 0xFF;
            if (preset != null && preset.toUpperCase(java.util.Locale.ROOT).contains(letters[i])) {
                colourFilter |= bit;
            }
            final Button b = new Button(letters[i]);
            b.getStyleClass().addAll("segment", "colour-filter",
                    "mana-" + letters[i].toLowerCase(java.util.Locale.ROOT));
            ManaIcons.symbolize(b, letters[i]);
            b.setId("home-colour-" + letters[i].toLowerCase(java.util.Locale.ROOT));
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.colour.tip")));
            b.pseudoClassStateChanged(selectedState, (colourFilter & bit) != 0);
            colourButtonByBit.put(bit, b);
            b.setOnAction(e -> {
                colourFilter ^= bit;
                b.pseudoClassStateChanged(selectedState, (colourFilter & bit) != 0);
                pager.reset();
                fillGrid();
            });
            row.getChildren().add(b);
        }
        return row;
    }
    private final FlowPane grid = new FlowPane(18, 18);
    private final Label gridCount = new Label();
    private final java.util.EnumMap<Tab, Button> tabButtons = new java.util.EnumMap<>(Tab.class);
    private final java.util.Map<String, Button> collectionButtons = new java.util.LinkedHashMap<>();
    /** La fila de pestanyas. Se parte en dos lineas si no cabe (principio 5). */
    private final FlowPane tabRow = new FlowPane(8, 6);
    private final Pager pager = new Pager(MAX_TILES, this::fillGrid);

    /**
     * La capa de dialogos de esta pantalla.
     *
     * <p>El selector del mazo de rival se levanta AQUI y no cambiando la raiz de
     * la escena. Cambiarla metia esta pantalla dentro de otro panel, y al volver
     * JavaFX no acepta como raiz un nodo que ya tiene padre: se quedaba colgado
     * al dar a Aceptar.
     */
    private final Overlay overlay = new Overlay();

    /** Aviso de los mazos que no se podian leer y se han apartado (BrokenDecks). */
    public void showBrokenDecks(final java.util.List<String> names) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(NeoText.get("home.brokenDecks.title"),
                NeoText.get("home.brokenDecks.text", String.join(", ", names)),
                java.util.List.of(NeoText.get("common.accept")), 0, choice -> overlay.hide()));
    }

    /** Alguna de tus cartas creadas no se ha podido cargar ({@code CustomCards}). */
    public void showBrokenCards(final java.util.List<String> names) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(NeoText.get("custom.pending.title"),
                NeoText.get("custom.pending.text", String.join("\n", names), NeoText.get("menu.custom")),
                java.util.List.of(NeoText.get("common.accept")), 0, choice -> overlay.hide()));
    }

    private Deck selected;

    /**
     * TU MAZO AL AZAR (itch.io, 04-10-2026: <i>"Could you add a 'Random Deck From
     * My List' when booting up a commander vs ai game? I meant for myself"</i>).
     * Los rivales ya podian ir al azar; tu no.
     *
     * <p>De que lista se sortea, o null si has elegido un mazo:
     * {@code "mine"}, {@code "stock"}, {@code "net"} o {@code "c:<coleccion>"} —
     * la pestanya que estabas mirando al pulsar "Al azar". Con esto puesto
     * {@link #selected} es null. Se sortea al EMPEZAR ({@link #launch}), solo
     * entre los legales, y se recuerda por formato ({@link #randomKey}).
     */
    private String randomFrom;
    private final Button randomMine = new Button(NeoText.get("home.random.mine"));
    private int opponents;
    private String aiProfile;

    /**
     * Con que juega cada rival. Un null = al azar.
     *
     * <p>Antes los tres rivales jugaban tu mismo mazo, o sea que una partida a
     * cuatro era contra tres copias de ti. Con los preconstruidos de Forge
     * disponibles, cada uno puede llevar algo distinto.
     */
    private final List<Deck> opponentDecks = new ArrayList<>();

    /**
     * Los rivales que van "al azar de una lista": asiento -> la lista, con las
     * MISMAS claves que tu propio azar ({@link #randomFrom}: {@code "mine"},
     * {@code "stock"}, {@code "net"} o {@code "c:<coleccion>"}). Un asiento aqui
     * tiene {@code null} en {@link #opponentDecks} y se sortea al empezar DENTRO
     * de esa lista (ver {@link #resolvedOpponentDecks}).
     */
    private final java.util.Map<Integer, String> opponentPools = new java.util.HashMap<>();

    /**
     * El comandante que lleva cada rival con mazo fijado, si no es el de
     * siempre (Forge #12052, 29-09-2026). Se borra al cambiarle el mazo.
     */
    private final java.util.Map<Integer, List<PaperCard>> opponentCommanders = new java.util.HashMap<>();

    /**
     * "Comandante: X" de tu mazo, en formatos con comandante; null en el resto.
     * Solo se habilita si el mazo tiene a quien elegir, y eso lo calcula el
     * motor en otro hilo (ver CommanderPickDialog) y se guarda por mazo.
     */
    private Button commanderButton;
    private final java.util.Map<Deck, Boolean> commanderChoices = new java.util.IdentityHashMap<>();
    private final List<Button> opponentButtons = new ArrayList<>();
    private Region opponentRow;

    /**
     * El equipo de cada asiento: el 0 eres tu, el {@code i + 1} el rival
     * {@code i}. Ver {@link forge.neo.match.NeoTeams}.
     *
     * <p>Como en el lobby de Forge: un desplegable "Equipo" <b>por jugador,
     * el tuyo incluido</b>, junto a lo demas de ese asiento, y de fabrica cada
     * uno en el suyo — todos contra todos, la partida de siempre.
     */
    private int[] teams = new int[0];
    private final List<javafx.scene.control.ComboBox<Integer>> teamBoxes = new ArrayList<>();
    private Label opponentCaption;

    private final Label summary = new Label();
    private final Button play = new Button(NeoText.get("home.play"));
    private final Button edit = new Button(NeoText.get("home.edit"));

    private final forge.neo.match.NeoFormat format;
    private final Runnable onBack;
    private final EditHandler onEdit;
    private final Runnable onDownload;

    public HomeScreen(final forge.neo.match.NeoFormat format, final List<Deck> decks,
                      final double tileWidth, final StartHandler onStart, final Runnable onBack,
                      final EditHandler onEdit, final Runnable onDownload) {
        this.format = format;
        this.decks = decks;
        LayoutAudit.installIfAsked(this, "mazos");
        this.tileWidth = tileWidth;
        this.onBack = onBack;
        this.onEdit = onEdit;
        this.onDownload = onDownload;
        this.opponents = clamp(
                NeoSettings.opponents(format), 1, 3);
        this.aiProfile = forge.neo.look.AiProfiles.orDefault(NeoSettings.get(NeoSettings.AI_PROFILE, "Default"));
        this.teams = forge.neo.match.NeoTeams.fromSetting(
                NeoSettings.teams(format), opponents);

        for (final Deck d : decks) {
            if (format.isMine(d)) {
                mine.add(d);
            } else {
                stock.add(d);
            }
        }
        // Los bajados de internet se leen del disco, sin tocar la red.
        if (forge.neo.deck.NetDecks.isSupported(format.getGameType())) {
            net.addAll(forge.neo.deck.NetDecks.cached(format.getGameType()));
        }
        // Las colecciones, despues del reparto: format.isMine solo mira la
        // carpeta de arriba, y estos no estan ahi. Entran tambien en `decks`
        // para que cuenten como rivales al azar y para volver a encontrarlos.
        if (forge.neo.deck.DeckCollections.isSupported(format)) {
            for (final String name : forge.neo.deck.DeckCollections.list(format)) {
                final List<Deck> in = forge.neo.deck.DeckCollections.decks(format, name);
                collections.put(name, new ArrayList<>(in));
                decks.addAll(in);
            }
        }
        restoreRivals();
        // Si no tienes ninguno propio, se abre por el catalogo de Forge: una
        // pestanya vacia como primera impresion no ayuda a nadie.
        showing = mine.isEmpty() && collections.isEmpty() ? Tab.STOCK : Tab.MINE;

        getStyleClass().addAll("table-root", "home");

        final BorderPane layout = new BorderPane();
        layout.setTop(header());
        layout.setCenter(deckGrid());
        layout.setBottom(footer(onStart));
        getChildren().addAll(layout, overlay);

        // Lo que tenias filtrado en este formato, antes de rehacer la rejilla.
        final int firstItem = restoreFilters();

        // Se abre por donde lo dejaste la ultima vez.
        final String last = NeoSettings.get(NeoSettings.DECK, null);
        Deck initial = null;
        for (final Deck d : decks) {
            if (d.getName().equals(last)) {
                initial = d;
                break;
            }
        }
        if (initial == null) {
            for (final Deck d : net) {
                if (d.getName().equals(last)) {
                    initial = d;
                    break;
                }
            }
        }
        // Para poder capturar una pestanya concreta sin tocar el raton.
        final int forced = Integer.getInteger("neo.home.tab", -1);
        if (forced >= 0 && forced < Tab.values().length
                && tabButtons.containsKey(Tab.values()[forced])) {
            showing = Tab.values()[forced];
            markTabs();
            fillGrid();
            select(source().isEmpty() ? null : source().get(0));
            maybeShowDeleteTest();
            return;
        }
        // Para capturar una coleccion concreta: -Dneo.home.collection=Nombre
        final String forcedCollection = System.getProperty("neo.home.collection");
        if (forcedCollection != null && collections.containsKey(forcedCollection)) {
            showCollection(forcedCollection);
            select(source().isEmpty() ? null : source().get(0));
            maybeShowDeleteTest();
            return;
        }
        if (lastViewFormat == format && lastViewTab != null
                && (lastViewTab == Tab.COLLECTION
                        ? collections.containsKey(lastViewCollection)
                        : tabButtons.containsKey(lastViewTab))) {
            // Se vuelve a la pestanya que estabas mirando en esta sesion.
            showing = lastViewTab;
            collection = lastViewTab == Tab.COLLECTION ? lastViewCollection : null;
            markTabs();
            fillGrid();
            if (initial == null || !source().contains(initial)) {
                initial = source().isEmpty() ? null : source().get(0);
            }
        } else if (initial != null) {
            // Se abre por la pestanya donde de verdad esta ese mazo.
            showing = tabOf(initial);
            collection = collectionOf(initial);
            markTabs();
            fillGrid();
        } else if (!decks.isEmpty()) {
            initial = source().isEmpty() ? decks.get(0) : source().get(0);
        }
        // Y la pagina en la que estabas (despues de la pestanya: es de su lista).
        if (firstItem > 0) {
            pager.goToItem(firstItem);
        }
        select(initial);
        restoreRandom();
        maybeShowDeleteTest();
        // -Dneo.home.playAt=N: pulsa JUGAR a los N ms, por el boton de verdad
        // (asi se prueba el mazo al azar de punta a punta sin raton).
        final int playAt = Integer.getInteger("neo.home.playAt", -1);
        if (playAt >= 0) {
            final javafx.animation.PauseTransition p =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(playAt));
            p.setOnFinished(e -> play.fire());
            p.play();
        }
        // -Dneo.home.shuffleAt=N: pulsa "Barajar asientos" a los N ms.
        final int shuffleAt = Integer.getInteger("neo.home.shuffleAt", -1);
        if (shuffleAt >= 0) {
            final javafx.animation.PauseTransition wait =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(shuffleAt));
            wait.setOnFinished(e -> fireShuffle());
            wait.play();
        }
        // -Dneo.home.watchAt=N: lo mismo con "Ver a la IA".
        final int watchAt = Integer.getInteger("neo.home.watchAt", -1);
        if (watchAt >= 0 && watchButton != null) {
            final javafx.animation.PauseTransition p =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(watchAt));
            // Una vez: al volver al menu no se vuelve a pulsar.
            p.setOnFinished(e -> {
                System.clearProperty("neo.home.watchAt");
                watchButton.fire();
            });
            p.play();
        }
    }

    private Button watchButton;

    // ---------------------------------------------------------------
    //  Tu mazo al azar
    // ---------------------------------------------------------------

    /** Donde se recuerda, uno por formato: jugar al azar en Commander no es jugarlo en Estandar. */
    private String randomKey() {
        return "deckRandom." + format.name();
    }

    /** La lista que se esta mirando, como la guarda {@link #randomFrom}. */
    private String currentListKey() {
        switch (showing) {
            case STOCK: return "stock";
            case NET: return "net";
            case COLLECTION: return collection == null ? "mine" : "c:" + collection;
            default: return "mine";
        }
    }

    /** Los mazos de esa lista; vacia si ya no existe (una coleccion borrada). */
    private List<Deck> randomPool() {
        return poolOf(randomFrom);
    }

    /**
     * Los mazos de una lista de sorteo, la tuya o la de un rival (las mismas
     * claves: ver {@link #opponentPools}); vacia si ya no existe.
     */
    private List<Deck> poolOf(final String key) {
        if (key == null) {
            return java.util.Collections.emptyList();
        }
        if (key.startsWith("c:")) {
            final List<Deck> in = collections.get(key.substring(2));
            return in == null ? java.util.Collections.emptyList() : in;
        }
        switch (key) {
            case "stock": return stock;
            case "net": return net;
            default: return mine;
        }
    }

    /** Como se llama esa lista en la linea de estado. */
    private String randomPoolName() {
        return poolName(randomFrom);
    }

    private static String poolName(final String key) {
        if (key == null) {
            return "";
        }
        if (key.startsWith("c:")) {
            return key.substring(2);
        }
        switch (key) {
            case "stock": return NeoText.get("home.randomPool.stock");
            case "net": return NeoText.get("home.randomPool.net");
            default: return NeoText.get("home.randomPool.mine");
        }
    }

    /** "Al azar": a partir de ahora tu mazo sale de la lista que estas viendo. */
    private void chooseRandom() {
        if (source().isEmpty()) {
            return;
        }
        final String key = currentListKey();
        select(null);
        randomFrom = key;
        NeoSettings.set(randomKey(), key);
        NeoSettings.save();
        markRandom();
        updateSummary();
    }

    /** Si la ultima vez fuiste al azar en este formato, sigues al azar. */
    private void restoreRandom() {
        if (Integer.getInteger("neo.home.tab", -1) >= 0
                || System.getProperty("neo.home.collection") != null) {
            return;
        }
        final String saved = NeoSettings.get(randomKey(), "");
        if (saved == null || saved.isBlank()) {
            return;
        }
        randomFrom = saved;
        if (randomPool().isEmpty()) {
            // La lista ya no tiene mazos (o la coleccion no existe): se vuelve
            // a lo de siempre en vez de dejar JUGAR apagado sin motivo.
            randomFrom = null;
            return;
        }
        select(null);
        randomFrom = saved;
        markRandom();
        updateSummary();
    }

    private void markRandom() {
        randomMine.pseudoClassStateChanged(SELECTED, randomFrom != null);
    }

    /**
     * El sorteo: uno de la lista que se pueda jugar en este formato, con su
     * comandante elegido si lo tiene. null si no hay ninguno legal.
     */
    private Deck drawRandom() {
        final List<Deck> pool = new ArrayList<>(randomPool());
        java.util.Collections.shuffle(pool);
        final forge.deck.DeckFormat df = format.getGameType().getDeckFormat();
        for (final Deck d : pool) {
            final Deck playable = forge.neo.deck.CommanderChoice.applies(format.getGameType())
                    ? forge.neo.deck.CommanderChoice.apply(d,
                            forge.neo.deck.CommanderChoice.remembered(d, df))
                    : d;
            if (df.getDeckConformanceProblem(playable) == null) {
                return playable;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------

    private Region header() {
        final Label title = new Label(format.getLabel().toUpperCase(java.util.Locale.ROOT));
        title.getStyleClass().add("home-title");

        final Label subtitle = new Label(decks.isEmpty()
                ? NeoText.get("home.subtitle.empty")
                : NeoText.get("home.subtitle"));
        subtitle.getStyleClass().add("home-subtitle");

        final VBox titles = new VBox(2, title, subtitle);
        titles.setAlignment(Pos.CENTER);

        // Gestionar mazos va ARRIBA y jugar ABAJO. Son dos cosas distintas, y
        // ademas en una pantalla de 1280 de ancho no caben en la misma fila:
        // metidos en el pie salian todos los botones cortados.
        unshrinkable(newDeck).getStyleClass().add("btn-secondary");
        newDeck.setOnAction(e -> onEdit.edit(null, contextFor(null)));

        unshrinkable(edit).getStyleClass().add("btn-secondary");
        edit.setOnAction(e -> {
            if (selected != null) {
                onEdit.edit(selected, contextFor(selected));
            }
        });

        // ACTUALIZAR DESDE EL ENLACE sin entrar en el editor (Discord, 01-11-2026:
        // "is there a way to put it on the main Commander screen without having to
        // go to Edit?"). Solo con un mazo tuyo que sabe de donde vino.
        unshrinkable(updateLink).getStyleClass().add("btn-secondary");
        updateLink.setId("home-update-link");
        updateLink.setOnAction(e -> updateFromLink());
        refreshUpdateLink();

        // IMPORTAR directamente desde aqui (itch.io, 16-11-2026: eran siete
        // pasos pasando por el editor; en Android, tres). Ver importDeck.
        unshrinkable(importDeck).getStyleClass().add("btn-secondary");
        importDeck.setId("home-import");
        importDeck.setOnAction(e -> importDeck());

        final HBox tools = new HBox(8, newDeck, importDeck, edit, updateLink);
        tools.setAlignment(Pos.CENTER_RIGHT);

        // Bajar mazos hechos. Solo para los formatos de los que Forge mantiene
        // listas, y siempre despues de "Nuevo" y "Editar": montar el tuyo es lo
        // principal y esto es el atajo para cuando no te apetece.
        if (onDownload != null && forge.neo.deck.NetDecks.isSupported(format.getGameType())) {
            final Button download = new Button(NeoText.get("home.download"));
            unshrinkable(download).getStyleClass().add("btn-secondary");
            download.setOnAction(e -> onDownload.run());
            tools.getChildren().add(download);
        }

        final javafx.scene.layout.BorderPane bar = new javafx.scene.layout.BorderPane();
        bar.setCenter(titles);
        bar.setRight(tools);
        javafx.scene.layout.BorderPane.setAlignment(tools, Pos.CENTER_RIGHT);
        bar.setPadding(new Insets(20, 26, 14, 26));
        return bar;
    }

    private final Button newDeck = new Button(NeoText.get("home.newDeck"));

    /** "Importar": una lista o un enlace, guardado sin pasar por el editor. */
    private final Button importDeck = new Button(NeoText.get("home.import"));

    /** Una importacion en marcha: no se piden dos. */
    private boolean importing;

    /**
     * Abre el constructor con un mazo importado que no se pudo guardar tal
     * cual (cartas que no valen). Lo pone NeoApp; sin el, se avisa y punto.
     */
    private java.util.function.Consumer<forge.neo.deck.DeckEditor> onEditImported;

    /** Abre el editor con "Cambiar el arte de todo el mazo" delante. Lo pone NeoApp. */
    private EditHandler onDeckArt;

    public void setOnDeckArt(final EditHandler handler) {
        this.onDeckArt = handler;
    }

    /** To the statistics of a deck, by its identity (DeckIdentity). */
    private java.util.function.Consumer<String> onStatistics;

    public void setOnStatistics(final java.util.function.Consumer<String> handler) {
        this.onStatistics = handler;
    }

    public void setOnEditImported(final java.util.function.Consumer<forge.neo.deck.DeckEditor> handler) {
        this.onEditImported = handler;
    }

    /**
     * <b>Importar sin pasar por el editor.</b> El mismo cuadro que "Importar
     * lista" del constructor (una lista pegada o un enlace de Moxfield,
     * Archidekt, TappedOut o MTGGoldfish) y el mismo reparto de cartas
     * ({@link forge.neo.deck.DeckImportNew}). Si se puede guardar, se guarda y
     * se queda elegido; si lleva algo que no vale, se abre el constructor con
     * la lista dentro para arreglarlo, sin guardar.
     */
    private void importDeck() {
        if (importing) {
            return;
        }
        overlay.setOnBackgroundClick(null);
        // Un mazo de Forge en su fichero (Discord, 27-12-2026): sin buscar la
        // carpeta de datos para dejarlo alli a mano.
        final Button file = new Button(NeoText.get("deck.import.file"));
        file.getStyleClass().add("btn-secondary");
        file.setId("home-import-file");
        file.setMinWidth(Region.USE_PREF_SIZE);
        file.setOnAction(e -> chooseDeckFile());
        overlay.show(TextDialog.block(NeoText.get("deck.import.title"),
                NeoText.get("deck.import.hint"), "", NeoText.get("deck.import.go"),
                text -> {
                    overlay.hide();
                    if (text != null && !text.isBlank()) {
                        runImport(text.trim());
                    }
                },
                overlay::hide, file));
    }

    /** El cuadro se queda abierto si no se elige nada: se puede pegar igual. */
    private void chooseDeckFile() {
        final javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle(NeoText.get("deck.import.title"));
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(
                "Forge (.dck, .txt)", "*.dck", "*.txt"));
        final java.io.File chosen = fc.showOpenDialog(getScene() == null ? null : getScene().getWindow());
        if (chosen != null) {
            overlay.hide();
            runImport("", chosen);
        }
    }

    private void runImport(final String text) {
        runImport(text, null);
    }

    /** @param file un .dck (o una lista en .txt) en vez de lo pegado, o null */
    private void runImport(final String text, final java.io.File file) {
        importing = true;
        importDeck.setDisable(true);
        importDeck.setText(NeoText.get("deck.import.url.working"));
        final forge.neo.deck.DeckContext where = contextFor(null);
        final String inCollection = showing == Tab.COLLECTION ? collection : null;
        final boolean url = forge.neo.deck.DeckImportNew.looksLikeUrl(text);
        final String fallback = NeoText.get("home.import.name");
        final Thread t = new Thread(() -> {
            forge.neo.deck.DeckImportNew.Result r = null;
            List<String> unknown = List.of();
            List<forge.neo.deck.LinkedArt.Art> art = List.of();
            String failure = null;
            try {
                Deck loaded;
                if (file != null) {
                    final forge.neo.deck.DeckImportNew.FromFile read =
                            forge.neo.deck.DeckImportNew.readFile(file);
                    loaded = read.deck();
                    unknown = read.unknown();
                } else if (url) {
                    final forge.deck.NeoDeckUrlLoader.Loaded all = forge.deck.NeoDeckUrlLoader.loadAll(text);
                    loaded = all.deck();
                    unknown = all.unknown();
                    art = all.art();
                } else {
                    final forge.neo.deck.DeckImporter.Result parsed =
                            forge.neo.deck.DeckImporter.importCommander(text, fallback);
                    loaded = parsed.deck;
                    unknown = parsed.problems;
                }
                if (loaded != null) {
                    r = forge.neo.deck.DeckImportNew.apply(where, loaded, fallback, url ? text : null);
                }
            } catch (final java.io.IOException | RuntimeException e) {
                failure = url ? forge.neo.deck.DeckUrlFailure.explain(text, e.getMessage()) : e.getMessage();
            }
            final forge.neo.deck.DeckImportNew.Result got = r;
            final List<String> lost = unknown;
            final List<forge.neo.deck.LinkedArt.Art> drawings = art;
            final String why = failure;
            javafx.application.Platform.runLater(() -> {
                importing = false;
                importDeck.setDisable(false);
                importDeck.setText(NeoText.get("home.import"));
                if (got == null || (got.saved() == null && got.editor() == null)) {
                    showProblem(NeoText.get("deck.import.failed") + "\n\n"
                            + (why == null ? NeoText.get("deck.import.failed.detail") : why));
                    return;
                }
                LinkedArtOffer.then(overlay, drawings,
                        got.saved() != null ? got.saved() : got.editor().getDeck(),
                        () -> finishImport(got, lost, inCollection));
            });
        }, "neo-home-import");
        t.setDaemon(true);
        t.start();
    }

    /** El mazo importado, a la rejilla (o al editor si le falta algo). */
    private void finishImport(final forge.neo.deck.DeckImportNew.Result got, final List<String> lost,
                              final String inCollection) {
        if (got.saved() == null) {
            // Lleva algo que no vale: al constructor, con la lista dentro.
            if (onEditImported != null) {
                onEditImported.accept(got.editor());
                Toast.show(NeoText.get("home.import.fix", got.editor().getName())
                        + (lost.isEmpty() ? "" : "\n" + NeoText.get("deck.import.unknown", lost.size())
                                + ": " + String.join(", ", lost.subList(0, Math.min(5, lost.size())))));
            } else {
                showProblem(got.editor().blockingProblem());
            }
            return;
        }
        final Deck saved = got.saved();
        if (inCollection != null) {
            collections.computeIfAbsent(inCollection, k -> new ArrayList<>()).add(saved);
            decks.add(saved);
        } else {
            reloadMine();
            if (showing != Tab.MINE) {
                showing = Tab.MINE;
                collection = null;
                markTabs();
            }
        }
        retitleTabs();
        pager.reset();
        fillGrid();
        select(findSame(saved));
        if (lost.isEmpty()) {
            Toast.show(NeoText.get("home.import.done", saved.getName(), got.added()));
        } else {
            showProblem(withLost(NeoText.get("home.import.done", saved.getName(), got.added()), lost));
        }
    }

    /** Un aviso, con las cartas de la lista que no han entrado debajo. */
    private static String withLost(final String done, final List<String> lost) {
        final StringBuilder sb = new StringBuilder(done);
        sb.append("\n\n").append(NeoText.get("deck.import.unknown", lost.size())).append(':');
        for (int i = 0; i < Math.min(15, lost.size()); i++) {
            sb.append("\n  ").append(lost.get(i));
        }
        return sb.toString();
    }

    /** El objeto de la lista que es este mazo (reloadMine los cambia por los del almacen). */
    private Deck findSame(final Deck saved) {
        for (final Deck d : decks) {
            if (d == saved) {
                return d;
            }
        }
        final Deck byName = findByName(mine, saved.getName());
        return byName != null ? byName : saved;
    }

    /** "Actualizar desde el enlace" del mazo elegido. Ver {@link forge.neo.deck.DeckUpdate}. */
    private final Button updateLink = new Button(NeoText.get("deck.updateFromUrl"));

    /** Una descarga de enlace en marcha: no se piden dos. */
    private boolean updatingLink;

    /** Si el mazo es tuyo (suelto o en una coleccion), y no de Forge ni de internet. */
    private boolean isMine(final Deck deck) {
        if (deck == null) {
            return false;
        }
        if (mine.stream().anyMatch(d -> d == deck)) {
            return true;
        }
        for (final List<Deck> in : collections.values()) {
            if (in.stream().anyMatch(d -> d == deck)) {
                return true;
            }
        }
        return false;
    }

    private void refreshUpdateLink() {
        final boolean on = isMine(selected) && forge.neo.deck.DeckSource.of(selected) != null;
        updateLink.setVisible(on);
        updateLink.setManaged(on);
        updateLink.setDisable(updatingLink);
    }

    /**
     * Lo mismo que el boton del editor, sin abrirlo: pregunta, baja la lista en
     * otro hilo y la aplica y guarda con {@link forge.neo.deck.DeckUpdate}. Si el
     * mazo no se pudiera guardar asi (cartas ilegales), no toca nada y lo dice.
     */
    private void updateFromLink() {
        final Deck deck = selected;
        final String url = deck == null ? null : forge.neo.deck.DeckSource.of(deck);
        if (url == null || updatingLink) {
            return;
        }
        overlay.setOnBackgroundClick(null);
        overlay.show(new ConfirmDialog(NeoText.get("deck.updateFromUrl.title"),
                NeoText.get("deck.updateFromUrl.ask", url),
                java.util.List.of(NeoText.get("deck.updateFromUrl.yes"), NeoText.get("common.cancel")), 0,
                choice -> {
                    overlay.hide();
                    if (choice == 0) {
                        downloadAndUpdate(deck, url);
                    }
                }));
    }

    private void downloadAndUpdate(final Deck deck, final String url) {
        updatingLink = true;
        updateLink.setText(NeoText.get("deck.import.url.working"));
        refreshUpdateLink();
        final forge.neo.deck.DeckContext where = contextFor(deck);
        final Thread t = new Thread(() -> {
            forge.deck.NeoDeckUrlLoader.Loaded all = null;
            String failure = null;
            try {
                all = forge.deck.NeoDeckUrlLoader.loadAll(url);
            } catch (final java.io.IOException | RuntimeException e) {
                failure = forge.neo.deck.DeckUrlFailure.explain(url, e.getMessage());
            }
            final Deck got = all == null ? null : all.deck();
            final List<String> lost = all == null ? List.of() : all.unknown();
            final List<forge.neo.deck.LinkedArt.Art> drawings = all == null ? List.of() : all.art();
            final String why = failure;
            javafx.application.Platform.runLater(() -> {
                updatingLink = false;
                updateLink.setText(NeoText.get("deck.updateFromUrl"));
                if (got == null) {
                    refreshUpdateLink();
                    showProblem(NeoText.get("deck.import.failed") + "\n\n"
                            + (why == null ? NeoText.get("deck.import.failed.detail") : why));
                    return;
                }
                final forge.neo.deck.DeckUpdate.Result r;
                try {
                    r = forge.neo.deck.DeckUpdate.apply(where, deck, got);
                } catch (final RuntimeException e) {
                    refreshUpdateLink();
                    showProblem(NeoText.get("deck.import.failed") + "\n\n" + e.getMessage());
                    return;
                }
                if (r.saved() == null) {
                    refreshUpdateLink();
                    showProblem(NeoText.get("home.updateLink.blocked", deck.getName(), r.blocking()));
                    return;
                }
                // El guardado es otro objeto: se cambia por el viejo donde estuviera.
                replaceDeck(deck, r.saved());
                select(r.saved());
                fillGrid();
                LinkedArtOffer.then(overlay, drawings, r.saved(), () -> {
                    final String done = NeoText.get("home.updateLink.done", r.saved().getName(), r.added());
                    if (lost.isEmpty()) {
                        Toast.show(done);
                    } else {
                        showProblem(withLost(done, lost));
                    }
                });
            });
        }, "neo-update-link");
        t.setDaemon(true);
        t.start();
    }

    /** Pone {@code now} donde estaba {@code old}: en tus mazos o en su coleccion, y en la lista entera. */
    private void replaceDeck(final Deck old, final Deck now) {
        for (int i = 0; i < mine.size(); i++) {
            if (mine.get(i) == old) {
                mine.set(i, now);
            }
        }
        for (final List<Deck> in : collections.values()) {
            for (int i = 0; i < in.size(); i++) {
                if (in.get(i) == old) {
                    in.set(i, now);
                }
            }
        }
        for (int i = 0; i < decks.size(); i++) {
            if (decks.get(i) == old) {
                decks.set(i, now);
            }
        }
    }

    private Region deckGrid() {
        grid.setAlignment(Pos.CENTER);
        grid.setPadding(new Insets(10, 30, 10, 30));

        tabButtons.put(Tab.MINE, tab(NeoText.get("home.tab.mine", mine.size()), Tab.MINE));
        tabButtons.put(Tab.STOCK, tab(NeoText.get("home.tab.stock", stock.size()), Tab.STOCK));
        // La pestanya de internet solo aparece si te has bajado algo. Una
        // pestanya con "0" invita a clicar para no encontrar nada; el sitio de
        // bajarlos es el boton de arriba, que dice lo que hace.
        if (!net.isEmpty()) {
            tabButtons.put(Tab.NET, tab(NeoText.get("home.tab.net", net.size()), Tab.NET));
        }
        rebuildTabRow();

        // "Buscar mazo o comandante" solo donde hay comandantes. En Estandar,
        // en draft y en sellado no los hay, y nombrarlos ahi es prometer algo
        // que el formato no tiene.
        search.setPromptText(NeoText.get(format.isCommanderStyle()
                ? "home.search" : "home.search.deck"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(18);
        search.textProperty().addListener((o, a, b) -> {
            pager.reset();
            fillGrid();
        });

        gridCount.getStyleClass().add("dialog-counter");

        // Las pestanyas a la izquierda, partiendose en dos lineas si hay muchas
        // colecciones; paginador y buscador a la derecha, siempre enteros.
        tabRow.setAlignment(Pos.CENTER_LEFT);
        tabRow.setMinWidth(0);
        // AL AZAR: tu mazo, sorteado de la lista que estas viendo. Va junto al
        // buscador porque es lo mismo: actua sobre lo que se ve.
        randomMine.getStyleClass().add("segment");
        randomMine.setId("home-random-mine");
        randomMine.setMinWidth(Region.USE_PREF_SIZE);
        randomMine.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.random.mine.tip")));
        randomMine.setOnAction(e -> chooseRandom());
        final boolean byEra = forge.neo.deck.DeckEra.appliesTo(format);
        if (byEra) {
            setUpEraFilters();
        }
        final HBox right = byEra
                ? new HBox(8, pager, randomMine, formatFilter, eraFilter, colourButtons(), search, gridCount)
                : new HBox(8, pager, randomMine, colourButtons(), search, gridCount);
        if (forge.neo.deck.DeckBracket.appliesTo(format)) {
            // Con el filtro de bracket la fila es mas ancha: en la Steam Deck
            // (1280x800 al 130%) encogia "Pagina 1 de 4" y "184 mazos" a
            // "Pag..." y "18...". Esos dos no encogen; cede el filtro.
            pager.setMinWidth(Region.USE_PREF_SIZE);
            gridCount.setMinWidth(Region.USE_PREF_SIZE);
            setUpBracketFilter();
            // Delante de los colores; la fila ya baja a otra linea si no cabe
            // (stackBarIfNeeded), y el combo no encoge por debajo de su texto.
            right.getChildren().add(right.getChildren().indexOf(search) - 1, bracketFilter);
        }
        right.setAlignment(Pos.CENTER_RIGHT);
        right.setMinWidth(Region.USE_PREF_SIZE);
        final BorderPane bar = new BorderPane();
        bar.setCenter(tabRow);
        bar.setRight(right);
        BorderPane.setAlignment(tabRow, Pos.CENTER_LEFT);
        BorderPane.setAlignment(right, Pos.TOP_RIGHT);
        BorderPane.setMargin(right, new Insets(0, 0, 0, 12));
        bar.setPadding(new Insets(0, 30, 8, 30));
        // Si las pestanyas y los filtros no caben en una linea, los filtros
        // bajan a la de debajo (Discord, 19-10-2026: Steam Deck a 1280x800 y
        // escala 130%). Antes los filtros se quedaban enteros, las pestanyas se
        // aplastaban a cero de ancho —se veian montadas y no respondian— y la
        // pantalla entera se salia por los dos lados.
        bar.widthProperty().addListener((o, was, now) -> stackBarIfNeeded(bar, right));

        final ScrollPane scroll = new ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        fillGrid();

        final VBox box = new VBox(6, bar, scroll);
        return box;
    }

    /** Pestanyas arriba y filtros debajo cuando no caben en la misma linea. */
    private void stackBarIfNeeded(final BorderPane bar, final HBox right) {
        if (bar.getWidth() <= 0) {
            return;
        }
        double widestTab = 0;
        for (final javafx.scene.Node n : tabRow.getChildren()) {
            widestTab = Math.max(widestTab, n.prefWidth(-1));
        }
        final double room = bar.getWidth() - bar.getPadding().getLeft() - bar.getPadding().getRight();
        // Las pestanyas necesitan al menos dos de ancho para ser una fila.
        final boolean stack = right.prefWidth(-1) + 12 + Math.max(widestTab * 2, UiScale.px(260)) > room;
        if (stack && bar.getRight() == right) {
            bar.setRight(null);
            bar.setBottom(right);
            BorderPane.setMargin(right, new Insets(8, 0, 0, 0));
            right.setAlignment(Pos.CENTER_LEFT);
            // Debajo, si tampoco cabe entera, que encoja (el buscador primero).
            right.setMinWidth(Region.USE_COMPUTED_SIZE);
        } else if (!stack && bar.getBottom() == right) {
            bar.setBottom(null);
            bar.setRight(right);
            BorderPane.setMargin(right, new Insets(0, 0, 0, 12));
            right.setAlignment(Pos.CENTER_RIGHT);
            right.setMinWidth(Region.USE_PREF_SIZE);
        }
    }

    /**
     * Los dos selectores de formato y de epoca. Las epocas son las que salen en
     * TODOS los mazos del formato (de la mas nueva a la mas vieja, con cuantos
     * hay), no solo en la pestanya: cambiar de pestanya no cambia el filtro.
     */
    private void setUpBracketFilter() {
        bracketFilter.getStyleClass().add("team-combo");
        bracketFilter.setId("home-bracket-filter");
        bracketFilter.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("bracket.help")));
        for (final int v : forge.neo.deck.DeckBracket.filterValues()) {
            bracketFilter.getItems().add(forge.neo.deck.DeckBracket.filterLabel(v));
        }
        // CERRADO, CORTO ("Bracket", "B4", "Sin poner"): con el nombre entero
        // ("Bracket 4 · Optimized") la fila no cabia en la Steam Deck y salia
        // "Any bra...". Abierto, la lista sale entera. Y no encoge por debajo
        // de su texto.
        bracketFilter.setButtonCell(new javafx.scene.control.ListCell<>() {
            @Override
            protected void updateItem(final String item, final boolean empty) {
                super.updateItem(item, empty);
                final int[] values = forge.neo.deck.DeckBracket.filterValues();
                final int i = bracketFilter.getSelectionModel().getSelectedIndex();
                setText(empty || i < 0 || i >= values.length ? item
                        : forge.neo.deck.DeckBracket.shortFilterLabel(values[i]));
            }
        });
        // El ComboBox pide el ancho de su opcion mas larga aunque cerrado
        // ensenye la corta: se le da el de la corta mas larga y la flecha.
        double widest = 0;
        for (final int v : forge.neo.deck.DeckBracket.filterValues()) {
            final javafx.scene.text.Text t = new javafx.scene.text.Text(
                    forge.neo.deck.DeckBracket.shortFilterLabel(v));
            widest = Math.max(widest, t.getLayoutBounds().getWidth());
        }
        bracketFilter.setPrefWidth(UiScale.px(widest * 1.15 + 64));
        bracketFilter.setMinWidth(Region.USE_PREF_SIZE);
        // Los otros dos filtros no encogen por debajo de su texto ("Any fo..."
        // en la Steam Deck): cede el buscador, que es un campo y no corta nada.
        formatFilter.setMinWidth(Region.USE_PREF_SIZE);
        search.setMinWidth(UiScale.px(120));
        bracketFilter.getSelectionModel().select(0);
        bracketFilter.setOnAction(e -> {
            pager.reset();
            fillGrid();
        });
        // Para capturas: -Dneo.home.filterBracket=3 (o -1, sin marcar).
        final Integer want = Integer.getInteger("neo.home.filterBracket");
        if (want != null) {
            final int[] values = forge.neo.deck.DeckBracket.filterValues();
            for (int i = 0; i < values.length; i++) {
                if (values[i] == want) {
                    bracketFilter.getSelectionModel().select(i);
                }
            }
        }
    }

    /** El bracket elegido en el filtro (ver {@code DeckBracket.filterValues}). */
    private int filterBracket() {
        if (!forge.neo.deck.DeckBracket.appliesTo(format)) {
            return forge.neo.deck.DeckBracket.FILTER_ANY;
        }
        final int[] values = forge.neo.deck.DeckBracket.filterValues();
        final int i = bracketFilter.getSelectionModel().getSelectedIndex();
        return i < 0 || i >= values.length ? forge.neo.deck.DeckBracket.FILTER_ANY : values[i];
    }

    /**
     * El menu de la pastilla del bracket: el calculado, el tuyo, ponerlo del
     * 1 al 5, volver al calculado y el porque.
     */
    private void showBracketMenu(final Deck deck, final javafx.scene.Node anchor) {
        final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        menu.getStyleClass().add("card-menu");
        final int calculated = forge.neo.deck.DeckBracket.calculated(deck);
        final Integer marked = forge.neo.deck.DeckBracket.marked(format, deck);

        final javafx.scene.control.MenuItem calc = new javafx.scene.control.MenuItem(
                NeoText.get("bracket.calculated", calculated + " · " + forge.neo.deck.DeckBracket.name(calculated)));
        calc.setDisable(true);
        menu.getItems().add(calc);
        if (marked != null) {
            final javafx.scene.control.MenuItem mine = new javafx.scene.control.MenuItem(
                    NeoText.get("bracket.marked", marked + " · " + forge.neo.deck.DeckBracket.name(marked)));
            mine.setDisable(true);
            menu.getItems().add(mine);
        }
        menu.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        for (int b = 1; b <= forge.neo.deck.DeckBracket.MAX; b++) {
            final int value = b;
            final javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(
                    NeoText.get("bracket.filter.n", b, forge.neo.deck.DeckBracket.name(b))
                            + (marked != null && marked == b ? "  \u2713" : ""));
            item.setMnemonicParsing(false);
            item.setOnAction(e -> {
                forge.neo.deck.DeckBracket.mark(format, deck, value);
                fillGrid();
            });
            menu.getItems().add(item);
        }
        if (marked != null) {
            final javafx.scene.control.MenuItem unmark = new javafx.scene.control.MenuItem(
                    NeoText.get("bracket.unmark"));
            unmark.setOnAction(e -> {
                forge.neo.deck.DeckBracket.mark(format, deck, null);
                fillGrid();
            });
            menu.getItems().add(unmark);
        }
        menu.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        final javafx.scene.control.MenuItem why = new javafx.scene.control.MenuItem(NeoText.get("bracket.why"));
        why.setOnAction(e -> {
            overlay.setOnBackgroundClick(overlay::hide);
            overlay.show(new ConfirmDialog(deck.getName(),
                    forge.neo.deck.DeckBracket.explanation(deck) + "\n\n" + NeoText.get("bracket.help"),
                    java.util.List.of(NeoText.get("common.accept")), 0, choice -> overlay.hide()));
        });
        menu.getItems().add(why);
        menu.show(anchor, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    private void setUpEraFilters() {
        formatFilter.getStyleClass().add("team-combo");
        formatFilter.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.filter.format.tip")));
        formatFilter.getItems().add(NeoText.get("home.filter.anyFormat"));
        for (final forge.neo.match.NeoFormat f : forge.neo.deck.DeckEra.FORMATS) {
            formatChoices.add(f);
            formatFilter.getItems().add(f.getLabel());
        }
        formatFilter.getSelectionModel().select(0);
        formatFilter.setOnAction(e -> {
            pager.reset();
            fillGrid();
        });

        eraFilter.getStyleClass().add("team-combo");
        // Un ComboBox pide el ancho de su opcion mas larga ("Commander Legends:
        // Battle for Baldur's Gate · 3"): 628 px a escala 130%. Cerrado basta
        // con esto; la lista se abre igual de ancha que antes.
        eraFilter.setPrefWidth(UiScale.px(230));
        eraFilter.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.filter.era.tip")));
        eraFilter.setVisibleRowCount(16);
        // Los de internet, solo si se va a usar: saber la expansion de un mazo
        // obliga a leerlo entero, y con una coleccion de 6.858 la pantalla se
        // quedaba congelada 16 segundos al abrirla (Discord, 01-01-2027).
        final boolean remembered = lastFilterFor == format && lastEraCode != null;
        fillEras(net.isEmpty() || remembered || System.getProperty("neo.home.filterEra") != null);
        eraFilter.getSelectionModel().select(0);
        eraFilter.setOnShowing(e -> {
            if (!erasWithNet) {
                fillEras(true);
            }
        });
        eraFilter.setOnAction(e -> {
            pager.reset();
            fillGrid();
        });

        // Para capturas y pruebas: -Dneo.home.filterFormat=PREMODERN,
        // -Dneo.home.filterEra=M19.
        final String wantFormat = System.getProperty("neo.home.filterFormat");
        for (int i = 0; wantFormat != null && i < formatChoices.size(); i++) {
            if (formatChoices.get(i).name().equalsIgnoreCase(wantFormat)) {
                formatFilter.getSelectionModel().select(i + 1);
            }
        }
        final String wantEra = System.getProperty("neo.home.filterEra");
        for (int i = 0; wantEra != null && i < eraChoices.size(); i++) {
            if (eraChoices.get(i).getCode().equalsIgnoreCase(wantEra)) {
                eraFilter.getSelectionModel().select(i + 1);
            }
        }
    }

    /** Si el selector de expansion ya cuenta los mazos de internet. */
    private boolean erasWithNet;

    /** Las expansiones del selector, con cuantos mazos hay de cada una. Lo elegido se queda. */
    private void fillEras(final boolean withNet) {
        erasWithNet = withNet;
        final List<Deck> everything = new ArrayList<>(decks);
        if (withNet) {
            everything.addAll(net);
        }
        final forge.card.CardEdition chosen = filterEra();
        final List<String> labels = new ArrayList<>();
        labels.add(NeoText.get("home.filter.anyEra"));
        eraChoices.clear();
        for (final java.util.Map.Entry<forge.card.CardEdition, Integer> e
                : forge.neo.deck.DeckEra.erasIn(everything)) {
            eraChoices.add(e.getKey());
            labels.add(forge.neo.deck.DeckEra.label(e.getKey()) + "  ·  " + e.getValue());
        }
        final javafx.event.EventHandler<javafx.event.ActionEvent> onAction = eraFilter.getOnAction();
        eraFilter.setOnAction(null);
        eraFilter.getItems().setAll(labels);
        eraFilter.getSelectionModel().select(chosen == null ? 0 : eraChoices.indexOf(chosen) + 1);
        eraFilter.setOnAction(onAction);
    }

    /**
     * Repone lo filtrado la ultima vez en este formato (ver {@link #lastFilterFor})
     * y devuelve el primer mazo de la pagina en la que estabas, o 0.
     */
    private int restoreFilters() {
        int firstItem = 0;
        if (lastFilterFor == format) {
            colourFilter = lastColours;
            final javafx.css.PseudoClass selectedState = javafx.css.PseudoClass.getPseudoClass("selected");
            colourButtonByBit.forEach((bit, b) -> b.pseudoClassStateChanged(selectedState, (colourFilter & bit) != 0));
            final int f = lastLegalIn == null ? -1 : formatChoices.indexOf(lastLegalIn);
            if (f >= 0) {
                formatFilter.getSelectionModel().select(f + 1);
            }
            for (int i = 0; lastEraCode != null && i < eraChoices.size(); i++) {
                if (eraChoices.get(i).getCode().equalsIgnoreCase(lastEraCode)) {
                    eraFilter.getSelectionModel().select(i + 1);
                }
            }
            search.setText(lastSearch == null ? "" : lastSearch);
            final int[] bv = forge.neo.deck.DeckBracket.filterValues();
            for (int i = 0; i < bv.length; i++) {
                if (bv[i] == lastBracket) {
                    bracketFilter.getSelectionModel().select(i);
                }
            }
            firstItem = lastFirstItem;
        }
        filtersRestored = true;
        fillGrid();
        return firstItem;
    }

    /** El formato elegido en el filtro, o null si es "cualquiera". */
    private forge.neo.match.NeoFormat filterFormat() {
        final int i = formatFilter.getSelectionModel().getSelectedIndex();
        return i <= 0 || i > formatChoices.size() ? null : formatChoices.get(i - 1);
    }

    /** La epoca elegida en el filtro, o null si es "cualquiera". */
    private forge.card.CardEdition filterEra() {
        final int i = eraFilter.getSelectionModel().getSelectedIndex();
        return i <= 0 || i > eraChoices.size() ? null : eraChoices.get(i - 1);
    }

    /** Una pestanya: mis mazos / los de Forge / los de internet. */
    private Button tab(final String label, final Tab which) {
        final Button b = new Button(label);
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.pseudoClassStateChanged(SELECTED, showing == which);
        b.setOnAction(e -> {
            showing = which;
            collection = null;
            markTabs();
            pager.reset();
            fillGrid();
        });
        return b;
    }

    /**
     * Rehace la fila de pestanyas: Mis mazos, las colecciones, el "+", los de
     * Forge y los de internet.
     *
     * <p>Las colecciones van pegadas a "Mis mazos" porque son eso mismo —
     * mazos tuyos — repartidos en cajones.
     */
    private void rebuildTabRow() {
        collectionButtons.clear();
        tabRow.getChildren().clear();
        tabRow.getChildren().add(tabButtons.get(Tab.MINE));
        for (final java.util.Map.Entry<String, List<Deck>> e : collections.entrySet()) {
            final Button b = collectionTab(e.getKey(), e.getValue().size());
            collectionButtons.put(e.getKey(), b);
            tabRow.getChildren().add(b);
        }
        if (forge.neo.deck.DeckCollections.isSupported(format)) {
            final Button add = new Button("+");
            add.getStyleClass().add("segment");
            add.setMinWidth(Region.USE_PREF_SIZE);
            add.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.collection.new")));
            add.setAccessibleText(NeoText.get("home.collection.new"));
            add.setOnAction(e -> askNewCollection(null));
            tabRow.getChildren().add(add);
        }
        tabRow.getChildren().add(tabButtons.get(Tab.STOCK));
        if (tabButtons.containsKey(Tab.NET)) {
            tabRow.getChildren().add(tabButtons.get(Tab.NET));
        }
        markTabs();
    }

    /**
     * La pestanya de una coleccion. Clic la abre; clic derecho, renombrar o
     * borrar — y el tooltip lo dice, porque un clic derecho no se adivina.
     */
    private Button collectionTab(final String name, final int count) {
        final Button b = new Button(NeoText.get("home.tab.collection", name, count));
        b.getStyleClass().add("segment");
        b.setMnemonicParsing(false);
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.collection.tabHint")));
        b.setOnAction(e -> showCollection(name));
        b.setOnContextMenuRequested(e -> {
            final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
            menu.getStyleClass().add("card-menu");
            final javafx.scene.control.MenuItem rename =
                    new javafx.scene.control.MenuItem(NeoText.get("home.collection.rename"));
            rename.setOnAction(a -> askRenameCollection(name));
            final javafx.scene.control.MenuItem delete =
                    new javafx.scene.control.MenuItem(NeoText.get("home.collection.delete"));
            delete.setOnAction(a -> confirmDeleteCollection(name));
            menu.getItems().addAll(rename, delete);
            menu.show(b, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        return b;
    }

    private void showCollection(final String name) {
        showing = Tab.COLLECTION;
        collection = name;
        markTabs();
        pager.reset();
        fillGrid();
    }

    /** Los mazos de la pestanya que se esta mirando. */
    private List<Deck> source() {
        switch (showing) {
            case STOCK: return stock;
            case NET: return net;
            case COLLECTION:
                final List<Deck> in = collection == null ? null : collections.get(collection);
                return in == null ? mine : in;
            default: return mine;
        }
    }

    /** En que pestanya vive este mazo. */
    private Tab tabOf(final Deck deck) {
        if (collectionOf(deck) != null) {
            return Tab.COLLECTION;
        }
        if (format.isMine(deck)) {
            return Tab.MINE;
        }
        return net.stream().anyMatch(d -> d == deck) ? Tab.NET : Tab.STOCK;
    }

    /**
     * La coleccion en la que esta este mazo, o null si no esta en ninguna.
     *
     * <p>Por objeto, no por nombre: "Mono rojo" puede estar a la vez suelto
     * y en una coleccion, y son dos mazos distintos.
     */
    private String collectionOf(final Deck deck) {
        for (final java.util.Map.Entry<String, List<Deck>> e : collections.entrySet()) {
            for (final Deck d : e.getValue()) {
                if (d == deck) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    /** Si el mazo es tuyo: suelto en "Mis mazos" o dentro de una coleccion. */
    private boolean isOwn(final Deck deck) {
        return collectionOf(deck) != null || mine.stream().anyMatch(d -> d == deck);
    }

    /**
     * Donde guarda el constructor: la coleccion del mazo, o — si es nuevo —
     * la que tengas abierta. Un preconstruido de Forge o uno de internet se
     * guardan en "Mis mazos", como siempre.
     */
    private forge.neo.deck.DeckContext contextFor(final Deck deck) {
        final String in = deck == null
                ? (showing == Tab.COLLECTION ? collection : null)
                : collectionOf(deck);
        return in == null ? format : new forge.neo.deck.CollectionContext(format, in);
    }

    private void markTabs() {
        for (final java.util.Map.Entry<Tab, Button> e : tabButtons.entrySet()) {
            e.getValue().pseudoClassStateChanged(SELECTED, e.getKey() == showing);
        }
        for (final java.util.Map.Entry<String, Button> e : collectionButtons.entrySet()) {
            e.getValue().pseudoClassStateChanged(SELECTED,
                    showing == Tab.COLLECTION && e.getKey().equalsIgnoreCase(collection));
        }
        // Solo despues de haber leido la anterior: al montar la pantalla,
        // rebuildTabRow pasa por aqui con "Mis mazos" y pisaba la pestanya que
        // se queria reponer (la de volver del constructor no se recordaba).
        if (filtersRestored) {
            lastViewFormat = format;
            lastViewTab = showing;
            lastViewCollection = collection;
        }
    }

    // ---------------------------------------------------------------
    // Colecciones

    /**
     * El menu de "Mover": a "Mis mazos", a cada coleccion y a una nueva.
     *
     * <p>Si el mazo no es tuyo el menu dice <b>Copiar</b>, porque es lo que
     * pasa: el preconstruido sigue en "Los de Forge" y en la coleccion queda
     * una copia tuya.
     */
    private void showMoveMenu(final Deck deck, final javafx.scene.Node anchor) {
        final boolean own = isOwn(deck);
        final String here = collectionOf(deck);
        final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        menu.getStyleClass().add("card-menu");

        final javafx.scene.control.MenuItem title = new javafx.scene.control.MenuItem(
                NeoText.get(own ? "home.collection.moveTo" : "home.collection.copyTo"));
        title.setDisable(true);
        menu.getItems().add(title);

        if (here != null || !own) {
            final javafx.scene.control.MenuItem toMine = new javafx.scene.control.MenuItem(
                    NeoText.get("home.collection.toMine"));
            toMine.setOnAction(e -> moveDeck(deck, null));
            menu.getItems().add(toMine);
        }
        for (final String name : collections.keySet()) {
            if (name.equalsIgnoreCase(here)) {
                continue;
            }
            final javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(name);
            item.setMnemonicParsing(false);
            item.setOnAction(e -> moveDeck(deck, name));
            menu.getItems().add(item);
        }
        menu.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        final javafx.scene.control.MenuItem create = new javafx.scene.control.MenuItem(
                NeoText.get("home.collection.newEllipsis"));
        create.setOnAction(e -> askNewCollection(deck));
        menu.getItems().add(create);

        menu.show(anchor, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    /** Lleva el mazo a {@code to} ({@code null} = "Mis mazos") y repinta. */
    private void moveDeck(final Deck deck, final String to) {
        final boolean own = isOwn(deck);
        final String from = collectionOf(deck);
        final String problem = forge.neo.deck.DeckCollections.move(format, deck, from, own, to);
        if (problem != null) {
            showProblem(NeoText.get(problem, deck.getName()));
            return;
        }
        final forge.util.storage.IStorage<Deck> dst = to == null ? format.storage()
                : forge.neo.deck.DeckCollections.storage(format, to);
        final Deck moved = dst == null ? null : dst.get(deck.getName());
        if (moved == null) {
            return;
        }
        if (own) {
            mine.removeIf(d -> d == deck);
            if (from != null && collections.containsKey(from)) {
                collections.get(from).removeIf(d -> d == deck);
            }
            decks.removeIf(d -> d == deck);
        }
        (to == null ? mine : collections.computeIfAbsent(to, k -> new ArrayList<>())).add(moved);
        decks.add(moved);
        if (selected == deck) {
            selected = moved;
        }
        retitleTabs();
        fillGrid();
    }

    /**
     * Pide el nombre de una coleccion nueva. Con {@code thenMove}, al crearla
     * se mete ahi ese mazo — es el "Nueva coleccion..." del menu de Mover.
     */
    private void askNewCollection(final Deck thenMove) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(TextDialog.line(NeoText.get("home.collection.new"),
                NeoText.get("home.collection.hint"), "",
                name -> {
                    overlay.hide();
                    final String n = name == null ? "" : name.trim();
                    final String problem = forge.neo.deck.DeckCollections.problem(format, n, null);
                    if (problem != null) {
                        showProblem(NeoText.get(problem, n));
                        return;
                    }
                    if (!forge.neo.deck.DeckCollections.create(format, n)) {
                        showProblem(NeoText.get("home.collection.error.disk", n));
                        return;
                    }
                    collections.put(n, new ArrayList<>());
                    rebuildTabRow();
                    showCollection(n);
                    if (thenMove != null) {
                        moveDeck(thenMove, n);
                    }
                },
                overlay::hide));
    }

    private void askRenameCollection(final String from) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(TextDialog.line(NeoText.get("home.collection.rename"),
                NeoText.get("home.collection.hint"), from,
                name -> {
                    overlay.hide();
                    final String n = name == null ? "" : name.trim();
                    if (n.equals(from)) {
                        return;
                    }
                    final String problem = forge.neo.deck.DeckCollections.problem(format, n, from);
                    if (problem != null) {
                        showProblem(NeoText.get(problem, n));
                        return;
                    }
                    if (!forge.neo.deck.DeckCollections.rename(format, from, n)) {
                        showProblem(NeoText.get("home.collection.error.disk", n));
                        return;
                    }
                    // Se vuelven a leer: el almacen viejo apuntaba a la carpeta
                    // de antes, y los mazos que colgaban de el tambien.
                    final List<Deck> old = collections.remove(from);
                    if (old != null) {
                        decks.removeAll(old);
                    }
                    final List<Deck> now = forge.neo.deck.DeckCollections.decks(format, n);
                    collections.put(n, new ArrayList<>(now));
                    decks.addAll(now);
                    if (selected != null && old != null && old.contains(selected)) {
                        selected = findByName(now, selected.getName());
                    }
                    rebuildTabRow();
                    showCollection(n);
                },
                overlay::hide));
    }

    /**
     * Borrar una coleccion <b>no borra ningun mazo</b>: vuelven a "Mis mazos".
     * Se pregunta igual, porque deshacerla a mano es ir moviendolos uno a uno.
     */
    private void confirmDeleteCollection(final String name) {
        final int count = collections.getOrDefault(name, List.of()).size();
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(
                NeoText.get("home.collection.delete.ask", name),
                NeoText.get("home.collection.delete.detail", count),
                java.util.List.of(NeoText.get("home.collection.delete.yes"),
                        NeoText.get("common.cancel")), 1,
                choice -> {
                    overlay.hide();
                    if (choice == null || choice != 0) {
                        return;
                    }
                    final List<Deck> old = collections.remove(name);
                    final int moved = forge.neo.deck.DeckCollections.delete(format, name);
                    if (old != null) {
                        decks.removeAll(old);
                    }
                    reloadMine();
                    // Si ha fallado, la carpeta sigue ahi con lo que no se
                    // haya podido sacar: se vuelve a leer tal cual este.
                    for (final String still : forge.neo.deck.DeckCollections.list(format)) {
                        if (still.equalsIgnoreCase(name)) {
                            final List<Deck> left = forge.neo.deck.DeckCollections.decks(format, still);
                            collections.put(still, new ArrayList<>(left));
                            decks.addAll(left);
                        }
                    }
                    if (selected != null && old != null && old.contains(selected)) {
                        selected = findByName(mine, selected.getName());
                    }
                    showing = Tab.MINE;
                    collection = null;
                    rebuildTabRow();
                    retitleTabs();
                    pager.reset();
                    fillGrid();
                    if (moved < 0) {
                        showProblem(NeoText.get("home.collection.error.delete", name));
                    }
                }));
    }

    /** "Mis mazos" otra vez desde el almacen del formato, que es la verdad. */
    private void reloadMine() {
        // Por objeto: removeAll tira de Deck.equals, que compara el nombre, y
        // se llevaba tambien el preconstruido que se llama como uno tuyo.
        decks.removeIf(d -> mine.stream().anyMatch(m -> m == d));
        mine.clear();
        format.storage().forEach(mine::add);
        decks.addAll(mine);
    }

    private static Deck findByName(final List<Deck> in, final String name) {
        for (final Deck d : in) {
            if (d.getName().equals(name)) {
                return d;
            }
        }
        return null;
    }

    private void showProblem(final String message) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(NeoText.get("home.collection.error.title"), message,
                java.util.List.of(NeoText.get("common.accept")), 0, choice -> overlay.hide()));
    }

    /**
     * Rellena la rejilla con la pestanya y la busqueda actuales.
     *
     * <p>Se corta en {@link #MAX_TILES}: cada mazo es una carta con su imagen, y
     * pintar los cientos de preconstruidos de golpe deja la pantalla pegada. El
     * buscador es la forma de llegar al resto, y el contador dice cuantos se han
     * quedado fuera para que no parezca que no estan.
     */
    private void fillGrid() {
        final List<Deck> source = source();
        final String q = search.getText() == null ? ""
                : search.getText().trim().toLowerCase(java.util.Locale.ROOT);

        final forge.neo.match.NeoFormat legalIn = filterFormat();
        final forge.card.CardEdition era = filterEra();
        final int bracket = filterBracket();
        final List<Deck> hits = new ArrayList<>();
        for (final Deck d : source) {
            if ((q.isEmpty() || matches(d, q))
                    && forge.neo.deck.DeckBracket.matches(format, d, bracket)
                    && (legalIn == null || forge.neo.deck.DeckEra.legalIn(d, legalIn))
                    && (era == null || forge.neo.deck.DeckEra.eraOf(d) == era)
                    && (colourFilter == 0 || (coloursOf(d) & colourFilter) == colourFilter)) {
                hits.add(d);
            }
        }

        pager.setTotal(hits.size());
        if (filtersRestored) {
            lastFilterFor = format;
            lastSearch = search.getText();
            lastColours = colourFilter;
            lastLegalIn = legalIn;
            lastEraCode = era == null ? null : era.getCode();
            lastBracket = bracket;
            lastFirstItem = pager.from();
        }

        grid.getChildren().clear();
        tiles.clear();
        for (int i = pager.from(); i < pager.to(); i++) {
            final Deck deck = hits.get(i);
            final DeckTile tile = new DeckTile(deck, tileWidth);
            if (forge.neo.deck.DeckBracket.appliesTo(format)) {
                tile.setBracket(forge.neo.deck.DeckBracket.of(format, deck),
                        forge.neo.deck.DeckBracket.marked(format, deck) != null,
                        anchor -> showBracketMenu(deck, anchor));
            }
            if (forge.neo.deck.RivalDecks.banned(format, deck)) {
                tile.setRivalBanned();
            }
            tile.setRecord(forge.neo.deck.DeckRecord.shown(format, deck.getName()));
            tile.setOnMouseClicked(e -> {
                select(deck);
                // Doble click = elegir y empezar, como en cualquier lanzador.
                if (e.getClickCount() >= 2) {
                    play.fire();
                }
            });
            // La papelera, en los tuyos y en los de internet. Un preconstruido de
            // Forge volveria a salir al arrancar (se lee de res/): ahi el boton
            // seria mentira. Uno de internet solo vuelve si bajas otra vez su
            // coleccion, y el dialogo lo dice (Discord, 04-11-2026).
            if (canDelete(deck)) {
                tile.setOnDelete(() -> confirmDelete(deck));
            }
            // Mover a otra coleccion (o copiar, si no es tuyo). Solo donde hay
            // colecciones: draft y sellado no las tienen.
            if (forge.neo.deck.DeckCollections.isSupported(format)) {
                tile.setOnMove(anchor -> {
                    select(deck);
                    showMoveMenu(deck, anchor);
                });
            }
            // "Mas...": renombrar, duplicar y notas sin abrir el editor
            // (Discord, 21 y 22-11-2026). Duplicar vale tambien para uno de
            // Forge (la copia va a "Mis mazos"); renombrar y notas, solo los
            // tuyos. Nada de esto en draft y sellado (no hay colecciones).
            if (canRename(deck) || canDuplicate(deck) || canCompare(deck)
                    || forge.neo.deck.DeckCollections.isSupported(format)) {
                tile.setOnMore(anchor -> {
                    select(deck);
                    showMoreMenu(deck, anchor);
                });
            }
            if (canRename(deck)) {
                tile.setNotes(forge.neo.deck.DeckNotes.of(deck));
            }
            tiles.add(tile);
            grid.getChildren().add(tile);
        }

        if (hits.isEmpty()) {
            // Con un filtro puesto, la lista no esta vacia: es el filtro.
            final Label empty = new Label((legalIn != null || era != null || colourFilter != 0
                    || bracket != forge.neo.deck.DeckBracket.FILTER_ANY) && !source.isEmpty()
                    ? NeoText.get("home.filter.none")
                    : showing == Tab.MINE
                    ? NeoText.get("home.empty.mine", NeoText.get("home.newDeck"))
                    : showing == Tab.NET ? NeoText.get("home.empty.net")
                    : showing == Tab.COLLECTION ? NeoText.get("home.empty.collection",
                            NeoText.get("home.collection.move"), NeoText.get("home.newDeck"))
                    : NeoText.get("home.empty.stock"));
            empty.setWrapText(true);
            empty.setMaxWidth(UiScale.px(560));
            empty.getStyleClass().add("home-subtitle");
            grid.getChildren().add(empty);
        }

        gridCount.setText(hits.size() == 1
                ? NeoText.get("home.deckCount.one")
                : NeoText.get("home.deckCount", hits.size()));

        // La seleccion tiene que seguir estando entre los resultados. Si la
        // busqueda o la pestanya la han dejado fuera, se coge el primero; pero
        // NO se toca solo por cambiar de pagina, o pasar paginas te cambiaria
        // el mazo elegido sin pedirlo.
        if (selected != null && !hits.contains(selected)) {
            select(hits.isEmpty() ? null : hits.get(0));
        } else {
            select(selected);
        }
    }

    /**
     * Pregunta antes de borrar, con el nombre delante.
     *
     * <p>Un mazo borrado <b>no se recupera</b>: se va el {@code .dck} de la
     * carpeta que compartimos con la instalacion normal de Forge, o sea que
     * tambien desaparece de alli. Lo que no tiene vuelta atras no puede pasar
     * por un click de mas (principio 6).
     *
     * <p>Y en draft y sellado lo que se borra <b>es el evento entero</b>, no un
     * mazo: tu mazo y los de los siete rivales viven juntos y no se pueden
     * separar. Se dice, porque no se adivina.
     */
    /**
     * Abre la pregunta de borrar sin borrar nada.
     *
     * <p>{@code -Dneo.home.askDeleteAt=N}. Solo para capturar el dialogo: es lo
     * unico de esta pantalla que no se puede fotografiar de otra forma, porque
     * hace falta un raton encima de una baldosa.
     */
    private void maybeShowDeleteTest() {
        maybeImportTest();
        // -Dneo.home.drawTest=N: sortea N veces los rivales por el camino de
        // JUGAR y dice cuantos mazos distintos salen y cuantos estan vetados
        // (forge.neo.deck.RivalDecks). No empieza ninguna partida.
        final int draws = Integer.getInteger("neo.home.drawTest", 0);
        if (draws > 0) {
            final java.util.Set<String> seen = new java.util.TreeSet<>();
            int banned = 0;
            int missing = 0;
            for (int i = 0; i < draws; i++) {
                for (final Deck d : resolvedOpponentDecks()) {
                    if (d == null) {
                        missing++;
                        continue;
                    }
                    seen.add(d.getName());
                    banned += forge.neo.deck.RivalDecks.banned(format, d) ? 1 : 0;
                }
            }
            System.out.println("[sorteo] " + draws + " veces: distintos=" + seen.size() + " vetados=" + banned
                    + " sin mazo=" + missing + (seen.size() <= 5 ? " " + seen : ""));
        }
        // -Dneo.home.renameTo=X (con -Dneo.home.renameAt=ms, 1500 si no):
        // renombra el mazo elegido a X por el mismo camino que el OK del
        // dialogo. SOLO con un -Dneo.dataDir de prueba: cambia el disco.
        final String renameTo = System.getProperty("neo.home.renameTo");
        if (renameTo != null && selected != null && canRename(selected)) {
            final javafx.animation.PauseTransition r = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(Long.getLong("neo.home.renameAt", 1500L)));
            r.setOnFinished(e -> {
                System.out.println("[renombrar] " + selected.getName() + " -> " + renameTo);
                renameDeck(selected, renameTo);
                System.out.println("[renombrar] elegido ahora: " + (selected == null ? "-" : selected.getName()));
            });
            r.play();
        }
        // -Dneo.home.renameDragAt=ms: abre "Renombrar" del elegido y, 800 ms
        // despues, pulsa en el campo, arrastra hasta FUERA de la ventana y
        // suelta, como al seleccionar el nombre de derecha a izquierda (Discord,
        // 21-12-2026: el dialogo se cerraba). No cambia el disco.
        final long dragAt = Long.getLong("neo.home.renameDragAt", -1L);
        if (dragAt >= 0 && selected != null && canRename(selected)) {
            final javafx.animation.PauseTransition r = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(dragAt));
            r.setOnFinished(e -> {
                askRename(selected);
                final javafx.animation.PauseTransition d = new javafx.animation.PauseTransition(
                        javafx.util.Duration.millis(800));
                d.setOnFinished(x -> javafx.application.Platform.runLater(this::dragOutOfRenameTest));
                d.play();
            });
            r.play();
        }
        // -Dneo.home.duplicateTo=X / -Dneo.home.notesSet=texto (| = salto):
        // duplica el elegido o le pone notas por el camino del dialogo. CAMBIAN
        // EL DISCO: solo con un -Dneo.dataDir de prueba. -Dneo.home.moreMenuAt=ms
        // abre el menu "Mas..." del elegido y -Dneo.home.notesDialogAt=ms el
        // dialogo de notas, para capturarlos.
        final String dupTo = System.getProperty("neo.home.duplicateTo");
        final String notesSet = System.getProperty("neo.home.notesSet");
        final long moreAt = Long.getLong("neo.home.moreMenuAt", -1L);
        final long notesAt = Long.getLong("neo.home.notesDialogAt", -1L);
        // -Dneo.home.compareWith=NOMBRE: abre la comparacion del mazo elegido con
        // ese (DeckDiffView), para capturarla sin clicar.
        final String compareWith = System.getProperty("neo.home.compareWith");
        if ((dupTo != null || notesSet != null || moreAt >= 0 || notesAt >= 0 || compareWith != null)
                && selected != null) {
            final javafx.animation.PauseTransition d = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(Math.max(1500, Math.max(moreAt, notesAt))));
            d.setOnFinished(e -> {
                if (notesSet != null && canRename(selected)) {
                    saveNotes(selected, notesSet.replace("|", "\n"));
                    System.out.println("[notas] " + selected.getName() + ": "
                            + forge.neo.deck.DeckNotes.of(selected).replace("\n", "|"));
                }
                if (dupTo != null && canDuplicate(selected)) {
                    System.out.println("[duplicar] " + selected.getName() + " -> " + dupTo);
                    duplicateDeck(selected, dupTo);
                    System.out.println("[duplicar] elegido ahora: " + selected.getName()
                            + " notas=" + forge.neo.deck.DeckNotes.of(selected).replace("\n", "|"));
                }
                if (compareWith != null) {
                    final Deck other = decks.stream().filter(x -> x.getName().equalsIgnoreCase(compareWith))
                            .findFirst().orElse(null);
                    System.out.println("[comparar] " + selected.getName() + " con " + compareWith
                            + (other == null ? ": no existe" : ""));
                    if (other != null) {
                        final forge.neo.deck.DeckDiff diff = forge.neo.deck.DeckDiff.of(selected, other);
                        System.out.println("[comparar] comunes=" + diff.common() + " fuera=" + diff.removedCopies()
                                + " dentro=" + diff.addedCopies() + " secciones=" + diff.sections().size());
                        showCompare(selected, other);
                    }
                } else if (notesAt >= 0 && canRename(selected)) {
                    askNotes(selected);
                } else if (moreAt >= 0) {
                    final DeckTile t = tiles.stream().filter(x -> x.getDeck() == selected)
                            .findFirst().orElse(null);
                    final javafx.scene.Node b = t == null ? null : t.lookup("#deck-tile-more");
                    if (b != null) {
                        b.setVisible(true);
                        final javafx.scene.control.ContextMenu open = showMoreMenu(selected, b);
                        // -Dneo.home.moreMenuFire=ID: pulsa esa opcion (deck-rival-ban).
                        final String fire = System.getProperty("neo.home.moreMenuFire");
                        for (final javafx.scene.control.MenuItem it : List.copyOf(open.getItems())) {
                            if (fire != null && fire.equals(it.getId())) {
                                System.out.println("[menu] pulso: " + it.getText());
                                it.fire();
                                open.hide();
                                System.out.println("[menu] vetado ahora: "
                                        + forge.neo.deck.RivalDecks.banned(format, selected));
                            }
                        }
                    }
                }
            });
            d.play();
        }
        // -Dneo.home.bracketMenuAt=N: abre el menu del bracket del primer mazo
        // (o -Dneo.home.bracketWhyAt=N, el porque), para capturarlos.
        final long menuAt = Long.getLong("neo.home.bracketMenuAt", -1L);
        final long whyAt = Long.getLong("neo.home.bracketWhyAt", -1L);
        if ((menuAt >= 0 || whyAt >= 0) && !tiles.isEmpty()) {
            final javafx.animation.PauseTransition b =
                    new javafx.animation.PauseTransition(javafx.util.Duration.millis(Math.max(menuAt, whyAt)));
            b.setOnFinished(e -> {
                final DeckTile first = tiles.get(0);
                final javafx.scene.Node pill = first.lookup("#deck-tile-bracket");
                if (menuAt >= 0 && pill != null) {
                    showBracketMenu(first.getDeck(), pill);
                } else if (whyAt >= 0) {
                    overlay.setOnBackgroundClick(overlay::hide);
                    overlay.show(new ConfirmDialog(first.getDeck().getName(),
                            forge.neo.deck.DeckBracket.explanation(first.getDeck()) + "\n\n"
                                    + NeoText.get("bracket.help"),
                            java.util.List.of(NeoText.get("common.accept")), 0, c -> overlay.hide()));
                }
            });
            b.play();
        }
        final long at = Long.getLong("neo.home.askDeleteAt", -1L);
        if (at < 0) {
            return;
        }
        final javafx.animation.PauseTransition t =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(at));
        t.setOnFinished(e -> {
            if (selected != null && canDelete(selected)) {
                confirmDelete(selected);
            }
        });
        t.play();
    }

    /**
     * {@code -Dneo.home.import=dialog} abre el cuadro de Importar al segundo;
     * {@code -Dneo.home.import=<lista, con | por salto>} importa esa lista como
     * si se hubiera pegado; {@code =file:<ruta>} abre ese .dck. Para probar el
     * boton sin teclado.
     */
    private void maybeImportTest() {
        final String what = System.getProperty("neo.home.import");
        if (what == null || what.isBlank()) {
            return;
        }
        final javafx.animation.PauseTransition t =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(1000));
        t.setOnFinished(e -> {
            if ("dialog".equals(what)) {
                importDeck();
            } else if (what.startsWith("file:")) {
                runImport("", new java.io.File(what.substring(5)));
            } else {
                runImport(what.replace("|", System.lineSeparator()));
            }
        });
        t.play();
    }

    /** Si el mazo lleva papelera: tuyo, de una coleccion tuya o bajado de internet. */
    private boolean canDelete(final Deck deck) {
        return format.canDelete(deck) || collectionOf(deck) != null || isNet(deck);
    }

    /** Si este mazo se puede renombrar desde aqui: uno tuyo, en un formato que lo deje. */
    private boolean canRename(final Deck deck) {
        if (isNet(deck) || !contextFor(deck).canRename()) {
            return false;
        }
        return collectionOf(deck) != null || mine.stream().anyMatch(d -> d == deck);
    }

    /** Si se puede duplicar desde aqui: donde hay colecciones, y no uno de internet. */
    private boolean canDuplicate(final Deck deck) {
        return deck != null && forge.neo.deck.DeckCollections.isSupported(format) && !isNet(deck);
    }

    /**
     * El menu de "Mas..." de una baldosa: Renombrar, Duplicar y Notas. Lo que
     * no aplica a ese mazo no sale (un preconstruido de Forge solo se duplica).
     */
    private javafx.scene.control.ContextMenu showMoreMenu(final Deck deck, final javafx.scene.Node anchor) {
        final javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        // Mas grande que el de las cartas (Discord, 27-12-2026: "make the small
        // text panel bigger"): aqui no tapa ninguna mesa.
        menu.getStyleClass().addAll("card-menu", "deck-more-menu");
        final forge.neo.deck.DeckContext where = contextFor(deck);
        final javafx.scene.control.MenuItem open = new javafx.scene.control.MenuItem(NeoText.get("home.edit"));
        open.setId("deck-more-edit");
        open.setOnAction(e -> onEdit.edit(deck, where));
        menu.getItems().add(open);
        // Con el editor delante y no desde aqui: uno de Forge o de internet no
        // se puede guardar en su sitio, y alli ya se guarda una copia.
        if (onDeckArt != null && !where.isLimited() && !where.poolInSideboard() && !where.allowsMissing()) {
            final javafx.scene.control.MenuItem art = new javafx.scene.control.MenuItem(
                    NeoText.get("deckArt.title") + "\u2026");
            art.setId("deck-more-art");
            art.setOnAction(e -> onDeckArt.edit(deck, where));
            menu.getItems().add(art);
        }
        if (canRename(deck)) {
            final javafx.scene.control.MenuItem rename = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.rename") + "\u2026");
            rename.setOnAction(e -> askRename(deck));
            menu.getItems().add(rename);
        }
        if (canDuplicate(deck)) {
            final javafx.scene.control.MenuItem dup = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.duplicate") + "\u2026");
            dup.setOnAction(e -> askDuplicate(deck));
            menu.getItems().add(dup);
        }
        if (canRename(deck)) {
            final javafx.scene.control.MenuItem notes = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.notes") + "\u2026");
            notes.setOnAction(e -> askNotes(deck));
            menu.getItems().add(notes);
        }
        if (onStatistics != null) {
            final javafx.scene.control.MenuItem stats = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.statistics") + "\u2026");
            stats.setOnAction(e -> onStatistics.accept(
                    forge.neo.stats.DeckIdentity.of(deck, format.name())));
            menu.getItems().add(stats);
        }
        if (canCompare(deck)) {
            final javafx.scene.control.MenuItem compare = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.compare") + "\u2026");
            compare.setOnAction(e -> askCompare(deck));
            menu.getItems().add(compare);
        }
        if (forge.neo.deck.DeckCollections.isSupported(format)) {
            // Que la IA no lo saque al azar. Tambien en los de Forge y los de
            // internet, que son los que mas se repiten.
            final boolean banned = forge.neo.deck.RivalDecks.banned(format, deck);
            final javafx.scene.control.MenuItem ban = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.rivalBan") + (banned ? "  \u2713" : ""));
            ban.setId("deck-rival-ban");
            ban.setOnAction(e -> {
                forge.neo.deck.RivalDecks.ban(format, deck.getName(), !banned);
                fillGrid();
            });
            menu.getItems().add(ban);
        }
        final forge.neo.deck.DeckRecord record = forge.neo.deck.DeckRecord.shown(format, deck.getName());
        if (record != null) {
            final javafx.scene.control.MenuItem reset = new javafx.scene.control.MenuItem(
                    NeoText.get("deck.record.reset") + "\u2026");
            reset.setId("deck-record-reset");
            reset.setOnAction(e -> confirmResetRecord(deck, record));
            menu.getItems().add(reset);
        }
        menu.show(anchor, javafx.geometry.Side.BOTTOM, 0, 4);
        return menu;
    }

    /** Poner a cero el record no se deshace: pregunta (principio 6). */
    private void confirmResetRecord(final Deck deck, final forge.neo.deck.DeckRecord record) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(NeoText.get("deck.record.reset"),
                deck.getName() + "\n" + NeoText.get("deck.record.tip", record.won(), record.lost()),
                java.util.List.of(NeoText.get("deck.record.reset.yes"), NeoText.get("common.cancel")), 1,
                choice -> {
                    overlay.hide();
                    if (choice != null && choice == 0) {
                        forge.neo.deck.DeckRecord.clear(format, deck.getName());
                        fillGrid();
                    }
                }));
    }

    /** Si hay con que compararlo: cualquier mazo, mientras haya otro (DeckDiffView). */
    private boolean canCompare(final Deck deck) {
        return deck != null && decks.size() > 1;
    }

    /**
     * COMPARAR CON OTRO MAZO (Discord, 18-12-2026): se elige el segundo con el
     * selector de siempre (los tuyos, colecciones, de Forge y de internet) y se
     * ve que sale y que entra. Es una consulta: no toca ninguno de los dos.
     */
    private void askCompare(final Deck deck) {
        final DeckPickerDialog chooser = new DeckPickerDialog(
                NeoText.get("deck.compare.pick", deck.getName()), mine, stock, tileWidth * 0.72,
                other -> showCompare(deck, other),
                overlay::hide);
        chooser.setCollections(collections);
        chooser.setNetDecks(net);
        chooser.pickOnly();
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(chooser);
    }

    private void showCompare(final Deck deck, final Deck other) {
        if (other == null) {
            overlay.hide();
            return;
        }
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new DeckDiffView(deck, other, overlay::hide));
    }

    private void askDuplicate(final Deck deck) {
        final boolean own = isOwn(deck);
        final String in = own ? collectionOf(deck) : null;
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(TextDialog.line(NeoText.get("deck.duplicate.title"),
                NeoText.get(own ? "deck.duplicate.hint" : "deck.duplicate.hintStock"),
                forge.neo.deck.DeckCollections.duplicateName(format, in, own, deck), name -> {
                    overlay.hide();
                    duplicateDeck(deck, name);
                }, overlay::hide));
    }

    /**
     * Una copia en el mismo sitio ({@code DeckCollections.duplicateDeck}), o
     * en "Mis mazos" si el original es de Forge, y la deja elegida.
     */
    private void duplicateDeck(final Deck deck, final String name) {
        final String to = name == null ? "" : name.trim();
        if (to.isEmpty()) {
            return;
        }
        final boolean own = isOwn(deck);
        final String in = own ? collectionOf(deck) : null;
        final String problem = forge.neo.deck.DeckCollections.duplicateDeck(format, in, own, deck, to);
        if (problem != null) {
            showProblem(NeoText.get(problem, to));
            return;
        }
        final forge.util.storage.IStorage<Deck> store = in == null
                ? format.storage() : forge.neo.deck.DeckCollections.storage(format, in);
        final Deck copy = store == null ? null : store.get(to);
        if (copy == null) {
            return;
        }
        if (in != null && collections.get(in) != null) {
            collections.get(in).add(copy);
        } else {
            mine.add(copy);
        }
        decks.add(copy);
        if (!own && showing != Tab.MINE) {
            // La copia de uno de Forge va a "Mis mazos": se va alli a verla.
            showing = Tab.MINE;
            collection = null;
            rebuildTabRow();
            pager.reset();
        }
        selected = copy;
        retitleTabs();
        fillGrid();
        Toast.show(NeoText.get("deck.duplicate.done", to));
    }

    private void askNotes(final Deck deck) {
        overlay.setOnBackgroundClick(null);
        overlay.show(TextDialog.notes(NeoText.get("deck.notes.title", deck.getName()),
                NeoText.get("deck.notes.hint"), forge.neo.deck.DeckNotes.of(deck), text -> {
                    overlay.hide();
                    saveNotes(deck, text);
                }, overlay::hide));
    }

    private void saveNotes(final Deck deck, final String text) {
        final String problem = forge.neo.deck.DeckCollections.saveNotes(format, collectionOf(deck), deck, text);
        if (problem != null) {
            showProblem(NeoText.get(problem, deck.getName()));
            return;
        }
        fillGrid();
    }

    /** Ver -Dneo.home.renameDragAt. */
    private void dragOutOfRenameTest() {
        final javafx.scene.Scene scene = getScene();
        final javafx.scene.Node field = overlay.lookup(".text-field");
        if (scene == null || field == null) {
            System.out.println("[renombrar] no hay campo de texto");
            return;
        }
        final javafx.geometry.Bounds b = field.localToScene(field.getBoundsInLocal());
        final javafx.geometry.Point2D a = new javafx.geometry.Point2D(b.getMaxX() - 6, b.getCenterY());
        final javafx.geometry.Point2D out = new javafx.geometry.Point2D(8, b.getCenterY());
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_MOVED, a, false);
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_PRESSED, a, true);
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_DRAGGED,
                new javafx.geometry.Point2D((a.getX() + out.getX()) / 2, a.getY()), true);
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_DRAGGED, out, true);
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_RELEASED, out, false);
        System.out.println("[renombrar] tras arrastrar fuera, el dialogo sigue: " + overlay.isShowing());
        // Y un clic de verdad en el fondo, que si lo tiene que cerrar.
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_PRESSED, out, true);
        testMouse(scene, javafx.scene.input.MouseEvent.MOUSE_RELEASED, out, false);
        System.out.println("[renombrar] tras un clic en el fondo, el dialogo sigue: " + overlay.isShowing());
    }

    /** Un evento de raton por la escena, como uno de verdad (la escena genera el clic). */
    private static void testMouse(final javafx.scene.Scene scene,
            final javafx.event.EventType<javafx.scene.input.MouseEvent> type,
            final javafx.geometry.Point2D p, final boolean down) {
        final javafx.stage.Window w = scene.getWindow();
        final boolean moved = type == javafx.scene.input.MouseEvent.MOUSE_MOVED;
        final javafx.scene.input.MouseEvent e = new javafx.scene.input.MouseEvent(type, p.getX(), p.getY(),
                w.getX() + scene.getX() + p.getX(), w.getY() + scene.getY() + p.getY(),
                moved ? javafx.scene.input.MouseButton.NONE : javafx.scene.input.MouseButton.PRIMARY,
                moved ? 0 : 1, false, false, false, false, down, false, false, false, false, false, null);
        try {
            final java.lang.reflect.Method process = javafx.scene.Scene.class
                    .getDeclaredMethod("processMouseEvent", javafx.scene.input.MouseEvent.class);
            process.setAccessible(true);
            process.invoke(scene, e);
        } catch (final ReflectiveOperationException ex) {
            System.out.println("[renombrar] no puedo simular el raton: " + ex);
        }
    }

    private void askRename(final Deck deck) {
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(TextDialog.line(NeoText.get("deck.name.title"), NeoText.get("deck.name.hint"),
                deck.getName(), name -> {
                    overlay.hide();
                    renameDeck(deck, name);
                }, overlay::hide));
    }

    /**
     * Le cambia el nombre en su sitio ({@code DeckCollections.renameDeck}: el
     * mismo almacen, la marca de bracket con el, y sin pisar otro mazo) y
     * pone el renombrado en las listas en lugar del viejo.
     */
    private void renameDeck(final Deck deck, final String name) {
        final String to = name == null ? "" : name.trim();
        final String from = deck.getName();
        if (to.isEmpty() || to.equals(from)) {
            return;
        }
        final String in = collectionOf(deck);
        final String problem = forge.neo.deck.DeckCollections.renameDeck(format, in, deck, to);
        if (problem != null) {
            showProblem(NeoText.get(problem, to));
            return;
        }
        final forge.util.storage.IStorage<Deck> store = in == null
                ? format.storage() : forge.neo.deck.DeckCollections.storage(format, in);
        final Deck renamed = store == null ? null : store.get(to);
        if (renamed == null) {
            return;
        }
        // Las listas, por objeto (Deck.equals compara el NOMBRE).
        if (in != null && collections.get(in) != null) {
            collections.get(in).removeIf(d -> d == deck);
            collections.get(in).add(renamed);
        } else {
            mine.removeIf(d -> d == deck);
            mine.add(renamed);
        }
        decks.removeIf(d -> d == deck);
        decks.add(renamed);
        selected = renamed;
        retitleTabs();
        fillGrid();
    }

    private boolean isNet(final Deck deck) {
        return net.stream().anyMatch(d -> d == deck);
    }

    private void confirmDelete(final Deck deck) {
        final boolean event = format == forge.neo.match.NeoFormat.DRAFT
                || format == forge.neo.match.NeoFormat.SELLADO;
        final boolean fromNet = isNet(deck);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(new ConfirmDialog(
                NeoText.get("deck.delete.ask"),
                NeoText.get(fromNet ? "deck.delete.net" : event ? "deck.delete.event" : "deck.delete.detail",
                        deck.getName()),
                java.util.List.of(NeoText.get("deck.delete.yes"), NeoText.get("common.cancel")), 1,
                choice -> {
                    overlay.hide();
                    if (choice == null || choice != 0) {
                        return;
                    }
                    final String in = fromNet ? null : collectionOf(deck);
                    if (fromNet) {
                        if (!forge.neo.deck.NetDecks.delete(format.getGameType(), deck)) {
                            showProblem(NeoText.get("deck.delete.netError", deck.getName()));
                            return;
                        }
                    } else if (in != null) {
                        final forge.util.storage.IStorage<Deck> s =
                                forge.neo.deck.DeckCollections.storage(format, in);
                        if (s == null) {
                            return;
                        }
                        s.delete(deck.getName());
                        if (s.contains(deck.getName())) {
                            return;
                        }
                        collections.get(in).removeIf(d -> d == deck);
                        forge.neo.deck.DeckRecord.clear(format, deck.getName());
                    } else if (!format.delete(deck)) {
                        return;
                    } else {
                        mine.removeIf(d -> d == deck);
                    }
                    // Por objeto, como todo lo de arriba: Deck.equals compara
                    // el NOMBRE, y borrar tu "Abzan Armor [TDC] [2025]" se
                    // llevaba de la pestanya de Forge el preconstruido que se
                    // llama igual.
                    decks.removeIf(d -> d == deck);
                    stock.removeIf(d -> d == deck);
                    net.removeIf(d -> d == deck);
                    if (deck == selected) {
                        selected = null;
                    }
                    retitleTabs();
                    fillGrid();
                }));
    }

    /** Los contadores de las pestanyas, despues de borrar. */
    private void retitleTabs() {
        final Button mineTab = tabButtons.get(Tab.MINE);
        if (mineTab != null) {
            mineTab.setText(NeoText.get("home.tab.mine", mine.size()));
        }
        final Button stockTab = tabButtons.get(Tab.STOCK);
        if (stockTab != null) {
            stockTab.setText(NeoText.get("home.tab.stock", stock.size()));
        }
        final Button netTab = tabButtons.get(Tab.NET);
        if (netTab != null) {
            netTab.setText(NeoText.get("home.tab.net", net.size()));
        }
        for (final java.util.Map.Entry<String, Button> e : collectionButtons.entrySet()) {
            final List<Deck> in = collections.get(e.getKey());
            e.getValue().setText(NeoText.get("home.tab.collection", e.getKey(),
                    in == null ? 0 : in.size()));
        }
    }

    /** Busca por nombre de mazo y tambien por el de su comandante. */
    private static boolean matches(final Deck deck, final String q) {
        if (deck.getName().toLowerCase(java.util.Locale.ROOT).contains(q)) {
            return true;
        }
        final PaperCard face = DeckTile.commanderOf(deck);
        return face != null
                && (face.getName().toLowerCase(java.util.Locale.ROOT).contains(q)
                    || forge.neo.card.CardText.nameOf(face)
                            .toLowerCase(java.util.Locale.ROOT).contains(q))
                || matchesEra(deck, q);
    }

    /**
     * La expansion del mazo: codigo, nombre y anyo (Discord, 13-10-2026: buscar
     * por "TDC" o por "2025"). Los preconstruidos de Forge ya lo llevan en el
     * nombre ("[TDC] [2025]"); esto lo extiende a los demas y al nombre largo
     * de la expansion. Ver {@link forge.neo.deck.DeckEra}.
     */
    static boolean matchesEra(final Deck deck, final String q) {
        final forge.card.CardEdition era = forge.neo.deck.DeckEra.eraOf(deck);
        if (era == null) {
            return false;
        }
        final String year = era.getDate() == null ? ""
                : new java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT).format(era.getDate());
        return era.getCode().toLowerCase(java.util.Locale.ROOT).contains(q)
                || era.getName().toLowerCase(java.util.Locale.ROOT).contains(q)
                || year.equals(q);
    }

    private Region footer(final StartHandler onStart) {
        summary.getStyleClass().add("home-summary");

        // Las opciones BAJAN a otra linea si no caben. En una fila fija, con
        // tres rivales el pie era mas ancho que la ventana a 1080p y se comia
        // los dos lados de la pantalla, el boton de Jugar incluido.
        final javafx.scene.layout.FlowPane options = new javafx.scene.layout.FlowPane(30, 8,
                choice(NeoText.get("home.opponents"), new String[] {"1", "2", "3"},
                        String.valueOf(opponents),
                        v -> {
                            opponents = Integer.parseInt(v);
                            NeoSettings.setOpponents(format, opponents);
                            resizeTeams();
                            showArchenemyChoice();
                            showTwoHeadedChoice();
                            rebuildOpponentRow();
                            updateSummary();
                        }),
                choice(NeoText.get("home.ai"), aiRows(java.util.Arrays.asList(AI_PROFILES)), aiProfile,
                        v -> {
                            aiProfile = v;
                            NeoSettings.set(NeoSettings.AI_PROFILE, v);
                            updateSummary();
                        }),
                // Al mejor de 1, de 3 o de 5, como el "Games per match" del
                // lobby de Forge (Discord, 19-10 y 01-11-2026). Se recuerda por formato.
                choice(NeoText.get("home.match"),
                        new String[] {NeoText.get("home.bo1"), NeoText.get("home.bo3"),
                                NeoText.get("home.bo5")},
                        NeoText.get("home.bo" + NeoSettings.bestOf(format)),
                        v -> {
                            NeoSettings.setBestOf(format, NeoText.get("home.bo5").equals(v) ? 5
                                    : NeoText.get("home.bo3").equals(v) ? 3 : 1);
                            updateSummary();
                        }),
                bracketLimitChoice(),
                variantChoice(),
                scaleChoice());
        options.setAlignment(Pos.CENTER_LEFT);
        options.setMinWidth(0);
        options.setPrefWrapLength(UiScale.px(2400));
        HBox.setHgrow(options, Priority.ALWAYS);

        unshrinkable(play).getStyleClass().addAll("btn-primary", "btn-play");
        play.setOnAction(e -> launch(onStart, false));

        final Button watch = new Button(NeoText.get("home.watch"));
        unshrinkable(watch).getStyleClass().add("btn-secondary");
        watch.setOnAction(e -> launch(onStart, true));
        watchButton = watch;

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);

        final Button back = new Button(NeoText.get("common.back"));
        unshrinkable(back).getStyleClass().add("btn-secondary");
        back.setOnAction(e -> onBack.run());

        final HBox row = new HBox(20, options, gap, back, watch, play);
        row.setAlignment(Pos.CENTER_LEFT);

        opponentRow = opponentRow();
        rebuildOpponentRow();

        final VBox box = new VBox(10, summary, opponentRow, row);
        box.getStyleClass().add("home-footer");
        box.setPadding(new Insets(16, 30, 22, 30));
        return box;
    }

    /**
     * Un boton por rival: con que mazo juega cada uno.
     *
     * <p>Se clica y sale la lista de mazos del formato, con los preconstruidos
     * de Forge incluidos. "Al azar" deja que la pantalla elija uno distinto para
     * cada rival, que es lo que se quiere casi siempre.
     */
    private Region opponentRow() {
        // Una FlowPane y no una HBox: si no cabe, BAJA a una segunda linea
        // (Discord, 15-10-2026, Steam Deck a 1280x800 y escala 130%: con tres
        // rivales y nombres de mazo largos la HBox no encogia - sus botones no
        // bajan de su texto - y empujaba JUGAR fuera de la pantalla). Como la
        // fila de opciones de debajo, que ya era una FlowPane por lo mismo.
        final FlowPane row = new FlowPane(6, 6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setMinWidth(0);
        return row;
    }

    private void rebuildOpponentRow() {
        if (opponentRow == null) {
            return;
        }
        final javafx.scene.layout.Pane row = (javafx.scene.layout.Pane) opponentRow;
        row.getChildren().clear();
        opponentButtons.clear();
        teamBoxes.clear();

        while (opponentDecks.size() < opponents) {
            opponentDecks.add(null);
        }

        // Con que comandante juegas (Forge #12052): lo primero de la fila, que
        // es lo que va con TU mazo. Solo en formatos con comandante.
        commanderButton = null;
        if (forge.neo.deck.CommanderChoice.applies(format.getGameType())) {
            commanderButton = new Button();
            commanderButton.setId("home-commander");
            commanderButton.getStyleClass().add("segment");
            commanderButton.setMinWidth(UiScale.px(140));
            // Con tope: "Commander: Tymna the Weaver + Thrasios..." no tiene
            // limite y era lo mas ancho de la fila. Lo que no cabe acaba en
            // "..." y se lee entero en su tooltip (refreshCommander).
            commanderButton.setMaxWidth(UiScale.px(300));
            commanderButton.setOnAction(e -> pickCommander(-1));
            final Region sep = new Region();
            sep.setMinWidth(14);
            row.getChildren().addAll(commanderButton, sep);
            refreshCommander();
        }

        // Con un solo rival no hay equipos que hacer: tu y el, uno contra uno,
        // y la fila se queda como estaba antes de que hubiera equipos.
        final boolean withTeams = opponents > 1;
        if (withTeams) {
            // Tu asiento tambien lleva su "Equipo", como en el lobby de Forge.
            final Label you = new Label(NeoText.get("home.you"));
            you.getStyleClass().add("caption");
            row.getChildren().add(seat(you, teamBox(0)));
        }

        opponentCaption = new Label();
        opponentCaption.getStyleClass().add("caption");
        row.getChildren().add(opponentCaption);

        for (int i = 0; i < opponents; i++) {
            final int index = i;
            final Button b = new Button();
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setOnAction(e -> pickOpponentDeck(index));
            opponentButtons.add(b);
            final HBox who = rivalCommanderButton(index) == null ? new HBox(2, b)
                    : new HBox(2, b, rivalCommanderButton(index));
            who.getChildren().add(seatKindButton(index));
            who.setAlignment(Pos.CENTER_LEFT);
            row.getChildren().add(withTeams ? seat(who, teamBox(i + 1)) : who);
        }
        shuffleBox = opponents > 1 ? shuffleBox() : null;
        if (shuffleBox != null) {
            row.getChildren().add(shuffleBox);
        }
        refreshOpponentLabels();
    }

    /** Barajar los asientos: el boton y la casilla. null con un solo rival. */
    private HBox shuffleBox;

    /**
     * BARAJAR quien se sienta donde (Discord, 25-12-2026): los mismos mazos en
     * otro orden de turnos, sin ir cambiandolos a mano. El boton lo hace ahora y
     * la casilla en cada partida. Solo se ve si cambiaria algo: con todos los
     * rivales al azar ya sale otro orden solo. Ver forge.neo.match.SeatShuffle.
     */
    private HBox shuffleBox() {
        final Button now = new Button(NeoText.get("home.shuffle"));
        now.setId("home-shuffle");
        now.getStyleClass().add("segment");
        now.setMinWidth(Region.USE_PREF_SIZE);
        now.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.shuffle.tip")));
        now.setOnAction(e -> shuffleSeats());

        final Button each = new Button(NeoText.get("home.shuffle.each"));
        each.getStyleClass().add("segment");
        each.setMinWidth(Region.USE_PREF_SIZE);
        each.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.shuffle.each.tip")));
        final Runnable paint = () -> each.pseudoClassStateChanged(
                javafx.css.PseudoClass.getPseudoClass("selected"), forge.neo.match.SeatShuffle.eachGame());
        paint.run();
        each.setOnAction(e -> {
            forge.neo.match.SeatShuffle.setEachGame(!forge.neo.match.SeatShuffle.eachGame());
            paint.run();
        });

        final HBox box = new HBox(2, now, each);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    /** Lo elegido para cada rival: su mazo (con su comandante), su lista o null = al azar. */
    private List<Object> rivalChoices() {
        final List<Object> out = new ArrayList<>();
        for (int i = 0; i < opponents; i++) {
            final Deck d = i < opponentDecks.size() ? opponentDecks.get(i) : null;
            final List<PaperCard> who = opponentCommanders.get(i);
            out.add(d == null ? opponentPools.get(i) : who == null ? d : List.of(d, who));
        }
        return out;
    }

    private int[] seatTeams() {
        return forge.neo.match.SeatShuffle.teamsFor(format, opponents, teams);
    }

    private void shuffleSeats() {
        final int[] from = forge.neo.match.SeatShuffle.different(rivalChoices(), seatTeams(),
                forge.neo.look.RivalSetup::isHuman);
        final List<Deck> wasDecks = new ArrayList<>(opponentDecks);
        final java.util.Map<Integer, String> wasPools = new java.util.HashMap<>(opponentPools);
        final java.util.Map<Integer, List<PaperCard>> wasWho = new java.util.HashMap<>(opponentCommanders);
        for (int i = 0; i < from.length; i++) {
            opponentDecks.set(i, wasDecks.get(from[i]));
            opponentPools.remove(i);
            opponentCommanders.remove(i);
            if (wasPools.get(from[i]) != null) {
                opponentPools.put(i, wasPools.get(from[i]));
            }
            if (wasWho.get(from[i]) != null) {
                opponentCommanders.put(i, wasWho.get(from[i]));
            }
            saveRival(i);
        }
        // Las coronas llevan escrito el comandante de su mazo: se hacen otra vez.
        rivalCommanderButtons.clear();
        rebuildOpponentRow();
        updateSummary();
    }

    /** Solo pruebas ({@code -Dneo.home.shuffleAt=ms}): pulsa «Barajar». */
    public void fireShuffle() {
        if (shuffleBox != null && shuffleBox.isVisible()) {
            ((Button) shuffleBox.getChildren().get(0)).fire();
        }
        System.out.println("[asientos] rivales: " + rivalChoices());
    }

    /**
     * La corona junto al mazo de un rival: con que comandante juega. Solo si
     * se le ha fijado un mazo (al azar no hay mazo que mirar todavia) y el
     * formato lleva comandante. Se crea una vez por asiento y se reutiliza.
     */
    private Button rivalCommanderButton(final int index) {
        final Deck d = index < opponentDecks.size() ? opponentDecks.get(index) : null;
        if (d == null || !forge.neo.deck.CommanderChoice.applies(format.getGameType())
                || d.getCommanders().isEmpty()) {
            rivalCommanderButtons.remove(index);
            return null;
        }
        return rivalCommanderButtons.computeIfAbsent(index, i -> {
            final Button b = new Button(NeoText.get("commander.pick.short"));
            b.getStyleClass().addAll("segment", "rival-commander");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setTooltip(new javafx.scene.control.Tooltip(
                    NeoText.get("commander.pick.rivalTip", i + 1, commanderNames(d, opponentCommanders.get(i)))));
            b.setOnAction(e -> pickCommander(i));
            return b;
        });
    }

    private final java.util.Map<Integer, Button> rivalCommanderButtons = new java.util.HashMap<>();

    /**
     * IA o PERSONA en este asiento (hot seat, itch.io 04-10-2026: <i>"Forge
     * allows for setting up all players in a match to human - switch from AI to
     * human during game setup"</i>). Una persona juega ese mazo en este mismo
     * ordenador: la mesa se gira hacia quien tenga que decidir, con una cortina
     * para no verle la mano al otro. Se recuerda (RivalSetup.HUMANS).
     */
    private Button seatKindButton(final int index) {
        final Button b = new Button();
        b.getStyleClass().addAll("segment", "seat-kind");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.seat.tip")));
        final Runnable paint = () -> {
            final boolean human = forge.neo.look.RivalSetup.isHuman(index);
            b.setText(NeoText.get(human ? "home.seat.human" : "home.seat.ai"));
            b.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), human);
        };
        paint.run();
        b.setOnAction(e -> {
            forge.neo.look.RivalSetup.setHuman(index, !forge.neo.look.RivalSetup.isHuman(index));
            paint.run();
            // Una persona no pierde su mazo al barajar: puede que ya no haya con quien.
            refreshOpponentLabels();
            updateSummary();
        });
        return b;
    }

    /** Tu mazo tal y como se va a jugar: con el comandante elegido, si hay. */
    private Deck effectiveDeck() {
        if (selected == null || !forge.neo.deck.CommanderChoice.applies(format.getGameType())) {
            return selected;
        }
        return forge.neo.deck.CommanderChoice.apply(selected,
                forge.neo.deck.CommanderChoice.remembered(selected, format.getGameType().getDeckFormat()));
    }

    /** "Atraxa" o "Tymna + Thrasios", traducidos: quien lleva el mazo ahora. */
    private static String commanderNames(final Deck deck, final List<PaperCard> pick) {
        final List<PaperCard> who = pick != null ? pick : deck.getCommanders();
        final List<String> names = new ArrayList<>();
        for (final PaperCard c : who) {
            names.add(forge.neo.card.CardText.nameOf(c));
        }
        return String.join(" + ", names);
    }

    /**
     * Pone el texto del boton de tu comandante y lo habilita si hay a quien
     * elegir. Eso lo sabe el motor mirando cada carta del mazo, asi que se
     * pregunta en otro hilo la primera vez y se guarda por mazo.
     */
    private void refreshCommander() {
        final Button b = commanderButton;
        if (b == null) {
            return;
        }
        final Deck deck = selected;
        if (deck == null || deck.getCommanders().isEmpty()) {
            b.setVisible(false);
            b.setManaged(false);
            return;
        }
        b.setVisible(true);
        b.setManaged(true);
        final forge.deck.DeckFormat df = format.getGameType().getDeckFormat();
        final List<PaperCard> pick = forge.neo.deck.CommanderChoice.remembered(deck, df);
        b.setText(NeoText.get("commander.pick.button", commanderNames(deck, pick)));
        final Boolean known = commanderChoices.get(deck);
        if (known != null) {
            b.setDisable(!known);
            // Con el nombre entero: el boton tiene tope y puede salir cortado.
            b.setTooltip(new javafx.scene.control.Tooltip(known ? b.getText() : NeoText.get("commander.pick.none")));
            return;
        }
        b.setDisable(true);
        final Thread t = new Thread(() -> {
            boolean has;
            try {
                has = forge.neo.deck.CommanderChoice.hasChoices(deck,
                        forge.neo.deck.CommanderChoice.options(deck, df), df);
            } catch (final RuntimeException e) {
                has = false;
            }
            final boolean result = has;
            javafx.application.Platform.runLater(() -> {
                commanderChoices.put(deck, result);
                if (selected == deck) {
                    refreshCommander();
                }
            });
        }, "neo-commander-choices");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Solo pruebas ({@code --pick-commander}): elige el mazo que contenga
     * {@code deckName} en el nombre (de los tuyos o de los de Forge) y abre el
     * dialogo de su comandante.
     */
    public void openCommanderPicker(final String deckName) {
        // -Dneo.commander.rivalDeck=X: ese mazo para el primer rival, para ver
        // su corona. Y si no se pide tu mazo, el dialogo que se abre es el suyo.
        final String rivalName = System.getProperty("neo.commander.rivalDeck");
        if (rivalName != null && !rivalName.isBlank()) {
            final String q = rivalName.toLowerCase(java.util.Locale.ROOT);
            for (final Deck d : decks) {
                if (d.getName().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    while (opponentDecks.isEmpty()) {
                        opponentDecks.add(null);
                    }
                    opponentDecks.set(0, d);
                    rebuildOpponentRow();
                    break;
                }
            }
            if (deckName == null || deckName.isBlank()) {
                if (!Boolean.getBoolean("neo.commander.noDialog")) {
                    pickCommander(0);
                }
                return;
            }
        }
        if (deckName != null && !deckName.isBlank()) {
            final String q = deckName.toLowerCase(java.util.Locale.ROOT);
            for (final Deck d : decks) {
                if (d.getName().toLowerCase(java.util.Locale.ROOT).contains(q)) {
                    select(d);
                    break;
                }
            }
        }
        if (!Boolean.getBoolean("neo.commander.noDialog")) {
            pickCommander(-1);
        }
    }

    /**
     * El dialogo de elegir comandante: -1 para tu mazo, o el asiento de un
     * rival. Lo elegido vale para la proxima partida; el mazo no se toca.
     */
    private void pickCommander(final int rival) {
        final Deck deck = rival < 0 ? selected
                : rival < opponentDecks.size() ? opponentDecks.get(rival) : null;
        if (deck == null) {
            return;
        }
        final forge.deck.DeckFormat df = format.getGameType().getDeckFormat();
        final List<PaperCard> current = rival < 0
                ? forge.neo.deck.CommanderChoice.remembered(deck, df) : opponentCommanders.get(rival);
        final CommanderPickDialog dialog = new CommanderPickDialog(deck, df,
                current == null ? deck.getCommanders() : current, tileWidth * 0.62,
                picked -> {
                    overlay.hide();
                    if (rival < 0) {
                        forge.neo.deck.CommanderChoice.remember(deck, df, picked);
                        refreshCommander();
                    } else {
                        if (forge.neo.deck.CommanderChoice.same(picked, deck.getCommanders())) {
                            opponentCommanders.remove(rival);
                        } else {
                            opponentCommanders.put(rival, picked);
                        }
                        rivalCommanderButtons.remove(rival);
                        rebuildOpponentRow();
                    }
                    updateSummary();
                },
                overlay::hide);
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(dialog);
    }

    /**
     * Lo de un asiento, junto: quien es (o con que mazo juega) y su equipo.
     * Van pegados porque son del mismo jugador; entre asientos queda el hueco
     * de la fila.
     */
    private static HBox seat(final javafx.scene.Node who,
                             final javafx.scene.control.ComboBox<Integer> team) {
        final Label caption = new Label(forge.util.Localizer.getInstance().getMessage("lblTeam"));
        caption.getStyleClass().add("caption");
        final HBox box = new HBox(4, who, caption, team);
        box.setAlignment(Pos.CENTER_LEFT);
        box.setPadding(new Insets(0, 8, 0, 0));
        return box;
    }

    /**
     * El desplegable de equipo del asiento {@code seat}: 1 a 8, como el de
     * Forge ({@code PlayerPanel.populateTeamsComboBoxes}). Se guarda en cuanto
     * se toca, igual que el resto de esta pantalla.
     */
    private javafx.scene.control.ComboBox<Integer> teamBox(final int seat) {
        final javafx.scene.control.ComboBox<Integer> box = new javafx.scene.control.ComboBox<>();
        box.getStyleClass().add("team-combo");
        for (int t = 1; t <= forge.neo.match.NeoTeams.MAX_TEAMS; t++) {
            box.getItems().add(t);
        }
        box.setValue(seat < teams.length ? teams[seat] + 1 : seat + 1);
        if (twoHeaded()) {
            // Two-Headed Giant reparte el: de dos en dos por asiento, como el
            // lobby de Forge. Se ensenya y no se toca (lo guardado se conserva
            // para cuando se apague).
            box.setValue(forge.neo.match.TwoHeadedGiant.teamOf(seat) + 1);
            box.setDisable(true);
        }
        box.setOnAction(e -> {
            final Integer picked = box.getValue();
            if (picked == null || seat >= teams.length) {
                return;
            }
            teams[seat] = picked - 1;
            NeoSettings.setTeams(format, forge.neo.match.NeoTeams.toSetting(teams));
            refreshOpponentLabels();
            updateSummary();
        });
        teamBoxes.add(box);
        return box;
    }

    private void refreshOpponentLabels() {
        for (int i = 0; i < opponentButtons.size(); i++) {
            final Deck d = i < opponentDecks.size() ? opponentDecks.get(i) : null;
            final String pool = d == null ? opponentPools.get(i) : null;
            // -Dneo.home.rivalLabel=X: ese nombre para todos los rivales, para
            // capturar la fila con nombres largos sin tener esos mazos.
            final String forced = System.getProperty("neo.home.rivalLabel");
            opponentButtons.get(i).setText(NeoText.get("home.aiDeck", i + 1,
                    forced != null && !forced.isBlank() ? shorten(forced)
                            : d != null ? shorten(d.getName())
                            : pool != null ? NeoText.get("home.randomFrom", shorten(poolName(pool)))
                            : NeoText.get("home.random")));
        }
        if (shuffleBox != null) {
            final boolean useful = forge.neo.match.SeatShuffle.canChange(rivalChoices(), seatTeams(),
                    forge.neo.look.RivalSetup::isHuman);
            shuffleBox.setVisible(useful);
            shuffleBox.setManaged(useful);
        }
        if (opponentCaption != null) {
            // "Juegan contra ti" deja de ser verdad en cuanto hay alguien en
            // tu equipo.
            opponentCaption.setText(NeoText.get(hasTeams() ? "home.atTable" : "home.against"));
        }
    }

    /**
     * Ajusta los equipos al numero de rivales, conservando lo ya elegido. Un
     * asiento nuevo entra en su propio equipo, como en Forge.
     *
     * <p>Aqui NO se corrige un reparto de un solo equipo: a medio elegir es
     * normal pasar por ahi (Forge tampoco lo impide). Lo que se impide es
     * jugarlo — ver {@link #updateSummary}.
     */
    private void resizeTeams() {
        final int[] out = forge.neo.match.NeoTeams.freeForAll(opponents);
        for (int i = 0; i < out.length && i < teams.length; i++) {
            out[i] = teams[i];
        }
        teams = out;
        NeoSettings.setTeams(format, forge.neo.match.NeoTeams.toSetting(teams));
    }

    /** Si la partida va por equipos: alguien comparte equipo con alguien. */
    private boolean hasTeams() {
        return twoHeaded() || opponents > 1 && !forge.neo.match.NeoTeams.isFreeForAll(teams);
    }

    /** Si esta partida va a ser Two-Headed Giant: encendido, formato que vale y cuatro jugadores. */
    private boolean twoHeaded() {
        return forge.neo.match.TwoHeadedGiant.applies(NeoSettings.twoHeadedGiant(),
                format.getGameType(), opponents);
    }

    /** Si el reparto no se puede jugar: todos en el mismo equipo. */
    private boolean notEnoughTeams() {
        return !twoHeaded() && opponents > 1 && !forge.neo.match.NeoTeams.isEnoughTeams(teams);
    }

    /** Los nombres de los preconstruidos son largos; en un boton no caben. */
    private static String shorten(final String name) {
        return name.length() <= 22 ? name : name.substring(0, 21) + "\u2026";
    }

    /**
     * Elegir con que juega ese rival.
     *
     * <p>Se ensenya la misma rejilla visual que para tu propio mazo: la carta
     * del comandante, con pestanyas y buscador. Elegir el mazo del rival no
     * deberia sentirse distinto de elegir el tuyo.
     */
    public void openOpponentPicker(final int index, final boolean stockTab) {
        pickOpponentDeck(index);
        if (stockTab && picker != null) {
            picker.showStock();
        }
    }

    /**
     * Lo que se eligio para cada rival la ultima vez, en este formato (Discord,
     * 17-10-2026: <i>"retain AI random deck selection of a collection between
     * matches? It keeps resetting back to all decks"</i>). La pantalla se
     * rehace al volver de cada partida, y esto vivia solo en ella. Un mazo o
     * una coleccion que ya no existen vuelven a "al azar", sin aviso.
     */
    private void restoreRivals() {
        for (int i = 0; i < 3; i++) {
            final String saved = NeoSettings.rivalDeck(format, i);
            if (saved.startsWith("pool:")) {
                final String key = saved.substring(5);
                if (!key.startsWith("c:") || collections.containsKey(key.substring(2))) {
                    while (opponentDecks.size() <= i) {
                        opponentDecks.add(null);
                    }
                    opponentPools.put(i, key);
                }
            } else if (saved.startsWith("deck:")) {
                final String name = saved.substring(5);
                Deck d = findByName(decks, name);
                if (d == null) {
                    d = findByName(net, name);
                }
                if (d != null) {
                    while (opponentDecks.size() <= i) {
                        opponentDecks.add(null);
                    }
                    opponentDecks.set(i, d);
                }
            }
        }
    }

    /** Guarda lo elegido para ese rival, en cuanto se elige (ver {@link #restoreRivals}). */
    private void saveRival(final int index) {
        final String pool = opponentPools.get(index);
        final Deck d = index < opponentDecks.size() ? opponentDecks.get(index) : null;
        NeoSettings.setRivalDeck(format, index,
                pool != null ? "pool:" + pool : d != null ? "deck:" + d.getName() : "");
        NeoSettings.save();
    }

    private void pickOpponentDeck(final int index) {
        // "Los tuyos" del selector del rival: los SUELTOS. Los de las colecciones
        // van en su pestanya (setCollections), como en la pantalla de mazos.
        picker = new DeckPickerDialog(NeoText.get("home.pickRival", index + 1), mine, stock,
                tileWidth * 0.72,
                chosen -> {
                    overlay.hide();
                    while (opponentDecks.size() <= index) {
                        opponentDecks.add(null);
                    }
                    opponentDecks.set(index, chosen);
                    opponentPools.remove(index);
                    saveRival(index);
                    opponentCommanders.remove(index);
                    rivalCommanderButtons.remove(index);
                    rebuildOpponentRow();
                    refreshOpponentLabels();
                    updateSummary();
                },
                overlay::hide,
                format.isCommanderStyle() ? this::generateOpponentDeck : null);
        picker.setCollections(collections);
        picker.setNetDecks(net);
        // Al azar DE UNA LISTA: las mismas que tu propio "al azar" (Discord,
        // 08-10-2026: "only in X folder and such").
        final List<DeckPickerDialog.RandomPool> pools = new ArrayList<>();
        pools.add(new DeckPickerDialog.RandomPool("mine", poolName("mine"), mine.size()));
        pools.add(new DeckPickerDialog.RandomPool("stock", poolName("stock"), stock.size()));
        pools.add(new DeckPickerDialog.RandomPool("net", poolName("net"), net.size()));
        for (final java.util.Map.Entry<String, List<Deck>> e : collections.entrySet()) {
            pools.add(new DeckPickerDialog.RandomPool("c:" + e.getKey(), e.getKey(),
                    e.getValue() == null ? 0 : e.getValue().size()));
        }
        picker.setRandomFrom(pools, key -> {
            overlay.hide();
            while (opponentDecks.size() <= index) {
                opponentDecks.add(null);
            }
            opponentDecks.set(index, null);
            opponentPools.put(index, key);
            saveRival(index);
            opponentCommanders.remove(index);
            rivalCommanderButtons.remove(index);
            rebuildOpponentRow();
            refreshOpponentLabels();
            updateSummary();
        });
        overlay.setOnBackgroundClick(overlay::hide);
        overlay.show(picker);
    }

    /**
     * "Genérame uno" (la auditoría del motor, apartado B6): un mazo de verdad para un
     * comandante legal al azar, no un reparto entre los que ya tenías.
     *
     * <p>{@code DeckgenUtil.generateCommanderDeck} ya hace las dos cosas —
     * elegir el comandante Y montarle el mazo — así que no hay nada que
     * reinventar aquí. Ojo: esa llamada monta el mazo con
     * {@code isCardGen=false} (cartas de su identidad de color al azar,
     * recortadas por curva), NO con la matriz de sinergias de Forge — eso
     * solo lo hacen el "Generar mazo" del editor, la Quest y Ascenso.
     *
     * <p>Pasa por {@code GeneratedDecks}: el generador mete a veces Gleemox,
     * que ningun formato deja jugar, y la IA salia con ella.
     */
    private forge.deck.Deck generateOpponentDeck() {
        try {
            return forge.neo.custom.CustomEverywhere.intoDeck(
                    forge.neo.deck.GeneratedDecks.commanderDeck(true, format.getGameType()),
                    format.getGameType().getDeckFormat());
        } catch (final RuntimeException e) {
            return null;
        }
    }

    private DeckPickerDialog picker;

    /**
     * Empieza la partida y deja la pantalla como esta para la proxima vez.
     *
     * <p>Se guarda TODO lo elegido, no solo lo que se haya tocado: asi el
     * fichero de ajustes refleja siempre con que se jugo la ultima vez, aunque
     * el jugador no cambiara nada.
     */
    private void launch(final StartHandler onStart, final boolean watch) {
        // Todos en el mismo equipo: JUGAR ya esta apagado (updateSummary), pero
        // VER no, y con un solo equipo el motor da la partida por acabada
        // antes de empezar.
        if (selected == null && randomFrom != null && !notEnoughTeams()) {
            // Al azar: se sortea ahora, solo entre los que se pueden jugar.
            final Deck drawn = drawRandom();
            if (drawn == null) {
                summary.setText(NeoText.get("home.random.noneLegal", randomPoolName()));
                summary.pseudoClassStateChanged(INVALID, true);
                play.setDisable(true);
                return;
            }
            NeoSettings.setOpponents(format, opponents);
            NeoSettings.set(NeoSettings.AI_PROFILE, aiProfile);
            NeoSettings.setTeams(format, forge.neo.match.NeoTeams.toSetting(teams));
            NeoSettings.save();
            System.out.println("[home] mazo al azar de " + randomPoolName() + ": " + drawn.getName());
            onStart.start(drawn, opponents, aiProfile, watch, resolvedOpponentDecks(),
                    hasTeams() ? teams.clone() : null);
            return;
        }
        if (selected == null || notEnoughTeams()) {
            return;
        }
        NeoSettings.set(NeoSettings.DECK, selected.getName());
        NeoSettings.setOpponents(format, opponents);
        NeoSettings.set(NeoSettings.AI_PROFILE, aiProfile);
        NeoSettings.setTeams(format, forge.neo.match.NeoTeams.toSetting(teams));
        NeoSettings.save();
        onStart.start(effectiveDeck(), opponents, aiProfile, watch, resolvedOpponentDecks(),
                hasTeams() ? teams.clone() : null);
    }

    /**
     * Los mazos de los rivales, con los "al azar" ya resueltos.
     *
     * <p>Se elige uno distinto para cada rival mientras haya de sobra: tres
     * rivales con el mismo mazo es justo lo que se queria evitar. Si no hay
     * suficientes mazos, se repite antes que dejar a alguien sin nada.
     */
    private List<Deck> resolvedOpponentDecks() {
        final List<Deck> out = new ArrayList<>();
        // La bolsa lleva TODOS los mazos siempre: lo unico que cambia con el
        // ajuste es el orden en que salen. Ver forge.neo.deck.DeckAge — de los
        // 505 preconstruidos de Estandar que trae Forge, 392 son de antes de
        // 2018, asi que un sorteo plano saca casi siempre un rival de hace
        // veinte anyos y con escaneos que a tamanyo de mesa no se leen.
        // Menos los que has marcado para que no les toquen (Discord, 24-12-2026:
        // "blacklist decks from the ai's random pool"). Sin ninguno marcado es
        // la misma lista. Solo el azar: elegido a mano sigue saliendo.
        final List<Deck> bag = forge.neo.deck.RivalDecks.allowedOrAll(format, decks);
        final List<Deck> pool = NeoSettings.getBool(NeoSettings.MODERN_RIVALS, true)
                ? forge.neo.deck.DeckAge.shuffleFavouringModern(bag, new java.util.Random())
                : new ArrayList<>(bag);
        if (!NeoSettings.getBool(NeoSettings.MODERN_RIVALS, true)) {
            java.util.Collections.shuffle(pool);
        }
        // Por bracket, si lo has pedido: los que encajan con tu mazo, delante
        // (forge.neo.deck.DeckBracket.rivalsFirst; nunca deja a nadie sin mazo).
        final Deck mine = effectiveDeck();
        final List<Deck> byBracket = forge.neo.deck.DeckBracket.rivalsFirst(format, pool, mine);
        // Los que no son legales (un mazo tuyo a medio hacer, sin tierras),
        // detras: solo salen si no queda otro (Discord, 07-10-2026). Ver
        // forge.neo.deck.RivalDecks: mirando SOLO los que van saliendo
        // (firstFree), no la bolsa entera.
        final forge.game.GameType type = format.getGameType();
        final java.util.Map<Deck, Boolean> checked = new java.util.IdentityHashMap<>();
        final java.util.Set<String> used = new java.util.HashSet<>();
        // El tuyo y los elegidos a mano ya estan en la mesa: el azar no los
        // repite, ni por nombre ni por comandante (Discord, 31-12-2026).
        forge.neo.deck.RivalDecks.take(used, mine);
        for (int i = 0; i < Math.min(opponents, opponentDecks.size()); i++) {
            forge.neo.deck.RivalDecks.take(used, opponentDecks.get(i));
        }

        for (int i = 0; i < opponents; i++) {
            final Deck chosen = i < opponentDecks.size() ? opponentDecks.get(i) : null;
            if (chosen != null) {
                out.add(forge.neo.deck.CommanderChoice.apply(chosen, opponentCommanders.get(i)));
                continue;
            }
            // Al azar DE UNA LISTA (tus mazos, los de Forge, los de internet o
            // una coleccion): el sorteo, dentro de ella. Si se ha quedado vacia
            // (borrada, sin mazos o con todos marcados), cae al azar de siempre.
            final String poolKey = opponentPools.get(i);
            final List<Deck> fromPool = poolKey == null ? null
                    : forge.neo.deck.RivalDecks.allowed(format, poolOf(poolKey));
            if (fromPool != null && !fromPool.isEmpty()) {
                // Los de Forge, como el azar de siempre: los modernos antes si
                // el ajuste lo pide (ver DeckAge). Los tuyos, tal cual.
                final boolean modernFirst = "stock".equals(poolKey)
                        && NeoSettings.getBool(NeoSettings.MODERN_RIVALS, true);
                final List<Deck> shuffled = modernFirst
                        ? forge.neo.deck.DeckAge.shuffleFavouringModern(fromPool, new java.util.Random())
                        : new ArrayList<>(fromPool);
                if (!modernFirst) {
                    java.util.Collections.shuffle(shuffled);
                }
                final Deck inPool = forge.neo.deck.RivalDecks.firstFree(
                        forge.neo.deck.DeckBracket.rivalsFirst(format, shuffled, mine), type, used, checked);
                out.add(inPool != null ? inPool : shuffled.get(0));
                continue;
            }
            Deck pick = forge.neo.deck.RivalDecks.firstFree(byBracket, type, used, checked);
            if (pick == null && !pool.isEmpty()) {
                // Mas rivales que mazos: se repite, de los que valen.
                final List<Deck> ready = new ArrayList<>();
                for (final Deck d : pool) {
                    if (forge.neo.deck.RivalDecks.ready(d, type)) {
                        ready.add(d);
                    }
                }
                final List<Deck> from = ready.isEmpty() ? pool : ready;
                pick = from.get(i % from.size());
            }
            // Duel Commander (03-12-2026): con su lista de prohibidas (Sol Ring)
            // casi ningun mazo de fabrica es legal, y el rival acababa con TU
            // mazo. Ahi, como el lobby de Forge (RandomDeckGenerator), uno
            // generado por Forge con las reglas del formato.
            if (format == forge.neo.match.NeoFormat.DUEL_COMMANDER
                    && (pick == null || (mine != null && mine.getName().equals(pick.getName())))) {
                final Deck generated = generatedDuelCommanderDeck();
                if (generated != null) {
                    pick = generated;
                }
            }
            out.add(pick);
        }
        return out;
    }

    /** Un mazo de Duel Commander generado por Forge para la IA, o null si falla. */
    private static Deck generatedDuelCommanderDeck() {
        try {
            // El de siempre (selector de rival, torneo, sala en red): Forge y limpio.
            return forge.neo.deck.GeneratedDecks.commanderDeck(true, forge.game.GameType.DuelCommander);
        } catch (final RuntimeException e) {
            System.err.println("[neo] Duel Commander: no se pudo generar un mazo para la IA: " + e);
            return null;
        }
    }

    /**
     * Fila de botones excluyentes.
     *
     * <p>Se prefiere a un desplegable porque las opciones son pocas y se ven
     * todas de golpe: no hay que abrir nada para saber que se puede elegir.
     */
    /**
     * <b>Planechase</b> (Discord, 08-10-2026): un boton que se enciende y se
     * apaga, y se recuerda. Solo en los formatos en que tiene sentido. Lo que
     * hace esta en {@code forge.neo.match.Planechase}.
     */
    private Region planechaseChoice() {
        final Button b = new Button(NeoText.get("home.planechase"));
        b.setId("home-planechase");
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.pseudoClassStateChanged(SELECTED, NeoSettings.planechase());
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.planechase.tip")));
        // Un mazo para todos (Discord, 09-10-2026): solo pinta algo con
        // Planechase puesto, asi que se apaga sin el.
        final Button shared = new Button(NeoText.get("home.planechase.shared"));
        shared.setId("home-planechase-shared");
        shared.getStyleClass().add("segment");
        shared.setMinWidth(Region.USE_PREF_SIZE);
        shared.pseudoClassStateChanged(SELECTED, NeoSettings.planechaseShared());
        shared.setDisable(!NeoSettings.planechase());
        shared.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.planechase.shared.tip")));
        shared.setOnAction(e -> {
            final boolean on = !NeoSettings.planechaseShared();
            NeoSettings.setBool(NeoSettings.PLANECHASE_SHARED, on);
            NeoSettings.save();
            shared.pseudoClassStateChanged(SELECTED, on);
        });
        b.setOnAction(e -> {
            final boolean on = !NeoSettings.planechase();
            NeoSettings.setBool(NeoSettings.PLANECHASE, on);
            NeoSettings.save();
            b.pseudoClassStateChanged(SELECTED, on);
            shared.setDisable(!on);
            if (on) {
                twoHeadedOff();
            }
        });
        planechaseButton = b;
        planechaseSharedButton = shared;
        final HBox buttons = new HBox(4, b, shared);
        buttons.setAlignment(Pos.CENTER_LEFT);
        return buttons;
    }

    /**
     * Las variantes, en UN bloque: Planechase en una fila y Archenemy debajo.
     * Cada una en su columna no cabia: el pie se hacia mas ancho que la
     * ventana a 1080p y el boton de Jugar se salia por la derecha.
     */
    private Region variantChoice() {
        final Label label = new Label(NeoText.get("home.variant"));
        label.getStyleClass().add("caption");
        final VBox box = new VBox(4, label, planechaseChoice(), archenemyChoice(), twoHeadedChoice());
        if (forge.neo.match.TinyLife.appliesTo(format)) {
            // El sitio de Two-Headed Giant, que en Tiny Leaders no sale.
            box.getChildren().add(tinyLifeChoice());
        }
        box.setAlignment(Pos.CENTER_LEFT);
        final boolean applies = forge.neo.match.Planechase.appliesTo(format.getGameType());
        box.setVisible(applies);
        box.setManaged(applies);
        return box;
    }

    /** Tiny Leaders a 20 vidas (Discord, 26-12-2026), solo en ese modo. Ver {@code forge.neo.match.TinyLife}. */
    private Region tinyLifeChoice() {
        final Button b = new Button(NeoText.get("home.tiny20"));
        b.setId("home-tiny20");
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.pseudoClassStateChanged(SELECTED, NeoSettings.tinyLife20());
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.tiny20.tip")));
        b.setOnAction(e -> {
            final boolean on = !NeoSettings.tinyLife20();
            NeoSettings.setBool(NeoSettings.TINY_LIFE_20, on);
            NeoSettings.save();
            b.pseudoClassStateChanged(SELECTED, on);
        });
        return b;
    }

    /**
     * <b>Archenemy</b> (Discord, 11-10-2026), como Planechase: el boton que lo
     * enciende y, al lado, quien es el archienemigo (tu, un rival al azar o
     * todos). Lo que hace esta en {@code forge.neo.match.Archenemy}.
     */
    private Region archenemyChoice() {
        final Button b = new Button(NeoText.get("home.archenemy"));
        b.setId("home-archenemy");
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.pseudoClassStateChanged(SELECTED, NeoSettings.archenemy());
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.archenemy.tip")));
        final List<Button> whoButtons = new ArrayList<>();
        final HBox buttons = new HBox(4, b);
        for (final forge.neo.match.Archenemy.Who w : forge.neo.match.Archenemy.Who.values()) {
            final Button wb = new Button(NeoText.get("home.archenemy." + w.id));
            wb.setId("home-archenemy-" + w.id);
            wb.getStyleClass().add("segment");
            wb.setMinWidth(Region.USE_PREF_SIZE);
            wb.pseudoClassStateChanged(SELECTED, NeoSettings.archenemyWho() == w);
            wb.setDisable(!NeoSettings.archenemy());
            wb.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.archenemy." + w.id + ".tip")));
            wb.setOnAction(e -> {
                NeoSettings.set(NeoSettings.ARCHENEMY_WHO, w.id);
                NeoSettings.save();
                for (final Button other : whoButtons) {
                    other.pseudoClassStateChanged(SELECTED, other == wb);
                }
            });
            whoButtons.add(wb);
            buttons.getChildren().add(wb);
        }
        b.setOnAction(e -> {
            final boolean on = !NeoSettings.archenemy();
            NeoSettings.setBool(NeoSettings.ARCHENEMY, on);
            NeoSettings.save();
            b.pseudoClassStateChanged(SELECTED, on);
            for (final Button wb : whoButtons) {
                wb.setDisable(!on);
            }
            if (on) {
                twoHeadedOff();
            }
        });
        archenemyButton = b;
        archenemyWhoButtons = whoButtons;
        buttons.setAlignment(Pos.CENTER_LEFT);
        archenemyRow = buttons;
        showArchenemyChoice();
        return buttons;
    }

    /**
     * <b>Two-Headed Giant</b> (itch.io, 16-11-2026), como Archenemy: un boton
     * que se enciende y se apaga, solo a cuatro. Va solo, como en el lobby de
     * Forge: encenderlo apaga Planechase y Archenemy, y al reves. Los equipos
     * los pone el (tu y el rival 1 contra los rivales 2 y 3), asi que los
     * desplegables de equipo se quedan fijos mientras esta puesto. Lo que hace
     * esta en {@code forge.neo.match.TwoHeadedGiant}.
     */
    private Region twoHeadedChoice() {
        final Button b = new Button(NeoText.get("home.2hg"));
        b.setId("home-2hg");
        b.getStyleClass().add("segment");
        b.setMinWidth(Region.USE_PREF_SIZE);
        b.pseudoClassStateChanged(SELECTED, NeoSettings.twoHeadedGiant());
        b.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("home.2hg.tip")));
        b.setOnAction(e -> {
            final boolean on = !NeoSettings.twoHeadedGiant();
            NeoSettings.setBool(NeoSettings.TWO_HEADED_GIANT, on);
            if (on) {
                NeoSettings.setBool(NeoSettings.PLANECHASE, false);
                NeoSettings.setBool(NeoSettings.ARCHENEMY, false);
            }
            NeoSettings.save();
            refreshVariantButtons();
            rebuildOpponentRow();
            updateSummary();
        });
        twoHeadedButton = b;
        final HBox row = new HBox(4, b);
        row.setAlignment(Pos.CENTER_LEFT);
        twoHeadedRow = row;
        showTwoHeadedChoice();
        return row;
    }

    private Button twoHeadedButton;
    private Region twoHeadedRow;
    private Button planechaseButton;
    private Button planechaseSharedButton;
    private Button archenemyButton;
    private List<Button> archenemyWhoButtons;

    /** Planechase o Archenemy encendidos: Two-Headed Giant no va con ellos. */
    private void twoHeadedOff() {
        if (!NeoSettings.twoHeadedGiant()) {
            return;
        }
        NeoSettings.setBool(NeoSettings.TWO_HEADED_GIANT, false);
        NeoSettings.save();
        refreshVariantButtons();
        rebuildOpponentRow();
        updateSummary();
    }

    /** Los botones de las variantes, segun lo guardado. */
    private void refreshVariantButtons() {
        if (twoHeadedButton != null) {
            twoHeadedButton.pseudoClassStateChanged(SELECTED, NeoSettings.twoHeadedGiant());
        }
        if (planechaseButton != null) {
            planechaseButton.pseudoClassStateChanged(SELECTED, NeoSettings.planechase());
            planechaseSharedButton.setDisable(!NeoSettings.planechase());
        }
        if (archenemyButton != null) {
            archenemyButton.pseudoClassStateChanged(SELECTED, NeoSettings.archenemy());
            for (final Button wb : archenemyWhoButtons) {
                wb.setDisable(!NeoSettings.archenemy());
            }
        }
    }

    /** Two-Headed Giant solo con tres rivales, y en los formatos en que vale. */
    private void showTwoHeadedChoice() {
        if (twoHeadedRow != null) {
            final boolean show = opponents == forge.neo.match.TwoHeadedGiant.OPPONENTS
                    && forge.neo.match.TwoHeadedGiant.appliesTo(format.getGameType());
            twoHeadedRow.setVisible(show);
            twoHeadedRow.setManaged(show);
        }
    }

    /** La fila de Archenemy, para esconderla en duelo ({@link #showArchenemyChoice}). */
    private Region archenemyRow;

    /**
     * Archenemy solo a CUATRO, tu y tres rivales (Ana, 12-10-2026: salia en
     * Estandar, que en Android es siempre un duelo, "y en commander 1vs1
     * tampoco"). Es uno contra un equipo, y se juega a cuatro. {@code NeoApp}
     * tampoco lo aplica con menos aunque se quedara encendido.
     */
    private void showArchenemyChoice() {
        if (archenemyRow != null) {
            archenemyRow.setVisible(opponents >= forge.neo.match.Archenemy.MIN_OPPONENTS);
            archenemyRow.setManaged(opponents >= forge.neo.match.Archenemy.MIN_OPPONENTS);
        }
    }

    /**
     * RIVALES AL AZAR POR BRACKET (Discord, 19-11-2026): cualquiera, como mucho
     * el tuyo, el mismo o como poco el tuyo. Un DESPLEGABLE con el rotulo
     * encima, detras de "Partida": como fila de cuatro botones echaba "Escala" a
     * una linea mas y le quitaba alto a los mazos, y al final de la fila de los
     * rivales la partia en dos. Asi es tan estrecho como las demas opciones y
     * cabe en la primera fila. Solo en Commander y similares.
     */
    private Region bracketLimitChoice() {
        if (!forge.neo.deck.DeckBracket.appliesTo(format)) {
            final Region none = new Region();
            none.setManaged(false);
            return none;
        }
        final forge.neo.deck.DeckBracket.Limit[] all = forge.neo.deck.DeckBracket.Limit.values();
        final javafx.scene.control.ComboBox<String> box = new javafx.scene.control.ComboBox<>();
        box.getStyleClass().add("team-combo");
        box.setId("home-bracket-limit");
        box.setMinWidth(Region.USE_PREF_SIZE);
        for (final forge.neo.deck.DeckBracket.Limit l : all) {
            box.getItems().add(l.label());
        }
        box.getSelectionModel().select(forge.neo.deck.DeckBracket.limit(format).ordinal());
        box.setOnAction(e -> {
            final int i = box.getSelectionModel().getSelectedIndex();
            if (i >= 0 && i < all.length) {
                forge.neo.deck.DeckBracket.setLimit(format, all[i]);
            }
        });
        box.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("bracket.limit.tip")));
        final Label caption = new Label(NeoText.get("bracket.limit"));
        caption.getStyleClass().add("caption");
        caption.setMinWidth(Region.USE_PREF_SIZE);
        final VBox v = new VBox(4, caption, box);
        v.setAlignment(Pos.TOP_LEFT);
        return v;
    }

    private Region choice(final String caption, final String[] values, final String current,
                          final Consumer<String> onPick) {
        return choice(caption, java.util.Collections.singletonList(java.util.Arrays.asList(values)),
                current, onPick);
    }

    /** Lo mismo, en varias filas que se eligen como una sola (ver {@link #aiRows}). */
    private Region choice(final String caption, final List<List<String>> rows, final String current,
                          final Consumer<String> onPick) {
        final Label label = new Label(caption);
        label.getStyleClass().add("caption");

        final VBox lines = new VBox(4);
        final List<Button> buttons = new ArrayList<>();
        for (final List<String> values : rows) {
            final HBox row = new HBox(4);
            for (final String value : values) {
                final Button b = new Button(LookScreen.aiLabel(value));
                b.getStyleClass().add("segment");
                // Sin esto, cuando la fila no cabe JavaFX encoge los botones por
                // debajo de su texto y lo corta con puntos suspensivos: salian
                // "Cautio...", "Reckl...", e incluso "A..." en la escala.
                b.setMinWidth(Region.USE_PREF_SIZE);
                b.pseudoClassStateChanged(SELECTED, value.equals(current));
                b.setOnAction(e -> {
                    for (final Button other : buttons) {
                        other.pseudoClassStateChanged(SELECTED, other == b);
                    }
                    onPick.accept(value);
                });
                buttons.add(b);
                row.getChildren().add(b);
            }
            lines.getChildren().add(row);
        }

        final VBox box = new VBox(4, label, lines);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    /**
     * Escala de la interfaz.
     *
     * <p>"Auto" la deduce de la altura de la ventana y es lo correcto casi
     * siempre; los valores fijos estan para pantallas con escalado raro de
     * Windows, donde el automatico se queda corto o se pasa.
     */
    private Region scaleChoice() {
        final Double saved = NeoSettings.getScale();
        final String current = saved == null ? "Auto"
                : String.format(java.util.Locale.ROOT, "%.0f%%", saved * 100);
        return choice(NeoText.get("home.scale"),
                new String[] {"Auto", "90%", "100%", "115%", "130%"}, current,
                v -> {
                    final Double scale = "Auto".equals(v) ? null
                            : Double.valueOf(Integer.parseInt(v.replace("%", "")) / 100.0);
                    UiScale.setOverride(scale);
                    NeoSettings.setScale(scale);
                    if (getScene() != null && getScene().getRoot() != null) {
                        getScene().getRoot().setStyle(UiScale.rootStyle(getScene().getHeight()));
                    }
                });
    }

    private static final javafx.css.PseudoClass SELECTED =
            javafx.css.PseudoClass.getPseudoClass("selected");

    // ---------------------------------------------------------------

    /** Un boton que nunca se encoge por debajo de su texto. */
    private static Button unshrinkable(final Button b) {
        b.setMinWidth(Region.USE_PREF_SIZE);
        return b;
    }

    private void select(final Deck deck) {
        this.selected = deck;
        for (final DeckTile tile : tiles) {
            tile.setSelected(tile.getDeck() == deck);
        }
        if (deck != null) {
            NeoSettings.set(NeoSettings.DECK, deck.getName());
            // Elegir un mazo es dejar de ir al azar.
            if (randomFrom != null) {
                randomFrom = null;
                NeoSettings.set(randomKey(), "");
                markRandom();
            }
        }
        edit.setDisable(deck == null);
        refreshUpdateLink();
        refreshCommander();
        // JUGAR lo habilita updateSummary, que es quien sabe si el mazo es legal.
        updateSummary();
    }

    /**
     * La linea de estado, que ademas decide si se puede jugar.
     *
     * <p>Un mazo a medias — montado en el deck builder y guardado sin terminar —
     * no se puede jugar, y hay que decirlo AQUI. Si no, se pulsa JUGAR y lo que
     * pasa es que el motor se queja en ingles o la partida sale rara, sin que
     * nadie explique que al mazo le faltan sesenta cartas.
     *
     * <p>Quien contesta si es jugable es el motor
     * ({@code DeckFormat.getDeckConformanceProblem}), no nosotros.
     */
    private void updateSummary() {
        if (selected == null && randomFrom != null) {
            final int n = randomPool().size();
            final boolean noTeams = notEnoughTeams();
            summary.setText(noTeams
                    ? forge.util.Localizer.getInstance().getMessage("lblNotEnoughTeams")
                    : NeoText.get("home.summary.random", format.getLabel(), randomPoolName(), n,
                            opponents + 1, LookScreen.aiSummary(aiProfile, opponents))
                            // Two-Headed Giant tambien con mazo al azar.
                            + (twoHeaded() ? "  \u00b7  " + NeoText.get("home.2hg") : ""));
            summary.pseudoClassStateChanged(INVALID, n == 0 || noTeams);
            play.setDisable(n == 0 || noTeams);
            return;
        }
        if (selected == null) {
            summary.setText(NeoText.get("home.noDecks"));
            play.setDisable(true);
            return;
        }

        String problem =
                forge.neo.deck.DeckProblem.translate(format.getGameType()
                        .getDeckFormat().getDeckConformanceProblem(effectiveDeck()));
        // Reglas de la casa (forge.neo.deck.HouseRules): un mazo ilegal A
        // PROPOSITO, marcado en el constructor, se juega con aviso. Sin la marca
        // se bloquea como siempre: nadie juega uno ilegal sin darse cuenta.
        final boolean houseRules = problem != null && format.allowsHouseRules()
                && forge.neo.deck.HouseRules.isOn(effectiveDeck());
        // Todos en el mismo equipo no se puede jugar, y se dice aqui con el
        // mismo texto con el que lo dice Forge al darle a empezar.
        if (problem == null && notEnoughTeams()) {
            problem = forge.util.Localizer.getInstance().getMessage("lblNotEnoughTeams");
        }

        if (problem == null && twoHeaded()) {
            summary.setText(NeoText.get("home.summary.2hg",
                    format.getLabel(), selected.getName(), DeckTile.totalCards(selected),
                    LookScreen.aiSummary(aiProfile, opponents)));
        } else if (problem == null && hasTeams()) {
            // "2 contra 2" en vez de "partida a 4": con equipos, lo que hay que
            // saber de un vistazo es como va el reparto. El tuyo primero.
            final java.util.Map<Integer, Integer> sizes = new java.util.LinkedHashMap<>();
            for (final int t : teams) {
                sizes.merge(t, 1, Integer::sum);
            }
            final StringBuilder split = new StringBuilder();
            for (final int n : sizes.values()) {
                if (split.length() > 0) {
                    split.append(NeoText.get("home.teams.vs"));
                }
                split.append(n);
            }
            summary.setText(NeoText.get("home.summary.teams",
                    format.getLabel(), selected.getName(), DeckTile.totalCards(selected),
                    split.toString(), LookScreen.aiSummary(aiProfile, opponents)));
        } else if (problem == null) {
            summary.setText(NeoText.get("home.summary",
                    format.getLabel(), selected.getName(), DeckTile.totalCards(selected),
                    opponents + 1, LookScreen.aiSummary(aiProfile, opponents)));
        } else if (houseRules) {
            summary.setText(NeoText.get("home.summary.houseRules",
                    format.getLabel(), selected.getName(), problem));
        } else {
            summary.setText(NeoText.get("home.summary.invalid",
                    format.getLabel(), selected.getName(), problem)
                    + (format.allowsHouseRules() ? "  ·  " + NeoText.get("home.houseRules.hint") : ""));
        }
        // Hot seat: que se vea que esta partida la juegan varias personas.
        if (problem == null || houseRules) {
            int people = 1;
            for (int i = 0; i < opponents; i++) {
                if (forge.neo.look.RivalSetup.isHuman(i)) {
                    people++;
                }
            }
            if (people > 1) {
                summary.setText(summary.getText() + "  ·  " + NeoText.get("home.seat.summary", people));
            }
            if (NeoSettings.bestOf(format) > 1) {
                summary.setText(summary.getText() + "  ·  "
                        + NeoText.get("home.bo" + NeoSettings.bestOf(format) + ".summary"));
            }
        }
        summary.pseudoClassStateChanged(INVALID, problem != null);
        play.setDisable(problem != null && !houseRules);
    }

    private static final javafx.css.PseudoClass INVALID =
            javafx.css.PseudoClass.getPseudoClass("invalid");

    /** Al encender o apagar las ganadas y perdidas en Ajustes, con la lista debajo. */
    public void refreshRecords() {
        if (!tiles.isEmpty()) {
            fillGrid();
        }
    }

    /** Vuelve a leer las imagenes que hayan llegado de Scryfall. */
    public void refreshArt() {
        for (final DeckTile tile : tiles) {
            tile.refresh();
        }
        if (picker != null && picker.getParent() != null) {
            picker.refreshArt();
        }
    }

    private static int clamp(final int v, final int lo, final int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

}
