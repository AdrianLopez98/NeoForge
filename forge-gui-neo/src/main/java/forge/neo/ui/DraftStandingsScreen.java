package forge.neo.ui;

import java.util.List;

import forge.neo.NeoText;
import forge.neo.draft.DraftRun;
import forge.neo.draft.DraftSeason;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

/**
 * <b>La clasificacion de un draft suelto</b> ({@link DraftRun#standings}): la
 * misma tabla que una temporada ({@link SeasonScreen#body}) con una sola
 * columna. No hay nada que hacer aqui mas que mirarla: Volver y ya.
 */
public class DraftStandingsScreen extends BorderPane {

    public DraftStandingsScreen(final DraftRun run, final List<DraftSeason.Standing> table, final Runnable back) {
        getStyleClass().addAll("table-root", "home");

        final Label title = new Label(NeoText.get("draft.standings"));
        title.getStyleClass().add("home-title");
        final String product = run.product();
        final Label sub = new Label(LimitedEventsScreen.title(run)
                + (product.isBlank() ? "" : "  ·  " + product));
        sub.getStyleClass().add("home-subtitle");
        final VBox head = new VBox(4, title, sub);
        head.setAlignment(Pos.CENTER);
        head.setPadding(new Insets(24, 20, 10, 20));
        setTop(head);

        setCenter(SeasonScreen.body(table, false, true));

        final Button button = new Button(NeoText.get("common.back"));
        button.getStyleClass().add("btn-secondary");
        button.setOnAction(e -> back.run());
        setBottom(BackBar.of(button));
    }
}
