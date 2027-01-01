package forge.neo.ui;

import forge.neo.NeoText;

import forge.game.card.CardView;
import forge.neo.lute.*;
import forge.neo.card.CardNode;
import forge.neo.deck.DeckFilter;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import java.util.*;

/** Shared read-only browser. Reserve mode accepts only visibility-filtered stock;
 * catalog mode reads public, installed, trade-scope printings one expansion at a time. */
public final class LuteReservePane {
    /** Only identities and counts this viewer is allowed to know. */
    public record Data(LuteTradeConfig.ReserveVisibility visibility,
                       Map<LutePools.Rarity,Map<Integer,Integer>> counts,
                       List<LutePracticeSession.ReserveCard> cards,boolean completeCounts){
        public Data {
            var frozen=new EnumMap<LutePools.Rarity,Map<Integer,Integer>>(LutePools.Rarity.class);
            counts.forEach((r,values)->frozen.put(r,Map.copyOf(values)));
            counts=visibility==LuteTradeConfig.ReserveVisibility.HIDDEN&&!completeCounts?Map.of():Map.copyOf(frozen);
            cards=visibility==LuteTradeConfig.ReserveVisibility.HIDDEN?List.of():List.copyOf(cards);
        }
        static Data solo(LutePracticeSession session){
            return new Data(session.tradeConfig().visibility(),session.sharedColorCounts(),session.visibleReserve(),true);
        }
    }
    /** Public expansion scope; never stock, a private collection or an offer. */
    public record Catalog(List<String> sets,String preferred){
        public Catalog {
            sets=List.copyOf(new LinkedHashSet<>(sets));
            if(sets.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.noCatalogExpansions"));
            if(preferred==null||!sets.contains(preferred))preferred=sets.get(0);
        }
        public static Catalog scoped(LuteRewardConfig.Scope scope,List<String> selected,boolean sealed,String starting){
            return switch(scope){
                case OWN_SET -> new Catalog(sealed?selected:List.of(Objects.requireNonNull(starting)),starting);
                case TOURNAMENT_SETS -> new Catalog(selected,starting);
                case ALL_SETS -> new Catalog(eligibleSets(),starting==null?selected.get(0):starting);
            };
        }
    }
    // Installed card data is immutable for the running client. Limit the cache
    // to a few recent editions; all-set browsing never creates a 90k-card gallery.
    private static List<String> eligible;
    private static final Map<String,List<LutePracticeSession.ReserveCard>> catalogCache=new LinkedHashMap<>(16,.75f,true){
        protected boolean removeEldestEntry(Map.Entry<String,List<LutePracticeSession.ReserveCard>> e){return size()>8;}
    };
    private static synchronized List<String> eligibleSets(){
        if(eligible==null)eligible=LuteForgeCatalog.editions().stream().map(e->e.getCode()).distinct().toList();
        return eligible;
    }
    private static synchronized List<LutePracticeSession.ReserveCard> printings(String edition){
        return catalogCache.computeIfAbsent(edition,set->LuteForgeCatalog.cards(List.of(set)).stream()
            .filter(c->!c.basicLand()).map(c->new LutePracticeSession.ReserveCard(c.value(),1)).distinct()
            .sorted(Comparator.comparing((LutePracticeSession.ReserveCard c)->c.card().getName(),String.CASE_INSENSITIVE_ORDER)
                .thenComparing(c->c.card().getCollectorNumber()).thenComparingInt(c->c.card().getArtIndex())).toList());
    }
    public record ViewOptions(int rarity,int mask,boolean colorless,boolean mixes,String search,String scale,String edition){
        public ViewOptions(int rarity,int mask,boolean colorless,boolean mixes,String search,String scale){
            this(rarity,mask,colorless,mixes,search,scale,null);
        }
    }
    public ViewOptions viewOptions(){return new ViewOptions(rarity.getSelectionModel().getSelectedIndex(),mana.mask(),
        colorless.isSelected(),mixes.isSelected(),search.getText(),scale.getValue(),catalog==null?null:edition.getValue());}
    public void restore(ViewOptions options){
        if(options==null||!named)return;
        if(catalog!=null&&options.edition()!=null&&catalog.sets().contains(options.edition()))edition.setValue(options.edition());
        rarity.getSelectionModel().select(Math.max(0,Math.min(4,options.rarity())));
        mana.setMask(options.mask());colorless.setSelected(options.colorless());mixes.setSelected(options.mixes());
        search.setText(options.search());if(scale.getItems().contains(options.scale()))scale.setValue(options.scale());filter();
    }
    private static final String[] LETTERS={"W","U","B","R","G","C"};
    private final VBox metrics=new VBox(UiScale.px(5));
    private final GridPane table=new GridPane();
    private final VBox multiDetails=new VBox(UiScale.px(5));
    private final VBox browser=new VBox(UiScale.px(6));
    private final boolean named;
    private List<LutePracticeSession.ReserveCard> cards;
    private final Catalog catalog;
    private final ComboBox<String> edition=new ComboBox<>();
    private final ListView<List<LutePracticeSession.ReserveCard>> gallery=new ListView<>();
    private final TextField search=new TextField();
    private final ComboBox<String> rarity=new ComboBox<>();
    private final ComboBox<String> scale=new ComboBox<>();
    private final Label count=caption("");
    private final ToggleButton colorless=new ToggleButton("C");
    private final CheckBox mixes=new CheckBox(NeoText.get("lute.includeMixes"));
    private final VBox combinations=new VBox(UiScale.px(3));
    private final ScrollPane comboScroll=new ScrollPane();
    private final LuteTradeConfig.ReserveVisibility visibility;
    private final LuteManaSelector mana;
    private List<LutePracticeSession.ReserveCard> filtered=List.of();
    private int columns;
    private double cardWidth;

    LuteReservePane(LutePracticeSession session){this(Data.solo(session));}
    public LuteReservePane(Data data){this(data,null);}
    public LuteReservePane(Catalog catalog){
        this(new Data(LuteTradeConfig.ReserveVisibility.VISIBLE,Map.of(),List.of(),true),Objects.requireNonNull(catalog));
    }
    private LuteReservePane(Data data,Catalog catalog){
        this.catalog=catalog;
        visibility=data.visibility();
        named=visibility!=LuteTradeConfig.ReserveVisibility.HIDDEN;
        metrics.setId("lute-reserve-details");metrics.getStyleClass().add("lute-reserve-metrics");
        metrics.setMinWidth(0);metrics.setMaxWidth(Double.MAX_VALUE);
        var title=new Label(NeoText.get("lute.sharedReserve2")+visibility+(data.completeCounts()?"":visibility==LuteTradeConfig.ReserveVisibility.KNOWN?NeoText.get("lute.knownCopiesOnly"):NeoText.get("lute.countsHidden")));title.getStyleClass().add("lute-reserve-heading");
        table.setHgap(UiScale.px(7));table.setVgap(UiScale.px(1));
        for(int i=0;i<9;i++){
            var col=new ColumnConstraints();col.setHgrow(Priority.ALWAYS);col.setHalignment(i==0?javafx.geometry.HPos.LEFT:javafx.geometry.HPos.CENTER);
            table.getColumnConstraints().add(col);
        }
        table.add(caption(NeoText.get("lute.rarity")),0,0);table.add(caption(NeoText.get("lute.total")),1,0);
        for(int i=0;i<LETTERS.length;i++){
            var symbol=ManaIcons.view(LETTERS[i],UiScale.px(16));table.add(symbol==null?caption(LETTERS[i]):symbol,i+2,0);
        }
        table.add(caption(NeoText.get("lute.multi")),8,0);
        var counts=data.counts();int row=1;
        for(var r:LutePools.Rarity.values()){
            var values=counts.getOrDefault(r,Map.of());
            var label=caption(switch(r){case MYTHIC->NeoText.get("lute.mythic");case RARE->NeoText.get("lute.rare");case UNCOMMON->NeoText.get("lute.uncommon");case COMMON->NeoText.get("lute.common");});
            label.getStyleClass().addAll("lute-stock-count","lute-stock-"+r.name().toLowerCase(Locale.ROOT));
            table.add(label,0,row);
            table.add(caption(total(data,values.values().stream().mapToInt(Integer::intValue).sum())),1,row);
            for(int i=0;i<5;i++)table.add(caption(total(data,values.getOrDefault(1<<i,0))),i+2,row);
            table.add(caption(total(data,values.getOrDefault(0,0))),7,row);
            table.add(caption(total(data,values.entrySet().stream().filter(e->Integer.bitCount(e.getKey())>1).mapToInt(Map.Entry::getValue).sum())),8,row);
            row++;
        }
        var detail=new ComboBox<LutePools.Rarity>();detail.getItems().setAll(LutePools.Rarity.values());detail.setValue(LutePools.Rarity.RARE);
        var breakdown=caption("");breakdown.setId("lute-reserve-color-combinations");
        Runnable refresh=()->{
            var values=counts.getOrDefault(detail.getValue(),Map.of());
            var parts=new ArrayList<String>();
            for(int mask=1;mask<32;mask++)if(Integer.bitCount(mask)>1&&values.getOrDefault(mask,0)>0)
                parts.add(LuteTradeCards.Color.fromMask(mask)+" "+values.get(mask));
            breakdown.setText(parts.isEmpty()?(data.completeCounts()?NeoText.get("lute.noMulticolorCopies"):visibility==LuteTradeConfig.ReserveVisibility.KNOWN?NeoText.get("lute.noKnownMulticolorCopies"):NeoText.get("lute.hidden")):String.join(" · ",parts));
        };
        detail.setOnAction(e->refresh.run());refresh.run();
        var combo=new HBox(UiScale.px(7),caption(NeoText.get("lute.multicolorDetail")),detail);combo.setAlignment(Pos.CENTER_LEFT);
        multiDetails.getChildren().addAll(combo,breakdown);
        metrics.getChildren().addAll(title,table,multiDetails);
        combinations.setId("lute-reserve-combinations-inline");
        combinations.getStyleClass().addAll("lute-reserve-metrics","lute-reserve-metrics-compact","lute-combinations-inline");
        combinations.setMinHeight(Region.USE_PREF_SIZE);combinations.setMinWidth(UiScale.px(240));combinations.setPrefWidth(UiScale.px(370));combinations.setMaxWidth(Double.MAX_VALUE);
        var combosTitle=new Label(NeoText.get("lute.multicolorCombinations"));combosTitle.getStyleClass().add("lute-reserve-heading");
        var comboRows=new VBox(UiScale.px(2));comboRows.setMinWidth(Region.USE_PREF_SIZE);
        for(var r:LutePools.Rarity.values()){
            var values=counts.getOrDefault(r,Map.of());var parts=new ArrayList<String>();
            for(int mask=1;mask<32;mask++)if(Integer.bitCount(mask)>1&&values.getOrDefault(mask,0)>0)parts.add(LuteTradeCards.Color.fromMask(mask)+"\u00a0"+values.get(mask));
            var rarityName=caption(switch(r){case MYTHIC->NeoText.get("lute.mythic");case RARE->NeoText.get("lute.rare");case UNCOMMON->NeoText.get("lute.uncommon");case COMMON->NeoText.get("lute.common");});
            rarityName.getStyleClass().addAll("lute-combination-rarity","lute-stock-count","lute-stock-"+r.name().toLowerCase(Locale.ROOT));
            rarityName.setMinWidth(UiScale.px(79));rarityName.setWrapText(false);
            var valuesLabel=new Label(parts.isEmpty()?(data.completeCounts()?NeoText.get("lute.none"):visibility==LuteTradeConfig.ReserveVisibility.KNOWN?NeoText.get("lute.noneKnown"):NeoText.get("lute.hidden")):String.join(" · ",parts));
            valuesLabel.setId("lute-combination-"+r.name().toLowerCase(Locale.ROOT));
            valuesLabel.getStyleClass().add("lute-combination-values");
            valuesLabel.setWrapText(false);valuesLabel.setMinWidth(Region.USE_PREF_SIZE);valuesLabel.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(valuesLabel,Priority.ALWAYS);
            var detailRow=new HBox(UiScale.px(6),rarityName,valuesLabel);detailRow.setAlignment(Pos.TOP_LEFT);
            comboRows.getChildren().add(detailRow);
        }
        comboScroll.setContent(comboRows);comboScroll.setId("lute-combinations-scroll");
        comboScroll.getStyleClass().add("dialog-scroll");comboScroll.setFitToWidth(false);
        comboScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);comboScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        // Four natural single-line rows; horizontal overflow only when needed.
        comboScroll.setMaxHeight(Region.USE_PREF_SIZE);comboScroll.setMinHeight(Region.USE_PREF_SIZE);
        comboScroll.prefHeightProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(
                ()->Math.ceil(comboRows.prefHeight(-1))+(comboScroll.getHbarPolicy()==ScrollPane.ScrollBarPolicy.ALWAYS?UiScale.px(12):0),
                comboRows.layoutBoundsProperty(),comboScroll.hbarPolicyProperty()));
        Runnable updateOverflow=()->{
            if(comboScroll.getWidth()<=0)return;
            var policy=comboRows.prefWidth(-1)>comboScroll.getWidth()-0.5
                    ?ScrollPane.ScrollBarPolicy.ALWAYS:ScrollPane.ScrollBarPolicy.NEVER;
            if(comboScroll.getHbarPolicy()!=policy)comboScroll.setHbarPolicy(policy);
        };
        comboScroll.widthProperty().addListener((o,a,b)->updateOverflow.run());
        comboRows.layoutBoundsProperty().addListener((o,a,b)->updateOverflow.run());
        combinations.getChildren().addAll(combosTitle,comboScroll);
        Tooltip.install(table,new Tooltip(NeoText.get("lute.remainingPhysicalCopiesColorsAreExactSingle")));
        if(!named)metrics.getChildren().add(caption(NeoText.get("lute.individualCardIdentitiesAreHidden")));
        cards=catalog!=null?printings(catalog.preferred()):named?data.cards():List.of();
        if(visibility==LuteTradeConfig.ReserveVisibility.KNOWN&&!data.completeCounts())metrics.getChildren().add(caption(NeoText.get("lute.onlyRevealedPrintingsAreShownOtherCards")));
        mana=new LuteManaSelector("lute-reserve-mana",mask->{colorless.setSelected(false);filter();});
        if(!named)return;
        mana.compact();

        browser.setId("lute-reserve-browser");browser.setMinHeight(0);browser.setMinWidth(0);browser.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);
        browser.getStyleClass().add("lute-reserve-browser");
        count.setId("lute-reserve-result-count");count.getStyleClass().add("lute-live-availability");
        var clear=new Button(NeoText.get("lute.clearFilters"));clear.getStyleClass().add("btn-secondary");
        clear.setId("lute-reserve-clear");clear.setOnAction(e->{mana.setMask(0);colorless.setSelected(false);mixes.setSelected(false);rarity.getSelectionModel().selectFirst();search.clear();filter();});

        search.setId("lute-reserve-search");search.setPromptText(NeoText.get("lute.searchNamesTypesOrRulesText"));search.setPrefWidth(UiScale.px(240));
        rarity.setId("lute-reserve-rarity");rarity.getItems().setAll(NeoText.get("lute.allRarities"),NeoText.get("lute.mythic"),NeoText.get("lute.rare"),NeoText.get("lute.uncommon"),NeoText.get("lute.common"));rarity.getSelectionModel().selectFirst();
        colorless.setId("lute-reserve-colorless");colorless.setAccessibleText(NeoText.get("lute.colorlessOnly"));colorless.setTooltip(new Tooltip(NeoText.get("lute.colorlessOnly")));
        var symbol=ManaIcons.view("C",UiScale.px(22));
        if(symbol!=null){symbol.getStyleClass().add("lute-mana-symbol");colorless.setGraphic(symbol);colorless.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);}
        colorless.getStyleClass().addAll("lute-mana-toggle","mana-c");double size=UiScale.px(36);
        colorless.setMinSize(size,size);colorless.setPrefSize(size,size);colorless.setMaxSize(size,size);
        colorless.setOnAction(e->{mana.setMask(0);filter();});
        mixes.setId("lute-reserve-mixes");mixes.setOnAction(e->filter());
        mixes.setTooltip(new Tooltip(NeoText.get("lute.includeCardsContainingAllSelectedColorsEven")));
        var palette=new HBox(UiScale.px(6),mana,colorless);palette.setAlignment(Pos.CENTER_LEFT);
        Tooltip.install(palette,new Tooltip(NeoText.get("lute.browseOnlyExactColorsUnlessIncludeMixes")));
        scale.setId("lute-reserve-scale");scale.setAccessibleText(NeoText.get("lute.reserveCardScale"));scale.setTooltip(new Tooltip(NeoText.get("lute.reserveCardScale")));scale.getItems().setAll("75%","90%","100%","115%","130%","150%");scale.setValue("100%");
        scale.valueProperty().addListener((o,a,b)->layoutRows(true));
        var filters=new FlowPane(UiScale.px(10),UiScale.px(5),rarity,palette,mixes,search,scale,count,clear);
        filters.setAlignment(Pos.CENTER_LEFT);
        gallery.setId("lute-reserve-card-list");gallery.getStyleClass().add("lute-collection-grid");
        gallery.setMinHeight(0);gallery.setPrefHeight(UiScale.px(300));gallery.setFocusTraversable(false);
        gallery.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(List<LutePracticeSession.ReserveCard> row,boolean empty){
                super.updateItem(row,empty);setText(null);
                if(empty||row==null){setGraphic(null);return;}
                var faces=new HBox(UiScale.px(9));faces.setAlignment(Pos.TOP_LEFT);
                for(var card:row)faces.getChildren().add(tile(card));
                setGraphic(faces);
            }
        });
        gallery.widthProperty().addListener((o,a,b)->layoutRows(false));
        gallery.heightProperty().addListener((o,a,b)->layoutRows(false));
        search.textProperty().addListener((o,a,b)->filter());
        rarity.valueProperty().addListener((o,a,b)->filter());
        VBox.setVgrow(gallery,Priority.ALWAYS);
        if(catalog!=null){
            // The gallery search remains a card filter. Set selection uses the
            // same named/code combo convention and type-to-search as event setup.
            edition.setId("lute-catalog-expansion");edition.setAccessibleText(NeoText.get("lute.browseExpansion"));
            edition.setConverter(new javafx.util.StringConverter<>(){
                public String toString(String code){
                    if(code==null)return "";
                    var set=forge.model.FModel.getMagicDb().getEditions().get(code);
                    return set==null?code:set.getName()+" ("+code+")";
                }
                public String fromString(String text){return text;}
            });
            edition.getStyleClass().add("team-combo");
            edition.setItems(javafx.collections.FXCollections.observableArrayList(catalog.sets()));
            edition.setValue(catalog.preferred());edition.setPrefWidth(UiScale.px(265));edition.setMaxWidth(Double.MAX_VALUE);
            edition.setDisable(catalog.sets().size()==1);
            edition.setTooltip(new Tooltip(NeoText.get("lute.chooseAnExpansionToBrowseThisDoes")));
            edition.valueProperty().addListener((o,a,b)->{
                if(b!=null&&catalog.sets().contains(b)&&!Objects.equals(a,b)){
                    cards=printings(b);filter();
                }
            });
            var heading=new Label(NeoText.get("lute.expansionCatalog"));heading.getStyleClass().add("lute-reserve-heading");heading.setId("lute-catalog-heading");
            var explanation=caption(NeoText.get("lute.browseOnlyNotAListOfGuaranteed"));
            explanation.setId("lute-catalog-note");
            var picker=new FlowPane(UiScale.px(10),UiScale.px(4),heading,edition,explanation);
            picker.setAlignment(Pos.CENTER_LEFT);
            browser.getChildren().add(picker);
            scale.setAccessibleText(NeoText.get("lute.catalogCardScale"));scale.setTooltip(new Tooltip(NeoText.get("lute.catalogCardScale")));
        }
        browser.getChildren().addAll(filters,gallery);
        filter();
    }
    /** Dashboard overlay,. Always public set data,
     * even when the separate finite reserve is hidden or currently unavailable. */
    public static VBox catalogDialog(Catalog catalog,double width,double height,Runnable close){
        var pane=new LuteReservePane(catalog);
        var button=new Button(NeoText.get("lute.close"));button.getStyleClass().add("btn-primary");
        button.setId("lute-catalog-close");button.setOnAction(e->close.run());
        var footer=new HBox(button);footer.setAlignment(Pos.CENTER_RIGHT);
        var panel=new VBox(UiScale.px(8),pane.browser(),footer);panel.setId("lute-catalog-dialog");
        panel.getStyleClass().add("lute-panel");panel.setPadding(new Insets(UiScale.px(14)));
        VBox.setVgrow(pane.browser(),Priority.ALWAYS);
        double w=Math.min(UiScale.px(1250),Math.max(300,width-80)),h=Math.max(260,height-90);
        panel.setPrefSize(w,h);panel.setMaxSize(w,h);panel.setMinSize(0,0);
        return panel;
    }
    public VBox metrics(){return metrics;}
    public VBox browser(){return browser;}
    public VBox inlineCombinations(){
        metrics.getChildren().remove(multiDetails);
        metrics.getStyleClass().add("lute-reserve-metrics-compact");
        return combinations;
    }
    public void wideSummary(){
        metrics.getChildren().removeAll(table,multiDetails);
        table.setPrefWidth(UiScale.px(650));multiDetails.setPrefWidth(UiScale.px(320));
        multiDetails.setMinWidth(0);HBox.setHgrow(table,Priority.ALWAYS);HBox.setHgrow(multiDetails,Priority.SOMETIMES);
        var row=new HBox(UiScale.px(24),table,multiDetails);row.setAlignment(Pos.CENTER_LEFT);
        metrics.getChildren().add(1,row);
    }
    public boolean hasBrowser(){return named;}

    private void filter(){
        if(!named)return;
        int index=rarity.getSelectionModel().getSelectedIndex();
        int mask=mana.mask();
        if(mask==0||mask==31)mixes.setSelected(false);
        mixes.setDisable(mask==0||mask==31);
        var color=colorless.isSelected()?LuteTradeCards.Color.COLORLESS:LuteTradeCards.Color.fromMask(mask,mixes.isSelected());
        filtered=cards.stream().filter(c->index<=0||LuteTradeCards.rarity(c.card())==LutePools.Rarity.values()[index-1])
                .filter(c->color.matches(c.card())).filter(c->DeckFilter.matchesReview(c.card(),search.getText())).toList();
        int copies=filtered.stream().mapToInt(LutePracticeSession.ReserveCard::copies).sum();
        count.setText(catalog!=null?filtered.size()+NeoText.get("lute.printings"):filtered.size()+(visibility==LuteTradeConfig.ReserveVisibility.KNOWN?NeoText.get("lute.knownPrintings"):NeoText.get("lute.printings"))+" · "+copies+NeoText.get("lute.copies"));
        gallery.setPlaceholder(caption(cards.isEmpty()?(catalog!=null?NeoText.get("lute.noEligiblePrintingsInstalledForThisExpansion"):NeoText.get("lute.noCardIdentitiesHaveBeenRevealedYet")):NeoText.get("lute.noMatchingPrintings")));
        layoutRows(true);
    }
    private void layoutRows(boolean force){
        double available=gallery.getWidth()>0?gallery.getWidth():UiScale.px(820);
        double base=UiScale.px(115);
        if(gallery.getHeight()>0)base=Math.min(base,Math.max(UiScale.px(65),(gallery.getHeight()-UiScale.px(54))/CardNode.ASPECT));
        double factor=switch(scale.getValue()==null?"100%":scale.getValue()){case "75%"->.75;case "90%"->.90;case "115%"->1.15;case "130%"->1.30;case "150%"->1.50;default->1.0;};
        double width=Math.floor(Math.max(40,Math.min(base*factor,available-UiScale.px(40))));
        int cols=Math.max(1,(int)Math.floor((available-UiScale.px(34))/(width+UiScale.px(17))));
        if(!force&&columns==cols&&width==cardWidth)return;
        columns=cols;cardWidth=width;
        var rows=new ArrayList<List<LutePracticeSession.ReserveCard>>();
        for(int i=0;i<filtered.size();i+=cols)rows.add(filtered.subList(i,Math.min(i+cols,filtered.size())));
        gallery.setFixedCellSize(Math.ceil(width*CardNode.ASPECT+UiScale.px(51)));
        gallery.getItems().setAll(rows);if(force&&!rows.isEmpty())gallery.scrollTo(0);
    }
    private VBox tile(LutePracticeSession.ReserveCard item){
        var p=item.card();var view=CardView.getCardForUi(p);
        var face=new CardNode(cardWidth);face.setRotationEnabled(false);face.setCard(view);
        var name=caption(p.getName());name.setMaxWidth(cardWidth);name.setMaxHeight(UiScale.px(30));name.setTextOverrun(OverrunStyle.ELLIPSIS);
        name.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var qty=caption(catalog!=null?p.getEdition():p.getEdition()+" · "+item.copies()+(cardWidth<UiScale.px(92)?"":NeoText.get("lute.left")));qty.getStyleClass().add("lute-reserve-quantity");
        var tile=new VBox(3,face,name,qty);tile.setAlignment(Pos.TOP_CENTER);
        tile.getStyleClass().add("lute-reserve-tile");tile.setUserData(item);tile.setFocusTraversable(true);
        double width=cardWidth+UiScale.px(8);tile.setMinWidth(width);tile.setPrefWidth(width);tile.setMaxWidth(width);
        tile.setAccessibleRole(AccessibleRole.BUTTON);tile.setAccessibleText(p.getName()+" · "+p.getEdition()+(catalog!=null?"":" · "+item.copies()+NeoText.get("lute.remaining"))+NeoText.get("lute.viewCard"));
        tile.setOnMouseClicked(e->{CardZoom.show(face,view);e.consume();});
        tile.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER||e.getCode()==KeyCode.SPACE){CardZoom.show(face,view);e.consume();}});
        var tip=new Tooltip(p.getName()+" · "+p.getEdition()+" #"+p.getCollectorNumber()+(catalog!=null?"":" · "+item.copies()+NeoText.get("lute.remaining"))+"\n"+p.getRules().getType()+"\n"+p.getRules().getOracleText());
        tip.setWrapText(true);tip.setMaxWidth(UiScale.px(380));Tooltip.install(tile,tip);return tile;
    }
    private static String total(Data data,int n){return !data.completeCounts()&&data.visibility()==LuteTradeConfig.ReserveVisibility.HIDDEN?"—":Integer.toString(n);}
    private static Label caption(String text){var l=new Label(text);l.setWrapText(true);l.getStyleClass().add("caption");return l;}
}
