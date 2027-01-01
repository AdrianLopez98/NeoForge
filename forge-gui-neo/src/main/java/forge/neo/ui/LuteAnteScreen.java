package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.lute.LuteEvent;
import forge.neo.lute.LutePick;
import forge.neo.lute.LuteText;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

/** La apuesta: que cartas cambian de manos. Se eligen del mazo de quien ha perdido. */
public class LuteAnteScreen extends LeaguePage {

    public interface Actions {
        void done(LuteEvent.News news);

        void back();
    }

    private final Label count = label("", "lg-side");
    private final Button go;

    public LuteAnteScreen(final LuteEvent event, final Actions actions) {
        super(-1, NeoText.get("lute.ante.title"), NeoText.get(event.anteIsYours() ? "lute.ante.won" : "lute.ante.lost",
                LuteText.name(event, event.anteRival()), event.anteTotal()));
        final LutePick.Ante pick = new LutePick.Ante(event);
        go = main(NeoText.get(event.anteIsYours() ? "lute.ante.take" : "lute.ante.give"), () -> {
            final LuteEvent.News n = pick.confirm();
            if (n != null) {
                actions.done(n);
            }
        });
        footer(actions::back, go, count);
        layout.setCenter(new LutePickGrid(pick, c -> LuteText.rarity(c)
                + (pick.count(c) > 1 ? "   \u00b7   x" + pick.count(c) : ""), () -> {
                    count.setText(NeoText.get("lute.pick.count", pick.picked().size(), pick.total()));
                    go.setDisable(!pick.complete());
                }));
    }
}
