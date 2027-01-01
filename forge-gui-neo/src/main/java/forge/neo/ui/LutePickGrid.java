package forge.neo.ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import forge.item.PaperCard;
import forge.neo.lute.LutePick;
import javafx.scene.control.Label;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Las cartas de un {@link LutePick}: cada clic coge una copia mas y, cuando no hay mas, las suelta. */
final class LutePickGrid extends VBox {

    private final LutePick pick;
    private final Runnable changed;
    private final Function<PaperCard, String> caption;
    private final Map<PaperCard, Label> captions = new HashMap<>();
    private final ConquestCardGrid grid;
    private List<PaperCard> shown = List.of();

    LutePickGrid(final LutePick pick, final Function<PaperCard, String> caption, final Runnable changed) {
        this.pick = pick;
        this.caption = caption;
        this.changed = changed;
        grid = new ConquestCardGrid(UiScale.px(150), this::caption, c -> {
            pick.touch(c);
            paint(false);
        });
        VBox.setVgrow(grid, Priority.ALWAYS);
        getChildren().add(grid);
        paint(true);
    }

    private Label caption(final PaperCard c) {
        final Label l = ConquestPage.label(caption.apply(c), "cq-dim");
        l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        captions.put(c, l);
        return l;
    }

    /** Solo se rehace si han cambiado las cartas: tocar una no puede mover la lista de sitio. */
    void paint(final boolean all) {
        final List<PaperCard> now = pick.cards();
        if (all || !now.equals(shown)) {
            shown = now;
            captions.clear();
            grid.setCards(now, c -> pick.count(c) > 0, !all);
        } else {
            grid.repaintSelection();
            captions.forEach((c, l) -> l.setText(caption.apply(c)));
        }
        changed.run();
    }
}
