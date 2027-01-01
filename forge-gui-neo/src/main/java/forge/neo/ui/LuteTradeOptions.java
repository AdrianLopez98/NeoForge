package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

final class LuteTradeOptions extends VBox {
    private final CheckBox enabled = new CheckBox(NeoText.get("lute.cardTrading"));
    private final CheckBox aiTrading=new CheckBox(NeoText.get("lute.allowAiRivalsToTrade"));
    private final Label aiHint=new Label(NeoText.get("lute.eachRivalKeepsOneHiddenStyleFor"));
    private final java.util.EnumMap<LuteTradeStyle,CheckBox> styles=new java.util.EnumMap<>(LuteTradeStyle.class);
    private int selectedStyles(){
        int mask=0;
        for(var e:styles.entrySet())if(e.getValue().isSelected())mask|=e.getKey().bit;
        return mask;
    }
    private final VBox aiControls=new VBox(4,aiTrading);
    private final Spinner<Integer> random = new Spinner<>(1,20,2), color = new Spinner<>(1,20,3);
    private final Spinner<Integer> upgrade=new Spinner<>(0,20,4),downgrade=new Spinner<>(0,20,1);
    private final ComboBox<LuteTradeConfig.ReserveVisibility> visibility=new ComboBox<>();
    private final VBox visibilityBox=new VBox(5,new Label(NeoText.get("lute.sharedReserveVisibility")),visibility);
    private final Spinner<Integer> limit = new Spinner<>(0,LuteTradeConfig.MAX_EXCHANGES,0);
    private final ComboBox<LuteTradeConfig.LimitPeriod> limitPeriod=new ComboBox<>();
    private final ComboBox<String> scope = new ComboBox<>();
    private final Label scopeTitle=new Label(NeoText.get("lute.replacementCardSetScope"));
    private final Label summary=new Label(NeoText.get("lute.tradingDisabled"));
    private boolean shared;
    void setShared(boolean value){
        shared=value;
        aiControls.setVisible(true);aiControls.setManaged(true);
        scopeTitle.setText(value?NeoText.get("lute.replacementSharedReserveSpentCardsAreReturned"):NeoText.get("lute.replacementCardSetScope"));
        scopeTitle.setWrapText(true);scope.setVisible(!value);scope.setManaged(!value);visibilityBox.setVisible(value);visibilityBox.setManaged(value);
        updateSummary();
    }

    LuteTradeOptions() {
        super(8);
        enabled.setId("lute-trade-enabled");
        aiTrading.setId("lute-rival-trading");aiHint.setWrapText(true);aiHint.getStyleClass().add("caption");
        random.setId("lute-trade-random-cost"); color.setId("lute-trade-color-cost"); limit.setId("lute-trade-limit");
        limitPeriod.setId("lute-trade-limit-period");limitPeriod.getItems().setAll(LuteTradeConfig.LimitPeriod.values());limitPeriod.setValue(LuteTradeConfig.LimitPeriod.TOURNAMENT);
        upgrade.setId("lute-trade-upgrade-cost");downgrade.setId("lute-trade-downgrade-cost");
        visibility.setId("lute-reserve-visibility");visibility.getItems().setAll(LuteTradeConfig.ReserveVisibility.values());visibility.setValue(LuteTradeConfig.ReserveVisibility.HIDDEN);
        for(var field:java.util.List.of(random,color,limit,upgrade,downgrade)) { field.setEditable(true); field.setPrefWidth(110); }
        scope.getItems().setAll(NeoText.get("lute.ownStartingSet"),NeoText.get("lute.selectedTournamentSets"),NeoText.get("lute.allEligibleSets"));
        scope.getSelectionModel().selectFirst();
        setId("lute-trade-options");getStyleClass().add("lute-reward-card");
        setMinWidth(0);setMaxWidth(Double.MAX_VALUE);setMaxHeight(Double.MAX_VALUE);
        enabled.getStyleClass().add("lute-reward-heading");
        var grid=new GridPane();grid.setHgap(UiScale.px(10));grid.setVgap(UiScale.px(8));
        for(int i=0;i<2;i++){var col=new ColumnConstraints();col.setPercentWidth(50);col.setMinWidth(0);col.setHgrow(Priority.ALWAYS);grid.getColumnConstraints().add(col);}
        grid.add(field(NeoText.get("lute.sameRarityRandom"),random),0,0);
        grid.add(field(NeoText.get("lute.sameRarityColors"),color),1,0);
        grid.add(field(NeoText.get("lute.upgradeCost"),upgrade),0,1);
        var ratio=new HBox(UiScale.px(6),new Label("1 :"),downgrade);
        ratio.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(downgrade,Priority.ALWAYS);downgrade.setMinWidth(0);downgrade.setMaxWidth(Double.MAX_VALUE);
        grid.add(new VBox(4,new Label(NeoText.get("lute.downgradeExchange")),ratio),1,1);
        var limitLabel=new Label(NeoText.get("lute.perPlayerLimit"));limitLabel.setWrapText(true);
        var limitHint=new Label(NeoText.get("lute.0Unlimited"));limitHint.getStyleClass().add("caption");
        var limitRow=new FlowPane(UiScale.px(8),UiScale.px(4),limit,limitPeriod,limitHint);
        limitPeriod.setTooltip(new Tooltip(NeoText.get("lute.perRoundResetsWhenTheRoundSettles")));
        limitRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        var hint=new Label(NeoText.get("lute.upgradeCardsOfferedForOneReplacementDowngrade"));hint.getStyleClass().add("caption");hint.setWrapText(true);
        var limitArea=new VBox(4,limitLabel,limitRow);
        scope.setMaxWidth(Double.MAX_VALUE);scopeTitle.getStyleClass().add("caption");
        var controls=new VBox(8,grid,hint,new Separator(),limitArea,scopeTitle,scope,aiControls);
        controls.disableProperty().bind(enabled.selectedProperty().not());
        var note=new Label(NeoText.get("lute.tradesAreAvailableBeforeAndBetweenMatches"));
        note.setWrapText(true); note.getStyleClass().add("caption");
        summary.setId("lute-trade-summary");summary.getStyleClass().add("lute-reward-summary");summary.setWrapText(true);summary.setMaxWidth(Double.MAX_VALUE);
        var spacer=new Region();VBox.setVgrow(spacer,Priority.ALWAYS);
        getChildren().addAll(enabled,controls,note,spacer,summary);
        enabled.selectedProperty().addListener((o,a,b)->updateSummary());
        aiTrading.selectedProperty().addListener((o,a,b)->updateSummary());
        limitPeriod.valueProperty().addListener((o,a,b)->updateSummary());
        for(var spinner:java.util.List.of(random,color,limit,upgrade,downgrade))spinner.getEditor().textProperty().addListener((o,a,b)->updateSummary());
        var choices=new FlowPane(UiScale.px(12),UiScale.px(5));
        for(var style:LuteTradeStyle.values()){
            var box=new CheckBox(style.label());
            styles.put(style,box);
            box.setId("lute-trade-style-"+style.name().toLowerCase(java.util.Locale.ROOT));
            box.setTooltip(new Tooltip(style.hint()));
            box.setSelected(style==LuteTradeStyle.STRATEGIST);
            box.selectedProperty().addListener((o,a,b)->{
                if(!b&&selectedStyles()==0)box.setSelected(true);
                updateSummary();
            });
            choices.getChildren().add(box);
        }
        var title=new Label(NeoText.get("lute.aiTradingPersonalities"));
        title.getStyleClass().add("lute-reward-heading");
        var panel=new VBox(5,title,choices,aiHint);
        panel.visibleProperty().bind(aiTrading.selectedProperty());
        panel.managedProperty().bind(panel.visibleProperty());
        aiControls.getChildren().setAll(aiTrading,panel);
        setShared(false);
    }
    private static VBox field(String name,Spinner<Integer> input){
        var label=new Label(name);label.setWrapText(true);
        input.setMinWidth(0);input.setMaxWidth(Double.MAX_VALUE);
        return new VBox(4,label,input);
    }
    private void updateSummary(){
        summary.setStyle("");
        if(!enabled.isSelected()){summary.setText(NeoText.get("lute.tradingDisabled"));return;}
        try{
            var config=settings();
            summary.setText(config.limitText()
                    +(config.aiTrading()?NeoText.get("lute.aiTradesEnabled"):NeoText.get("lute.aiTradesOff")));
        }catch(RuntimeException ex){summary.setText(NeoText.get("lute.checkTradeCostsAndLimits"));summary.setStyle("-fx-text-fill: #f3a3a3;");}
    }
    VBox reserveVisibilityControl(){return visibilityBox;}
    void apply(LuteTradeConfig config) {
        for(boolean select:new boolean[]{true,false})for(var e:styles.entrySet())
            if(((config.styleMask()&e.getKey().bit)!=0)==select)e.getValue().setSelected(select);
        enabled.setSelected(config.enabled());aiTrading.setSelected(config.aiTrading());
        upgrade.getValueFactory().setValue(config.upgradeCost());upgrade.getEditor().setText(Integer.toString(config.upgradeCost()));
        downgrade.getValueFactory().setValue(config.downgradeCost());downgrade.getEditor().setText(Integer.toString(config.downgradeCost()));
        visibility.setValue(config.visibility());
        random.getValueFactory().setValue(config.randomCost());random.getEditor().setText(Integer.toString(config.randomCost()));
        color.getValueFactory().setValue(config.colorCost());color.getEditor().setText(Integer.toString(config.colorCost()));
        limit.getValueFactory().setValue(config.limit());limit.getEditor().setText(Integer.toString(config.limit()));
        limitPeriod.setValue(config.limitPeriod());
        scope.getSelectionModel().select(config.scope().ordinal());
        updateSummary();
    }
    LuteTradeConfig settings() {
        return new LuteTradeConfig(enabled.isSelected(),number(random),number(color),number(limit),
                shared?LuteRewardConfig.Scope.TOURNAMENT_SETS:LuteRewardConfig.Scope.values()[scope.getSelectionModel().getSelectedIndex()],true,
                number(upgrade),number(downgrade),shared?visibility.getValue():LuteTradeConfig.ReserveVisibility.HIDDEN,enabled.isSelected()&&aiTrading.isSelected(),limitPeriod.getValue(),selectedStyles());
    }
    private static int number(Spinner<Integer> spinner) {
        try { return Integer.parseInt(spinner.getEditor().getText().trim()); }
        catch(NumberFormatException ex) { throw new IllegalArgumentException(NeoText.get("lute.enterWholeNumberTradeSettings")); }
    }
}
