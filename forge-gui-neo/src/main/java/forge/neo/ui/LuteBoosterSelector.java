package forge.neo.ui;

import forge.neo.NeoText;

import forge.card.CardEdition;
import forge.neo.lute.LuteSealedPool;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;
import java.util.*;

/** Pack quantities are independent from custom pool expansion quantities. */
final class LuteBoosterSelector extends VBox {
    private final ComboBox<String> edition=new ComboBox<>();
    private final Spinner<Integer> addCount=new Spinner<>(1,LuteSealedPool.MAX_PACKS,LuteSealedPool.DEFAULT_PACKS);
    private final Button add=new Button(NeoText.get("lute.add"));
    private final VBox rows=new VBox(5);
    private final Label summary=new Label();
    private final Map<String,String> names=new LinkedHashMap<>();
    private final Map<String,Integer> packs=new LinkedHashMap<>();
    private final Runnable changed;

    LuteBoosterSelector(List<CardEdition> editions,Runnable changed){
        super(8);this.changed=changed;setId("lute-booster-selector");
        for(var e:editions)if(LuteSealedPool.available(e))names.put(e.getCode(),e.getName()+" ("+e.getCode()+")");
        edition.getItems().setAll(names.keySet());
        edition.setId("lute-booster-edition");edition.setMaxWidth(Double.MAX_VALUE);edition.setMinWidth(90);
        edition.getStyleClass().add("team-combo");
        edition.setConverter(new StringConverter<>(){
            public String toString(String code){return code==null?"":names.getOrDefault(code,code);}
            public String fromString(String s){return s;}
        });
        addCount.setId("lute-booster-add-count");addCount.setMinWidth(UiScale.px(84));addCount.setPrefWidth(UiScale.px(84));addCount.setMaxWidth(UiScale.px(84));addCount.setEditable(false);
        add.setId("lute-booster-add");add.getStyleClass().add("btn-secondary");add.setMinWidth(UiScale.px(58));
        HBox.setHgrow(edition,Priority.ALWAYS);
        var picker=new HBox(7,edition,addCount,add);picker.setAlignment(Pos.CENTER_LEFT);
        var hint=new Label(NeoText.get("lute.everyParticipantOpensTheirOwnPacksFrom"));hint.setWrapText(true);
        summary.setId("lute-booster-count");summary.setStyle("-fx-font-weight: bold;");
        var scroll=new ScrollPane(rows);scroll.setId("lute-booster-rows");scroll.getStyleClass().add("dialog-scroll");scroll.setFitToWidth(true);scroll.setPrefViewportHeight(UiScale.px(145));
        getChildren().addAll(picker,scroll,summary,hint);
        add.setOnAction(e->adjust(edition.getValue(),addCount.getValue()));
        edition.valueProperty().addListener((o,a,b)->updateAdd());
        addCount.valueProperty().addListener((o,a,b)->updateAdd());
        if(!names.isEmpty()){
            var initial=names.containsKey("FIN")?"FIN":names.keySet().iterator().next();
            edition.setValue(initial);packs.put(initial,LuteSealedPool.DEFAULT_PACKS);
        }
        redraw();
    }
    Map<String,Integer> packs(){return Collections.unmodifiableMap(new LinkedHashMap<>(packs));}
    int count(){return packs.values().stream().mapToInt(Integer::intValue).sum();}
    void restore(Map<String,Integer> saved){
        packs.clear();packs.putAll(saved);redraw();
    }
    boolean available(){return packs.keySet().stream().allMatch(names::containsKey);}
    private void adjust(String code,int amount){
        if(code==null||!names.containsKey(code)&&amount>0||count()+amount>LuteSealedPool.MAX_PACKS)return;
        int n=packs.getOrDefault(code,0)+amount;
        if(n<=0)packs.remove(code);else packs.put(code,n);
        redraw();changed.run();
    }
    private void updateAdd(){add.setDisable(edition.getValue()==null||count()+addCount.getValue()>LuteSealedPool.MAX_PACKS);}
    private void redraw(){
        rows.getChildren().clear();
        for(var entry:packs.entrySet()){
            String code=entry.getKey();int n=entry.getValue();
            var name=new Label(names.getOrDefault(code,code+NeoText.get("lute.boosterUnavailable")));name.setWrapText(true);name.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(name,Priority.ALWAYS);
            var minus=new Button("−");minus.setId("lute-booster-minus-"+code);
            var plus=new Button("+");plus.setId("lute-booster-plus-"+code);plus.setDisable(count()>=LuteSealedPool.MAX_PACKS||!names.containsKey(code));
            for(var button:List.of(minus,plus)){button.getStyleClass().add("lute-expansion-step");button.setMinSize(UiScale.px(29),UiScale.px(30));button.setPrefSize(UiScale.px(29),UiScale.px(30));}
            var number=new Label(Integer.toString(n));number.getStyleClass().add("lute-expansion-count");number.setId("lute-booster-count-"+code);number.setMinWidth(UiScale.px(25));number.setAlignment(Pos.CENTER);
            minus.setOnAction(e->adjust(code,-1));plus.setOnAction(e->adjust(code,1));
            var stepper=new HBox(0,minus,number,plus);stepper.getStyleClass().add("lute-expansion-stepper");stepper.setAlignment(Pos.CENTER);
            var row=new HBox(8,name,stepper);row.getStyleClass().add("lute-expansion-cell");row.setAlignment(Pos.CENTER_LEFT);
            rows.getChildren().add(row);
        }
        summary.setText(count()+NeoText.get("lute.boostersPerPlayer"));updateAdd();
    }
}
