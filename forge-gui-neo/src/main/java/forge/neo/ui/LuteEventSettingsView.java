package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** One read-only event rules view. */
public final class LuteEventSettingsView {
    private LuteEventSettingsView(){}
    public record Rules(LuteTournament.Settings tournament,LutePools.Settings pool,LuteRewardConfig rewards,
                        LuteTradeConfig trading,java.util.List<String> aiProfiles,LuteCollectionLimit collectionLimit,
                        boolean shared,int sharedCopies,boolean recycleEliminated,boolean protectReinforcements){
        public static Rules from(LuteEventOptions o){
            return new Rules(o.tournament(),o.pool(),o.rewards(),o.trading(),o.aiProfiles(),o.collectionLimit(),
                    o.sharedCopies()>0,o.sharedCopies(),o.recycleEliminated(),o.protectReinforcements());
        }
        public static Rules from(LutePracticeSession s){
            return new Rules(s.tournament().settings(),s.settings(),s.rewards(),s.tradeConfig(),s.aiProfiles(),
                    s.collectionLimit(),s.sharedStock(),s.sharedCopies(),s.recycleEliminated(),s.protectReinforcements());
        }
    }
    public static VBox create(Rules options,String progression,String openingColors,String ownSet,
                              double availableWidth,double availableHeight,Runnable closeAction){
        return create(options,progression,new SimpleStringProperty(openingColors),ownSet,
            availableWidth,availableHeight,NeoText.get("lute.readOnlyRulesCreateANewEvent"),NeoText.get("lute.close"),closeAction);
    }
    private static VBox create(Rules options,String progression,StringProperty openingColors,String ownSet,
                               double availableWidth,double availableHeight,String context,String closeText,Runnable closeAction){
        var t=options.tournament();var pool=options.pool();var r=options.rewards();var tr=options.trading();
        boolean shared=options.shared();
        var tournament=settingsCard("tournament",NeoText.get("lute.tournament3"));
        tournament.getChildren().addAll(
                settingsLine(NeoText.get("lute.format"),LuteEventLibrary.format(t)+" · "+t.players()+NeoText.get("lute.players")+t.matchFormat().name()),
                settingsLine(NeoText.get("lute.progression"),progression),
                settingsLine(NeoText.get("lute.limits"),(t.rounds()==0?NeoText.get("lute.bracket"):t.rounds()+NeoText.get("lute.rounds"))+" · "+limit(t.lossLimit())+NeoText.get("lute.losses2")+limit(t.winLimit())+NeoText.get("lute.wins")),
                settingsLine(NeoText.get("lute.minimumDeck"),pool.deckSize()+NeoText.get("lute.cards2")),
                settingsLine(NeoText.get("lute.aiProfiles"),String.join(", ",options.aiProfiles().stream().map(id -> NeoText.get("lute.ai." + id)).toList())),
                settingsLine(NeoText.get("lute.collectionLimit"),options.collectionLimit().maximum()==0?NeoText.get("lute.unlimited"):options.collectionLimit().maximum()+NeoText.get("lute.nonbasicCardsPerParticipant")));
        if(t.format()==LuteTournament.Format.ELIMINATION)tournament.getChildren().add(settingsLine(NeoText.get("lute.pairing"),t.fixedBracket()?NeoText.get("lute.fixedBracket"):NeoText.get("lute.reseeded")));
        if(t.format()==LuteTournament.Format.BATTLE_ROYAL)tournament.getChildren().add(settingsLine(NeoText.get("lute.survival"),LuteBattleRoyal.minimumSpells(pool)+NeoText.get("lute.playableSpellsRequired")));

        var starting=settingsCard("starting-pool",NeoText.get("lute.startingPool"));
        if(pool.sealed())starting.getChildren().add(settingsLine(NeoText.get("lute.sealedBoosters"),pool.packCount()+NeoText.get("lute.perParticipantRandomContents")));
        else {
            int total=pool.rules().values().stream().mapToInt(rule->rule.quantity()).sum();
            starting.getChildren().addAll(settingsLine(NeoText.get("lute.customPool"),total+NeoText.get("lute.cardsPerParticipant")),
                    settingsRarities(rarity->Integer.toString(pool.rules().get(rarity).quantity()),
                            rarity->pool.rules().get(rarity).singleton()?NeoText.get("lute.singleton2"):NeoText.get("lute.duplicates")));
        }
        var opening=settingsLine(NeoText.get("lute.openingColors"),openingColors.get());opening.setId("lute-settings-opening-colors");
        opening.textProperty().bind(javafx.beans.binding.Bindings.concat(NeoText.get("lute.openingColors2"),openingColors));
        starting.getChildren().addAll(
                opening,
                settingsLine(NeoText.get("lute.rivalDeckColors"),pool.colors().lockAi()?NeoText.get("lute.lockedThroughoutEventSeries"):NeoText.get("lute.unrestrictedAfterOpening")),
                settingsLine(NeoText.get("lute.openingExpansions"),pool.restrictedOpening()?String.join(", ",pool.openingLabels()):NeoText.get("lute.allSelectedExpansions")));

        var reserve=settingsCard("reserve",NeoText.get("lute.expansionsReserve"));
        var protection=settingsLine(NeoText.get("lute.openingDealProtection"),on(options.protectReinforcements()));
        protection.setId("lute-protected-reserve");
        reserve.getChildren().addAll(
                settingsLine(NeoText.get("lute.selectedSets"),String.join(", ",pool.expansionLabels())),
                settingsLine(NeoText.get("lute.distribution"),pool.sealed()?NeoText.get("lute.sameBoosterMixForAllParticipants"):shared?(pool.completeExpansions()?NeoText.get("lute.sharedFiniteStockCompleteSelectedExpansions"):NeoText.get("lute.sharedFiniteStock")+options.sharedCopies()+NeoText.get("lute.copiesPerNameLegacy")):pool.sets().size()==1?NeoText.get("lute.sameSetForEveryone"):pool.distribution()==LutePools.Distribution.EVERYONE_RANDOM?NeoText.get("lute.everyoneRandomized"):NeoText.get("lute.yourStartingSet")+pool.humanSet()+NeoText.get("lute.rivalsRandomized")),
                settingsLine(NeoText.get("lute.eliminationRecycling"),on(options.recycleEliminated())),protection);

        if(shared)reserve.getChildren().add(settingsLine(NeoText.get("lute.reserveVisibility"),tr.visibility()+NeoText.get("lute.sharedReserveInLobby")));
        reserve.getChildren().add(settingsText((pool.sealed()?NeoText.get("lute.ownSetAcquisitionsUseSelectedBoosterSets"):shared?NeoText.get("lute.acquisitionsUseRemainingSharedStock"):ownSet)+NeoText.get("lute.basicLandsExcludedFromAcquisitions")));

        var reinforcement=settingsCard("reinforcement",NeoText.get("lute.lossReinforcements"));
        if(!r.reinforcement())reinforcement.getChildren().add(settingsText(NeoText.get("lute.disabled")));
        else {
            reinforcement.getChildren().addAll(
                    settingsLine(NeoText.get("lute.frequency"),NeoText.get("lute.every2")+r.recovery().everyLosses()+NeoText.get("lute.completeLossEsMaximum")+r.recovery().maxRecoveries()),
                    settingsLine(NeoText.get("lute.aiRewards"),on(r.aiReinforcement())),
                    settingsLine(NeoText.get("lute.rewardScope"),r.scope().toString().replace("_"," ")),
                    settingsLine(NeoText.get("lute.maximumResets"),r.careerRecoveryLimit()?NeoText.get("lute.neverDuringCareer"):NeoText.get("lute.eachTournament")));
            if(r.boosterRecovery())reinforcement.getChildren().add(settingsLine(NeoText.get("lute.boosters2"),r.reinforcementPacks().toString()));
            else {
                reinforcement.getChildren().add(settingsLine(NeoText.get("lute.rewardExpansions"),r.reinforcementSets().isEmpty()?NeoText.get("lute.allEligibleExpansions"):String.join(", ",r.reinforcementSets())));
                reinforcement.getChildren().add(settingsRarities(rarity->r.reinforcementAmounts().get(rarity)+NeoText.get("lute.cards2"),null));
            }
        }

        var loot=settingsCard("victory-loot",NeoText.get("lute.victoryLoot2"));
        if(!r.victory().enabled())loot.getChildren().add(settingsText(NeoText.get("lute.disabled")));
        else {
            loot.getChildren().addAll(
                    settingsLine(NeoText.get("lute.frequency"),NeoText.get("lute.every2")+r.victory().everyWins()+NeoText.get("lute.completeWinSAi")+on(r.victory().aiEnabled())),
                    settingsLine(NeoText.get("lute.source"),r.ante()?r.lootSource().name().replace("_"," "):shared?NeoText.get("lute.sharedReserve"):r.lootSource().toString()),
                    settingsLine(NeoText.get("lute.drawPrize"),r.victory().drawPrize().toString().replace("_"," ")));
            if(r.ante())loot.getChildren().addAll(settingsLine(NeoText.get("lute.anteDifficulty"),r.anteSelectionLabel()),settingsLine(NeoText.get("lute.rollMethod"),r.anteRollMode().toString()));
            if(r.anteEscalationInterval()>0)loot.getChildren().add(settingsLine(NeoText.get("lute.escalatingAnte"),NeoText.get("lute.1EachEnabledRarityEvery")+r.anteEscalationInterval()+NeoText.get("lute.rounds")));
            loot.getChildren().add(settingsRarities(rarity->r.lootChance().get(rarity)+"%",rarity->r.lootAmounts().get(rarity)+NeoText.get("lute.cards2")));
        }

        var trading=settingsCard("trading",NeoText.get("lute.cardTrading"));
        if(!tr.enabled())trading.getChildren().add(settingsText(NeoText.get("lute.disabled")));
        else trading.getChildren().addAll(
                settingsLine(NeoText.get("lute.sameRarityRandom"),tr.randomCost()+" : 1"),
                settingsLine(NeoText.get("lute.sameRarityChooseColors"),tr.colorCost()+" : 1"),
                settingsLine(NeoText.get("lute.upgrade"),tr.upgradeCost()==0?NeoText.get("lute.disabled"):tr.upgradeCost()+" : 1"),
                settingsLine(NeoText.get("lute.downgradeExchange"),tr.downgradeCost()==0?NeoText.get("lute.disabled"):"1 : "+tr.downgradeQuantity()),
                settingsLine(NeoText.get("lute.tradeLimit"),tr.limitText()+" · "+tr.scope().toString().replace("_"," ")),
                settingsLine(NeoText.get("lute.rivalExchanges"),tr.aiTrading()?NeoText.get("lute.sameLimit")+java.util.Arrays.stream(forge.neo.lute.LuteTradeStyle.values()).filter(style->(tr.styleMask()&style.bit)!=0).map(style->style.label()).collect(java.util.stream.Collectors.joining(", ")):NeoText.get("lute.disabled")),
                settingsText(NeoText.get("lute.ratiosShowCardsOfferedCardsReceived")));

        var cards=java.util.List.of(tournament,starting,reserve,reinforcement,loot,trading);
        var dashboard=new GridPane();dashboard.setHgap(UiScale.px(8));dashboard.setVgap(UiScale.px(8));
        dashboard.setMinWidth(0);dashboard.setMaxWidth(Double.MAX_VALUE);
        var scroll=new ScrollPane(dashboard);scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("dialog-scroll");scroll.setMinHeight(0);VBox.setVgrow(scroll,Priority.ALWAYS);
        double width=Math.min(UiScale.px(1480),Math.max(1,availableWidth-UiScale.px(40)));
        int initial=settingsColumns(width-UiScale.px(32));
        settingsGrid(dashboard,cards,initial);
        scroll.viewportBoundsProperty().addListener((obs,oldBounds,newBounds)->{
            if(newBounds.getWidth()>0){
                int columns=settingsColumns(newBounds.getWidth());
                if(columns!=dashboard.getColumnConstraints().size())settingsGrid(dashboard,cards,columns);
            }
        });
        var title=new Label(NeoText.get("lute.eventSettings"));title.getStyleClass().add("home-title");
        var close=button(closeText,closeText.equals(NeoText.get("lute.close")));close.setId("lute-event-settings-close");close.setOnAction(e->closeAction.run());
        var spacer=new Region();HBox.setHgrow(spacer,Priority.ALWAYS);
        var header=new HBox(UiScale.px(12),title,spacer,close);header.setAlignment(Pos.CENTER_LEFT);
        var panel=new VBox(UiScale.px(8),header,settingsText(context),scroll);
        panel.setId("lute-event-settings-view");panel.setPadding(new Insets(UiScale.px(12)));panel.getStyleClass().add("lute-panel");
        panel.setPrefWidth(width);panel.setMaxWidth(width);panel.setMinWidth(0);
        panel.setMaxHeight(Math.max(1,availableHeight-UiScale.px(40)));
        panel.setPrefHeight(Region.USE_COMPUTED_SIZE);
        return panel;
    }
    private static int settingsColumns(double width){
        return width>=UiScale.px(1060)?3:width>=UiScale.px(650)?2:1;
    }
    private static void settingsGrid(GridPane grid,java.util.List<VBox> cards,int columns){
        grid.getChildren().clear();grid.getColumnConstraints().clear();
        for(int i=0;i<columns;i++){
            var col=new ColumnConstraints();col.setPercentWidth(100.0/columns);col.setMinWidth(0);col.setFillWidth(true);
            grid.getColumnConstraints().add(col);
        }
        for(int i=0;i<cards.size();i++)grid.add(cards.get(i),i%columns,i/columns);
    }
    private static VBox settingsCard(String id,String title){
        var heading=section(title);heading.setWrapText(true);
        var box=new VBox(UiScale.px(5),heading);box.setId("lute-settings-"+id);
        box.getStyleClass().add("lute-dashboard-panel");box.setPadding(new Insets(UiScale.px(10)));
        box.setMinWidth(0);box.setMaxWidth(Double.MAX_VALUE);return box;
    }
    private static Label settingsText(String text){
        var l=label(text);l.setStyle("-fx-font-size: 1em;");l.setMinWidth(0);l.setMaxWidth(Double.MAX_VALUE);return l;
    }
    private static Label settingsLine(String name,String value){
        return settingsText(name+": "+value);
    }
    private static GridPane settingsRarities(java.util.function.Function<LutePools.Rarity,String> values,
                                            java.util.function.Function<LutePools.Rarity,String> notes){
        var grid=new GridPane();grid.setHgap(UiScale.px(2));grid.setStyle("-fx-background-color: rgba(0,0,0,0.15); -fx-background-radius: 4;");
        grid.setPadding(new Insets(UiScale.px(5)));grid.setMinWidth(0);
        String[] names={NeoText.get("lute.mythic"),NeoText.get("lute.rare"),NeoText.get("lute.uncommon"),NeoText.get("lute.common")},styles={"mythic","rare","uncommon","common"};
        for(var rarity:LutePools.Rarity.values()){
            int i=rarity.ordinal();
            var col=new ColumnConstraints();col.setPercentWidth(25);col.setMinWidth(0);grid.getColumnConstraints().add(col);
            var name=new Label(names[i]);name.getStyleClass().addAll("lute-stock-count","lute-stock-"+styles[i]);
            name.setWrapText(true);name.setMinWidth(0);name.setMaxWidth(Double.MAX_VALUE);
            var value=new Label(values.apply(rarity));value.setStyle("-fx-font-weight: bold;");value.setWrapText(true);value.setMinWidth(0);value.setMaxWidth(Double.MAX_VALUE);
            var tile=new VBox(UiScale.px(2),name,value);tile.setMinWidth(0);
            if(notes!=null)tile.getChildren().add(settingsText(notes.apply(rarity)));
            grid.add(tile,i,0);
        }
        return grid;
    }
    private static Label section(String name){var l=new Label(name);l.setStyle("-fx-font-weight: bold; -fx-font-size: 1.14em;");return l;}
    private static String limit(int n){return n==0?NeoText.get("lute.unlimited"):Integer.toString(n);}
    private static String on(boolean value){return value?NeoText.get("lute.enabled"):NeoText.get("lute.disabled");}

    private static Label label(String text){var l=new Label(text);l.getStyleClass().add("caption");l.setWrapText(true);return l;}
    private static Button button(String text,boolean primary){var b=new Button(text);b.getStyleClass().add(primary?"btn-primary":"btn-secondary");return b;}
}
