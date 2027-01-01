package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import forge.item.PaperCard;
import forge.game.card.CardView;
import forge.neo.NeoSettings;
import forge.neo.card.CardNode;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;

/** Read-only owned printings with a virtualized, responsive grid. */
public final class LuteCollectionScreen extends BorderPane {
    private static final String SCALE_KEY="lute.collectionScale";
    private static final String[] ZOOMS={"Auto","90%","100%","115%","130%"};
    private static final double[] FACTORS={0,.9,1,1.15,1.3};
    private final List<Entry> entries;
    private final ListView<List<Entry>> grid=new ListView<>();
    private final TextField search=new TextField();
    private final ComboBox<String> rarity=new ComboBox<>();
    private final Label shown=new Label();
    private List<Entry> filtered=List.of();
    private int zoom,columns;
    private double cardWidth;
    private record Entry(PaperCard card,int copies){}
    public LuteCollectionScreen(LutePracticeSession session,Runnable back) {
        this(session,back,false);
    }
    public LuteCollectionScreen(LutePracticeSession session,Runnable back,boolean fromAnte) {
        this(session.owned(0),back,fromAnte);
    }
    /** Read-only snapshot. */
    public LuteCollectionScreen(List<PaperCard> owned,Runnable back,boolean fromAnte) {
        owned=List.copyOf(owned);
        setId("lute-collection-screen"); getStyleClass().addAll("table-root","home","lute-screen");
        var title=new Label(fromAnte?NeoText.get("lute.yourCollectionAnte"):NeoText.get("lute.tournamentCollection"));title.getStyleClass().add("home-title");
        var counts=new LinkedHashMap<PaperCard,Integer>();owned.forEach(c->counts.merge(c,1,Integer::sum));
        entries=counts.entrySet().stream().map(e->new Entry(e.getKey(),e.getValue()))
                .sorted(Comparator.comparing((Entry e)->e.card().getName(),String.CASE_INSENSITIVE_ORDER).thenComparing(e->e.card().getEdition())).toList();
        var summary=new Label(owned.size()+NeoText.get("lute.ownedCopies")+entries.size()+NeoText.get("lute.distinctPrintingsBasicLandsAreFreelyAvailable"));
        summary.getStyleClass().add("caption");summary.setWrapText(true);
        if(fromAnte)summary.setText(owned.size()+NeoText.get("lute.ownedCopies")+entries.size()+NeoText.get("lute.distinctPrintingsYourAnteSelectionsAreKept"));
        summary.setId("lute-collection-summary");
        search.setPromptText(NeoText.get("lute.searchNamesTypesOrRulesText"));search.setId("lute-collection-search");search.setPrefWidth(UiScale.px(290));
        rarity.getItems().add(NeoText.get("lute.allRarities"));for(var r:LutePools.Rarity.values())rarity.getItems().add(r.name());
        rarity.setValue(NeoText.get("lute.allRarities"));rarity.setId("lute-collection-rarity");
        zoom=Arrays.asList(ZOOMS).indexOf(NeoSettings.get(SCALE_KEY,ZOOMS[0]));
        if(zoom<0)zoom=0;
        var scaleLabel=new Label(NeoText.get("lute.cardScale"));scaleLabel.getStyleClass().add("caption");
        var toggles=new ToggleGroup();
        var zoomButtons=new HBox(6,scaleLabel);zoomButtons.setAlignment(Pos.CENTER_LEFT);
        for(int i=0;i<ZOOMS.length;i++){
            int choice=i;
            var button=new ToggleButton(i==0 ? NeoText.get("lute.auto") : ZOOMS[i]);button.setId("lute-collection-scale-"+(i==0?"auto":ZOOMS[i].replace("%","")));
            button.getStyleClass().add("lute-collection-zoom");button.setToggleGroup(toggles);button.setSelected(i==zoom);
            button.setOnAction(e->{
                // Always have exactly one selected scale.
                button.setSelected(true);
                if(zoom==choice)return;
                zoom=choice;NeoSettings.set(SCALE_KEY,ZOOMS[zoom]);NeoSettings.save();
                layoutRows(false);
            });
            zoomButtons.getChildren().add(button);
        }
        var filters=new FlowPane(10,8,search,rarity,zoomButtons);filters.setAlignment(Pos.CENTER_LEFT);
        var header=new VBox(8,title,summary,filters);header.setPadding(new Insets(20,26,12,26));setTop(header);
        grid.setId("lute-collection-grid");grid.getStyleClass().add("lute-collection-grid");
        grid.setFocusTraversable(false);
        grid.setPlaceholder(new Label(NeoText.get("lute.noMatchingCards")));
        grid.setCellFactory(list->new ListCell<>(){
            @Override protected void updateItem(List<Entry> row,boolean empty){
                super.updateItem(row,empty);
                setText(null);
                if(empty||row==null){setGraphic(null);return;}
                var cards=new HBox(UiScale.px(12));cards.setAlignment(Pos.TOP_LEFT);
                for(var entry:row)cards.getChildren().add(tile(entry));
                setGraphic(cards);
            }
        });
        grid.widthProperty().addListener((o,a,b)->layoutRows(false));
        grid.heightProperty().addListener((o,a,b)->{if(zoom==0)layoutRows(false);});
        setCenter(grid);
        var done=new Button(fromAnte?NeoText.get("lute.backToAnte"):NeoText.get("lute.back"));done.setId("lute-collection-back");done.getStyleClass().add("btn-secondary");done.setOnAction(e->back.run());
        var spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        shown.getStyleClass().add("caption");
        var footer=new HBox(12,shown,spacer,done);footer.setAlignment(Pos.CENTER_LEFT);footer.setPadding(new Insets(12,26,20,26));setBottom(footer);
        search.textProperty().addListener((o,a,b)->filter());
        rarity.valueProperty().addListener((o,a,b)->filter());
        filter();
    }
    private void filter(){
        String query=search.getText();String r=rarity.getValue();
        filtered=entries.stream().filter(e->forge.neo.deck.DeckFilter.matchesReview(e.card(),query))
                .filter(e->NeoText.get("lute.allRarities").equals(r)||LutePools.Rarity.valueOf(r)==LuteTradeCards.rarity(e.card())).toList();
        shown.setText(filtered.size()+NeoText.get("lute.of")+entries.size()+NeoText.get("lute.printingsScrollToBrowse"));
        layoutRows(true);
    }
    private void layoutRows(boolean force){
        double base=UiScale.px(116);
        double available=grid.getWidth()>0?grid.getWidth():UiScale.px(1100);
        // Auto uses the available height to fit roughly four rows when possible.
        double ideal=grid.getHeight()>0?(grid.getHeight()/4-UiScale.px(60))/CardNode.ASPECT:base;
        double width=zoom==0?Math.max(UiScale.px(86),Math.min(base,ideal)):base*FACTORS[zoom];
        // Leave room for list-cell padding and the vertical scrollbar, even when absent.
        width=Math.max(40,Math.min(width,available-UiScale.px(54)));
        width=Math.floor(width);
        int cols=Math.max(1,(int)Math.floor((available-UiScale.px(44)+UiScale.px(12))/(width+UiScale.px(12))));
        if(!force&&cols==columns&&width==cardWidth)return;
        int oldColumns=Math.max(1,columns);
        boolean reflow=cols!=oldColumns;
        columns=cols;cardWidth=width;
        grid.setFixedCellSize(Math.ceil(width*CardNode.ASPECT+UiScale.px(60)));
        if(force||reflow||grid.getItems().isEmpty()){
            var rows=new ArrayList<List<Entry>>();
            for(int i=0;i<filtered.size();i+=cols)rows.add(filtered.subList(i,Math.min(filtered.size(),i+cols)));
            grid.getItems().setAll(rows);
        }else grid.refresh();
        if(force&&!filtered.isEmpty())grid.scrollTo(0);
    }
    private VBox tile(Entry e){
        var view=CardView.getCardForUi(e.card());
        var face=new CardNode(cardWidth);face.setRotationEnabled(false);face.setCard(view);
        face.setOnMouseClicked(ev->CardZoom.show(face,view));
        var count=new Label("×"+e.copies()+" · "+e.card().getEdition());count.getStyleClass().add("caption");
        var name=new Label(e.card().getName());name.setWrapText(true);name.setMaxWidth(cardWidth);
        name.setPrefWidth(cardWidth);name.setMaxHeight(UiScale.px(31));name.setTextOverrun(OverrunStyle.ELLIPSIS);
        Tooltip.install(name,new Tooltip(e.card().getName()));
        var tile=new VBox(2,face,name,count);tile.setAlignment(Pos.TOP_CENTER);
        tile.setPrefWidth(cardWidth);tile.setMinWidth(cardWidth);tile.setMaxWidth(cardWidth);
        tile.getStyleClass().add("lute-collection-card");return tile;
    }
}
