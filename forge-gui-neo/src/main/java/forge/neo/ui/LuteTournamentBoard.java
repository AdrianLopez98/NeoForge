package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Polyline;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static forge.neo.lute.LuteTournament.*;
import forge.neo.lute.LuteMatchSeries.Outcome;

/** A read-only projection of the authoritative saved tournament. The board
 * never schedules a match, awards cards or fabricates a future opponent. */
public final class LuteTournamentBoard extends BorderPane {
    private final double CARD_W=UiScale.px(218),CARD_H=UiScale.px(100),STEP_X=UiScale.px(260),STEP_Y=UiScale.px(114);
    /** Read-only display contract. */
    public interface Data {
        Settings settings();
        Round round();
        List<Standing> standings();
        List<Result> history();
        List<Match> pending();
        boolean finished();
        LuteBoardSchedule schedule();
        String name(int id);
        String setLabel(int id);
        String colors(int id);
        boolean lockedColors(int id);
        int viewer();
        default boolean battleRoyal(){return settings().format()==Format.BATTLE_ROYAL;}
        default List<Integer> champions(){return schedule().champions();}
        default boolean depleted(int id){return schedule().retirements().stream().anyMatch(r->r.eliminated().contains(id));}
        default LuteBracket bracket(){return schedule().bracket(settings());}
        default List<Round> roundRobinSchedule(){return schedule().fixtures();}
        default List<LuteBoardSchedule.Retirement> depletions(){return schedule().retirements();}
        default List<Integer> survivors(){return standings().stream().filter(Standing::active).map(Standing::id).toList();}
        default String matchState(Match match){return NeoText.get("lute.pending");}
        int minimumSpells();
        Long usableSpells(int id);
    }
    private final Data event;
    private final ScrollPane scroll;
    private final java.util.function.Consumer<Region> detailView;
    private final Map<Match,Result> results;
    private final Map<Integer,Standing> standings;
    public LuteTournamentBoard(LutePracticeSession session) {
        this(solo(session),null);
    }
    static Data solo(LutePracticeSession session){
        var tournament=session.tournament();var schedule=LuteBoardSchedule.capture(tournament);
        return new Data(){
            public Settings settings(){return tournament.settings();}
            public Round round(){return tournament.round();}
            public List<Standing> standings(){return tournament.standings();}
            public List<Result> history(){return tournament.history();}
            public List<Match> pending(){return tournament.pending();}
            public boolean finished(){return tournament.finished();}
            public LuteBoardSchedule schedule(){return schedule;}
            public LuteBracket bracket(){return tournament.bracket();}
            public String name(int id){return session.playerName(id);}
            public String setLabel(int id){return session.setLabel(id);}
            public String colors(int id){return session.openingColorLabel(id);}
            public boolean lockedColors(int id){return session.settings().colors().locked(id);}
            public int viewer(){return 0;}
            public List<Integer> survivors(){return tournament.survivors();}
            public int minimumSpells(){return LuteBattleRoyal.minimumSpells(session.settings());}
            public Long usableSpells(int id){return (long)LuteBattleRoyal.usableSpells(session.settings(),id,session.owned(id));}
        };
    }
    public LuteTournamentBoard(Data event,java.util.function.Consumer<Region> detailView) {
        this.event=event;this.detailView=detailView;
        results=event.history().stream().collect(Collectors.toMap(Result::match,Function.identity()));
        standings=event.standings().stream().collect(Collectors.toMap(Standing::id,Function.identity()));
        setId("lute-tournament-board");
        getStyleClass().add("lute-board");
        Node content=event.bracket()!=null?fixedBracket():event.settings().format()==Format.ROUND_ROBIN?league():dynamic();
        scroll=new ScrollPane(content);
        scroll.setId("lute-board-scroll"); scroll.setPannable(true);
        scroll.setFitToHeight(false);
        scroll.setFitToWidth(event.bracket()==null);
        scroll.getStyleClass().add("lute-board-scroll");
        setCenter(scroll);
        if(event.bracket()!=null && event.settings().lossLimit()==2) {
            var links=new HBox(7); links.setPadding(new Insets(6,10,6,10)); links.setAlignment(Pos.CENTER_LEFT);
            String[] names={NeoText.get("lute.winnersBracket"),NeoText.get("lute.losersBracket"),NeoText.get("lute.grandFinal")};
            for(int i=0;i<names.length;i++) {
                final int lane=i;
                var button=new Button(names[i]); button.getStyleClass().add("btn-secondary");
                button.setOnAction(e->{
                    var lanes=(HBox)((VBox)content).getChildren().get(1);
                    var target=lanes.getChildren().get(lane);
                    double available=content.getLayoutBounds().getWidth()-scroll.getViewportBounds().getWidth();
                    if(available>0) scroll.setHvalue(Math.max(0,Math.min(1,target.getBoundsInParent().getMinX()/available)));
                    scroll.setVvalue(0);
                });
                links.getChildren().add(button);
            }
            setTop(links);
        }
    }

    public double horizontalPosition(){return scroll.getHvalue();}
    public double verticalPosition(){return scroll.getVvalue();}
    public void restorePosition(double h,double v){scroll.setHvalue(h);scroll.setVvalue(v);}
    private String namedSet(int id){var set=event.setLabel(id);return name(id)+(set.isEmpty()?"":" ("+set+")");}
    private String name(int id) { return event.name(id); }
    private static Label label(String text,String style) {
        var l=new Label(text); l.getStyleClass().add(style); return l;
    }
    private Label setBadge(int id) {
        var colors=event.colors(id);
        var badge=label(event.setLabel(id)+(colors.isEmpty()?"":(event.setLabel(id).isEmpty()?"":" · ")+colors),"lute-set-badge");
        if(!colors.isEmpty())badge.setTooltip(new Tooltip(NeoText.get("lute.startingColors2")+colors+(event.lockedColors(id)?NeoText.get("lute.lockedForLaterBuilds"):NeoText.get("lute.notARestrictionOnLaterBuilds"))));
        return badge;
    }
    private static void grow(Region r) { HBox.setHgrow(r,Priority.ALWAYS); }
    private static HBox spaced(Node a,Node b) {
        var spacer=new Region(); grow(spacer);
        var row=new HBox(6,a,spacer,b); row.setAlignment(Pos.CENTER_LEFT); return row;
    }
    private String record(Standing s) {
        return s.wins()+"–"+s.losses()+(s.draws()>0?"–"+s.draws():"");
    }
    private String status(Standing s) {
        if(event.finished()&&event.champions().contains(s.id())) return NeoText.get("lute.champion");
        if(event.depleted(s.id())||event.settings().lossLimit()>0&&s.losses()>=event.settings().lossLimit()) return NeoText.get("lute.eliminated");
        if(event.settings().winLimit()>0&&s.wins()>=event.settings().winLimit()) return NeoText.get("lute.winTargetMet");
        return event.finished()?NeoText.get("lute.finished"):NeoText.get("lute.active2");
    }
    private boolean eliminated(int id) { return status(standings.get(id)).equals(NeoText.get("lute.eliminated")); }
    private VBox player(Integer id,String placeholder,String score,String outcome) {
        Label n=label(id==null?placeholder:name(id),"lute-player-name");
        n.setMaxWidth(Double.MAX_VALUE);
        n.setTextOverrun(OverrunStyle.ELLIPSIS);
        HBox line=new HBox(5,n); grow(n); line.setAlignment(Pos.CENTER_LEFT);
        if(id!=null&&(!event.setLabel(id).isEmpty()||!event.colors(id).isEmpty())) line.getChildren().add(setBadge(id));
        if(!score.isEmpty()) line.getChildren().add(label(score,"lute-match-score"));
        var row=new VBox(line); row.getStyleClass().add("lute-player-row");
        row.setAlignment(Pos.CENTER_LEFT); row.setMaxHeight(Double.MAX_VALUE);
        if(id!=null&&id==event.viewer()) row.getStyleClass().add("lute-player-human");
        if(id!=null&&eliminated(id)&&outcome.isEmpty()) row.getStyleClass().add("lute-player-eliminated");
        if(!outcome.isEmpty()) row.getStyleClass().add(outcome);
        return row;
    }
    private static long games(Result r, Outcome outcome) { return r.games().stream().filter(g->g==outcome).count(); }
    private VBox card(Integer a,Integer b,String feedA,String feedB,String title,Match m,Result r,boolean skipped) {
        String state=r!=null?(r.completion()==Completion.FORFEIT?NeoText.get("lute.forfeit"):r.outcome()==Outcome.DRAW?NeoText.get("lute.draw"):NeoText.get("lute.complete"))
                :skipped?NeoText.get("lute.notNeeded"):m!=null?event.matchState(m):a!=null&&b!=null?NeoText.get("lute.upcoming"):NeoText.get("lute.awaitingFeeder");
        var top=spaced(label(title,"lute-card-id"),label(state,"lute-card-state"));
        String scoreA=r==null?"":r.completion()==Completion.FORFEIT?(r.outcome()==Outcome.FIRST?"W":"L"):Long.toString(games(r,Outcome.FIRST));
        String scoreB=r==null?"":r.completion()==Completion.FORFEIT?(r.outcome()==Outcome.SECOND?"W":"L"):Long.toString(games(r,Outcome.SECOND));
        String styleA=r==null?"":r.outcome()==Outcome.FIRST?"lute-player-winner":r.outcome()==Outcome.SECOND?"lute-player-loser":"lute-player-draw";
        String styleB=r==null?"":r.outcome()==Outcome.SECOND?"lute-player-winner":r.outcome()==Outcome.FIRST?"lute-player-loser":"lute-player-draw";
        var first=player(a,feedA,scoreA,styleA);
        var second=player(b,feedB,scoreB,styleB);
        VBox.setVgrow(first,Priority.ALWAYS); VBox.setVgrow(second,Priority.ALWAYS);
        var c=new VBox(UiScale.px(3),top,first,second);
        c.getStyleClass().add("lute-match-card");
        c.setPrefSize(CARD_W,CARD_H); c.setMinSize(CARD_W,CARD_H); c.setMaxSize(CARD_W,CARD_H);
        if(r!=null) {
            c.getStyleClass().add("lute-match-complete");
            var match=r.match();
            c.setOnMouseClicked(e->details(match,r)); c.setFocusTraversable(true);
            c.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER||e.getCode()==javafx.scene.input.KeyCode.SPACE)details(match,r);});
            Tooltip.install(c,new Tooltip(NeoText.get("lute.clickToInspectMatchDetails")));
        } else if(m!=null) c.getStyleClass().add("lute-match-pending");
        else c.getStyleClass().add("lute-match-future");
        if(a!=null&&a==event.viewer()||b!=null&&b==event.viewer()) c.getStyleClass().add("lute-match-human");
        return c;
    }
    private void details(Match m,Result r) {
        var content=new VBox(7,label(namedSet(m.first())+NeoText.get("lute.vs3")+namedSet(m.second()),"lute-detail-title"));
        content.getChildren().add(new Label(NeoText.get("lute.round")+m.round()+NeoText.get("lute.table2")+m.table()+" · "+event.settings().matchFormat().name()));
        if(r.completion()==Completion.FORFEIT) content.getChildren().add(new Label(NeoText.get("lute.matchConcessionForfeit")));
        else for(int i=0;i<r.games().size();i++) {
            var g=r.games().get(i); content.getChildren().add(new Label(NeoText.get("lute.game")+(i+1)+": "+(g==Outcome.DRAW?NeoText.get("lute.draw"):name(g==Outcome.FIRST?m.first():m.second())+NeoText.get("lute.won"))));
        }
        content.getChildren().add(new Label(NeoText.get("lute.result")+(r.outcome()==Outcome.DRAW?NeoText.get("lute.draw"):name(r.outcome()==Outcome.FIRST?m.first():m.second())+NeoText.get("lute.won"))));
        if(detailView!=null){detailView.accept(content);return;}
        var dialog=new Dialog<Void>(); dialog.setTitle(NeoText.get("lute.lUTEMatchDetails"));
        dialog.getDialogPane().setContent(content); dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }
    private Match known(LuteBracket.Slot slot) {
        var r=event.bracket().result(slot,event.history()); if(r!=null) return r.match();
        return event.pending().stream().filter(m->m.round()==slot.wave()&&m.table()==slot.table()).findFirst().orElse(null);
    }

    private VBox fixedBracket() {
        var out=new VBox(16); out.setPadding(new Insets(14));
        var bracket=event.bracket();
        boolean doubleElim=event.settings().lossLimit()==2;
        out.getChildren().add(label(doubleElim?NeoText.get("lute.winnersAdvanceFirstLossDropsToThe"):NeoText.get("lute.winnersAdvanceToTheNextFixedSlot"),"lute-board-note"));
        var lanes=new HBox(18,lane(bracket,LuteBracket.Lane.UPPER,doubleElim?NeoText.get("lute.winnersBracket"):NeoText.get("lute.knockoutBracket")));
        lanes.setAlignment(Pos.TOP_LEFT);
        if(doubleElim) {
            lanes.getChildren().add(lane(bracket,LuteBracket.Lane.LOWER,NeoText.get("lute.losersBracket")));
            lanes.getChildren().add(lane(bracket,LuteBracket.Lane.FINAL,NeoText.get("lute.grandFinalConditionalReset")));
        }
        out.getChildren().add(lanes);
        if(event.finished()&&!event.champions().isEmpty()) out.getChildren().add(label(NeoText.get("lute.champion2")+name(event.champions().get(0)),"lute-champion"));
        return out;
    }
    private VBox lane(LuteBracket bracket,LuteBracket.Lane lane,String title) {
        var slots=bracket.slots().stream().filter(s->s.lane()==lane).toList();
        var groups=new TreeMap<Integer,List<LuteBracket.Slot>>();
        for(var slot:slots) groups.computeIfAbsent(slot.stage(),k->new ArrayList<>()).add(slot);
        int max=groups.values().stream().mapToInt(List::size).max().orElse(1);
        double headingSpace=UiScale.px(36);
        double height=Math.max(UiScale.px(146),max*STEP_Y+headingSpace);
        var pane=new Pane(); pane.setPrefSize(groups.size()*STEP_X,height); pane.setMinSize(groups.size()*STEP_X,height);
        var pos=new HashMap<String,Point2D>(); var cards=new ArrayList<Node>();
        for(var entry:groups.entrySet()) {
            int col=entry.getKey()-1; var group=entry.getValue();
            var heading=label(lane==LuteBracket.Lane.FINAL?(col==0?NeoText.get("lute.grandFinal"):NeoText.get("lute.bracketReset")):NeoText.get("lute.stage")+entry.getKey(),"lute-round-title");
            heading.relocate(col*STEP_X+8,0); cards.add(heading);
            for(int i=0;i<group.size();i++) {
                var s=group.get(i); double x=col*STEP_X+8,y=UiScale.px(28)+(height-headingSpace)*(i+.5)/group.size()-CARD_H/2;
                pos.put(s.id(),new Point2D(x,y));
                Integer a=bracket.resolve(s.first(),event.history()), b=bracket.resolve(s.second(),event.history());
                var m=known(s); var r=bracket.result(s,event.history());
                boolean skipped=event.finished()&&m==null;
                var view=card(skipped?null:a,skipped?null:b,skipped?"—":s.first().description(),skipped?"—":s.second().description(),s.id(),m,r,skipped);
                view.setId("lute-bracket-"+s.id());
                if(!skipped) Tooltip.install(view,new Tooltip(s.id()+": "+s.first().description()+" / "+s.second().description()
                        +(r!=null?NeoText.get("lute.clickForMatchDetails"):"")));
                view.relocate(x,y); cards.add(view);
            }
        }
        // Connect actual feeder edges, not arbitrary visual adjacency. Cross-lane
        // drops are identified by source slot in the card and tooltip.
        for(var s:slots) for(var f:List.of(s.first(),s.second())) {
            if(f.source()==null||!pos.containsKey(f.source())) continue;
            // The conditional reset receives both slots from the same final.
            if(s.lane()==LuteBracket.Lane.FINAL&&f.loser()) continue;
            Point2D from=pos.get(f.source()), to=pos.get(s.id());
            double x=from.getX()+CARD_W,y=from.getY()+CARD_H/2,tx=to.getX(),ty=to.getY()+CARD_H/2,mid=(x+tx)/2;
            var line=new Polyline(x,y,mid,y,mid,ty,tx,ty); line.getStyleClass().add("lute-bracket-connector");
            line.setMouseTransparent(true); pane.getChildren().add(line);
        }
        pane.getChildren().addAll(cards);
        var box=new VBox(7,label(title,"lute-lane-title"),pane); box.getStyleClass().add("lute-board-lane"); box.setMaxHeight(Region.USE_PREF_SIZE);
        return box;
    }

    private String poolLabel(Standing s) {
        return event.settings().format()==Format.SWISS||event.battleRoyal()?record(s):s.losses()+" "+(s.losses()==1?NeoText.get("lute.loss"):NeoText.get("lute.losses3"));
    }
    private VBox dynamic() {
        boolean swiss=event.settings().format()==Format.SWISS;
        var out=new VBox(6); out.setPadding(new Insets(8,10,8,10));
        out.getChildren().add(label(event.battleRoyal()?NeoText.get("lute.survivorPairingsDepletionAfterAnteAndReinforcements"):swiss?NeoText.get("lute.pairingsByRoundStartWLD")
                :event.settings().lossLimit()==3?NeoText.get("lute.threeLossEliminationActualRoundsGroupedBy")
                :NeoText.get("lute.legacyEliminationActualRoundsGroupedByLoss"),"lute-board-note"));
        var cols=new HBox(8); cols.setAlignment(Pos.TOP_LEFT);
        var history=event.schedule().waves();
        boolean openingBattle=event.battleRoyal()&&history.size()==1;
        for(var wave:history) {
            var column=new VBox(4,label(NeoText.get("lute.round")+wave.round().number(),"lute-round-title"));
            column.setMinWidth(CARD_W+16); column.setMaxWidth(Double.MAX_VALUE); HBox.setHgrow(column,Priority.ALWAYS); column.getStyleClass().add("lute-board-column");
            var groups=new LinkedHashMap<String,List<Match>>();
            for(var m:wave.round().matches()) {
                String a=poolLabel(wave.before().get(m.first())), b=poolLabel(wave.before().get(m.second()));
                String key=a.equals(b)?a:a+" ↔ "+b;
                groups.computeIfAbsent(key,k->new ArrayList<>()).add(m);
            }
            for(var e:groups.entrySet()) {
                var group=new VBox(4,label(e.getKey(),"lute-record-group"));
                var openingTiles=new FlowPane(UiScale.px(12),UiScale.px(10));
                openingTiles.setAlignment(Pos.CENTER_LEFT);
                for(var m:e.getValue()) {
                    var tile=card(m.first(),m.second(),"","",NeoText.get("lute.table")+m.table(),m,results.get(m),false);
                    // Dynamic pairings do not have fixed feeder connectors.
                    // Compact their vertical bounds without affecting elimination brackets.
                    tile.getStyleClass().add("lute-match-compact");
                    tile.setSpacing(UiScale.px(1));
                    double compactHeight=UiScale.px(76);
                    tile.setMinHeight(compactHeight);tile.setPrefHeight(compactHeight);tile.setMaxHeight(compactHeight);
                    tile.setId("lute-match-r"+m.round()+"-t"+m.table());
                    if(openingBattle){
                        tile.setPrefWidth(CARD_W*1.25);tile.setMaxWidth(CARD_W*1.25);openingTiles.getChildren().add(tile);
                    }else{tile.setMaxWidth(Double.MAX_VALUE);group.getChildren().add(tile);}
                }
                if(openingBattle)group.getChildren().add(openingTiles);
                group.getStyleClass().add("lute-record-box"); column.getChildren().add(group);
            }
            if(wave.round().bye()!=null) column.getChildren().add(label(name(wave.round().bye())+NeoText.get("lute.bye2"),"lute-board-note"));
            if(event.battleRoyal())event.depletions().stream().filter(s->s.round()==wave.round().number()&&!s.eliminated().isEmpty()).findFirst()
                    .ifPresent(s->{var lost=label(NeoText.get("lute.depleted")+String.join(", ",s.eliminated().stream().map(this::name).toList()),"lute-board-note");lost.setWrapText(true);column.getChildren().add(lost);});
            cols.getChildren().add(column);
        }
        if(swiss && !event.finished() && event.settings().rounds()>0) {
            for(int round=event.round().number()+1;round<=event.settings().rounds();round++){
                var future=new VBox(4,label(NeoText.get("lute.round")+round,"lute-round-title"),
                        label(NeoText.get("lute.pairingsDeterminedAfterPreviousRound"),"lute-board-note"));
                ((Label)future.getChildren().get(1)).setWrapText(true);
                future.setMinWidth(CARD_W+16);future.setPrefWidth(CARD_W+16);future.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(future,Priority.ALWAYS);future.getStyleClass().add("lute-board-column");
                future.setId("lute-future-round-"+round);cols.getChildren().add(future);
            }
        }
        out.getChildren().add(cols);
        if(event.battleRoyal()){
            int minimum=event.minimumSpells();
            var survivors=new FlowPane(UiScale.px(10),UiScale.px(8));
            survivors.setId("lute-survival-roster");
            for(int id:event.survivors()){
                Long usable=event.usableSpells(id);
                var card=new VBox(4,label(name(id),"lute-player-name"),label(usable==null?NeoText.get("lute.surviving"):usable+NeoText.get("lute.usableSpells")+minimum+NeoText.get("lute.required2"),"lute-board-note"));
                card.getStyleClass().add("lute-board-column");
                card.setPrefWidth(CARD_W*1.25);
                if(id==event.viewer())card.getStyleClass().add("lute-player-human");
                if(usable!=null&&usable==minimum)card.setStyle("-fx-border-color: #d4ac6b; -fx-border-radius: 7;");
                survivors.getChildren().add(card);
            }
            if(!survivors.getChildren().isEmpty())out.getChildren().addAll(label(NeoText.get("lute.remainingCollections"),"lute-lane-title"),survivors);
        }
        var retired=new FlowPane(10,8);
        for(var s:event.standings()) if(!status(s).equals(NeoText.get("lute.active2"))) {
            var text=label(name(s.id())+" · "+record(s)+" · "+status(s),"lute-status-chip");
            if(s.id()==event.viewer())text.getStyleClass().add("lute-human-chip");
            if(eliminated(s.id()))text.getStyleClass().add("lute-muted-chip");
            retired.getChildren().add(text);
        }
        if(!retired.getChildren().isEmpty()) out.getChildren().addAll(label(event.finished()?NeoText.get("lute.finalStatus"):NeoText.get("lute.retiredParticipants"),"lute-lane-title"),retired);
        return out;
    }

    private VBox league() {
        var out=new VBox(6); out.setPadding(new Insets(8,10,8,10)); out.setMinWidth(800);
        var grid=new GridPane(); grid.setHgap(12); grid.setVgap(2); grid.setMaxWidth(1080); grid.getStyleClass().add("lute-league-grid");
        String[] heads={"#",NeoText.get("lute.participant2"),NeoText.get("lute.set3"),NeoText.get("lute.played"),"W","D","L",NeoText.get("lute.pts2"),NeoText.get("lute.form")};
        for(int i=0;i<heads.length;i++) {
            var cc=new ColumnConstraints(); cc.setMinWidth(i==1?135:i==8?155:35); if(i==1)cc.setHgrow(Priority.ALWAYS); grid.getColumnConstraints().add(cc);
            grid.add(label(heads[i],"lute-league-header"),i,0);
        }
        int rank=1;
        for(var s:event.standings()) {
            var row=new Region(); row.getStyleClass().add(s.id()==event.viewer()?"lute-league-human":"lute-league-row");
            row.setPrefHeight(38); grid.add(row,0,rank,heads.length,1); row.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);
            String[] vals={""+rank,name(s.id()),event.setLabel(s.id()),""+(s.wins()+s.draws()+s.losses()),
                    ""+s.wins(),""+s.draws(),""+s.losses(),""+s.points()};
            for(int i=0;i<vals.length;i++) {
                var val=label(vals[i],i==7?"lute-league-points":"lute-league-value"); grid.add(val,i,rank);
            }
            var form=new HBox(4); form.setAlignment(Pos.CENTER_LEFT);
            for(var r:event.history()) if(r.match().first()==s.id()||r.match().second()==s.id()) {
                String symbol=r.outcome()==Outcome.DRAW?"D":
                    (r.outcome()==Outcome.FIRST&&r.match().first()==s.id()||r.outcome()==Outcome.SECOND&&r.match().second()==s.id())?"W":"L";
                var mark=label(symbol,"lute-form"); mark.getStyleClass().add(symbol.equals("W")?"lute-player-winner":symbol.equals("L")?"lute-player-loser":"lute-player-draw");
                mark.setOnMouseClicked(e->details(r.match(),r)); form.getChildren().add(mark);
            }
            grid.add(form,8,rank++);
        }
        out.getChildren().addAll(label(NeoText.get("lute.leagueStandings"),"lute-lane-title"),grid,
                label(NeoText.get("lute.3PointsPerWin1PerDraw"),"lute-board-note"));
        var fixtures=new HBox(8); fixtures.setAlignment(Pos.TOP_LEFT);
        for(var round:event.roundRobinSchedule()) {
            var col=new VBox(6,label(NeoText.get("lute.round")+round.number(),"lute-round-title"));
            for(var m:round.matches()) col.getChildren().add(card(m.first(),m.second(),"","",NeoText.get("lute.table")+m.table(),
                    event.pending().contains(m)||results.containsKey(m)?m:null,results.get(m),false));
            fixtures.getChildren().add(col);
        }
        var scroll=new ScrollPane(fixtures); scroll.setPannable(true); scroll.setFitToHeight(true); scroll.getStyleClass().add("lute-board-scroll");
        out.getChildren().addAll(label(NeoText.get("lute.fixturesAndResults"),"lute-lane-title"),scroll);
        return out;
    }
}
