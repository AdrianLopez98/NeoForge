package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.conquest.ConquestSession;
import java.util.List;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Viajar: tus planos, y los que puedes abrir pagando emblemas. */
public final class ConquestPlanesScreen extends ConquestPage {

    private final Label hint = label("", "cq-body");
    private final Button go = new Button();
    private ConquestSession.Plane chosen;
    private final int cost;
    private final int emblems;

    public ConquestPlanesScreen(final List<ConquestSession.Plane> planes, final int cost, final int shards,
                                final int emblems, final Consumer<String> travel, final Runnable back) {
        super(NeoText.get("conquest.door.planes"), null);
        this.cost = cost;
        this.emblems = emblems;
        money(shards, emblems);
        hint.setText(NeoText.get("conquest.planes.hint", cost));
        hint.setPadding(new Insets(14, 22, 2, 22));
        hint.setMinHeight(UiScale.px(56));
        final FlowPane flow = new FlowPane(16, 16);
        flow.setPadding(new Insets(12, 22, 22, 22));
        for (final ConquestSession.Plane p : planes) {
            final StackPane[] tile = new StackPane[1];
            tile[0] = plane(p, false, cost, () -> {
                chosen = p;
                flow.getChildren().forEach(t -> mark(t, t == tile[0]));
                paint();
            });
            flow.getChildren().add(tile[0]);
        }
        final ScrollPane scroll = new ScrollPane(flow);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("rogue-map-scroll");
        final VBox all = new VBox(hint, scroll);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        layout.setCenter(all);
        go.getStyleClass().addAll("btn-primary", "btn-play");
        go.setOnAction(e -> {
            if (chosen.unlocked()) {
                travel.accept(chosen.name());
            } else {
                // Los emblemas no se devuelven: se pregunta (principio 6).
                ask(NeoText.get("conquest.planes.unlock", chosen.name()),
                        NeoText.get("conquest.planes.unlock.ask", cost, chosen.name()),
                        NeoText.get("conquest.planes.unlock.yes"), () -> travel.accept(chosen.name()));
            }
        });
        footer(back, go);
        paint();
    }

    private void paint() {
        if (chosen != null) {
            hint.setText(chosen.description());
        }
        go.setText(chosen != null && !chosen.unlocked() ? NeoText.get("conquest.planes.unlock", chosen.name())
                : NeoText.get("conquest.planes.go"));
        go.setDisable(chosen == null || chosen.current() || !chosen.unlocked() && emblems < cost);
    }
}
