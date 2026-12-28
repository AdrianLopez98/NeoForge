package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.model.CardBlock;
import forge.neo.draft.CubeOptions;
import forge.neo.draft.DraftSeed;
import forge.neo.draft.NeoSealed;
import forge.neo.draft.PackMix;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * De que van a ser los sobres del draft.
 *
 * <p>Hasta ahora no habia pregunta: se drafteaba con
 * {@code LimitedPoolType.Full}, o sea sobres <b>de todo Magic a la vez</b>
 * metidos en una plantilla generica. Reportado jugando: <i>"los sobres que se
 * abren llevan cartas de expansiones diferentes"</i>. Y es exactamente lo que
 * pasaba: en un mismo sobre salia una carta de 1994 y una de este anyo.
 *
 * <p>Un draft de verdad es de <b>un set</b>. Es lo que le da sentido a los
 * picks: el set tiene sus arquetipos, su curva y sus comunes buenas, y aprender
 * eso es la mitad del juego. El motor ya lo hacia — la GUI vieja pregunta por
 * bloque y por combinacion de sets — asi que aqui solo faltaba la pantalla.
 *
 * <p>Es la hermana de {@link SealedScreen}, a proposito: la pregunta es la
 * misma ("de que expansion") y conviene que se conteste igual, con una rejilla
 * y un buscador y no con una lista de 679 lineas.
 */
public class DraftSetupScreen extends BorderPane {

    private static final javafx.css.PseudoClass PICKED =
            javafx.css.PseudoClass.getPseudoClass("picked");
    private static final javafx.css.PseudoClass SELECTED =
            javafx.css.PseudoClass.getPseudoClass("selected");

    /** Que puede hacer el jugador aqui. */
    public interface Actions {
        /**
         * Empezar a abrir sobres.
         *
         * @param edition de que expansion, o {@code null} para el revoltijo de
         *                todas las cartas de Forge
         */
        void start(CardEdition edition);

        /**
         * Empezar un draft de cubo (la auditoría del motor, apartado C2).
         *
         * @param cubeName el nombre EXACTO de {@code CustomLimited.getName()}
         */
        void startCube(String cubeName);

        /** Un cubo con sus opciones: jugadores, Commander, sin basicas ({@link CubeOptions}). */
        default void startCube(final String cubeName, final CubeOptions options) {
            startCube(cubeName);
        }

        /**
         * Empezar con sobres de VARIAS expansiones ({@link PackMix}), elegidas
         * a mano o rellenadas desde un bloque de Forge.
         */
        void startMix(PackMix mix);

        /** Empezar el draft de un codigo, ya abierto y comprobado ({@link DraftSeed#start}). */
        default void startShared(final forge.neo.draft.NeoDraft draft) {
        }

        void back();

        /**
         * Abrir los rivales de Personalizar, que son los que el draft sienta a
         * tu lado ({@code DraftSeats.neighbors}).  Sin esto, no se encontraba:
         * Discord, 18-11-2026.
         */
        default void editNeighbors() {
        }
    }

    /**
     * Las preguntas que caben aqui: una expansion, una MEZCLA de varias (con
     * sus sobres), un BLOQUE de Forge (que rellena la mezcla), todo Magic, o
     * un cubo. Mezcla y bloque: pedido en itch.io el 29-09-2026. Y el codigo
     * de un draft que te han pasado ({@link DraftSeed}; Discord, 27-12-2026).
     */
    private enum Mode { SET, MIX, BLOCK, ALL, CUBE, CODE }

    /** Sobres por jugador en un draft. */
    private static final int DRAFT_PACKS = 3;

    private final PackMix mix = new PackMix();
    private final VBox mixBox = new VBox();
    /** Importar de CubeCobra: solo con "Un cubo" (Discord, 25-10-2026). */
    private final Region cubeImport = CubeView.importBar(this::cubeImported);
    /**
     * Draftear el cubo como Commander Draft (Discord, 17-11-2026: "is there any
     * way to play a commander cube?"). Solo en la pestanya de cubos.
     */
    private final javafx.scene.control.CheckBox cubeCommander =
            new javafx.scene.control.CheckBox(NeoText.get("draftNew.cubeCommander"));
    /**
     * Lo mismo con cualquier expansion, mezcla, bloque o todas las cartas
     * (Discord, 27-12-2026: "playing commander draft would be cool"). Ver
     * {@code CommanderSetDraft}. Lo lee quien abre los sobres.
     */
    private final javafx.scene.control.CheckBox commander =
            new javafx.scene.control.CheckBox(NeoText.get("draftNew.commander"));
    /** Lo que ha pedido el jugador: con Commander Legends la casilla se marca sola. */
    private boolean wantCommander = Boolean.getBoolean("neo.draft.commander");
    /** Las tierras se draftean y no hay basicas gratis (Discord, 29-11-2026: "desert cubes"). */
    private final javafx.scene.control.CheckBox cubeNoBasics =
            new javafx.scene.control.CheckBox(NeoText.get("draftNew.noBasics"));
    /** Los jugadores de la mesa (Discord, 29-11-2026: "twobert or similar cubes"). */
    private final HBox cubePlayers = new HBox(6);
    private final Label cubeNote = new Label();
    private final VBox cubeBox = new VBox(6, cubePlayers, cubeCommander, cubeNoBasics, cubeNote);
    /** Lo elegido, o 0 para los que diga el cubo. */
    private int players = Integer.getInteger("neo.draft.cubePlayers", 0);
    private final Label neighbors = new Label();
    private List<CardBlock> shownBlocks = new ArrayList<>();
    private Button[] modeButtons;
    /** El codigo que te han pasado, y lo que se va a draftear con el. */
    private final TextField codeField = new TextField();
    private final VBox codeSummary = new VBox(6);
    private DraftSeed.Parsed parsed;
    private VBox codeSection;
    private Region setSection;
    private Region season;
    private Region neighborsRow;
    private Button go;

    private final FlowPane grid = new FlowPane(10, 10);
    private final TextField search = new TextField();
    private final Pager pager;
    private final Label chosenLabel = new Label();
    private final VBox setBox;
    private List<CardEdition> shown = new ArrayList<>();
    private CardEdition chosen;
    private List<forge.gamemodes.limited.CustomLimited> shownCubes = new ArrayList<>();
    private forge.gamemodes.limited.CustomLimited chosenCube;

    /** Cual de las tres preguntas esta contestando ahora mismo. */
    private Mode mode = Mode.SET;

    /**
     * Cuantos drafts tiene la temporada que se empieza, o 0 para un draft
     * suelto, que es lo de siempre y lo de fabrica (Discord, 03-12-2026; ver
     * {@link forge.neo.draft.DraftSeason}). Lo lee quien abre los sobres.
     */
    private int seasonDrafts = Integer.getInteger("neo.draft.season", 0);

    /** Si se draftea como Commander. Un cubo lo dice en sus {@link CubeOptions}. */
    public boolean commander() {
        return wantCommander;
    }

    public int seasonDrafts() {
        return seasonDrafts;
    }

    /**
     * "Temporada: Un draft · 3 · 5 · 7". Con pastillas, como el resto de la
     * pantalla; la explicacion, en la ayuda de la etiqueta.
     */
    private HBox seasonRow() {
        final Label label = new Label(NeoText.get("draftNew.season"));
        label.getStyleClass().add("caption");
        final javafx.scene.control.Tooltip tip = new javafx.scene.control.Tooltip(
                NeoText.get("draftNew.season.tip"));
        tip.setWrapText(true);
        tip.setMaxWidth(UiScale.px(420));
        label.setTooltip(tip);
        final HBox row = new HBox(6, label);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setId("draft-season");
        final List<Button> segments = new ArrayList<>();
        final int[] values = new int[forge.neo.draft.DraftSeason.LENGTHS.length + 1];
        for (int i = 0; i < forge.neo.draft.DraftSeason.LENGTHS.length; i++) {
            values[i + 1] = forge.neo.draft.DraftSeason.LENGTHS[i];
        }
        for (final int value : values) {
            final Button b = new Button(value == 0 ? NeoText.get("draftNew.season.off")
                    : NeoText.get("draftNew.season.n", value));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setTooltip(tip);
            b.pseudoClassStateChanged(SELECTED, value == seasonDrafts);
            b.setOnAction(e -> {
                seasonDrafts = value;
                for (final Button x : segments) {
                    x.pseudoClassStateChanged(SELECTED, x == b);
                }
            });
            segments.add(b);
        }
        row.getChildren().addAll(segments);
        return row;
    }

    public DraftSetupScreen(final Actions actions) {
        getStyleClass().addAll("table-root", "home");

        final Label title = new Label(NeoText.get("draftNew.title"));
        title.getStyleClass().add("home-title");
        final Label sub = new Label(NeoText.get("draftNew.subtitle"));
        sub.getStyleClass().add("home-subtitle");
        final VBox head = new VBox(2, title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(24, 20, 10, 20));
        setTop(head);

        pager = new Pager(24, this::paint);

        search.setPromptText(NeoText.get("sealed.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        search.textProperty().addListener((o, was, is) -> {
            pager.reset();
            reload();
        });

        grid.setAlignment(Pos.TOP_LEFT);
        final ScrollPane scroll = new ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        // La pagina es lo que quepa, no 24 fijas: ver Pager.fitTo.
        pager.fitTo(scroll, grid, UiScale.px(210), UiScale.px(50), 8);

        cubeCommander.getStyleClass().add("caption");
        commander.getStyleClass().add("caption");
        commander.setId("draft-commander");
        commander.setOnAction(e -> {
            wantCommander = commander.isSelected();
            refreshChosen();
        });
        cubeNoBasics.getStyleClass().add("caption");
        cubeNoBasics.setId("draft-no-basics");
        cubeNote.getStyleClass().add("caption");
        cubeNote.setWrapText(true);
        cubePlayers.setAlignment(Pos.CENTER_LEFT);
        cubePlayers.setId("draft-players");
        // Commander pone sus tierras basicas: no se juntan.
        cubeCommander.setOnAction(e -> {
            if (cubeCommander.isSelected()) {
                cubeNoBasics.setSelected(false);
            }
            refreshCubeOptions();
        });
        cubeNoBasics.setOnAction(e -> {
            if (cubeNoBasics.isSelected()) {
                cubeCommander.setSelected(false);
            }
            refreshCubeOptions();
        });
        setBox = new VBox(8, mixBox, cubeImport, cubeBox, search, scroll, pager);
        mixBox.setVisible(false);
        mixBox.setManaged(false);
        cubeImport.setVisible(false);
        cubeImport.setManaged(false);
        cubeBox.setVisible(false);
        cubeBox.setManaged(false);
        VBox.setVgrow(setBox, Priority.ALWAYS);

        // Solo crece la segunda: con las dos, un cubo suelto dejaba un hueco en medio.
        final Region first = section(NeoText.get("draftNew.step1"), new VBox(8, modeRow(), commander));
        VBox.setVgrow(first, Priority.NEVER);
        setSection = section(NeoText.get("draftNew.step2"), setBox);
        codeSection = codeSection();
        final VBox content = new VBox(12, first, setSection, codeSection);
        content.setPadding(new Insets(4, 30, 10, 30));
        setCenter(content);

        go = new Button(NeoText.get("draftNew.start"));
        go.getStyleClass().add("btn-primary");
        go.setMinWidth(Region.USE_PREF_SIZE);
        go.setOnAction(e -> {
            switch (mode) {
                case SET:
                    if (chosen == null) {
                        return;
                    }
                    actions.start(chosen);
                    break;
                case CUBE:
                    if (chosenCube == null) {
                        return;
                    }
                    actions.startCube(chosenCube.getName(), cubeOptions());
                    break;
                case CODE:
                    startCode(actions);
                    break;
                case MIX:
                case BLOCK:
                    if (mix.total() != DRAFT_PACKS) {
                        return;
                    }
                    actions.startMix(mix.copy());
                    break;
                default:
                    actions.start(null);
                    break;
            }
        });

        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> actions.back());

        chosenLabel.getStyleClass().add("quest-ok");

        // TUS VECINOS DEL DRAFT, y donde se cambian (Discord, 18-11-2026:
        // "I have looked around and really cannot find where to customize the
        // opponents in the draft").  Son los rivales de Personalizar: el
        // boton abre esa pestanya y al volver se vuelve aqui.
        neighbors.getStyleClass().add("caption");
        neighbors.setId("draft-neighbors");
        neighbors.setWrapText(true);
        final Button editNeighbors = new Button(NeoText.get("draft.neighbors.edit"));
        editNeighbors.getStyleClass().add("segment");
        editNeighbors.setId("draft-neighbors-edit");
        editNeighbors.setMinWidth(Region.USE_PREF_SIZE);
        editNeighbors.setOnAction(e -> actions.editNeighbors());
        final HBox seats = new HBox(10, neighbors, editNeighbors);
        seats.setAlignment(Pos.CENTER_LEFT);
        neighborsRow = seats;
        HBox.setHgrow(neighbors, Priority.SOMETIMES);
        season = seasonRow();
        final VBox left = new VBox(4, chosenLabel, neighborsRow, season);
        left.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(left, Priority.SOMETIMES);

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(12, left, gap, back, go);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(12, 30, 22, 30));
        setBottom(footer);

        reload();
        CardZoom.install(this);
        mixTestHook(() -> switchMode(Mode.MIX, modeButtons, modeButtons[1]),
                () -> switchMode(Mode.BLOCK, modeButtons, modeButtons[2]));
    }

    /**
     * Solo pruebas: {@code -Dneo.mixTest=mix} abre "Mezclar" con 2xDOM + M19,
     * y {@code =block} abre "Bloque". Para capturar sin clicar (la guía de pruebas).
     */
    private void mixTestHook(final Runnable toMix, final Runnable toBlock) {
        final String t = System.getProperty("neo.mixTest");
        if ("cube".equals(t)) {
            final String name = System.getProperty("neo.draft.cubePick");
            if (name != null) {
                search.setText(name);
            }
            cubeNoBasics.setSelected(Boolean.getBoolean("neo.draft.cubeNoBasics"));
            // =cube: "Un cubo", con la barra de CubeCobra.
            switchMode(Mode.CUBE, modeButtons, modeButtons[4]);
            return;
        }
        if ("code".equals(t)) {
            // =code: "Con un codigo", con el de -Dneo.draft.code pegado.
            switchMode(Mode.CODE, modeButtons, modeButtons[5]);
            codeField.setText(System.getProperty("neo.draft.code", ""));
            return;
        }
        if ("random".equals(t)) {
            // =random: "Mezclar" y el boton "Al azar" pulsado (PackMix.random).
            toMix.run();
            javafx.application.Platform.runLater(() -> {
                if (lookup("#mix-random") instanceof Button b) {
                    b.fire();
                }
            });
        } else if ("block".equals(t)) {
            toBlock.run();
        } else if ("mix".equals(t)) {
            for (final CardEdition e : NeoSealed.editions()) {
                if ("DOM".equals(e.getCode())) {
                    mix.set(e, 2);
                } else if ("M19".equals(e.getCode())) {
                    mix.set(e, 1);
                }
            }
            toMix.run();
        }
    }

    /**
     * Una expansion, o todas.
     *
     * <p>"Todas las cartas" se queda — es lo que habia y a alguien le puede
     * gustar el disparate — pero deja de ser lo unico, y sobre todo deja de ser
     * lo de fabrica.
     */
    private Region modeRow() {
        final HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);

        final Button set = new Button(NeoText.get("draftNew.oneSet"));
        final Button mixB = new Button(NeoText.get("draftNew.mix"));
        final Button blockB = new Button(NeoText.get("draftNew.block"));
        final Button all = new Button(NeoText.get("draftNew.allCards"));
        final Button cube = new Button(NeoText.get("draftNew.cube"));
        final Button code = new Button(NeoText.get("ascent.seed.code"));
        code.setId("draft-from-code");
        final Button[] all3 = {set, mixB, blockB, all, cube, code};
        modeButtons = all3;
        for (final Button b : all3) {
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        set.pseudoClassStateChanged(SELECTED, true);

        set.setOnAction(e -> switchMode(Mode.SET, all3, set));
        mixB.setOnAction(e -> switchMode(Mode.MIX, all3, mixB));
        blockB.setOnAction(e -> switchMode(Mode.BLOCK, all3, blockB));
        all.setOnAction(e -> switchMode(Mode.ALL, all3, all));
        cube.setOnAction(e -> switchMode(Mode.CUBE, all3, cube));
        code.setOnAction(e -> {
            switchMode(Mode.CODE, all3, code);
            codeField.requestFocus();
        });

        row.getChildren().addAll(all3);
        return row;
    }

    private void switchMode(final Mode picked, final Button[] all3, final Button selected) {
        mode = picked;
        for (final Button b : all3) {
            b.pseudoClassStateChanged(SELECTED, b == selected);
        }
        pager.reset();
        reload();
        refreshMode();
    }

    /** Con "todas las cartas" no hay nada que elegir: la rejilla se va. */
    private void refreshMode() {
        final boolean showGrid = mode != Mode.ALL;
        setBox.setVisible(showGrid);
        setBox.setManaged(showGrid);
        cubeImport.setVisible(mode == Mode.CUBE);
        cubeImport.setManaged(mode == Mode.CUBE);
        cubeBox.setVisible(mode == Mode.CUBE);
        cubeBox.setManaged(mode == Mode.CUBE);
        final boolean shared = mode == Mode.CODE;
        commander.setVisible(!shared && mode != Mode.CUBE);
        commander.setManaged(!shared && mode != Mode.CUBE);
        setSection.setVisible(!shared);
        setSection.setManaged(!shared);
        codeSection.setVisible(shared);
        codeSection.setManaged(shared);
        // Un codigo es UN draft: la temporada abre los suyos.
        season.setVisible(!shared);
        season.setManaged(!shared);
        neighborsRow.setVisible(!shared);
        neighborsRow.setManaged(!shared);
        go.setText(NeoText.get(shared ? "draft.seed.play" : "draftNew.start"));
        refreshMix();
        refreshChosen();
        if (shared) {
            refreshCode();
        }
    }

    // ------------------------------------------------------------------
    //  Con un codigo
    // ------------------------------------------------------------------

    private VBox codeSection() {
        codeField.setId("draft-code-field");
        codeField.getStyleClass().add("text-input");
        codeField.setPromptText(NeoText.get("draft.seed.paste", forge.neo.NeoVersion.neoVersion()));
        codeField.setMaxWidth(UiScale.px(760));
        codeField.textProperty().addListener((o, was, is) -> {
            // Buscar el cubo del codigo lee todos los cubos: solo si el texto cambia.
            parsed = is == null || is.isBlank() ? null : DraftSeed.parse(is);
            refreshCode();
        });
        final Label why = new Label(NeoText.get("draft.seed.desc"));
        why.getStyleClass().add("duel-name");
        why.setWrapText(true);
        why.setMaxWidth(UiScale.px(760));
        why.setMinHeight(Region.USE_PREF_SIZE);
        codeSummary.setPadding(new Insets(8, 0, 0, 0));
        final Region box = section(NeoText.get("draft.seed.code"), new VBox(12, why, codeField, codeSummary));
        box.setVisible(false);
        box.setManaged(false);
        return (VBox) box;
    }

    /** Con que se va a draftear, o por que no vale: antes de pulsar, no despues. */
    private void refreshCode() {
        codeSummary.getChildren().clear();
        final Object[] problem = parsed == null ? null
                : parsed.ok() ? parsed.recipe.problem() : new Object[] {parsed.error};
        go.setDisable(parsed == null || problem != null);
        if (parsed == null) {
            return;
        }
        if (problem != null) {
            codeProblem(problem);
            return;
        }
        final CubeOptions cube = parsed.recipe.cubeOptions();
        final List<String> lines = new ArrayList<>();
        lines.add(cube != null ? parsed.recipe.productName()
                : parsed.recipe.isCommander()
                        ? commanderText(parsed.recipe.productName(), parsed.recipe.commanderBoosters())
                : parsed.recipe.isAllCards() ? NeoText.get("draftNew.chosenAll")
                : NeoText.get("draftNew.chosen", parsed.recipe.productName()));
        if (cube != null) {
            if (cube.players > 0) {
                lines.add(NeoText.get("draft.seed.players", cube.players));
            }
            if (cube.commander) {
                lines.add(NeoText.get("draft.seed.commander"));
            }
            if (cube.noBasics) {
                lines.add(NeoText.get("draft.seed.noBasics"));
            }
        }
        final Label plays = new Label(NeoText.get("draft.seed.plays"));
        plays.getStyleClass().add("caption");
        codeSummary.getChildren().add(plays);
        for (final String line : lines) {
            final Label l = new Label(line);
            l.getStyleClass().add("quest-ok");
            l.setWrapText(true);
            codeSummary.getChildren().add(l);
        }
    }

    /** "Sobre de comandantes y 4 sobres de Dominaria, dos cartas por turno"; sin nombre, de todo Magic. */
    private static String commanderText(final String product, final int boosters) {
        return product.isEmpty() ? NeoText.get("draftNew.chosenAllCommander", boosters)
                : NeoText.get("draftNew.chosenCommander", product, boosters);
    }

    private void codeProblem(final Object[] problem) {
        final Label l = new Label(NeoText.get((String) problem[0],
                java.util.Arrays.copyOfRange(problem, 1, problem.length)));
        l.setId("draft-code-problem");
        l.getStyleClass().add("quest-problem");
        l.setWrapText(true);
        l.setMaxWidth(UiScale.px(760));
        l.setMinHeight(Region.USE_PREF_SIZE);
        codeSummary.getChildren().setAll(l);
    }

    private void startCode(final Actions actions) {
        if (parsed == null || !parsed.ok()) {
            return;
        }
        final DraftSeed.Started started = parsed.recipe.start();
        if (started.draft == null) {
            codeProblem(started.problem);
            go.setDisable(true);
        } else {
            actions.startShared(started.draft);
        }
    }

    private CubeOptions cubeOptions() {
        return new CubeOptions(cubeCommander.isSelected(), players, cubeNoBasics.isSelected());
    }

    /**
     * Los jugadores que da de si el cubo elegido, y los avisos. Se repinta al
     * cambiar de cubo: uno de 180 cartas no llega para ocho.
     */
    private void refreshCubeOptions() {
        final boolean cube = mode == Mode.CUBE && chosenCube != null;
        final int now = cube ? cubeOptions().playersFor(chosenCube) : CubeOptions.MAX_PLAYERS;
        neighbors.setText(forge.neo.draft.DraftSeats.neighborsLine(now - 1));
        if (!cube) {
            return;
        }
        final int max = CubeOptions.maxPlayers(chosenCube);
        final Label label = new Label(NeoText.get("draftNew.players"));
        label.getStyleClass().add("caption");
        cubePlayers.getChildren().setAll(label);
        for (int n = CubeOptions.MIN_PLAYERS; n <= max; n++) {
            final int value = n;
            final Button b = new Button(String.valueOf(n));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.pseudoClassStateChanged(SELECTED, n == now);
            b.setOnAction(e -> {
                players = value;
                refreshCubeOptions();
            });
            cubePlayers.getChildren().add(b);
        }
        final int lands = CubeOptions.landPercent(chosenCube);
        final String note = cubeNoBasics.isSelected() && lands < CubeOptions.FEW_LANDS
                ? NeoText.get("draftNew.noBasics.few", lands)
                : max < CubeOptions.MAX_PLAYERS ? NeoText.get("draftNew.players.max", max) : "";
        cubeNote.setText(note);
        cubeNote.setVisible(!note.isEmpty());
        cubeNote.setManaged(!note.isEmpty());
    }

    /** La barra de la mezcla: solo en "Mezclar", y se repinta en cada cambio. */
    private void refreshMix() {
        final boolean on = mode == Mode.MIX;
        mixBox.setVisible(on);
        mixBox.setManaged(on);
        if (on) {
            mixBox.getChildren().setAll(PackMixView.bar(mix, DRAFT_PACKS, () -> {
                paint();
                refreshMix();
                refreshChosen();
            }));
        }
        if (go != null) {
            go.setDisable(mode == Mode.MIX && mix.total() != DRAFT_PACKS
                    || mode == Mode.BLOCK);
        }
    }

    private static Region section(final String caption, final Region content) {
        final Label c = new Label(caption);
        c.getStyleClass().add("caption");
        final VBox box = new VBox(6, c, content);
        VBox.setVgrow(box, Priority.SOMETIMES);
        return box;
    }

    private void reload() {
        final String q = search.getText() == null ? ""
                : search.getText().trim().toLowerCase(Locale.ROOT);
        if (mode == Mode.CUBE) {
            shownCubes = new ArrayList<>();
            for (final forge.gamemodes.limited.CustomLimited c : forge.neo.draft.NeoDraft.cubes()) {
                if (q.isEmpty() || c.getName().toLowerCase(Locale.ROOT).contains(q)) {
                    shownCubes.add(c);
                }
            }
            pager.setTotal(shownCubes.size());
            if (chosenCube == null && !shownCubes.isEmpty()) {
                chosenCube = shownCubes.get(0);
            }
            paint();
            refreshChosen();
            return;
        }
        if (mode == Mode.BLOCK) {
            shownBlocks = new ArrayList<>();
            for (final CardBlock b : PackMix.blocks()) {
                if (q.isEmpty() || b.getName().toLowerCase(Locale.ROOT).contains(q)
                        || PackMix.blockCodes(b).toLowerCase(Locale.ROOT).contains(q)) {
                    shownBlocks.add(b);
                }
            }
            pager.setTotal(shownBlocks.size());
            paint();
            refreshChosen();
            return;
        }
        shown = new ArrayList<>();
        // Las mismas que el sellado: las que tienen sobre. Un draft de una
        // expansion sin plantilla de sobre no existe.
        for (final CardEdition e : NeoSealed.editions()) {
            if (q.isEmpty() || e.getName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getCode().toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(e);
            }
        }
        pager.setTotal(shown.size());
        if (chosen == null && !shown.isEmpty()) {
            chosen = shown.get(0);
        }
        paint();
        refreshChosen();
    }

    private void paint() {
        grid.getChildren().clear();
        if (mode == Mode.CUBE) {
            for (int i = pager.from(); i < Math.min(shownCubes.size(), pager.to()); i++) {
                grid.getChildren().add(cubeTile(shownCubes.get(i)));
            }
            return;
        }
        if (mode == Mode.BLOCK) {
            for (int i = pager.from(); i < Math.min(shownBlocks.size(), pager.to()); i++) {
                final CardBlock b = shownBlocks.get(i);
                // Elegir un bloque RELLENA la mezcla y lleva a ella: el bloque
                // es un atajo, luego se retoca con los - y +.
                grid.getChildren().add(PackMixView.blockTile(b, b.equals(mix.block()), () -> {
                    final PackMix filled = PackMix.fromBlock(b, DRAFT_PACKS);
                    mix.clear();
                    for (final java.util.Map.Entry<CardEdition, Integer> e : filled.entries()) {
                        mix.set(e.getKey(), e.getValue());
                    }
                    mix.setBlock(b);
                    switchMode(Mode.MIX, modeButtons, modeButtons[1]);
                }));
            }
            return;
        }
        for (int i = pager.from(); i < Math.min(shown.size(), pager.to()); i++) {
            grid.getChildren().add(tile(shown.get(i)));
        }
    }

    private Region cubeTile(final forge.gamemodes.limited.CustomLimited cube) {
        return CubeView.tile(cube, cube.equals(chosenCube), () -> {
            chosenCube = cube;
            paint();
            refreshChosen();
        }, () -> {
            if (cube.equals(chosenCube)) {
                chosenCube = null;
            }
            reload();
        });
    }

    /** Recien importado: se elige, y se va a la primera pagina, donde sale. */
    private void cubeImported(final String name) {
        search.clear();
        pager.reset();
        reload();
        for (final forge.gamemodes.limited.CustomLimited c : shownCubes) {
            if (c.getName().equals(name)) {
                chosenCube = c;
            }
        }
        paint();
        refreshChosen();
    }

    private Region tile(final CardEdition edition) {
        final int inMix = mode == Mode.MIX ? mix.count(edition) : 0;
        final Label code = new Label(inMix > 0 ? edition.getCode() + "  \u00d7" + inMix : edition.getCode());
        code.getStyleClass().add("set-code");

        final Label name = new Label(edition.getName());
        name.getStyleClass().add("duel-name");
        name.setWrapText(true);
        name.setMaxWidth(UiScale.px(190));
        name.setMinHeight(Region.USE_PREF_SIZE);

        final VBox box = new VBox(2, code, name);
        box.getStyleClass().add("set-tile");
        box.setPadding(new Insets(8, 10, 8, 10));
        box.setPrefWidth(UiScale.px(210));
        box.pseudoClassStateChanged(PICKED, mode == Mode.MIX ? inMix > 0 : edition.equals(chosen));
        box.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                if (mode == Mode.MIX) {
                    // En la mezcla, cada clic es un sobre mas de esa expansion
                    // (hasta llenar los tres).
                    if (mix.total() < DRAFT_PACKS) {
                        mix.add(edition);
                    }
                    paint();
                    refreshMix();
                    refreshChosen();
                    return;
                }
                chosen = edition;
                paint();
                refreshChosen();
            }
        });
        return box;
    }

    private void refreshChosen() {
        refreshCubeOptions();
        // Commander Legends y compania ya son de Commander: marcada, y no se puede quitar.
        final boolean already = mode == Mode.SET && forge.neo.draft.CommanderDraft.isNative(chosen);
        commander.setSelected(already || wantCommander);
        commander.setDisable(already);
        switch (mode) {
            case CODE:
                chosenLabel.setText("");
                break;
            case ALL:
                chosenLabel.setText(wantCommander
                        ? commanderText("", forge.neo.draft.NeoDraft.commanderBoosters((CardEdition) null))
                        : NeoText.get("draftNew.chosenAll"));
                break;
            case CUBE:
                chosenLabel.setText(chosenCube == null ? ""
                        : NeoText.get("draftNew.chosen", chosenCube.getName()));
                break;
            case MIX:
                chosenLabel.setText(wantCommander && mix.total() == DRAFT_PACKS
                        ? commanderText(mix.label(), forge.neo.draft.NeoDraft.commanderBoosters(mix))
                        : PackMixView.chosen(mix, DRAFT_PACKS));
                break;
            case BLOCK:
                chosenLabel.setText(NeoText.get("mix.blockHelp"));
                break;
            default:
                chosenLabel.setText(chosen == null ? "" : wantCommander && !already
                        ? commanderText(chosen.getName(), forge.neo.draft.NeoDraft.commanderBoosters(chosen))
                        : NeoText.get("draftNew.chosen", chosen.getName()));
                break;
        }
    }
}
