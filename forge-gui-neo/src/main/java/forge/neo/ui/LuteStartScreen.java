package forge.neo.ui;

import java.util.List;

import forge.neo.NeoText;
import forge.neo.lute.LuteEvents.Saved;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** La entrada de L.U.T.E.: los torneos que tienes a medias, como se juega y de quien es la idea. */
public class LuteStartScreen extends LeaguePage {

    public interface Actions {
        void open(Saved s);

        void create();

        void rename(Saved s, String name);

        void delete(Saved s);

        void back();
    }

    private static final int WHAT = 4;
    private static final int SEALED = 3;

    private final Actions actions;

    public LuteStartScreen(final List<Saved> events, final Actions actions) {
        super(-1, NeoText.get("menu.lute"), NeoText.get("lute.subtitle"));
        this.actions = actions;

        final VBox what = panel(heading("league.what.title"));
        for (int i = 1; i <= WHAT; i++) {
            what.getChildren().add(LeagueStartScreen.point(NeoText.get("lute.what." + i)));
        }
        final VBox sealed = panel(heading("lute.sealed.title"));
        for (int i = 1; i <= SEALED; i++) {
            sealed.getChildren().add(LeagueStartScreen.point(NeoText.get("lute.sealed." + i)));
        }
        sealed.getChildren().add(label(NeoText.get("lute.credit"), "cq-dim"));
        final HBox texts = new HBox(16, what, sealed);
        HBox.setHgrow(what, Priority.ALWAYS);
        HBox.setHgrow(sealed, Priority.ALWAYS);
        what.setPrefWidth(px(520));
        sealed.setPrefWidth(px(520));

        final VBox content = new VBox(22);
        if (!events.isEmpty()) {
            final VBox saves = new VBox(10, heading("lute.yours"));
            for (final Saved s : events) {
                saves.getChildren().add(row(s));
            }
            content.getChildren().add(saves);
        }
        content.getChildren().add(texts);
        content.setFillWidth(true);
        roomy(content);
        content.setMaxWidth(px(1120));
        content.setPadding(new Insets(24, 20, 24, 20));
        final VBox centre = new VBox(content);
        centre.setAlignment(Pos.TOP_CENTER);
        final ScrollPane scroll = new ScrollPane(centre);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);
        footer(actions::back, main(NeoText.get("lute.new"), actions::create));
    }

    private Region row(final Saved s) {
        final Label name = label(s.name(), "lg-save-name");
        final VBox text = new VBox(2, name);
        if (s.readable()) {
            text.getChildren().addAll(label(s.kind(), "cq-dim"), label(s.where(), "cq-dim"));
        } else {
            text.getChildren().add(label(NeoText.get("lute.broken"), "cq-warn"));
        }
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        final HBox row = new HBox(14, text, ConquestPage.button("league.delete", "btn-secondary",
                () -> ask(NeoText.get("league.delete"), NeoText.get("lute.delete.ask", s.name()),
                        NeoText.get("questPick.delete.yes"), () -> actions.delete(s))));
        if (s.readable()) {
            final Button go = ConquestPage.button(s.over()
                    ? "league.watch" : "league.continue", "btn-primary", () -> actions.open(s));
            row.getChildren().addAll(ConquestPage.button("deck.rename", "btn-secondary", () -> askName(s)), go);
            row.getStyleClass().add("lg-save");
            row.setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    actions.open(s);
                }
            });
        }
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 16, 12, 18));
        row.getStyleClass().add("lg-panel");
        return row;
    }

    private void askName(final Saved s) {
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(TextDialog.line(NeoText.get("deck.rename"), NeoText.get("events.rename.hint", 60), s.name(), text -> {
            dialogs().hide();
            actions.rename(s, text);
        }, dialogs()::hide));
    }
}
