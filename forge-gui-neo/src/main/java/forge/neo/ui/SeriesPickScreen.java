package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.util.CardTranslation;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Elegir UNA carta de una lista larga: el premio de una ronda de la serie, o la
 * que se le quita al rival. Clic para elegirla y el boton de abajo para confirmar:
 * no se deshace, asi que no puede ir de un solo clic.
 */
public class SeriesPickScreen extends BorderPane {

    private PaperCard picked;

    /**
     * @param take el texto del boton que confirma
     * @param skip el del que no elige ninguna, o null si hay que elegir
     * @param onPick la elegida, o null si no quiere ninguna
     */
    public SeriesPickScreen(final String title, final String note, final List<PaperCard> cards, final String take,
                            final String skip, final Consumer<PaperCard> onPick, final Runnable onBack) {
        getStyleClass().addAll("table-root", "home");
        final Label head = new Label(title);
        head.getStyleClass().add("home-title");
        final Label sub = new Label(note);
        sub.getStyleClass().add("home-subtitle");
        final VBox top = new VBox(2, head, sub);
        top.setAlignment(Pos.CENTER);
        top.setPadding(new Insets(24, 20, 6, 20));
        setTop(top);

        final Button go = new Button(take);
        go.getStyleClass().addAll("btn-primary", "btn-play");
        go.setId("series-take");
        go.setMinWidth(Region.USE_PREF_SIZE);
        go.setDisable(true);
        go.setOnAction(e -> onPick.accept(picked));
        final Label name = new Label();
        name.getStyleClass().add("quest-ok");

        final ConquestCardGrid[] grid = new ConquestCardGrid[1];
        grid[0] = new ConquestCardGrid(UiScale.px(150), c -> null, c -> {
            picked = c;
            name.setText(CardTranslation.getTranslatedName(c.getName()));
            go.setDisable(false);
            grid[0].repaintSelection();
        });
        final TextField search = new TextField();
        search.setPromptText(NeoText.get("series.search"));
        search.getStyleClass().add("text-input");
        search.setMaxWidth(UiScale.px(320));
        search.textProperty().addListener((o, was, is) -> {
            final String q = is == null ? "" : is.trim().toLowerCase(Locale.ROOT);
            final List<PaperCard> some = new ArrayList<>();
            for (final PaperCard c : cards) {
                if (q.isEmpty() || c.getName().toLowerCase(Locale.ROOT).contains(q)
                        || CardTranslation.getTranslatedName(c.getName()).toLowerCase(Locale.ROOT).contains(q)) {
                    some.add(c);
                }
            }
            grid[0].setCards(some, c -> c == picked, false);
        });
        grid[0].setCards(cards, c -> c == picked, false);
        VBox.setVgrow(grid[0], Priority.ALWAYS);
        final VBox body = new VBox(8, search, grid[0]);
        body.setPadding(new Insets(4, 30, 6, 30));
        setCenter(body);

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(12, gap, name);
        if (skip != null) {
            final Button none = new Button(skip);
            none.getStyleClass().add("btn-secondary");
            none.setMinWidth(Region.USE_PREF_SIZE);
            none.setOnAction(e -> onPick.accept(null));
            footer.getChildren().add(0, none);
        }
        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("btn-secondary");
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(e -> onBack.run());
        footer.getChildren().addAll(back, go);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("home-footer");
        footer.setPadding(new Insets(14, 30, 22, 30));
        setBottom(footer);
        CardZoom.install(this);
    }
}
