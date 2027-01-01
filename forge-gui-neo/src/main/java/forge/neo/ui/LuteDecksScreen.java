package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LutePracticeSession;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Named build plans inside a tournament; no global deck storage. */
public final class LuteDecksScreen extends BorderPane {
    public interface Actions {
        void create(String name);
        void select(String name);
        void rename(String old,String name);
        void delete(String name);
        void back();
    }
    public LuteDecksScreen(LutePracticeSession session,boolean creating,Actions actions) {
        setId("lute-decks-screen");getStyleClass().addAll("table-root","home","lute-screen");
        var title=new Label(creating?NeoText.get("lute.newDeck"):NeoText.get("lute.yourEventDecks"));title.getStyleClass().add("home-title");
        var subtitle=new Label(NeoText.get("lute.allBuildsUseTheSameTournamentCollection"));
        subtitle.getStyleClass().add("caption");subtitle.setWrapText(true);
        var heading=new VBox(6,title,subtitle);heading.setAlignment(Pos.CENTER);heading.setPadding(new Insets(22));setTop(heading);
        var list=new VBox(10);list.setAlignment(Pos.TOP_CENTER);list.setPadding(new Insets(12,24,24,24));
        var input=new TextField(session.nextDeckName()); input.setId("lute-new-deck-name");input.setPromptText(NeoText.get("lute.deckName"));
        var create=button(NeoText.get("lute.createEdit"),true,"lute-create-deck");create.setDisable(session.deckNames().size()>=LutePracticeSession.MAX_DECKS);
        create.setOnAction(e->actions.create(input.getText()));
        var add=new HBox(10,new Label(NeoText.get("lute.newDeck")),input,create);add.setAlignment(Pos.CENTER_LEFT);
        add.setPadding(new Insets(12));add.setMaxWidth(900);add.getStyleClass().add("lute-panel");HBox.setHgrow(input,Priority.ALWAYS);
        list.getChildren().add(add);
        int index=0;
        for(var name:session.deckNames()){
            var d=session.deck(name);boolean active=name.equals(session.activeDeckName());
            var label=new Label(name);label.setStyle("-fx-font-weight: bold; -fx-font-size: 1.15em;");label.setWrapText(true);
            var meta=new Label(d.getMain().countAll()+NeoText.get("lute.cards4")+(active?NeoText.get("lute.activeDeck"):NeoText.get("lute.savedBuild2")));
            meta.getStyleClass().add("caption");var info=new VBox(5,label,meta);HBox.setHgrow(info,Priority.ALWAYS);
            var pick=button(active?NeoText.get("lute.active2"):NeoText.get("lute.useDeck"),!active,"lute-deck-select-"+index);
            pick.setDisable(active);pick.setOnAction(e->actions.select(name));
            var rename=button(NeoText.get("lute.rename"),false,"lute-deck-rename-"+index);
            rename.setOnAction(e->{var dialog=new TextInputDialog(name);dialog.setTitle(NeoText.get("lute.renameDeck"));dialog.setHeaderText(NeoText.get("lute.deckName"));dialog.showAndWait().ifPresent(n->actions.rename(name,n));});
            var delete=button(NeoText.get("lute.delete"),false,"lute-deck-delete-"+index);delete.setDisable(session.deckNames().size()==1);
            delete.setOnAction(e->{
                var confirm=new Alert(Alert.AlertType.CONFIRMATION,NeoText.get("lute.deleteBuild")+name+NeoText.get("lute.yourOwnedCardsWillNotBeRemoved"),ButtonType.CANCEL,ButtonType.OK);
                if(confirm.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)actions.delete(name);
            });
            var row=new HBox(10,info,pick,rename,delete);row.setAlignment(Pos.CENTER_LEFT);row.setPadding(new Insets(14));row.setMaxWidth(900);
            row.getStyleClass().add("lute-panel");list.getChildren().add(row);index++;
        }
        var scroll=new ScrollPane(list);scroll.setFitToWidth(true);scroll.getStyleClass().add("dialog-scroll");setCenter(scroll);
        var status=new Label(session.message());status.setWrapText(true);status.getStyleClass().add("caption");
        var back=button(NeoText.get("lute.back"),false,"lute-decks-back");back.setOnAction(e->actions.back());
        var gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
        var footer=new HBox(10,status,gap,back);footer.setAlignment(Pos.CENTER_RIGHT);footer.setPadding(new Insets(12,24,20,24));setBottom(footer);
        if(creating)javafx.application.Platform.runLater(()->{input.requestFocus();input.selectAll();});
    }
    private static Button button(String text,boolean primary,String id){var b=new Button(text);b.setId(id);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;}
}
