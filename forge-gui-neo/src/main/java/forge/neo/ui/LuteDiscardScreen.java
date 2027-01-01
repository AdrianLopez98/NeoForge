package forge.neo.ui;

import forge.neo.NeoText;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import forge.neo.lute.*;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.AccessibleRole;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import java.util.*;

/** Exact-copy card grid with deliberate confirmation. */
public final class LuteDiscardScreen extends BorderPane {
    public interface Actions { void discard(List<PaperCard> cards); void back(); }
    public record Copy(Object id,PaperCard card,boolean main){}
    public interface Data {
        List<Copy> entries();
        int owned();
        int maximum();
        int excess();
        boolean sharedStock();
        default boolean allowMain(){return true;}
        String validate(List<Copy> chosen);
    }
    public interface SelectionActions { void discard(List<Copy> cards); void back(); }
    private final List<Copy> entries;
    private final Set<Copy> selected=new LinkedHashSet<>();
    private final ListView<List<Copy>> grid=new ListView<>();
    private final ListView<Copy> offer=new ListView<>();
    private final CheckBox includeMain=new CheckBox(NeoText.get("lute.includeDeckCards"));
    private final TextField search=new TextField();
    private final Label count=caption(""),warning=caption("");
    private final Button confirm;
    private final Data data;
    private final int excess;
    private boolean submitting,editable=true;
    private final Label network=caption("");
    private String networkNotice="";
    private int columns;
    private double cardWidth;
    private List<Copy> filtered=List.of();
    private static final PseudoClass OFFERED=PseudoClass.getPseudoClass("offered");

    public LuteDiscardScreen(LutePracticeSession session, Actions actions) {
        this(soloData(session),new SelectionActions(){
            public void discard(List<Copy> cards){actions.discard(cards.stream().map(Copy::card).toList());}
            public void back(){actions.back();}
        });
    }
    private static Data soloData(LutePracticeSession session){
        var grouped=new LinkedHashMap<PaperCard,Integer>();
        session.owned(0).stream().filter(p->!LuteTradeCards.basic(p))
            .sorted(Comparator.comparing(PaperCard::getName,String.CASE_INSENSITIVE_ORDER).thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber))
            .forEach(p->grouped.merge(p,1,Integer::sum));
        var indexed=new ArrayList<Copy>();
        grouped.forEach((p,n)->{int main=session.humanDeck().getMain().count(p);for(int i=0;i<n;i++)indexed.add(new Copy(indexed.size(),p,i>=n-main));});
        return new Data(){
            public List<Copy> entries(){return List.copyOf(indexed);}
            public int owned(){return LuteCollectionLimit.count(session.owned(0));}
            public int maximum(){return session.collectionLimit().maximum();}
            public int excess(){return session.collectionExcess(0);}
            public boolean sharedStock(){return session.sharedStock();}
            public String validate(List<Copy> chosen){
                var cards=chosen.stream().map(Copy::card).toList();
                session.collectionLimit().remove(session.owned(0),cards,LuteDeckBuilder.nonlandTarget(session.settings().deckSize()));
                var affected=session.tradeAffectedDecks(cards);
                return affected.isEmpty()?NeoText.get("lute.noSavedMainDeckLosesCards"):NeoText.get("lute.cardsWillBeRemovedFrom")+String.join(", ",affected)+".";
            }
        };
    }
    public LuteDiscardScreen(Data data,SelectionActions actions){
        this.data=data;excess=data.excess();
        getStyleClass().addAll("table-root","home","lute-screen");setId("lute-discard-screen");
        var title=new Label(NeoText.get("lute.reduceYourCollection"));title.getStyleClass().add("home-title");
        var header=new VBox(4,title,caption(data.owned()+NeoText.get("lute.owned")+data.maximum()+NeoText.get("lute.maximum2")+excess+NeoText.get("lute.excess")),
            caption((data.sharedStock()?NeoText.get("lute.removedCardsReturnToTheSharedReserve"):NeoText.get("lute.removedCardsPermanentlyLeaveYourEventCollection"))+(data.allowMain()?NeoText.get("lute.youMayAlsoTradeToMakeSpace"):"")));
        var back=button(NeoText.get("lute.back"),false);back.setOnAction(e->actions.back());HBox.setHgrow(header,Priority.ALWAYS);
        var top=new HBox(12,header,back);top.setAlignment(Pos.CENTER_LEFT);top.setPadding(new Insets(14,22,10,22));setTop(top);

        entries=List.copyOf(data.entries());
        includeMain.setId("lute-discard-include-deck");includeMain.setSelected(data.allowMain());
        includeMain.setVisible(data.allowMain());includeMain.setManaged(data.allowMain());
        search.setId("lute-discard-search");search.setPromptText(NeoText.get("lute.searchCards"));
        var filters=new HBox(12,search,includeMain,caption(data.allowMain()?NeoText.get("lute.clickToSelectRightClickToRead"):NeoText.get("lute.unusedCopiesOnlyEditYourDeckTo")));filters.setAlignment(Pos.CENTER_LEFT);
        grid.setId("lute-discard-card-grid");grid.getStyleClass().add("lute-collection-grid");
        grid.setPlaceholder(caption(NeoText.get("lute.noMatchingCards")));
        grid.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(List<Copy> row,boolean empty){
                super.updateItem(row,empty);setText(null);
                if(empty||row==null){setGraphic(null);return;}
                var cards=new HBox(UiScale.px(10));cards.setAlignment(Pos.TOP_LEFT);
                for(var copy:row)cards.getChildren().add(tile(copy));setGraphic(cards);
            }
        });
        grid.widthProperty().addListener((o,a,b)->layout(false));
        var left=new VBox(8,filters,grid);left.getStyleClass().add("lute-panel");left.setPadding(new Insets(12));VBox.setVgrow(grid,Priority.ALWAYS);HBox.setHgrow(left,Priority.ALWAYS);left.setMinWidth(0);

        var heading=new Label(data.sharedStock()?NeoText.get("lute.returnToReserve"):NeoText.get("lute.discardCards"));heading.getStyleClass().add("lute-trade-heading");
        var clear=button(NeoText.get("lute.clear"),false);clear.setOnAction(e->{if(editable&&!submitting){selected.clear();update();}});
        var space=new Region();HBox.setHgrow(space,Priority.ALWAYS);
        var offerTitle=new HBox(6,heading,space,clear);offerTitle.setAlignment(Pos.CENTER_LEFT);
        offer.setId("lute-discard-selection");offer.getStyleClass().add("lute-collection-grid");offer.setPlaceholder(caption(NeoText.get("lute.selectCardsToRemove")));
        offer.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(Copy copy,boolean empty){
                super.updateItem(copy,empty);setText(null);
                if(empty||copy==null){setGraphic(null);return;}
                var face=face(copy.card(),UiScale.px(52));face.setOnMouseClicked(e->CardZoom.show(face,CardView.getCardForUi(copy.card())));
                var labels=new VBox(3,caption(copy.card().getName()),caption(copy.card().getEdition()+" · "+copy.card().getRarity()));labels.setMinWidth(0);HBox.setHgrow(labels,Priority.ALWAYS);
                var remove=button("×",false);remove.setOnAction(e->toggle(copy));remove.setAccessibleText(NeoText.get("lute.deselect")+copy.card().getName());
                var row=new HBox(6,face,labels,remove);row.setAlignment(Pos.CENTER_LEFT);row.prefWidthProperty().bind(offer.widthProperty().subtract(34));setGraphic(row);
            }
        });
        VBox.setVgrow(offer,Priority.ALWAYS);
        confirm=button(data.sharedStock()?NeoText.get("lute.confirmReturn"):NeoText.get("lute.confirmDiscard"),true);confirm.setId("lute-discard-confirm");confirm.setMaxWidth(Double.MAX_VALUE);
        confirm.setOnAction(e->{if(!confirm.isDisabled()&&!submitting){submitting=true;confirm.setDisable(true);actions.discard(List.copyOf(selected));}});
        var right=new VBox(8,offerTitle,count,offer,warning,network,confirm);right.getStyleClass().add("lute-panel");
        right.setPadding(new Insets(12));right.setMinWidth(UiScale.px(240));right.setPrefWidth(UiScale.px(305));right.setMaxWidth(UiScale.px(340));
        var center=new HBox(12,left,right);center.setPadding(new Insets(0,22,16,22));setCenter(center);
        search.textProperty().addListener((o,a,b)->filter());
        includeMain.selectedProperty().addListener((o,a,b)->{if(!b)selected.removeIf(Copy::main);filter();update();});
        network.setManaged(false);network.setVisible(false);
        filter();update();
    }
    private void filter(){
        String q=search.getText().strip().toLowerCase(Locale.ROOT);
        filtered=entries.stream().filter(c->includeMain.isSelected()||!c.main()).filter(c->c.card().getName().toLowerCase(Locale.ROOT).contains(q)).toList();layout(true);
    }
    private void layout(boolean force){
        double available=grid.getWidth()>0?grid.getWidth():UiScale.px(760);
        double w=Math.max(48,Math.min(UiScale.px(145),available-UiScale.px(54)));
        int cols=Math.max(1,(int)Math.floor((available-UiScale.px(32))/(w+UiScale.px(20))));
        if(!force&&cols==columns&&w==cardWidth)return;columns=cols;cardWidth=w;
        var rows=new ArrayList<List<Copy>>();for(int i=0;i<filtered.size();i+=cols)rows.add(filtered.subList(i,Math.min(filtered.size(),i+cols)));
        grid.setFixedCellSize(Math.ceil(w*CardNode.ASPECT+UiScale.px(66)));grid.getItems().setAll(rows);
    }
    private VBox tile(Copy copy){
        var p=copy.card();var face=face(p,cardWidth);
        var name=caption(p.getName());name.setPrefWidth(cardWidth);name.setMaxHeight(UiScale.px(31));
        var zone=caption("");var box=new VBox(2,face,name,zone);box.setAlignment(Pos.TOP_CENTER);
        box.setMinWidth(cardWidth+UiScale.px(10));box.setMaxWidth(cardWidth+UiScale.px(10));box.getStyleClass().add("lute-trade-tile");box.setId("lute-discard-copy-"+copy.id());box.setUserData(copy);
        box.setFocusTraversable(true);box.setAccessibleRole(AccessibleRole.TOGGLE_BUTTON);
        highlight(box,copy);
        box.addEventFilter(MouseEvent.MOUSE_CLICKED,e->{if(e.getButton()==MouseButton.PRIMARY){box.requestFocus();toggle(copy);e.consume();}else if(e.getButton()==MouseButton.SECONDARY){CardZoom.show(face,CardView.getCardForUi(p));e.consume();}});
        box.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER||e.getCode()==KeyCode.SPACE){toggle(copy);e.consume();}});
        return box;
    }
    private void highlight(Node node,Copy copy){
        boolean checked=selected.contains(copy);node.pseudoClassStateChanged(OFFERED,checked);
        if(node instanceof VBox v&&v.getChildren().get(2) instanceof Label l)l.setText((copy.main()?NeoText.get("lute.inActiveDeck"):NeoText.get("lute.unusedCopy"))+(checked?" · ✓":""));
        node.setAccessibleText(copy.card().getName()+(checked?NeoText.get("lute.selected"):NeoText.get("lute.notSelected")));
    }
    private void toggle(Copy copy){
        if(!editable||submitting||!entries.contains(copy)||(!data.allowMain()&&copy.main()))return;
        if(!selected.remove(copy)){if(selected.size()>=excess)return;selected.add(copy);}
        update();
    }
    private void update(){
        count.setText(selected.size()+" / "+excess+NeoText.get("lute.excessSelected"));
        offer.getItems().setAll(selected);
        for(var node:grid.lookupAll(".lute-trade-tile"))if(node.getUserData() instanceof Copy c)highlight(node,c);
        confirm.setDisable(true);warning.setText("");
        if(selected.isEmpty())return;
        try{
            warning.setText(data.validate(List.copyOf(selected)));
            confirm.setDisable(!editable||submitting);
        }catch(RuntimeException ex){warning.setText(ex.getMessage());}
    }
    public void networkAccess(boolean editable,boolean waiting,String notice){
        this.editable=editable;submitting=waiting;
        String text=notice==null?"":notice;
        if(!text.equals(networkNotice)){
            networkNotice=text;network.setText(text);network.setManaged(!text.isBlank());network.setVisible(!text.isBlank());
        }
        confirm.setDisable(!editable||waiting||selected.isEmpty());
        if(editable&&!waiting&&!selected.isEmpty()){
            try{data.validate(List.copyOf(selected));}catch(RuntimeException invalid){confirm.setDisable(true);}
        }
    }
    public String searchText(){return search.getText();}
    public void restoreSearch(String value){if(value!=null)search.setText(value);}
    public void restoreSelection(Collection<?> ids){
        selected.clear();
        for(var c:entries)if(ids.contains(c.id())&&(data.allowMain()||!c.main())&&selected.size()<excess)selected.add(c);
        update();
    }
    public List<Object> selection(){return selected.stream().map(Copy::id).toList();}
    private static CardNode face(PaperCard card,double width){var node=new CardNode(width);node.setRotationEnabled(false);node.setCard(CardView.getCardForUi(card));return node;}
    private static Label caption(String s){var l=new Label(s);l.getStyleClass().add("caption");l.setWrapText(true);return l;}
    private static Button button(String s,boolean primary){var b=new Button(s);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;}
}
