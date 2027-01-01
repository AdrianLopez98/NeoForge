package forge.neo.ui;

import forge.neo.NeoText;

import forge.card.CardType;
import forge.neo.deck.DeckReviewData;
import java.util.LinkedHashMap;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.*;

/** Extended, collapsible statistics for View the deck. Counts always describe
 * the whole main deck, not just the matches of a search query. */
final class DeckReviewStatsPane extends VBox {
    private static final String[] SYMBOLS={"W","U","B","R","G","C"};
    private static final String[] COLORS={NeoText.get("lute.white"),NeoText.get("lute.blue"),NeoText.get("lute.black"),NeoText.get("lute.red"),NeoText.get("lute.green"),NeoText.get("lute.colorless")};
    private final VBox summary=new VBox(8),typeRows=new VBox(3);
    private final Map<CardType.CoreType,Boolean> expanded=new LinkedHashMap<>();
    DeckReviewStatsPane(){
        setId("deck-review-stats");setSpacing(UiScale.px(10));
        var numbers=section(NeoText.get("lute.deckInNumbers"),summary,"deck-review-summary");
        var types=section(NeoText.get("lute.cardTypesSubtypes"),typeRows,"deck-review-types");
        getChildren().addAll(numbers,types);
    }
    private static TitledPane section(String title,VBox content,String id){
        content.setPadding(new Insets(UiScale.px(10)));content.setMinWidth(0);
        var pane=new TitledPane(title,content);pane.setId(id);
        pane.getStyleClass().add("builder-statistics");pane.setAnimated(false);pane.setExpanded(true);
        pane.setMaxWidth(Double.MAX_VALUE);return pane;
    }
    private static Label label(String value){var l=new Label(value);l.getStyleClass().add("home-subtitle");l.setWrapText(true);return l;}
    private static Label heading(String value){var l=new Label(value);l.getStyleClass().add("caption");return l;}

    void update(DeckReviewData data){
        summary.getChildren().clear();
        int landPct=percent(data.lands,data.cards);
        summary.getChildren().addAll(label(data.cards+NeoText.get("lute.cards4")+data.spells+NeoText.get("lute.spells")+data.lands+NeoText.get("lute.lands")+landPct+"%)"),
                label(data.basicLands+NeoText.get("lute.basicLands")+(data.lands-data.basicLands)+NeoText.get("lute.nonbasicLands")),
                heading(NeoText.get("lute.cardColorsOfSpells")),colorRow(data.colors,data.spells,true),
                label(data.multicolor+NeoText.get("lute.multicolored")+(data.multicolor==1?"spell":"spells")),
                heading(NeoText.get("lute.manaSymbolsInCosts")),colorRow(data.manaSymbols,java.util.Arrays.stream(data.manaSymbols).sum(),false));
        var colorHeading=(Label)summary.getChildren().get(2);
        colorHeading.setTooltip(new Tooltip(NeoText.get("lute.numberAndPercentageOfNonlandCardsOf")));
        var costHeading=(Label)summary.getChildren().get(5);
        costHeading.setTooltip(new Tooltip(NeoText.get("lute.countsSymbolsInCastingCostsNotCard")));
        summary.getChildren().get(3).setId("deck-review-color-counts");summary.getChildren().get(6).setId("deck-review-mana-symbols");
        typeRows.getChildren().clear();
        for(var e:data.types.entrySet()){
            var core=e.getKey();var count=e.getValue();
            String id="deck-review-type-"+core.name().toLowerCase(java.util.Locale.ROOT);
            var line=row(core.name(),count.total(),true);line.setId(id);
            if(count.subtypes().isEmpty()){typeRows.getChildren().add(line);continue;}
            var toggle=new ToggleButton();toggle.setId(id+"-toggle");
            toggle.getStyleClass().add("deck-review-type-toggle");
            toggle.setSelected(expanded.getOrDefault(core,true));
            toggle.setMaxWidth(Double.MAX_VALUE);toggle.setMinWidth(0);
            toggle.setAlignment(Pos.CENTER_LEFT);
            toggle.textProperty().bind(javafx.beans.binding.Bindings.when(toggle.selectedProperty())
                    .then("▾  "+core.name()).otherwise("▸  "+core.name()));
            toggle.setAccessibleText(core.name()+" · "+count.total()+NeoText.get("lute.cards2"));
            line.getChildren().set(0,toggle);HBox.setHgrow(toggle,Priority.ALWAYS);
            line.getStyleClass().add("deck-review-type-header");
            var items=new VBox(0);items.setMinWidth(0);items.setMaxWidth(Double.MAX_VALUE);
            items.setId(id+"-subtypes");
            int i=0;
            for(var sub:count.subtypes().entrySet()){
                var entry=row(sub.getKey(),sub.getValue(),false);
                entry.setId(id+"-"+sub.getKey().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+","-"));
                if(i++%2==0)entry.getStyleClass().add("deck-review-subtype-alt");
                items.getChildren().add(entry);
            }
            items.visibleProperty().bind(toggle.selectedProperty());items.managedProperty().bind(toggle.selectedProperty());
            toggle.selectedProperty().addListener((o,a,b)->expanded.put(core,b));
            var group=new VBox(0,line,items);group.setMinWidth(0);group.setMaxWidth(Double.MAX_VALUE);
            Tooltip.install(line,new Tooltip(NeoText.get("lute.cardsWithMultipleTypesOrSubtypesCan")));
            typeRows.getChildren().add(group);
        }
        if(data.types.isEmpty())typeRows.getChildren().add(label(NeoText.get("lute.noCardsInDeck")));
    }
    private static HBox row(String name,int count,boolean strong){
        var text=strong?heading(name):label(name);
        var val=strong?heading(Integer.toString(count)):label(Integer.toString(count));
        text.setMinWidth(0);text.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(text,Priority.ALWAYS);
        val.getStyleClass().add("deck-review-type-count");
        double countWidth=UiScale.px(52);
        val.setMinWidth(countWidth);val.setPrefWidth(countWidth);val.setMaxWidth(countWidth);
        val.setAlignment(Pos.CENTER_RIGHT);val.setWrapText(false);
        var row=new HBox(UiScale.px(8),text,val);
        row.setPadding(new Insets(2,UiScale.px(7),2,UiScale.px(strong?7:23)));
        row.setAlignment(Pos.CENTER_LEFT);row.setMinWidth(0);row.setMaxWidth(Double.MAX_VALUE);
        row.getStyleClass().add(strong?"deck-review-type-row":"deck-review-subtype-row");
        return row;
    }
    private static int percent(int n,int total){return total==0?0:(int)Math.round(100.0*n/total);}
    private static FlowPane colorRow(int[] counts,int denominator,boolean share){
        var row=new FlowPane(UiScale.px(8),UiScale.px(4));row.setAlignment(Pos.CENTER_LEFT);row.setPrefWrapLength(UiScale.px(270));
        for(int i=0;i<counts.length;i++){
            if(counts[i]==0)continue;
            Node icon=ManaIcons.view(SYMBOLS[i],UiScale.px(23));if(icon==null)icon=heading(SYMBOLS[i]);
            var count=heading(Integer.toString(counts[i]));
            var box=new VBox(2,icon,count);
            box.setId("deck-review-"+(share?"color-":"pip-")+SYMBOLS[i].toLowerCase(java.util.Locale.ROOT));
            box.setAlignment(Pos.CENTER);box.setMinWidth(UiScale.px(36));
            box.getChildren().add(label(percent(counts[i],denominator)+"%"));
            Tooltip.install(box,new Tooltip(COLORS[i]+": "+counts[i]+(share?NeoText.get("lute.of")+denominator+NeoText.get("lute.nonlandCards"):NeoText.get("lute.manaSymbols"))));
            row.getChildren().add(box);
        }
        if(row.getChildren().isEmpty())row.getChildren().add(label(share?NeoText.get("lute.noSpells"):NeoText.get("lute.noColoredOrColorlessManaSymbols")));
        return row;
    }
}
