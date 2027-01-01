package forge.neo.ui;

import forge.neo.NeoText;

import java.util.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** The L.U.T.E. Career & rivals table. */
public final class LuteCareerView extends VBox {
    public record Row(int seat,String name,long wins,long losses,long draws,long gold,long silver,long bronze,
                      String owned,String profile,String versus) {
        String[] fields(){return new String[]{name,wins+"–"+losses+"–"+draws,gold+"/"+silver+"/"+bronze,owned,profile,versus};}
    }
    private final VBox rows=new VBox(UiScale.px(5));
    private final ScrollPane scroll=new ScrollPane(rows);
    private final Label title=new Label();
    private List<Row> last=List.of();
    private int lastSeat=-1;
    public LuteCareerView(){
        super(UiScale.px(10));
        rows.setId("lute-lifetime-standings");
        scroll.setFitToWidth(true);scroll.setPannable(true);scroll.getStyleClass().add("lute-board-scroll");
        title.setWrapText(true);title.getStyleClass().add("caption");
        getChildren().addAll(title,scroll);setPadding(new Insets(UiScale.px(12)));
        getStyleClass().add("lute-panel");VBox.setVgrow(scroll,Priority.ALWAYS);
    }
    public static List<Row> ranked(List<Row> source){
        return source.stream().sorted(Comparator.comparingLong(Row::gold).reversed()
                .thenComparing(Comparator.comparingLong(Row::wins).reversed()).thenComparingInt(Row::seat)).toList();
    }
    public void update(List<Row> source,int local,String coverage){
        title.setText(NeoText.get("lute.seriesRecordIncludesCurrentTournament")+(coverage.isBlank()?"":" · "+coverage));
        var ranked=ranked(source);
        if(lastSeat==local&&ranked.equals(last))return;
        var position=scroll.getVvalue();
        rows.getChildren().setAll(lifetimeRow(-1,local,NeoText.get("lute.participant2"),NeoText.get("lute.careerWLD"),NeoText.get("lute.medalsGSB"),NeoText.get("lute.ownedCards"),NeoText.get("lute.aiProfile"),NeoText.get("lute.yourWLDVsRival")));
        for(var row:ranked)rows.getChildren().add(lifetimeRow(row.seat(),local,row.fields()));
        last=ranked;lastSeat=local;scroll.setVvalue(position);
    }
    private static GridPane lifetimeRow(int seat,int local,String... fields){
        var row=new GridPane();row.setHgap(UiScale.px(10));
        row.setPadding(new Insets(UiScale.px(13),UiScale.px(16),UiScale.px(13),UiScale.px(16)));
        row.setMinWidth(UiScale.px(660));
        double[] width={20,17,15,14,15,19};
        for(int i=0;i<fields.length;i++){
            var c=new ColumnConstraints();c.setPercentWidth(width[i]);c.setFillWidth(true);row.getColumnConstraints().add(c);
            var value=new Label(fields[i]);value.setWrapText(true);value.setMaxWidth(Double.MAX_VALUE);
            value.setAlignment(i==0?Pos.CENTER_LEFT:Pos.CENTER);
            if(seat<0)value.getStyleClass().add("caption");
            if(seat==local||seat<0)value.setStyle("-fx-font-weight: bold;");
            row.add(value,i,0);
        }
        if(seat>=0)row.getStyleClass().add("lute-dashboard-panel");
        if(seat==local)row.setStyle("-fx-border-color: -neo-accent;");
        return row;
    }

}
