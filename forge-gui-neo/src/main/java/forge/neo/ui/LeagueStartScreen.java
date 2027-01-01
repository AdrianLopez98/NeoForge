package forge.neo.ui;

import java.util.List;
import java.util.function.Consumer;

import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.league.LeagueSeason;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * La puerta de la Liga: de que va, en que se diferencia de la Quest (lo pidio Ana:
 * en el menu, de lejos, parecen lo mismo) y las que tienes empezadas.
 */
public class LeagueStartScreen extends LeaguePage {

    private static final int POINTS = 4;

    public LeagueStartScreen(final List<League> leagues, final Consumer<League> onOpen, final Runnable onNew,
                             final Runnable onBack) {
        super(-1, NeoText.get("league.title"), NeoText.get("league.subtitle"));

        // Las seis, en fila: es lo que hay que subir.
        final HBox ladder = new HBox(px(26));
        ladder.setAlignment(Pos.CENTER);
        for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
            final VBox one = new VBox(6, emblem(d, 84 * ROOM), label(division(d), "lg-ladder-name"));
            one.setAlignment(Pos.CENTER);
            ladder.getChildren().add(one);
        }

        final VBox what = panel(heading("league.what.title"));
        for (int i = 1; i <= POINTS; i++) {
            what.getChildren().add(point(NeoText.get("league.what." + i)));
        }
        final VBox quest = panel(heading("league.quest.title"));
        for (int i = 1; i <= POINTS; i++) {
            quest.getChildren().add(point(NeoText.get("league.quest." + i)));
        }
        final HBox texts = new HBox(16, what, quest);
        HBox.setHgrow(what, Priority.ALWAYS);
        HBox.setHgrow(quest, Priority.ALWAYS);
        what.setPrefWidth(px(520));
        quest.setPrefWidth(px(520));

        final VBox saves = new VBox(10);
        for (final League l : leagues) {
            saves.getChildren().add(save(l, onOpen));
        }
        final VBox content = new VBox(22, ladder, texts);
        if (!leagues.isEmpty()) {
            // Quien ya juega viene a seguir: lo suyo, arriba.
            content.getChildren().add(1, new VBox(10, heading("league.yours"), saves));
        }
        content.setAlignment(Pos.TOP_CENTER);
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
        footer(onBack, main(NeoText.get("league.new"), onNew));
    }

    private Region save(final League l, final Consumer<League> onOpen) {
        final Label name = label(l.title(), "lg-save-name");
        final Label sub = label(NeoText.get(l.isCommander() ? "league.kind.commander" : "league.kind.standard")
                + "   ·   " + NeoText.get("league.season", l.seasonNumber()) + "   ·   "
                + forge.neo.league.LeagueText.when(l)
                + "   ·   " + NeoText.get("league.position", l.position()), "cq-dim");
        final VBox text = new VBox(2, name, sub);
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        final Button delete = ConquestPage.button("league.delete", "btn-secondary", () ->
                ask(NeoText.get("league.delete"), NeoText.get("league.delete.ask", l.label()),
                        NeoText.get("questPick.delete.yes"), () -> {
                            l.delete();
                            onOpen.accept(null);
                        }));
        final Button rename = ConquestPage.button("deck.rename", "btn-secondary", () -> askName(l, name));
        final Button go = ConquestPage.button("league.continue", "btn-primary", () -> onOpen.accept(l));
        final HBox row = new HBox(14, emblem(l.division(), 54 * ROOM), text, delete, rename, go);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(10, 16, 10, 14));
        row.getStyleClass().addAll("lg-panel", "lg-save");
        row.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                onOpen.accept(l);
            }
        });
        return row;
    }

    private void askName(final League l, final Label shown) {
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(TextDialog.line(NeoText.get("deck.rename"), NeoText.get("events.rename.hint", League.MAX_NAME),
                l.title(), text -> {
                    // Aceptar sin tocar nada no convierte "Liga 3" en un nombre puesto.
                    if (!text.strip().equals(l.title())) {
                        l.rename(text);
                        shown.setText(l.title());
                    }
                    dialogs().hide();
                }, dialogs()::hide));
    }

    static Region point(final String text) {
        final Region dot = new Region();
        dot.getStyleClass().add("lg-point");
        dot.setMinSize(7, 7);
        dot.setPrefSize(7, 7);
        dot.setMaxSize(7, 7);
        HBox.setMargin(dot, new Insets(px(5), 0, 0, 0));
        final Label l = label(text, "lg-text");
        HBox.setHgrow(l, Priority.ALWAYS);
        l.setMinHeight(USE_PREF_SIZE);
        final HBox row = new HBox(10, dot, l);
        row.setAlignment(Pos.TOP_LEFT);
        return row;
    }
}
