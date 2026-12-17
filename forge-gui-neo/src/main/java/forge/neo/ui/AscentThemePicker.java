package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import forge.neo.NeoText;
import forge.neo.ascent.AscentDeckTheme;
import forge.neo.ascent.AscentPool;
import forge.neo.ascent.AscentSeedDeck;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * <b>Elegir el tema del mazo de salida</b> de Ascenso en Estandar
 * ({@link AscentDeckTheme}): tipos de criatura, mecanicas y estilos, con un
 * buscador que mira en las tres listas a la vez y un "Sorprendeme".
 *
 * <p>Vive lo que vive la pantalla de montar, que se reconstruye entera en cada
 * clic: asi no se pierden la busqueda, la pestanya ni por donde ibas. Elegir un
 * tema no reconstruye nada, solo cambia la marca, y la lista tiene alto fijo:
 * un estado visual no mueve lo de alrededor.
 *
 * <p>La lista tarda un momento la primera vez (son 33.000 cartas): se calcula
 * en otro hilo y mientras lo dice.
 */
final class AscentThemePicker extends VBox {

    private static final List<AscentDeckTheme.Kind> TABS = List.of(AscentDeckTheme.Kind.TRIBE,
            AscentDeckTheme.Kind.MECHANIC, AscentDeckTheme.Kind.STYLE);

    private final Consumer<String> onPick;
    private final Runnable onReady;
    private final HBox tabs = new HBox(8);
    private final TextField field = new TextField();
    private final FlowPane chips = new FlowPane(UiScale.px(6), UiScale.px(6));
    private final ScrollPane scroll = new ScrollPane(chips);
    private final Label caption = new Label();
    private final Button dice = new Button(NeoText.get("ascent.theme.random"));

    private AscentDeckTheme.Kind tab = AscentDeckTheme.Kind.TRIBE;
    private AscentPool pool = AscentPool.ALL;
    private byte colours = AscentSeedDeck.NO_COLOURS;
    private String picked;
    private List<AscentDeckTheme.Option> options;
    private boolean loading;

    /**
     * @param picked  el de la ultima vez, o null
     * @param onPick  lo llama con el tema nuevo (nunca null) al elegirlo el jugador
     * @param onReady al llegar la lista: si ya habia un tema elegido, se puede empezar
     */
    AscentThemePicker(final String picked, final Consumer<String> onPick, final Runnable onReady) {
        super(UiScale.px(8));
        this.picked = picked;
        this.onPick = onPick;
        this.onReady = onReady;
        setAlignment(Pos.CENTER);
        setMaxWidth(UiScale.px(820));

        tabs.setAlignment(Pos.CENTER);
        // Para capturar la busqueda: -Dneo.ascent.setupThemeSearch=dra
        field.setText(System.getProperty("neo.ascent.setupThemeSearch", ""));
        field.setId("ascent-theme-search");
        field.setPromptText(NeoText.get("ascent.theme.search"));
        field.setPrefWidth(UiScale.px(300));
        field.setMaxWidth(UiScale.px(300));
        field.textProperty().addListener((o, a, b) -> {
            drawTabs();
            drawChips();
        });
        dice.setId("ascent-theme-random");
        dice.getStyleClass().add("ascent-button");
        dice.setOnAction(e -> {
            if (options != null && !options.isEmpty()) {
                final AscentDeckTheme.Option o = options.get(new java.util.Random().nextInt(options.size()));
                field.clear();
                pick(o);
                reveal();
            }
        });
        final HBox find = new HBox(10, field, dice);
        find.setAlignment(Pos.CENTER);

        chips.setAlignment(Pos.TOP_CENTER);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinHeight(UiScale.px(176));
        scroll.setPrefHeight(UiScale.px(176));
        scroll.setMaxHeight(UiScale.px(176));

        caption.getStyleClass().add("ascent-info-text");
        caption.setWrapText(true);
        caption.setMaxWidth(UiScale.px(620));
        caption.setMinHeight(Region.USE_PREF_SIZE);
        caption.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        caption.setAlignment(Pos.CENTER);

        getChildren().addAll(tabs, find, scroll, caption);
    }

    /** Con que expansiones y colores se va a jugar: de ahi sale que temas dan para un mazo. */
    void update(final AscentPool newPool, final byte newColours) {
        final boolean same = options != null && newPool.equals(pool) && newColours == colours;
        final boolean first = options == null;
        pool = newPool;
        colours = newColours;
        if (same) {
            return;
        }
        if (AscentDeckTheme.ready()) {
            load();
            if (first) {
                reveal();
            }
            return;
        }
        drawTabs();
        drawChips();
        if (loading) {
            return;
        }
        loading = true;
        final Thread t = new Thread(() -> {
            AscentDeckTheme.names("");
            Platform.runLater(() -> {
                loading = false;
                load();
                reveal();
                onReady.run();
            });
        }, "ascent-themes");
        t.setDaemon(true);
        t.start();
    }

    private void load() {
        options = AscentDeckTheme.options(pool, colours);
        drawTabs();
        drawChips();
    }

    /** El tema elegido, si con estas expansiones y colores da para un mazo; si no, null. */
    String getPicked() {
        final AscentDeckTheme.Option o = pickedOption();
        return o == null ? null : o.id;
    }

    private AscentDeckTheme.Option pickedOption() {
        if (options != null && picked != null) {
            for (final AscentDeckTheme.Option o : options) {
                if (o.id.equals(picked)) {
                    return o;
                }
            }
        }
        return null;
    }

    private void pick(final AscentDeckTheme.Option o) {
        picked = o.id;
        drawChips();
        onPick.accept(o.id);
    }

    private void drawTabs() {
        tabs.getChildren().clear();
        final boolean searching = !field.getText().isBlank();
        for (final AscentDeckTheme.Kind k : TABS) {
            final String name = k.name().toLowerCase(java.util.Locale.ROOT);
            final Button b = new Button(NeoText.get("ascent.theme.tab." + name));
            b.setId("ascent-theme-tab-" + name);
            b.getStyleClass().add("ascent-button");
            // Buscando se mira en las tres: ninguna puesta.
            if (k == tab && !searching) {
                b.getStyleClass().add("ascent-button-on");
            }
            b.setOnAction(e -> {
                tab = k;
                field.clear();
                drawTabs();
                drawChips();
                scroll.setVvalue(0);
            });
            tabs.getChildren().add(b);
        }
        dice.setDisable(options == null || options.isEmpty());
    }

    private void drawChips() {
        final List<Node> out = new ArrayList<>();
        final String search = field.getText();
        if (options != null) {
            for (final AscentDeckTheme.Option o : options) {
                if (search.isBlank() ? o.kind != tab : !o.matches(search)) {
                    continue;
                }
                final Button b = new Button(o.label);
                b.getStyleClass().add("ascent-theme-chip");
                if (o.id.equals(picked)) {
                    b.getStyleClass().add("ascent-theme-chip-on");
                }
                b.setOnAction(e -> pick(o));
                out.add(b);
            }
        }
        if (out.isEmpty()) {
            final Label none = new Label(NeoText.get(options == null ? "ascent.theme.loading"
                    : options.isEmpty() ? "ascent.theme.empty" : "ascent.theme.none"));
            none.getStyleClass().add("ascent-info-text");
            none.setWrapText(true);
            none.setMaxWidth(UiScale.px(560));
            out.add(none);
        }
        chips.getChildren().setAll(out);
        final AscentDeckTheme.Option now = pickedOption();
        caption.setText(now != null ? NeoText.get("ascent.theme.chosen", now.label)
                : picked == null || options == null ? NeoText.get("ascent.theme.pick")
                : NeoText.get("ascent.theme.noFit", AscentDeckTheme.label(picked)));
    }

    /** Que el elegido quede a la vista (al azar, o el de la ultima vez). */
    private void reveal() {
        final AscentDeckTheme.Option o = pickedOption();
        if (o == null) {
            return;
        }
        if (field.getText().isBlank() && o.kind != tab) {
            tab = o.kind;
            drawTabs();
            drawChips();
        }
        // Dos vueltas: la primera coloca las pastillas, y solo entonces miden algo.
        Platform.runLater(() -> Platform.runLater(() -> {
            for (final Node n : chips.getChildren()) {
                if (n.getStyleClass().contains("ascent-theme-chip-on")) {
                    final double seen = scroll.getViewportBounds().getHeight();
                    final double room = chips.getHeight() - seen;
                    final double want = n.getBoundsInParent().getCenterY() - seen / 2;
                    scroll.setVvalue(room <= 0 ? 0 : Math.max(0, Math.min(1, want / room)));
                }
            }
        }));
    }
}
