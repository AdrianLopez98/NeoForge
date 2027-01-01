package forge.neo.ui;

import forge.neo.NeoText;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import java.util.*;

/** Shared L.U.T.E. results presentation. The caller owns all progression and saves. */
public final class LuteResultsView extends VBox {
    public record Career(String title,String record,long gold,long silver,long bronze,String summary){}
    public record Data(String champion,String placement,String matchRecord,String collection,String matches,
                       String challenge,String challengeId,String qualification,List<String> standings,
                       Career career,String explanation,String share,String code){
        public Data{standings=List.copyOf(standings);}
    }
    public record Action(String id,String label,boolean primary,boolean disabled,Runnable run){}
    private final Label explanation=label("");
    private final FlowPane footer=new FlowPane(UiScale.px(10),UiScale.px(6));
    private final Button copy,challengeCopy;
    private final Map<String,Button> actions=new LinkedHashMap<>();
    public LuteResultsView(Data data,List<Action> controls,double width,double height){
        super(UiScale.px(10));
        setId("lute-results-view");getStyleClass().add("lute-panel");setPadding(new Insets(UiScale.px(22)));
        var title=new Label(NeoText.get("lute.tournamentResults"));title.getStyleClass().add("home-title");
        var champion=label(data.champion());champion.setId("lute-result-champion");
        champion.setStyle("-fx-font-size: 1.45em; -fx-font-weight: bold;");
        var stats=new FlowPane(UiScale.px(10),UiScale.px(6));
        stats.getChildren().addAll(stat(data.matchRecord(),NeoText.get("lute.yourMatchRecord")),stat(data.collection(),NeoText.get("lute.yourCollection")),stat(data.matches(),NeoText.get("lute.matchesPlayed")));
        if(data.career()!=null){
            var c=data.career();var box=stat(c.record(),c.title()+" W–L–D");
            box.getChildren().addAll(medals(c),label(c.summary()));stats.getChildren().add(box);
        }
        // Wrap the metric cards on narrow windows, keeping their actual content readable.
        stats.widthProperty().addListener((o,a,b)->fitStats(stats,b.doubleValue()));
        fitStats(stats,Math.min(UiScale.px(900),Math.max(280,width-130)));
        var ranking=new ListView<String>();ranking.setId("lute-results-standings");
        ranking.getItems().setAll(data.standings());
        ranking.setPrefHeight(UiScale.px(12+28*Math.min(12,data.standings().size())));ranking.setMinHeight(UiScale.px(100));
        VBox.setVgrow(ranking,Priority.ALWAYS);
        var summary=new VBox(UiScale.px(5),section(NeoText.get("lute.eventChallenge")),label(data.challenge()));
        summary.getStyleClass().add("lute-panel");summary.setPadding(new Insets(UiScale.px(10)));
        if(data.challengeId()!=null&&!data.challengeId().isBlank())summary.getChildren().add(label(data.challengeId()));
        if(data.qualification()!=null&&!data.qualification().isBlank())summary.getChildren().add(label(data.qualification()));
        copy=button(NeoText.get("lute.copyResults"),false);copy.setId("lute-copy-results");
        copy.setOnAction(e->copy(copy,data.share()));
        challengeCopy=button(NeoText.get("lute.copyChallenge"),false);challengeCopy.setId("lute-results-copy-challenge");
        challengeCopy.setDisable(data.code()==null||data.code().isBlank());
        challengeCopy.setTooltip(new Tooltip(NeoText.get("lute.copySetupRulesOnlyToRecreateThis")));
        challengeCopy.setOnAction(e->copy(challengeCopy,data.code()));
        explanation.setId("lute-series-explanation");
        footer.setAlignment(Pos.CENTER_RIGHT);
        getChildren().addAll(title,champion,label(data.placement()),stats,summary,section(NeoText.get("lute.finalStandings")),ranking,explanation,footer);
        update(data.explanation(),controls);
        setMaxSize(Math.min(UiScale.px(950),Math.max(320,width-90)),Math.min(UiScale.px(430+(data.career()==null?0:84)+28*Math.min(12,data.standings().size())),Math.max(300,height-90)));
    }
    public void update(String message,List<Action> controls){
        explanation.setText(message==null?"":message);explanation.setVisible(!explanation.getText().isBlank());explanation.setManaged(explanation.isVisible());
        var keys=controls.stream().map(Action::id).toList();
        if(!new ArrayList<>(actions.keySet()).equals(keys)){
            actions.clear();footer.getChildren().setAll(copy,challengeCopy);
            for(var c:controls){
                var b=button(c.label(),c.primary());b.setId(c.id());actions.put(c.id(),b);footer.getChildren().add(b);
            }
        }
        for(var c:controls){
            var b=actions.get(c.id());b.setText(c.label());b.setDisable(c.disabled());String style=c.primary()?"btn-primary":"btn-secondary";if(!b.getStyleClass().contains(style)){b.getStyleClass().removeAll("btn-primary","btn-secondary");b.getStyleClass().add(style);}
            b.setOnAction(e->c.run().run());
        }
    }
    private static void fitStats(FlowPane stats,double width){
        if(width<=0)return;
        int n=stats.getChildren().size(),cols=Math.max(1,Math.min(n,(int)((width+stats.getHgap())/UiScale.px(142))));
        double each=Math.max(0,(width-stats.getHgap()*(cols-1))/cols-1);
        if(n==4&&cols==4){
            double total=Math.max(0,width-stats.getHgap()*3-4);
            for(int i=0;i<n;i++)if(stats.getChildren().get(i) instanceof Region r){double w=total*(i==3?.4:.2);r.setPrefWidth(w);r.setMaxWidth(w);}
        }else for(var node:stats.getChildren())if(node instanceof Region r){r.setPrefWidth(each);r.setMaxWidth(each);}
    }
    private static void copy(Button b,String text){
        try{var content=new ClipboardContent();content.putString(text);b.setText(Clipboard.getSystemClipboard().setContent(content)?NeoText.get("lute.copied"):NeoText.get("lute.clipboardUnavailable"));}
        catch(RuntimeException ex){b.setText(NeoText.get("lute.clipboardUnavailable"));}
    }
    private static Label label(String s){var l=new Label(s);l.setWrapText(true);return l;}
    private static Label section(String s){var l=label(s);l.getStyleClass().add("lute-section-title");l.setStyle("-fx-font-weight: bold; -fx-font-size: 1.14em;");return l;}
    private static Button button(String s,boolean primary){var b=new Button(s);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;}
    private static VBox stat(String value,String caption){
        var number=label(value);number.getStyleClass().add("lute-stat-value");number.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var heading=label(caption.toUpperCase(Locale.ROOT));heading.getStyleClass().add("lute-stat-title");heading.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var box=new VBox(UiScale.px(3),heading,number);box.setAlignment(Pos.CENTER);box.getStyleClass().addAll("lute-dashboard-panel","lute-stat-tile");
        box.setMinWidth(0);box.setPadding(new Insets(UiScale.px(8),UiScale.px(10),UiScale.px(8),UiScale.px(10)));return box;
    }
    private static HBox medals(Career c){
        var row=new HBox(UiScale.px(9));row.setAlignment(Pos.CENTER);
        String[] values={"● G "+c.gold(),"● S "+c.silver(),"● B "+c.bronze()};
        String[] colors={"#e4ba5c","#c9d0d8","#c99165"};String[] types={NeoText.get("lute.gold"),NeoText.get("lute.silver2"),NeoText.get("lute.bronze2")};
        for(int i=0;i<3;i++){var medal=new Label(values[i]);medal.setStyle("-fx-text-fill: "+colors[i]+"; -fx-font-weight: bold;");Tooltip.install(medal,new Tooltip(types[i]));row.getChildren().add(medal);}
        return row;
    }
}
