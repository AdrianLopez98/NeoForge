package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

import forge.neo.NeoText;
import forge.neo.deck.DeckArtSwap;
import forge.neo.deck.DeckEditor;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * <b>Cambiar el arte de todo el mazo</b> ({@link DeckArtSwap}): se marcan
 * expansiones, abajo dice cuantas cartas cambiarian, y se acepta. Con "volver
 * al arte de antes" al lado, que el editor no tiene deshacer.
 *
 * <p>Se abre desde "Cambiar arte" de cualquier carta, y no con un boton propio:
 * la cabecera del editor ya va llena y esto se usa muy de vez en cuando.
 */
final class DeckArtPanel extends VBox {

    private final List<String> sets = new ArrayList<>();
    private final DeckArtSwap swap;
    private final Label count = new Label();
    private final Button go = new Button(NeoText.get("deckArt.go"));
    private final Button between = new Button(NeoText.get("deckArt.between"));
    private final SetChecklist checklist;

    /**
     * @param onDone cuando se ha cambiado o deshecho algo, con cuantas copias
     */
    DeckArtPanel(final DeckEditor editor, final IntConsumer onDone, final Runnable onCancel) {
        super(12);
        getStyleClass().add("dialog");
        setPadding(new Insets(20, 24, 18, 24));
        setPrefWidth(UiScale.px(1040));
        setMaxWidth(Region.USE_PREF_SIZE);
        setMaxHeight(Region.USE_PREF_SIZE);
        swap = editor.artSwap();

        final Label heading = new Label(NeoText.get("deckArt.title"));
        heading.getStyleClass().add("dialog-title");
        final Label hint = new Label(NeoText.get("deckArt.hint"));
        hint.getStyleClass().add("dialog-text");
        hint.setWrapText(true);
        hint.setMinHeight(Region.USE_PREF_SIZE);

        checklist = new SetChecklist(sets,
                new SetChecklist.Style("shop-filter", "keyword-chip", "caption", "btn-secondary"), this::refresh);
        checklist.setEditions(swap.editions(), ed -> SetChecklist.labelOf(ed) + "  ·  " + swap.cardsIn(ed.getCode()));

        between.getStyleClass().add("btn-secondary");
        between.setId("deck-art-between");
        between.setMinWidth(Region.USE_PREF_SIZE);
        between.setTooltip(new Tooltip(NeoText.get("deckArt.between.tip")));
        between.setOnAction(e -> {
            final List<String> all = swap.withBetween(sets);
            sets.clear();
            sets.addAll(all);
            checklist.sync();
            refresh();
        });

        count.getStyleClass().add("dialog-text");
        count.setMinWidth(0);
        final Button undo = new Button(NeoText.get("deckArt.undo"));
        undo.getStyleClass().add("btn-secondary");
        undo.setId("deck-art-undo");
        undo.setVisible(editor.canUndoArtSwap());
        undo.setManaged(editor.canUndoArtSwap());
        undo.setOnAction(e -> onDone.accept(editor.undoArtSwap()));
        final Button cancel = new Button(NeoText.get("common.cancel"));
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> onCancel.run());
        go.getStyleClass().add("btn-primary");
        go.setId("deck-art-go");
        go.setOnAction(e -> onDone.accept(editor.swapAllArt(swap, sets)));
        for (final Button b : new Button[] {undo, cancel, go}) {
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox footer = new HBox(10, undo, gap, cancel, go);
        footer.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(heading, hint, checklist.tools(Pos.CENTER_LEFT, between), checklist, count, footer);
        refresh();
    }

    private void refresh() {
        final int n = swap.count(sets);
        count.setText(sets.isEmpty() ? NeoText.get("deckArt.none") : NeoText.get("deckArt.count", n, swap.total()));
        go.setDisable(n == 0);
        between.setDisable(sets.size() < 2);
    }

    /** Marca esas expansiones, para la captura ({@code -Dneo.deckart.sets=FIN,FIC}). */
    void markForTest(final List<String> codes) {
        sets.clear();
        sets.addAll(codes);
        checklist.sync();
        refresh();
    }
}
