package forge.neo.ui;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.lute.LuteEvent;
import forge.neo.lute.LutePick;
import forge.neo.lute.LuteText;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Cambiar cartas tuyas por otras: eliges el cambio, tocas las que das y sale lo que recibes. */
public class LuteTradeScreen extends LeaguePage {

    public interface Actions {
        void back();
    }

    private final LuteEvent event;
    private final LutePick.Trade pick;
    private final HBox colours = new HBox(10);
    private final Label count = label("", "lg-side");
    private final Button go;
    private final LutePickGrid grid;

    public LuteTradeScreen(final LuteEvent event, final Consumer<List<PaperCard>> got, final Actions actions) {
        super(-1, NeoText.get("lute.trade.title"), NeoText.get("lute.trade.left", event.tradesLeft()));
        this.event = event;
        this.pick = new LutePick.Trade(event);
        go = main(NeoText.get("lute.trade.go"), () -> {
            final List<PaperCard> in = pick.confirm();
            if (in == null) {
                tell(NeoText.get("lute.trade.title"), NeoText.get("lute.trade.failed"));
            } else {
                got.accept(in);
            }
        });
        final List<LutePick.Deal> all = Arrays.asList(LutePick.Deal.values());
        final HBox deals = ConquestPage.choice(all.stream().map(d -> LuteText.deal(pick, d)).toList(), 0, i -> {
            pick.deal(all.get(i));
            refresh();
        });
        final HBox kinds = ConquestPage.choice(LutePick.COLOURS.stream().map(LuteText::colour).toList(), 0,
                i -> pick.colour(LutePick.COLOURS.get(i)));
        colours.getChildren().addAll(label(NeoText.get("lute.trade.colour"), "cq-dim"), kinds);
        colours.setAlignment(Pos.CENTER_LEFT);
        final VBox top = new VBox(10, deals, colours);
        top.setPadding(new Insets(14, 20, 4, 20));
        footer(actions::back, go, count);
        grid = new LutePickGrid(pick, this::caption, this::state);
        VBox.setVgrow(grid, Priority.ALWAYS);
        layout.setCenter(new VBox(top, grid));
        refresh();
    }

    private void refresh() {
        final boolean on = pick.deal() == LutePick.Deal.COLOUR;
        colours.setVisible(on);
        colours.setManaged(on);
        grid.paint(true);
    }

    private String caption(final PaperCard c) {
        final int n = pick.count(c);
        final String have = pick.spare(c) == 0 ? NeoText.get("lute.trade.inDeck") : "x" + pick.owned(c);
        return LuteText.rarity(c) + "   \u00b7   " + (n > 0 ? NeoText.get("lute.trade.picked", n, pick.owned(c)) : have);
    }

    private void state() {
        count.setText(NeoText.get("lute.pick.count", pick.picked().size(), pick.total()));
        go.setDisable(!pick.complete() || event.tradesLeft() == 0);
    }
}
