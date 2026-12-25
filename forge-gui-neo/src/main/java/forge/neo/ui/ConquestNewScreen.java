package forge.neo.ui;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestSession;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Empezar una conquista, en tres pasos: el plano, tu comandante y tu planeswalker
 * (con el nombre). Cada paso depende del anterior — los comandantes son los del
 * plano, y los planeswalkers los de los colores del comandante — asi que van uno
 * detras de otro y no los tres a la vez.
 */
public final class ConquestNewScreen extends ConquestPage {

    public interface Actions {
        /** Ya elegido todo. Con {@code failed} dice por que no puede. */
        void create(String name, String plane, PaperCard commander, PaperCard walker, Consumer<String> failed);

        void back();
    }

    private final List<ConquestSession.Plane> planes;
    private final Runner runner;
    private final Actions actions;
    private final Label step = label("", "cq-step");
    private final Label hint = label("", "cq-body");
    private final StackPane body = new StackPane();
    private final Button next = new Button();
    private final TextField name = new TextField();

    private int at;
    private ConquestSession.Plane plane;
    private PaperCard commander;
    private PaperCard walker;

    public ConquestNewScreen(final List<ConquestSession.Plane> planes, final String suggested, final Runner runner,
                             final Actions actions) {
        super(NeoText.get("conquest.new"), null);
        this.planes = planes;
        this.runner = runner;
        this.actions = actions;
        name.setText(suggested);
        name.setPrefColumnCount(20);
        name.textProperty().addListener(o -> paintNext());
        final VBox head = new VBox(2, step, hint);
        head.setPadding(new Insets(14, 22, 4, 22));
        final VBox all = new VBox(head, body);
        VBox.setVgrow(body, Priority.ALWAYS);
        layout.setCenter(all);
        next.getStyleClass().addAll("btn-primary", "btn-play");
        next.setOnAction(e -> forward());
        footer(this::backward, next);
        show(0);
    }

    private void show(final int to) {
        at = to;
        step.setText(NeoText.get("conquest.new.step", at + 1, NeoText.get("conquest.new.step" + (at + 1))));
        switch (at) {
            case 0 -> planesStep();
            case 1 -> commanderStep();
            default -> walkerStep();
        }
        paintNext();
    }

    private void paintNext() {
        next.setText(NeoText.get(at < 2 ? "conquest.new.next" : "conquest.new.start"));
        next.setDisable(at == 0 ? plane == null : at == 1 ? commander == null
                : walker == null || name.getText().isBlank());
    }

    private void backward() {
        if (at == 0) {
            actions.back();
        } else {
            show(at - 1);
        }
    }

    private void forward() {
        if (at < 2) {
            show(at + 1);
        } else {
            actions.create(name.getText(), plane.name(), commander, walker,
                    why -> tell(NeoText.get("conquest.new"), why));
        }
    }

    // ------------------------------------------------------------------

    private void planesStep() {
        hint.setText(plane == null ? NeoText.get("conquest.new.plane") : plane.description());
        final FlowPane flow = new FlowPane(16, 16);
        flow.setPadding(new Insets(14, 22, 22, 22));
        final List<Node> tiles = new ArrayList<>();
        for (final ConquestSession.Plane p : planes) {
            final StackPane[] tile = new StackPane[1];
            tile[0] = plane(p, true, 0, () -> {
                if (plane != p) {
                    commander = null;
                    walker = null;
                }
                plane = p;
                hint.setText(p.description());
                tiles.forEach(t -> mark(t, t == tile[0]));
                paintNext();
            });
            mark(tile[0], p == plane);
            tiles.add(tile[0]);
            flow.getChildren().add(tile[0]);
        }
        final ScrollPane scroll = new ScrollPane(flow);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("rogue-map-scroll");
        body.getChildren().setAll(scroll);
    }

    private void commanderStep() {
        hint.setText(NeoText.get("conquest.new.commander", plane.name()));
        final ConquestCardGrid[] grid = new ConquestCardGrid[1];
        grid[0] = new ConquestCardGrid(UiScale.px(190), null, c -> {
            if (c != commander) {
                walker = null;
            }
            commander = c;
            grid[0].repaintSelection();
            paintNext();
        });
        body.getChildren().setAll(grid[0]);
        final String of = plane.name();
        runner.run(() -> ConquestSession.startCommanders(of), list -> grid[0].setCards(list, c -> c == commander, false));
    }

    private void walkerStep() {
        hint.setText(NeoText.get("conquest.new.walker", CardText.nameOf(commander)));
        final ConquestCardGrid[] grid = new ConquestCardGrid[1];
        grid[0] = new ConquestCardGrid(UiScale.px(190), null, c -> {
            walker = c;
            grid[0].repaintSelection();
            paintNext();
        });
        final HBox named = new HBox(10, label(NeoText.get("conquest.new.name"), "cq-section"), name);
        named.setAlignment(Pos.CENTER_LEFT);
        named.setPadding(new Insets(8, 22, 0, 22));
        final VBox all = new VBox(named, grid[0]);
        VBox.setVgrow(grid[0], Priority.ALWAYS);
        body.getChildren().setAll(all);
        final String of = plane.name();
        final PaperCard lead = commander;
        runner.run(() -> ConquestSession.startWalkers(of, lead), list -> grid[0].setCards(list, c -> c == walker, false));
    }

    /** Solo capturas: elige los primeros y va al paso {@code to}. */
    public void test(final int to) {
        plane = planes.get(0);
        hint.setText(plane.description());
        if (to == 2) {
            final String of = plane.name();
            runner.run(() -> ConquestSession.startCommanders(of).get(0), c -> {
                commander = c;
                show(2);
            });
        } else {
            show(to);
        }
    }
}
