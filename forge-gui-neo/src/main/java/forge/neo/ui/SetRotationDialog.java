package forge.neo.ui;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.neo.deck.SetRotation;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Que expansiones se retiran, en la Liga y en la Quest ({@link SetRotation}). El juego trae unas marcadas y el
 * jugador las cambia; "Seguir con todas" esta siempre, y es lo que pasa si no se quiere tocar nada.
 */
final class SetRotationDialog extends VBox {

    private final Set<String> out = new TreeSet<>();
    private final Label note = new Label();
    private final Button go;
    private final Function<Set<String>, String> problem;
    private final ToIntFunction<Set<String>> lost;

    /**
     * @param problem por que no se puede con esas (la clave del texto), o null
     * @param lost    cuantas cartas del mazo de ahora se quedarian fuera
     * @param retired las ya retiradas que se pueden devolver, o null si aqui no se devuelve nada
     */
    SetRotationDialog(final String body, final List<SetRotation.Option> options, final Set<String> marked,
                      final Function<Set<String>, String> problem, final ToIntFunction<Set<String>> lost,
                      final List<CardEdition> retired, final Consumer<String> onRestore,
                      final ReadOnlyDoubleProperty screenH, final Consumer<Set<String>> onGo, final Runnable onKeep) {
        super(12);
        this.problem = problem;
        this.lost = lost;
        out.addAll(marked);
        getStyleClass().add("dialog");
        setPadding(new Insets(18, 20, 18, 20));
        setId("set-rotation");
        final double wide = UiScale.px(760);
        setPrefWidth(wide);
        setMaxSize(wide, USE_PREF_SIZE);
        final Label title = new Label(NeoText.get("rotation.title"));
        title.getStyleClass().add("dialog-title");
        final Label text = new Label(body);
        text.getStyleClass().add("home-subtitle");
        text.setWrapText(true);
        text.setMinHeight(USE_PREF_SIZE);

        final double tile = (wide - 40 - 34) / 2;
        final FlowPane grid = new FlowPane(10, 8);
        for (final SetRotation.Option o : options) {
            grid.getChildren().add(option(o, tile));
        }
        final VBox list = new VBox(12, grid);
        if (retired != null && !retired.isEmpty()) {
            final Label had = new Label(NeoText.get("rotation.retired"));
            had.getStyleClass().add("caption");
            final FlowPane back = new FlowPane(10, 8);
            for (final CardEdition e : retired) {
                back.getChildren().add(restore(e, tile, onRestore));
            }
            list.getChildren().addAll(had, back);
        }
        list.setPadding(new Insets(2, 8, 2, 2));
        final ScrollPane scroll = new ScrollPane(list);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        // Lo que pida la lista, hasta casi la mitad de la pantalla.
        scroll.maxHeightProperty().bind(screenH.multiply(0.46));
        list.heightProperty().addListener((obs, was, is) -> scroll.setPrefViewportHeight(is.doubleValue()));

        note.getStyleClass().add("home-subtitle");
        note.setWrapText(true);
        note.setMinHeight(UiScale.px(40));
        go = new Button();
        go.setId("rotation-go");
        go.getStyleClass().add("btn-secondary");
        go.setMinWidth(USE_PREF_SIZE);
        go.setOnAction(e -> onGo.accept(new TreeSet<>(out)));
        final Button keep = new Button(NeoText.get("rotation.keep"));
        keep.setId("rotation-keep");
        // El azul es el que no quita nada: retirar en la Liga dura una temporada entera, y el dedo viene de
        // "Empezar siguiente temporada" (principio 6b).
        keep.getStyleClass().add("btn-primary");
        keep.setMinWidth(USE_PREF_SIZE);
        keep.setOnAction(e -> onKeep.run());
        final HBox foot = new HBox(10, go, keep);
        foot.setAlignment(Pos.CENTER_RIGHT);
        getChildren().addAll(title, text, scroll, note, foot);
        repaint();
    }

    private Region option(final SetRotation.Option o, final double width) {
        final CheckBox box = new CheckBox(name(o.edition()) + "\n" + NeoText.get("rotation.owned", o.owned()));
        box.setWrapText(true);
        box.setMaxWidth(Double.MAX_VALUE);
        box.setSelected(out.contains(o.edition().getCode()));
        box.selectedProperty().addListener((obs, was, is) -> {
            if (is) {
                out.add(o.edition().getCode());
            } else {
                out.remove(o.edition().getCode());
            }
            repaint();
        });
        return tile(new HBox(box), width);
    }

    private static Region restore(final CardEdition e, final double width, final Consumer<String> onRestore) {
        final Label name = new Label(name(e));
        name.getStyleClass().add("home-subtitle");
        name.setWrapText(true);
        HBox.setHgrow(name, javafx.scene.layout.Priority.ALWAYS);
        name.setMaxWidth(Double.MAX_VALUE);
        final Button back = new Button(NeoText.get("rotation.restore"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(USE_PREF_SIZE);
        back.setOnAction(ev -> onRestore.accept(e.getCode()));
        return tile(new HBox(10, name, back), width);
    }

    private static Region tile(final HBox box, final double width) {
        box.setAlignment(Pos.CENTER_LEFT);
        box.getStyleClass().add("stat-tile");
        box.setPadding(new Insets(8, 12, 8, 12));
        box.setPrefWidth(width);
        return box;
    }

    private static String name(final CardEdition e) {
        return e.getName() + "  ·  " + SeriesSetupScreen.year(e);
    }

    private void repaint() {
        final String why = problem.apply(out);
        go.setDisable(out.isEmpty() || why != null);
        go.setText(NeoText.get("rotation.go", out.size()));
        final int n = why == null && !out.isEmpty() ? lost.applyAsInt(out) : 0;
        note.setText(why != null ? NeoText.get(why) : n == 0 ? "" : NeoText.get("rotation.lost", n));
    }
}
