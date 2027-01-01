package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LuteEventLibrary;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.List;

/** Tournament selection, distinct from the active-event dashboard. */
public final class LuteEventLibraryScreen extends BorderPane {
    public interface Actions {
        void open(String id);
        void rename(String id,String name);
        void archive(String id);
        void create();
        void hallOfFame();
        void back();
    }
    public LuteEventLibraryScreen(List<LuteEventLibrary.Entry> entries,String message,Actions actions) {
        setId("lute-event-library");
        getStyleClass().addAll("table-root","home","lute-screen");
        Label title=new Label(NeoText.get("lute.yourLUTEEvents"));title.getStyleClass().add("home-title");
        Label description=new Label(NeoText.get("lute.continueATournamentOrStartANew"));description.getStyleClass().add("caption");
        var header=new VBox(6,title,description);header.setAlignment(Pos.CENTER);header.setPadding(new Insets(22,20,15,20));
        setTop(header);
        var list=new VBox(12); list.setAlignment(Pos.TOP_CENTER);list.setPadding(new Insets(14,20,24,20));
        if(entries.isEmpty()) {
            Label empty=new Label(NeoText.get("lute.noSavedEventsYet"));empty.getStyleClass().add("caption");list.getChildren().add(empty);
        }
        int i=0;
        for(var entry:entries) {
            Label name=new Label(entry.name());name.setStyle("-fx-font-weight: bold; -fx-font-size: 1.18em;");name.setWrapText(true);
            Label summary=new Label(entry.summary());summary.getStyleClass().add("caption");summary.setWrapText(true);
            var detail=new VBox(5,name,summary);detail.setAlignment(Pos.CENTER_LEFT);HBox.setHgrow(detail,Priority.ALWAYS);
            var open=button(NeoText.get("lute.continue"),true);open.setId("lute-event-continue-"+i);open.setDisable(!entry.readable());
            open.setOnAction(e->actions.open(entry.id()));
            var rename=button(NeoText.get("lute.rename"),false);rename.setId("lute-event-rename-"+i);
            rename.setOnAction(e->{
                var dialog=new TextInputDialog(entry.name());dialog.setTitle(NeoText.get("lute.renameEvent"));dialog.setHeaderText(NeoText.get("lute.eventName"));
                dialog.showAndWait().ifPresent(n->actions.rename(entry.id(),n));
            });
            var archive=button(NeoText.get("lute.delete"),false);archive.setId("lute-event-delete-"+i);
            archive.setOnAction(e->{
                var confirm=new Alert(Alert.AlertType.CONFIRMATION,
                        NeoText.get("lute.remove")+entry.name()+NeoText.get("lute.fromYourEventsItsSaveFilesWill"),
                        ButtonType.CANCEL,ButtonType.OK);
                if(confirm.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK)actions.archive(entry.id());
            });
            var row=new HBox(10,detail,open,rename,archive);row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(16));row.getStyleClass().add("lute-panel");row.setMaxWidth(900);
            list.getChildren().add(row);i++;
        }
        var scroll=new ScrollPane(list);scroll.setFitToWidth(true);scroll.getStyleClass().add("dialog-scroll");setCenter(scroll);
        var status=new Label(message==null?"":message);status.setWrapText(true);status.getStyleClass().add("caption");
        var back=button(NeoText.get("lute.back"),false);back.setOnAction(e->actions.back());
        var create=button(NeoText.get("lute.newEvent"),true);create.setId("lute-event-new");create.setOnAction(e->actions.create());
        var gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
        var hall=button(NeoText.get("lute.hallOfFame"),false);hall.setId("lute-hall-of-fame");hall.setOnAction(e->actions.hallOfFame());
        var footer=new HBox(12,status,gap,hall,back,create);footer.setPadding(new Insets(15,24,20,24));footer.setAlignment(Pos.CENTER_RIGHT);setBottom(footer);
    }
    private static Button button(String text,boolean primary) {
        var b=new Button(text);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;
    }
}
