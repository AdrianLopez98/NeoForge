package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LuteTournament.*;
import forge.neo.lute.LuteMatchSeries.Outcome;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.*;

/** Both tournament dashboards read the same presentation model. This view never
 * sorts a tournament independently, invents a pairing, or mutates the engine. */
public final class LuteStandingsView extends HBox {
    public record Snapshot(List<String> ranks,List<String> pairs,boolean finished){
        public Snapshot{ranks=List.copyOf(ranks);pairs=List.copyOf(pairs);}
    }
    public static Snapshot snapshot(LuteTournamentBoard.Data source,List<Standing> ordered,
                                    IntFunction<String> profile,IntPredicate returned){
        var ranks=new ArrayList<String>();
        int rank=0;
        for(var s:ordered){
            int seat=s.id();
            String set=source.setLabel(seat),colors=source.colors(seat),ai=profile.apply(seat);
            String status=returned.test(seat)?NeoText.get("lute.collectionReturned"):source.depleted(seat)?NeoText.get("lute.depleted2"):
                source.settings().lossLimit()>0&&s.losses()>=source.settings().lossLimit()?NeoText.get("lute.eliminated"):
                !source.finished()&&!s.active()?NeoText.get("lute.inactive"):"";
            var row=new StringJoiner("  ·  ");
            row.add(++rank+".  "+source.name(seat));
            if(!set.isBlank()||!colors.isBlank())row.add(set.isBlank()?colors:colors.isBlank()?set:set+" · "+colors);
            row.add(s.points()+NeoText.get("lute.pts")).add(s.wins()+"–"+s.losses()+"–"+s.draws());
            if(!ai.isBlank())row.add(ai);
            if(s.byes()>0)row.add(NeoText.get("lute.bye")+s.byes());
            if(!status.isBlank())row.add(status);
            ranks.add(row.toString());
        }
        var outcomes=new HashMap<Match,Result>();
        for(var result:source.history())outcomes.put(result.match(),result);
        var matches=source.finished()?source.history().stream().map(Result::match).toList():source.round().matches();
        var pairs=new ArrayList<String>();
        for(var m:matches){
            var r=outcomes.get(m);
            String state=r==null?source.matchState(m):r.outcome()==Outcome.DRAW?NeoText.get("lute.draw"):
                source.name(r.outcome()==Outcome.FIRST?m.first():m.second())+NeoText.get("lute.won");
            pairs.add((source.finished()?"R"+m.round()+" · ":"")+NeoText.get("lute.table")+m.table()+"  ·  "+source.name(m.first())+
                NeoText.get("lute.vs")+source.name(m.second())+"  ·  "+state);
        }
        if(!source.finished()&&source.round().bye()!=null)pairs.add(source.name(source.round().bye())+NeoText.get("lute.bye2"));
        return new Snapshot(ranks,pairs,source.finished());
    }
    private final ListView<String> ranks=new ListView<>(),pairs=new ListView<>();
    private final Label pairsTitle=new Label();
    private Snapshot last;
    public LuteStandingsView(){
        super(14);
        ranks.setId("lute-standings");pairs.setId("lute-pairings");
        var left=panel(new Label(NeoText.get("lute.standingsWLD")),ranks);
        var right=panel(pairsTitle,pairs);
        HBox.setHgrow(left,Priority.ALWAYS);HBox.setHgrow(right,Priority.ALWAYS);
        left.setPrefWidth(540);right.setPrefWidth(540);
        left.setMinWidth(0);right.setMinWidth(0);
        getChildren().setAll(left,right);VBox.setVgrow(this,Priority.ALWAYS);
    }
    private static VBox panel(Label title,ListView<?> list){
        title.setStyle("-fx-font-weight: bold; -fx-font-size: 1.15em;");
        var box=new VBox(8,title,list);box.getStyleClass().add("lute-panel");
        box.setPadding(new Insets(12));VBox.setVgrow(list,Priority.ALWAYS);return box;
    }
    public void update(Snapshot next){
        if(next.equals(last))return;
        if(last==null||!next.ranks().equals(last.ranks()))ranks.getItems().setAll(next.ranks());
        if(last==null||!next.pairs().equals(last.pairs()))pairs.getItems().setAll(next.pairs());
        pairsTitle.setText(next.finished()?NeoText.get("lute.matchHistory"):NeoText.get("lute.currentPairings"));
        last=next;
    }
}
