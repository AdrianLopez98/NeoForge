package forge.neo.ui;

import forge.neo.NeoText;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import forge.neo.lute.*;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import java.util.*;

/** Browse actual owned copies; selection is an offer, never an ownership change. */
public final class LuteTradeScreen extends BorderPane {
    public interface Actions {
        void exchange(List<PaperCard> offer,LuteTradeCards.Color color,LuteTradeCards.Direction direction);
        void back();
    }
    /** Physical card identifiers distinguish copies in an offer. */
    public record Owned(UUID id,PaperCard card,boolean active){}
    public record Receipt(List<PaperCard> offered,List<PaperCard> received){
        public Receipt {offered=List.copyOf(offered);received=List.copyOf(received);}
    }
    public record Quote(boolean allowed,String description){}
    public interface SnapshotActions {
        void exchange(List<Owned> offer,LuteTradeCards.Color color,LuteTradeCards.Direction direction);
        void back();
    }
    public interface Data {
        List<Owned> owned();
        LuteTradeConfig config();
        boolean sharedStock();
        LuteReservePane.Data reserve();
        default LuteReservePane.Catalog catalog(){return null;}
        int used();
        String message();
        boolean canTrade();
        boolean canOfferActive();
        List<Receipt> history();
        String scopeDescription();
        List<String> affectedDecks(List<PaperCard> offered);
        default List<String> affectedOwnedDecks(List<Owned> offered){
            return affectedDecks(offered.stream().map(Owned::card).toList());
        }
        default Quote quote(List<Owned> offered,LutePools.Rarity source,LuteTradeCards.Color color,LuteTradeCards.Direction direction){return new Quote(true,"");}
    }
    private static Data solo(LutePracticeSession session){
        return new Data(){
            public List<Owned> owned(){
                var counts=new LinkedHashMap<PaperCard,Integer>();session.owned(0).forEach(p->counts.merge(p,1,Integer::sum));
                var items=new ArrayList<Owned>();
                counts.forEach((p,n)->{int main=session.humanDeck().getMain().count(p);
                    for(int i=0;i<n;i++)items.add(new Owned(new UUID(0,items.size()+1),p,i>=n-main));});
                return List.copyOf(items);
            }
            public LuteTradeConfig config(){return session.tradeConfig();}
            public boolean sharedStock(){return session.sharedStock();}
            public LuteReservePane.Data reserve(){return LuteReservePane.Data.solo(session);}
            public LuteReservePane.Catalog catalog(){
                return sharedStock()?null:LuteReservePane.Catalog.scoped(config().scope(),session.settings().sets(),
                    session.settings().sealed(),session.players().get(0).edition());
            }
            public int used(){return session.tradesUsed(0);}
            public String message(){return session.message();}
            public boolean canTrade(){return session.canTrade();}
            public boolean canOfferActive(){return true;}
            public List<Receipt> history(){return session.trades().stream().map(t->new Receipt(t.offered(),t.receivedCards())).toList();}
            public String scopeDescription(){return LuteTradeScreen.scopeDescription(config().scope(),session.settings().sealed(),session.players().get(0).edition());}
            public List<String> affectedDecks(List<PaperCard> offered){return session.tradeAffectedDecks(offered);}
        };
    }
    public static String scopeDescription(LuteRewardConfig.Scope scope,boolean sealed,String set){
        return switch(scope){
            case OWN_SET -> sealed?NeoText.get("lute.yourBoosterSets"):set==null?NeoText.get("lute.yourStartingSet2"):NeoText.get("lute.yourStartingSet3")+set+")";
            case TOURNAMENT_SETS -> NeoText.get("lute.selectedTournamentSets");
            case ALL_SETS -> NeoText.get("lute.allEligibleSets");
        };
    }
    private record Entry(int id,Owned owned,int copy,int copies){PaperCard card(){return owned.card();}}
    public record ViewOptions(LutePools.Rarity rarity,LuteTradeCards.Color color,String scale,LuteTradeCards.Direction direction,boolean includeMain,String search,LuteReservePane.ViewOptions browse){
        public ViewOptions(LutePools.Rarity rarity,LuteTradeCards.Color color,String scale,LuteTradeCards.Direction direction,boolean includeMain,String search){
            this(rarity,color,scale,direction,includeMain,search,null);
        }
        public ViewOptions(LutePools.Rarity rarity,LuteTradeCards.Color color,String scale){this(rarity,color,scale,LuteTradeCards.Direction.SAME,true,"");}
    }
    private static java.nio.file.Path viewFile(){return forge.neo.lute.LuteEventLibrary.profile().root().resolve("trade-view.properties");}
    public static ViewOptions loadViewOptions(){
        try(var in=java.nio.file.Files.newInputStream(viewFile())){
            var p=new Properties();p.load(in);
            return new ViewOptions(LutePools.Rarity.valueOf(p.getProperty("rarity")),LuteTradeCards.Color.valueOf(p.getProperty("color")),
                p.getProperty("scale","100%"),LuteTradeCards.Direction.valueOf(p.getProperty("direction","SAME")),
                Boolean.parseBoolean(p.getProperty("includeDeck","true")),p.getProperty("search",""));
        }catch(Exception ignored){return null;}
    }
    public static void rememberViewOptions(ViewOptions view){
        try{
            var file=viewFile();java.nio.file.Files.createDirectories(file.getParent());
            var p=new Properties();p.setProperty("rarity",view.rarity().name());p.setProperty("color",view.color().name());p.setProperty("scale",view.scale());
            p.setProperty("direction",view.direction().name());p.setProperty("includeDeck",Boolean.toString(view.includeMain()));p.setProperty("search",view.search());
            var temp=java.nio.file.Files.createTempFile(file.getParent(),"trade-view-",".tmp");
            try{
                try(var out=java.nio.file.Files.newOutputStream(temp)){p.store(out,"L.U.T.E. trade view");}
                java.nio.file.Files.move(temp,file,java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }finally{java.nio.file.Files.deleteIfExists(temp);}
        }catch(Exception e){System.err.println("LUTE could not remember trade view: "+e.getMessage());}
    }
    private static final PseudoClass OFFERED=PseudoClass.getPseudoClass("offered");
    private static final double[] SCALES={.9,1,1.15,1.3};
    private final Data data;
    private LuteReservePane reservePane;
    private final LuteTradeConfig config;
    private final List<Entry> entries;
    private final Set<Entry> selected=new LinkedHashSet<>();
    private final ComboBox<LutePools.Rarity> rarity=new ComboBox<>();
    private LuteTradeCards.Color selectedColor=LuteTradeCards.Color.ANY;
    private final ComboBox<LuteTradeCards.Direction> direction=new ComboBox<>();
    private final CheckBox includeMain=new CheckBox(NeoText.get("lute.includeDeckCards"));
    private final ToggleButton colorless=new ToggleButton("C");
    private final CheckBox mixes=new CheckBox(NeoText.get("lute.includeMixes"));
    private final Label availability=caption("");
    private final Map<LutePools.Rarity,Map<Integer,Integer>> reserveCounts;
    private final LuteManaSelector mana=new LuteManaSelector("lute-trade-mana",mask->{
        colorless.setSelected(false);updateColor();selectionChanged();
    });
    private final ComboBox<String> scale=new ComboBox<>();
    private final TextField search=new TextField();
    private final ListView<List<Entry>> grid=new ListView<>();
    private final ListView<Entry> offer=new ListView<>();
    private final Label count=caption(""),cost=caption(""),confirmation=caption(""),scope=caption("");
    private final Button confirm=button(NeoText.get("lute.confirmExchange"),true),clear=button(NeoText.get("lute.clear"),false),again=button(NeoText.get("lute.tradeAgain"),true);
    private final Label heading=new Label(NeoText.get("lute.yourOffer"));
    private final Label status;
    private final ScrollPane resultView=new ScrollPane();
    private List<Entry> filtered=List.of();
    private int columns,zoom=1;
    private double cardWidth;
    private boolean submitting,showingResult;
    private final int receiptCount;

    public LuteTradeScreen(LutePracticeSession session,Actions actions,ViewOptions options,LuteTradeCards.Trade result) {
        this(solo(session),new SnapshotActions(){
            public void exchange(List<Owned> offer,LuteTradeCards.Color color,LuteTradeCards.Direction direction){
                actions.exchange(offer.stream().map(Owned::card).toList(),color,direction);
            }
            public void back(){actions.back();}
        },options,result==null?null:new Receipt(result.offered(),result.receivedCards()));
    }
    public LuteTradeScreen(Data data,SnapshotActions actions,ViewOptions options,Receipt result) {
        this.data=data;config=data.config();showingResult=result!=null&&!result.received().isEmpty();receiptCount=showingResult?result.received().size():0;
        reserveCounts=data.reserve().counts();
        getStyleClass().addAll("table-root","home","lute-screen");setId("lute-trade-screen");
        var title=new Label(NeoText.get("lute.lUTECardExchange"));title.getStyleClass().add("home-title");
        var subtitle=caption(data.owned().size()+NeoText.get("lute.ownedCards2")+(config.limit()==0?data.history().size()+NeoText.get("lute.exchangesCompletedUnlimitedTrades"):data.used()+" / "+config.limit()+NeoText.get("lute.exchanges")+(config.perRound()?NeoText.get("lute.thisRound"):NeoText.get("lute.thisTournament"))));
        status=caption(data.message()+(data.canTrade()?"":NeoText.get("lute.tradeLimitReachedOrTradingUnavailable")));
        status.setId("lute-trade-status");
        var back=button(NeoText.get("lute.back"),false);back.setId("lute-trade-back");back.setOnAction(e->actions.back());
        var headerText=new VBox(4,title,subtitle,status);HBox.setHgrow(headerText,Priority.ALWAYS);
        var header=new HBox(UiScale.px(12),headerText,back);header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(UiScale.px(14),UiScale.px(22),UiScale.px(10),UiScale.px(22)));setTop(header);

        // Keep one entry per physical owned copy, including identical printings.
        var counts=new LinkedHashMap<PaperCard,List<Owned>>();
        data.owned().stream().filter(x->!LuteTradeCards.basic(x.card())&&LuteTradeCards.rarity(x.card())!=null)
                .sorted(Comparator.comparing((Owned x)->x.card().getName(),String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(x->x.card().getEdition()).thenComparing(x->x.card().getCollectorNumber()).thenComparing(Owned::active))
                .forEach(x->counts.computeIfAbsent(x.card(),p->new ArrayList<>()).add(x));
        var indexed=new ArrayList<Entry>();
        for(var pair:counts.entrySet()){
            var copies=pair.getValue();int i=0;
            for(var copy:copies)indexed.add(new Entry(indexed.size(),copy,++i,copies.size()));
        }
        entries=List.copyOf(indexed);
        rarity.setId("lute-trade-rarity");rarity.getItems().setAll(LutePools.Rarity.values());rarity.setValue(options==null?LutePools.Rarity.RARE:options.rarity());
        selectedColor=options==null?LuteTradeCards.Color.ANY:options.color();
        mana.compact();colorless.setSelected(selectedColor==LuteTradeCards.Color.COLORLESS);mana.setMask(Math.max(0,selectedColor.mask()));
        mixes.setId("lute-trade-mixes");mixes.setSelected(selectedColor.includesMixes());
        mixes.setTooltip(new Tooltip(NeoText.get("lute.allowCardsContainingEverySelectedColorIncluding")));
        mixes.setOnAction(e->{updateColor();selectionChanged();});
        availability.setId("lute-trade-availability");availability.getStyleClass().add("lute-live-availability");
        availability.setTooltip(new Tooltip(NeoText.get("lute.remainingPhysicalReserveCopiesMatchingReplacementRarity")));
        colorless.setId("lute-trade-colorless");colorless.setTooltip(new Tooltip(NeoText.get("lute.colorlessOnly")));
        var colorlessSymbol=ManaIcons.view("C",UiScale.px(22));
        if(colorlessSymbol!=null){colorlessSymbol.getStyleClass().add("lute-mana-symbol");colorless.setGraphic(colorlessSymbol);colorless.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);}
        colorless.getStyleClass().addAll("lute-mana-toggle","mana-c");colorless.setMinSize(UiScale.px(36),UiScale.px(36));colorless.setPrefSize(UiScale.px(36),UiScale.px(36));colorless.setMaxSize(UiScale.px(36),UiScale.px(36));
        colorless.setOnAction(e->{mana.setMask(0);updateColor();selectionChanged();});
        direction.setId("lute-trade-direction");direction.getItems().add(LuteTradeCards.Direction.SAME);
        if(config.upgradeCost()>0)direction.getItems().add(LuteTradeCards.Direction.UP);
        if(config.downgradeCost()>0)direction.getItems().add(LuteTradeCards.Direction.DOWN);
        direction.setValue(options!=null&&direction.getItems().contains(options.direction())?options.direction():LuteTradeCards.Direction.SAME);
        includeMain.setId("lute-trade-include-deck");includeMain.setSelected(data.canOfferActive()&&(options==null||options.includeMain()));
        includeMain.setDisable(!data.canOfferActive());
        if(!data.canOfferActive())includeMain.setTooltip(new Tooltip(NeoText.get("lute.moveCardsOutOfTheActiveDeck")));
        scale.setId("lute-trade-scale");scale.getItems().setAll("90%","100%","115%","130%");scale.setValue(options==null?"100%":options.scale());zoom=Math.max(0,scale.getItems().indexOf(scale.getValue()));
        search.setId("lute-trade-search");search.setAccessibleText(NeoText.get("lute.findACardInYourCollection"));search.setPromptText(NeoText.get("lute.nameTypeOrRulesText"));search.setPrefWidth(UiScale.px(205));if(options!=null)search.setText(options.search());
        var palette=new HBox(UiScale.px(6),mana,colorless);palette.setAlignment(Pos.CENTER_LEFT);Tooltip.install(palette,new Tooltip(NeoText.get("lute.noSelectedColorsRandomExactColorsUnless")));
        palette.disableProperty().bind(direction.valueProperty().isNotEqualTo(LuteTradeCards.Direction.SAME));
        var scaleField=new VBox(4,caption(NeoText.get("lute.cardScale")),scale);
        var filters=new FlowPane(UiScale.px(10),UiScale.px(8),new VBox(4,caption(NeoText.get("lute.offerRarity")),rarity),
                new VBox(4,caption(NeoText.get("lute.exchange")),direction),new VBox(4,caption(NeoText.get("lute.replacementColors")),palette),
                scaleField);
        filters.setAlignment(Pos.CENTER_LEFT);
        grid.setId("lute-trade-card-grid");grid.getStyleClass().add("lute-collection-grid");grid.setFocusTraversable(false);
        grid.setPlaceholder(caption(NeoText.get("lute.noMatchingCardsOfThisRarity")));
        grid.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(List<Entry> row,boolean empty){
                super.updateItem(row,empty);setText(null);
                if(empty||row==null){setGraphic(null);return;}
                var cards=new HBox(UiScale.px(10));cards.setAlignment(Pos.TOP_LEFT);
                for(var entry:row)cards.getChildren().add(tile(entry));
                setGraphic(cards);
            }
        });
        grid.widthProperty().addListener((o,a,b)->layoutRows(false));
        grid.heightProperty().addListener((o,a,b)->{if(reservePane!=null&&reservePane.hasBrowser())layoutRows(false);});
        var tradeDetails=new FlowPane(UiScale.px(8),UiScale.px(4),search,includeMain,mixes);tradeDetails.setAlignment(Pos.CENTER_LEFT);
        var summary=new FlowPane(UiScale.px(14),UiScale.px(2),cost,scope);summary.setAlignment(Pos.CENTER_LEFT);
        var controls=new VBox(UiScale.px(4),filters,tradeDetails,summary);controls.setMinWidth(0);
        var left=new VBox(UiScale.px(6));left.setMinWidth(0);
        grid.setMinHeight(0);
        if(data.sharedStock()){
            // Keep the exchange header in three compact rows at typical
            // desktop widths despite the additional summary panel.
            filters.getChildren().remove(scaleField);scaleField.getChildren().remove(scale);
            var scaleInline=new HBox(UiScale.px(5),caption(NeoText.get("lute.cardScale")),scale);scaleInline.setAlignment(Pos.CENTER_LEFT);
            summary.getChildren().remove(scope);summary.getChildren().add(scaleInline);
            search.setPrefWidth(UiScale.px(130));search.setPromptText(NeoText.get("lute.searchCards"));search.setTooltip(new Tooltip(NeoText.get("lute.searchCardNamesTypesOrRulesText")));
            var reserve=new LuteReservePane(data.reserve());reservePane=reserve;
            var metrics=reserve.metrics();metrics.setPrefWidth(UiScale.px(350));
            tradeDetails.getChildren().add(availability);
            var combos=reserve.inlineCombinations();
            var stockMenu=new MenuButton(NeoText.get("lute.reserve"));stockMenu.setId("lute-trade-stock-menu");
            stockMenu.getStyleClass().add("btn-secondary");
            stockMenu.setTooltip(new Tooltip(NeoText.get("lute.sharedReserveRarityAndColorTotals")));
            var stockItem=new CustomMenuItem();stockItem.setHideOnClick(false);
            stockItem.parentPopupProperty().addListener((o,a,b)->{
                if(b!=null&&!b.getStyleClass().contains("lute-reserve-stock-popup"))b.getStyleClass().add("lute-reserve-stock-popup");
            });
            stockMenu.getItems().add(stockItem);
            summary.getChildren().add(stockMenu);show(stockMenu,false);
            var top=new HBox(UiScale.px(10),controls,combos,metrics);top.setAlignment(Pos.TOP_LEFT);top.setFillHeight(false);
            HBox.setHgrow(controls,Priority.SOMETIMES);controls.setPrefWidth(UiScale.px(550));controls.setMaxWidth(UiScale.px(555));
            HBox.setHgrow(combos,Priority.ALWAYS);
            metrics.setMinWidth(UiScale.px(330));metrics.setMaxWidth(UiScale.px(380));
            var tradeHeader=new VBox(UiScale.px(5),top);tradeHeader.setMinHeight(Region.USE_PREF_SIZE);
            left.getChildren().add(tradeHeader);
            // Keep combination data visible at every width. On narrow
            // screens only aggregate stock totals move to the Reserve popup.
            // Very narrow screens stack the combination panel under controls.
            left.widthProperty().addListener((o,a,b)->{
                if(b.doubleValue()<=0)return;
                boolean narrow=b.doubleValue()<UiScale.px(1100);
                boolean stack=b.doubleValue()<UiScale.px(780);
                if(narrow&&top.getChildren().contains(metrics)){
                    top.getChildren().remove(metrics);stockItem.setContent(metrics);show(stockMenu,true);
                }else if(!narrow&&!top.getChildren().contains(metrics)){
                    stockMenu.hide();stockItem.setContent(null);top.getChildren().add(metrics);show(stockMenu,false);
                }
                if(stack&&top.getChildren().contains(combos)){
                    top.getChildren().remove(combos);controls.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(controls,Priority.ALWAYS);tradeHeader.getChildren().add(combos);
                }else if(!stack&&tradeHeader.getChildren().contains(combos)){
                    tradeHeader.getChildren().remove(combos);controls.setMaxWidth(UiScale.px(555));HBox.setHgrow(controls,Priority.SOMETIMES);top.getChildren().add(1,combos);
                }
            });
            addTradeBrowser(left,reserve);
        }else{
            left.getChildren().add(controls);
            var catalog=data.catalog();
            if(catalog!=null){
                reservePane=new LuteReservePane(catalog);
                addTradeBrowser(left,reservePane);
            }else{left.getChildren().add(grid);VBox.setVgrow(grid,Priority.ALWAYS);}
        }
        if(options!=null)restoreReserveOptions(options.browse());
        left.getStyleClass().add("lute-panel");left.setPadding(new Insets(UiScale.px(12)));

        heading.setId("lute-trade-offer-heading");heading.getStyleClass().add("lute-trade-heading");
        count.setId("lute-trade-selection-count");count.getStyleClass().add("lute-trade-count");
        clear.setId("lute-trade-clear");clear.setOnAction(e->{selected.clear();selectionChanged();});
        var gap=new Region();HBox.setHgrow(gap,Priority.ALWAYS);
        var offerTitle=new HBox(UiScale.px(6),heading,gap,clear);offerTitle.setAlignment(Pos.CENTER_LEFT);
        offer.setId("lute-trade-offer");
        offer.setPlaceholder(caption(NeoText.get("lute.clickCardsToAddThemToYour")));
        offer.getStyleClass().add("lute-collection-grid");offer.setFocusTraversable(false);
        offer.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(Entry entry,boolean empty){
                super.updateItem(entry,empty);setText(null);
                if(empty||entry==null){setGraphic(null);return;}
                var face=cardFace(entry.card(),UiScale.px(52));var view=CardView.getCardForUi(entry.card());
                face.setOnMouseClicked(e->CardZoom.show(face,view));
                var name=caption(entry.card().getName());name.setWrapText(true);
                var detail=caption(entry.card().getEdition()+" #"+entry.card().getCollectorNumber()+(entry.copies()>1?NeoText.get("lute.copy2")+entry.copy():""));
                var labels=new VBox(3,name,detail);labels.setMinWidth(0);HBox.setHgrow(labels,Priority.ALWAYS);
                var remove=button("×",false);remove.setAccessibleText(NeoText.get("lute.remove2")+entry.card().getName()+NeoText.get("lute.fromOffer"));
                remove.setOnAction(e->toggle(entry));
                var line=new HBox(UiScale.px(7),face,labels,remove);line.setAlignment(Pos.CENTER_LEFT);
                // Keep wrapping inside the actual virtualized list cell.
                line.prefWidthProperty().bind(offer.widthProperty().subtract(UiScale.px(34)));setGraphic(line);
            }
        });
        offer.setMinHeight(UiScale.px(75));offer.setPrefHeight(UiScale.px(180));VBox.setVgrow(offer,Priority.ALWAYS);

        // Only a committed result may open this receipt: never infer success from old history.
        if(showingResult)configureResult(result);
        resultView.setId("lute-trade-result");
        var offerArea=new StackPane(offer,resultView);offerArea.setMinHeight(0);
        VBox.setVgrow(offerArea,Priority.ALWAYS);
        var history=historyPane();
        confirmation.setId("lute-trade-confirmation");confirmation.getStyleClass().add("lute-trade-warning");
        confirm.setId("lute-trade-confirm");confirm.setMaxWidth(Double.MAX_VALUE);
        again.setId("lute-trade-again");again.setMaxWidth(Double.MAX_VALUE);
        again.setOnAction(e->startOffer());
        confirm.setOnAction(e->{
            if(submitting||showingResult||!data.canTrade()||selected.size()!=requiredCost())return;
            var cards=selected.stream().map(Entry::owned).toList();var replacementColor=effectiveColor();
            if(!data.quote(cards,rarity.getValue(),replacementColor,direction.getValue()).allowed())return;
            submitting=true;confirm.setDisable(true);clear.setDisable(true);
            actions.exchange(cards,replacementColor,direction.getValue());
        });
        var actionsBox=new VBox(UiScale.px(6),confirmation,confirm,again);
        var right=new VBox(UiScale.px(8),offerTitle,count,offerArea,actionsBox,history);
        right.setId("lute-trade-offer-panel");right.getStyleClass().add("lute-panel");
        right.setPadding(new Insets(UiScale.px(12)));right.setMinWidth(UiScale.px(235));
        right.setPrefWidth(UiScale.px(305));right.setMaxWidth(UiScale.px(340));
        HBox.setHgrow(left,Priority.ALWAYS);var panels=new HBox(UiScale.px(12),left,right);
        panels.setPadding(new Insets(0,UiScale.px(22),UiScale.px(16),UiScale.px(22)));setCenter(panels);

        rarity.valueProperty().addListener((o,a,b)->{selected.clear();filter();selectionChanged();});
        direction.valueProperty().addListener((o,a,b)->{selected.clear();filter();selectionChanged();});
        includeMain.selectedProperty().addListener((o,a,b)->{
            if(!b)selected.removeIf(this::inDeck);filter();selectionChanged();
        });
        scale.valueProperty().addListener((o,a,b)->{zoom=Math.max(0,scale.getItems().indexOf(b));layoutRows(true);});
        search.textProperty().addListener((o,a,b)->filter());
        filter();selectionChanged();
    }
    private void addTradeBrowser(VBox left,LuteReservePane pane){
        if(pane.hasBrowser()){
            var ownedTitle=new Label(NeoText.get("lute.yourCollection"));ownedTitle.getStyleClass().add("lute-reserve-heading");
            var owned=new VBox(UiScale.px(4),ownedTitle,grid);owned.setMinHeight(0);
            VBox.setVgrow(grid,Priority.ALWAYS);
            var split=new SplitPane(owned,pane.browser());
            split.setId("lute-trade-reserve");split.getStyleClass().add("lute-reserve-split");
            split.setOrientation(javafx.geometry.Orientation.VERTICAL);split.setMinHeight(0);
            split.setDividerPositions(.40);VBox.setVgrow(split,Priority.ALWAYS);left.getChildren().add(split);
        }else{left.getChildren().add(grid);VBox.setVgrow(grid,Priority.ALWAYS);}
    }
    public LuteReservePane.ViewOptions reserveOptions(){return reservePane==null?null:reservePane.viewOptions();}
    public void restoreReserveOptions(LuteReservePane.ViewOptions options){if(reservePane!=null)reservePane.restore(options);}
    public boolean showingResult(){return showingResult;}
    public void status(String text){status.setText(text+(data.canTrade()?"":NeoText.get("lute.tradeLimitReachedOrTradingUnavailable")));}
    public void submissionFailed(){submitting=false;selectionChanged();}
    public ViewOptions viewOptions(){return new ViewOptions(rarity.getValue(),selectedColor,scale.getValue(),direction.getValue(),includeMain.isSelected(),search.getText(),reserveOptions());}
    private void updateColor(){
        int mask=mana.mask();
        if(mask==0||mask==31)mixes.setSelected(false);
        selectedColor=colorless.isSelected()?LuteTradeCards.Color.COLORLESS:LuteTradeCards.Color.fromMask(mask,mixes.isSelected());
    }
    private boolean inDeck(Entry e){return e.owned().active();}
    private LuteTradeCards.Color effectiveColor(){return direction.getValue()==LuteTradeCards.Direction.SAME?selectedColor:LuteTradeCards.Color.ANY;}
    private int requiredCost(){return config.cost(effectiveColor(),direction.getValue());}
    private boolean validDirection(){return direction.getValue().target(rarity.getValue())!=null&&requiredCost()>0;}
    private void filter(){
        String query=search.getText().strip().toLowerCase(Locale.ROOT);
        filtered=entries.stream().filter(e->LuteTradeCards.rarity(e.card())==rarity.getValue())
                .filter(e->includeMain.isSelected()||!inDeck(e)).filter(e->forge.neo.deck.DeckFilter.matchesReview(e.card(),query)).toList();
        scope.setText(data.sharedStock()?(direction.getValue().target(rarity.getValue())==null?NeoText.get("lute.noReplacementRarityAvailable"):NeoText.get("lute.offersReturnToReserve")):NeoText.get("lute.replacementScope")+data.scopeDescription());
        if(data.sharedStock())cost.setTooltip(new Tooltip(scope.getText()));
        refreshTradeDetails();
        layoutRows(true);
    }
    private void refreshTradeDetails(){
        var target=direction.getValue().target(rarity.getValue());
        var color=effectiveColor();
        mixes.setDisable(direction.getValue()!=LuteTradeCards.Direction.SAME||mana.mask()==0||mana.mask()==31);
        cost.setText(validDirection()?(requiredCost()+" → "+config.payout(direction.getValue())+" "+target+" · "+filtered.size()+NeoText.get("lute.ownedShown")+color.selectionLabel()):NeoText.get("lute.noRarityInThisDirection"));
        if(data.sharedStock()){
            int copies=target==null?0:reserveCounts.getOrDefault(target,Map.of()).entrySet().stream()
                .filter(e->color.matchesMask(e.getKey())).mapToInt(Map.Entry::getValue).sum();
            var quote=data.quote(selected.stream().map(Entry::owned).toList(),rarity.getValue(),color,direction.getValue());
            availability.setText(quote.description().isBlank()?copies+NeoText.get("lute.reserveCopies"):quote.description());
        }
    }
    private void layoutRows(boolean force){
        double available=grid.getWidth()>0?grid.getWidth():UiScale.px(760);
        double base=UiScale.px(145);
        if(reservePane!=null&&reservePane.hasBrowser()&&grid.getHeight()>0)
            base=Math.min(base,Math.max(UiScale.px(65),(grid.getHeight()-UiScale.px(77))/CardNode.ASPECT));
        double width=Math.floor(Math.max(48,Math.min(base*SCALES[zoom],available-UiScale.px(54))));
        double tileWidth=width+UiScale.px(10);
        int cols=Math.max(1,(int)Math.floor((available-UiScale.px(42)+UiScale.px(10))/(tileWidth+UiScale.px(10))));
        if(!force&&columns==cols&&cardWidth==width)return;
        columns=cols;cardWidth=width;
        var rows=new ArrayList<List<Entry>>();
        for(int i=0;i<filtered.size();i+=cols)rows.add(filtered.subList(i,Math.min(i+cols,filtered.size())));
        grid.setFixedCellSize(Math.ceil(width*CardNode.ASPECT+UiScale.px(74)));
        grid.getItems().setAll(rows);
        if(force&&!rows.isEmpty())grid.scrollTo(0);
    }
    private VBox tile(Entry e){
        var p=e.card();var view=CardView.getCardForUi(p);var face=cardFace(p,cardWidth);
        var name=caption(p.getName());name.setWrapText(true);name.setMaxWidth(cardWidth);
        name.setPrefWidth(cardWidth);name.setMaxHeight(UiScale.px(31));name.setTextOverrun(OverrunStyle.ELLIPSIS);
        var copies=caption("");copies.getStyleClass().add("lute-trade-selection-label");
        var main=caption(inDeck(e)?(cardWidth<UiScale.px(90)?NeoText.get("lute.inDeck"):NeoText.get("lute.inActiveDeck")):(cardWidth<UiScale.px(90)?NeoText.get("lute.unused"):NeoText.get("lute.unusedCopy")));
        var box=new VBox(2,face,name,copies,main);box.setAlignment(Pos.TOP_CENTER);
        double w=cardWidth+UiScale.px(10);box.setMinWidth(w);box.setPrefWidth(w);box.setMaxWidth(w);
        box.getStyleClass().add("lute-trade-tile");box.setId("lute-trade-copy-"+e.id());box.setUserData(e);
        box.setFocusTraversable(true);box.setAccessibleRole(AccessibleRole.TOGGLE_BUTTON);
        highlight(box,e);
        box.addEventFilter(MouseEvent.MOUSE_CLICKED,event->{
            if(event.getButton()==MouseButton.PRIMARY){box.requestFocus();toggle(e);event.consume();}
            else if(event.getButton()==MouseButton.SECONDARY){CardZoom.show(face,view);event.consume();}
        });
        box.setOnKeyPressed(event->{
            if(event.getCode()==KeyCode.SPACE||event.getCode()==KeyCode.ENTER){toggle(e);event.consume();}
        });
        var tooltip=new Tooltip(p.getName()+" · "+p.getRules().getManaCost()+"\n"+p.getRules().getType()+"\n"+p.getRules().getOracleText());
        tooltip.setWrapText(true);tooltip.setMaxWidth(UiScale.px(380));tooltip.setShowDuration(javafx.util.Duration.seconds(30));
        Tooltip.install(box,tooltip);return box;
    }
    private void highlight(Node node,Entry entry){
        boolean active=selected.contains(entry);node.pseudoClassStateChanged(OFFERED,active);
        if(node instanceof VBox box && box.getChildren().get(2) instanceof Label label)
            label.setText((entry.copies()>1?NeoText.get("lute.copy3")+entry.copy()+"/"+entry.copies()+" · ":"")+entry.card().getEdition()+(active?" · ✓":""));
        node.setAccessibleText(entry.card().getName()+NeoText.get("lute.copy4")+entry.copy()+NeoText.get("lute.of")+entry.copies()+(active?NeoText.get("lute.selected2"):NeoText.get("lute.notSelected2")));
    }
    private void toggle(Entry entry){
        if(submitting||!data.canTrade()||!validDirection()||!data.canOfferActive()&&inDeck(entry))return;
        if(showingResult)startOffer();
        if(!selected.remove(entry)){
            if(selected.size()>=requiredCost()){
                // Clicking an extra card must not silently replace any offered copy.
                count.setText(countText()+NeoText.get("lute.removeASelectedCardFirst"));
                return;
            }
            selected.add(entry);
        }
        selectionChanged();
    }
    private List<PaperCard> selectedCards(){return selected.stream().map(Entry::card).toList();}
    private String countText(){return selected.size()+" / "+requiredCost()+NeoText.get("lute.cardsSelected");}
    private static void show(Node node,boolean visible){node.setVisible(visible);node.setManaged(visible);}
    private void startOffer(){
        if(submitting||!data.canTrade())return;
        showingResult=false;resultView.setContent(null);selected.clear();selectionChanged();
    }
    private void selectionChanged(){
        heading.setText(showingResult?(receiptCount==1?NeoText.get("lute.cardReceived"):receiptCount+NeoText.get("lute.cardsReceived2")):NeoText.get("lute.yourOffer"));
        refreshTradeDetails();
        show(offer,!showingResult);show(resultView,showingResult);
        show(clear,!showingResult);show(confirm,!showingResult);show(again,showingResult&&data.canTrade());
        confirmation.setText("");show(confirmation,false);
        confirm.setDisable(true);
        if(showingResult){
            count.setText(NeoText.get("lute.addedToYourCollection"));
            clear.setDisable(true);return;
        }
        count.setText(countText()+(selected.size()>requiredCost()?NeoText.get("lute.removeExtraCards"):""));
        offer.getItems().setAll(selected);
        // Update only currently visible virtualized tiles; avoid recreating card renderers.
        for(Node node:grid.lookupAll(".lute-trade-tile"))if(node.getUserData() instanceof Entry entry)highlight(node,entry);
        var affected=data.affectedOwnedDecks(selected.stream().map(Entry::owned).toList());
        if(!affected.isEmpty()){
            confirmation.setText(NeoText.get("lute.warningCardsWillBeRemovedFromThe")+String.join(", ",affected)+NeoText.get("lute.checkThoseDecksBeforeYourNextMatch"));
            show(confirmation,true);
        }
        var quote=data.quote(selected.stream().map(Entry::owned).toList(),rarity.getValue(),effectiveColor(),direction.getValue());
        if(!quote.description().isBlank()&&(!data.sharedStock()||!quote.allowed())){
            confirmation.setText((affected.isEmpty()?"":confirmation.getText()+"\n")+quote.description());show(confirmation,true);
        }
        confirm.setDisable(submitting||!data.canTrade()||!validDirection()||selected.size()!=requiredCost()||!quote.allowed());
        clear.setDisable(submitting||selected.isEmpty());
    }
    private void configureResult(Receipt result){
        if(result.received().size()>1){
            var body=new VBox(UiScale.px(12));body.setAlignment(Pos.TOP_CENTER);body.setPadding(new Insets(UiScale.px(8)));
            for(var received:result.received()){
                var face=cardFace(received,UiScale.px(160));
                if(body.getChildren().isEmpty())face.setId("lute-trade-received-card");
                face.setOnMouseClicked(e->CardZoom.show(face,CardView.getCardForUi(received)));
                var title=caption(received.getName()+" · "+received.getEdition()+" #"+received.getCollectorNumber());
                var tile=new VBox(UiScale.px(4),face,title);tile.setAlignment(Pos.CENTER);body.getChildren().add(tile);
            }
            resultView.setContent(body);resultView.setFitToWidth(true);resultView.setFitToHeight(false);
            resultView.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);resultView.getStyleClass().add("lute-trade-result-scroll");resultView.setMinHeight(0);
            resultView.viewportBoundsProperty().addListener((o,a,b)->{
                double width=Math.max(UiScale.px(65),Math.min(UiScale.px(160),b.getWidth()-UiScale.px(20)));
                for(var child:body.getChildren())if(child instanceof VBox tile && tile.getChildren().get(0) instanceof CardNode face)face.setCardWidth(width);
            });
            return;
        }
        var received=result.received().get(0);
        var face=cardFace(received,UiScale.px(205));face.setId("lute-trade-received-card");
        face.setOnMouseClicked(e->CardZoom.show(face,CardView.getCardForUi(received)));
        var name=new Label(received.getName());name.getStyleClass().add("lute-trade-received-name");name.setWrapText(true);
        name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var printing=caption(received.getEdition()+" #"+received.getCollectorNumber());
        var hint=caption(NeoText.get("lute.clickToReadTheFullCard"));
        var resultBody=new VBox(UiScale.px(8),face,name,printing,hint);resultBody.setAlignment(Pos.CENTER);
        resultBody.setPadding(new Insets(UiScale.px(8)));resultBody.setMinWidth(0);
        resultView.setContent(resultBody);resultView.setFitToWidth(true);resultView.setFitToHeight(true);
        resultView.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        resultView.getStyleClass().add("lute-trade-result-scroll");resultView.setMinHeight(0);
        // Fit the face to the room available even with expanded history or a small window.
        resultView.viewportBoundsProperty().addListener((o,a,b)->{
            double width=Math.max(UiScale.px(65),Math.min(UiScale.px(205),Math.min(b.getWidth()-UiScale.px(20),
                    (b.getHeight()-UiScale.px(104))/CardNode.ASPECT)));
            face.setCardWidth(width);
        });
    }
    private TitledPane historyPane(){
        var history=new ListView<Receipt>();history.setId("lute-trade-history");
        var trades=new ArrayList<>(data.history());Collections.reverse(trades);history.getItems().setAll(trades);
        history.setPlaceholder(caption(NeoText.get("lute.noExchangesYet")));history.setPrefHeight(UiScale.px(155));
        history.getStyleClass().add("lute-collection-grid");
        history.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(Receipt trade,boolean empty){
                super.updateItem(trade,empty);setText(null);
                if(empty||trade==null){setGraphic(null);return;}
                var received=trade.received().get(0);var face=cardFace(received,UiScale.px(65));
                face.setOnMouseClicked(e->CardZoom.show(face,CardView.getCardForUi(received)));
                var text=new VBox(3,caption(NeoText.get("lute.received2")+trade.received().size()+NeoText.get("lute.cards2")));
                for(var p:trade.received()){
                    var link=new Hyperlink(p.getName()+" · "+p.getEdition());link.setWrapText(true);link.setOnAction(e->CardZoom.show(link,CardView.getCardForUi(p)));text.getChildren().add(link);
                }
                text.getChildren().add(caption(NeoText.get("lute.spent")+trade.offered().size()+NeoText.get("lute.cards2")));
                for(var p:trade.offered()){
                    var link=new Hyperlink(p.getName());link.setWrapText(true);link.setOnAction(e->CardZoom.show(link,CardView.getCardForUi(p)));text.getChildren().add(link);
                }
                text.setMinWidth(0);HBox.setHgrow(text,Priority.ALWAYS);
                var line=new HBox(UiScale.px(6),face,text);line.prefWidthProperty().bind(history.widthProperty().subtract(UiScale.px(34)));
                line.setAlignment(Pos.TOP_LEFT);setGraphic(line);
            }
        });
        var pane=new TitledPane(NeoText.get("lute.exchangeHistory")+trades.size()+")",history);pane.setId("lute-trade-history-pane");
        pane.setAnimated(false);pane.setExpanded(!showingResult&&!trades.isEmpty());pane.getStyleClass().add("lute-reward-pane");return pane;
    }
    private static CardNode cardFace(PaperCard p,double width){
        var face=new CardNode(width);face.setRotationEnabled(false);face.setCard(CardView.getCardForUi(p));return face;
    }
    private static Label caption(String s){var l=new Label(s);l.setWrapText(true);l.getStyleClass().add("caption");return l;}
    private static Button button(String s,boolean primary){var b=new Button(s);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;}
}
