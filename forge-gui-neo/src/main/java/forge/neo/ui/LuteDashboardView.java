package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.game.card.CardView;
import forge.item.PaperCard;

import forge.neo.lute.LuteColorPlan;
import forge.neo.lute.LutePools;
import forge.neo.lute.LutePools.Rarity;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.text.TextAlignment;
import java.util.*;

/** Presentation for the tournament dashboard. */
public final class LuteDashboardView {
    private LuteDashboardView(){}
    public static VBox panel(Node... children){
        var box=new VBox(UiScale.px(4),children);
        box.setAlignment(Pos.CENTER);box.setMinWidth(0);box.setPadding(new Insets(UiScale.px(8)));
        box.getStyleClass().add("lute-dashboard-panel");return box;
    }
    public static void action(Button b){
        if(!b.getStyleClass().contains("lute-dashboard-action"))b.getStyleClass().add("lute-dashboard-action");
        b.setMinHeight(UiScale.px(40));
    }
    public static VBox stat(String value,String caption,String id){
        var number=new Label(value);number.getStyleClass().add("lute-stat-value");number.setWrapText(true);
        number.setTextAlignment(TextAlignment.CENTER);if(id!=null)number.setId(id);
        var heading=new Label(caption.toUpperCase(Locale.ROOT));heading.getStyleClass().add("lute-stat-title");
        heading.setWrapText(true);heading.setTextAlignment(TextAlignment.CENTER);
        var box=panel(heading,number);box.getStyleClass().add("lute-stat-tile");return box;
    }
    public static String expansionText(List<String> codes,int legacyCopies){
        String text=String.join(" · ",codes.stream().limit(5).toList())+(codes.size()>5?" +"+(codes.size()-5):"");
        if(legacyCopies>0&&codes.size()==1)text+=" ×"+legacyCopies;
        return text.replace(" ×","\u00a0×");
    }
    /** The same labels and explanatory tooltip for both tournament modes. */
    public static VBox expansions(LutePools.Settings settings,int sharedCopies){
        return expansions(settings,sharedCopies,null);
    }
    public static VBox expansions(LutePools.Settings settings,int sharedCopies,Runnable browse){
        var codes=settings.expansionLabels();
        int legacyCopies=sharedCopies>0&&!settings.mixedExpansions()?sharedCopies:0;
        String tip=String.join(", ",codes)+(sharedCopies>0?(settings.completeExpansions()?
            NeoText.get("lute.ncompleteSelectedExpansionsReprintsInDifferentSets"):
            NeoText.get("lute.nlegacyGlobalCap")+sharedCopies+NeoText.get("lute.copiesPerCardNameReprintsShareThe")):"");
        return expansionTile(codes,legacyCopies,settings.sealed(),tip,browse);
    }
    public static VBox expansionTile(List<String> codes,int legacyCopies,boolean sealed,String tip){
        return expansionTile(codes,legacyCopies,sealed,tip,null);
    }
    public static VBox expansionTile(List<String> codes,int legacyCopies,boolean sealed,String tip,Runnable browse){
        var box=stat(expansionText(codes,legacyCopies),sealed?NeoText.get("lute.boosterPacks"):NeoText.get("lute.expansions"),"lute-expansions");
        box.getChildren().get(1).getStyleClass().add("lute-stat-expansions");
        if(browse!=null){
            tip+=NeoText.get("lute.nclickToBrowseTheExpansionCatalog");
            box.setCursor(javafx.scene.Cursor.HAND);box.setFocusTraversable(true);
            box.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
            box.setAccessibleText((sealed?NeoText.get("lute.boosterPacks"):NeoText.get("lute.expansions"))+" · "+String.join(", ",codes)+NeoText.get("lute.browseCards"));
            box.setOnMouseClicked(e->{browse.run();e.consume();});
            box.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER||e.getCode()==javafx.scene.input.KeyCode.SPACE){browse.run();e.consume();}});
        }
        Tooltip.install(box,new Tooltip(tip));
        return box;
    }
    public static VBox stock(String title,String id,Map<Rarity,Integer> counts,String tip){
        var box=stat(Integer.toString(counts.values().stream().mapToInt(Integer::intValue).sum()),title,id);
        var row=new FlowPane(UiScale.px(6),UiScale.px(3));row.setAlignment(Pos.CENTER);
        for(var rarity:Rarity.values()){
            var count=new Label(counts.getOrDefault(rarity,0)+" "+rarity.name().charAt(0));
            count.getStyleClass().addAll("lute-stock-count","lute-stock-"+rarity.name().toLowerCase(Locale.ROOT));row.getChildren().add(count);
        }
        row.setId(id+"-rarities");box.getChildren().add(row);Tooltip.install(box,new Tooltip(tip));return box;
    }
    public static void colors(VBox tile,int mask){
        if(mask==LuteColorPlan.UNRESTRICTED||mask==LuteColorPlan.ALL)return;
        var value=(Label)tile.getChildren().get(1);
        var symbols=new HBox(UiScale.px(4));symbols.setAlignment(Pos.CENTER);
        for(int i=0;i<5;i++)if((mask&(1<<i))!=0){
            String letter=String.valueOf("WUBRG".charAt(i));var symbol=ManaIcons.view(letter,UiScale.px(22));
            symbols.getChildren().add(symbol==null?new Label(letter):symbol);
        }
        value.setGraphic(symbols);value.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        value.setAccessibleText(LuteColorPlan.label(mask));value.setTooltip(new Tooltip(LuteColorPlan.label(mask)));
    }
    public static HBox medals(long gold,long silver,long bronze){
        var row=new HBox(UiScale.px(9));row.setAlignment(Pos.CENTER);
        String[] values={"● G "+gold,"● S "+silver,"● B "+bronze};
        String[] colors={"#e4ba5c","#c9d0d8","#c99165"},types={NeoText.get("lute.gold"),NeoText.get("lute.silver2"),NeoText.get("lute.bronze2")};
        for(int i=0;i<3;i++){var medal=new Label(values[i]);medal.setStyle("-fx-text-fill: "+colors[i]+"; -fx-font-weight: bold;");Tooltip.install(medal,new Tooltip(types[i]));row.getChildren().add(medal);}
        return row;
    }
    public static final class Stats extends VBox {
        private List<Region> tiles=List.of();
        private int columns=-1;
        public Stats(){super(UiScale.px(5));setId("lute-stat-tiles");setMinWidth(0);widthProperty().addListener((o,a,b)->reflow(b.doubleValue()));}
        public void setTiles(List<? extends Region> next){
            if(tiles.equals(next))return;
            tiles=List.copyOf(next);columns=-1;
            for(var tile:tiles){
                var box=(VBox)tile;
                box.setPadding(new Insets(UiScale.px(5)));box.setSpacing(UiScale.px(2));
                box.setMinWidth(0);box.setMaxWidth(Double.MAX_VALUE);
                box.setPrefWidth(UiScale.px("lute-career-record".equals(box.getId())?190:box.getChildren().size()>2||"lute-expansions".equals(box.getChildren().get(1).getId())?140:100));
                HBox.setHgrow(box,Priority.ALWAYS);
                for(int i=2;i<box.getChildren().size();i++)if(box.getChildren().get(i) instanceof Label l){
                    if(!l.getStyleClass().contains("lute-stat-secondary"))l.getStyleClass().add("lute-stat-secondary");l.setTextAlignment(TextAlignment.CENTER);
                }
            }
            double width=getWidth()>0?getWidth():javafx.stage.Screen.getPrimary().getVisualBounds().getWidth()-52;
            reflow(width);
        }
        public void reflow(double width){
            if(width<=0)return;
            int n=Math.max(2,Math.min(tiles.size(),(int)((width+getSpacing())/UiScale.px(107))));
            if(n==columns)return;
            columns=n;for(Node child:List.copyOf(getChildren()))((HBox)child).getChildren().clear();
            getChildren().clear();if(tiles.isEmpty())return;
            int rows=(tiles.size()+n-1)/n,base=tiles.size()/rows,extra=tiles.size()%rows,start=0;
            for(int i=0;i<rows;i++){
                var row=new HBox(UiScale.px(5));row.setMinWidth(0);
                int count=base+(i<extra?1:0);
                for(int j=0;j<count;j++)row.getChildren().add(tiles.get(start++));
                getChildren().add(row);
            }
        }
    }
    public static GridPane summary(Region deck,Region reward,Region actions){
        var grid=new GridPane();grid.setId("lute-dashboard-row");grid.setHgap(UiScale.px(10));grid.setVgap(UiScale.px(10));grid.setMinWidth(0);
        grid.getChildren().addAll(deck,reward,actions);
        final int[] previous={-1};
        java.util.function.DoubleConsumer reflow=width->{
            if(width<=0)return;
            int mode=width>=UiScale.px(840)?0:width>=UiScale.px(580)?1:2;
            if(mode==previous[0])return;previous[0]=mode;grid.getColumnConstraints().clear();
            for(double weight:mode==0?new double[]{37,24,39}:mode==1?new double[]{56,44}:new double[]{100}){
                var c=new ColumnConstraints();c.setPercentWidth(weight);c.setMinWidth(0);c.setFillWidth(true);grid.getColumnConstraints().add(c);
            }
            GridPane.setConstraints(deck,0,0);GridPane.setConstraints(reward,mode==2?0:1,mode==2?1:0);
            GridPane.setConstraints(actions,mode==0?2:0,mode==0?0:mode==1?1:2,mode==1?2:1,1);
        };
        reflow.accept(javafx.stage.Screen.getPrimary().getVisualBounds().getWidth()-52);
        grid.widthProperty().addListener((o,a,b)->reflow.accept(b.doubleValue()));return grid;
    }
    /** The same heading, tooltip and preview construction in both modes. */
    public static HBox deckHeading(Label name,Label count){
        name.setId("lute-active-deck");
        if(!name.getStyleClass().contains("lute-dashboard-deck-name"))name.getStyleClass().add("lute-dashboard-deck-name");
        name.setWrapText(false);name.setMinWidth(0);name.setMaxWidth(UiScale.px(180));name.setTooltip(new Tooltip());
        name.getTooltip().textProperty().bind(name.textProperty());
        var row=new HBox(UiScale.px(8),name,count);row.setId("lute-deck-heading");row.setAlignment(Pos.CENTER);return row;
    }
    public static String deckCount(int cards,int builds){return cards+NeoText.get("lute.cards4")+builds+(builds==1?NeoText.get("lute.savedBuild"):NeoText.get("lute.savedBuilds"));}
    public static HBox deckPreview(){
        var preview=new HBox(UiScale.px(5));preview.setAlignment(Pos.CENTER);preview.setId("lute-deck-preview");
        preview.setMinWidth(0);preview.setMaxWidth(Double.MAX_VALUE);
        preview.widthProperty().addListener((o,a,b)->fitPreviews(preview));return preview;
    }
    public static void deckFaces(HBox preview,Collection<forge.item.PaperCard> cards,String empty){
        var best=new LinkedHashMap<String,forge.item.PaperCard>();
        cards.stream().filter(c->!c.getRules().getType().isBasicLand())
            .sorted(Comparator.comparingInt((forge.item.PaperCard c)->{
                var rarity=forge.neo.lute.LuteTradeCards.rarity(c);return rarity==null?4:rarity.ordinal();
            }).thenComparing(forge.item.PaperCard::getName))
            .forEach(c->best.putIfAbsent(forge.model.FModel.getMagicDb().getCommonCards().getNormalizedName(c.getName()),c));
        preview.getChildren().clear();
        best.values().stream().limit(5).forEach(c->preview.getChildren().add(LuteDashboardView.preview(c,UiScale.px(76))));
        if(preview.getChildren().isEmpty()){var label=new Label(empty);label.getStyleClass().add("caption");preview.getChildren().add(label);}
        fitPreviews(preview);
        javafx.application.Platform.runLater(()->fitPreviews(preview));
    }
    public static void fitPreviews(HBox preview){
        double available=preview.getWidth();int count=preview.getChildren().size();
        if(available<=0||count==0||!(preview.getChildren().get(0) instanceof forge.neo.card.CardNode))return;
        double gap=preview.getSpacing();
        int fit=Math.max(1,Math.min(count,(int)((available+gap)/(UiScale.px(48)+gap))));
        double w=Math.max(1,Math.min(UiScale.px(76),Math.floor((available-gap*(fit-1))/fit)));
        for(int i=0;i<count;i++){
            var face=(forge.neo.card.CardNode)preview.getChildren().get(i);
            face.setVisible(i<fit);face.setManaged(i<fit);
            if(i<fit&&Math.abs(face.getCardWidth()-w)>.5)face.setCardWidth(w);
        }
    }
    /** Same compact face/zoom used by the solo tournament dashboard. */
    public static CardNode preview(PaperCard paper,double width){
        var view=CardView.getCardForUi(paper);
        var face=new CardNode(width);
        face.setRotationEnabled(false);face.setCard(view);
        face.setOnMouseClicked(e->CardZoom.show(face,view));
        Tooltip.install(face,new Tooltip(paper.getName()));
        return face;
    }
}
