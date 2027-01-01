package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.ascent.AscentPool;
import forge.neo.league.League;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** Montar una liga: el formato, a cuantas partidas, con que expansiones y, en Commander, con quien. */
public class LeagueSetupScreen extends LeaguePage {

    public interface Actions {
        void start(AscentPool pool, boolean bestOfThree, PaperCard commander);

        void back();
    }

    private final TextField search = new TextField();
    private final ConquestCardGrid grid = new ConquestCardGrid(UiScale.px(132), null, this::choose);
    private final VBox commanders = panel(heading("league.setup.commander"));
    private final Label chosen = label("", "cq-dim");
    private final Label problem = label("", "cq-warn");
    private final SetPoolPicker picker;
    private final Button go;

    private boolean commander;
    private boolean bestOfThree;
    private PaperCard mine;
    private List<PaperCard> all = List.of();

    public LeagueSetupScreen(final Actions actions, final boolean startCommander) {
        super(0, NeoText.get("league.setup.title"), NeoText.get("league.setup.subtitle"));
        commander = startCommander;

        final HBox format = ConquestPage.choice(List.of(NeoText.get("league.kind.standard"),
                NeoText.get("league.kind.commander")), commander ? 1 : 0, i -> {
                    commander = i == 1;
                    refresh(true);
                });
        final HBox games = ConquestPage.choice(List.of(NeoText.get("series.games.1"), NeoText.get("series.games.3")),
                0, i -> bestOfThree = i == 1);
        final VBox first = panel(option("league.setup.format", format), option("league.setup.games", games));
        first.setMinWidth(UiScale.px(270));

        picker = new SetPoolPicker(p -> refresh(true), this::describe);
        final VBox sets = panel(heading("league.setup.sets"), label(NeoText.get("league.setup.sets.note"), "cq-dim"), picker);

        search.setPromptText(NeoText.get("league.setup.search"));
        search.getStyleClass().add("text-input");
        search.setMaxWidth(UiScale.px(360));
        search.textProperty().addListener((o, was, is) -> filter());
        grid.setPrefHeight(UiScale.px(470));
        commanders.getChildren().addAll(label(NeoText.get("league.setup.commander.note"), "cq-dim"),
                new HBox(16, search, chosen), grid);
        ((HBox) commanders.getChildren().get(2)).setAlignment(Pos.CENTER_LEFT);

        HBox.setHgrow(sets, javafx.scene.layout.Priority.ALWAYS);
        final VBox content = new VBox(16, new HBox(16, first, sets), commanders);
        content.setMaxWidth(UiScale.px(1180));
        content.setPadding(new Insets(20));
        final VBox centre = new VBox(content);
        centre.setAlignment(Pos.TOP_CENTER);
        final ScrollPane scroll = new ScrollPane(centre);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);

        go = main(NeoText.get("league.setup.start"), () -> {
            picker.flush();
            if (reason() == null) {
                actions.start(picker.pool(), bestOfThree, commander ? mine : null);
            }
        });
        footer(actions::back, go, problem);
        refresh(false);
    }

    private static VBox option(final String key, final Node what) {
        return new VBox(8, heading(key), what);
    }

    private String[] describe(final AscentPool p) {
        final String why = League.problem(p, commander);
        if (why != null) {
            return new String[] {problemText(why), "problem"};
        }
        final String count = String.format(Locale.getDefault(), "%,d", p.spellCount());
        return new String[] {commander ? NeoText.get("league.setup.count.commander", count, p.commanderCount())
                : NeoText.get("league.setup.count", count), null};
    }

    private static String problemText(final String key) {
        return key.endsWith(".few") ? NeoText.get("league.problem.few") : NeoText.get(key);
    }

    /** Por que no se puede empezar, ya escrito, o null. */
    private String reason() {
        final String why = League.problem(picker.pool(), commander);
        return why != null ? problemText(why)
                : commander && mine == null ? NeoText.get("league.setup.needCommander") : null;
    }

    private void refresh(final boolean describe) {
        commanders.setVisible(commander);
        commanders.setManaged(commander);
        if (commander) {
            all = League.problem(picker.pool(), true) == null
                    ? forge.neo.custom.CustomEverywhere.withCommanders(League.commanders(picker.pool())) : List.of();
            if (mine != null && all.stream().noneMatch(c -> c.getName().equals(mine.getName()))) {
                mine = null;
            }
            filter();
        }
        if (describe) {
            picker.refresh();
        }
        state();
    }

    private void filter() {
        final String q = search.getText() == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
        final List<PaperCard> shown = new ArrayList<>();
        for (final PaperCard c : all) {
            if (q.isEmpty() || c.getName().toLowerCase(Locale.ROOT).contains(q)
                    || forge.util.CardTranslation.getTranslatedName(c.getName()).toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(c);
            }
        }
        grid.setCards(shown, c -> c.equals(mine), false);
    }

    private void choose(final PaperCard c) {
        mine = c;
        grid.repaintSelection();
        state();
    }

    private void state() {
        chosen.setText(mine == null ? "" : NeoText.get("league.setup.chosen",
                forge.util.CardTranslation.getTranslatedName(mine.getName())));
        final String why = reason();
        problem.setText(why == null ? "" : why);
        go.setDisable(why != null);
    }

    /** Solo capturas. */
    void pickFirstForTest() {
        if (!all.isEmpty()) {
            choose(all.get(0));
        }
    }
}
