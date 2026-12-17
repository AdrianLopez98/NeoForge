package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.neo.ascent.AscentPool;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * <b>Con que expansiones</b>: todas, desde una hasta otra, o las que se elijan
 * una a una. El selector de la Quest nueva (Discord, 03-10-2026: <i>"something
 * similar for Quest (choosing sets by year)"</i>).
 *
 * <p>Es el mismo pozo que Ascenso ({@link AscentPool}) con el aspecto de las
 * pantallas oscuras; el de Ascenso vive en su pergamino
 * ({@code AscentSetupScreen.poolBox}) y no se ha tocado. Debajo dice cuantas
 * cartas deja o por que no se puede jugar, que es lo que hay que saber ANTES
 * de empezar: el texto lo pone quien lo usa ({@code describe}), porque cada
 * modo explica cosas distintas.
 *
 * <p><b>Elegirlas una a una es una lista con casillas, siempre abierta</b>:
 * {@link SetChecklist}, la misma de Ascenso. Todo lo que cambia con las marcas
 * tiene el alto fijo.
 */
public final class SetPoolPicker extends VBox {

    private AscentPool.Kind kind = AscentPool.Kind.ALL;
    private String from;
    private String to;
    private final List<String> sets = new ArrayList<>();
    /** Cuantas pone el boton de "N al azar" (itch.io, 14-11-2026). */
    private int randomCount = 5;
    private static final int RANDOM_MAX = 30;
    /**
     * Con las expansiones de Alchemy (itch.io, 29-11-2026: <i>"I don't think
     * there's an option to add Alchemy sets to Quest?"</i>). Apagada de
     * fabrica, como estaba. Solo se ve con un pozo que no es "todas": con
     * todas, los sobres de Alchemy ya salen (o no) por Ajustes -> Modos.
     */
    private boolean alchemy;

    // --- la lista con casillas (Kind.SET) ---
    /** Viva desde que se abre; null = aun no se ha abierto. */
    private SetChecklist checklist;
    /** Hay que volver a preguntar cuales se ofrecen (cambio Alchemy). */
    private boolean staleEditions = true;
    /** El texto de debajo (cuantas cartas, o que falla). */
    private final Label info = new Label();
    /**
     * Las cartas se recuentan al PARAR de marcar, no en cada clic: cada
     * combinacion nueva recorre las 95.000 impresiones en el hilo de interfaz.
     */
    private final PauseTransition settle = new PauseTransition(Duration.millis(350));

    private final Consumer<AscentPool> onChange;
    private final Function<AscentPool, String[]> describe;

    /**
     * @param onChange cada vez que cambia el pozo
     * @param describe el texto de debajo para un pozo que no es "todas":
     *                 {texto, "problem"} si no se puede jugar, {texto, null} si si
     */
    public SetPoolPicker(final Consumer<AscentPool> onChange,
                         final Function<AscentPool, String[]> describe) {
        super(8);
        this.onChange = onChange;
        this.describe = describe;
        setAlignment(Pos.TOP_LEFT);
        settle.setOnFinished(e -> applyMarks());
        rebuild();
    }

    /** El pozo puesto ahora. */
    public AscentPool pool() {
        switch (kind) {
            case RANGE:
                return AscentPool.range(from, to, false, alchemy);
            case SET:
                return AscentPool.sets(sets);
            default:
                return AscentPool.ALL;
        }
    }

    /** Lo deja puesto sin avisar (para abrir la pantalla con un pozo, y capturarla). */
    public void preset(final AscentPool p) {
        kind = p.kind;
        if (p.kind == AscentPool.Kind.RANGE) {
            from = p.from;
            to = p.to;
            alchemy = p.withAlchemy;
        } else if (p.kind == AscentPool.Kind.SET) {
            sets.clear();
            sets.addAll(p.sets);
            alchemy = p.sets.stream().anyMatch(c -> AscentPool.isAlchemy(c));
        }
        staleEditions = true;
        rebuild();
    }

    /** Vuelve a "todas" sin avisar (lo pide quien elige un mundo). */
    public void reset() {
        settle.stop();
        if (kind != AscentPool.Kind.ALL) {
            kind = AscentPool.Kind.ALL;
            rebuild();
        }
    }

    /**
     * Pone N expansiones al azar en "Elegir expansiones" y avisa, como el
     * boton. Publico para la captura ({@code -Dneo.quest.setupRandom=N}).
     */
    public void drawRandom(final int count) {
        randomCount = Math.max(1, Math.min(RANDOM_MAX, count));
        final List<String> drawn = AscentPool.randomSets(randomCount, forge.util.MyRandom.getRandom());
        if (!drawn.isEmpty()) {
            kind = AscentPool.Kind.SET;
            sets.clear();
            sets.addAll(drawn);
            changed();
        }
    }

    /** Vuelve a pintar el texto de debajo (cambiaron las reglas, p. ej.). */
    public void refresh() {
        rebuild();
    }

    /**
     * Si quedan marcas sin recontar, ahora. Lo llama Empezar: sin esto, un clic
     * justo despues de marcar empezaria la Quest con las de antes.
     */
    public void flush() {
        if (settle.getStatus() == javafx.animation.Animation.Status.RUNNING) {
            settle.stop();
            applyMarks();
        }
    }

    /** Lo de debajo y quien escucha, sin tocar la lista. */
    private void applyMarks() {
        final double before = localToScene(0, 0).getY();
        describeInto();
        onChange.accept(pool());
        SetChecklist.holdStill(this, before);
    }

    private void changed() {
        settle.stop();
        rebuild();
        onChange.accept(pool());
    }

    private void rebuild() {
        getChildren().clear();
        final HBox row = new HBox(8);
        row.setAlignment(Pos.CENTER_LEFT);
        for (final AscentPool.Kind k : AscentPool.Kind.values()) {
            final Button b = new Button(NeoText.get("ascent.pool." + k.name().toLowerCase(java.util.Locale.ROOT)));
            b.getStyleClass().add(k == kind ? "btn-primary" : "btn-secondary");
            b.setMinWidth(Button.USE_PREF_SIZE);
            b.setOnAction(e -> {
                if (k == kind) {
                    return;
                }
                kind = k;
                final List<CardEdition> eds = AscentPool.editions();
                if (k == AscentPool.Kind.RANGE && from == null && !eds.isEmpty()) {
                    from = eds.get(0).getCode();
                    to = eds.get(eds.size() - 1).getCode();
                }
                changed();
            });
            row.getChildren().add(b);
        }
        getChildren().add(row);

        if (kind == AscentPool.Kind.RANGE) {
            final Label a = new Label(NeoText.get("ascent.pool.from"));
            final Label b = new Label(NeoText.get("ascent.pool.to"));
            a.getStyleClass().add("caption");
            b.getStyleClass().add("caption");
            final HBox pick = new HBox(10, a, editionBox(AscentPool.editions(), from, c -> {
                from = c;
                changed();
            }), b, editionBox(AscentPool.editions(), to, c -> {
                to = c;
                changed();
            }));
            pick.setAlignment(Pos.CENTER_LEFT);
            getChildren().add(pick);
        } else if (kind == AscentPool.Kind.SET) {
            // N AL AZAR (itch.io, 14-11-2026: "a button to pick an X number of
            // random sets"): cambia la lista entera; otro clic, otras. El numero
            // con - y +, que un Spinner no casa con los botones oscuros.
            final Button less = new Button("−");
            final Button more = new Button("+");
            final Button random = new Button(NeoText.get("ascent.pool.randomMany", randomCount));
            for (final Button x : new Button[] {less, more, random}) {
                x.getStyleClass().add("btn-secondary");
                x.setMinWidth(Button.USE_PREF_SIZE);
            }
            less.setDisable(randomCount <= 1);
            more.setDisable(randomCount >= RANDOM_MAX);
            less.setOnAction(e -> {
                randomCount = Math.max(1, randomCount - 1);
                rebuild();
            });
            more.setOnAction(e -> {
                randomCount = Math.min(RANDOM_MAX, randomCount + 1);
                rebuild();
            });
            random.setTooltip(new javafx.scene.control.Tooltip(
                    NeoText.get("ascent.pool.randomMany.tip", randomCount)));
            random.setOnAction(e -> drawRandom(randomCount));
            if (checklist == null) {
                // Las marcas se ven ya; las cartas se cuentan al parar.
                checklist = new SetChecklist(sets,
                        new SetChecklist.Style("shop-filter", "keyword-chip", "caption", "btn-secondary"),
                        settle::playFromStart);
            }
            if (staleEditions) {
                checklist.setEditions(AscentPool.editions(false, alchemy));
                staleEditions = false;
            }
            checklist.sync();
            getChildren().add(checklist.tools(Pos.CENTER_LEFT, new HBox(10, less, random, more)));
            getChildren().add(checklist);
        }

        if (kind != AscentPool.Kind.ALL) {
            getChildren().add(alchemyRow());
        }

        if (!pool().isAll()) {
            describeInto();
            getChildren().add(info);
        }
    }

    private void describeInto() {
        final AscentPool p = pool();
        if (p.isAll()) {
            return;
        }
        final String[] text = describe.apply(p);
        info.setText(text[0]);
        info.getStyleClass().removeAll("quest-problem", "home-subtitle");
        info.getStyleClass().add(text[1] != null ? "quest-problem" : "home-subtitle");
        info.setWrapText(true);
        info.setMaxWidth(UiScale.px(760));
        // Dos lineas siempre: "Elige las expansiones" ocupa una y el recuento
        // dos, y al pasar de una a otra se moveria la pantalla entera.
        info.setMinHeight(UiScale.px(44));
        info.setAlignment(Pos.TOP_LEFT);
    }

    /** Marca las que se ven, como su boton. Publico para la captura. */
    public void selectAll() {
        if (checklist != null) {
            checklist.selectAll();
        }
    }

    /**
     * La casilla de Alchemy. En "desde / hasta" mete las de esas fechas; en
     * "elegir" las pone en la lista. Al quitarla se van las elegidas: si
     * no, la casilla diria "sin Alchemy" con Alchemy dentro.
     */
    private HBox alchemyRow() {
        final javafx.scene.control.CheckBox box = new javafx.scene.control.CheckBox(
                NeoText.get("questNew.alchemy"));
        box.getStyleClass().add("shop-filter");
        box.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        box.setSelected(alchemy);
        box.setOnAction(e -> {
            alchemy = box.isSelected();
            if (!alchemy) {
                sets.removeIf(c -> AscentPool.isAlchemy(c));
            }
            staleEditions = true;
            changed();
        });
        final Label hint = new Label(NeoText.get("questNew.alchemy.hint"));
        hint.getStyleClass().add("home-subtitle");
        hint.setWrapText(true);
        final HBox row = new HBox(12, box, hint);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Un desplegable de expansiones, de la mas vieja a la mas nueva, con su anyo. */
    private static ComboBox<CardEdition> editionBox(final List<CardEdition> editions, final String selected,
                                                    final Consumer<String> onPick) {
        final ComboBox<CardEdition> box = new ComboBox<>();
        box.getStyleClass().add("team-combo");
        box.getItems().addAll(editions);
        box.setVisibleRowCount(16);
        box.setPrefWidth(UiScale.px(320));
        box.setConverter(new javafx.util.StringConverter<>() {
            @Override
            public String toString(final CardEdition ed) {
                if (ed == null) {
                    return "";
                }
                return SetChecklist.labelOf(ed);
            }

            @Override
            public CardEdition fromString(final String s) {
                return null;
            }
        });
        for (final CardEdition ed : box.getItems()) {
            if (ed.getCode().equals(selected)) {
                box.getSelectionModel().select(ed);
                break;
            }
        }
        box.setOnAction(e -> {
            if (box.getValue() != null) {
                onPick.accept(box.getValue().getCode());
            }
        });
        return box;
    }
}
