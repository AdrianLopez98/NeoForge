package forge.neo.ui;

import forge.deck.Deck;
import forge.neo.NeoText;
import forge.neo.deck.DeckDiff;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * <b>Comparar dos mazos</b> (Discord, 18-12-2026): que cartas salen y cuales
 * entran de uno a otro, por secciones. Las cuentas son de {@link DeckDiff}; esto
 * solo las pinta: a la izquierda lo que solo esta en el primero (en rojo, "−2"),
 * a la derecha lo que solo esta en el segundo (en verde, "+1"). "Invertir" da la
 * vuelta a la comparacion sin volver a elegir.
 *
 * <p>Es una CONSULTA: no cambia ningun mazo. Se abre desde "Mas..." de un mazo
 * en el selector ({@code HomeScreen.askCompare}).
 */
public class DeckDiffView extends VBox {

    private Deck from;
    private Deck to;
    private final Label direction = new Label();
    private final Label summary = new Label();
    private final VBox body = new VBox(14);

    public DeckDiffView(final Deck from, final Deck to, final Runnable onClose) {
        this.from = from;
        this.to = to;
        getStyleClass().addAll("dialog", "deck-diff");
        setSpacing(12);
        setPadding(new Insets(18, 20, 16, 20));
        setMaxWidth(Region.USE_PREF_SIZE);
        setMaxHeight(Region.USE_PREF_SIZE);

        final Label heading = new Label(NeoText.get("deck.compare.title"));
        heading.getStyleClass().add("dialog-title");
        direction.getStyleClass().add("dialog-text");
        direction.setWrapText(true);
        direction.setMaxWidth(UiScale.px(700));
        summary.getStyleClass().add("dialog-note");
        summary.setWrapText(true);
        summary.setMaxWidth(UiScale.px(700));
        final Label hint = new Label(NeoText.get("deck.compare.hint"));
        hint.getStyleClass().add("dialog-note");
        hint.setWrapText(true);
        hint.setMaxWidth(UiScale.px(700));

        final ScrollPane scroll = new ScrollPane(body);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportWidth(UiScale.px(700));
        scroll.setPrefViewportHeight(UiScale.px(420));
        VBox.setVgrow(scroll, Priority.ALWAYS);

        final Button swap = new Button(NeoText.get("deck.compare.swap"));
        swap.getStyleClass().add("btn-secondary");
        swap.setOnAction(e -> {
            final Deck was = this.from;
            this.from = this.to;
            this.to = was;
            fill();
        });
        final Button close = new Button(NeoText.get("common.close"));
        close.getStyleClass().add("btn-primary");
        close.setOnAction(e -> onClose.run());
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(8, swap, gap, close);
        footer.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(heading, direction, summary, scroll, hint, footer);
        fill();
    }

    private void fill() {
        final DeckDiff diff = DeckDiff.of(from, to);
        direction.setText(name(from) + "  →  " + name(to));
        summary.setText(diff.isSame() ? NeoText.get("deck.compare.same")
                : NeoText.get("deck.compare.summary", diff.common(), diff.removedCopies(), diff.addedCopies()));
        body.getChildren().clear();
        for (final DeckDiff.Section s : diff.sections()) {
            final Label title = new Label(s.section().getLocalizedName());
            title.getStyleClass().add("deck-diff-section");

            final GridPane grid = new GridPane();
            grid.setHgap(UiScale.px(24));
            grid.setVgap(2);
            final ColumnConstraints half = new ColumnConstraints();
            half.setPercentWidth(50);
            grid.getColumnConstraints().addAll(half, half);

            final Label left = new Label(NeoText.get("deck.compare.only", name(from)));
            left.getStyleClass().add("deck-diff-head");
            final Label right = new Label(NeoText.get("deck.compare.only", name(to)));
            right.getStyleClass().add("deck-diff-head");
            grid.add(left, 0, 0);
            grid.add(right, 1, 0);
            int row = 1;
            for (final DeckDiff.Change c : s.removed()) {
                grid.add(line("−" + c.count() + "  " + cardName(c.name()), "deck-diff-out"), 0, row++);
            }
            row = 1;
            for (final DeckDiff.Change c : s.added()) {
                grid.add(line("+" + c.count() + "  " + cardName(c.name()), "deck-diff-in"), 1, row++);
            }
            body.getChildren().addAll(title, grid);
        }
    }

    private static Label line(final String text, final String style) {
        final Label l = new Label(text);
        l.getStyleClass().addAll("dialog-text", style);
        l.setWrapText(true);
        l.setMinHeight(Region.USE_PREF_SIZE);
        return l;
    }

    /** El nombre de la carta en el idioma del juego, como en el resto del constructor. */
    private static String cardName(final String name) {
        final String t = forge.util.CardTranslation.getTranslatedName(name);
        return t == null || t.isBlank() ? name : t;
    }

    private static String name(final Deck deck) {
        return deck == null ? "" : deck.getName();
    }
}
