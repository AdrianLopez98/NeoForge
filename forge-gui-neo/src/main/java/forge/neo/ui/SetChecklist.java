package forge.neo.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.neo.ascent.AscentPool;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * <b>Las expansiones en una lista con casillas, siempre abierta</b>: las casillas
 * a un lado, las elegidas al otro, y arriba el buscador con "Marcar todas" y
 * "Quitar todas". Para la Quest nueva ({@link SetPoolPicker}) y para Ascenso
 * ({@code AscentSetupScreen.poolBox}).
 *
 * <p>Un jugador, 16-12-2026, de la Quest: <i>"you need to open the menu, scroll
 * to the next, add it, rinse and repeat"</i>. Antes era un desplegable que se
 * cerraba con cada una.
 *
 * <p>La lista <b>no se rehace al marcar</b> (perderia el sitio y lo buscado) y
 * tiene el alto fijo: si creciera, la pantalla se moveria debajo del raton entre
 * un clic y el siguiente. Quien la use la guarda viva y la vuelve a colocar.
 *
 * <p>Trabaja sobre la lista de codigos <b>de quien la usa</b>: marcar la cambia
 * y avisa; si la cambia otro (un "al azar"), se llama a {@link #sync}.
 */
final class SetChecklist extends HBox {

    private static final double HEIGHT = 300;

    /** Las clases de CSS: la Quest va en oscuro y Ascenso en el pergamino. */
    static final class Style {
        final String box;
        final String chip;
        final String caption;
        final String button;

        Style(final String box, final String chip, final String caption, final String button) {
            this.box = box;
            this.chip = chip;
            this.caption = caption;
            this.button = button;
        }
    }

    private final List<String> sets;
    private final Runnable onMarks;
    private final Style style;

    private final Map<String, CheckBox> boxes = new LinkedHashMap<>();
    private final FlowPane boxPane = new FlowPane(14, 7);
    private final FlowPane chips = new FlowPane(6, 6);
    private final TextField search = new TextField();
    private final Label pickedCount = new Label();
    private final ScrollPane left;
    private double chipWidth;
    /** Los mismos siempre, aunque se rehaga su fila: conservan el foco. */
    private final Button all = new Button(NeoText.get("ascent.pool.selectAll"));
    private final Button none = new Button(NeoText.get("ascent.pool.selectNone"));

    /**
     * @param sets    los codigos marcados; esta lista los pone y los quita ahi
     * @param onMarks al marcar o desmarcar el jugador (la lista ya esta al dia)
     */
    SetChecklist(final List<String> sets, final Style style, final Runnable onMarks) {
        super(16);
        this.sets = sets;
        this.style = style;
        this.onMarks = onMarks;
        search.setPromptText(NeoText.get("ascent.pool.search"));
        search.getStyleClass().add("text-input");
        search.setPrefColumnCount(20);
        search.textProperty().addListener((o, was, is) -> filter());
        for (final Button b : new Button[] {all, none}) {
            b.getStyleClass().add(style.button);
            b.setMinWidth(Button.USE_PREF_SIZE);
        }
        all.setTooltip(new Tooltip(NeoText.get("ascent.pool.selectAll.tip")));
        all.setOnAction(e -> selectAll());
        none.setOnAction(e -> {
            sets.clear();
            marked();
        });
        pickedCount.getStyleClass().add(style.caption);
        pickedCount.setMinWidth(Label.USE_PREF_SIZE);

        left = scroll(boxPane);
        HBox.setHgrow(left, Priority.ALWAYS);
        // Tantas columnas como quepan, a partes iguales: con un ancho fijo, a
        // 2560 salia una sola y media lista vacia.
        left.viewportBoundsProperty().addListener((o, was, is) -> fitColumns(is.getWidth()));
        final ScrollPane right = scroll(chips);
        // Un nombre mas ancho que la columna se corta con puntos suspensivos: si
        // no, ensancha la fila entera y las demas salen cortadas por el borde.
        chips.setMinWidth(0);
        right.viewportBoundsProperty().addListener((o, was, is) -> {
            chipWidth = is.getWidth();
            fitChips();
        });
        final VBox picked = new VBox(6, pickedCount, right);
        VBox.setVgrow(right, Priority.ALWAYS);
        picked.setPrefWidth(UiScale.px(360));
        picked.setMinWidth(UiScale.px(240));
        getChildren().addAll(left, picked);
        setMinHeight(UiScale.px(HEIGHT));
        setPrefHeight(UiScale.px(HEIGHT));
        setMaxHeight(UiScale.px(HEIGHT));
    }

    /** Las que se ofrecen. Rehace la lista: solo al abrirla o si cambia cuales hay. */
    void setEditions(final List<CardEdition> editions) {
        setEditions(editions, SetChecklist::labelOf);
    }

    /** Con otro texto en cada casilla (cuantas cartas de tu mazo hay en ella). */
    void setEditions(final List<CardEdition> editions, final java.util.function.Function<CardEdition, String> label) {
        boxes.clear();
        for (final CardEdition ed : editions) {
            final String code = ed.getCode();
            final CheckBox box = new CheckBox(label.apply(ed));
            box.getStyleClass().add(style.box);
            box.setTooltip(new Tooltip(label.apply(ed)));
            box.setOnAction(e -> {
                if (!box.isSelected()) {
                    sets.remove(code);
                } else if (!sets.contains(code)) {
                    sets.add(code);
                }
                marked();
            });
            boxes.put(code, box);
        }
        filter();
        sync();
        fitColumns(left.getViewportBounds().getWidth());
    }

    /**
     * Guarda el foco y devuelve como recuperarlo. Quitar la lista de la pantalla
     * y volver a ponerla (lo que hace Ascenso al rehacerse) se lo quita, y
     * entonces JavaFX se lo da al <b>primer</b> control, y el {@code ScrollPane}
     * de fuera sube a ensenyarlo: la pantalla saltaba arriba del todo.
     *
     * @param screen a quien darselo si lo tenia algo que ya no esta: la pantalla
     *               entera, que por estar fuera del desplazamiento no lo mueve
     */
    Runnable keepFocus(final Node screen) {
        final Node owner = getScene() == null ? null : getScene().getFocusOwner();
        final int caret = search.getCaretPosition();
        return () -> {
            if (owner == null || owner.getScene() == null) {
                screen.requestFocus();
                return;
            }
            owner.requestFocus();
            if (owner == search) {
                // Recuperar el foco selecciona todo lo escrito.
                search.positionCaret(caret);
            }
        };
    }

    /** La fila de encima: el buscador, los dos botones, y lo que anyada quien la usa. */
    FlowPane tools(final Pos align, final Node... more) {
        final FlowPane row = new FlowPane(10, 8, search, all, none);
        row.getChildren().addAll(more);
        row.setAlignment(align);
        return row;
    }

    /** Marca las que se ven: con algo buscado, solo esas. */
    void selectAll() {
        for (final Map.Entry<String, CheckBox> e : boxes.entrySet()) {
            if (boxPane.getChildren().contains(e.getValue()) && !sets.contains(e.getKey())) {
                sets.add(e.getKey());
            }
        }
        marked();
    }

    private void marked() {
        sync();
        onMarks.run();
    }

    /** Las casillas, el numero y las pastillas, segun la lista. Sin avisar. */
    void sync() {
        for (final Map.Entry<String, CheckBox> e : boxes.entrySet()) {
            e.getValue().setSelected(sets.contains(e.getKey()));
        }
        pickedCount.setText(NeoText.get("ascent.pool.picked", sets.size()));
        final List<Button> out = new ArrayList<>();
        for (final String code : AscentPool.sets(sets).sets) {
            final Button chip = new Button(nameOf(code) + "  \u00d7");
            chip.getStyleClass().add(style.chip);
            chip.setTooltip(new Tooltip(nameOf(code) + "\n" + NeoText.get("ascent.pool.remove")));
            // Desaparece al pulsarla: con el foco dentro, la pantalla saltaria
            // arriba (ver keepFocus). Con el teclado se quita en su casilla.
            chip.setFocusTraversable(false);
            chip.setOnAction(e -> {
                sets.remove(code);
                marked();
            });
            out.add(chip);
        }
        chips.getChildren().setAll(out);
        fitChips();
    }

    private void fitChips() {
        if (chipWidth > 0) {
            for (final Node chip : chips.getChildren()) {
                ((Button) chip).setMaxWidth(chipWidth);
            }
        }
    }

    /** Las que casan con lo buscado (nombre, codigo o anyo), en la lista. */
    private void filter() {
        final String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        final List<CheckBox> shown = new ArrayList<>();
        for (final CheckBox b : boxes.values()) {
            if (q.isEmpty() || b.getText().toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(b);
            }
        }
        boxPane.getChildren().setAll(shown);
    }

    private void fitColumns(final double width) {
        if (width <= 0 || boxes.isEmpty()) {
            return;
        }
        // Lo que pide el texto de verdad, con la letra que haya puesta: ocho de
        // cada diez caben enteras y las largas llevan el nombre en el globo.
        final List<Double> natural = new ArrayList<>();
        for (final CheckBox b : boxes.values()) {
            b.setPrefWidth(CheckBox.USE_COMPUTED_SIZE);
            natural.add(b.prefWidth(-1));
        }
        java.util.Collections.sort(natural);
        final double wanted = Math.max(80, natural.get(natural.size() * 8 / 10));
        final int columns = Math.max(1, (int) ((width + boxPane.getHgap()) / (wanted + boxPane.getHgap())));
        final double each = Math.floor((width - boxPane.getHgap() * (columns - 1)) / columns) - 1;
        for (final CheckBox b : boxes.values()) {
            b.setPrefWidth(each);
            b.setMaxWidth(each);
        }
    }

    private static ScrollPane scroll(final FlowPane content) {
        content.setAlignment(Pos.TOP_LEFT);
        final ScrollPane sp = new ScrollPane(content);
        sp.getStyleClass().add("dialog-scroll");
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setMinWidth(0);
        return sp;
    }

    /** "Zendikar (ZEN)", o el codigo si el motor no la conoce. */
    private static String nameOf(final String code) {
        try {
            final CardEdition ed = forge.model.FModel.getMagicDb().getEditions().get(code);
            return ed == null ? code : ed.getName() + " (" + code + ")";
        } catch (final RuntimeException e) {
            return code;
        }
    }

    /** "Zendikar (ZEN)  \u00b7  2009". */
    static String labelOf(final CardEdition ed) {
        final String year = ed.getDate() == null ? ""
                : "  \u00b7  " + new java.text.SimpleDateFormat("yyyy", Locale.ROOT).format(ed.getDate());
        return ed.getName() + " (" + ed.getCode() + ")" + year;
    }

    /**
     * Que la lista no se mueva de debajo del raton cuando lo que hay alrededor
     * cambia de alto con cada pozo (34 comandantes o 3): se llama despues del
     * cambio, con donde estaba antes ({@code localToScene(0, 0).getY()}).
     */
    static void holdStill(final Node list, final double before) {
        javafx.scene.Parent p = list.getParent();
        while (p != null && !(p instanceof ScrollPane)) {
            p = p.getParent();
        }
        if (p == null || list.getScene() == null) {
            return;
        }
        final ScrollPane outer = (ScrollPane) p;
        outer.applyCss();
        outer.layout();
        final double moved = list.localToScene(0, 0).getY() - before;
        final double room = outer.getContent().getLayoutBounds().getHeight()
                - outer.getViewportBounds().getHeight();
        if (Math.abs(moved) > 0.5 && room > 0) {
            outer.setVvalue(Math.max(0, Math.min(1, outer.getVvalue() + moved / room)));
        }
    }
}
