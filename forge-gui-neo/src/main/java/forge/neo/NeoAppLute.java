package forge.neo;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.deck.DeckEditor;
import forge.neo.lute.LuteForgeCatalog;
import forge.neo.lute.LutePools;
import forge.neo.lute.LutePracticeSession;
import forge.neo.lute.LuteSetChoices;
import forge.neo.lute.LuteSaveStore;
import forge.neo.lute.LuteEventLibrary;
import forge.neo.lute.LuteEventOptions;
import forge.neo.lute.LutePresetStore;
import forge.neo.ui.LuteEventLibraryScreen;
import forge.neo.lute.LuteStartingEvent;
import forge.neo.lute.LuteTournament;
import forge.neo.lute.LuteMatchSeries;
import forge.neo.lute.LuteMatchResults;
import forge.neo.lute.LuteAutoProgress;
import forge.neo.ui.LuteTournamentLobbyScreen;
import forge.neo.ui.LuteTradeScreen;
import forge.neo.lute.LuteTradeCards;
import forge.neo.lute.LuteTradeConfig;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.ui.DeckBuilderScreen;
import forge.neo.ui.LuteLobbyScreen;
import forge.neo.ui.LuteSetupScreen;
import forge.neo.ui.TableScreen;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Small host adapter; the original modes have no dependency on LUTE internals. */
final class NeoAppLute {
    private final NeoApp app;
    private LutePracticeSession session;
    private List<CardEdition> editions;
    private List<LutePools.Card<PaperCard>> catalog;
    private LuteSetChoices choices;
    private boolean working;
    private TableBinder retiringBinder;
    private LuteEventLibrary library;
    private String activeEvent;
    private String activeName="";
    private LutePresetStore presets;
    NeoAppLute(NeoApp app) { this.app = app; }
    private LuteEventLibrary library() {
        if(library==null) library=LuteEventLibrary.profile();
        return library;
    }
    private LutePresetStore presets() {
        if(presets==null)presets=new LutePresetStore(library().root());
        return presets;
    }
    private LuteSaveStore saves() {
        if(activeEvent==null) throw new IllegalStateException(NeoText.get("lute.noActiveLUTEEvent"));
        return library().store(activeEvent);
    }
    boolean hasSession() { return session != null || library().hasEvents(); }
    LutePracticeSession sessionForTest() { return session; }

    void show() {
        if (working) return;
        if(session!=null && session.saveStatus().startsWith(NeoText.get("lute.notSaved"))&&!save(session)) {showLobby();return;}
        showEvents(null);
    }

    private void showEvents(String message) {
        if(working)return;
        working=true;
        Label title=new Label(NeoText.get("lute.yourLUTEEvents"));title.getStyleClass().add("home-title");
        Label status=new Label(NeoText.get("lute.readingSavedEvents"));
        VBox loading=new VBox(12,title,status);loading.getStyleClass().addAll("table-root","home");loading.setAlignment(Pos.CENTER);
        app.scene.setRoot(loading);app.applyScale();
        var lib=library();
        worker("LUTE-events",()->{
            try{
                var entries=lib.entries();
                Platform.runLater(()->{
                    working=false;if(app.scene.getRoot()!=loading)return;
                    app.scene.setRoot(new LuteEventLibraryScreen(entries,message,new LuteEventLibraryScreen.Actions(){
                        public void open(String id){restore(id);}
                        public void rename(String id,String name){
                            try{lib.rename(id,name);if(id.equals(activeEvent))activeName=lib.name(id);showEvents(NeoText.get("lute.eventRenamed"));}
                            catch(Exception ex){showEvents(NeoText.get("lute.renameFailed")+ex.getMessage());}
                        }
                        public void archive(String id){
                            try{lib.archive(id);if(id.equals(activeEvent)){session=null;activeEvent=null;activeName="";}showEvents(NeoText.get("lute.eventArchived"));}
                            catch(Exception ex){showEvents(NeoText.get("lute.couldNotArchive")+ex.getMessage());}
                        }
                        public void create(){showSetup();}
                        public void hallOfFame(){showHallOfFame();}
                        public void back(){app.showMainMenu();}
                    }));
                    app.applyScale();
                });
            }catch(Exception ex){
                Platform.runLater(()->{working=false;if(app.scene.getRoot()!=loading)return;
                    status.setText(NeoText.get("lute.couldNotListSavedEventsFilesLeft")+ex.getMessage());
                    var back=new javafx.scene.control.Button(NeoText.get("lute.mainMenu"));back.setOnAction(e->app.showMainMenu());loading.getChildren().add(back);
                });
            }
        });
    }

    private void showHallOfFame(){
        if(working)return;
        working=true;
        var status=new Label(NeoText.get("lute.readingCareerRecords"));
        var loading=new VBox(12,status);loading.getStyleClass().addAll("table-root","home");loading.setAlignment(Pos.CENTER);
        app.scene.setRoot(loading);app.applyScale();
        worker("LUTE-hall-of-fame",()->{
            try{
                var records=library().hallOfFame();
                Platform.runLater(()->{working=false;if(app.scene.getRoot()!=loading)return;
                    app.scene.setRoot(new forge.neo.ui.LuteHallOfFameScreen(records,()->showEvents(null)));app.applyScale();});
            }catch(Exception ex){Platform.runLater(()->{working=false;if(app.scene.getRoot()!=loading)return;
                status.setText(NeoText.get("lute.couldNotReadCareerRecordsSavedFiles"));
                var back=new javafx.scene.control.Button(NeoText.get("lute.back"));back.setOnAction(e->showEvents(null));loading.getChildren().add(back);});}
        });
    }

    private void restore(String id) {
        working = true;
        Label title = new Label("L.U.T.E.");
        title.getStyleClass().add("home-title");
        Label status = new Label(NeoText.get("lute.restoringSavedProgress"));
        status.getStyleClass().add("home-subtitle");
        status.setWrapText(true);
        VBox loading = new VBox(12, title, status);
        loading.getStyleClass().addAll("table-root", "home");
        loading.setAlignment(Pos.CENTER);
        app.scene.setRoot(loading);
        app.applyScale();
        worker("LUTE-load", () -> {
            try {
                var saved = library().store(id).load();
                String name=library().name(id);
                Platform.runLater(() -> {
                    working = false;
                    if (app.scene.getRoot() != loading) return;
                    if (saved == null) { showEvents(NeoText.get("lute.eventSaveIsMissing")); return; }
                    session = saved.session();
                    activeEvent=id;activeName=name;
                    session.saveStatus(saved.recovered()
                            ? NeoText.get("lute.recoveredPreviousValidSaveNewestSaveWas")
                            : NeoText.get("lute.restored") + java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM).format(saved.savedAt().atZone(java.time.ZoneId.systemDefault())));
                    advanceOrShowLobby();
                });
            } catch (Exception ex) {
                ex.printStackTrace();
                Platform.runLater(() -> {
                    working = false;
                    if (app.scene.getRoot() != loading) return;
                    status.setText(NeoText.get("lute.couldNotRestoreLUTE") + ex.getMessage());
                    javafx.scene.control.Button back = new javafx.scene.control.Button(NeoText.get("lute.mainMenu"));
                    back.setOnAction(e -> showEvents(null));
                    loading.getChildren().add(back);
                });
            }
        });
    }

    /** Small local atomic write, finished before allowing another match. */
    private boolean save(LutePracticeSession target) {
        try {
            if(target!=session) throw new IllegalStateException(NeoText.get("lute.cannotSaveADifferentEventIntoThis"));
            var time = saves().save(target);
            target.saveStatus(NeoText.get("lute.saved") + java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.MEDIUM).format(time.atZone(java.time.ZoneId.systemDefault())));
            return true;
        } catch (Exception ex) {
            ex.printStackTrace();
            target.saveStatus(NeoText.get("lute.notSaved2") + ex.getMessage() + NeoText.get("lute.yourCurrentProgressRemainsInMemory"));
            return false;
        }
    }

    private void showSetup() {
        if (working) return;
        if (catalog != null) { setupReady(); return; }
        working = true;
        Label title = new Label("L.U.T.E.");
        title.getStyleClass().add("home-title");
        Label status = new Label(NeoText.get("lute.readingEligibleExpansions"));
        VBox loading = new VBox(10, title, status);
        loading.getStyleClass().addAll("table-root", "home");
        loading.setAlignment(Pos.CENTER);
        app.scene.setRoot(loading);
        app.applyScale();
        worker("LUTE-catalog", () -> {
            try {
                var e = LuteForgeCatalog.editions();
                var codes = e.stream().map(CardEdition::getCode).distinct().toList();
                var c = LuteForgeCatalog.cards(codes);
                var pick = new LuteSetChoices(codes, c);
                Platform.runLater(() -> {
                    editions = e; catalog = c; choices = pick; working = false;
                    if (app.scene.getRoot() == loading) setupReady();
                });
            } catch (Throwable ex) {
                ex.printStackTrace();
                Platform.runLater(() -> {
                    working = false;
                    if (app.scene.getRoot() == loading) {
                        status.setText(NeoText.get("lute.couldNotLoadExpansions") + ex.getMessage());
                        javafx.scene.control.Button back = new javafx.scene.control.Button(NeoText.get("lute.mainMenu"));
                        back.setOnAction(e -> app.showMainMenu());
                        loading.getChildren().add(back);
                    }
                });
            }
        });
    }

    private void setupReady() {
        final LuteSetupScreen screen = new LuteSetupScreen(editions, choices, presets(),new LuteSetupScreen.Actions() {
            @Override public void generate(String name,LuteEventOptions options) {
                generateSession(name,options);
            }
            @Override public void back() { showEvents(null); }
        });
        app.scene.setRoot(screen);
        app.applyScale();
    }

    private void generateSession(String name,LuteEventOptions options) {
        if (working || !(app.scene.getRoot() instanceof LuteSetupScreen screen)) return;
        working = true;
        final long seed = ThreadLocalRandom.current().nextLong();
        final var lib=library(); final var presetStore=presets();
        worker("LUTE-pools", () -> {
            try {
                var supply=options.sharedCopies()==0?null:forge.neo.lute.LuteSharedSupply.create(options.pool(),options.sharedCopies(),catalog);
                var participants = supply==null?LuteStartingEvent.create(options.pool(), options.players(), seed, catalog)
                        :options.protectReinforcements()?LuteStartingEvent.createSharedProtected(options.pool(),options.players(),seed,supply,options.rewards(),forge.neo.lute.LuteReinforcementReserve.packs(options.tournament(),options.rewards(),options.progression())):LuteStartingEvent.createShared(options.pool(),options.players(),seed,supply);
                if(options.pool().sealed()&&options.collectionLimit().enabled())
                    for(var participant:participants)if(forge.neo.lute.LuteCollectionLimit.count(participant.startingPool())>options.collectionLimit().maximum())
                        throw new IllegalArgumentException(NeoText.get("lute.aSealedOpeningExceedsTheCollectionLimit"));
                var next = new LutePracticeSession(participants, seed, options.pool());
                if(supply!=null)next.configureShared(supply);
                next.configureSeries(options.progression(),options.qualifyingPlaces());
                next.configureCollectionLimit(options.collectionLimit());
                next.configureRecycling(options.recycleEliminated());
                next.configureProtection(options.protectReinforcements());
                if (options.tournament() != null) next.startTournament(options.tournament(),options.rewards());
                next.configureTrading(options.trading());next.configureAiProfiles(options.aiProfiles());
                var created=lib.create(name,next);
                String warning="";
                try {presetStore.remember(options);} catch(Exception ex){warning=NeoText.get("lute.lastSetupCouldNotBeRemembered")+ex.getMessage();}
                String savedStatus=NeoText.get("lute.saved")+java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.MEDIUM)
                        .format(created.savedAt().atZone(java.time.ZoneId.systemDefault()))+warning;
                Platform.runLater(() -> {
                    working = false;
                    if (app.scene.getRoot() == screen) {
                        session=next;activeEvent=created.id();activeName=name;next.saveStatus(savedStatus);advanceOrShowLobby();
                    }
                });
            } catch (Throwable ex) {
                ex.printStackTrace();
                Platform.runLater(() -> {
                    working = false;
                    if (app.scene.getRoot() == screen) screen.setBusy(false, NeoText.get("lute.cannotGenerate") + ex.getMessage());
                });
            }
        });
    }

    private boolean historicalEvent(){return activeEvent!=null&&(library().hasSuccessor(activeEvent)||library().retired(activeEvent));}

    private void retireCurrentSeries(){
        if(working||session==null||session.series()==null||!session.series().canContinue(session.tournament())||historicalEvent())return;
        var alert=new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION,
                NeoText.get("lute.endThisSeriesItsTournamentsCardsAnd"),
                javafx.scene.control.ButtonType.CANCEL,javafx.scene.control.ButtonType.OK);
        alert.setTitle(NeoText.get("lute.endLUTESeries"));alert.setHeaderText(NeoText.get("lute.endThisSeriesPermanently"));
        if(alert.showAndWait().orElse(javafx.scene.control.ButtonType.CANCEL)!=javafx.scene.control.ButtonType.OK)return;
        if(!save(session)){showLobby();return;}
        try{library().retireSeries(activeEvent);showEvents(NeoText.get("lute.seriesEndedYourHistoryIsPreserved"));}
        catch(Exception e){session.message(NeoText.get("lute.couldNotEndSeries")+e.getMessage());showLobby();}
    }

    private void continueCurrentSeries(){
        if(working||session==null||!session.canContinueSeries()||library().retired(activeEvent))return;
        final var parent=session;final var id=activeEvent;
        // Child creation always derives from the durable parent, not mutable UI state.
        if(!historicalEvent()&&!save(parent)){showLobby();return;}
        working=true;
        var title=new Label("L.U.T.E.");title.getStyleClass().add("home-title");
        var status=new Label(NeoText.get("lute.preparingTheNextTournament"));
        var loading=new VBox(10,title,status);loading.setAlignment(Pos.CENTER);loading.getStyleClass().addAll("table-root","home");
        app.scene.setRoot(loading);app.applyScale();
        worker("LUTE-series",()->{
            try{
                var continued=library().continueSeries(id);
                Platform.runLater(()->{
                    working=false;if(app.scene.getRoot()!=loading||session!=parent)return;
                    session=continued.loaded().session();activeEvent=continued.id();activeName=continued.name();
                    session.saveStatus(continued.loaded().recovered()?NeoText.get("lute.recoveredPriorValidSave"):NeoText.get("lute.savedCollectionsCarriedForward"));
                    advanceOrShowLobby();
                });
            }catch(Exception ex){
                ex.printStackTrace();
                Platform.runLater(()->{
                    working=false;if(app.scene.getRoot()!=loading||session!=parent)return;
                    parent.message(NeoText.get("lute.continuationUnavailable")+ex.getMessage());showLobby();
                });
            }
        });
    }

    private void showLobby() {
        if (session == null) { showEvents(null); return; }
        if(session.pendingAnte()!=null){showAnteChoice();return;}
        if (session.tournament() != null) {
            boolean successor=library().hasSuccessor(activeEvent), retired=library().retired(activeEvent);
            boolean historical=successor||retired;
            app.scene.setRoot(new LuteTournamentLobbyScreen(session, activeName,successor,retired,new LuteTournamentLobbyScreen.Actions() {
                @Override public void editDeck() { NeoAppLute.this.editDeck(); }
                @Override public void newDeck() { showDecks(true); }
                @Override public void changeDeck() { showDecks(false); }
                @Override public void collection() { showCollection(); }
                @Override public void trade() { showTrading(); }
                @Override public void discard() { showDiscard(); }
                @Override public void play(LuteTournament.Match m) {
                    playMatch(m.first() == 0 ? m.second() : m.first(), gamesFor(session.tournament()), m);
                }
                @Override public void resumeAi() { advanceOrShowLobby(); }
                @Override public void newPool() { if(historical||NeoAppLute.this.save(session))showEvents(null); }
                @Override public void continueSeries(){continueCurrentSeries();}
                @Override public void retireSeries(){retireCurrentSeries();}
                @Override public void save() { if(historical||NeoAppLute.this.save(session)) advanceOrShowLobby(); else showLobby(); }
                @Override public void back() {
                    if (historical||NeoAppLute.this.save(session)) app.showMainMenu(); else showLobby();
                }
            }));
            app.applyScale();
            return;
        }
        app.scene.setRoot(new LuteLobbyScreen(session, new LuteLobbyScreen.Actions() {
            @Override public void editDeck() { NeoAppLute.this.editDeck(); }
                @Override public void newDeck() { showDecks(true); }
                @Override public void changeDeck() { showDecks(false); }
                @Override public void collection() { showCollection(); }
                @Override public void trade() { showTrading(); }
            @Override public void play(int opponent, int games) { playMatch(opponent, games, null); }
            @Override public void newPool() { if(NeoAppLute.this.save(session))showEvents(null); }
            @Override public void save() { NeoAppLute.this.save(session); showLobby(); }
            @Override public void back() {
                if (NeoAppLute.this.save(session)) app.showMainMenu();
                else showLobby();
            }
        }));
        app.applyScale();
    }

    private List<LutePools.Card<PaperCard>> tradeCatalog;
    private LutePracticeSession tradeCatalogOwner;
    private LuteTradeScreen.ViewOptions lastTradeView;
    private void showTrading() { showTrading(lastTradeView==null?LuteTradeScreen.loadViewOptions():lastTradeView,null); }
    private void showTrading(LuteTradeScreen.ViewOptions options,LuteTradeCards.Trade received) {
        if(working || session==null || historicalEvent()) return;
        app.scene.setRoot(new LuteTradeScreen(session,new LuteTradeScreen.Actions() {
            @Override public void exchange(List<PaperCard> offer,LuteTradeCards.Color color,LuteTradeCards.Direction direction) {
                if(working || !(app.scene.getRoot() instanceof LuteTradeScreen screen)) return;
                var view=screen.viewOptions();lastTradeView=view;LuteTradeScreen.rememberViewOptions(view);
                LuteTradeCards.Trade committed=null;
                var exchanging=session;
                var oldDeck=exchanging.deckState();
                var oldOwned=exchanging.owned(0);
                String oldMessage=exchanging.message();
                try {
                    // Restored sessions may not have loaded the full set catalog yet.
                    if(exchanging.sharedStock())tradeCatalog=List.of();
                    else if(catalog!=null) tradeCatalog=catalog;
                    else if(tradeCatalogOwner!=exchanging) {
                        var sets=switch(exchanging.tradeConfig().scope()) {
                            case OWN_SET -> exchanging.settings().sealed()?exchanging.settings().sets():List.of(exchanging.players().get(0).edition());
                            case TOURNAMENT_SETS -> exchanging.settings().sets();
                            case ALL_SETS -> LuteForgeCatalog.editions().stream().map(CardEdition::getCode).distinct().toList();
                        };
                        tradeCatalog=LuteForgeCatalog.cards(sets);
                    }
                    tradeCatalogOwner=exchanging;
                    var affected=exchanging.tradeAffectedDecks(offer);
                    var trade=exchanging.trade(offer,color,direction,tradeCatalog);
                    exchanging.message((trade.receivedCards().size()==1?NeoText.get("lute.received")+trade.received().getName()+" ("+trade.received().getEdition()+").":NeoText.get("lute.received")+trade.receivedCards().size()+" "+LuteTradeCards.rarity(trade.received())+NeoText.get("lute.cards"))+(affected.isEmpty()?"":NeoText.get("lute.reviewUpdatedDecks")+String.join(", ",affected)+"."));
                    if(!save(exchanging)) {
                        exchanging.rollbackTrade(trade,oldDeck,oldOwned);
                        exchanging.message(NeoText.get("lute.exchangeCanceledBecauseItCouldNotBe")+oldMessage);
                    } else committed=trade;
                } catch(RuntimeException ex) { exchanging.message(NeoText.get("lute.exchangeNotCompleted")+ex.getMessage()); }
                showTrading(view,committed);
            }
            @Override public void back() {
                if(app.scene.getRoot() instanceof LuteTradeScreen screen){lastTradeView=screen.viewOptions();LuteTradeScreen.rememberViewOptions(lastTradeView);}
                showLobby();
            }
        },options,received));
        app.applyScale();
    }

    private void showDiscard() {
        if(working||session==null||historicalEvent()||!session.canDiscard())return;
        app.scene.setRoot(new forge.neo.ui.LuteDiscardScreen(session,new forge.neo.ui.LuteDiscardScreen.Actions(){
            public void back(){showLobby();}
            public void discard(List<PaperCard> cards){
                if(working||session==null||historicalEvent()||!session.canDiscard())return;
                var target=session;var before=target.deckState();var owned=target.owned(0);
                try {
                    var affected=target.tradeAffectedDecks(cards);
                    var record=target.discard(cards);
                    target.message(NeoText.get("lute.removed")+cards.size()+NeoText.get("lute.cardS")+(target.sharedStock()?NeoText.get("lute.returnedToTheSharedReserve"):".")
                        +(affected.isEmpty()?"":NeoText.get("lute.reviewUpdatedDecks")+String.join(", ",affected)+"."));
                    if(!save(target)){
                        target.rollbackDiscard(record,before,owned);
                        target.message(NeoText.get("lute.discardCanceledSaveFailedAllCardsRestored"));
                    }
                }catch(RuntimeException ex){target.message(NeoText.get("lute.discardNotCompleted")+ex.getMessage());}
                if(target.canDiscard())showDiscard();else showLobby();
            }
        }));app.applyScale();
    }

    private void showCollection() {
        if(working||session==null)return;
        app.scene.setRoot(new forge.neo.ui.LuteCollectionScreen(session,this::showLobby));app.applyScale();
    }
    private boolean changeBuild(Runnable mutation,String success) {
        if(working||session==null||historicalEvent()||session.eliminated(0))return false;
        var prior=session.deckState();
        try{
            mutation.run();session.message(success);
            if(save(session))return true;
            session.restoreDeckState(prior);
            session.message(NeoText.get("lute.deckChangeCanceledBecauseItCouldNot"));
        }catch(RuntimeException ex){session.message(NeoText.get("lute.deckChangeNotCompleted")+ex.getMessage());}
        return false;
    }
    private void showDecks(boolean creating) {
        if(working||session==null||historicalEvent()||session.antePendingHuman()||session.eliminated(0))return;
        app.scene.setRoot(new forge.neo.ui.LuteDecksScreen(session,creating,new forge.neo.ui.LuteDecksScreen.Actions(){
            public void create(String name){
                if(changeBuild(()->session.createDeck(name),NeoText.get("lute.newDeckCreated")))editDeck();else showDecks(true);
            }
            public void select(String name){
                if(changeBuild(()->session.switchDeck(name),NeoText.get("lute.activeDeckChanged")))showLobby();else showDecks(false);
            }
            public void rename(String old,String name){
                changeBuild(()->session.renameDeck(old,name),NeoText.get("lute.deckRenamed"));showDecks(false);
            }
            public void delete(String name){
                changeBuild(()->session.deleteDeck(name),NeoText.get("lute.buildDeletedAllOwnedCardsKept"));showDecks(false);
            }
            public void back(){showLobby();}
        }));app.applyScale();
    }

    private void editDeck() {
        if(working||session==null||historicalEvent()||session.antePendingHuman()||session.eliminated(0))return;
        final LutePracticeSession editing = session;
        final Deck[] lastSaved = { new Deck(editing.humanDeck()) };
        var editor = DeckEditor.copyOf(editing.editorContext(() -> {
            String oldMessage = editing.message();
            editing.message(editing.deckProblem() == null ? NeoText.get("lute.deckReadyForYourNextMatch")
                    : NeoText.get("lute.deckSavedAsAWorkInProgress"));
            if (!save(editing)) {
                editing.restoreHumanDeck(lastSaved[0]);
                editing.message(oldMessage);
                // Native editor catches this and stays dirty; it must not display a
                // successful save when the durable write failed.
                throw new java.io.UncheckedIOException(new java.io.IOException(editing.saveStatus()));
            }
            lastSaved[0] = new Deck(editing.humanDeck());
        }), editing.humanDeck());
        app.builder = new DeckBuilderScreen(editor, app.cardWidth, () -> {
            app.builder = null; showLobby();
        });
        app.scene.setRoot(app.builder);
        app.applyScale();
    }

    // This is an entry/settlement transition, not a generic redraw. Returning
    // from a deck editor or a stopped/failed simulation must not restart work.
    private void advanceOrShowLobby() {
        if(working || session==null) return;
        if(session.pendingAnte()!=null){showAnteChoice();return;}
        if(retiringBinder!=null) {
            session.message(NeoText.get("lute.thePreviousGameEngineIsStillClosing"));
            showLobby(); return;
        }
        if(session.tournament()!=null && LuteAutoProgress.next(session.tournament())!=null &&
                !session.saveStatus().startsWith(NeoText.get("lute.notSaved"))) {
            simulateMatches(); return;
        }
        showLobby();
    }

    private void playMatch(int opponent, int games, LuteTournament.Match pairing) {
        if (working || session == null || session.pendingAnte()!=null || opponent < 1 || opponent >= session.players().size()) return;
        if(retiringBinder!=null) {
            session.message(NeoText.get("lute.thePreviousGameEngineIsStillClosing2"));
            showLobby();return;
        }
        if (pairing != null && !session.tournament().pending().contains(pairing)) return;
        String problem = session.deckProblem();
        if (problem != null) { session.message(problem); showLobby(); return; }
        final LutePracticeSession playing = session;
        playing.select(opponent, games);
        if (!save(playing)) { showLobby(); return; }
        final Deck mine = new Deck(playing.humanDeck());
        final Deck theirs = new Deck(playing.players().get(opponent).deck());
        final List<Deck> opponents = List.of(theirs);
        final var seating=new forge.neo.lute.LuteSeating(playing.settings().deckSize(),playing.playerName(opponent));
        final NeoFormat format = NeoFormat.SELLADO;
        app.lastFormat = format;
        app.lastOpponentDecks = opponents;
        app.lastTeams = null;
        app.table = new TableScreen(app.cardWidth, app.sideWidth);
        app.table.getDetailPanel().setTextZoom(NeoSettings.getDouble(NeoSettings.TEXT_ZOOM, 1.15));
        app.showTable();
        final TableBinder binder = new TableBinder(app.table);
        app.binder = binder;
        app.noRestartFor = binder;
        // The host can abandon a stalled/crashed game before its worker returns.
        // Handle that exactly once, in the same durable tournament slot.
        binder.setOnAbandoned(why -> {
            working = false;
            retiringBinder = binder;
            if (app.noRestartFor == binder) app.noRestartFor = null;
            if (session != playing) return;
            if (why == TableBinder.Abandon.QUIT) {
                if (pairing != null) recordTournament(playing, LuteTournament.Result.forfeit(pairing,
                        pairing.first() == 0 ? LuteMatchSeries.Outcome.SECOND : LuteMatchSeries.Outcome.FIRST),
                        freezeMatch(playing,pairing,seating,mine,theirs));
                else playing.record(LutePracticeSession.Outcome.LOSS);
            } else {
                playing.message(NeoText.get("lute.matchInterruptedBeforeACompleteResultPairing"));
            }
            save(playing);
            // The stock host finishes its own navigation synchronously. Return
            // to the event afterwards, but do not run a second engine while
            // the abandoned worker might still be alive.
            Platform.runLater(()->{if(session==playing&&!working)advanceOrShowLobby();});
        });
        app.table.setPrompt(NeoText.get("lute.preparingLUTEMatch"));
        final boolean autoMana = NeoSettings.autoPayMana();
        final String ai = playing.aiProfile(opponent);
        working = true;
        worker("Game-LUTE", () -> {
            LutePracticeSession.Outcome outcome = LutePracticeSession.Outcome.NO_RESULT;
            String error = null;
            LuteTournament.Result tournamentResult = null;
            LutePracticeSession.LootSnapshot lootSource=null;
            try {
                var result = NeoGame.play(mine, 1, NeoMatchUI.Mode.HUMAN, 86400,
                        false, binder, ai, autoMana, format, opponents, games,
                        seating, NeoMatchUI.Ending.LUTE);
                // A single game's outcome is not a complete match result.
                if (pairing != null) {
                    tournamentResult = LuteMatchResults.fromEngine(playing.tournament().settings().matchFormat(),
                            pairing, result, pairing.first() != 0, true);
                    if(tournamentResult!=null) lootSource=freezeMatch(playing,pairing,seating,mine,theirs);
                } else {
                    // Seat IDs, never names: a human may use the same nickname as a rival.
                    var practiceFormat=games==3?LuteMatchSeries.Format.BO3:LuteMatchSeries.Format.BO1;
                    var mapped=LuteMatchResults.fromEngine(practiceFormat,new LuteTournament.Match(1,1,0,opponent),result,false,true);
                    if(mapped!=null) outcome=switch(mapped.outcome()) {
                        case FIRST -> LutePracticeSession.Outcome.WIN;
                        case SECOND -> LutePracticeSession.Outcome.LOSS;
                        case DRAW -> LutePracticeSession.Outcome.NO_RESULT;
                    };
                }
            } catch (Throwable ex) {
                ex.printStackTrace();
                // If the player explicitly conceded the whole match, an
                // engine failure during teardown must not erase that loss.
                var ui=binder.getMatchUi();
                if(ui!=null && ui.luteMatchForfeited()) {
                    if(pairing!=null) {
                        tournamentResult=LuteTournament.Result.forfeit(pairing,pairing.first()==0?
                                LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST);
                        lootSource=playing.usesOpponentLoot()?playing.freezeLoot(pairing,
                            pairing.first()==0?mine:theirs,pairing.first()==0?theirs:mine):null;
                    } else outcome=LutePracticeSession.Outcome.LOSS;
                } else error = NeoText.get("lute.matchError") + ex.getMessage();
            } finally {
                final var finalOutcome = outcome;
                final var finalError = error;
                final var recordedResult = tournamentResult;
                final var frozenLoot=lootSource;
                Platform.runLater(() -> {
                    if (binder.isAbandoned()) {
                        if (app.abandonedBinder == binder) app.abandonedBinder = null;
                        if(retiringBinder==binder) {
                            retiringBinder=null;
                            if(session==playing && app.scene.getRoot() instanceof LuteTournamentLobbyScreen && !working)
                                advanceOrShowLobby();
                        }
                        return; // The abandonment callback already recorded or preserved the pairing.
                    }
                    working = false;
                    if (app.binder == binder) app.binder = null;
                    if (app.noRestartFor == binder) app.noRestartFor = null;
                    if (session == playing) {
                        boolean recorded=false;
                        if (finalError != null) playing.message(finalError);
                        else if (pairing != null) recorded=recordTournament(playing, recordedResult,frozenLoot);
                        else playing.record(finalOutcome);
                        boolean saved=save(playing);
                        if(saved && recorded) advanceOrShowLobby();
                        else showLobby();
                    }
                });
            }
        });
    }

    private static int gamesFor(LuteTournament event) {
        return switch (event.settings().matchFormat()) {
            case BO1 -> 1;
            case BO3 -> 3;
            case BO2 -> 2;
        };
    }

    private LutePracticeSession.LootSnapshot freezeMatch(LutePracticeSession playing,LuteTournament.Match pairing,
                  forge.neo.lute.LuteSeating seating,Deck mine,Deck theirs) {
        if(!playing.usesOpponentLoot()) return null;
        try {
            var human=seating.humanDeck(mine);
            var ai=seating.opponentDeck(theirs);
            return playing.freezeLoot(pairing,pairing.first()==0?human:ai,pairing.first()==0?ai:human);
        } catch(RuntimeException ex) {
            // A forced in-game quit can race engine teardown. Still record the
            // confirmed loss; use the legal pre-match decks if live seats vanished.
            System.err.println("LUTE match-time deck capture unavailable; retaining pre-match cards: "+ex.getMessage());
            return playing.freezeLoot(pairing,pairing.first()==0?mine:theirs,pairing.first()==0?theirs:mine);
        }
    }

    private boolean recordTournament(LutePracticeSession playing, LuteTournament.Result result) {
        return recordTournament(playing,result,result==null||!playing.usesOpponentLoot()?null:
                playing.freezeLoot(result.match(),result.match().first()==0?playing.humanDeck():playing.players().get(result.match().first()).deck(),result.match().second()==0?playing.humanDeck():playing.players().get(result.match().second()).deck()));
    }
    private boolean recordTournament(LutePracticeSession playing, LuteTournament.Result result,LutePracticeSession.LootSnapshot snapshot) {
        if (result == null) {
            playing.message(NeoText.get("lute.noCompleteEngineResultThisPairingIs"));
            return false;
        }
        try {
            if(snapshot!=null&&snapshot.choice()==null&&playing.stageAnteChoice(result,snapshot)){
                playing.message(playing.humanClaimsAnte()?NeoText.get("lute.matchWonChooseYourAnteLootBefore"):NeoText.get("lute.matchLostChooseTheCardsToSurrender"));
                return true;
            }
            List<LutePools.Card<PaperCard>> rewardCatalog = List.of();
            if (!playing.sharedStock() && playing.rewards().reinforcement() && playing.tournament().pending().size() == 1) {
                // A restored tournament may not have opened setup in this process.
                rewardCatalog = catalog != null ? catalog : LuteForgeCatalog.cards(
                        playing.rewards().scope() == forge.neo.lute.LuteRewardConfig.Scope.ALL_SETS
                        ? LuteForgeCatalog.editions().stream().map(CardEdition::getCode).distinct().toList()
                        : playing.settings().sets());
            }
            playing.recordTournament(result,rewardCatalog,snapshot);
            // Keep the player's outcome visible even when the last table to
            // finish was an unrelated AI draw/win. The board shows AI results.
            var last=playing.tournament().history().stream()
                    .filter(r->r.match().first()==0||r.match().second()==0)
                    .reduce((a,b)->b).orElse(null);
            if(last==null) playing.message(NeoText.get("lute.aiMatchRecorded"));
            else {
                int rival=last.match().first()==0?last.match().second():last.match().first();
                boolean win=(last.outcome()==LuteMatchSeries.Outcome.FIRST)==(last.match().first()==0);
                String outcome=last.outcome()==LuteMatchSeries.Outcome.DRAW?NeoText.get("lute.drawAgainst"):
                        win?NeoText.get("lute.wonAgainst"):NeoText.get("lute.lostAgainst");
                int cards=playing.awards().stream().filter(a->a.player()==0&&a.match().equals(last.match()))
                        .mapToInt(a->a.cards().size()).sum();
                playing.message(NeoText.get("lute.yourLastMatch")+outcome+playing.playerName(rival)
                        +(last.completion()==LuteTournament.Completion.FORFEIT?NeoText.get("lute.concession"):".")
                        +(cards>0?" "+cards+NeoText.get("lute.rewardCardsAddedToYourPool"):""));
            }
            return true;
        } catch (RuntimeException ex) {
            playing.message(NeoText.get("lute.pairingRemainsPending") + ex.getMessage());
            return false;
        }
    }

    private void showAnteChoice(){
        var playing=session;
        if(playing==null||playing.pendingAnte()==null)return;
        var screen=new forge.neo.ui.LuteAnteChoiceScreen(playing,picks->{
            if(session!=playing||playing.pendingAnte()==null)return;
            try{
                if(playing.saveStatus().startsWith(NeoText.get("lute.notSaved"))&&!save(playing)){showLobby();return;}
                var pending=playing.pendingAnte();
                var snapshot=playing.chosenAnte(picks);
                boolean recorded=recordTournament(playing,pending.result(),snapshot);
                if(save(playing)&&recorded)advanceOrShowLobby();else showLobby();
            }catch(RuntimeException ex){playing.message(NeoText.get("lute.anteSelectionFailed")+ex.getMessage());showLobby();}
        },()->{if(save(playing))showEvents(null);else showLobby();},ante->{
            if(session!=playing||playing.pendingAnte()==null||app.scene.getRoot()!=ante)return;
            // The collection is read-only. Return to the exact suspended screen
            // so temporary selections, candidate ordering and scrolls survive.
            app.scene.setRoot(new forge.neo.ui.LuteCollectionScreen(playing,()->{
                if(session==playing&&playing.pendingAnte()!=null){
                    app.scene.setRoot(ante);app.applyScale();
                }
            },true));app.applyScale();
        });
        app.scene.setRoot(screen);app.applyScale();
    }

    private void simulateMatches() {
        if (working || session == null || session.pendingAnte()!=null || retiringBinder!=null ||
                LuteAutoProgress.next(session.tournament())==null) return;
        var playing = session;
        if (!save(playing)) { showLobby(); return; }
        Label title = new Label(NeoText.get("lute.completingTournamentMatches"));
        title.getStyleClass().add("home-title");
        Label message = new Label(NeoText.get("lute.preparingAiMatches"));
        message.setId("lute-ai-match");
        message.getStyleClass().add("home-subtitle");
        Label completed = new Label(NeoText.get("lute.completedMatchesAreSavedAutomatically"));
        completed.setId("lute-ai-completed");
        completed.getStyleClass().add("caption");
        var progress = new javafx.scene.control.ProgressBar(0);
        progress.setPrefWidth(480);
        progress.setStyle("-fx-accent: -neo-accent;");
        var stop = new java.util.concurrent.atomic.AtomicBoolean();
        var cancel = new javafx.scene.control.Button(NeoText.get("lute.stopAfterCurrentMatch"));
        cancel.setId("lute-ai-stop");
        cancel.getStyleClass().add("btn-secondary");
        cancel.setOnAction(e -> { stop.set(true); cancel.setDisable(true); cancel.setText(NeoText.get("lute.stoppingAfterCurrentMatch")); });
        VBox panel = new VBox(16,title,message,progress,completed,cancel);
        panel.getStyleClass().add("lute-panel");panel.setMaxSize(600,250);
        panel.setPadding(new javafx.geometry.Insets(24));panel.setAlignment(Pos.CENTER);
        var loading = new javafx.scene.layout.StackPane(panel);
        loading.setId("lute-ai-progress");
        loading.getStyleClass().addAll("table-root","home","lute-screen");
        app.scene.setRoot(loading); app.applyScale();
        working = true;
        worker("LUTE-AI-matches", () -> {
            int done = 0;
            int lastRound = -1, roundTotal = 0, roundDone = 0;
            boolean failed = false;
            while (!stop.get()) {
                var event=playing.tournament();
                var pairing=LuteAutoProgress.next(event);
                if(pairing==null) break;
                if(pairing.round()!=lastRound) {
                    lastRound=pairing.round();roundTotal=event.pending().size();roundDone=0;
                }
                final int current=roundDone+1,total=roundTotal;
                Platform.runLater(() -> {
                    progress.setProgress((double)(current-1)/total);
                    message.setText(NeoText.get("lute.round")+pairing.round()+NeoText.get("lute.match")+current+" / "+total
                        + " · " + playing.playerName(pairing.first()) + NeoText.get("lute.vs") + playing.playerName(pairing.second()));
                });
                try {
                    LuteTournament.Result result=null;
                    // Elimination requires an actual decisive match. Replay a
                    // real draw, but do not loop forever or invent a winner.
                    for(int attempt=0;attempt<3;attempt++) {
                        result = forge.neo.lute.LuteAiSimulation.play(pairing,
                            event.settings().matchFormat(),
                            playing.players().get(pairing.first()).deck(),
                            playing.players().get(pairing.second()).deck(),playing.playerName(pairing.first()),playing.playerName(pairing.second()),
                            playing.aiProfile(pairing.first()),playing.aiProfile(pairing.second()));
                        if(result==null || event.settings().format()!=LuteTournament.Format.ELIMINATION || result.decisive()) break;
                        result=null;
                        if(stop.get())break;
                        Platform.runLater(()->message.setText(NeoText.get("lute.eliminationTieReplaying")+playing.playerName(pairing.first())+NeoText.get("lute.vs")+playing.playerName(pairing.second())));
                    }
                    if(result==null) {
                        playing.message(NeoText.get("lute.aiMatchDidNotProduceARecordable"));
                        failed=true;break;
                    }
                    if(!recordTournament(playing, result)) {failed=true;break;}
                    if(!save(playing)) {failed=true;break;}
                    done++;roundDone++;
                    final int count=done;
                    final double fraction=(double)roundDone/roundTotal;
                    Platform.runLater(() -> {progress.setProgress(fraction);completed.setText(count+NeoText.get("lute.aiMatchEsCompletedAndSaved"));});
                } catch (Throwable ex) {
                    ex.printStackTrace();
                    playing.message(NeoText.get("lute.aiMatchFailedPairingRemainsPending") + ex.getMessage());
                    failed=true;break;
                }
            }
            if(!failed && stop.get() && LuteAutoProgress.next(playing.tournament())!=null)
                playing.message(NeoText.get("lute.aiProgressionPausedCompletedResultsAreSaved"));
            Platform.runLater(() -> {
                working = false;
                if (session == playing && app.scene.getRoot()==loading) showLobby();
            });
        });
    }

    private static void worker(String name, Runnable runnable) {
        Thread t = new Thread(runnable, name);
        t.setDaemon(true); t.start();
    }
}
