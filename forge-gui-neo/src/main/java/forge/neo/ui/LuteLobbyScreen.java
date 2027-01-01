package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LutePracticeSession;
import forge.neo.lute.LuteStartingEvent;
import forge.model.FModel;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Pool lobby for practice matches, not a simulated tournament bracket. */
public final class LuteLobbyScreen extends BorderPane {
    public interface Actions {
        void editDeck();
        default void newDeck() {}
        default void changeDeck() {}
        default void collection() {}
        void trade();
        void play(int opponent, int games);
        void newPool();
        void save();
        void back();
    }

    public LuteLobbyScreen(LutePracticeSession session, Actions actions) {
        getStyleClass().addAll("table-root", "home", "lute-screen");
        setId("lute-lobby");
        var human = session.players().get(0);
        Label title = new Label("L.U.T.E.");
        title.getStyleClass().add("home-title");
        Label subtitle = caption(NeoText.get("lute.practiceLobby") + (session.settings().sealed()?String.join(" · ",session.settings().expansionLabels()):edition(human.edition())));
        Label notice = caption(NeoText.get("lute.progressSavesAutomaticallyAfterGeneratingAPool"));
        Label saved = caption(session.saveStatus());
        saved.setId("lute-save-status");
        if (session.saveStatus().startsWith(NeoText.get("lute.notSaved"))) saved.setStyle("-fx-text-fill: -neo-danger;");
        VBox header = new VBox(4, title, subtitle, notice, saved);
        header.setAlignment(Pos.CENTER); header.setPadding(new Insets(20, 25, 12, 25));
        setTop(header);

        Label record = new Label(session.wins() + NeoText.get("lute.wins2") + session.losses() + NeoText.get("lute.losses"));
        record.setStyle("-fx-font-size: 1.3em; -fx-font-weight: bold;");
        Label pool = caption(session.owned(0).size() + NeoText.get("lute.ownedCards2") + session.humanDeck().getMain().countAll() + NeoText.get("lute.cardsInMainDeckMinimum")+session.settings().deckSize()+")");
        Label status = caption(session.message());
        String problem = session.deckProblem();
        if (problem != null) status.setText(status.getText() + "  " + problem);
        Button edit = button(NeoText.get("lute.editBuildDeck"), true);
        edit.setId("lute-edit");
        edit.setOnAction(e -> actions.editDeck());

        Label opponentsTitle = new Label(NeoText.get("lute.selectAnOpponent"));
        opponentsTitle.setStyle("-fx-font-size: 1.15em; -fx-font-weight: bold;");
        ListView<LuteStartingEvent.Participant> opponents = new ListView<>();
        opponents.setId("lute-opponents");
        opponents.getItems().setAll(session.players().subList(1, session.players().size()));
        opponents.setPrefHeight(315);
        opponents.setCellFactory(v -> new ListCell<>() {
            @Override protected void updateItem(LuteStartingEvent.Participant player, boolean empty) {
                super.updateItem(player, empty);
                setText(empty || player == null ? null
                        : session.playerName(player.id()) + "  ·  " + (session.settings().sealed()?NeoText.get("lute.sealed2"):edition(player.edition()))
                           + "  ·  " + player.deck().getMain().countAll() + NeoText.get("lute.cards2"));
            }
        });
        opponents.getSelectionModel().select(session.opponent() - 1);
        ToggleGroup games = new ToggleGroup();
        RadioButton bo1 = new RadioButton(NeoText.get("lute.bestOfOne")), bo3 = new RadioButton(NeoText.get("lute.bestOfThree"));
        bo1.setToggleGroup(games); bo3.setToggleGroup(games);
        bo1.setId("lute-bo1"); bo3.setId("lute-bo3");
        (session.games() == 3 ? bo3 : bo1).setSelected(true);
        Runnable rememberChoice = () -> {
            var selectedOpponent = opponents.getSelectionModel().getSelectedItem();
            if (selectedOpponent != null) session.select(selectedOpponent.id(), bo3.isSelected() ? 3 : 1);
        };
        opponents.getSelectionModel().selectedItemProperty().addListener((o, old, selectedOpponent) -> rememberChoice.run());
        games.selectedToggleProperty().addListener((o, old, selectedFormat) -> rememberChoice.run());

        Button play = button(NeoText.get("lute.playPracticeMatch"), true);
        play.setId("lute-play");
        play.setDisable(problem != null || opponents.getItems().isEmpty());
        play.setOnAction(e -> {
            var selected = opponents.getSelectionModel().getSelectedItem();
            if (selected != null) actions.play(selected.id(), bo3.isSelected() ? 3 : 1);
        });
        Button trade = button(NeoText.get("lute.tradeCards"),false); trade.setId("lute-trade");
        trade.setVisible(session.tradeConfig().enabled()); trade.setManaged(trade.isVisible());
        trade.setOnAction(e -> actions.trade());
        Button freshDeck=button(NeoText.get("lute.newDeck2"),false);freshDeck.setId("lute-new-deck");freshDeck.setOnAction(e->actions.newDeck());
        Button change=button(NeoText.get("lute.changeDeck"),false);change.setId("lute-change-deck");change.setOnAction(e->actions.changeDeck());
        Button collection=button(NeoText.get("lute.collection"),false);collection.setId("lute-collection");collection.setOnAction(e->actions.collection());
        VBox content = new VBox(12, record, pool, new Label(NeoText.get("lute.activeDeck2")+session.activeDeckName()), status, new FlowPane(8,8,edit,freshDeck,change,collection,trade), new Separator(), opponentsTitle,
                opponents, new HBox(18, bo1, bo3), play);
        content.setPadding(new Insets(12, 32, 16, 32));
        content.setMaxWidth(920);
        content.getStyleClass().add("lute-panel");
        VBox.setVgrow(opponents, Priority.ALWAYS);
        StackPane centered = new StackPane(content);
        centered.setAlignment(Pos.TOP_CENTER);
        ScrollPane scroll = new ScrollPane(centered);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        setCenter(scroll);

        Button save = button(NeoText.get("lute.saveProgress"), true);
        save.setId("lute-save");
        save.setOnAction(e -> actions.save());
        Button back = button(NeoText.get("lute.saveMainMenu"), false);
        back.setId("lute-save-back");
        back.setOnAction(e -> actions.back());
        Button fresh = button(NeoText.get("lute.back"), false);
        fresh.setId("lute-back-to-events");
        fresh.setTooltip(new Tooltip(NeoText.get("lute.returnToYourSavedLUT")));
        fresh.setOnAction(e -> actions.newPool());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox footer = new HBox(10, caption(NeoText.get("lute.poolSeed") + session.seed()), gap, save, back, fresh);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(10, 28, 20, 28));
        setBottom(footer);
    }

    private static String edition(String code) {
        var edition = FModel.getMagicDb().getEditions().get(code);
        return edition == null ? code : edition.getName() + " (" + code + ")";
    }
    private static Label caption(String s) {
        Label l = new Label(s); l.getStyleClass().add("caption"); l.setWrapText(true); return l;
    }
    private static Button button(String s, boolean primary) {
        Button b = new Button(s); b.getStyleClass().add(primary ? "btn-primary" : "btn-secondary"); return b;
    }
}
