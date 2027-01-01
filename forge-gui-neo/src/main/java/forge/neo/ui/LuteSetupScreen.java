package forge.neo.ui;

import forge.neo.NeoText;

import forge.card.CardEdition;
import forge.neo.lute.LutePools;
import forge.neo.lute.LuteSealedPool;
import forge.neo.lute.LuteAiProfiles;
import forge.neo.lute.LuteSetChoices;
import forge.neo.lute.LuteEventOptions;
import forge.neo.lute.LutePresetStore;
import forge.neo.lute.LuteChallengeCode;
import forge.neo.lute.LuteCollectionLimit;
import forge.neo.lute.LuteColorPlan;
import forge.neo.lute.LuteBattleRoyal;
import forge.neo.lute.LuteReinforcementReserve;
import forge.neo.lute.*;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Single-player event setup. */
public final class LuteSetupScreen extends BorderPane {
    public interface Actions {
        void generate(String name,LuteEventOptions options);
        void back();
    }

    private enum Mode { ALL, RANGE, PICK }
    private final Actions actions;
    private final LuteSetChoices choices;
    private final List<String> editionCodes;
    private final Map<String, String> editionNames = new LinkedHashMap<>();
    private final List<String> picked = new ArrayList<>();
    private final Map<String,Integer> pickedQuantities=new LinkedHashMap<>();
    private final Spinner<Integer> addQuantity=new Spinner<>(1,8,1);
    private final javafx.beans.property.IntegerProperty pickedRevision=new javafx.beans.property.SimpleIntegerProperty();
    private final Map<LutePools.Rarity, TextField> quantities = new EnumMap<>(LutePools.Rarity.class);
    private final Map<LutePools.Rarity, CheckBox> singletons = new EnumMap<>(LutePools.Rarity.class);
    private final CheckBox excludeBasics = new CheckBox(NeoText.get("lute.excludeBasicLands"));
    private final ComboBox<String> pick = new ComboBox<>();
    private final ComboBox<String> from = new ComboBox<>(), to = new ComboBox<>();
    private final ComboBox<String> humanSet = new ComboBox<>();
    private final ListView<String> selected = new ListView<>();
    private final ComboBox<Integer> players = new ComboBox<>();
    private final ComboBox<Integer> deckSize = new ComboBox<>();
    private final CheckBox lockAiColors=new CheckBox(NeoText.get("lute.keepRivalsInTheirAssignedColors"));
    private final LuteManaSelector humanColors=new LuteManaSelector("lute-human-colors",mask->{
        if(mask==0&&this.rivalPalette==LuteColorPlan.SAME)setRivalPalette(LuteColorPlan.UNRESTRICTED);
        refresh();
    });
    private final ToggleButton unrestrictedRivals=new ToggleButton(NeoText.get("lute.unrestricted"));
    private final ToggleButton balancedRivals=new ToggleButton(NeoText.get("lute.2Colors"));
    private final ToggleButton threeColorRivals=new ToggleButton(NeoText.get("lute.3Colors"));
    private final ToggleButton mixedRivals=new ToggleButton(NeoText.get("lute.23Colors"));
    private int rivalPalette=LuteColorPlan.UNRESTRICTED;
    private final Label humanColorSummary=caption(NeoText.get("lute.unrestricted"));
    private final Label rivalColorSummary=caption("");
    private final Label colorStatus=caption("");
    private final CheckBox limitEnabled = new CheckBox(NeoText.get("lute.limitEachParticipantSCollection"));
    private final TextField collectionMaximum = new TextField("100");
    private final ToggleGroup modeGroup = new ToggleGroup(), distribution = new ToggleGroup();
    private final RadioButton humanChooses = new RadioButton(NeoText.get("lute.chooseMySetRandomizeOpponents"));
    private final RadioButton everyone = new RadioButton(NeoText.get("lute.randomizeEveryone"));
    private final Label selectionStatus = new Label();
    private final CheckBox shared=new CheckBox(NeoText.get("lute.globalSharedCardPool"));
    private final CheckBox protect=new CheckBox(NeoText.get("lute.protectReinforcementsDuringOpeningDeal"));
    private final CheckBox recycle=new CheckBox(NeoText.get("lute.returnEliminatedCollectionsToTheSharedReserve"));
    private final Label expansionCount=caption("");
    private final Label supplyStatus=caption("");
    private final Label stockNotice=caption(""),stockProtection=caption("");
    private final VBox stockPanel=new VBox(UiScale.px(7));
    private final Map<LutePools.Rarity,Label> stockHeadline=new EnumMap<>(LutePools.Rarity.class),stockDetail=new EnumMap<>(LutePools.Rarity.class);
    private final Label pickedSummary=caption("");
    private final ToggleButton stockDetails=new ToggleButton(NeoText.get("lute.details"));
    private final Button expandPicked=button(NeoText.get("lute.expandList"),false);
    private final Label distributionTitle=heading(NeoText.get("lute.setDistribution"));
    private final Label participantNote=caption(NeoText.get("lute.eachParticipantReceivesTheSameRarityQuantities"));
    private final VBox sharedOptions=new VBox(7);
    private final Label total = new Label();
    private final CheckBox restrictOpening=new CheckBox(NeoText.get("lute.limitOpeningCopies"));
    private final Map<String,Integer> openingChosen=new LinkedHashMap<>();
    private final VBox openingList=new VBox(UiScale.px(3));
    private final VBox openingPanel=new VBox(UiScale.px(6));
    private final ScrollPane openingScroll=new ScrollPane(openingList);
    private final Label openingSummary=caption("");
    private List<String> openingDisplayed=List.of();
    private final Map<String,Label> openingCounts=new LinkedHashMap<>();
    private final Map<String,Button> openingMinus=new LinkedHashMap<>(),openingPlus=new LinkedHashMap<>();
    private final TextField eventName=new TextField(NeoText.get("lute.lUTEEvent"));
    private final LuteTournamentOptions event;
    private final LuteRewardOptions rewards;
    private final LuteTradeOptions trading;
    private final RadioButton customPool=new RadioButton(NeoText.get("lute.customPool")), sealedPool=new RadioButton(NeoText.get("lute.sealedBoosters"));
    private final VBox customExpansionPanel=new VBox(10),customPoolPanel=new VBox(10),boosterPanel=new VBox(10);
    private LuteBoosterSelector boosterSelector;
    private final Label sealedSummary=caption("");
    private final ComboBox<LutePresetStore.Preset> presetBox=new ComboBox<>();
    private final LutePresetStore presets;
    private final Label status = new Label();
    private final Button generate = button(NeoText.get("lute.generateCardPools"), true), back = button(NeoText.get("lute.back"), false);
    private final VBox options = new VBox(12);
    private final VBox pickPanel = new VBox(7), rangePanel = new VBox(7), pickedDetails=new VBox(7);
    private final HBox randomControls=new HBox(8);
    private final Button random = button(NeoText.get("lute.pickRandomSets"), false);
    private final Spinner<Integer> randomAmount = new Spinner<>(1, 1, 1);
    private final VBox distributionPanel = new VBox(8);
    private final List<CheckBox> aiChecks = new ArrayList<>();
    private Mode mode = Mode.PICK;
    private List<String> eligible = List.of();
    private List<String> allowed = List.of();
    private boolean updating, busy;

    public LuteSetupScreen(List<CardEdition> editions, LuteSetChoices choices, LutePresetStore presets, Actions actions) {
        this.presets=presets;
        this.choices = choices;
        this.actions = actions;
        editionCodes = editions.stream().map(CardEdition::getCode).distinct().toList();
        for (CardEdition e : editions) editionNames.putIfAbsent(e.getCode(), e.getName() + " (" + e.getCode() + ")");
        getStyleClass().addAll("table-root", "home", "lute-screen");
        setId("lute-setup");
        getStylesheets().add(java.util.Objects.requireNonNull(getClass().getResource("/forge/neo/lute-polish.css")).toExternalForm());
        final Label brand=heading("L.U.T.E.");brand.setStyle("-fx-font-size: 1.65em; -fx-font-weight: bold;");
        final VBox head = new VBox(2,brand,caption(NeoText.get("lute.newEvent")));
        head.setMinWidth(UiScale.px(120));

        // Set selection uses names plus codes, compatible with NeoForge's
        // built-in type-to-search ComboSearch.
        for (ComboBox<String> box : List.of(pick, from, to, humanSet)) {
            box.setConverter(new StringConverter<>() {
                public String toString(String code) { return code == null ? "" : editionNames.getOrDefault(code, code); }
                public String fromString(String text) { return text; }
            });
            box.getStyleClass().add("team-combo");
            box.setMaxWidth(Double.MAX_VALUE);
            box.setMinWidth(120);
        }
        selected.setId("lute-picked");
        pick.setId("lute-pick-set");
        humanSet.setId("lute-human-set");
        humanChooses.setId("lute-human-chooses");
        everyone.setId("lute-everyone-random");
        selected.setFixedCellSize(UiScale.px(43));
        selected.setPrefHeight(UiScale.px(182));selected.setMinHeight(Region.USE_PREF_SIZE);
        selected.getStyleClass().add("lute-collection-grid");
        selected.setCellFactory(v -> new ListCell<>() {
            private final Label name=new Label(), count=new Label();
            private final Button minus=new Button("−"), plus=new Button("+");
            private final HBox stepper=new HBox(0,minus,count,plus);
            private final HBox row=new HBox(8,name,stepper);
            {
                getStyleClass().add("lute-expansion-cell");
                name.setMinWidth(0);name.setMaxWidth(Double.MAX_VALUE);name.setWrapText(false);name.setTextOverrun(OverrunStyle.ELLIPSIS);
                HBox.setHgrow(name,Priority.ALWAYS);
                count.getStyleClass().add("lute-expansion-count");
                count.setMinWidth(UiScale.px(25));count.setAlignment(Pos.CENTER);
                for(var b:List.of(minus,plus)){
                    b.getStyleClass().add("lute-expansion-step");
                    b.setMinSize(UiScale.px(29),UiScale.px(30));
                    b.setPrefSize(UiScale.px(29),UiScale.px(30));
                }
                stepper.getStyleClass().add("lute-expansion-stepper");stepper.setAlignment(Pos.CENTER);
                stepper.setMinWidth(Region.USE_PREF_SIZE);row.setAlignment(Pos.CENTER_LEFT);
                row.prefWidthProperty().bind(widthProperty().subtract(24));
                // Keep the controls alive across quantity edits, including keyboard focus.
                name.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(()->{
                    String code=getItem();
                    return code==null?"":editionNames.getOrDefault(code,code);
                },itemProperty(),pickedRevision));
                count.textProperty().bind(javafx.beans.binding.Bindings.createStringBinding(()->{
                    String code=getItem();return code==null?"":Integer.toString(pickedQuantities.getOrDefault(code,1));
                },itemProperty(),pickedRevision));
                plus.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(()->getItem()==null||pickedQuantities.getOrDefault(getItem(),1)>=8,itemProperty(),pickedRevision));
                minus.setOnAction(e->adjustPickedQuantity(getItem(),-1));
                plus.setOnAction(e->adjustPickedQuantity(getItem(),1));
            }
            @Override protected void updateItem(String item,boolean empty){
                super.updateItem(item,empty);
                setText(null);
                setGraphic(empty||item==null?null:row);
                minus.setId(empty||item==null?null:"lute-set-minus-"+item);
                plus.setId(empty||item==null?null:"lute-set-plus-"+item);
                count.setId(empty||item==null?null:"lute-set-count-"+item);
                if(!empty&&item!=null){
                    name.setTooltip(new Tooltip(editionNames.getOrDefault(item,item)));
                    minus.setAccessibleText(NeoText.get("lute.decrease")+editionNames.getOrDefault(item,item)+NeoText.get("lute.quantityRemoveAtZero"));
                    plus.setAccessibleText(NeoText.get("lute.increase")+editionNames.getOrDefault(item,item)+NeoText.get("lute.quantity2"));
                    minus.setTooltip(new Tooltip(NeoText.get("lute.removeOneCopyRemoveExpansionAtZero")));
                    plus.setTooltip(new Tooltip(NeoText.get("lute.addOneCopyMaximum8")));
                }
            }
        });
        final Button add = button(NeoText.get("lute.add"), false);
        add.setId("lute-add-set");add.setMinWidth(UiScale.px(58));
        add.setOnAction(e -> {
            String code = pick.getValue();
            if(code==null)return;
            adjustPickedQuantity(code,addQuantity.getValue());
        });
        random.setOnAction(e -> {
            if (!eligible.isEmpty()) {
                picked.clear();pickedQuantities.clear();
                picked.addAll(choices.random(eligible, randomAmount.getValue(), new Random()));
                picked.forEach(c->pickedQuantities.put(c,1));
                refresh();
            }
        });
        randomAmount.setPrefWidth(84);
        randomAmount.setEditable(false);
        addQuantity.setId("lute-add-set-quantity");addQuantity.setMinWidth(UiScale.px(76));addQuantity.setPrefWidth(UiScale.px(76));addQuantity.setMaxWidth(UiScale.px(76));addQuantity.setEditable(false);
        addQuantity.setTooltip(new Tooltip(NeoText.get("lute.numberOfCopiesToAddForThe")));
        HBox pickRow = new HBox(8, pick, addQuantity, add);
        HBox.setHgrow(pick, Priority.ALWAYS);
        pickPanel.getChildren().add(pickRow);
        randomControls.getChildren().addAll(randomAmount,random);
        randomControls.setAlignment(Pos.CENTER_LEFT);
        expansionCount.setId("lute-expansion-count");
        expansionCount.setStyle("-fx-font-weight: bold;");
        expansionCount.setTooltip(new Tooltip(NeoText.get("lute.totalSelectedExpansionCopies")));
        shared.setTooltip(new Tooltip(NeoText.get("lute.requiredWhenAnyExpansionHasMultipleCopies")));
        var sharedRow=new FlowPane(10,7,randomControls,shared,expansionCount);
        sharedRow.setAlignment(Pos.CENTER_LEFT);
        expandPicked.setId("lute-expand-sets");
        expandPicked.setTooltip(new Tooltip(NeoText.get("lute.openALargerEditorForAllSelected")));
        expandPicked.setOnAction(e->expandPickedList());
        pickedSummary.setStyle("-fx-text-fill: #75c7e8; -fx-font-weight: bold;");
        var pickedFooter=new HBox(8,pickedSummary,new Region(),expandPicked);
        HBox.setHgrow(pickedFooter.getChildren().get(1),Priority.ALWAYS);pickedFooter.setAlignment(Pos.CENTER_LEFT);
        pickedDetails.getChildren().addAll(selected,pickedFooter);
        random.setTooltip(new Tooltip(NeoText.get("lute.pickRandomEligibleExpansionsIncludingInstalledCommander")));
        from.getItems().setAll(editionCodes);
        to.getItems().setAll(editionCodes);
        if (!editionCodes.isEmpty()) {
            from.setValue(editionCodes.get(editionCodes.size() - 1));
            to.setValue(editionCodes.get(0));
        }
        rangePanel.getChildren().addAll(caption(NeoText.get("lute.fromExpansion")), from, caption(NeoText.get("lute.toExpansion")), to);
        from.valueProperty().addListener((o, a, b) -> refresh());
        to.valueProperty().addListener((o, a, b) -> refresh());

        final HBox setModes = new HBox(14, modeButton(NeoText.get("lute.all"), Mode.ALL),
                modeButton(NeoText.get("lute.fromTo"), Mode.RANGE), modeButton(NeoText.get("lute.pickSets"), Mode.PICK));
        setModes.setAlignment(Pos.CENTER_LEFT);
        humanChooses.setToggleGroup(distribution);
        everyone.setToggleGroup(distribution);
        humanChooses.setSelected(true);
        distributionPanel.getChildren().addAll(humanChooses, everyone, caption(NeoText.get("lute.yourStartingSet2")), humanSet);
        humanChooses.setOnAction(e -> refresh());
        everyone.setOnAction(e -> refresh());
        humanSet.valueProperty().addListener((o, a, b) -> refresh());

        shared.setId("lute-shared-stock");supplyStatus.setId("lute-shared-capacity");
        recycle.setId("lute-recycle-eliminated");recycle.setSelected(true);
        protect.setId("lute-protect-reinforcements");protect.setSelected(true);
        protect.selectedProperty().addListener((o,a,b)->refresh());
        shared.setTooltip(new Tooltip(NeoText.get("lute.eachSelectedEditionContributesItsOwnNonbasic")));
        recycle.setTooltip(new Tooltip(NeoText.get("lute.returnsHappenAfterRoundRewardsCareerAnd")));
        protect.setTooltip(new Tooltip(NeoText.get("lute.onlyTheFirstDealSetsAsideRecovery")));
        sharedOptions.getChildren().add(heading(NeoText.get("lute.sharedReserve")));
        shared.selectedProperty().addListener((o,a,b)->refresh());
        customExpansionPanel.getChildren().addAll(heading(NeoText.get("lute.expansionsReserve")), setModes,
                pickPanel, rangePanel, sharedRow,pickedDetails,selectionStatus, new Separator(),sharedOptions,
                distributionTitle,distributionPanel);
        boosterSelector=new LuteBoosterSelector(editions,this::refresh);
        boosterPanel.getChildren().addAll(heading(NeoText.get("lute.boosterPacks")),boosterSelector);
        show(boosterPanel,false);
        final VBox left = new VBox(10,customExpansionPanel,boosterPanel);
        var aiChoices = new GridPane();aiChoices.setHgap(UiScale.px(10));aiChoices.setVgap(UiScale.px(9));
        for(int k=0;k<3;k++){var c=new ColumnConstraints();c.setPercentWidth(100.0/3);c.setHgrow(Priority.ALWAYS);aiChoices.getColumnConstraints().add(c);}
        for(String profile:LuteAiProfiles.OPTIONS) {
            var box=new CheckBox(forge.neo.NeoText.get("lute.ai." + profile)); box.setUserData(profile);
            box.setId("lute-ai-"+profile.toLowerCase(java.util.Locale.ROOT));
            box.setSelected(profile.equals("Default"));
            if(profile.equals("Hard")||profile.equals("Hardest"))
                box.setTooltip(new Tooltip(NeoText.get("lute.forgeProfileWithLargerMonteCarloSearch")));
            aiChecks.add(box); aiChoices.add(box,(aiChecks.size()-1)%3,(aiChecks.size()-1)/3);
            box.selectedProperty().addListener((o,a,b)->refresh());
        }

        left.setPadding(new Insets(20));
        left.getStyleClass().add("lute-panel");
        left.setMinWidth(0);

        final GridPane rarityGrid = new GridPane();
        rarityGrid.setHgap(UiScale.px(9)); rarityGrid.setVgap(UiScale.px(7));
        rarityGrid.addRow(0, caption(NeoText.get("lute.rarity")), caption(NeoText.get("lute.quantity")), caption(NeoText.get("lute.singleton2")));
        String[] labels = {NeoText.get("lute.mythic"), NeoText.get("lute.rare"), NeoText.get("lute.uncommon"), NeoText.get("lute.common")};
        String[] colors = {"#eda06b", "#e4c477", "#b9cadc", "#d4dae0"};
        int[] defaults = {3, 9, 15, 30};
        int i = 0;
        for (LutePools.Rarity rarity : LutePools.Rarity.values()) {
            Label name = new Label(labels[i]);
            name.setStyle("-fx-text-fill: " + colors[i] + "; -fx-font-weight: bold;");
            TextField quantity = new TextField(String.valueOf(defaults[i]));
            quantity.setId("lute-count-" + rarity.name().toLowerCase(java.util.Locale.ROOT));
            quantity.getStyleClass().add("text-input");
            quantity.setPrefColumnCount(4);
            quantity.setPrefWidth(UiScale.px(66));quantity.setMinWidth(UiScale.px(48));quantity.setMaxWidth(UiScale.px(80));
            quantity.setTextFormatter(new TextFormatter<String>(c ->
                    c.getControlNewText().matches("[0-9]{0,3}") ? c : null));
            CheckBox singleton = new CheckBox();
            singleton.setId("lute-singleton-" + rarity.name().toLowerCase(java.util.Locale.ROOT));
            singleton.setSelected(i < 2);
            singleton.setTooltip(new Tooltip(NeoText.get("lute.noDuplicateCardNamesOfThisRarity")));
            quantities.put(rarity, quantity); singletons.put(rarity, singleton);
            rarityGrid.addRow(i + 1, name, quantity, singleton);
            quantity.textProperty().addListener((o, a, b) -> refresh());
            singleton.selectedProperty().addListener((o, a, b) -> refresh());
            i++;
        }
        excludeBasics.setSelected(true);
        excludeBasics.setDisable(true);
        excludeBasics.selectedProperty().addListener((o, a, b) -> refresh());
        players.getItems().setAll(4, 8, 16, 32);
        players.setValue(8);
        players.getStyleClass().add("team-combo");
        players.setId("lute-players");
        players.valueProperty().addListener((o, a, b) -> refresh());
        deckSize.setId("lute-deck-size");
        deckSize.getItems().setAll(40,50,60,70,80,90,100);
        deckSize.setValue(40);
        deckSize.getStyleClass().add("team-combo");
        deckSize.valueProperty().addListener((o,a,v)->refresh());
        event = new LuteTournamentOptions(players);
        rewards = new LuteRewardOptions();
        event.connectRewards(rewards);
        event.formatChanged(()->refresh());
        rewards.reserveChanged(()->refresh());
        final var rewardPanel = new TitledPane(NeoText.get("lute.cardRewardsTrading"),rewards);
        rewardPanel.setExpanded(false); rewardPanel.setAnimated(false); rewardPanel.setId("lute-reward-options");
        rewardPanel.getStyleClass().add("lute-reward-pane"); rewardPanel.setMaxWidth(Double.MAX_VALUE);
        limitEnabled.setId("lute-limit-collection");
        collectionMaximum.setId("lute-collection-maximum");
        collectionMaximum.setPrefColumnCount(5);collectionMaximum.setMaxWidth(110);
        collectionMaximum.setTextFormatter(new TextFormatter<String>(c -> c.getControlNewText().matches("[0-9]{0,5}") ? c : null));
        collectionMaximum.disableProperty().bind(limitEnabled.selectedProperty().not());
        limitEnabled.selectedProperty().addListener((o,a,b)->refresh());
        collectionMaximum.textProperty().addListener((o,a,b)->refresh());
        lockAiColors.setId("lute-lock-ai-colors");colorStatus.setId("lute-color-status");
        humanColorSummary.setId("lute-human-color-summary");
        rivalColorSummary.setId("lute-rival-color-summary");
        unrestrictedRivals.setId("lute-rivals-unrestricted");balancedRivals.setId("lute-rivals-balanced");
        threeColorRivals.setId("lute-rivals-three");mixedRivals.setId("lute-rivals-mixed");
        var rivalModes=new FlowPane(8,6,unrestrictedRivals,balancedRivals,threeColorRivals,mixedRivals);
        rivalModes.setAlignment(Pos.CENTER_LEFT);
        var rivalButtons=List.of(unrestrictedRivals,balancedRivals,threeColorRivals,mixedRivals);
        int[] rivalModesValues={LuteColorPlan.UNRESTRICTED,LuteColorPlan.BALANCED,LuteColorPlan.THREE_COLORS,LuteColorPlan.TWO_OR_THREE};
        for(int j=0;j<rivalButtons.size();j++){
            var button=rivalButtons.get(j);int choice=rivalModesValues[j];
            button.getStyleClass().add("lute-rival-policy");button.setOnAction(e->{setRivalPalette(choice);refresh();});
        }
        setRivalPalette(LuteColorPlan.UNRESTRICTED);
        lockAiColors.selectedProperty().addListener((o,a,v)->refresh());
        var humanPalette=new FlowPane(UiScale.px(10),UiScale.px(5),humanColors,humanColorSummary);
        humanPalette.setAlignment(Pos.CENTER_LEFT);
        humanColorSummary.setTooltip(new Tooltip(NeoText.get("lute.clickManaSymbolsToRestrictTheStarting")));
        lockAiColors.setTooltip(new Tooltip(NeoText.get("lute.rivalColorsAreAssignedAutomaticallyLockedRivals")));
        deckSize.setMaxWidth(Double.MAX_VALUE);deckSize.setTooltip(new Tooltip(NeoText.get("lute.minimumMainDeckSizeAiBuildsTo")));
        var deckControl=new VBox(4,caption(NeoText.get("lute.minimumDeck")),deckSize);deckControl.setMinWidth(UiScale.px(100));
        var rivalControl=new VBox(4,caption(NeoText.get("lute.rivalColors")),rivalModes);rivalControl.setMinWidth(0);
        var rivalAndDeck=new FlowPane(UiScale.px(10),UiScale.px(6),rivalControl,deckControl);
        rivalAndDeck.setAlignment(Pos.TOP_LEFT);
        var colorsPanel=new VBox(7,humanPalette,rivalAndDeck,rivalColorSummary,lockAiColors,colorStatus);
        var startingMode=new ToggleGroup();
        customPool.setToggleGroup(startingMode);sealedPool.setToggleGroup(startingMode);customPool.setSelected(true);
        customPool.setId("lute-start-custom");sealedPool.setId("lute-start-sealed");
        startingMode.selectedToggleProperty().addListener((o,a,b)->refresh());
        for(var b:List.of(customPool,sealedPool))b.getStyleClass().add("lute-setup-choice");
        var startingButtons=new FlowPane(8,5,customPool,sealedPool);
        restrictOpening.setId("lute-opening-restrict");
        restrictOpening.setWrapText(true);
        restrictOpening.setTooltip(new Tooltip(NeoText.get("lute.limitHowManyFullCopiesOfEach")));
        restrictOpening.setOnAction(e->{if(restrictOpening.isSelected()){openingChosen.clear();openingChosen.putAll(mixedQuantities());}openingDisplayed=List.of();refresh();});
        openingList.setId("lute-opening-sets");
        openingScroll.setFitToWidth(true);openingScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        openingScroll.getStyleClass().addAll("dialog-scroll","lute-collection-grid");openingScroll.setMinHeight(Region.USE_PREF_SIZE);openingScroll.setPrefWidth(UiScale.px(195));
        openingPanel.setPrefWidth(UiScale.px(215));openingPanel.setMinWidth(0);openingPanel.setMaxWidth(Double.MAX_VALUE);
        openingSummary.setId("lute-opening-summary");
        openingPanel.getChildren().addAll(heading(NeoText.get("lute.startingExpansions")),restrictOpening,openingScroll,openingSummary);
        // Align both headings at the top, instead of starting the expansion
        // selector below the pool-mode buttons. Keep the same controls/IDs.
        var rarityPanel=new VBox(UiScale.px(10),heading(NeoText.get("lute.startingPoolDeck")),startingButtons,rarityGrid);
        rarityPanel.setId("lute-pool-quantity-panel");rarityPanel.setMinWidth(0);
        rarityGrid.visibleProperty().bind(customPool.selectedProperty());
        rarityGrid.managedProperty().bind(rarityGrid.visibleProperty());
        openingPanel.setId("lute-opening-panel");
        var openingRegion=new VBox(openingPanel);openingRegion.setMinWidth(0);
        openingRegion.visibleProperty().bind(openingPanel.visibleProperty());
        openingRegion.managedProperty().bind(openingPanel.managedProperty());
        var openingRow=new GridPane();openingRow.setId("lute-pool-top-grid");
        openingRow.setMinWidth(0);openingRow.setMaxWidth(Double.MAX_VALUE);
        openingRow.setVgap(UiScale.px(10));
        openingRow.getChildren().addAll(rarityPanel,openingRegion);
        GridPane.setValignment(rarityPanel,javafx.geometry.VPos.TOP);
        GridPane.setFillHeight(rarityPanel,false);
        java.util.function.DoubleConsumer arrangeOpening=width->{
            int layout=!openingPanel.isManaged()?0:width>=UiScale.px(510)?2:1;
            if(java.util.Objects.equals(openingRow.getUserData(),layout))return;
            openingRow.setUserData(layout);openingRow.getColumnConstraints().clear();
            if(layout==2){
                for(int n=0;n<2;n++){var col=new ColumnConstraints();col.setPercentWidth(n==0?51:49);col.setMinWidth(0);col.setHgrow(Priority.ALWAYS);openingRow.getColumnConstraints().add(col);}
                GridPane.setColumnIndex(openingRegion,1);GridPane.setRowIndex(openingRegion,0);
                openingRegion.setPadding(new Insets(0,UiScale.px(18),0,UiScale.px(22)));
                openingRegion.setStyle("-fx-border-color: transparent transparent transparent #454b52; -fx-border-width: 0 0 0 1;");
            }else{
                var col=new ColumnConstraints();col.setPercentWidth(100);col.setMinWidth(0);col.setHgrow(Priority.ALWAYS);openingRow.getColumnConstraints().add(col);
                GridPane.setColumnIndex(openingRegion,0);GridPane.setRowIndex(openingRegion,1);
                openingRegion.setPadding(Insets.EMPTY);openingRegion.setStyle("");
            }
            GridPane.setColumnIndex(rarityPanel,0);GridPane.setRowIndex(rarityPanel,0);
        };
        openingRow.widthProperty().addListener((o,a,b)->arrangeOpening.accept(b.doubleValue()));
        openingPanel.managedProperty().addListener((o,a,b)->arrangeOpening.accept(openingRow.getWidth()));
        arrangeOpening.accept(UiScale.px(620));
        var totalRow=new HBox(8,total,new Region(),caption(NeoText.get("lute.basicLandsExcluded")));
        HBox.setHgrow(totalRow.getChildren().get(1),Priority.ALWAYS);totalRow.setAlignment(Pos.CENTER_LEFT);
        totalRow.setStyle("-fx-background-color: #111923; -fx-background-radius: 5; -fx-padding: 7 9;");
        // Deck size stays available in genuine Sealed too (the color controls are custom-only).
        var sealedDeck=new VBox(5,heading(NeoText.get("lute.deckConstruction")));show(sealedDeck,false);
        customPool.selectedProperty().addListener((o,a,b)->{
            if(b){sealedDeck.getChildren().remove(deckControl);if(!rivalAndDeck.getChildren().contains(deckControl))rivalAndDeck.getChildren().add(deckControl);}
            else{rivalAndDeck.getChildren().remove(deckControl);if(!sealedDeck.getChildren().contains(deckControl))sealedDeck.getChildren().add(deckControl);}
            show(sealedDeck,!b);
        });
        customPoolPanel.getChildren().addAll(totalRow,new Separator(),heading(NeoText.get("lute.startingColors")),colorsPanel);
        sealedSummary.setId("lute-sealed-summary");sealedSummary.setWrapText(true);show(sealedSummary,false);
        final VBox middle = new VBox(10,openingRow,customPoolPanel,sealedSummary,sealedDeck);
        limitEnabled.setTooltip(new Tooltip(NeoText.get("lute.limitOwnedNonbasicCardsTradeOrDiscard")));
        collectionMaximum.setTooltip(new Tooltip(NeoText.get("lute.maximumNonbasicCardsPerParticipant")));
        var limitRow=new FlowPane(8,6,limitEnabled,collectionMaximum,caption(NeoText.get("lute.nonbasicCards")));
        limitRow.setAlignment(Pos.CENTER_LEFT);
        participantNote.setId("lute-participant-note");
        for(var check:aiChecks)if(check.getTooltip()==null)check.setTooltip(new Tooltip(NeoText.get("lute.eachRivalIsRandomlyAssignedOneChecked")));
        final VBox right = new VBox(10,heading(NeoText.get("lute.tournament3")),event,participantNote,
                new Separator(),heading(NeoText.get("lute.aiProfiles")),aiChoices,
                new Separator(),heading(NeoText.get("lute.collectionLimit")),limitRow,
                caption(NeoText.get("lute.basicLandsExemptAiTrimsUnusedCards")));
        for(var panel:List.of(left,middle,right)){
            panel.setPadding(new Insets(UiScale.px(14)));
            if(!panel.getStyleClass().contains("lute-panel"))panel.getStyleClass().add("lute-panel");
            panel.setMinWidth(0);panel.setMaxWidth(Double.MAX_VALUE);
        }
        left.setId("lute-setup-expansions");middle.setId("lute-setup-pool");right.setId("lute-setup-tournament");
        final GridPane columns=new GridPane();columns.setId("lute-setup-columns");columns.setHgap(16);columns.setVgap(12);
        columns.setMaxWidth(Double.MAX_VALUE);columns.setMinWidth(0);
        options.setAlignment(Pos.TOP_CENTER);
        trading = new LuteTradeOptions();
        // Keep visibility and reserve policy controls on the same compact line
        // on wide layouts, but let the policies wrap below it on narrow screens.
        recycle.setWrapText(true);protect.setWrapText(true);
        var reserveActions=new VBox(UiScale.px(5),recycle,protect);
        reserveActions.setMinWidth(0);
        reserveActions.maxWidthProperty().bind(sharedOptions.widthProperty());
        recycle.setMaxWidth(Double.MAX_VALUE);protect.setMaxWidth(Double.MAX_VALUE);
        var reserveRow=new FlowPane(UiScale.px(20),UiScale.px(7),trading.reserveVisibilityControl(),reserveActions);
        reserveRow.setId("lute-shared-reserve-controls");reserveRow.setAlignment(Pos.CENTER_LEFT);
        reserveRow.setRowValignment(javafx.geometry.VPos.CENTER);
        reserveRow.setMinWidth(0);
        sharedOptions.getChildren().add(reserveRow);
        rewards.includeTrade(trading);
        eventName.setId("lute-event-name"); eventName.setPromptText(NeoText.get("lute.eventName"));
        eventName.setPrefColumnCount(22);
        presetBox.setId("lute-preset-select"); presetBox.setPromptText(NeoText.get("lute.savedSettings"));
        presetBox.setPrefWidth(220);
        Button loadPreset=button(NeoText.get("lute.load"),false); loadPreset.setId("lute-preset-load");
        Button savePreset=button(NeoText.get("lute.savePreset"),false); savePreset.setId("lute-preset-save");
        Button deletePreset=button(NeoText.get("lute.deletePreset"),false); deletePreset.setId("lute-preset-delete");
        Button resetDefaults=button(NeoText.get("lute.defaults"),false); resetDefaults.setId("lute-preset-defaults");
        Button copyChallenge=button(NeoText.get("lute.copyChallenge"),false);copyChallenge.setId("lute-challenge-copy");
        copyChallenge.setTooltip(new Tooltip(NeoText.get("lute.copyOnlyThisSetupSRulesNo")));
        Button pasteChallenge=button(NeoText.get("lute.pasteChallenge"),false);pasteChallenge.setId("lute-challenge-paste");
        pasteChallenge.setTooltip(new Tooltip(NeoText.get("lute.loadAFriendSChallengeCodeFrom")));
        Button rankingCoverage=button(NeoText.get("lute.aiRankingsMayBeIncompleteCheck"),false);
        rankingCoverage.setId("lute-ranking-coverage");
        rankingCoverage.setTooltip(new Tooltip(NeoText.get("lute.someExpansionsMayLackForgeLimitedRankings")));
        rankingCoverage.setOnAction(e->showRankingCoverage());
        var configRow=new FlowPane(8,8,head,new VBox(3,caption(NeoText.get("lute.eventName")),eventName),new VBox(3,caption(NeoText.get("lute.setupPreset")),presetBox),loadPreset,savePreset,deletePreset,resetDefaults,copyChallenge,pasteChallenge,rankingCoverage);
        configRow.setAlignment(Pos.CENTER_LEFT);
        configRow.getStyleClass().add("lute-panel");
        configRow.setPadding(new Insets(12)); configRow.setMaxWidth(Double.MAX_VALUE);
        buildStockPanel();
        options.getChildren().addAll(configRow,columns,stockPanel,rewardPanel);
        options.setPadding(new Insets(UiScale.px(12), UiScale.px(22), 10, UiScale.px(22)));
        options.setFillWidth(true);
        final ScrollPane scroll = new ScrollPane(options);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        arrangeSetupColumns(columns,left,middle,right,UiScale.px(1200));
        scroll.viewportBoundsProperty().addListener((o,a,b)->{
            double available=b.getWidth()-options.getPadding().getLeft()-options.getPadding().getRight();
            arrangeSetupColumns(columns,left,middle,right,available);
        });
        scroll.setId("lute-setup-scroll");
        setCenter(scroll);

        status.setWrapText(true);
        status.setMaxWidth(Double.MAX_VALUE);
        selectionStatus.setWrapText(true);
        total.setStyle("-fx-font-size: 1.3em; -fx-font-weight: bold; -fx-text-fill: #75c7e8;");
        generate.setId("lute-generate");
        generate.setOnAction(e -> {
            try {
                var config=configuration();
                String name=eventName.getText().strip();
                if(name.isEmpty()||name.length()>80||name.codePoints().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException(NeoText.get("lute.enterAnEventNameOf180"));
                setBusy(true, NeoText.get("lute.generatingCardPoolsAndAiDecks"));
                actions.generate(name,config);
            } catch (RuntimeException ex) { setBusy(false, ex.getMessage()); }
        });
        back.setOnAction(e -> actions.back());
        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        final HBox buttons = new HBox(10, gap, back, generate);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        final VBox footer = new VBox(8, status, buttons);
        footer.setPadding(new Insets(8, 28, 20, 28));
        setBottom(footer);

        // This is a setup draft, not a playable event until the user selects sets.
        Runnable resetForm=()->{
            resetNewEvent();
            rewardPanel.setExpanded(true);
            presetBox.getSelectionModel().clearSelection();
        };
        resetForm.run();
        resetDefaults.setOnAction(e->resetForm.run());
        copyChallenge.disableProperty().bind(generate.disableProperty());
        copyChallenge.setOnAction(e->{
            try{
                var config=configuration();
                var content=new javafx.scene.input.ClipboardContent();content.putString(LuteChallengeCode.encode(config));
                if(!javafx.scene.input.Clipboard.getSystemClipboard().setContent(content))throw new IllegalStateException(NeoText.get("lute.clipboardUnavailable2"));
                status.setText(NeoText.get("lute.challenge")+LuteChallengeCode.id(config)+NeoText.get("lute.copiedShareTheCodeWithAFriend"));
            }catch(Exception ex){status.setText(NeoText.get("lute.challengeNotCopied")+ex.getMessage());}
        });
        pasteChallenge.setOnAction(e->{
            LuteEventOptions prior=null;try{prior=configuration();}catch(Exception ignored){}
            boolean applying=false;
            try{
                var config=LuteChallengeCode.decode(javafx.scene.input.Clipboard.getSystemClipboard().getString());
                if(!editionCodes.containsAll(config.pool().sets()))throw new IllegalArgumentException(NeoText.get("lute.aRequiredExpansionIsNotInstalledOr"));
                applying=true;apply(config);
                if(!config.equals(configuration()))throw new IllegalArgumentException(NeoText.get("lute.thisInstallationCannotReproduceTheseSettingsExactly"));
                presetBox.getSelectionModel().clearSelection();
                status.setText(NeoText.get("lute.challenge")+LuteChallengeCode.id(config)+NeoText.get("lute.loadedReviewSettingsThenGenerateOrSave"));
            }catch(Exception ex){
                if(applying){
                    if(prior!=null)apply(prior);
                    else resetForm.run();
                }
                status.setText(NeoText.get("lute.challengeNotLoaded")+ex.getMessage());
            }
        });
        loadPreset.disableProperty().bind(presetBox.valueProperty().isNull());
        deletePreset.disableProperty().bind(javafx.beans.binding.Bindings.createBooleanBinding(
                ()->presetBox.getValue()==null||"last".equals(presetBox.getValue().id()),presetBox.valueProperty()));
        loadPreset.setOnAction(e->{var p=presetBox.getValue();if(p!=null) apply(p.options());});
        savePreset.setOnAction(e->{
            try{
                var config=configuration();
                var dialog=new TextInputDialog(NeoText.get("lute.mySettings"));dialog.setTitle(NeoText.get("lute.saveLUTEPreset"));dialog.setHeaderText(NeoText.get("lute.nameThisSetupPreset"));
                var name=dialog.showAndWait().orElse(null);if(name==null)return;
                var saved=presets.create(name,config);reloadPresets();presetBox.setValue(saved);status.setText(NeoText.get("lute.savedPreset")+saved.name());
            }catch(Exception ex){status.setText(NeoText.get("lute.presetNotSaved")+ex.getMessage());}
        });
        deletePreset.setOnAction(e->{
            var p=presetBox.getValue();if(p==null||"last".equals(p.id()))return;
            if(new Alert(Alert.AlertType.CONFIRMATION,NeoText.get("lute.deletePreset2")+p.name()+NeoText.get("lute.existingTournamentsAreUnaffected"),
                    ButtonType.CANCEL,ButtonType.OK).showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;
            try{presets.delete(p);reloadPresets();status.setText(NeoText.get("lute.presetDeleted"));}catch(Exception ex){status.setText(ex.getMessage());}
        });
        reloadPresets();
        try{
            var last=presets.last();
            if(last!=null){apply(last.options());presetBox.setValue(last);}
        }catch(Exception ex){status.setText(NeoText.get("lute.previousSettingsCouldNotBeLoadedSaved"));}
    }

    private void resetNewEvent(){
        updating=true;
        try {
            customPool.setSelected(true); sealedPool.setSelected(false);
            mode=Mode.PICK;
            modeGroup.getToggles().stream().filter(t->t.getUserData()==Mode.PICK).findFirst().ifPresent(modeGroup::selectToggle);
            picked.clear(); pickedQuantities.clear(); openingChosen.clear(); openingDisplayed=List.of();
            humanSet.getItems().clear(); everyone.setSelected(true); humanChooses.setSelected(false);
            addQuantity.getValueFactory().setValue(1); randomAmount.getValueFactory().setValue(1);
            if(editionCodes.contains("TRK"))pick.setValue("TRK");
            shared.setSelected(true); restrictOpening.setSelected(true);
            recycle.setSelected(true); protect.setSelected(true);
            limitEnabled.setSelected(true); collectionMaximum.setText("60");
            deckSize.setValue(40); excludeBasics.setSelected(true);
            lockAiColors.setSelected(false); humanColors.setMask(0); setRivalPalette(LuteColorPlan.UNRESTRICTED);
            var amounts=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
            var chances=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
            for(var r:LutePools.Rarity.values()){
                int n=switch(r){case MYTHIC->1;case RARE->2;case UNCOMMON->3;case COMMON->4;};
                amounts.put(r,n); chances.put(r,n*10);
                quantities.get(r).setText(n==1?"3":n==2?"9":"15");
                singletons.get(r).setSelected(false);
            }
            for(var box:aiChecks)box.setSelected("Hardest".equals(box.getUserData()));
            var swiss=new LuteTournament.Settings(LuteTournament.Format.SWISS,8,0,0,7,LuteMatchSeries.Format.BO1);
            event.apply(swiss,8,LuteSeries.Mode.IRONMAN,3);
            rewards.setShared(true); rewards.setAvailableSets(List.of());
            rewards.apply(swiss,new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(2,1),
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,amounts,
                new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                LuteRewardConfig.LootSource.ANTE_RANDOM,chances,amounts,0,false,true,
                java.util.Set.of(),Map.of(),false,LuteRewardConfig.AnteRollMode.RARITY_CHOICE),LuteSeries.Mode.IRONMAN);
            trading.setShared(true);
            int allStyles=0;
            for(var style:forge.neo.lute.LuteTradeStyle.values())allStyles|=style.bit;
            trading.apply(new LuteTradeConfig(true,1,2,3,LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                3,2,LuteTradeConfig.ReserveVisibility.VISIBLE,true,LuteTradeConfig.LimitPeriod.ROUND,allStyles));
        } finally {updating=false;}
        refresh();
    }

    private void expandPickedList(){
        var dialog=new Dialog<Void>();dialog.setTitle(NeoText.get("lute.selectedExpansions"));dialog.setResizable(true);
        if(getScene()!=null&&getScene().getWindow()!=null)dialog.initOwner(getScene().getWindow());
        var list=new ListView<String>(selected.getItems());list.setId("lute-picked");
        list.setCellFactory(selected.getCellFactory());list.setFixedCellSize(selected.getFixedCellSize());
        list.setPrefSize(UiScale.px(760),UiScale.px(450));list.getStyleClass().add("lute-collection-grid");
        var pane=dialog.getDialogPane();pane.getStyleClass().addAll("table-root","lute-screen");
        if(getScene()!=null)pane.getStylesheets().addAll(getScene().getStylesheets());
        pane.getStylesheets().addAll(getStylesheets());
        pane.setContent(list);pane.getButtonTypes().add(ButtonType.CLOSE);
        dialog.showAndWait();
    }

    private void buildStockPanel(){
        stockPanel.setId("lute-stock-availability");stockPanel.getStyleClass().add("lute-panel");stockPanel.setPadding(new Insets(UiScale.px(12)));
        // One header row: left heading, centered live stock result, right Details.
        // The result wraps in the available space rather than pushing controls out.
        stockNotice.setId("lute-stock-notice");stockNotice.setMinWidth(0);stockNotice.setMaxWidth(Double.MAX_VALUE);
        stockNotice.setAlignment(Pos.CENTER);stockNotice.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var stockTitle=heading(NeoText.get("lute.stockAvailability"));stockTitle.setMinWidth(Region.USE_PREF_SIZE);
        stockDetails.setMinWidth(Region.USE_PREF_SIZE);
        var header=new HBox(UiScale.px(10),stockTitle,stockNotice,stockDetails);
        header.setId("lute-stock-header");HBox.setHgrow(stockNotice,Priority.ALWAYS);header.setAlignment(Pos.CENTER_LEFT);
        var row=new GridPane();row.setHgap(UiScale.px(8));row.setVgap(UiScale.px(6));
        int i=0;String[] colors={"#eda06b","#e4c477","#b9cadc","#ece7de"};
        for(var rarity:LutePools.Rarity.values()){
            var name=heading(rarity.name().substring(0,1)+rarity.name().substring(1).toLowerCase(java.util.Locale.ROOT));
            name.setStyle("-fx-text-fill: "+colors[i]+"; -fx-font-weight: bold;");
            var amount=heading("—");amount.setWrapText(true);var detail=caption("");detail.setMinHeight(UiScale.px(16));
            stockHeadline.put(rarity,amount);stockDetail.put(rarity,detail);
            var tile=new VBox(4,name,amount,detail);tile.setId("lute-stock-"+rarity.name().toLowerCase(java.util.Locale.ROOT));tile.setMinWidth(0);tile.setMaxWidth(Double.MAX_VALUE);
            tile.setStyle("-fx-background-color: #111923; -fx-background-radius: 5; -fx-border-color: #37424e; -fx-border-radius: 5; -fx-padding: 8;");
            row.add(tile,i++,0);
        }
        // Keep two-by-two cards on narrow windows, all four across on desktop.
        var tiles=List.copyOf(row.getChildren());java.util.function.IntConsumer arrange=n->{
            if(java.util.Objects.equals(row.getUserData(),n))return;row.setUserData(n);row.getChildren().clear();row.getColumnConstraints().clear();
            for(int k=0;k<n;k++){var col=new ColumnConstraints();col.setPercentWidth(100.0/n);col.setMinWidth(0);col.setHgrow(Priority.ALWAYS);row.getColumnConstraints().add(col);}
            for(int k=0;k<tiles.size();k++)row.add(tiles.get(k),k%n,k/n);
        };
        arrange.accept(4);stockPanel.widthProperty().addListener((o,a,b)->arrange.accept(b.doubleValue()<UiScale.px(700)?2:4));
        stockDetails.setId("lute-stock-details");stockDetails.selectedProperty().addListener((o,a,b)->show(supplyStatus,b));
        show(supplyStatus,false);
        stockProtection.textProperty().addListener((o,a,b)->show(stockProtection,b!=null&&!b.isBlank()));show(stockProtection,false);
        stockPanel.getChildren().addAll(header,row,stockProtection,supplyStatus);
        resetStock();show(stockPanel,false);
    }
    private void resetStock(){
        stockNotice.setText(NeoText.get("lute.checkingSelectedStock"));stockNotice.setStyle("-fx-text-fill: #aeb9c3;");
        stockProtection.setText("");supplyStatus.setText("");
        for(var rarity:LutePools.Rarity.values()){stockHeadline.get(rarity).setText("—");stockHeadline.get(rarity).setStyle("-fx-font-weight: bold;");stockDetail.get(rarity).setText("");}
    }
    private void displayStock(LutePools.Rarity r,forge.neo.lute.LuteSharedStock.Capacity c,long opening,boolean restricted,
            boolean protect,boolean singleton,int budget,Integer held,boolean allocationOK){
        var amount=stockHeadline.get(r);var detail=stockDetail.get(r);
        amount.setText(c.requested()+NeoText.get("lute.required")+c.available()+NeoText.get("lute.available3"));
        boolean shortfall=!c.fits()||opening<c.requested();
        var lines=new ArrayList<String>();
        if(restricted)lines.add(opening+NeoText.get("lute.openingCopies")+(opening<c.requested()?" · "+(c.requested()-opening)+NeoText.get("lute.openingShort"):""));
        if(c.surplus()<0)lines.add((-c.surplus())+NeoText.get("lute.short2"));else lines.add(c.surplus()+NeoText.get("lute.leftAfterOpening"));
        if(!c.personalLimitFits())lines.add(NeoText.get("lute.singletonTooRestrictive"));
        if(protect){
            if(!singleton){long free=c.surplus()-budget;lines.add(budget+NeoText.get("lute.protected")+(free<0?(-free)+NeoText.get("lute.short2"):free+NeoText.get("lute.free")));shortfall|=free<0;}
            else if(allocationOK&&held!=null)lines.add(NeoText.get("lute.atLeast")+held+NeoText.get("lute.protected2")+budget+NeoText.get("lute.wholeNames"));
            else if(budget>0)lines.add(budget+NeoText.get("lute.wholeNamesRequired"));
        }
        detail.setText(String.join(" · ",lines));amount.setStyle("-fx-font-weight: bold;"+(shortfall?" -fx-text-fill: #f3a3a3;":""));
    }

    private void reloadPresets() {
        try {
            var items=new ArrayList<LutePresetStore.Preset>();
            try {var last=presets.last();if(last!=null)items.add(last);} catch(Exception ex){status.setText(NeoText.get("lute.previousSettingsCouldNotBeLoaded"));}
            items.addAll(presets.named());presetBox.getItems().setAll(items);
        }catch(Exception ex){status.setText(NeoText.get("lute.cannotListPresets")+ex.getMessage());}
    }
    public LuteEventOptions configuration() {
        if(generate.isDisabled()&&!busy) throw new IllegalArgumentException(NeoText.get("lute.checkTheStartingPoolAndAiSettings"));
        if(sealedPool.isSelected()){
            var packs=boosterSelector.packs();
            var settings=LuteSealedPool.settings(new ArrayList<>(packs.keySet()),packs,deckSize.getValue());
            var t=event.settings();
            return new LuteEventOptions(settings,players.getValue(),t,rewards.settings(t),trading.settings(),selectedProfiles(),event.progression(),0,collectionLimit(),false,false,event.qualifyingPlaces());
        }
        var settings=new LutePools.Settings(allowed,shared.isSelected()||everyone.isSelected()?LutePools.Distribution.EVERYONE_RANDOM:LutePools.Distribution.HUMAN_CHOOSES,
                shared.isSelected()?allowed.get(0):humanSet.getValue(),rules(),true,deckSize.getValue(),colorPlan(),mixedQuantities(),shared.isSelected(),Map.of(),startingSelection());
        var t=event.settings();
        return new LuteEventOptions(settings,players.getValue(),t,rewards.settings(t),trading.settings(),selectedProfiles(),event.progression(),shared.isSelected()?largestExpansionQuantity():0,collectionLimit(),shared.isSelected()&&recycle.isSelected(),shared.isSelected()&&protect.isSelected()&&rewards.reinforcementEnabled(),event.qualifyingPlaces());
    }
    public void apply(LuteEventOptions config) {
        updating=true;
        try {
            sealedPool.setSelected(config.pool().sealed());customPool.setSelected(!config.pool().sealed());
            if(config.pool().sealed()){boosterSelector.restore(config.pool().boosterPacks());restrictOpening.setSelected(false);openingChosen.clear();openingDisplayed=List.of();}
            mode=Mode.PICK;
            modeGroup.getToggles().stream().filter(t->t.getUserData()==Mode.PICK).findFirst().ifPresent(modeGroup::selectToggle);
            if(!config.pool().sealed()){
            picked.clear();picked.addAll(config.pool().sets());pickedQuantities.clear();
            // Loading settings starts a new event. Translate old uniform copies to each individual edition.
            picked.forEach(code->pickedQuantities.put(code,config.pool().expansionQuantities().getOrDefault(code,Math.max(1,config.sharedCopies()))));
            shared.setSelected(config.sharedCopies()>0);
            restrictOpening.setSelected(config.pool().restrictedOpening());
            openingChosen.clear();for(String code:config.pool().sets())openingChosen.put(code,config.pool().restrictedOpening()?config.pool().openingQuantity(code):pickedQuantities.getOrDefault(code,1));openingDisplayed=List.of();
            recycle.setSelected(config.sharedCopies()==0||config.recycleEliminated());
            protect.setSelected(config.sharedCopies()==0||config.protectReinforcements());
            limitEnabled.setSelected(config.collectionLimit().enabled());collectionMaximum.setText(Integer.toString(config.collectionLimit().enabled()?config.collectionLimit().maximum():100));
            for(var rarity:LutePools.Rarity.values()) {
                quantities.get(rarity).setText(Integer.toString(config.pool().rules().get(rarity).quantity()));
                singletons.get(rarity).setSelected(config.pool().rules().get(rarity).singleton());
            }
            everyone.setSelected(config.pool().distribution()==LutePools.Distribution.EVERYONE_RANDOM);
            humanChooses.setSelected(!everyone.isSelected());
            humanSet.getItems().setAll(picked);humanSet.setValue(config.pool().humanSet());
            var colors=config.pool().colors();lockAiColors.setSelected(colors.lockAi());
            humanColors.setMask(colors.human()==LuteColorPlan.UNRESTRICTED?0:colors.human());setRivalPalette(colors.ai());
            }
            limitEnabled.setSelected(config.collectionLimit().enabled());collectionMaximum.setText(Integer.toString(config.collectionLimit().enabled()?config.collectionLimit().maximum():100));
            int savedMinimum=config.pool().deckSize();
            deckSize.getItems().setAll(40,50,60,70,80,90,100);
            if(!deckSize.getItems().contains(savedMinimum)){
                deckSize.getItems().add(savedMinimum);
                deckSize.getItems().sort(Integer::compareTo);
            }
            deckSize.setValue(savedMinimum);
            event.apply(config.tournament(),config.players(),config.progression(),config.qualifyingPlaces());
            rewards.setAvailableSets(config.pool().sets());rewards.apply(event.settings(),config.rewards(),event.progression());trading.apply(config.trading());
            for(var check:aiChecks)check.setSelected(config.aiProfiles().contains(check.getUserData()));
        } finally { updating=false; }
        refresh();
    }

    private void adjustPickedQuantity(String code,int delta){
        if(updating||code==null)return;
        int prior=picked.contains(code)?pickedQuantities.getOrDefault(code,1):0;
        int next=prior+delta;
        if(next>8){status.setText(NeoText.get("lute.maximumEightCopiesOfAnExpansion"));return;}
        if(next<=0){
            picked.remove(code);pickedQuantities.remove(code);
        }else{
            if(!picked.contains(code))picked.add(code);
            pickedQuantities.put(code,next);
        }
        refresh();
    }
    private Map<String,Integer> startingSelection(){
        if(!shared.isSelected()||!restrictOpening.isSelected())return Map.of();
        var selected=new LinkedHashMap<String,Integer>();
        for(String code:allowed){int n=openingChosen.getOrDefault(code,0);if(n>0)selected.put(code,n);}
        if(selected.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.chooseAtLeastOneOpeningExpansionCopy"));
        return selected.equals(mixedQuantities())?Map.of():Map.copyOf(selected);
    }
    private void updateOpeningPanel(boolean finite){
        show(openingPanel,finite);
        if(!finite)return;
        boolean restricted=restrictOpening.isSelected();
        show(openingScroll,restricted);
        if(!restricted){openingSummary.setText(NeoText.get("lute.allExpansionCopies"));return;}
        var full=mixedQuantities();
        openingChosen.keySet().retainAll(allowed);
        for(String code:allowed)openingChosen.put(code,Math.min(full.get(code),openingChosen.getOrDefault(code,0)));
        if(!openingDisplayed.equals(allowed)||openingList.getChildren().isEmpty()){
            openingDisplayed=List.copyOf(allowed);openingList.getChildren().clear();openingCounts.clear();openingMinus.clear();openingPlus.clear();
            for(String code:allowed){
                var name=new Label(code);name.setTooltip(new Tooltip(editionNames.getOrDefault(code,code)));name.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(name,Priority.ALWAYS);
                var minus=new Button("−");var plus=new Button("+");var count=new Label();
                minus.setId("lute-opening-minus-"+code);plus.setId("lute-opening-plus-"+code);count.setId("lute-opening-count-"+code);
                minus.setAccessibleText(NeoText.get("lute.decreaseOpeningCopiesFor")+code);plus.setAccessibleText(NeoText.get("lute.increaseOpeningCopiesFor")+code);
                for(var b:List.of(minus,plus)){b.getStyleClass().add("lute-expansion-step");b.setMinSize(UiScale.px(26),UiScale.px(29));b.setPrefSize(UiScale.px(26),UiScale.px(29));}
                count.getStyleClass().add("lute-expansion-count");count.setMinWidth(UiScale.px(38));count.setAlignment(Pos.CENTER);
                var stepper=new HBox(0,minus,count,plus);stepper.getStyleClass().add("lute-expansion-stepper");stepper.setAlignment(Pos.CENTER);
                var row=new HBox(UiScale.px(5),name,stepper);row.setAlignment(Pos.CENTER_LEFT);row.setMinHeight(UiScale.px(36));row.setPrefHeight(UiScale.px(36));row.setMaxHeight(UiScale.px(36));
                minus.setOnAction(e->{openingChosen.put(code,Math.max(0,openingChosen.getOrDefault(code,0)-1));refresh();});
                plus.setOnAction(e->{openingChosen.put(code,Math.min(mixedQuantities().getOrDefault(code,0),openingChosen.getOrDefault(code,0)+1));refresh();});
                openingCounts.put(code,count);openingMinus.put(code,minus);openingPlus.put(code,plus);
                openingList.getChildren().add(row);
            }
        }
        for(String code:allowed){int n=openingChosen.getOrDefault(code,0),max=full.get(code);openingCounts.get(code).setText(n+"/"+max);openingMinus.get(code).setDisable(n==0);openingPlus.get(code).setDisable(n>=max);}
        double height=UiScale.px(Math.max(44,Math.min(4,allowed.size())*39+10));
        openingScroll.setPrefHeight(height);openingScroll.setMaxHeight(height);
        int count=openingChosen.values().stream().mapToInt(Integer::intValue).sum(),totalCopies=full.values().stream().mapToInt(Integer::intValue).sum();
        openingSummary.setText(count+" / "+totalCopies+NeoText.get("lute.openingCopies")+(count<totalCopies?NeoText.get("lute.othersStayInReserve"):""));
    }
    private int largestExpansionQuantity(){
        return mixedQuantities().values().stream().mapToInt(Integer::intValue).max().orElse(1);
    }
    private boolean repeatedExpansions(){return mode==Mode.PICK&&pickedQuantities.values().stream().anyMatch(q->q>1);}
    private Map<String,Integer> mixedQuantities(){
        if(!shared.isSelected())return Map.of();
        var result=new LinkedHashMap<String,Integer>();
        for(String set:allowed)result.put(set,mode==Mode.PICK?pickedQuantities.getOrDefault(set,1):1);
        return result;
    }
    private RadioButton modeButton(String name, Mode value) {
        RadioButton b = new RadioButton(name);
        b.setToggleGroup(modeGroup);b.getStyleClass().add("lute-setup-choice");
        b.setUserData(value);
        b.setSelected(value == mode);
        b.setOnAction(e -> { mode = value; refresh(); });
        return b;
    }
    private Map<LutePools.Rarity, LutePools.Rule> rules() {
        Map<LutePools.Rarity, LutePools.Rule> result = new EnumMap<>(LutePools.Rarity.class);
        for (var rarity : LutePools.Rarity.values()) {
            String text = quantities.get(rarity).getText();
            if (text == null || text.isBlank()) throw new IllegalArgumentException(NeoText.get("lute.enterAllRarityQuantities"));
            int n = Integer.parseInt(text);
            if (n > 250) throw new IllegalArgumentException(NeoText.get("lute.practiceLimit250CardsPerRarity"));
            result.put(rarity, new LutePools.Rule(n, singletons.get(rarity).isSelected()));
        }
        return result;
    }

    private List<String> selectedProfiles() {
        return aiChecks.stream().filter(CheckBox::isSelected).map(box -> (String) box.getUserData()).toList();
    }
    private LuteCollectionLimit collectionLimit(){
        return limitEnabled.isSelected()?new LuteCollectionLimit(Integer.parseInt(collectionMaximum.getText())):LuteCollectionLimit.UNLIMITED;
    }
    private void setRivalPalette(int choice){
        rivalPalette=choice;
        unrestrictedRivals.setSelected(choice==LuteColorPlan.UNRESTRICTED);
        balancedRivals.setSelected(choice==LuteColorPlan.BALANCED);
        threeColorRivals.setSelected(choice==LuteColorPlan.THREE_COLORS);
        mixedRivals.setSelected(choice==LuteColorPlan.TWO_OR_THREE);
        boolean legacy=choice==LuteColorPlan.SAME||choice>0;
        rivalColorSummary.setText(legacy?NeoText.get("lute.legacySavedAssignmentSelectAnOptionTo"):"");
        show(rivalColorSummary,legacy);
    }
    private LuteColorPlan colorPlan(){
        int human=humanColors.mask()==0?LuteColorPlan.UNRESTRICTED:humanColors.mask();
        return new LuteColorPlan(human,rivalPalette,rivalPalette!=LuteColorPlan.UNRESTRICTED&&lockAiColors.isSelected());
    }
    private static void arrangeSetupColumns(GridPane grid,VBox left,VBox middle,VBox right,double width){
        // Three full-size panels on desktops, two on medium windows, stacked on narrow ones.
        int count=width>=UiScale.px(1200)?3:width>=UiScale.px(760)?2:1;
        if(java.util.Objects.equals(grid.getUserData(),count))return;
        grid.setUserData(count);grid.getChildren().clear();grid.getColumnConstraints().clear();
        for(int i=0;i<count;i++){
            var c=new ColumnConstraints();c.setPercentWidth(count==3?(i==0?34:33):100.0/count);
            c.setHgrow(Priority.ALWAYS);c.setMinWidth(0);grid.getColumnConstraints().add(c);
        }
        if(count==3){grid.add(left,0,0);grid.add(middle,1,0);grid.add(right,2,0);}
        else if(count==2){grid.add(left,0,0,1,2);grid.add(middle,1,0);grid.add(right,1,1);}
        else{grid.add(left,0,0);grid.add(middle,0,1);grid.add(right,0,2);}
        for(var panel:List.of(left,middle,right)){
            GridPane.setValignment(panel,javafx.geometry.VPos.TOP);GridPane.setFillHeight(panel,count==3);
        }
    }
    private void refresh() {
        if (updating || busy || quantities.size() != 4 || event==null || rewards==null || trading==null) return;
        updating = true;
        boolean stockComputed=false;
        try {
            boolean sealed=sealedPool.isSelected();
            show(customExpansionPanel,!sealed);show(customPoolPanel,!sealed);show(boosterPanel,sealed);show(sealedSummary,sealed);
            if(sealed){show(openingPanel,false);show(stockPanel,false);refreshSealed();return;}
            show(pickPanel,mode==Mode.PICK);show(pickedDetails,mode==Mode.PICK);show(randomControls,mode==Mode.PICK);
            boolean battle=LuteBattleRoyal.enabled(event.settings());
            if(battle){
                if(rivalPalette==LuteColorPlan.UNRESTRICTED)setRivalPalette(LuteColorPlan.BALANCED);
                lockAiColors.setSelected(true);if(shared.isSelected())recycle.setSelected(true);
            }else if(rivalPalette==LuteColorPlan.UNRESTRICTED)lockAiColors.setSelected(false);
            unrestrictedRivals.setDisable(battle);lockAiColors.setDisable(battle||rivalPalette==LuteColorPlan.UNRESTRICTED);recycle.setDisable(battle);
            boolean paletteSelected=humanColors.mask()!=0;
            humanColorSummary.setText(paletteSelected?LuteColorPlan.label(humanColors.mask()):
                    battle?NeoText.get("lute.chooseAtLeastOneColorForBattle"):NeoText.get("lute.unrestricted"));
            show(rangePanel, mode == Mode.RANGE);
            Map<LutePools.Rarity, LutePools.Rule> rules = rules();
            int n = rules.values().stream().mapToInt(LutePools.Rule::quantity).sum();
            total.setText(n + NeoText.get("lute.cardsPerPlayer"));
            boolean practice=event.settings()==null;
            boolean repeated=repeatedExpansions();
            shared.setDisable(practice||repeated);
            limitEnabled.setDisable(practice);
            if(practice)limitEnabled.setSelected(false);
            if(practice)shared.setSelected(false);
            else if(repeated)shared.setSelected(true);
            boolean finite=shared.isSelected();
            if(battle&&finite)recycle.setSelected(true);
            show(sharedOptions,finite);show(stockPanel,finite);if(finite)resetStock();show(distributionPanel,!finite);show(distributionTitle,!finite);
            rewards.setShared(finite);trading.setShared(finite);
            protect.setDisable(!finite||!rewards.reinforcementEnabled());
            participantNote.setText(finite?NeoText.get("lute.eachParticipantDrawsEqualRarityQuantitiesFrom"):NeoText.get("lute.eachParticipantReceivesTheSameRarityQuantities"));
            eligible = finite?choices.sharedEligible():choices.eligible(rules, excludeBasics.isSelected());
            replaceItems(pick, editionCodes, pick.getValue()==null&&editionCodes.contains("FIN")?"FIN":pick.getValue());
            random.setDisable(eligible.isEmpty());
            int max = Math.max(1, eligible.size());
            int old = randomAmount.getValue();
            // Keep the requested random set count while adjusting eligibility.
            randomAmount.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, max, Math.min(max, old)));
            if(!selected.getItems().equals(picked))selected.getItems().setAll(picked);
            selected.setPrefHeight(UiScale.px(Math.max(50,Math.min(4,picked.size())*43+10)));
            expandPicked.setDisable(picked.isEmpty());
            pickedRevision.set(pickedRevision.get()+1);
            allowed = switch (mode) {
                case ALL -> eligible;
                case RANGE -> choices.range(from.getValue(), to.getValue(), eligible);
                case PICK -> List.copyOf(picked);
            };
            rewards.setAvailableSets(allowed);
            updateOpeningPanel(finite);
            int setCopies=mode==Mode.PICK?pickedQuantities.values().stream().mapToInt(Integer::intValue).sum():allowed.size();
            expansionCount.setText(setCopies+(setCopies==1?NeoText.get("lute.set"):NeoText.get("lute.sets"))); // retained for compatibility with existing UI checks
            show(expansionCount,mode!=Mode.PICK);
            pickedSummary.setText(picked.size()+" "+(picked.size()==1?NeoText.get("lute.set2"):NeoText.get("lute.sets2"))+" · "+setCopies+" "+(setCopies==1?NeoText.get("lute.copy"):NeoText.get("lute.copies2"))+(picked.size()>4?NeoText.get("lute.4Visible"):""));
            // Opening stock is independent of valid rewards. Keep the counts
            // useful while a player edits or has not yet chosen reward expansions.
            String invalid = null;
            LuteRewardConfig rewardConfig=null;
            String rewardProblem=null;
            try{rewardConfig=rewards.settings(event.settings());}
            catch(IllegalArgumentException ex){rewardProblem=java.util.Objects.toString(ex.getMessage(),NeoText.get("lute.checkRewardSettings"));}
            show(selectionStatus,!finite);
            if(finite){
                if(!allowed.isEmpty()){
                    var lines=new ArrayList<String>();
                    boolean protectionRequested=protect.isSelected()&&rewards.reinforcementEnabled();
                    boolean protectedEvent=protectionRequested&&rewardConfig!=null;
                    var budget=protectedEvent?LuteReinforcementReserve.amounts(event.settings(),rewardConfig,event.progression())
                            :LuteReinforcementReserve.zero();
                    var previewSettings=new LutePools.Settings(allowed,LutePools.Distribution.EVERYONE_RANDOM,allowed.get(0),rules,true,deckSize.getValue(),colorPlan(),mixedQuantities(),true,Map.of(),startingSelection());
                    var preview=choices.mixedPreview(previewSettings,players.getValue(),largestExpansionQuantity(),budget);
                    var caps=preview.capacities();
                    if(preview.problem()!=null){invalid=preview.problem();lines.add(preview.problem());}
                    if(protectedEvent){
                        int packs=LuteReinforcementReserve.packs(event.settings(),rewardConfig,event.progression());
                        int first=LuteReinforcementReserve.firstRoundPacks(event.settings(),rewardConfig,event.progression());
                        if(invalid==null){var scopeProblem=choices.scopedProtectionProblem(previewSettings,players.getValue(),largestExpansionQuantity(),rewardConfig,packs);if(scopeProblem!=null){invalid=scopeProblem;lines.add(scopeProblem);}}
                        lines.add(NeoText.get("lute.protectUpTo")+packs+NeoText.get("lute.recoveryPacks")+first+NeoText.get("lute.possibleInRound1"));
                        stockProtection.setText(NeoText.get("lute.openingProtectionUpTo")+packs+NeoText.get("lute.grants")+first+NeoText.get("lute.possibleInRound1"));
                    }
                    for(var rarity:LutePools.Rarity.values()){
                        var c=caps.get(rarity);
                        lines.add(rarity.name()+": "+c.requested()+NeoText.get("lute.needed")+c.available()+NeoText.get("lute.available4")+
                                (previewSettings.restrictedOpening()?preview.openingCopies().get(rarity)+NeoText.get("lute.opening2"):"")+(c.surplus()<0?(-c.surplus())+NeoText.get("lute.short2"):c.surplus()+NeoText.get("lute.leftInReserve"))+
                                (!c.personalLimitFits()?NeoText.get("lute.personalSingletonTooRestrictive"):""));
                        if(protectedEvent){
                            boolean singleton=rules.get(rarity).singleton();
                            if(!singleton){
                                int hold=budget.get(rarity);long free=c.surplus()-hold;
                                lines.add("    "+hold+NeoText.get("lute.protected3")+(free<0?" · "+(-free)+NeoText.get("lute.short2"):" · "+free+NeoText.get("lute.freeForOtherRewards")));
                            }else if(preview.problem()==null){
                                int hold=preview.protectedCopies().getOrDefault(rarity,0);
                                lines.add(NeoText.get("lute.atLeast2")+hold+NeoText.get("lute.protected2")+budget.get(rarity)+NeoText.get("lute.wholeNames"));
                            }
                        }
                        displayStock(rarity,c,preview.openingCopies().get(rarity),previewSettings.restrictedOpening(),protectedEvent,rules.get(rarity).singleton(),budget.get(rarity),preview.protectedCopies().get(rarity),preview.problem()==null);
                        if(!c.fits()&&invalid==null)invalid=NeoText.get("lute.shared2")+rarity.name().toLowerCase(java.util.Locale.ROOT)+NeoText.get("lute.stockIsInsufficientAddExpansionsOrAdjust");
                    }
                    stockComputed=true;
                    if(protectedEvent)lines.add(NeoText.get("lute.protectionUsesNamesWithOnePrintedRarity"));
                    if(protectionRequested&&!protectedEvent){
                        stockProtection.setText(NeoText.get("lute.protectionPending")+rewardProblem+NeoText.get("lute.openingCountsShownWithoutProtectedStock"));
                        lines.add(stockProtection.getText());
                    }
                    if(invalid==null)lines.add(0,NeoText.get("lute.unusedCardsAfterDealing")+caps.values().stream().mapToLong(c->c.surplus()).sum());
                    supplyStatus.setText(String.join("\n",lines));
                    stockNotice.setText(invalid!=null?invalid:protectionRequested&&!protectedEvent?NeoText.get("lute.openingStockOnlyFixRewardSettingsTo"):
                            NeoText.get("lute.stockReady")+caps.values().stream().mapToLong(c->c.surplus()).sum()+NeoText.get("lute.unusedAfterOpening"));
                    stockNotice.setStyle(invalid==null&&(!protectionRequested||protectedEvent)?"-fx-text-fill: #75c7e8; -fx-font-weight: bold;":"-fx-text-fill: #f3a3a3; -fx-font-weight: bold;");
                }else {supplyStatus.setText(NeoText.get("lute.chooseAtLeastOneExpansion"));stockNotice.setText(supplyStatus.getText());}
            }else{
                for (String code : allowed) {
                    String problem = choices.problem(code, rules, excludeBasics.isSelected());
                    if (problem != null) { invalid = problem; break; }
                }
                selectionStatus.setText(eligible.size()+NeoText.get("lute.of")+editionCodes.size()+NeoText.get("lute.setsSatisfyTheseRarityRules"));
            }
            distributionPanel.setDisable(allowed.size() < 2);
            replaceItems(humanSet, allowed, humanSet.getValue());
            humanSet.setDisable(allowed.size() < 2 || everyone.isSelected());
            if(colorPlan().enabled()&&!allowed.isEmpty()&&n>0){
                var colors=colorPlan();
                String detail=colors.roster(players.getValue());
                if(invalid==null){
                    var settings=new LutePools.Settings(allowed,finite||everyone.isSelected()?LutePools.Distribution.EVERYONE_RANDOM:LutePools.Distribution.HUMAN_CHOOSES,
                            finite?allowed.get(0):humanSet.getValue(),rules,true,deckSize.getValue(),colors);
                    var budget=finite&&protect.isSelected()&&rewards.reinforcementEnabled()&&rewardConfig!=null
                            ?LuteReinforcementReserve.amounts(event.settings(),rewardConfig,event.progression()):LuteReinforcementReserve.zero();
                    String problem=mixedQuantities().isEmpty()?choices.colorProblem(settings,players.getValue(),0,budget):null;
                    if(problem!=null){invalid=problem+NeoText.get("lute.addSetsAdjustColorsQuantitiesCopiesOr");detail+="\n"+problem;}
                    else detail+=NeoText.get("lute.nopeningAllocationVerifiedAtLeast")+forge.neo.lute.LuteDeckBuilder.nonlandTarget(deckSize.getValue())+NeoText.get("lute.nonlandsPerPlayer");
                }
                colorStatus.setText(detail);
            }else colorStatus.setText("");
            if(practice&&repeated)invalid=NeoText.get("lute.chooseATournamentFormatMultipleCopiesOf");
            if (n == 0) invalid = NeoText.get("lute.chooseAtLeastOneCard");
            if (deckSize.getValue()!=null && deckSize.getValue()>40 && n<forge.neo.lute.LuteDeckBuilder.nonlandTarget(deckSize.getValue()))
                invalid=NeoText.get("lute.increaseTheStartingPoolToSupportThe");
            if (allowed.isEmpty()) invalid = NeoText.get("lute.chooseAtLeastOneEligibleExpansion");
            if (!finite && allowed.size() == 1) selectionStatus.setText(selectionStatus.getText()
                    + NeoText.get("lute.everyoneUses") + editionNames.getOrDefault(allowed.get(0), allowed.get(0)));
            if (selectedProfiles().isEmpty()) invalid = NeoText.get("lute.selectAtLeastOneAiProfile");
            if(limitEnabled.isSelected()){
                int maximum=collectionLimit().maximum(),minimum=Math.max(n,deckSize.getValue());
                if(maximum<minimum)invalid=NeoText.get("lute.collectionLimitMustBeAtLeast")+minimum+NeoText.get("lute.startingAllocationOrMinimumDeckSize");
            }
            if(battle&&!paletteSelected)invalid=NeoText.get("lute.chooseAtLeastOneStartingColorFor");
            // Invalid reward settings must still block event creation, even
            // though their unavailable protection budget no longer hides stock.
            if(rewardProblem!=null)invalid=rewardProblem;
            if(battle&&invalid==null){
                var configPool=new LutePools.Settings(allowed,finite||everyone.isSelected()?LutePools.Distribution.EVERYONE_RANDOM:LutePools.Distribution.HUMAN_CHOOSES,
                        finite?allowed.get(0):humanSet.getValue(),rules,true,deckSize.getValue(),colorPlan());
                LuteBattleRoyal.validate(event.settings(),configPool,rewardConfig,event.progression(),finite,finite&&recycle.isSelected());
            }
            generate.setDisable(invalid != null);
            status.setText(invalid == null ? "" : invalid);
        } catch (RuntimeException ex) {
            generate.setDisable(true); status.setText(ex.getMessage());if(stockPanel.isManaged()){if(!stockComputed)resetStock();stockNotice.setText(java.util.Objects.toString(ex.getMessage(),NeoText.get("lute.checkStockSettings")));stockNotice.setStyle("-fx-text-fill: #f3a3a3; -fx-font-weight: bold;");}
        } finally { updating = false; }
    }
    private void showRankingCoverage(){
        // Use the current selected catalogue, not remaining stock or opening-only
        // copies: trade/Ante/reward-only expansions matter as well.
        var codes=sealedPool.isSelected()?new ArrayList<>(boosterSelector.packs().keySet()):new ArrayList<>(allowed);
        var dialog=new Alert(Alert.AlertType.INFORMATION);
        dialog.setTitle(NeoText.get("lute.aiRankingCoverage"));dialog.setHeaderText(NeoText.get("lute.forgeLimitedRankingAvailability"));
        var area=new TextArea(NeoText.get("lute.checkingSelectedExpansions"));area.setEditable(false);area.setWrapText(true);
        area.setPrefColumnCount(74);area.setPrefRowCount(18);
        dialog.getDialogPane().setContent(area);
        // Native ranking caches are lazily initialized and not synchronized.
        // Stay on the setup thread; only the explicit check scans the catalogue.
        try{area.setText(forge.neo.lute.LuteRankingCoverage.inspect(codes).details());}
        catch(RuntimeException|LinkageError ex){area.setText(NeoText.get("lute.rankingCoverageCouldNotBeCheckedThis"));}
        dialog.showAndWait();
    }
    private void refreshSealed(){
        boolean practice=event.settings()==null;
        limitEnabled.setDisable(practice);if(practice)limitEnabled.setSelected(false);
        rewards.setShared(false);trading.setShared(false);
        rewards.setAvailableSets(new ArrayList<>(boosterSelector.packs().keySet()));
        int count=boosterSelector.count();
        sealedSummary.setText(NeoText.get("lute.standardForgeBoostersNoRarityOrColor"));
        participantNote.setText(NeoText.get("lute.independentBoosterPoolsNoGlobalStock"));
        String invalid=null;
        if(count<1)invalid=NeoText.get("lute.chooseAtLeastOneBooster");
        else if(!boosterSelector.available())invalid=NeoText.get("lute.removeExpansionsWithoutAnInstalledBoosterTemplate");
        else if(LuteBattleRoyal.enabled(event.settings()))invalid=NeoText.get("lute.genuineSealedUsesUnrestrictedPoolsChooseAnother");
        else if(selectedProfiles().isEmpty())invalid=NeoText.get("lute.selectAtLeastOneAiProfile");
        else if(collectionLimit().enabled()&&collectionLimit().maximum()<deckSize.getValue())invalid=NeoText.get("lute.collectionLimitMustSupportTheMinimumDeck");
        generate.setDisable(invalid!=null);
        status.setText(invalid==null?"":invalid);
    }
    private static boolean show(Node node, boolean show) {
        node.setVisible(show); node.setManaged(show); return show;
    }
    private static void replaceItems(ComboBox<String> box, List<String> items, String preferred) {
        if (!box.getItems().equals(items)) box.getItems().setAll(items);
        String next = preferred != null && items.contains(preferred) ? preferred
                : items.isEmpty() ? null : items.get(0);
        if (!java.util.Objects.equals(box.getValue(), next)) box.setValue(next);
    }

    public void setBusy(boolean busy, String message) {
        this.busy = busy;
        options.setDisable(busy); back.setDisable(busy); generate.setDisable(busy);
        if (!busy) refresh();
        if (message != null) status.setText(message);
    }

    private static Label caption(String s) { Label l = new Label(s); l.getStyleClass().add("caption"); l.setWrapText(true); return l; }
    private static Label subtitle(String s) { Label l = new Label(s); l.getStyleClass().add("home-subtitle"); return l; }
    private static Label title(String s) { Label l = new Label(s); l.getStyleClass().add("home-title"); return l; }
    private static Label heading(String s) { Label l = new Label(s); l.setStyle("-fx-font-size: 1.2em; -fx-font-weight: bold;"); return l; }
    private static Button button(String s, boolean primary) {
        Button b = new Button(s); b.getStyleClass().add(primary ? "btn-primary" : "btn-secondary"); return b;
    }
}
