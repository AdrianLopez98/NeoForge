package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Actual scheduled event; no opponent picker or invented standings. */
public final class LuteTournamentLobbyScreen extends StackPane {
    public interface Actions {
        void editDeck();
        default void newDeck() {}
        default void changeDeck() {}
        default void collection() {}
        void trade();
        default void discard() {}
        void play(LuteTournament.Match match);
        void resumeAi();
        void save();
        void back();
        void newPool();
        default void continueSeries() {}
        default void retireSeries() {}
    }

    public LuteTournamentLobbyScreen(LutePracticeSession session, Actions actions) {
        this(session,"",actions);
    }
    public LuteTournamentLobbyScreen(LutePracticeSession session,String eventName,Actions actions) {
        this(session,eventName,false,false,actions);
    }
    private final boolean historical,retired;
    public LuteTournamentLobbyScreen(LutePracticeSession session,String eventName,boolean successor,boolean retired,Actions actions) {
        this.historical=successor||retired;this.retired=retired;
        getStyleClass().addAll("table-root", "home", "lute-screen");
        setId("lute-tournament-lobby");
        BorderPane layout = new BorderPane();
        Overlay rewardOverlay = new Overlay();
        rewardOverlay.setOnBackgroundClick(rewardOverlay::hide);
        getChildren().addAll(layout,rewardOverlay);
        var event = session.tournament();
        var settings = event.settings();
        var round = event.round();
        Label title = new Label(eventName.isBlank()?"L.U.T.E.":"L.U.T.E. · "+eventName);
        title.setWrapText(true);
        title.getStyleClass().add("home-title");
        String format = switch (settings.format()) {
            case ELIMINATION -> switch (settings.lossLimit()) {
                case 1 -> NeoText.get("lute.singleElimination"); case 2 -> NeoText.get("lute.doubleElimination"); default -> NeoText.get("lute.tripleElimination");
            };
            case SWISS -> NeoText.get("lute.swiss"); case ROUND_ROBIN -> NeoText.get("lute.roundRobin"); case BATTLE_ROYAL -> NeoText.get("lute.battleRoyal");
        };
        Label subtitle = label(format + " · " + settings.players() + NeoText.get("lute.players")
                + settings.matchFormat().name().replace(NeoText.get("lute.bo"), NeoText.get("lute.bestOf")));
        if(session.series()!=null)subtitle.setText(session.progression()+NeoText.get("lute.tournament")+session.series().number()
                +(historical?NeoText.get("lute.readOnlyHistory"):"")+" · "+subtitle.getText());
        var rewardsButton = button(NeoText.get("lute.rewardHistory"),false);
        rewardsButton.setId("lute-reward-history");
        rewardsButton.setOnAction(e -> showRewardHistory(session,rewardOverlay));
        var settingsButton=button(NeoText.get("lute.eventSettings"),false);settingsButton.setId("lute-event-settings");
        settingsButton.setOnAction(e->showEventSettings(session,rewardOverlay));
        Button menu=button(NeoText.get("lute.menu"),false);menu.setId("lute-save-back");menu.setOnAction(e->actions.back());
        Button back=button(NeoText.get("lute.back"),false);back.setId("lute-back-to-events");
        back.setTooltip(new Tooltip(NeoText.get("lute.returnToYourSavedLUT")));
        back.setOnAction(e->actions.newPool());
        var rightControls=new FlowPane(UiScale.px(8),UiScale.px(6),rewardsButton,settingsButton,back,menu);
        rightControls.setAlignment(Pos.CENTER_RIGHT);
        rightControls.setPrefWrapLength(UiScale.px(event.finished()?660:520));
        rightControls.setMinWidth(0);
        if(event.finished()){
            var results=button(NeoText.get("lute.tournamentResults"),true);results.setId("lute-results");
            results.setOnAction(e->showResults(session,actions,rewardOverlay));
            rightControls.getChildren().add(0,results);
        }
        rightControls.getChildren().forEach(n->dashboardAction((Button)n));
        subtitle.getStyleClass().add("lute-dashboard-caption");
        var titleArea=new VBox(4,title,subtitle);titleArea.setMinWidth(0);HBox.setHgrow(titleArea,Priority.ALWAYS);
        var topRow=new HBox(14,titleArea,rightControls);topRow.setAlignment(Pos.CENTER_LEFT);
        var human=event.standings().stream().filter(v->v.id()==0).findFirst().orElseThrow();
        var general=new java.util.ArrayList<Region>();
        general.add(stat(human.wins()+" – "+human.losses()+" – "+human.draws(),NeoText.get("lute.matchWLD")));
        general.add(stat(session.collectionLimit().enabled()?LuteCollectionLimit.count(session.owned(0))+" / "+session.collectionLimit().maximum():Integer.toString(session.owned(0).size()),NeoText.get("lute.ownedCards")));
        long activePlayers=event.battleRoyal()?event.survivors().size():event.standings().stream().filter(v->v.active()).count();
        var activeTile=stat(activePlayers+"/"+settings.players(),event.battleRoyal()?NeoText.get("lute.survivors"):NeoText.get("lute.activePlayers"),"lute-active-players");
        Tooltip.install(activeTile,new Tooltip(event.battleRoyal()?NeoText.get("lute.survivingParticipantsOriginalParticipants"):NeoText.get("lute.participantsStillEligibleToPlayOriginalParticipants")));
        general.add(activeTile);
        var roundTile=stat(event.finished()?NeoText.get("lute.complete"):round.number()+(settings.rounds()>0?" / "+settings.rounds():""),NeoText.get("lute.currentRound"),"lute-round-progress");
        if(event.finished())roundTile.getChildren().add(label(championText(session)));
        general.add(roundTile);
        general.add(stat(Integer.toString(event.history().size()),NeoText.get("lute.completedMatches"),"lute-completed-matches"));
        var details=new java.util.ArrayList<Region>();
        if(session.settings().colors().enabled()){
            var opening=stat(session.openingColorLabel(0),NeoText.get("lute.startingColors"),"lute-opening-colors");
            int mask=session.settings().colors().human();
            LuteDashboardView.colors(opening,mask);
            var lock=label(session.settings().colors().lockAi()?NeoText.get("lute.rivalColorsLocked"):NeoText.get("lute.openingPoolOnly"));
            lock.setId("lute-opening-color-lock");opening.getChildren().add(lock);
            details.add(opening);
        }
        if(session.sharedStock()){
            var m=session.sharedRemaining();
            String tip=NeoText.get("lute.unownedCardsLossReinforcementsUseRemainingStock");
            var reserve=stockStat(NeoText.get("lute.sharedReserve"),"lute-shared-reserve",m,tip+NeoText.get("lute.nclickToViewRarityAndColorBreakdown"));
            reserve.setCursor(javafx.scene.Cursor.HAND);reserve.setFocusTraversable(true);
            reserve.setAccessibleRole(javafx.scene.AccessibleRole.BUTTON);
            reserve.setOnMouseClicked(e->showReserve(session,rewardOverlay));
            reserve.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER||e.getCode()==javafx.scene.input.KeyCode.SPACE)showReserve(session,rewardOverlay);});
            details.add(reserve);
        }
        details.add(LuteDashboardView.expansions(session.settings(),session.sharedStock()?session.sharedCopies():0,()->{
            var catalog=new LuteReservePane.Catalog(session.settings().sets(),session.players().get(0).edition());
            rewardOverlay.show(LuteReservePane.catalogDialog(catalog,getWidth(),getHeight(),rewardOverlay::hide));
        }));
        if(session.series()!=null){
            var lifetime=session.series().through(event).get(0);
            var record=stat(lifetime.record(),careerTitle(session)+" W–L–D","lute-lifetime-record");
            record.getChildren().addAll(medals(lifetime),label(completedTournaments(session)+NeoText.get("lute.completed2")));
            record.setId("lute-career-record");
            if(session.series().trackedTournaments()<session.series().number()-1)Tooltip.install(record,new Tooltip(NeoText.get("lute.olderTournamentsMayBeMissingSilverAnd")));
            details.add(record);
        }
        // One compact full-width strip on desktop; wrap only when the actual
        // window cannot sustain readable metric tiles. Optional metrics occupy
        // real cells, never blank placeholders.
        var all=new java.util.ArrayList<Region>(general);all.addAll(details);
        var stats=new LuteDashboardView.Stats();stats.setTiles(all);
        VBox header=new VBox(UiScale.px(6),topRow,stats);
        // Autosaving is normal; only surface a persistent message when saving failed.
        if(session.saveStatus().startsWith(NeoText.get("lute.notSaved"))){
            var warning=label(session.saveStatus());warning.setId("lute-save-status");warning.getStyleClass().add("lute-save-warning");header.getChildren().add(warning);
        }
        header.setPadding(new Insets(10,26,4,26));layout.setTop(header);

        Button edit = button(NeoText.get("lute.editDeck"), false); edit.setId("lute-edit");
        edit.setDisable(historical||session.antePendingHuman()||session.eliminated(0));edit.setOnAction(e -> actions.editDeck());
        var mine = event.pending().stream().filter(m -> m.first() == 0 || m.second() == 0).findFirst().orElse(null);
        boolean awaitingAi = LuteAutoProgress.next(event)!=null;
        boolean saveFailed = session.saveStatus().startsWith(NeoText.get("lute.notSaved"));
        String problem = session.deckProblem();
        Button play = button(mine == null ? NeoText.get("lute.noHumanPairingPending") : NeoText.get("lute.playVs") + session.playerName(mine.first() == 0 ? mine.second() : mine.first()), true);
        play.setId("lute-play"); play.setDisable(historical||mine == null || problem != null || saveFailed);
        play.setOnAction(e -> { if (mine != null) actions.play(mine); });
        Button fresh=button(NeoText.get("lute.newDeck2"),false);fresh.setId("lute-new-deck");fresh.setOnAction(e->actions.newDeck());
        Button change=button(NeoText.get("lute.changeDeck"),false);change.setId("lute-change-deck");change.setOnAction(e->actions.changeDeck());
        Button collection=button(NeoText.get("lute.collection"),false);collection.setId("lute-collection");collection.setOnAction(e->actions.collection());
        Button resumeAi=button(NeoText.get("lute.resumeAiMatches"),true);
        resumeAi.setId("lute-ai-resume");
        resumeAi.setDisable(saveFailed);
        resumeAi.setOnAction(e -> actions.resumeAi());
        Label status = label(session.message());
        status.setId("lute-event-status");
        var columns=new LuteStandingsView();
        columns.update(LuteStandingsView.snapshot(LuteTournamentBoard.solo(session),event.finalStandings(),
                i->i==0?"":NeoText.get("lute.ai." + session.aiProfile(i)),session::collectionReturned));
        var board = new LuteTournamentBoard(session);
        var views = new TabPane();
        views.setId("lute-event-views");
        views.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        var boardTab = new Tab(settings.format()==LuteTournament.Format.ROUND_ROBIN?NeoText.get("lute.leagueTable"):NeoText.get("lute.tournamentBracket"),board);
        var standingsTab = new Tab(NeoText.get("lute.standingsPairings"),columns);
        views.getTabs().addAll(boardTab,standingsTab);
        if(session.recycleEliminated())views.getTabs().add(new Tab(NeoText.get("lute.reserveReturns"),returnPanel(session)));
        if(session.tradeConfig().enabled())views.getTabs().add(new Tab(NeoText.get("lute.tradeLog")+session.tradeJournal().size()+")",rivalTradePanel(session)));
        if(session.series()!=null){
            views.getTabs().add(new Tab(NeoText.get("lute.careerRivals"),lifetimePanel(session)));
        }
        VBox.setVgrow(views, Priority.ALWAYS);
        Button trade = button(NeoText.get("lute.trade"),false); trade.setId("lute-trade");
        trade.setVisible(session.tradeConfig().enabled()); trade.setManaged(trade.isVisible());
        trade.setOnAction(e -> actions.trade());
        fresh.setDisable(historical||session.antePendingHuman()||session.eliminated(0));change.setDisable(historical||session.antePendingHuman()||session.eliminated(0));trade.setDisable(historical||!session.canTrade());
        var discard=button(NeoText.get("lute.reduceCollection")+session.collectionExcess(0)+NeoText.get("lute.excess"),true);
        discard.setId("lute-reduce-collection");discard.setVisible(!historical&&session.collectionExcess(0)>0);discard.setManaged(discard.isVisible());
        discard.setDisable(!session.canDiscard());discard.setOnAction(e->actions.discard());
        for(Button b:java.util.List.of(play,edit,fresh,change,collection,trade,discard,resumeAi))dashboardAction(b);
        play.getStyleClass().add("lute-dashboard-play");
        play.setWrapText(true);play.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        if(mine==null)play.setText(event.finished()?NeoText.get("lute.tournamentComplete"):session.eliminated(0)?NeoText.get("lute.eliminated"):NeoText.get("lute.noHumanPairingPending"));
        var controls = new FlowPane(UiScale.px(5),UiScale.px(5),play,edit,fresh,change,collection,trade);
        controls.setAlignment(Pos.CENTER);
        controls.setMinWidth(0);controls.setPrefWrapLength(UiScale.px(400));
        controls.setId("lute-deck-controls");
        status.getStyleClass().add("lute-dashboard-caption");
        status.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        var actionPanel=new VBox(UiScale.px(5),controls);
        actionPanel.setId("lute-match-controls-panel");actionPanel.setAlignment(Pos.CENTER);
        actionPanel.getStyleClass().add("lute-dashboard-panel");
        actionPanel.setPadding(new Insets(UiScale.px(8)));
        actionPanel.setMinWidth(0);
        if(discard.isManaged()){discard.setMaxWidth(Double.MAX_VALUE);actionPanel.getChildren().add(discard);}
        if(awaitingAi){resumeAi.setMaxWidth(Double.MAX_VALUE);actionPanel.getChildren().add(resumeAi);}
        if(!status.getText().isBlank()){
            // Keep the last-match feedback, but avoid repeating the deck problem.
            if(!status.getText().equals(NeoText.get("lute.buildYourDeckBeforeTheFirstMatch"))&&(problem==null||!status.getText().equals(problem))){
                status.setTooltip(new Tooltip(status.getText()));
                status.setWrapText(false);status.setMaxWidth(Double.MAX_VALUE);status.setAlignment(Pos.CENTER);
                actionPanel.getChildren().add(status);
            }
        }

        var preview=LuteDashboardView.deckPreview();
        LuteDashboardView.deckFaces(preview,session.humanDeck().getMain().toFlatList(),
            session.collectionReturned(0)?NeoText.get("lute.collectionReturned"):NeoText.get("lute.noSpellsAdded"));
        var deckName=new Label(session.activeDeckName());
        var deckCount=label(LuteDashboardView.deckCount(session.humanDeck().getMain().countAll(),session.deckNames().size()));
        deckCount.setTooltip(new Tooltip(NeoText.get("lute.minimumMainDeck")+session.settings().deckSize()+NeoText.get("lute.cards2")));
        var deckHeading=LuteDashboardView.deckHeading(deckName,deckCount);
        var deckPanel=new VBox(UiScale.px(4),deckHeading,preview);
        if(problem!=null){var invalid=label(problem);invalid.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);deckPanel.getChildren().add(invalid);}
        deckPanel.setAlignment(Pos.CENTER);
        deckPanel.setMinWidth(0);deckPanel.setId("lute-deck-row");deckPanel.getStyleClass().add("lute-dashboard-panel");
        deckPanel.setPadding(new Insets(UiScale.px(8)));
        var reward=rewardPanel(session,rewardOverlay);
        reward.setMinWidth(0);
        var dashboard=LuteDashboardView.summary(deckPanel,reward,actionPanel);

        VBox center = new VBox(UiScale.px(6),dashboard,views);
        center.setPadding(new Insets(4,26,10,26));layout.setCenter(center);
        views.setMinHeight(0);

        // Present the summary once per loaded session. It remains available on demand.
        if(event.finished()&&!saveFailed&&session.markResultsShown())
            javafx.application.Platform.runLater(()->{if(getScene()!=null)showResults(session,actions,rewardOverlay);});

        // A recovery action remains available only if a durable autosave failed.
        if(session.saveStatus().startsWith(NeoText.get("lute.notSaved"))) {
            Button retry=button(NeoText.get("lute.retrySave"),true);retry.setId("lute-save");retry.setOnAction(e->actions.save());
            HBox footer=new HBox(retry);footer.setAlignment(Pos.CENTER_RIGHT);footer.setPadding(new Insets(8,26,12,26));layout.setBottom(footer);
        }
    }

    private static VBox rivalTradePanel(LutePracticeSession session){
        var view=new LuteExchangeHistoryView.Rivals();
        view.update(session.tradeJournal().stream().map(entry->new LuteExchangeHistoryView.RivalRow(
            entry.round()==0&&session.tradeConfig().perRound()?-1:entry.round(),session.playerName(entry.player()),entry.offered().size(),LuteTradeCards.rarity(entry.offered().get(0)),
            entry.receivedCards().size(),LuteTradeCards.rarity(entry.received()),entry.color().selectionLabel())).toList(),false,true);
        return view;
    }

    private static VBox returnPanel(LutePracticeSession session){
        var view=new LuteExchangeHistoryView.Returns<forge.item.PaperCard>(card->card.getName()+" ("+card.getEdition()+")");
        view.update(session.recycled().stream().map(entry->new LuteExchangeHistoryView.ReturnRow<>(
            entry.round()==0&&session.tradeConfig().perRound()?-1:entry.round(),session.playerName(entry.player()),LuteExchangeHistoryView.Reason.ELIMINATED,
            entry.cards().size(),entry.cards())).toList(),false,true,java.util.function.Function.identity());
        return view;
    }

    private static VBox lifetimePanel(LutePracticeSession session) {
        var records=session.series().through(session.tournament());
        var rows=new java.util.ArrayList<LuteCareerView.Row>();
        for(int i=0;i<records.size();i++){
            var r=records.get(i);
            rows.add(new LuteCareerView.Row(i,session.playerName(i),r.wins(),r.losses(),r.draws(),r.championships(),r.silver(),r.bronze(),
                    Integer.toString(session.owned(i).size()),i==0?"—":NeoText.get("lute.ai." + session.aiProfile(i)),i==0?"—":r.versusYou()));
        }
        var view=new LuteCareerView();view.update(rows,0,"");return view;
    }

    private static String championText(LutePracticeSession session) {
        var champions=session.tournament().champions();
        if(champions.isEmpty()) return session.tournament().battleRoyal()?(session.tournament().survivors().isEmpty()?NeoText.get("lute.noChampionNoSurvivors"):NeoText.get("lute.noChampionRoundLimitReached")):NeoText.get("lute.noChampion");
        return (champions.size()==1?NeoText.get("lute.champion2"):NeoText.get("lute.champions"))+champions.stream().map(session::playerName)
                .collect(java.util.stream.Collectors.joining(", "));
    }
    private void showResults(LutePracticeSession session,Actions actions,Overlay overlay){
        var event=session.tournament();
        if(!event.finished())return;
        var human=event.standings().stream().filter(v->v.id()==0).findFirst().orElseThrow();
        int place=event.finalPlace(0);
        String humanResult=event.champions().isEmpty()?NeoText.get("lute.roundSafetyLimitReachedNoChampion"):event.champions().contains(0)?NeoText.get("lute.youWonTheTournamentGold"):place<=3?NeoText.get("lute.youPlaced")+place+(place==2?NeoText.get("lute.ndSilver"):NeoText.get("lute.rdBronze")):NeoText.get("lute.youPlaced2")+place;
        var ranking=new java.util.ArrayList<String>();
        int rank=0;
        for(var player:event.finalStandings()){
            rank++;
            String medal=event.champions().isEmpty()?rank+" · ":switch(rank){case 1->NeoText.get("lute.1Gold");case 2->NeoText.get("lute.2Silver");case 3->NeoText.get("lute.3Bronze");default->rank+" · ";};
            ranking.add(medal+session.playerName(player.id())+"  ·  "+player.wins()+"–"+player.losses()+"–"+player.draws()+"  ·  "+player.points()+NeoText.get("lute.pts"));
        }
        boolean failed=session.saveStatus().startsWith(NeoText.get("lute.notSaved"));
        var controls=new java.util.ArrayList<LuteResultsView.Action>();
        controls.add(new LuteResultsView.Action("lute-results-close",NeoText.get("lute.reviewTournament"),false,false,overlay::hide));
        controls.add(new LuteResultsView.Action("lute-results-leave",NeoText.get("lute.returnToEvents"),retired||!session.canContinueSeries(),failed,actions::newPool));
        String code=null,id=null,qualification="",explanation="";
        try{var options=LuteEventOptions.from(session);code=LuteChallengeCode.encode(options);id=NeoText.get("lute.challengeId")+LuteChallengeCode.id(options)+NeoText.get("lute.localRecord");}catch(Exception ignored){}
        LuteResultsView.Career career=null;
        if(session.series()!=null){
            var lr=session.series().through(event).get(0);
            boolean qualified=session.series().canContinue(event);
            boolean excess=!session.battleRoyal()&&session.collectionExcess(0)>0;
            career=new LuteResultsView.Career(careerTitle(session),lr.record(),lr.championships(),lr.silver(),lr.bronze(),
                completedTournaments(session)+NeoText.get("lute.completed3")+lr.championships()+NeoText.get("lute.won2")+(completedTournaments(session)-lr.championships()-unresolvedTournaments(session))+NeoText.get("lute.lost")+(unresolvedTournaments(session)>0?" · "+unresolvedTournaments(session)+NeoText.get("lute.unresolved"):""));
            if(session.progression()==LuteSeries.Mode.IRONMAN)qualification=NeoText.get("lute.top")+session.series().qualifyingPlaces()+NeoText.get("lute.required3")+(qualified?NeoText.get("lute.qualified"):NeoText.get("lute.runEnded"));
            explanation=retired?NeoText.get("lute.youEndedThisSeriesResultsAndCollections"):qualified?(historical?NeoText.get("lute.theNextTournamentAlreadyExistsThisHistorical")
                :excess?NeoText.get("lute.reduceYourCollectionBy")+session.collectionExcess(0)+NeoText.get("lute.cardSBeforeContinuingYouMayTrade"):session.battleRoyal()?NeoText.get("lute.continueWithNewOpeningPoolsAndThe"):NeoText.get("lute.continueWithEveryParticipantSCurrentCollection"))
                :NeoText.get("lute.ironmanRunEndedATop")+session.series().qualifyingPlaces()+NeoText.get("lute.finishIsRequiredToContinue");
            if(qualified&&!retired){
                if(!historical)controls.add(new LuteResultsView.Action("lute-series-end",NeoText.get("lute.endSeries"),false,failed,actions::retireSeries));
                controls.add(new LuteResultsView.Action("lute-series-next",historical?NeoText.get("lute.openNextTournament"):NeoText.get("lute.continueToTournament")+(session.series().number()+1),true,!historical&&excess||failed,actions::continueSeries));
            }
        }
        var data=new LuteResultsView.Data(championText(session),humanResult,human.wins()+" – "+human.losses()+" – "+human.draws(),
            Integer.toString(session.owned(0).size()),Integer.toString(event.history().size()),LuteEventLibrary.challenge(session),id,qualification,ranking,career,explanation,shareResults(session),code);
        overlay.show(new LuteResultsView(data,controls,getWidth(),getHeight()));
    }

    private static int completedTournaments(LutePracticeSession s){return s.series().number()-1+(s.tournament().finished()?1:0);}
    private static long unresolvedTournaments(LutePracticeSession s){return completedTournaments(s)-s.series().through(s.tournament()).stream().mapToLong(LuteSeries.Stats::championships).sum();}
    private static String careerTitle(LutePracticeSession s){return s.progression()==LuteSeries.Mode.IRONMAN?NeoText.get("lute.ironCareer"):NeoText.get("lute.career");}
    private static HBox medals(LuteSeries.Stats stats){
        return LuteDashboardView.medals(stats.championships(),stats.silver(),stats.bronze());
    }
    private static String shareResults(LutePracticeSession s){
        var t=s.tournament();var human=t.standings().stream().filter(v->v.id()==0).findFirst().orElseThrow();
        String result=t.champions().isEmpty()?NeoText.get("lute.noChampion"): NeoText.get("lute.placement")+t.finalPlace(0);
        String text="L.U.T.E. · "+result+" · "+human.wins()+"–"+human.losses()+"–"+human.draws()+" W–L–D\n"+LuteEventLibrary.challenge(s)+NeoText.get("lute.nexpansions")+String.join(", ",s.settings().expansionLabels());
        try{text+=NeoText.get("lute.nchallengeId")+forge.neo.lute.LuteChallengeCode.id(LuteEventOptions.from(s))+NeoText.get("lute.localRecordNotOnlineVerified");}catch(Exception ignored){}
        var rules=s.rewards();var settings=s.settings();
        text+=NeoText.get("lute.nroundLimit")+t.settings().rounds()+NeoText.get("lute.deckMinimum")+settings.deckSize()+NeoText.get("lute.startingColors3")+settings.colors().roster(t.settings().players());
        if(rules.ante())text+=NeoText.get("lute.nanteSource")+rules.lootSource()+NeoText.get("lute.frequency2")+rules.victory().everyWins()+NeoText.get("lute.odds")+rules.lootChance()+NeoText.get("lute.quantities")+rules.lootAmounts();
        if(rules.reinforcement())text+=NeoText.get("lute.nreinforcements")+(rules.boosterRecovery()?rules.reinforcementPacks():rules.reinforcementAmounts())+NeoText.get("lute.sources")+(rules.reinforcementSets().isEmpty()?rules.scope():rules.reinforcementSets())+NeoText.get("lute.ai2")+rules.aiReinforcement()+NeoText.get("lute.openingProtection")+s.protectReinforcements();
        if(s.series()!=null){var record=s.series().through(t).get(0);text+="\n"+careerTitle(s)+" · "+completedTournaments(s)+NeoText.get("lute.completed3")+record.record()+NeoText.get("lute.wLDGold")+record.championships()+NeoText.get("lute.silver")+record.silver()+NeoText.get("lute.bronze")+record.bronze()+" · "+(completedTournaments(s)-record.championships()-unresolvedTournaments(s))+NeoText.get("lute.lost")+(unresolvedTournaments(s)>0?" · "+unresolvedTournaments(s)+NeoText.get("lute.unresolved"):"");if(s.series().trackedTournaments()<s.series().number()-1)text+=NeoText.get("lute.olderSilverAndBronzeResultsMayBe");}
        return text;
    }
    private static VBox stat(String value,String caption){return stat(value,caption,null);}
    private static VBox stat(String value,String caption,String id) {
        return LuteDashboardView.stat(value,caption,id);
    }
    private static VBox stockStat(String title,String id,java.util.Map<LutePools.Rarity,Integer> counts,String tip){
        return LuteDashboardView.stock(title,id,counts,tip);
    }
    private static String stockSummary(java.util.Map<LutePools.Rarity,Integer> counts){
        return counts.values().stream().mapToInt(Integer::intValue).sum()+NeoText.get("lute.cards4")
                +counts.get(LutePools.Rarity.MYTHIC)+" M / "+counts.get(LutePools.Rarity.RARE)+" R / "
                +counts.get(LutePools.Rarity.UNCOMMON)+" U / "+counts.get(LutePools.Rarity.COMMON)+" C";
    }
    private void showReserve(LutePracticeSession session,Overlay overlay){
        var reserve=new LuteReservePane(session);
        var close=button(NeoText.get("lute.close"),true);close.setId("lute-reserve-close");close.setOnAction(e->overlay.hide());
        var header=new HBox(close);header.setAlignment(Pos.CENTER_RIGHT);
        var panel=new VBox(UiScale.px(8),reserve.metrics());panel.setId("lute-reserve-dialog");
        panel.setPadding(new Insets(UiScale.px(14)));panel.getStyleClass().add("lute-panel");
        if(reserve.hasBrowser()){
            if(getWidth()>UiScale.px(950))reserve.wideSummary();
            VBox.setVgrow(reserve.browser(),Priority.ALWAYS);panel.getChildren().add(reserve.browser());
            panel.setMaxSize(Math.min(UiScale.px(1250),Math.max(460,getWidth()-80)),Math.max(350,getHeight()-90));
        }else panel.setMaxSize(Math.min(UiScale.px(700),Math.max(460,getWidth()-80)),Region.USE_PREF_SIZE);
        panel.getChildren().add(header);
        overlay.show(panel);
    }
    private void showEventSettings(LutePracticeSession session,Overlay overlay) {
        var rules=LuteEventSettingsView.Rules.from(session);
        var pool=rules.pool();
        overlay.show(LuteEventSettingsView.create(rules,
                session.progression()+(session.progression()==LuteSeries.Mode.IRONMAN?NeoText.get("lute.top2")+session.series().qualifyingPlaces()+NeoText.get("lute.qualify"):""),
                pool.colors().enabled()?pool.colors().roster(rules.tournament().players()):NeoText.get("lute.unrestricted"),
                NeoText.get("lute.yourSet")+session.players().get(0).edition(),getWidth(),getHeight(),overlay::hide));
    }

    private static String awardTitle(LuteRewardCards.Award a) {
        return switch(a.kind()) {
            case VICTORY_LOOT -> NeoText.get("lute.victoryLoot2");
            case DRAW_LOOT -> NeoText.get("lute.drawLoot");
            case REINFORCEMENT -> NeoText.get("lute.lossReinforcements");
            case ANTE -> a.player()==0?NeoText.get("lute.anteWon"):NeoText.get("lute.anteLost");
        };
    }

    /** The award ledger is durable; this UI never claims, rolls, or transfers cards. */
    private void reveal(LutePracticeSession session, LuteRewardCards.Award award, Overlay overlay) {
        String source = award.kind()==LuteRewardCards.Kind.ANTE?NeoText.get("lute.transferredFrom")+session.playerName(award.loser()):session.sharedStock()?NeoText.get("lute.fromTheSharedReserve"):award.kind()==LuteRewardCards.Kind.REINFORCEMENT ? NeoText.get("lute.reinforcements")
                : NeoText.get("lute.copiedFrom") + session.playerName(award.match().first()==0?award.match().second():award.match().first());
        String title = awardTitle(award) + NeoText.get("lute.round2") + award.match().round();
        var panel = new PackOpening(title, award.cards().size() + NeoText.get("lute.cards5") + source
                + NeoText.get("lute.alreadyAddedToYourOwnedPool"), award.cards(), c -> false,
                Math.max(600,getWidth()),Math.max(450,getHeight()),overlay::hide,
                awardTitle(award), NeoText.get("lute.revealYourEarnedCards"));
        overlay.show(panel);
    }

    private void showRewardHistory(LutePracticeSession session, Overlay overlay) {
        var content=new LuteRewardHistoryScreen(session,overlay::hide);
        content.setMaxSize(Math.max(320,getWidth()-80),Math.max(300,getHeight()-100));
        overlay.show(content);
    }

    private Region rewardPanel(LutePracticeSession session, Overlay overlay) {
        var box=new VBox(UiScale.px(4));
        box.setAlignment(Pos.CENTER);
        box.getStyleClass().add("lute-reward-notice");
        box.setId("lute-reward-notice");
        if(!session.rewards().victory().enabled() && !session.rewards().reinforcement()) {
            var headline=new Label(NeoText.get("lute.rewards2"));headline.getStyleClass().add("lute-reward-headline");
            headline.setId("lute-reward-headline");
            var status=label(NeoText.get("lute.rewardsDisabled"));status.setId("lute-reward-status");
            box.getChildren().addAll(headline,status);return box;
        }
        var event=session.tournament();
        var last=event.history().stream().filter(r->r.match().first()==0||r.match().second()==0)
                .reduce((a,b)->b).orElse(null);
        var personal=session.awards().stream().filter(a->a.involves(0)).toList();
        var recent=personal.stream().filter(a->last!=null&&a.match().equals(last.match())).toList();
        String text;
        if(last==null) text=NeoText.get("lute.noRewardsEarnedYet");
        else if(!event.finished() && event.round().number()==last.match().round())
            text=NeoText.get("lute.round")+last.match().round()+NeoText.get("lute.rewardsPendingUntilTheOtherMatchesFinish");
        else if(!recent.isEmpty())
            text=NeoText.get("lute.round")+last.match().round()+": "+recent.stream().filter(a->a.player()==0).mapToInt(a->a.cards().size()).sum()+NeoText.get("lute.cardsAdded")+(session.rewards().ante()?", "+recent.stream().filter(a->a.player()!=0).mapToInt(a->a.cards().size()).sum()+NeoText.get("lute.cardsSurrendered2"):NeoText.get("lute.toYourOwnedPool"))+".";
        else {
            var score=event.standings().stream().filter(v->v.id()==0).findFirst().orElseThrow();
            boolean win=last.outcome()!=LuteMatchSeries.Outcome.DRAW &&
                    (last.outcome()==LuteMatchSeries.Outcome.FIRST)==(last.match().first()==0);
            if(win&&!session.rewards().victory().enabled()) text=NeoText.get("lute.victoryLootIsDisabled");
            else if(win && score.wins()%session.rewards().victory().everyWins()!=0)
                text=NeoText.get("lute.victoryLoot")+score.wins()+NeoText.get("lute.completedWinsNextRewardAttemptAt")+
                    ((score.wins()/session.rewards().victory().everyWins()+1)*session.rewards().victory().everyWins())+NeoText.get("lute.wins3");
            else if(last.outcome()==LuteMatchSeries.Outcome.DRAW&&session.rewards().victory().drawPrize()==LuteRewardPolicy.DrawPrize.NONE)
                text=NeoText.get("lute.drawNoRewardUnderYourSettings");
            else if(!session.rewards().ante()&&!event.hasPotentialFutureMatch(0)&&!(session.series()!=null&&session.series().futureCollection(event))) text=NeoText.get("lute.noRewardNoFurtherMatchRemainsIn");
            else text=NeoText.get("lute.round")+last.match().round()+NeoText.get("lute.noCardsAwardedUnderTheConfiguredFrequency");
        }
        if((session.sharedStock()||session.rewards().ante())&&last!=null&&(event.finished()||event.round().number()!=last.match().round())&&!session.sharedNotice().isBlank())
            text+=" "+session.sharedNotice();
        Label status=label(text); status.setId("lute-reward-status");
        status.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        if(!recent.isEmpty())box.getStyleClass().add("lute-reward-earned");
        status.setTooltip(new Tooltip(text));
        var headline=new Label(recent.isEmpty()?NeoText.get("lute.rewards2"):recent.stream().map(LuteTournamentLobbyScreen::awardTitle).distinct().collect(java.util.stream.Collectors.joining(" & ")));
        headline.getStyleClass().add("lute-reward-headline");headline.setId("lute-reward-headline");
        headline.setWrapText(true);headline.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        box.getChildren().add(headline);
        if(event.battleRoyal()&&session.rewards().anteEscalationInterval()>0){
            var config=session.rewards();int round=event.round().number(),bonus=config.anteBonus(round);
            var amounts=config.anteAtRound(round).lootAmounts();
            String stakes=java.util.stream.Stream.of( LutePools.Rarity.MYTHIC,LutePools.Rarity.RARE,LutePools.Rarity.UNCOMMON,LutePools.Rarity.COMMON)
                    .map(r->amounts.get(r)+" "+r.name().charAt(0)).collect(java.util.stream.Collectors.joining(" / "));
            var escalation=label(NeoText.get("lute.ante")+bonus+" · "+stakes);
            escalation.setId("lute-ante-escalation");
            escalation.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
            escalation.getStyleClass().add("lute-ante-escalation");
            int milestone=(bonus+1)*config.anteEscalationInterval();
            escalation.setTooltip(new Tooltip(NeoText.get("lute.round")+round+NeoText.get("lute.maximumTransferByRarity")+(milestone<=event.settings().rounds()&&!event.finished()?NeoText.get("lute.nextIncreaseAtRound")+milestone+". ":"")+NeoText.get("lute.actualTransferDependsOnTheLosingCollection")));
            box.getChildren().add(escalation);
        }
        box.getChildren().add(status);
        var buttons=new FlowPane(UiScale.px(8),UiScale.px(6));buttons.setAlignment(Pos.CENTER);
        buttons.setMinWidth(0);buttons.setPrefWrapLength(UiScale.px(310));
        // Latest earned award of each kind stays reviewable even after resume.
        for(var kind:LuteRewardCards.Kind.values()) {
            var award=personal.stream().filter(a->a.kind()==kind).reduce((a,b)->b).orElse(null);
            if(award==null) continue;
            Button open=button(awardTitle(award)+" · "+award.cards().size()+(award.cards().size()==1?NeoText.get("lute.card"):NeoText.get("lute.cards2"))+" (R"+award.match().round()+")",recent.contains(award));
            open.setId(switch(kind) {
                case VICTORY_LOOT -> "lute-victory-loot";
                case DRAW_LOOT -> "lute-draw-loot";
                case ANTE -> "lute-ante-loot";
                case REINFORCEMENT -> "lute-loss-reinforcements";
            });
            dashboardAction(open);open.setWrapText(true);open.setMaxWidth(UiScale.px(210));open.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);open.setOnAction(e->{if(award.player()!=0)showRewardHistory(session,overlay);else reveal(session,award,overlay);}); buttons.getChildren().add(open);
        }
        if(!buttons.getChildren().isEmpty()) box.getChildren().add(buttons);
        return box;
    }

    private static Label label(String text) {
        var l = new Label(text); l.getStyleClass().add("caption"); l.setWrapText(true); return l;
    }
    private static void dashboardAction(Button button){
        LuteDashboardView.action(button);
    }
    private static Button button(String text,boolean primary) {
        var b = new Button(text); b.getStyleClass().add(primary ? "btn-primary" : "btn-secondary"); return b;
    }
}
