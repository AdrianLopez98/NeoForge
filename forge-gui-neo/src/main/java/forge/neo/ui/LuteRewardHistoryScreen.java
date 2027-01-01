package forge.neo.ui;

import forge.neo.NeoText;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import forge.neo.lute.LutePracticeSession;
import forge.neo.lute.LuteRewardCards;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;

/** Read-only reward gallery. Rows are virtualized; each card keeps its award provenance. */
public final class LuteRewardHistoryScreen extends BorderPane {
    private static final int RECENT_LIMIT=3;
    private static final double[] SCALES={0,.9,1,1.15,1.3};
    /** Presentation data only. No award or transaction is created by browsing receipts. */
    public record Receipt(int round,String type,String opponent,String detail,boolean received,List<PaperCard> cards){
        public Receipt { cards=List.copyOf(cards); }
    }
    private record Entry(Receipt receipt,List<PaperCard> cards){}
    private record Group(Entry entry,List<PaperCard> cards,int slots,int offset){}
    private record Row(List<Group> groups){}
    private final List<Entry> entries;
    private List<Entry> filtered=List.of();
    private final ListView<Row> grid=new ListView<>();
    private final ToggleButton recent=new ToggleButton(NeoText.get("lute.recentRewards")), all=new ToggleButton(NeoText.get("lute.allRewards"));
    private final TextField search=new TextField();
    private final ComboBox<String> kind=new ComboBox<>(), scale=new ComboBox<>();
    private final Label summary=caption("");
    private double cardWidth, rowWidth;
    private int zoom;
    private boolean updating;

    public LuteRewardHistoryScreen(LutePracticeSession session,Runnable close){
        this(soloReceipts(session),false,false,close);
    }
    private static List<Receipt> soloReceipts(LutePracticeSession session){
        return session.awards().stream().filter(a->a.involves(0)).map(a->new Receipt(
            a.match().round(),awardTitle(a),session.playerName(a.match().first()==0?a.match().second():a.match().first()),
            a.kind()==LuteRewardCards.Kind.ANTE?(a.player()==0?NeoText.get("lute.transferredToYou"):NeoText.get("lute.surrenderedToOpponent")):
                session.sharedStock()?NeoText.get("lute.sharedReserve"):"",a.player()==0,a.cards())).toList();
    }
    /** Same original gallery and responsive card grid, supplied with confirmed read-only receipts. */
    public LuteRewardHistoryScreen(List<Receipt> receipts,boolean incomplete,boolean includeExchanges,Runnable close){
        setId("lute-reward-gallery");
        getStyleClass().addAll("lute-panel","lute-reward-gallery");
        setPadding(new Insets(UiScale.px(16)));
        var history=new ArrayList<>(receipts);
        // Stable newest-first order, including multiple awards in a round.
        Collections.reverse(history);
        entries=history.stream().map(a->new Entry(a,a.cards())).toList();
        summary.setId("lute-history-summary");
        var heading=new Label(NeoText.get("lute.rewardHistory"));heading.getStyleClass().add("home-title");
        var totals=caption(entries.stream().filter(e->e.receipt().received()).mapToInt(e->e.cards().size()).sum()+NeoText.get("lute.cardsEarned")+entries.stream().filter(e->!e.receipt().received()).mapToInt(e->e.cards().size()).sum()+NeoText.get("lute.cardsSurrendered")+entries.size()+NeoText.get("lute.entries"));
        if(includeExchanges)totals.setText(entries.stream().filter(e->e.receipt().received()).mapToInt(e->e.cards().size()).sum()+NeoText.get("lute.cardsReceived")+entries.stream().filter(e->!e.receipt().received()).mapToInt(e->e.cards().size()).sum()+NeoText.get("lute.cardsSurrendered")+entries.size()+NeoText.get("lute.entries"));
        var scope=new ToggleGroup();
        recent.setId("lute-history-recent");all.setId("lute-history-all");
        recent.setToggleGroup(scope);all.setToggleGroup(scope);
        recent.getStyleClass().add("lute-collection-zoom");all.getStyleClass().add("lute-collection-zoom");
        recent.setSelected(true);
        recent.setOnAction(e->{recent.setSelected(true);filter();});
        all.setOnAction(e->{all.setSelected(true);filter();});
        var views=new HBox(UiScale.px(6),recent,all);views.setAlignment(Pos.CENTER);
        search.setPromptText(NeoText.get("lute.searchCardOpponentOrRound"));search.setId("lute-history-search");search.setPrefWidth(UiScale.px(240));
        kind.getItems().setAll(NeoText.get("lute.allTypes"),NeoText.get("lute.victoryLoot2"),NeoText.get("lute.lossReinforcements"),NeoText.get("lute.drawLoot"),NeoText.get("lute.anteWon"),NeoText.get("lute.anteLost"));if(includeExchanges)kind.getItems().addAll(NeoText.get("lute.tradeReceived"),NeoText.get("lute.tradeOffered"),NeoText.get("lute.reserveReturns"),NeoText.get("lute.discarded"));kind.setValue(NeoText.get("lute.allTypes"));kind.setId("lute-history-kind");
        scale.getItems().setAll(NeoText.get("lute.auto"),"90%","100%","115%","130%");scale.setValue(NeoText.get("lute.auto"));scale.setId("lute-history-scale");
        var scaleBox=new HBox(UiScale.px(6),caption(NeoText.get("lute.cardScale")),scale);scaleBox.setAlignment(Pos.CENTER);
        var controls=new FlowPane(UiScale.px(12),UiScale.px(8),views,search,kind,scaleBox);
        controls.setAlignment(Pos.CENTER);controls.setPrefWrapLength(UiScale.px(1080));
        var header=new VBox(UiScale.px(6),heading,totals,controls,summary);header.setAlignment(Pos.CENTER);
        if(incomplete)header.getChildren().add(caption(NeoText.get("lute.someOlderReceiptsAreUnavailable")));
        header.setPadding(new Insets(0,0,UiScale.px(10),0));setTop(header);

        grid.setId("lute-history-grid");grid.getStyleClass().addAll("lute-collection-grid","lute-history-grid");
        grid.setFocusTraversable(false);grid.setPlaceholder(caption(entries.isEmpty()?NeoText.get("lute.noCardsEarnedYet"):NeoText.get("lute.noMatchingRewards")));
        grid.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(Row row,boolean empty){
                super.updateItem(row,empty);setText(null);
                if(empty||row==null){setGraphic(null);return;}
                var bands=new HBox(UiScale.px(12));bands.setAlignment(Pos.TOP_CENTER);
                bands.setMinWidth(0);bands.setPrefWidth(rowWidth);
                for(var group:row.groups())bands.getChildren().add(groupPane(group));
                setGraphic(bands);
            }
        });
        var viewport=new StackPane(grid);viewport.setAlignment(Pos.CENTER);setCenter(viewport);
        grid.widthProperty().addListener((o,a,b)->layoutRows(false));
        search.textProperty().addListener((o,a,b)->{
            // A search can find older rewards without requiring a separate click.
            if(!b.isBlank())all.setSelected(true);
            filter();
        });
        kind.valueProperty().addListener((o,a,b)->{if(!NeoText.get("lute.allTypes").equals(b))all.setSelected(true);filter();});
        scale.valueProperty().addListener((o,a,b)->{zoom=Math.max(0,scale.getItems().indexOf(b));layoutRows(true);});
        var done=new Button(NeoText.get("lute.close"));done.setId("lute-history-close");done.getStyleClass().add("btn-secondary");
        done.setOnAction(e->close.run());
        var footer=new HBox(done);footer.setAlignment(Pos.CENTER_RIGHT);footer.setPadding(new Insets(UiScale.px(10),0,0,0));setBottom(footer);
        filter();
    }

    static String awardTitle(LuteRewardCards.Award a){
        return switch(a.kind()){
            case VICTORY_LOOT -> NeoText.get("lute.victoryLoot2");
            case DRAW_LOOT -> NeoText.get("lute.drawLoot");
            case REINFORCEMENT -> NeoText.get("lute.lossReinforcements");
            case ANTE -> a.player()==0?NeoText.get("lute.anteWon"):NeoText.get("lute.anteLost");
        };
    }
    private static Label caption(String text){
        var l=new Label(text);l.getStyleClass().add("caption");l.setWrapText(true);return l;
    }
    private String labelFor(Entry e){return NeoText.get("lute.round")+e.receipt().round()+" · "+e.receipt().type();}
    private void filter(){
        var source=recent.isSelected()?entries.subList(0,Math.min(RECENT_LIMIT,entries.size())):entries;
        String query=search.getText().strip().toLowerCase(Locale.ROOT);
        var found=new ArrayList<Entry>();
        for(var e:source){
            if(!NeoText.get("lute.allTypes").equals(kind.getValue())&&!e.receipt().type().equals(kind.getValue()))continue;
            var matches=query.isEmpty()||(labelFor(e)+" "+e.receipt().opponent()).toLowerCase(Locale.ROOT).contains(query)
                    ?e.cards():e.cards().stream().filter(p->p.getName().toLowerCase(Locale.ROOT).contains(query)).toList();
            if(!matches.isEmpty())found.add(new Entry(e.receipt(),matches));
        }
        filtered=List.copyOf(found);
        int cardCount=filtered.stream().mapToInt(e->e.cards().size()).sum();
        summary.setText((recent.isSelected()?NeoText.get("lute.latest")+Math.min(RECENT_LIMIT,entries.size())+NeoText.get("lute.rewards"):"")
                +filtered.size()+NeoText.get("lute.of")+entries.size()+NeoText.get("lute.rewards")+cardCount+NeoText.get("lute.cardsShown"));
        layoutRows(true);
    }
    private double groupWidth(int slots){
        return slots*cardWidth+(slots-1)*UiScale.px(8)+UiScale.px(24);
    }
    private void layoutRows(boolean force){
        if(updating)return;
        updating=true;
        try{
            double available=Math.max(UiScale.px(120),(grid.getWidth()>0?grid.getWidth():UiScale.px(1100))-UiScale.px(54));
            double base=UiScale.px(125);
            int totalSlots=filtered.stream().mapToInt(e->Math.max(2,e.cards().size())).sum();
            double auto=Math.min(UiScale.px(195),Math.max(base,(available-UiScale.px(36)*filtered.size())/Math.max(1,totalSlots)-UiScale.px(8)));
            double width=zoom==0?auto:base*SCALES[zoom];
            width=Math.floor(Math.max(40,Math.min(width,available-UiScale.px(24))));
            if(!force&&width==cardWidth&&available==rowWidth)return;
            cardWidth=width;rowWidth=available;
            int capacity=Math.max(1,(int)Math.floor((available-UiScale.px(24)+UiScale.px(8))/(cardWidth+UiScale.px(8))));
            int minSlots=Math.min(2,capacity);
            double gap=UiScale.px(12);
            var rows=new ArrayList<Row>();var row=new ArrayList<Group>();double used=0;
            for(var e:filtered){
                for(int start=0;start<e.cards().size();){
                    int end=Math.min(start+capacity,e.cards().size());
                    // Keep a small award intact, but use spare slots for a chunk
                    // of a larger pack rather than leaving half a row empty.
                    if(!row.isEmpty()&&e.cards().size()>capacity){
                        int spare=(int)Math.floor((available-used-gap-UiScale.px(24)+UiScale.px(8))/(cardWidth+UiScale.px(8)));
                        if(spare>=minSlots)end=Math.min(end,start+spare);
                    }
                    int slots=Math.max(minSlots,end-start);
                    double w=groupWidth(slots);
                    if(!row.isEmpty()&&used+gap+w>available+.01){
                        rows.add(new Row(List.copyOf(row)));row.clear();used=0;
                    }
                    if(!row.isEmpty())used+=gap;
                    row.add(new Group(e,e.cards().subList(start,end),slots,start));used+=w;
                    start=end;
                }
            }
            if(!row.isEmpty())rows.add(new Row(List.copyOf(row)));
            double rowHeight=Math.ceil(cardWidth*CardNode.ASPECT+UiScale.px(111));
            grid.setFixedCellSize(rowHeight);
            // For one or two short rows the visible gallery sits in the center,
            // rather than pinning one tiny reward in the corner of a giant list.
            grid.setMaxHeight(Math.max(UiScale.px(90),rowHeight*rows.size()+4));
            grid.getItems().setAll(rows);
            if(force&&!rows.isEmpty())grid.scrollTo(0);
        }finally{updating=false;}
    }
    private VBox groupPane(Group group){
        Entry e=group.entry();
        String title=labelFor(e);
        var heading=new Label(title);heading.getStyleClass().add("lute-history-group-title");heading.setWrapText(true);
        heading.setMaxWidth(Double.MAX_VALUE);heading.setAlignment(Pos.CENTER);heading.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        int count=e.receipt().cards().size();
        String detail=(e.receipt().opponent().isBlank()?"":NeoText.get("lute.vs2")+e.receipt().opponent()+" · ")+(e.cards().size()==count?count:e.cards().size()+NeoText.get("lute.of")+count)+NeoText.get("lute.cards2");
        if(group.offset()>0||group.cards().size()<e.cards().size())detail+=" · "+(group.offset()+1)+"–"+(group.offset()+group.cards().size());
        if(!e.receipt().detail().isBlank())detail+=" · "+e.receipt().detail();
        var sub=caption(detail);sub.setMaxWidth(Double.MAX_VALUE);sub.setAlignment(Pos.CENTER);sub.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var cards=new HBox(UiScale.px(8));cards.setAlignment(Pos.TOP_CENTER);
        for(var p:group.cards())cards.getChildren().add(tile(p));
        var pane=new VBox(UiScale.px(3),heading,sub,cards);pane.setAlignment(Pos.TOP_CENTER);
        pane.setPadding(new Insets(UiScale.px(8),UiScale.px(12),UiScale.px(8),UiScale.px(12)));
        double w=groupWidth(group.slots());pane.setMinWidth(w);pane.setPrefWidth(w);pane.setMaxWidth(w);
        pane.getStyleClass().add("lute-history-group");
        return pane;
    }
    private VBox tile(PaperCard p){
        var face=new CardNode(cardWidth);face.setRotationEnabled(false);
        var view=CardView.getCardForUi(p);face.setCard(view);face.setOnMouseClicked(e->CardZoom.show(face,view));
        Tooltip.install(face,new Tooltip(p.getName()+" · "+p.getRarity()+" · "+p.getEdition()));
        var name=caption(p.getName());name.setPrefWidth(cardWidth);name.setMaxWidth(cardWidth);name.setMaxHeight(UiScale.px(34));
        name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);name.setAlignment(Pos.CENTER);name.setTextOverrun(OverrunStyle.ELLIPSIS);
        Tooltip.install(name,new Tooltip(p.getName()));
        var tile=new VBox(UiScale.px(3),face,name);tile.setAlignment(Pos.TOP_CENTER);
        tile.setMinWidth(cardWidth);tile.setPrefWidth(cardWidth);tile.setMaxWidth(cardWidth);
        tile.getStyleClass().add("lute-history-card");return tile;
    }
}
