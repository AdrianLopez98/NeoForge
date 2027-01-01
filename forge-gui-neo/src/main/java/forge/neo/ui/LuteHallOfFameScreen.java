package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LuteEventLibrary;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

/** Read-only local Career and Iron Career records. */
public final class LuteHallOfFameScreen extends BorderPane {
    public LuteHallOfFameScreen(LuteEventLibrary.HallOfFame hall,Runnable back){
        setId("lute-hall-of-fame-screen");
        getStyleClass().addAll("table-root","home","lute-screen");
        var title=new Label(NeoText.get("lute.lUTEHallOfFame2"));title.getStyleClass().add("home-title");
        var subtitle=caption(NeoText.get("lute.completedCareerAndIronCareerResultsRanked"));
        var close=button(NeoText.get("lute.back"));close.setId("lute-hall-back");close.setOnAction(e->back.run());
        var heading=new VBox(6,title,subtitle);var header=new HBox(18,heading,new Region(),close);
        HBox.setHgrow(header.getChildren().get(1),Priority.ALWAYS);header.setAlignment(Pos.CENTER_LEFT);header.setPadding(new Insets(20));setTop(header);
        var list=new VBox(10);list.setPadding(new Insets(6,20,20,20));
        if(hall.careers().isEmpty())list.getChildren().add(caption(NeoText.get("lute.completeYourFirstCareerTournamentToAppear")));
        if(hall.unreadable()>0)list.getChildren().add(caption(hall.unreadable()+NeoText.get("lute.unreadableEventSOmittedSavedFilesRetained")));
        for(var record:hall.careers()){
            var name=new Label(record.name());name.setStyle("-fx-font-weight:bold; -fx-font-size:1.24em;");name.setWrapText(true);
            var details=new VBox(5,name,caption(record.mode()+" · "+record.status()+(record.recovered()?NeoText.get("lute.backupCheckpoint"):"")),caption(record.challenge()));
            HBox.setHgrow(details,Priority.ALWAYS);
            var match=stat(record.stats().record(),NeoText.get("lute.careerWLD2"));
            var count=stat(Integer.toString(record.completed()),NeoText.get("lute.completed"));
            var medals=new HBox(12,medal(NeoText.get("lute.gold"),record.stats().championships(),"#e4ba5c"),medal(NeoText.get("lute.silver2"),record.stats().silver(),"#c9d0d8"),medal(NeoText.get("lute.bronze2"),record.stats().bronze(),"#c99165"));medals.setAlignment(Pos.CENTER);
            var copy=button(NeoText.get("lute.copyRecord"));copy.setOnAction(e->{var content=new ClipboardContent();content.putString(record.share());Clipboard.getSystemClipboard().setContent(content);copy.setText(NeoText.get("lute.copied"));});
            var data=new HBox(22,match,count,medals,copy);data.setAlignment(Pos.CENTER_LEFT);
            var row=new VBox(12,details,data);row.getStyleClass().add("lute-panel");row.setPadding(new Insets(16));
            if(record.incompleteMedals())row.getChildren().add(caption(NeoText.get("lute.earlierSilverAndBronzeMedalsMayNot")));
            list.getChildren().add(row);
        }
        var scroll=new ScrollPane(list);scroll.setFitToWidth(true);scroll.getStyleClass().add("dialog-scroll");setCenter(scroll);
        var foot=caption(NeoText.get("lute.localRecordsOnlyArchivedCareersAreRetained"));foot.setPadding(new Insets(10,20,16,20));setBottom(foot);
    }
    private static Label caption(String text){var l=new Label(text);l.getStyleClass().add("caption");l.setWrapText(true);return l;}
    private static Button button(String text){var b=new Button(text);b.getStyleClass().add("btn-secondary");return b;}
    private static VBox stat(String value,String caption){var v=new Label(value);v.getStyleClass().add("lute-stat-value");var row=new VBox(4,caption(caption),v);row.setAlignment(Pos.CENTER);return row;}
    private static VBox medal(String title,long value,String color){var row=stat("● "+value,title);row.getChildren().get(1).setStyle("-fx-text-fill:"+color+"; -fx-font-weight:bold;");return row;}
}
