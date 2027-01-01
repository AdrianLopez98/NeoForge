package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.EnumMap;
import java.util.*;
import java.util.Map;
import static forge.neo.lute.LutePools.Rarity;

/** Compact, native setup controls. Rewards are disabled unless opted in. */
final class LuteRewardOptions extends VBox {
    private final CheckBox packs = new CheckBox(NeoText.get("lute.lossReinforcements"));
    private final CheckBox aiPacks = new CheckBox(NeoText.get("lute.aiReceivesRewards"));
    private final ComboBox<Integer> everyLoss = new ComboBox<>(), maxRecoveries = new ComboBox<>();
    private final ComboBox<String> scope = new ComboBox<>();
    private final ComboBox<String> recoveryType=new ComboBox<>();
    private final CheckBox specificSets=new CheckBox(NeoText.get("lute.onlySelectedExpansions"));
    private final VBox setRows=new VBox(UiScale.px(3));
    private final ScrollPane setScroll=new ScrollPane(setRows);
    private final Label setSummary=new Label();
    private final VBox setPicker=new VBox(UiScale.px(4),setScroll,setSummary);
    private final CheckBox careerLimit=new CheckBox(NeoText.get("lute.maximumAppliesToEntireCareer"));
    private final ComboBox<String> boosterSet=new ComboBox<>();
    private final VBox boosterRows=new VBox(5);
    private final Button addBooster=new Button(NeoText.get("lute.addPack"));
    private final Map<String,Integer> boosterMix=new LinkedHashMap<>();
    private final Set<String> selectedSets=new LinkedHashSet<>();
    private final VBox rarityArea=new VBox(6),boosterArea=new VBox(6);
    private final Label boosterHint=new Label();
    private List<String> availableSets=List.of();
    private Runnable reserveCallback=()->{};
    void setAvailableSets(List<String> codes){
        if(availableSets.equals(codes))return;
        availableSets=List.copyOf(codes);
        selectedSets.retainAll(codes);boosterMix.keySet().retainAll(codes);
        redrawSourceRows();
        var previous=boosterSet.getValue();
        boosterSet.getItems().setAll(codes.stream().filter(code->LuteSealedPool.available(forge.model.FModel.getMagicDb().getEditions().get(code))).toList());
        boosterSet.setValue(boosterSet.getItems().contains(previous)?previous:boosterSet.getItems().isEmpty()?null:boosterSet.getItems().get(0));
        redrawBoosters();updateSummaries();
    }
    private void redrawSourceRows(){
        setRows.getChildren().clear();
        for(String code:availableSets){
            var edition=forge.model.FModel.getMagicDb().getEditions().get(code);
            String full=edition==null?code:edition.getName()+" ("+code+")";
            var name=new Label(full);name.setMinWidth(0);name.setMaxWidth(Double.MAX_VALUE);name.setTooltip(new Tooltip(full));HBox.setHgrow(name,Priority.ALWAYS);
            var toggle=new ToggleButton();toggle.setId("lute-reinforcement-set-"+code);
            toggle.getStyleClass().add("lute-reinforcement-set-toggle");
            toggle.setAccessibleText(NeoText.get("lute.include")+code+NeoText.get("lute.inReinforcementSources"));
            toggle.setMinWidth(UiScale.px(95));toggle.setPrefWidth(UiScale.px(95));
            toggle.setSelected(selectedSets.contains(code));toggle.setText(toggle.isSelected()?NeoText.get("lute.included"):NeoText.get("lute.excluded"));
            toggle.selectedProperty().addListener((o,a,b)->{
                if(b)selectedSets.add(code);else selectedSets.remove(code);
                toggle.setText(b?NeoText.get("lute.included"):NeoText.get("lute.excluded"));updateSetLabel();if(!updating)reserveCallback.run();
            });
            var row=new HBox(UiScale.px(8),name,toggle);row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            setRows.getChildren().add(row);
        }
        double height=UiScale.px(Math.min(180,Math.max(40,availableSets.size()*40+8)));
        setScroll.setPrefHeight(height);setScroll.setMaxHeight(height);updateSetLabel();
    }
    private void updateSetLabel(){
        setSummary.setText(selectedSets.size()+" / "+availableSets.size()+NeoText.get("lute.expansionsIncluded"));
    }
    private void redrawBoosters(){
        boosterRows.getChildren().clear();
        for(var entry:boosterMix.entrySet()){
            String code=entry.getKey();int n=entry.getValue();
            var name=new Label(code);name.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(name,Priority.ALWAYS);
            var less=new Button("−");var more=new Button("+");var qty=new Label(Integer.toString(n));
            less.setOnAction(e->adjustBooster(code,-1));more.setOnAction(e->adjustBooster(code,1));
            more.setDisable(boosterMix.values().stream().mapToInt(Integer::intValue).sum()>=24);
            var row=new HBox(8,name,less,qty,more);row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);row.getStyleClass().add("lute-expansion-cell");boosterRows.getChildren().add(row);
        }
        addBooster.setDisable(boosterSet.getValue()==null||boosterMix.values().stream().mapToInt(Integer::intValue).sum()>=24);
        boosterHint.setText(shared?NeoText.get("lute.stockCollatedBoostersUseTheDraftTemplate"):NeoText.get("lute.eachGrantOpensTheConfiguredDraftBooster"));
    }
    private void adjustBooster(String code,int delta){
        if(code==null||delta>0&&boosterMix.values().stream().mapToInt(Integer::intValue).sum()>=24)return;
        int count=boosterMix.getOrDefault(code,0)+delta;if(count<=0)boosterMix.remove(code);else boosterMix.put(code,count);
        redrawBoosters();updateSummaries();if(!updating)reserveCallback.run();
    }
    private void updateRecoveryType(){
        boolean booster=recoveryType.getSelectionModel().getSelectedIndex()==1;
        rarityArea.setVisible(!booster);rarityArea.setManaged(!booster);boosterArea.setVisible(booster);boosterArea.setManaged(booster);
        scopeTitle.setVisible(!booster&&!specificSets.isSelected());scopeTitle.setManaged(scopeTitle.isVisible());
        scope.setVisible(!booster&&!shared&&!specificSets.isSelected());scope.setManaged(scope.isVisible());
        setPicker.setVisible(specificSets.isSelected());setPicker.setManaged(setPicker.isVisible());
        redrawBoosters();
    }
    private final CheckBox loot = new CheckBox(NeoText.get("lute.victoryLoot2"));
    private final CheckBox aiLoot = new CheckBox(NeoText.get("lute.aiLoot"));
    private final Spinner<Integer> everyWin = new Spinner<>(1,32,1);
    private final ComboBox<LuteRewardConfig.AnteSelection> anteSelection=new ComboBox<>();
    private final ComboBox<LuteRewardConfig.AnteRollMode> anteRollMode=new ComboBox<>();
    private final VBox anteSelectionArea=new VBox(4,new Label(NeoText.get("lute.anteDifficulty")),anteSelection);
    private final FlowPane rollRow=new FlowPane(7,5);
    private final VBox drawArea=new VBox(4);
    private final Label packSummary=new Label(),lootSummary=new Label(),rollExplanation=new Label(),packBudget=new Label(),rollPreview=new Label();
    private final VBox anteRules=new VBox(6);
    private boolean summariesReady;
    private final GridPane cards=new GridPane();
    private final VBox packCard,lootCard;
    private LuteTradeOptions tradeCard;
    private final CheckBox escalatingAnte=new CheckBox(NeoText.get("lute.escalatingAnte"));
    private final Spinner<Integer> escalationInterval=new Spinner<>(1,LuteTournament.MAX_BATTLE_ROUNDS,LuteRewardConfig.DEFAULT_ANTE_ESCALATION_INTERVAL);
    private final HBox escalationRow=new HBox(8,escalatingAnte,new Label(NeoText.get("lute.1Every")),escalationInterval,new Label(NeoText.get("lute.rounds2")));
    private final ComboBox<String> draw = new ComboBox<>(), source = new ComboBox<>();
    private final Map<Rarity,Spinner<Integer>> pack = new EnumMap<>(Rarity.class), chance = new EnumMap<>(Rarity.class), reward = new EnumMap<>(Rarity.class);
    private final VBox packArea = new VBox(8), lootArea = new VBox(8);
    private final Label note = new Label();
    private LuteTournament.Settings current;
    private LuteSeries.Mode mode=LuteSeries.Mode.STANDALONE;
    private boolean updating,shared;
    private final Label scopeTitle=new Label(NeoText.get("lute.reinforcementSetScope")),sourceTitle=new Label(NeoText.get("lute.victoryLootSource"));
    private final Label anteNote=new Label(NeoText.get("lute.anteTransfersActualCardsOrdinaryEventsProtect"));
    private List<LuteRewardConfig.LootSource> choices(){
        var list=new java.util.ArrayList<>(List.of(LuteRewardConfig.LootSource.values()));
        if(LuteBattleRoyal.enabled(current))list.removeIf(v->v.anteSource()==null);
        else if(shared)list.remove(LuteRewardConfig.LootSource.MAIN_DECK);
        return list;
    }
    private LuteRewardConfig.LootSource sourceValue(){
        int i=source.getSelectionModel().getSelectedIndex();
        var choices=choices();
        return i>=0&&i<choices.size()?choices.get(i):LuteBattleRoyal.enabled(current)?LuteRewardConfig.LootSource.ANTE_DECK_FIRST:shared?LuteRewardConfig.LootSource.ENTIRE_POOL:LuteRewardConfig.LootSource.MAIN_DECK;
    }
    private void updateSources(LuteRewardConfig.LootSource selected){
        var options=choices();
        source.getItems().setAll(options.stream().map(v->switch(v){
            case MAIN_DECK -> NeoText.get("lute.copyFromOpponentMainDeck");
            case ENTIRE_POOL -> shared?NeoText.get("lute.drawFromSharedReserve"):NeoText.get("lute.copyFromOpponentEntirePool");
            case ANTE_COLLECTION_FIRST -> NeoText.get("lute.anteCollectionFirst");
            case ANTE_DECK_FIRST -> NeoText.get("lute.anteDeckFirst");
            case ANTE_RANDOM -> NeoText.get("lute.anteNoZonePriority");
            case ANTE_DECK_ONLY -> NeoText.get("lute.anteDeckOnly");
        }).toList());
        source.getSelectionModel().select(Math.max(0,options.indexOf(selected)));
        updateAnte();
    }
    private void updateAnte(){
        boolean ante=sourceValue().anteSource()!=null;
        if(ante)draw.getSelectionModel().select(0);
        draw.setDisable(ante);show(drawArea,!ante);
        show(anteSelectionArea,ante);show(rollRow,ante);show(anteRules,ante);show(rollPreview,ante);
        updateSummaries();
    }
    boolean reinforcementEnabled(){return packs.isSelected();}
    void reserveChanged(Runnable callback){
        reserveCallback=callback;
        packs.selectedProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        aiPacks.selectedProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        everyLoss.valueProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        maxRecoveries.valueProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        for(var values:List.of(pack,chance,reward))for(var spinner:values.values())spinner.getEditor().textProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        everyWin.getEditor().textProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        escalatingAnte.selectedProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        escalationInterval.getEditor().textProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        loot.selectedProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        aiLoot.selectedProperty().addListener((o,a,b)->{if(!updating)callback.run();});
        source.valueProperty().addListener((o,a,b)->{if(!updating)callback.run();});
    }
    void setShared(boolean value){
        if(shared==value)return;
        var selected=sourceValue();
        shared=value;
        scopeTitle.setText(value?NeoText.get("lute.reinforcementSourceSharedReserve"):NeoText.get("lute.reinforcementSetScope"));
        sourceTitle.setText(NeoText.get("lute.victoryLootSource"));
        updateRecoveryType();
        updateSources(selected);
    }

    LuteRewardOptions() {
        super(8);
        packs.setId("lute-reinforcement-enabled"); loot.setId("lute-loot-enabled");
        everyLoss.setId("lute-recovery-every"); maxRecoveries.setId("lute-recovery-max");
        draw.setId("lute-draw-reward");
        aiPacks.setSelected(true);aiPacks.setId("lute-ai-reinforcements");aiLoot.setId("lute-ai-loot");
        scope.getItems().setAll(NeoText.get("lute.ownStartingSet"),NeoText.get("lute.selectedTournamentSets"),NeoText.get("lute.allEligibleSets")); scope.setValue(NeoText.get("lute.ownStartingSet"));
        draw.getItems().setAll(NeoText.get("lute.noReward"),NeoText.get("lute.50Chance"),NeoText.get("lute.normalWinReward")); draw.setValue(NeoText.get("lute.noReward"));
        source.setId("lute-loot-source");
        anteNote.getStyleClass().add("caption");anteNote.setWrapText(true);
        updateSources(LuteRewardConfig.LootSource.MAIN_DECK);
        source.valueProperty().addListener((o,a,b)->updateAnte());
        everyLoss.setPrefWidth(UiScale.px(92));maxRecoveries.setPrefWidth(UiScale.px(140));
        var recoveryRow=new FlowPane(UiScale.px(10),UiScale.px(6),field(NeoText.get("lute.everyXLosses"),everyLoss),field(NeoText.get("lute.maximumGrants"),maxRecoveries),field(NeoText.get("lute.rewardType"),recoveryType),aiPacks);
        recoveryRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        recoveryType.getItems().setAll(NeoText.get("lute.rarityQuantities"),NeoText.get("lute.boosterPacks"));recoveryType.getSelectionModel().select(0);recoveryType.setId("lute-reinforcement-type");
        specificSets.setId("lute-reinforcement-specific-sets");setPicker.setId("lute-reinforcement-set-picker");
        setRows.setId("lute-reinforcement-set-rows");setSummary.setId("lute-reinforcement-set-summary");
        setScroll.setFitToWidth(true);setScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        setScroll.getStyleClass().add("dialog-scroll");setScroll.setMinHeight(0);
        setPicker.setMaxWidth(Double.MAX_VALUE);setPicker.setMinWidth(0);setSummary.getStyleClass().add("caption");
        careerLimit.setId("lute-reinforcement-career-limit");
        boosterSet.setId("lute-reinforcement-booster-edition");addBooster.setId("lute-reinforcement-booster-add");boosterHint.setWrapText(true);boosterHint.getStyleClass().add("caption");
        var sourceChoices=new VBox(UiScale.px(5),heading(NeoText.get("lute.rewardExpansions")),specificSets,setPicker,scopeTitle,scope);
        sourceChoices.setMinWidth(0);sourceChoices.setMaxWidth(Double.MAX_VALUE);
        packBudget.setId("lute-recovery-budget");packBudget.getStyleClass().add("caption");
        packBudget.setWrapText(true);packBudget.setMaxWidth(UiScale.px(190));
        var packQuantities=new VBox(UiScale.px(10),table(false),packBudget);
        var rarityAndSources=responsiveSplit(packQuantities,sourceChoices,405);
        rarityAndSources.setId("lute-recovery-quantities-and-sources");
        rarityArea.getChildren().addAll(rarityAndSources);
        boosterArea.getChildren().addAll(new HBox(8,boosterSet,addBooster),boosterRows,boosterHint);
        packArea.getChildren().addAll(recoveryRow,careerLimit,new Separator(),rarityArea,boosterArea);
        recoveryType.valueProperty().addListener((o,a,b)->{updateRecoveryType();if(!updating)reserveCallback.run();});
        specificSets.selectedProperty().addListener((o,a,b)->{updateRecoveryType();if(!updating)reserveCallback.run();});
        careerLimit.selectedProperty().addListener((o,a,b)->{if(!updating){adjustMax(false);reserveCallback.run();}});
        boosterSet.valueProperty().addListener((o,a,b)->redrawBoosters());
        addBooster.setOnAction(e->adjustBooster(boosterSet.getValue(),1));
        updateRecoveryType();
        anteRollMode.setId("lute-ante-roll-mode");anteRollMode.getItems().setAll(LuteRewardConfig.AnteRollMode.values());anteRollMode.setValue(LuteRewardConfig.AnteRollMode.CLASSIC);
        // Keep the typed value control as the same backing property for preset compatibility.
        show(anteRollMode,false);
        var modes=new ToggleGroup();rollRow.getChildren().add(new Label(NeoText.get("lute.anteRollMethod")));
        Map<LuteRewardConfig.AnteRollMode,ToggleButton> modeButtons=new EnumMap<>(LuteRewardConfig.AnteRollMode.class);
        for(var type:LuteRewardConfig.AnteRollMode.values()){
            var button=new ToggleButton(switch(type){case CLASSIC->NeoText.get("lute.classic");case INDEPENDENT->NeoText.get("lute.independent");case RARITY_CHOICE->NeoText.get("lute.rarityChoice");});
            button.setId("lute-ante-mode-"+type.name().toLowerCase(java.util.Locale.ROOT));button.setToggleGroup(modes);button.getStyleClass().add("lute-ante-mode-button");
            button.setTooltip(new Tooltip(type.toString()));button.setSelected(type==anteRollMode.getValue());
            button.setOnAction(e->{button.setSelected(true);anteRollMode.setValue(type);});
            modeButtons.put(type,button);rollRow.getChildren().add(button);
        }
        rollRow.getChildren().add(anteRollMode);rollRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        anteRollMode.valueProperty().addListener((o,a,b)->{if(b!=null)modeButtons.get(b).setSelected(true);updateSummaries();if(!updating)reserveCallback.run();});
        anteRollMode.setTooltip(new Tooltip(NeoText.get("lute.independentRollsEachEnabledRaritySeparatelyRarity")));
        anteSelection.setId("lute-ante-selection");anteSelection.getItems().setAll(LuteRewardConfig.AnteSelection.values());anteSelection.setValue(LuteRewardConfig.AnteSelection.STANDARD);anteSelection.setPrefWidth(UiScale.px(220));
        escalatingAnte.setId("lute-escalating-ante");escalationInterval.setId("lute-ante-escalation-interval");
        escalationInterval.setEditable(true);escalationInterval.setPrefWidth(86);
        escalationInterval.disableProperty().bind(escalatingAnte.selectedProperty().not());
        escalationRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        escalationRow.setVisible(false);escalationRow.setManaged(false);
        escalatingAnte.setTooltip(new Tooltip(NeoText.get("lute.everyMilestoneAddsOneCardToEach")));
        everyWin.setPrefWidth(UiScale.px(95));source.setPrefWidth(UiScale.px(225));draw.setPrefWidth(UiScale.px(170));
        drawArea.getChildren().addAll(new Label(NeoText.get("lute.drawPrize")),draw);
        var lootControls=new FlowPane(UiScale.px(10),UiScale.px(6),field(NeoText.get("lute.everyXWins"),everyWin),field(sourceTitle,source),anteSelectionArea,drawArea,aiLoot);
        lootControls.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        rollExplanation.setWrapText(true);rollExplanation.getStyleClass().add("caption");
        for(var label:List.of(anteNote,rollExplanation,rollPreview)){label.setMinWidth(0);label.setMaxWidth(Double.MAX_VALUE);}
        rollPreview.setId("lute-roll-preview");rollPreview.setWrapText(true);
        rollPreview.setStyle("-fx-background-color: #111923; -fx-background-radius: 5; -fx-padding: 8 10; -fx-text-fill: #9ad0e8;");
        anteRules.setMinWidth(0);anteRules.setMaxWidth(Double.MAX_VALUE);
        anteRules.getChildren().addAll(rollExplanation,anteNote,escalationRow);
        var lootTable=table(true);
        var lootAndRules=responsiveSplit(lootTable,anteRules,525);
        lootAndRules.setId("lute-loot-quantities-and-preview");
        lootArea.getChildren().addAll(lootControls,rollRow,new Separator(),lootAndRules,rollPreview);
        note.getStyleClass().add("caption"); note.setWrapText(true);
        packArea.disableProperty().bind(packs.selectedProperty().not());
        lootArea.disableProperty().bind(loot.selectedProperty().not());
        packs.getStyleClass().add("lute-reward-heading");loot.getStyleClass().add("lute-reward-heading");
        // Each card keeps its summary visible and anchored to its bottom.
        var packSpacer=new Region();var lootSpacer=new Region();
        VBox.setVgrow(packSpacer,Priority.ALWAYS);VBox.setVgrow(lootSpacer,Priority.ALWAYS);
        packCard=new VBox(8,packs,packArea,packSpacer,packSummary);
        lootCard=new VBox(8,loot,lootArea,lootSpacer,lootSummary);
        packCard.setId("lute-reinforcement-card");lootCard.setId("lute-victory-card");
        for(var card:List.of(packCard,lootCard)){card.getStyleClass().add("lute-reward-card");card.setMinWidth(0);card.setMaxWidth(Double.MAX_VALUE);card.setMaxHeight(Double.MAX_VALUE);}
        for(var summary:List.of(packSummary,lootSummary)){summary.getStyleClass().add("lute-reward-summary");summary.setWrapText(true);summary.setMaxWidth(Double.MAX_VALUE);}
        packSummary.setId("lute-reinforcement-summary");lootSummary.setId("lute-loot-summary");
        cards.setId("lute-reward-cards");cards.setHgap(UiScale.px(10));cards.setVgap(UiScale.px(10));
        arrangeCards(UiScale.px(1600));widthProperty().addListener((o,a,b)->arrangeCards(b.doubleValue()));
        var singletonNote=new Label(NeoText.get("lute.singletonRestrictionsAlwaysApplyToRewardsAcross"));
        singletonNote.setWrapText(true); singletonNote.getStyleClass().add("caption");
        getChildren().addAll(cards,singletonNote,note);
        summariesReady=true;
        for(var values:List.of(pack,chance,reward))for(var spinner:values.values())spinner.getEditor().textProperty().addListener((o,a,b)->updateSummaries());
        for(var control:List.of(packs,loot,careerLimit,escalatingAnte))control.selectedProperty().addListener((o,a,b)->{updateSummaries();});
        for(var control:List.of(everyLoss,maxRecoveries,recoveryType,anteSelection))control.valueProperty().addListener((o,a,b)->updateSummaries());
        updateAnte();
        everyWin.setEditable(true);
        everyWin.setId("lute-victory-every");
        everyWin.setTooltip(new Tooltip(NeoText.get("lute.1EveryCompletedMatchWin2Every")));
        everyLoss.setTooltip(new Tooltip(NeoText.get("lute.1EveryCompletedMatchLoss2Every")));
        everyLoss.valueProperty().addListener((o,a,b) -> { if (!updating) adjustMax(false); });
    }

    void includeTrade(LuteTradeOptions trade){
        if(tradeCard!=null)throw new IllegalStateException(NeoText.get("lute.tradeCardAlreadyAttached"));
        tradeCard=java.util.Objects.requireNonNull(trade);
        cards.setUserData(null);
        arrangeCards(getWidth()>0?getWidth():UiScale.px(1600));
    }
    private void arrangeCards(double width){
        int n=tradeCard!=null&&width>=UiScale.px(1450)?3:width>=UiScale.px(980)?2:1;
        if(java.util.Objects.equals(cards.getUserData(),n))return;
        cards.setUserData(n);cards.getChildren().clear();cards.getColumnConstraints().clear();
        double[] weights=n==3?new double[]{32,40,28}:n==2?new double[]{44,56}:new double[]{100};
        for(double weight:weights){var col=new ColumnConstraints();col.setPercentWidth(weight);col.setHgrow(Priority.ALWAYS);col.setMinWidth(0);cards.getColumnConstraints().add(col);}
        cards.add(packCard,0,0);cards.add(lootCard,n>=2?1:0,n>=2?0:1);
        if(tradeCard!=null){
            if(n==3)cards.add(tradeCard,2,0);
            else if(n==2)cards.add(tradeCard,0,1,2,1);
            else cards.add(tradeCard,0,2);
        }
    }

    // Content-sized controls on the left, full remaining width for the
    // readable expansion list or live roll preview. Stack instead of clipping.
    private static GridPane responsiveSplit(Region left,Region right,double breakpoint){
        var grid=new GridPane();grid.setHgap(UiScale.px(18));grid.setVgap(UiScale.px(8));grid.setMinWidth(0);grid.setMaxWidth(Double.MAX_VALUE);
        grid.getChildren().addAll(left,right);
        GridPane.setValignment(left,javafx.geometry.VPos.TOP);
        GridPane.setValignment(right,javafx.geometry.VPos.TOP);
        java.util.function.DoubleConsumer arrange=width->{
            boolean wide=width>=UiScale.px(breakpoint);
            if(java.util.Objects.equals(grid.getUserData(),wide))return;
            grid.setUserData(wide);grid.getColumnConstraints().clear();
            var first=new ColumnConstraints();first.setHgrow(wide?Priority.NEVER:Priority.ALWAYS);
            // JavaFX can shrink computed columns below the editor text width
            // when the second column has a very large preferred width. Explicitly
            // reserve the input table's full preferred width at desktop sizes.
            if(wide){first.setMinWidth(Region.USE_PREF_SIZE);first.setMaxWidth(Region.USE_PREF_SIZE);}
            grid.getColumnConstraints().add(first);
            if(wide){var second=new ColumnConstraints();second.setMinWidth(0);second.setHgrow(Priority.ALWAYS);grid.getColumnConstraints().add(second);}
            GridPane.setColumnIndex(left,0);GridPane.setRowIndex(left,0);
            GridPane.setColumnIndex(right,wide?1:0);GridPane.setRowIndex(right,wide?0:1);
        };
        grid.widthProperty().addListener((o,a,b)->arrange.accept(b.doubleValue()));
        arrange.accept(UiScale.px(breakpoint+100));
        return grid;
    }
    private static String pct(double fraction){
        return String.format(java.util.Locale.ROOT,"%.1f%%",fraction*100);
    }
    // Theoretical rolls only, conditional on a reward being triggered.
    // Transfers may pay less because of actual eligible cards.
    private static String rollPreview(Map<Rarity,Integer> odds,Map<Rarity,Integer> amounts,LuteRewardConfig.AnteRollMode method){
        if(method==LuteRewardConfig.AnteRollMode.CLASSIC){
            int sum=odds.values().stream().mapToInt(Integer::intValue).sum();
            if(sum>100)return NeoText.get("lute.rollPreviewNcombinedChanceMustNotExceed");
            return NeoText.get("lute.rollPreviewBeforeAvailabilityNnoRarityRolled")+pct((100-sum)/100.0);
        }
        if(amounts.get(Rarity.COMMON)==0)return NeoText.get("lute.rollPreviewNsetAPositiveCommonQuantity");
        double none=1,one=0,expected=0;
        var ceilings=new EnumMap<Rarity,Double>(Rarity.class);
        for(var r:Rarity.values()){
            double probability=amounts.get(r)>0?odds.get(r)/100.0:0;
            ceilings.put(r,r==Rarity.COMMON?none:none*probability);
            one=one*(1-probability)+none*probability;
            none*=1-probability;
            expected+=probability*amounts.get(r);
        }
        if(method==LuteRewardConfig.AnteRollMode.RARITY_CHOICE){
            return NeoText.get("lute.highestEligibleRolledTierBeforeAvailabilityNmythic")+pct(ceilings.get(Rarity.MYTHIC))+NeoText.get("lute.rare2")+pct(ceilings.get(Rarity.RARE))+
                    NeoText.get("lute.nuncommon")+pct(ceilings.get(Rarity.UNCOMMON))+NeoText.get("lute.common2")+pct(ceilings.get(Rarity.COMMON))+NeoText.get("lute.inclFallback");
        }
        expected+=none*amounts.get(Rarity.COMMON);
        return NeoText.get("lute.rollPreviewBeforeAvailabilityN2RarityHits")+pct(Math.max(0,1-none-one))+NeoText.get("lute.noHitCommonFallback")+pct(none)+
                NeoText.get("lute.naverageCardsPerReward")+String.format(java.util.Locale.ROOT,"%.1f",expected);
    }

    private static void show(javafx.scene.Node n,boolean visible){n.setManaged(visible);n.setVisible(visible);}
    private static Label heading(String title){var l=new Label(title);l.setStyle("-fx-font-weight: bold;");return l;}
    private static VBox field(String title,javafx.scene.Node control){return field(new Label(title),control);}
    private static VBox field(Label title,javafx.scene.Node control){return new VBox(4,title,control);}
    private void updateSummaries(){
        if(!summariesReady)return;
        try{
            int grants=maxRecoveries.getValue()==null?0:maxRecoveries.getValue();
            boolean booster=recoveryType.getSelectionModel().getSelectedIndex()==1;
            int per=booster?boosterMix.values().stream().mapToInt(Integer::intValue).sum():numbers(pack).values().stream().mapToInt(Integer::intValue).sum();
            packSummary.setText(!packs.isSelected()?NeoText.get("lute.reinforcementsDisabled"):(booster?per+NeoText.get("lute.booster2")+(per==1?"":"s"): NeoText.get("lute.upTo")+per+NeoText.get("lute.cards2"))+NeoText.get("lute.perGrant")+grants+NeoText.get("lute.max")+(careerLimit.isSelected()&&mode.ongoing()?NeoText.get("lute.perCareer"):NeoText.get("lute.perTournament2")));
            packBudget.setText(!packs.isSelected()||booster?"":NeoText.get("lute.maximumRecoveryBudgetN")+(per*grants)+NeoText.get("lute.cards5")+(careerLimit.isSelected()&&mode.ongoing()?NeoText.get("lute.perCareer2"):NeoText.get("lute.perTournament3"))+NeoText.get("lute.nsubjectToStock"));
            show(packBudget,packs.isSelected()&&!booster);
        }catch(RuntimeException ex){packSummary.setText(NeoText.get("lute.enterValidReinforcementQuantities"));packBudget.setText("");}
        try{
            var odds=numbers(chance);var amounts=numbers(reward);var method=anteRollMode.getValue();
            boolean ante=sourceValue().anteSource()!=null;
            int totalOdds=odds.values().stream().mapToInt(Integer::intValue).sum();
            int highest=0,max=0;
            for(var r:Rarity.values())if(odds.get(r)>0&&amounts.get(r)>0){highest=Math.max(highest,amounts.get(r));max+=amounts.get(r);}
            if(!ante||method==LuteRewardConfig.AnteRollMode.CLASSIC){max=highest;rollExplanation.setText(NeoText.get("lute.oneWeightedRarityRollAMissGrants"));}
            else if(method==LuteRewardConfig.AnteRollMode.INDEPENDENT){max=Math.max(max,amounts.get(Rarity.COMMON));rollExplanation.setText(NeoText.get("lute.rollEveryRarityIndependentlyAllPayableHits"));}
            else {max=amounts.get(Rarity.COMMON);boolean ceiling=false;for(var r:Rarity.values()){if(odds.get(r)>0&&amounts.get(r)>0)ceiling=true;if(ceiling)max=Math.max(max,amounts.get(r));}
                rollExplanation.setText(NeoText.get("lute.winnerChoosesOneRarityAtOrBelow"));}
            if(ante){String chooser=switch(anteSelection.getValue()){case STANDARD->NeoText.get("lute.loserChoosesTheCards");case HARDCORE->NeoText.get("lute.cardsAreRandom");case BRUTAL->NeoText.get("lute.winnerChoosesTheCards");};
                rollExplanation.setText(rollExplanation.getText()+" "+chooser);}
            var classic=!ante||method==LuteRewardConfig.AnteRollMode.CLASSIC;
            rollPreview.setText(rollPreview(odds,amounts,classic?LuteRewardConfig.AnteRollMode.CLASSIC:method));
            lootSummary.setStyle(classic&&totalOdds>100?"-fx-text-fill: #f3a3a3;":"");
            lootSummary.setText(!loot.isSelected()?NeoText.get("lute.victoryLootDisabled"):classic&&totalOdds>100?NeoText.get("lute.totalChance")+totalOdds+NeoText.get("lute.maximum100"):NeoText.get("lute.upTo")+max+NeoText.get("lute.cardsPerReward")+(classic?" · "+totalOdds+NeoText.get("lute.combinedChance"):method==LuteRewardConfig.AnteRollMode.RARITY_CHOICE?NeoText.get("lute.chooseOneEligibleRarity"):NeoText.get("lute.independentRarityRolls"))+(LuteBattleRoyal.enabled(current)&&escalatingAnte.isSelected()?NeoText.get("lute.beforeEscalation"):""));
        }catch(RuntimeException ex){lootSummary.setText(NeoText.get("lute.enterValidVictoryLootSettings"));rollPreview.setText(NeoText.get("lute.enterValidOddsToPreview"));}
    }

    private GridPane table(boolean win) {
        GridPane grid = new GridPane(); grid.setHgap(10); grid.setVgap(5);
        grid.setMinWidth(Region.USE_PREF_SIZE);
        // Full rarity labels plus a three-digit spinner editor and arrows.
        var names=new ColumnConstraints();names.setMinWidth(UiScale.px(78));names.setPrefWidth(UiScale.px(82));
        grid.getColumnConstraints().add(names);
        for(int column=0;column<(win?2:1);column++){
            var input=new ColumnConstraints();input.setMinWidth(UiScale.px(88));input.setPrefWidth(UiScale.px(92));
            grid.getColumnConstraints().add(input);
        }
        grid.addRow(0,new Label(NeoText.get("lute.rarity")),new Label(win ? NeoText.get("lute.chance") : NeoText.get("lute.quantity")));
        if (win) grid.add(new Label(NeoText.get("lute.cards6")),2,0);
        var defaults = LuteRewardConfig.defaults(null);
        int row = 1;
        for (var r : Rarity.values()) {
            String name = r.name().substring(0,1)+r.name().substring(1).toLowerCase(java.util.Locale.ROOT);
            var first = new Spinner<Integer>(0,100,win ? defaults.lootChance().get(r) : defaults.reinforcementAmounts().get(r));
            first.setMinWidth(UiScale.px(88));first.setPrefWidth(UiScale.px(92));first.setEditable(true);
            first.setId((win?"lute-loot-chance-":"lute-reinforcement-quantity-")+r.name().toLowerCase(java.util.Locale.ROOT));
            (win ? chance : pack).put(r,first);
            var label=new Label(name);label.setStyle("-fx-font-weight: bold; -fx-text-fill: "+switch(r){case MYTHIC->"#eda06b";case RARE->"#e4c477";case UNCOMMON->"#b9cadc";case COMMON->"#ece7de";}+";");
            grid.addRow(row,label,first);
            if (win) {
                var qty = new Spinner<Integer>(0,100,defaults.lootAmounts().get(r));
                qty.setMinWidth(UiScale.px(88));qty.setPrefWidth(UiScale.px(92));qty.setEditable(true); reward.put(r,qty); grid.add(qty,2,row);
            }
            row++;
        }
        return grid;
    }

    void adjust(LuteTournament.Settings event,LuteSeries.Mode progression) {
        boolean changed = !java.util.Objects.equals(event,current)||progression!=mode;
        boolean wasBattle=LuteBattleRoyal.enabled(current);var selected=sourceValue();
        current = event;mode=progression;
        // Practice has no rewards, but historically still allows trading.
        packCard.setDisable(event == null);lootCard.setDisable(event == null);
        if (!changed) return;
        updating = true;
        try {
            boolean battle=LuteBattleRoyal.enabled(event);
            careerLimit.setVisible(mode.ongoing());careerLimit.setManaged(mode.ongoing());
            loot.setDisable(battle);aiLoot.setDisable(battle);
            if(battle){loot.setSelected(true);aiLoot.setSelected(true);}
            escalationRow.setVisible(battle);escalationRow.setManaged(battle);
            if(battle&&!wasBattle){escalatingAnte.setSelected(true);set(escalationInterval,LuteRewardConfig.DEFAULT_ANTE_ESCALATION_INTERVAL);}
            if(battle!=wasBattle)updateSources(battle&&selected.anteSource()==null?LuteRewardConfig.LootSource.ANTE_DECK_FIRST:selected);
            anteNote.setText(battle?NeoText.get("lute.lethalAnteLossesMayDepleteAPlayable"):NeoText.get("lute.anteTransfersActualCardsOrdinaryEventsProtect"));
            int available = event == null ? 0 : LuteRewardPolicy.Recovery.eligibleLossLimit(event,mode.ongoing());
            packs.setDisable(available == 0);
            if (available == 0) packs.setSelected(false);
            everyLoss.getItems().setAll(java.util.stream.IntStream.rangeClosed(1,Math.max(1,Math.min(5,available))).boxed().toList());
            everyLoss.setValue(event == null ? 1 : LuteRewardPolicy.Recovery.defaults(event,mode.ongoing()).everyLosses());
            adjustMax(true);
            note.setText(battle?NeoText.get("lute.reinforcementsCanSaveADepletedParticipantAnte"):mode.ongoing()?NeoText.get("lute.rewardsResolveAfterEachRoundIncludingElimination")
                    : available == 0 ? NeoText.get("lute.noRecoveryBeforeEliminationRewardsResolveAfter")
                    : NeoText.get("lute.rewardsAreAddedWhenAllMatchPairings"));
        } finally { updating = false; updateSummaries(); }
    }

    private void adjustMax(boolean defaults) {
        int available = current == null ? 0 : LuteRewardPolicy.Recovery.eligibleLossLimit(current,mode.ongoing());
        int max = available / (everyLoss.getValue() == null ? 1 : everyLoss.getValue());
        if(mode.ongoing()&&careerLimit.isSelected()&&max>0)max=Math.max(max,128);
        Integer prior = maxRecoveries.getValue();
        maxRecoveries.getItems().setAll(java.util.stream.IntStream.rangeClosed(max == 0 ? 0 : 1,max).boxed().toList());
        maxRecoveries.setValue(!defaults && prior != null && prior <= max && prior > 0 ? prior : Math.min(2,max));
    }

    private static Map<Rarity,Integer> numbers(Map<Rarity,Spinner<Integer>> fields) {
        var out = new EnumMap<Rarity,Integer>(Rarity.class);
        fields.forEach((r,v) -> out.put(r,number(v,0,100))); return out;
    }

    private static int number(Spinner<Integer> field,int min,int max) {
        int n;
        try { n = Integer.parseInt(field.getEditor().getText().trim()); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException(NeoText.get("lute.enterValidWholeNumberRewardSettings")); }
        if (n < min || n > max) throw new IllegalArgumentException(NeoText.get("lute.rewardValuesMustBeBetween") + min + NeoText.get("lute.and") + max);
        return n;
    }

    void apply(LuteTournament.Settings event,LuteRewardConfig config,LuteSeries.Mode progression) {
        adjust(event,progression);
        updating=true;
        try {
            packs.setSelected(config.reinforcement()&&!packs.isDisabled());
            careerLimit.setSelected(config.careerRecoveryLimit());
            selectedSets.clear();selectedSets.addAll(config.reinforcementSets());specificSets.setSelected(!selectedSets.isEmpty());
            redrawSourceRows();boosterMix.clear();boosterMix.putAll(config.reinforcementPacks());recoveryType.getSelectionModel().select(config.boosterRecovery()?1:0);updateRecoveryType();
            aiPacks.setSelected(config.aiReinforcement());
            if(everyLoss.getItems().contains(config.recovery().everyLosses())) everyLoss.setValue(config.recovery().everyLosses());
            adjustMax(false);
            if(maxRecoveries.getItems().contains(config.recovery().maxRecoveries())) maxRecoveries.setValue(config.recovery().maxRecoveries());
            scope.getSelectionModel().select(config.scope().ordinal());
            loot.setSelected(config.victory().enabled()); aiLoot.setSelected(config.victory().aiEnabled());
            set(everyWin,config.victory().everyWins());
            draw.getSelectionModel().select(config.victory().drawPrize().ordinal());
            updateSources(config.lootSource());
            anteSelection.setValue(config.anteSelection());anteRollMode.setValue(config.anteRollMode());
            escalatingAnte.setSelected(config.anteEscalationInterval()>0);
            set(escalationInterval,config.anteEscalationInterval()>0?config.anteEscalationInterval():LuteRewardConfig.DEFAULT_ANTE_ESCALATION_INTERVAL);
            for(var rarity:Rarity.values()) {
                set(pack.get(rarity),config.reinforcementAmounts().get(rarity));
                set(chance.get(rarity),config.lootChance().get(rarity));
                set(reward.get(rarity),config.lootAmounts().get(rarity));
            }
        } finally { updating=false; updateSummaries(); }
    }
    private static void set(Spinner<Integer> spinner,int value) {
        spinner.getValueFactory().setValue(value);
        spinner.getEditor().setText(Integer.toString(value));
    }

    LuteRewardConfig settings(LuteTournament.Settings event) {
        if (event == null) return LuteRewardConfig.defaults(null);
        boolean booster=packs.isSelected()&&recoveryType.getSelectionModel().getSelectedIndex()==1;
        if(booster&&boosterMix.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.chooseAtLeastOneReinforcementBooster"));
        if(packs.isSelected()&&!booster&&specificSets.isSelected()&&selectedSets.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.chooseAtLeastOneReinforcementExpansion"));
        var c = new LuteRewardConfig(packs.isSelected(),aiPacks.isSelected(),
                new LuteRewardPolicy.Recovery(everyLoss.getValue(),maxRecoveries.getValue()),
                shared?LuteRewardConfig.Scope.TOURNAMENT_SETS:LuteRewardConfig.Scope.values()[scope.getSelectionModel().getSelectedIndex()],true,
                numbers(pack),new LuteRewardPolicy.Victory(loot.isSelected(),aiLoot.isSelected(),number(everyWin,1,32),
                LuteRewardPolicy.DrawPrize.values()[draw.getSelectionModel().getSelectedIndex()]),
                loot.isSelected()?sourceValue():shared?LuteRewardConfig.LootSource.ENTIRE_POOL:LuteRewardConfig.LootSource.MAIN_DECK,numbers(chance),numbers(reward),
                LuteBattleRoyal.enabled(event)&&escalatingAnte.isSelected()?number(escalationInterval,1,LuteTournament.MAX_BATTLE_ROUNDS):0,
                loot.isSelected()&&sourceValue().anteSource()!=null&&anteSelection.getValue()==LuteRewardConfig.AnteSelection.STANDARD,
                loot.isSelected()&&sourceValue().anteSource()!=null&&anteSelection.getValue()==LuteRewardConfig.AnteSelection.BRUTAL,packs.isSelected()&&!booster&&specificSets.isSelected()?Set.copyOf(selectedSets):Set.of(),booster?Map.copyOf(boosterMix):Map.of(),packs.isSelected()&&mode.ongoing()&&careerLimit.isSelected(),loot.isSelected()&&sourceValue().anteSource()!=null?anteRollMode.getValue():LuteRewardConfig.AnteRollMode.CLASSIC);
        c.validateFor(event,mode.ongoing()); return c;
    }
}
