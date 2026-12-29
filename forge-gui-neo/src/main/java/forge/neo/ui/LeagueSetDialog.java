package forge.neo.ui;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import forge.card.CardEdition;
import forge.neo.NeoText;
import javafx.beans.property.ReadOnlyDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Que expansion se suma a la Liga la proxima temporada: una lista con buscador. */
final class LeagueSetDialog extends VBox {

    private final FlowPane grid = new FlowPane(10, 10);
    private final List<CardEdition> all;
    private final CardEdition now;
    private final Consumer<CardEdition> onPick;

    LeagueSetDialog(final List<CardEdition> all, final CardEdition now, final ReadOnlyDoubleProperty screenH,
                    final Consumer<CardEdition> onPick, final Runnable onClose) {
        super(12);
        this.all = all;
        this.now = now;
        this.onPick = onPick;
        getStyleClass().add("dialog");
        setPadding(new Insets(18, 20, 18, 20));
        final double wide = UiScale.px(900);
        setPrefWidth(wide);
        setMaxSize(wide, USE_PREF_SIZE);
        final TextField search = new TextField();
        search.setPromptText(NeoText.get("sealed.search"));
        search.getStyleClass().add("text-input");
        search.textProperty().addListener((o, was, is) -> fill(is));
        final ScrollPane scroll = new ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        // Alto fijo, el de la pantalla: al buscar no se mueve nada.
        scroll.minHeightProperty().bind(screenH.multiply(0.58));
        scroll.prefHeightProperty().bind(screenH.multiply(0.58));
        VBox.setVgrow(scroll, Priority.ALWAYS);
        grid.setPadding(new Insets(2, 6, 2, 2));
        final HBox foot = new HBox(ConquestPage.button("common.back", "btn-secondary", onClose));
        foot.setAlignment(Pos.CENTER_RIGHT);
        getChildren().addAll(LeaguePage.heading("league.newSet.pick"), search, scroll, foot);
        fill("");
    }

    private void fill(final String text) {
        final String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        grid.getChildren().clear();
        for (final CardEdition e : all) {
            if (q.isEmpty() || e.getName().toLowerCase(Locale.ROOT).contains(q)
                    || e.getCode().toLowerCase(Locale.ROOT).contains(q)) {
                grid.getChildren().add(LeaguePacksScreen.tile(e, e == now, () -> onPick.accept(e)));
            }
        }
    }
}
