package forge.neo.lute;

import forge.neo.NeoText;

import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.draft.DraftDeckContext;
import forge.util.storage.StorageBase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Random;
import java.util.Objects;

/**
 * Isolated practice or tournament session. DeckGroup is used only as
 * an in-memory adapter for the existing human pool editor; AI participants
 * remain in our own list (no eight-player serializer). Nothing is written
 * to the existing Draft/Sealed stores.
 */
public final class LutePracticeSession {
    public enum Outcome { WIN, LOSS, NO_RESULT }
    public static final int MAX_DECKS = 24;
    private String activeDeck = "Deck 1";
    private final Map<String,Deck> otherDecks = new LinkedHashMap<>();
    private final List<LuteStartingEvent.Participant> players;
    private final long seed;
    private long tradeStyleSeed;
    long tradeStyleSeed(){return tradeStyleSeed;}
    void restoreTradeStyleSeed(long value){tradeStyleSeed=value;}
    private List<String> rivalNames;
    private List<String> aiProfiles = LuteAiProfiles.DEFAULT;
    private List<String> assignedProfiles;
    private final LutePools.Settings settings;
    private int opponent = 1, games = 1;
    private String saveStatus = NeoText.get("lute.notYetSaved");
    private boolean resultsShown;
    /** UI-only state; a saved completed event can show results again after reload. */
    public boolean markResultsShown(){if(resultsShown)return false;resultsShown=true;return true;}
    private final PoolStorage storage = new PoolStorage();
    private int wins, losses;
    private LuteTournament tournament;
    private LuteSeries series;
    private LuteSharedSupply shared;
    private boolean recycleEliminated, protectReinforcements;
    public boolean protectReinforcements(){return protectReinforcements;}
    public void configureProtection(boolean enabled){
        if(tournament!=null)throw new IllegalStateException(NeoText.get("lute.protectionIsFixedAtCreation"));
        if(enabled&&!sharedStock())throw new IllegalArgumentException(NeoText.get("lute.protectionRequiresFiniteSharedStock"));
        protectReinforcements=enabled;
    }
    private LuteReinforcementReserve.Budget initialProtection(LuteTournament.Settings t,LuteRewardConfig r){
        if(!protectReinforcements)return null;
        if(t==null||!r.reinforcement())throw new IllegalArgumentException(NeoText.get("lute.protectionRequiresLossReinforcements"));
        int grants=LuteReinforcementReserve.packs(t,r,series);
        return new LuteReinforcementReserve.Budget(settings,LuteReinforcementReserve.amounts(r,grants),r,grants);
    }
    // Preserve the original event option for presets and saves, not a live holdback.
    public Map<LutePools.Rarity,Integer> protectedRemaining(){return LuteReinforcementReserve.zero();}
    public Map<LutePools.Rarity,Integer> protectedCopies(){return LuteReinforcementReserve.zero();}
    public String continuationReserveProblem(){return null;}
    private final List<LuteEliminationRecycling.Return> recycled=new ArrayList<>();
    public boolean recycleEliminated(){return recycleEliminated;}
    public List<LuteEliminationRecycling.Return> recycled(){return List.copyOf(recycled);}
    public boolean collectionReturned(int seat){return recycled.stream().anyMatch(r->r.player()==seat);}
    public boolean battleRoyal(){return tournament!=null&&tournament.battleRoyal();}
    public boolean eliminated(int seat){return collectionReturned(seat)||battleRoyal()&&tournament.depleted(seat);}
    public void configureRecycling(boolean enabled){
        if(tournament!=null||!recycled.isEmpty())throw new IllegalStateException(NeoText.get("lute.eliminationRecyclingIsFixedAtCreation"));
        if(enabled&&!sharedStock())throw new IllegalArgumentException(NeoText.get("lute.eliminationRecyclingRequiresFiniteSharedStock"));
        recycleEliminated=enabled;
    }
    private LuteCollectionLimit collectionLimit=LuteCollectionLimit.UNLIMITED;
    private final List<LuteCollectionLimit.Discard> discards=new ArrayList<>();
    public LuteCollectionLimit collectionLimit(){return collectionLimit;}
    public List<LuteCollectionLimit.Discard> discards(){return List.copyOf(discards);}
    public int collectionExcess(int player){return collectionLimit.excess(owned(player));}
    public void configureCollectionLimit(LuteCollectionLimit limit){
        if(tournament!=null||!awards.isEmpty()||!trades.isEmpty()||!discards.isEmpty())
            throw new IllegalStateException(NeoText.get("lute.collectionLimitFixedAtCreation"));
        limit.validateFor(settings);
        if(owned.stream().anyMatch(p->limit.excess(p)>0))throw new IllegalArgumentException(NeoText.get("lute.startingCollectionExceedsLimit"));
        collectionLimit=limit;
    }
    public boolean canDiscard(){return !eliminated(0)&&collectionExcess(0)>0&&!antePendingHuman();}
    public LuteCollectionLimit.Discard discard(List<PaperCard> cards){
        if(!canDiscard())throw new IllegalStateException(NeoText.get("lute.noCollectionReductionAvailableWhileAnteIs"));
        var remaining=collectionLimit.remove(owned(0),cards,anteFloor());
        var active=LuteCollectionLimit.reconcile(humanDeck(),cards);
        var alternates=new LinkedHashMap<String,Deck>();
        otherDecks.forEach((name,d)->alternates.put(name,LuteCollectionLimit.reconcile(d,cards)));
        if(ownershipProblem(remaining,active)!=null||alternates.values().stream().anyMatch(d->ownershipProblem(remaining,d)!=null))
            throw new IllegalStateException(NeoText.get("lute.discardOwnershipMismatch"));
        if(sharedStock()){var staged=new ArrayList<>(owned);staged.set(0,remaining);shared.available(staged);}
        var record=new LuteCollectionLimit.Discard(awards.size(),trades.size(),0,cards);
        owned.set(0,remaining);restoreHumanDeck(active);otherDecks.clear();otherDecks.putAll(alternates);discards.add(record);
        return record;
    }
    public void rollbackDiscard(LuteCollectionLimit.Discard discard,DeckState priorDecks,List<PaperCard> priorOwned){
        if(discards.isEmpty()||discards.get(discards.size()-1)!=discard||discard.player()!=0
                ||discard.awardsBefore()!=awards.size()||discard.tradesBefore()!=trades.size())throw new IllegalStateException(NeoText.get("lute.discardRollbackOutOfOrder"));
        discards.remove(discards.size()-1);owned.set(0,List.copyOf(priorOwned));restoreDeckState(priorDecks);
    }
    private String sharedNotice="";
    public LuteSharedSupply sharedSupply(){return shared;}
    public int sharedCopies(){return shared==null?0:shared.limit();}
    public boolean sharedStock(){return shared!=null;}
    public String sharedNotice(){return sharedNotice;}
    public Map<LutePools.Rarity,Integer> sharedRemaining(){return shared==null?Map.of():shared.available(owned).counts();}
    public record ReserveCard(PaperCard card,int copies){}
    /** Public aggregates never expose names. A printing can be known even when
     * its last copy is taken by another participant. */
    public Map<LutePools.Rarity,Map<Integer,Integer>> sharedColorCounts(){
        if(!sharedStock())return Map.of();
        var available=shared.available(owned);
        var result=new java.util.EnumMap<LutePools.Rarity,Map<Integer,Integer>>(LutePools.Rarity.class);
        for(var r:LutePools.Rarity.values())result.put(r,new LinkedHashMap<>());
        for(var card:shared.representatives()){
            int remaining=available.remaining(card);
            if(remaining>0)result.get(LuteTradeCards.rarity(card)).merge(card.getRules().getColor().getColor()&31,remaining,Integer::sum);
        }
        var frozen=new java.util.EnumMap<LutePools.Rarity,Map<Integer,Integer>>(LutePools.Rarity.class);
        result.forEach((r,m)->frozen.put(r,Map.copyOf(m)));return Map.copyOf(frozen);
    }
    public List<ReserveCard> visibleReserve(){
        if(!sharedStock()||tradeConfig.visibility()==LuteTradeConfig.ReserveVisibility.HIDDEN)return List.of();
        var available=shared.available(owned);
        var seen=new java.util.HashSet<PaperCard>();
        trades.stream().filter(t->t.player()==0).forEach(t->seen.addAll(t.offered()));
        discards.stream().filter(d->d.player()==0).forEach(d->seen.addAll(d.cards()));
        var all=tradeConfig.visibility()==LuteTradeConfig.ReserveVisibility.VISIBLE;
        return shared.representatives().stream().filter(p->all?available.remaining(p)>0:seen.contains(p))
            .map(p->new ReserveCard(p,available.remaining(p))).sorted(java.util.Comparator.comparing((ReserveCard c)->c.card().getName(),String.CASE_INSENSITIVE_ORDER)
                .thenComparing(c->c.card().getEdition()).thenComparing(c->c.card().getCollectorNumber())).toList();
    }
    public boolean usesOpponentLoot(){return rewards.victory().enabled()&&(rewards.ante()||!sharedStock());}
    public void configureShared(LuteSharedSupply supply){
        if(shared!=null||tournament!=null||!awards.isEmpty()||!trades.isEmpty())
            throw new IllegalStateException(NeoText.get("lute.sharedStockFixedAtCreation"));
        Objects.requireNonNull(supply);
        if(settings.distribution()!=LutePools.Distribution.EVERYONE_RANDOM
                ||settings.mixedExpansions()!=supply.mixed()||settings.completeExpansions()!=supply.completeExpansions()
                ||supply.representatives().stream().anyMatch(p->!settings.sets().contains(p.getEdition())))
            throw new IllegalArgumentException(NeoText.get("lute.sharedStockMustUseTheCommonSelected"));
        supply.available(owned);shared=supply;
    }
    void restoreSharedNotice(String note){if(note.length()>1000)throw new IllegalArgumentException(NeoText.get("lute.invalidSharedNotice"));sharedNotice=note;}
    public String setLabel(int seat){return settings.sealed()?NeoText.get("lute.sealed2"):sharedStock()&&settings.sets().size()>1?NeoText.get("lute.shared3"):players.get(seat).edition();}
    public String openingColorLabel(int seat){return settings.colors().enabled()?settings.colors().seatLabel(seat):"";}
    private void requireSharedScope(LuteRewardConfig.Scope scope){
        if(sharedStock()&&scope!=LuteRewardConfig.Scope.TOURNAMENT_SETS)
            throw new IllegalArgumentException(NeoText.get("lute.allSharedAcquisitionsMustUseTheSelected"));
    }
    /** Replay each award and trade in causal order, including the copies
     * returned by an exchange. Final totals alone cannot detect overspending
     * a card which is returned later. */
    void validateSharedJournal(){
        if(collectionLimit.enabled()||recycleEliminated||protectReinforcements||battleRoyal()||tradeConfig.aiTrading()){validateCollectionJournal();return;}
        if(!sharedStock())return;
        requireSharedScope(rewards.scope());requireSharedScope(tradeConfig.scope());
        var replay=new ArrayList<List<PaperCard>>();
        for(var p:players)replay.add(new ArrayList<>(p.startingPool()));
        var reserve=shared.available(replay);
        int cursor=0;
        for(var t:trades){
            while(cursor<t.awardsBefore())replaySharedAward(replay,reserve,awards.get(cursor++));
            for(var card:t.offered()){
                if(!replay.get(0).remove(card))throw new IllegalArgumentException(NeoText.get("lute.unownedSharedTradeOffer"));
                reserve.release(card);
            }
            LuteTradeCards.validatePayout(tradeConfig,t);
            for(var card:t.receivedCards()){
                if(!new LuteAcquisitionRules.OwnedNames(settings,replay.get(0)).canReceive(card))
                    throw new IllegalArgumentException(NeoText.get("lute.sharedTradeViolatesSingleton"));
                reserve.take(card);replay.get(0).add(card);
            }
        }
        while(cursor<awards.size())replaySharedAward(replay,reserve,awards.get(cursor++));
        for(int i=0;i<replay.size();i++){
            var a=new ArrayList<>(replay.get(i));var b=owned(i);
            if(a.size()!=b.size())throw new IllegalArgumentException(NeoText.get("lute.sharedLedgerSizeDiffers"));
            for(var p:b)if(!a.remove(p))throw new IllegalArgumentException(NeoText.get("lute.sharedLedgerOwnershipDiffers"));
        }
        shared.available(owned);
    }
    private int anteFloor(){return LuteDeckBuilder.nonlandTarget(settings.deckSize());}
    private int anteTransferFloor(){return battleRoyal()?0:anteFloor();}
    private Random anteRng(LuteTournament.Match m,int winner){
        return new Random(seed ^ ((long)m.round()<<42) ^ ((long)m.table()<<24) ^ ((long)winner<<8) ^ 0x414e54454cL);
    }
    private void replayAnte(List<List<PaperCard>> pool,LuteRewardCards.Award award){
        if(!rewards.ante())throw new IllegalArgumentException(NeoText.get("lute.unexpectedAnteAward"));
        int winner=award.player(),loser=award.loser();
        var match=tournament.history().stream().filter(r->r.match().equals(award.match())).findFirst().orElseThrow();
        int wins=(int)tournament.history().stream().filter(r->r.match().round()<=match.match().round()
                &&(r.outcome()==LuteMatchSeries.Outcome.FIRST&&r.match().first()==winner||r.outcome()==LuteMatchSeries.Outcome.SECOND&&r.match().second()==winner)).count();
        if(!LuteAnte.qualifies(rewards.victory(),match,winner,wins))throw new IllegalArgumentException(NeoText.get("lute.ineligibleAnteWinner"));
        var expected=LuteAnte.select(rewards.anteAtRound(match.match().round()),settings,rewards.lootSource().anteSource(),pool.get(winner),
                award.anteSource(),anteTransferFloor(),settings.colors().deckMask(loser),anteRng(match.match(),winner));
        if(rewards.rarityChoice()){
            var cp=plan(match,award.anteSource(),winner,pool.get(winner));
            // The winner now may choose any legal tier. Historical winner builds
            // are not stored in awards, so validate the committed tier and
            // legal payment, not a reconstruction using the current deck.
            cp=variant(cp,award.transfer().picks());
            cp.confirm(award.transfer().picks());
            if(!rewards.choosesAnte()&&!cp.randomTransfer().equals(award.transfer()))throw new IllegalArgumentException(NeoText.get("lute.anteRandomTierPaymentDiffers"));
            if(winner==0&&rewards.loserChoosesAnte()
                    &&!aiSurrender(match,cp,award.anteSource(),loser).equals(award.transfer())
                    &&!cp.autoChoose().equals(award.transfer()))throw new IllegalArgumentException(NeoText.get("lute.aiSurrenderDiffers"));
        }else if(rewards.choosesAnte())plan(match,award.anteSource(),winner,pool.get(winner)).confirm(award.transfer().picks());
        else if(!expected.equals(award.transfer()))throw new IllegalArgumentException(NeoText.get("lute.anteRollOrProvenanceDiffers"));
        var moved=LuteAnte.apply(settings,award.anteSource(),award.transfer(),pool.get(loser),pool.get(winner),anteTransferFloor(),settings.colors().deckMask(loser));
        pool.set(loser,new ArrayList<>(moved.loser()));pool.set(winner,new ArrayList<>(moved.winner()));
    }
    private void replaySharedAward(List<List<PaperCard>> replay,LuteSharedSupply.Availability reserve,LuteRewardCards.Award award){
        if(award.kind()==LuteRewardCards.Kind.ANTE){replayAnte(replay,award);return;}
        var cards=replay.get(award.player());
        var index=new LuteAcquisitionRules.OwnedNames(settings,cards);
        for(var card:award.cards()){
            if(!index.canReceive(card))throw new IllegalArgumentException(NeoText.get("lute.sharedRewardViolatesSingleton"));
            reserve.take(card);index.add(card);cards.add(card);
        }
    }
    public LuteSeries series(){return series;}
    public LuteSeries.Mode progression(){return series==null?LuteSeries.Mode.STANDALONE:series.mode();}
    public boolean canContinueSeries(){return series!=null&&series.canContinue(tournament)&&(battleRoyal()||collectionExcess(0)==0);}
    public void configureSeries(LuteSeries.Mode mode){
        configureSeries(mode,mode==LuteSeries.Mode.IRONMAN?Math.min(3,players.size()-1):0);
    }
    public void configureSeries(LuteSeries.Mode mode,int qualifyingPlaces){
        if(series!=null||tournament!=null)throw new IllegalStateException(NeoText.get("lute.progressionIsFixedAtEventCreation"));
        series=LuteSeries.start(Objects.requireNonNull(mode),players.size(),qualifyingPlaces);
    }
    void restoreSeries(LuteSeries saved){
        if(series!=null||tournament!=null||saved.prior().size()!=players.size())
            throw new IllegalArgumentException(NeoText.get("lute.invalidSeriesMetadata"));
        series=saved;
    }
    /** Settled ownership is copied once into the next event's opening pool.
     * Earlier awards and trades remain in the historical event, never replayed. */
    LutePracticeSession continueSeries(String predecessor){
        if(!canContinueSeries()||!pendingLoot.isEmpty())throw new IllegalStateException(NeoText.get("lute.seriesCannotContinue"));
        var nextSeries=series.next(predecessor,tournament,awards);
        var roster=new ArrayList<LuteStartingEvent.Participant>();
        for(var player:players){
            int i=player.id(); var deck=i==0?humanDeck():player.deck();
            roster.add(new LuteStartingEvent.Participant(i,player.edition(),owned(i),new Deck(deck)));
        }
        long nextSeed=new Random(seed ^ 0x534552494553L ^ (long)nextSeries.number()*0x9e3779b97f4a7c15L).nextLong();
        if(battleRoyal()){
            var fresh=sharedStock()?LuteStartingEvent.createShared(settings,players.size(),nextSeed,shared)
                    :LuteStartingEvent.create(settings,players.size(),nextSeed);
            roster=new ArrayList<>(fresh);
        }
        var next=new LutePracticeSession(roster,nextSeed,settings);
        if(sharedStock())next.configureShared(shared);
        next.restoreSeries(nextSeries);
        next.configureCollectionLimit(collectionLimit);
        next.configureRecycling(recycleEliminated);
        next.configureProtection(protectReinforcements);
        next.restoreRivalNames(rivalNames);
        next.restoreAiProfiles(aiProfiles,assignedProfiles);
        if(!battleRoyal())next.restoreDeckState(deckState());
        next.startTournament(tournament.settings(),rewards);
        next.configureTrading(tradeConfig);
        next.restoreTradeStyleSeed(tradeStyleSeed);
        next.message(NeoText.get("lute.tournament2")+nextSeries.number()+(battleRoyal()?NeoText.get("lute.freshPoolsCareerRecordRetained"):NeoText.get("lute.allCollectionsAndBuildsCarriedForward")));
        return next;
    }
    private LuteRewardConfig rewards = LuteRewardConfig.defaults(null);
    private final List<List<PaperCard>> owned = new ArrayList<>();
    private final List<LuteRewardCards.Award> awards = new ArrayList<>();
    /** Only unresolved round results need their immutable match-time loot source. */
    public record LootSnapshot(LuteTournament.Match match,List<PaperCard> first,List<PaperCard> second,
                               LuteAnte.Snapshot firstAnte,LuteAnte.Snapshot secondAnte,LuteAnte.Transfer choice) {
        public LootSnapshot(LuteTournament.Match match,List<PaperCard> first,List<PaperCard> second){
            this(match,first,second,null,null,null);
        }
        public LootSnapshot(LuteTournament.Match match,List<PaperCard> first,List<PaperCard> second,LuteAnte.Snapshot firstAnte,LuteAnte.Snapshot secondAnte){
            this(match,first,second,firstAnte,secondAnte,null);
        }
        public LootSnapshot withChoice(LuteAnte.Transfer selection){return new LootSnapshot(match,first,second,firstAnte,secondAnte,selection);}
        LuteAnte.Snapshot ante(int player){return player==match.first()?firstAnte:secondAnte;}
        public LootSnapshot {
            Objects.requireNonNull(match); first=List.copyOf(first); second=List.copyOf(second);
            if((firstAnte==null)!=(secondAnte==null)||firstAnte!=null&&(!first.isEmpty()||!second.isEmpty())||choice!=null&&firstAnte==null)
                throw new IllegalArgumentException(NeoText.get("lute.invalidAnteSnapshot"));
            if(first.stream().anyMatch(LutePracticeSession::basic)||second.stream().anyMatch(LutePracticeSession::basic))
                throw new IllegalArgumentException(NeoText.get("lute.basicLandsInLootSnapshot"));
        }
        List<PaperCard> source(int player) { return player==match.first()?first:second; }
    }
    public record PendingAnte(LuteTournament.Result result,LootSnapshot snapshot){}
    private PendingAnte pendingAnte;
    public PendingAnte pendingAnte(){return pendingAnte;}
    public LuteAnte.ChoicePlan pendingAntePlan(){
        if(pendingAnte==null)throw new IllegalStateException(NeoText.get("lute.noPendingAntePayment"));
        return humanAntePlan(pendingAnte.result(),pendingAnte.snapshot());
    }
    private LuteAnte.ChoicePlan plan(LuteTournament.Result result,LuteAnte.Snapshot frozen,int winner,List<PaperCard> winnerOwned){
        int loser=winner==result.match().first()?result.match().second():result.match().first();
        return LuteAnte.choicePlan(rewards.anteAtRound(result.match().round()),settings,rewards.lootSource().anteSource(),winnerOwned,
                frozen,anteTransferFloor(),settings.colors().deckMask(loser),anteRng(result.match(),winner));
    }
    private List<LutePools.Card<PaperCard>> antePublicCatalog;
    private List<LutePools.Card<PaperCard>> antePublicCatalog(){
        if(antePublicCatalog==null)antePublicCatalog=LuteForgeCatalog.cards(settings.sets());
        return antePublicCatalog;
    }
    private LuteAnteTierPolicy.Context collectionContext(int round,int id,boolean useTrade){
        boolean currentFuture=tournament.settings().format()==LuteTournament.Format.ELIMINATION
                ? tournament.settings().players()>2 : round<tournament.settings().rounds();
        boolean future=currentFuture||progression().ongoing();
        boolean trade=useTrade&&(currentFuture||series!=null&&series.mode().ongoing()&&series.futureCollection(tournament))&&tradeConfig.aiTrading()&&tradePermitted(id,round);
        return new LuteAnteTierPolicy.Context(trade?tradeConfig:null,collectionLimit,
                future?new LuteTradeSafety.Context(rewards,battleRoyal(),round+1,false):LuteTradeSafety.Context.NONE,future);
    }
    private LuteAnte.Transfer aiSurrender(LuteTournament.Result result,LuteAnte.ChoicePlan plan,LuteAnte.Snapshot loser,int id){
        // Surrender uses only the immutable match snapshot and event policy.
        // No evolving trade counts, so previews and historical replay agree.
        return LuteCollectionPolicy.auto(plan,false,loser.main(),loser.owned(),settings.colors().deckMask(id),
                settings.colors().mask(id),settings.deckSize(),collectionContext(result.match().round(),id,false));
    }
    private LuteAnte.Transfer aiPayment(LuteTournament.Result result,LuteAnte.ChoicePlan plan,LootSnapshot frozen,
                                       int winner,int loser,List<PaperCard> winnerOwned){
        if(rewards.loserChoosesAnte())return aiSurrender(result,plan,frozen.ante(loser),loser);
        if(!rewards.winnerChoosesAnte())return plan.randomTransfer();
        return LuteCollectionPolicy.auto(plan,true,frozen.ante(winner).main(),winnerOwned,
                settings.colors().deckMask(winner),settings.colors().mask(winner),settings.deckSize(),
                collectionContext(result.match().round(),winner,true));
    }
    private LuteAnte.ChoicePlan rivalAnteTier(LuteTournament.Result result,LootSnapshot snapshot,int winner,
                                               List<PaperCard> winnerOwned,LuteAnte.ChoicePlan plan){
        if(winner==0||!rewards.rarityChoice()||plan.tiers().size()<2)return plan;
        var context=collectionContext(result.match().round(),winner,true);
        return LuteAnteTierPolicy.select(plan,rewards.anteAtRound(result.match().round()),settings,
                snapshot.ante(winner).main(),winnerOwned,settings.colors().deckMask(winner),settings.colors().mask(winner),
                context,this::antePublicCatalog);
    }
    private LuteAnte.ChoicePlan humanAntePlan(LuteTournament.Result result,LootSnapshot snapshot){
        if(!rewards.stagesAnte()||result.outcome()==LuteMatchSeries.Outcome.DRAW||snapshot==null)return null;
        int winner=result.outcome()==LuteMatchSeries.Outcome.FIRST?result.match().first():result.match().second();
        int loser=winner==result.match().first()?result.match().second():result.match().first();
        if(!(rewards.rarityChoice()&&winner==0)&&(!rewards.choosesAnte()||(rewards.winnerChoosesAnte()?winner:loser)!=0))return null;
        int wins=(int)tournament.history().stream().filter(r->r.match().round()<=result.match().round()
                &&(r.outcome()==LuteMatchSeries.Outcome.FIRST&&r.match().first()==winner||r.outcome()==LuteMatchSeries.Outcome.SECOND&&r.match().second()==winner)).count();
        if(tournament.pending().contains(result.match()))wins++;
        if(!LuteAnte.qualifies(rewards.victory(),result,winner,wins))return null;
        var original=plan(result,snapshot.ante(loser),winner,owned(winner));
        return rivalAnteTier(result,snapshot,winner,owned(winner),original);
    }
    /** A completed human loss is durably staged before showing the mandatory payment UI. */
    public boolean stageAnteChoice(LuteTournament.Result result,LootSnapshot snapshot){
        var plan=humanAntePlan(result,snapshot);
        if(plan==null||plan.total()==0)return false;
        if(pendingAnte!=null||!tournament.pending().contains(result.match())||snapshot.choice()!=null||!snapshot.match().equals(result.match()))throw new IllegalArgumentException(NeoText.get("lute.invalidPendingAnteLoss"));
        var replay=LuteTournament.restore(tournament.snapshot());replay.record(result);
        for(int id:new int[]{result.match().first(),result.match().second()})
            LuteAnte.apply(settings,snapshot.ante(id),new LuteAnte.Transfer(List.of()),owned(id),List.of(),0);
        pendingAnte=new PendingAnte(result,snapshot);
        return true;
    }
    void restorePendingAnte(PendingAnte pending){
        if(!stageAnteChoice(pending.result(),pending.snapshot()))throw new IllegalArgumentException(NeoText.get("lute.invalidSavedAnteChoice"));
    }
    public boolean humanChoosesAnteTier(){
        return pendingAnte!=null&&rewards.rarityChoice()&&winnerOf(pendingAnte.result())==0;
    }
    public boolean humanClaimsAnte(){return pendingAnte!=null&&winnerOf(pendingAnte.result())==0;}
    public boolean humanPicksAnteCards(){return pendingAnte!=null&&rewards.choosesAnte()&&(rewards.winnerChoosesAnte()==humanClaimsAnte());}
    private static int winnerOf(LuteTournament.Result result){return result.outcome()==LuteMatchSeries.Outcome.FIRST?result.match().first():result.match().second();}
    private static LuteAnte.ChoicePlan variant(LuteAnte.ChoicePlan plan,List<LuteAnte.Pick> picks){
        if(picks.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.chooseAnAvailableAnteRarity"));
        return plan.forTier(LuteTradeCards.rarity(picks.get(0).card()));
    }
    public List<LuteAnte.Pick> automaticAnteTier(LutePools.Rarity rarity){
        if(!humanChoosesAnteTier()||humanPicksAnteCards())throw new IllegalStateException(NeoText.get("lute.manualCardSelectionRequired"));
        var p=pendingAntePlan().forTier(rarity);
        var result=pendingAnte.result();int loser=result.match().first()==0?result.match().second():result.match().first();
        return (rewards.loserChoosesAnte()?aiSurrender(result,p,pendingAnte.snapshot().ante(loser),loser):p.randomTransfer()).picks();
    }
    private LuteAnte.Transfer validateHumanTransfer(LuteTournament.Result result,LuteAnte.ChoicePlan plan,List<LuteAnte.Pick> picks,LootSnapshot frozen){
        if(rewards.rarityChoice()&&winnerOf(result)==0){
            plan=variant(plan,picks);
            if(!rewards.winnerChoosesAnte()){
                int loser=result.match().first()==0?result.match().second():result.match().first();
                var expected=rewards.loserChoosesAnte()?aiSurrender(result,plan,frozen.ante(loser),loser):plan.randomTransfer();
                if(!expected.picks().equals(picks))throw new IllegalArgumentException(NeoText.get("lute.selectedRaritySAutomaticPaymentDiffers"));
                return expected;
            }
        }
        return plan.confirm(picks);
    }
    public LootSnapshot chosenAnte(List<LuteAnte.Pick> picks){
        return pendingAnte.snapshot().withChoice(validateHumanTransfer(pendingAnte.result(),pendingAntePlan(),picks,pendingAnte.snapshot()));
    }
    private final java.util.Map<LuteTournament.Match,LootSnapshot> pendingLoot = new java.util.LinkedHashMap<>();
    private LuteTradeConfig tradeConfig = LuteTradeConfig.defaults();
    private final List<LuteTradeCards.Trade> trades = new ArrayList<>();
    private String message = NeoText.get("lute.buildYourDeckBeforeTheFirstMatch");

    public LutePracticeSession(List<LuteStartingEvent.Participant> players, long seed, LutePools.Settings settings) {
        this.players = new ArrayList<>(players);
        this.seed = seed; this.tradeStyleSeed=seed;
        this.settings = java.util.Objects.requireNonNull(settings);
        if (players.size() < 2 || players.size() > 32 || players.get(0).id() != 0) {
            throw new IllegalArgumentException(NeoText.get("lute.missingPracticeParticipants"));
        }
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).id() != i) throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantIds"));
        }
        restoreRivalNames(LuteRivals.assign(players.size(),seed));
        configureAiProfiles(LuteAiProfiles.DEFAULT);
        players.forEach(p -> owned.add(p.startingPool()));
        installActive(activeDeck,players.get(0).deck());
    }

    private static final class PoolStorage extends StorageBase<DeckGroup> {
        PoolStorage() {
            super("LUTE in-memory deck", null, new HashMap<>());
        }
        @Override public void add(DeckGroup group) { map.put(group.getName(), group); }
        @Override public void add(String name, DeckGroup group) { map.put(name, group); }
        void clearDecks() { map.clear(); }
    }

    public List<LuteStartingEvent.Participant> players() { return List.copyOf(players); }
    public String playerName(int id) { return rivalNames.get(id); }
    public List<String> rivalNames() { return rivalNames; }
    void restoreRivalNames(List<String> names) {
        rivalNames=LuteRivals.validate(names,players.size());
        for(int i=1;i<players.size();i++) players.get(i).deck().setName(rivalNames.get(i));
    }
    public List<String> aiProfiles() { return aiProfiles; }
    public List<String> assignedProfiles() { return assignedProfiles; }
    public String aiProfile(int id) { return assignedProfiles.get(id-1); }
    public void configureAiProfiles(List<String> profiles) {
        restoreAiProfiles(profiles,LuteAiProfiles.assign(profiles,players.size(),seed));
    }
    void restoreAiProfiles(List<String> profiles,List<String> assigned) {
        var valid=LuteAiProfiles.validate(profiles);
        var assignments=LuteAiProfiles.validateAssignments(valid,assigned,players.size());
        aiProfiles=valid; assignedProfiles=assignments;
    }
    public List<PaperCard> owned(int id) { return owned.get(id); }
    public List<LuteRewardCards.Award> awards() { return List.copyOf(awards); }
    public LuteRewardConfig rewards() { return rewards; }
    public LuteTradeConfig tradeConfig() { return tradeConfig; }
    public List<LuteTradeCards.Trade> trades() { return trades.stream().filter(t->t.player()==0).toList(); }
    public List<LuteTradeCards.Trade> rivalTrades() { return trades.stream().filter(t->t.player()>0).toList(); }
    public List<LuteTradeCards.Trade> tradeJournal() { return List.copyOf(trades); }
    private int totalTradeCount(int seat){return (int)trades.stream().filter(t->t.player()==seat).count();}
    /** Window 0 precedes round one; window N opens only after round N settles. */
    public int tradeWindow(){return completedTradeWindow(tournament);}
    private static int completedTradeWindow(LuteTournament event){
        return event==null?0:event.finished()?event.round().number():event.round().number()-1;
    }
    private int tradeCount(int seat,int window){return scopedTradeCount(tradeConfig,trades,seat,window);}
    static int scopedTradeCount(LuteTradeConfig cfg,List<LuteTradeCards.Trade> journal,int seat,int window){
        return (int)journal.stream().filter(t->t.player()==seat&&(!cfg.perRound()||t.round()==window)).count();
    }
    public int tradesUsed(int seat){return tradeCount(seat,tradeWindow());}
    private boolean tradePermitted(int seat,int window){return totalTradeCount(seat)<LuteTradeConfig.MAX_EXCHANGES&&LuteTradeCards.permits(tradeConfig,tradeCount(seat,window));}
    public boolean canTrade() { return !eliminated(0)&&!antePendingHuman()&&tradePermitted(0,tradeWindow()); }
    /** Only a continuing series with retained collections has a final trading window. */
    private boolean carryTrades(LuteTournament event){return event!=null&&event.finished()&&series!=null&&series.canContinue(event)&&!event.battleRoyal();}
    private void validateTradeWindow(LuteTradeConfig cfg,LuteTradeCards.Trade trade,int previous){
        int seat=trade.player(),round=trade.round();
        if(seat==0&&!cfg.perRound()){
            if(round!=0)throw new IllegalArgumentException(NeoText.get("lute.unexpectedPlayerTradeWindow"));
            return;
        }
        if(round<previous||round>completedTradeWindow(tournament)||seat>0&&(!cfg.aiTrading()||round<1||tournament.finished()&&round==tournament.round().number()&&!carryTrades(tournament)))
            throw new IllegalArgumentException(NeoText.get("lute.invalidExchangeRound"));
        if(tournament!=null&&awards.stream().filter(x->x.match().round()<=round).count()!=trade.awardsBefore())
            throw new IllegalArgumentException(NeoText.get("lute.exchangeMustFollowItsSettledRoundRewards"));
    }
    public boolean antePendingHuman(){return pendingAnte!=null||rewards.ante()&&pendingLoot.keySet().stream().anyMatch(m->m.first()==0||m.second()==0);}
    public void configureTrading(LuteTradeConfig config) {
        if (!trades.isEmpty()) throw new IllegalStateException(NeoText.get("lute.cannotChangeEstablishedTradeRules"));
        requireSharedScope(config.scope());
        if(config.aiTrading()&&tournament==null)throw new IllegalArgumentException(NeoText.get("lute.rivalTradingRequiresATournament"));
        tradeConfig = Objects.requireNonNull(config);
    }
    /** Staged exchange, with durable-save rollback controlled by the host. */
    public LuteTradeCards.Trade trade(List<PaperCard> offer,LuteTradeCards.Color color,
                                    List<LutePools.Card<PaperCard>> catalog) {
        return trade(offer,color,LuteTradeCards.Direction.SAME,catalog);
    }
    public LuteTradeCards.Trade trade(List<PaperCard> offer,LuteTradeCards.Color color,LuteTradeCards.Direction direction,List<LutePools.Card<PaperCard>> catalog){
        if(eliminated(0))throw new IllegalStateException(NeoText.get("lute.youHaveBeenEliminatedFromThisEvent"));
        if(antePendingHuman())throw new IllegalStateException(NeoText.get("lute.waitForPendingAnteSettlementBeforeTrading"));
        if(!tradePermitted(0,tradeWindow()))throw new IllegalArgumentException(NeoText.get("lute.tradingDisabledOrTradeLimitReached"));
        var remaining=LuteTradeCards.reduce(tradeConfig,tradesUsed(0),owned(0),offer,color,direction);
        var reserve=sharedStock()?shared.available(owned):null;
        if(reserve!=null)offer.forEach(reserve::release);
        var received=LuteTradeCards.chooseBundle(tradeConfig,settings,players.get(0).edition(),remaining,offer,color,direction,catalog,
                new Random(seed ^ 0x54524144454cL ^ ((long)totalTradeCount(0)*0x9e3779b97f4a7c15L)),reserve,null);
        var next=new Deck(humanDeck());
        next=exchangeDeck(next,offer,received);
        remaining.addAll(received);
        if(battleRoyal()&&!LuteBattleRoyal.viable(settings,0,remaining))throw new IllegalArgumentException(NeoText.get("lute.tradeWouldLeaveTooFewUsableSpells"));
        if(sharedStock()){
            var nextOwned=new ArrayList<>(owned);nextOwned.set(0,remaining);shared.available(nextOwned);
        }
        var alternatives=new LinkedHashMap<String,Deck>();
        for(var entry:otherDecks.entrySet()) alternatives.put(entry.getKey(),exchangeDeck(entry.getValue(),offer,received));
        if (ownershipProblem(remaining,next)!=null || alternatives.values().stream().anyMatch(d->ownershipProblem(remaining,d)!=null))
            throw new IllegalStateException(NeoText.get("lute.tradeOwnershipMismatch"));
        var trade=new LuteTradeCards.Trade(awards.size(),offer,received,color,0,tradeConfig.perRound()?tradeWindow():0);
        owned.set(0,List.copyOf(remaining)); restoreHumanDeck(next);
        otherDecks.clear();otherDecks.putAll(alternatives);trades.add(trade);
        return trade;
    }
    private static Deck exchangeDeck(Deck prior,List<PaperCard> offer,List<PaperCard> received) {
        var next=new Deck(prior);
        for(var p:offer) {
            if(!next.getOrCreate(DeckSection.Sideboard).remove(p)&&!next.getMain().remove(p))
                throw new IllegalStateException(NeoText.get("lute.offeredCopyMissingFromASavedDeck"));
        }
        received.forEach(next.getOrCreate(DeckSection.Sideboard)::add);
        return next;
    }
    /** Every saved deck is a build plan for the same collection, not separate ownership. */
    public List<String> tradeAffectedDecks(List<PaperCard> offered) {
        var affected=new ArrayList<String>();
        for(var name:deckNames()) {
            var unused=new ArrayList<>(deck(name).getOrCreate(DeckSection.Sideboard).toFlatList());
            for(var card:offered) if(!unused.remove(card)){affected.add(name);break;}
        }
        return List.copyOf(affected);
    }
    public void rollbackTrade(LuteTradeCards.Trade trade, DeckState priorDecks, List<PaperCard> priorOwned) {
        if (trades.isEmpty() || trades.get(trades.size()-1)!=trade) throw new IllegalStateException(NeoText.get("lute.tradeRollbackOutOfOrder"));
        trades.remove(trades.size()-1); owned.set(0,List.copyOf(priorOwned)); restoreDeckState(priorDecks);
    }
    private void replayAnteOrGain(List<List<PaperCard>> replay,LuteRewardCards.Award award){
        if(award.kind()==LuteRewardCards.Kind.ANTE){replayAnte(replay,award);return;}
        var cards=replay.get(award.player());
        var index=new LuteAcquisitionRules.OwnedNames(settings,cards);
        for(var card:award.cards()){
            if(!index.canReceive(card))throw new IllegalArgumentException(NeoText.get("lute.rewardViolatesSingleton"));
            cards.add(card);index.add(card);
        }
    }
    void restoreCollectionJournal(LuteTradeConfig config,List<LuteTradeCards.Trade> history,List<LuteCollectionLimit.Discard> discarded){
        restoreCollectionJournal(config,history,discarded,List.of());
    }
    void restoreCollectionJournal(LuteTradeConfig config,List<LuteTradeCards.Trade> history,List<LuteCollectionLimit.Discard> discarded,List<LuteEliminationRecycling.Return> returned){
        configureTrading(config);
        var reconstructed=replayCollectionJournal(config,history,discarded,returned);
        trades.addAll(history);discards.addAll(discarded);recycled.addAll(returned);
        owned.clear();reconstructed.forEach(p->owned.add(List.copyOf(p)));
    }
    void validateCollectionJournal(){
        var reconstructed=replayCollectionJournal(tradeConfig,trades,discards,recycled);
        for(int i=0;i<owned.size();i++){
            var copies=new ArrayList<>(reconstructed.get(i));
            for(var card:owned(i))if(!copies.remove(card))throw new IllegalArgumentException(NeoText.get("lute.collectionLedgerOwnershipDiffers"));
            if(!copies.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.collectionLedgerSizeDiffers"));
            if(i>0&&!eliminated(i)&&collectionExcess(i)>0)throw new IllegalArgumentException(NeoText.get("lute.aiCollectionExceedsLimit"));
        }
    }
    private List<List<PaperCard>> replayCollectionJournal(LuteTradeConfig config,List<LuteTradeCards.Trade> history,List<LuteCollectionLimit.Discard> discarded,List<LuteEliminationRecycling.Return> returned){
        if(!collectionLimit.enabled()&&!discarded.isEmpty()||!collectionLimit.enabled()&&!recycleEliminated&&!protectReinforcements&&!battleRoyal()&&!config.aiTrading())
            throw new IllegalArgumentException(NeoText.get("lute.unexpectedCollectionJournal"));
        if(recycleEliminated){
            if(!sharedStock()||tournament==null)throw new IllegalArgumentException(NeoText.get("lute.recyclingRequiresASharedTournament"));
            LuteEliminationRecycling.validateSchedule(tournament,series,returned,awards);
        }else if(!returned.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.unexpectedEliminationReturn"));
        var replay=new ArrayList<List<PaperCard>>();
        players.forEach(p->replay.add(new ArrayList<>(p.startingPool())));
        var reserve=sharedStock()?shared.available(replay):null;
        int a=0,t=0,d=0,z=0,q=0;
        var retired=new java.util.HashSet<Integer>();
        var depleted=new java.util.HashSet<Integer>();
        var settlements=battleRoyal()?tournament.depletions():List.<LuteTournament.Depletion>of();
        var tradeCounts=new int[players.size()];
        var lastTradeRound=new int[players.size()];
        var scopedCounts=new int[players.size()];
        while(a<awards.size()||t<history.size()||d<discarded.size()||z<returned.size()||q<settlements.size()){
            var settlement=q<settlements.size()?settlements.get(q):null;
            if(settlement!=null&&(settlement.awardsBefore()<a||settlement.tradesBefore()<t||settlement.discardsBefore()<d))
                throw new IllegalArgumentException(NeoText.get("lute.invalidDepletionChronology"));
            if(settlement!=null&&settlement.awardsBefore()==a&&settlement.tradesBefore()==t&&settlement.discardsBefore()==d
                    &&(z>=returned.size()||returned.get(z).round()>=settlement.round())){
                int round=settlement.round();
                long expectedAwards=awards.stream().filter(x->x.match().round()<=round).count();
                if(expectedAwards!=a)throw new IllegalArgumentException(NeoText.get("lute.depletionMustFollowTheRoundRewards"));
                var survivors=java.util.stream.IntStream.range(0,players.size()).boxed().filter(i->!depleted.contains(i)).toList();
                var expected=LuteBattleRoyal.depleted(settings,replay,survivors);
                if(!expected.equals(settlement.eliminated()))throw new IllegalArgumentException(NeoText.get("lute.depletionDiffersFromActualPostRewardCollections"));
                depleted.addAll(expected);q++;continue;
            }
            var returnRecord=z<returned.size()?returned.get(z):null;
            if(returnRecord!=null&&(returnRecord.awardsBefore()<a||returnRecord.tradesBefore()<t||returnRecord.discardsBefore()<d
                    ||returnRecord.player()>=players.size()))throw new IllegalArgumentException(NeoText.get("lute.invalidEliminationChronology"));
            if(returnRecord!=null&&returnRecord.awardsBefore()==a&&returnRecord.tradesBefore()==t&&returnRecord.discardsBefore()==d){
                int seat=returnRecord.player();if(battleRoyal()&&!depleted.contains(seat))throw new IllegalArgumentException(NeoText.get("lute.returnBeforeDepletion"));var left=new ArrayList<>(replay.get(seat));
                for(var card:returnRecord.cards())if(!left.remove(card))throw new IllegalArgumentException(NeoText.get("lute.returnedCardWasNotOwned"));
                if(!left.isEmpty()||!retired.add(seat))throw new IllegalArgumentException(NeoText.get("lute.eliminationMustReturnTheEntireCollectionExactly"));
                returnRecord.cards().forEach(reserve::release);replay.set(seat,new ArrayList<>());z++;continue;
            }
            var drop=d<discarded.size()?discarded.get(d):null;
            var trade=t<history.size()?history.get(t):null;
            if(drop!=null&&(drop.awardsBefore()<a||drop.tradesBefore()<t||drop.player()>=players.size()))
                throw new IllegalArgumentException(NeoText.get("lute.invalidDiscardChronology"));
            if(trade!=null&&trade.awardsBefore()<a)throw new IllegalArgumentException(NeoText.get("lute.invalidTradeChronology"));
            if(drop!=null&&drop.awardsBefore()==a&&drop.tradesBefore()==t){
                if(retired.contains(drop.player())||depleted.contains(drop.player()))throw new IllegalArgumentException(NeoText.get("lute.discardAfterElimination"));
                var left=collectionLimit.remove(replay.get(drop.player()),drop.cards(),anteFloor(),settings.colors().deckMask(drop.player()));
                if(reserve!=null)drop.cards().forEach(reserve::release);
                replay.set(drop.player(),new ArrayList<>(left));d++;continue;
            }
            if(trade!=null&&trade.awardsBefore()==a){
                int seat=trade.player();
                if(seat>=players.size()||retired.contains(seat)||depleted.contains(seat))throw new IllegalArgumentException(NeoText.get("lute.tradeAfterEliminationOrInvalidSeat"));
                int round=trade.round();
                validateTradeWindow(config,trade,lastTradeRound[seat]);
                if(round!=lastTradeRound[seat])scopedCounts[seat]=0;
                lastTradeRound[seat]=round;
                if(tradeCounts[seat]>=LuteTradeConfig.MAX_EXCHANGES)throw new IllegalArgumentException(NeoText.get("lute.tradeJournalLimitReached"));
                int used=config.perRound()?scopedCounts[seat]:tradeCounts[seat];
                var left=LuteTradeCards.reduce(config,used,replay.get(seat),trade.offered(),trade.color(),LuteTradeCards.direction(trade));
                tradeCounts[seat]++;scopedCounts[seat]++;
                LuteTradeCards.validatePayout(config,trade);
                if(reserve!=null)trade.offered().forEach(reserve::release);
                for(var card:trade.receivedCards()){
                    boolean valid=seat==0&&trade.receivedCards().size()==1?LuteTradeCards.eligibleHistorical(config,settings,players.get(seat).edition(),left,trade.offered(),trade.color(),card)
                        :LuteTradeCards.eligibleCurrent(config,settings,players.get(seat).edition(),left,trade.offered(),trade.color(),card);
                    if(!valid)throw new IllegalArgumentException(NeoText.get("lute.invalidTradeInCollectionJournal"));
                    if(reserve!=null)reserve.take(card);
                    left.add(card);
                }
                if((battleRoyal()||seat>0)&&!LuteBattleRoyal.viable(settings,seat,left))throw new IllegalArgumentException(NeoText.get("lute.tradeWouldCauseDepletion"));
                replay.set(seat,left);t++;continue;
            }
            if(a>=awards.size())throw new IllegalArgumentException(NeoText.get("lute.collectionJournalPointsBeyondAwardHistory"));
            var award=awards.get(a);
            if(retired.contains(award.player())||depleted.contains(award.player())||award.kind()==LuteRewardCards.Kind.ANTE&&(retired.contains(award.loser())||depleted.contains(award.loser())))
                throw new IllegalArgumentException(NeoText.get("lute.rewardAfterElimination"));
            if(reserve!=null)replaySharedAward(replay,reserve,awards.get(a++));
            else replayAnteOrGain(replay,awards.get(a++));
        }
        if(reserve!=null)shared.available(replay);
        return replay;
    }
    void restoreTrades(LuteTradeConfig config,List<LuteTradeCards.Trade> history) {
        if(config.aiTrading()||history.stream().anyMatch(t->t.player()!=0))throw new IllegalArgumentException(NeoText.get("lute.rivalExchangeRequiresCollectionJournalReplay"));
        configureTrading(config);
        int previousRound=0;
        if(rewards.ante()){
            var replay=new ArrayList<List<PaperCard>>();
            players.forEach(p->replay.add(new ArrayList<>(p.startingPool())));
            int at=0;
            for(var t:history){
                if(t.awardsBefore()<at||t.awardsBefore()>awards.size())throw new IllegalArgumentException(NeoText.get("lute.invalidTradeChronology"));
                while(at<t.awardsBefore())replayAnteOrGain(replay,awards.get(at++));
                validateTradeWindow(config,t,previousRound);previousRound=t.round();
                if(trades.size()>=LuteTradeConfig.MAX_EXCHANGES)throw new IllegalArgumentException(NeoText.get("lute.tradeJournalLimitReached"));
                var current=LuteTradeCards.reduce(config,scopedTradeCount(config,trades,0,t.round()),replay.get(0),t.offered(),t.color(),LuteTradeCards.direction(t));
                LuteTradeCards.validatePayout(config,t);
                for(var card:t.receivedCards()){
                    if(!(t.receivedCards().size()==1?LuteTradeCards.eligibleHistorical(config,settings,players.get(0).edition(),current,t.offered(),t.color(),card):LuteTradeCards.eligibleCurrent(config,settings,players.get(0).edition(),current,t.offered(),t.color(),card)))
                        throw new IllegalArgumentException(NeoText.get("lute.invalidReceivedTradeCard"));
                    current.add(card);
                }
                replay.set(0,current);trades.add(t);
            }
            while(at<awards.size())replayAnteOrGain(replay,awards.get(at++));
            owned.clear();replay.forEach(p->owned.add(List.copyOf(p)));
            return;
        }
        List<PaperCard> current=new ArrayList<>(players.get(0).startingPool());
        int at=0;
        for (var t:history) {
            if(t.awardsBefore()<at || t.awardsBefore()>awards.size()) throw new IllegalArgumentException(NeoText.get("lute.invalidTradeChronology"));
            while(at<t.awardsBefore()) {
                var a=awards.get(at++); if(a.player()==0) current.addAll(a.cards());
            }
            validateTradeWindow(config,t,previousRound);previousRound=t.round();
            if(trades.size()>=LuteTradeConfig.MAX_EXCHANGES)throw new IllegalArgumentException(NeoText.get("lute.tradeJournalLimitReached"));
            current=LuteTradeCards.reduce(config,scopedTradeCount(config,trades,0,t.round()),current,t.offered(),t.color(),LuteTradeCards.direction(t));
            LuteTradeCards.validatePayout(config,t);
            for(var card:t.receivedCards()){
                if(!(t.receivedCards().size()==1?LuteTradeCards.eligibleHistorical(config,settings,players.get(0).edition(),current,t.offered(),t.color(),card):LuteTradeCards.eligibleCurrent(config,settings,players.get(0).edition(),current,t.offered(),t.color(),card)))
                    throw new IllegalArgumentException(NeoText.get("lute.invalidReceivedTradeCard"));
                current.add(card);
            } trades.add(t);
        }
        while(at<awards.size()) { var a=awards.get(at++); if(a.player()==0) current.addAll(a.cards()); }
        owned.set(0,List.copyOf(current));
    }
    public LuteTournament tournament() { return tournament; }
    public void startTournament(LuteTournament.Settings options) {
        startTournament(options,LuteRewardConfig.defaults(options));
    }
    public void startTournament(LuteTournament.Settings options,LuteRewardConfig config) {
        requireSharedScope(config.scope());
        config.validateFor(options,progression().ongoing());config.validateSources(settings);
        LuteBattleRoyal.validate(options,settings,config,progression(),sharedStock(),recycleEliminated);
        if(series==null||series.number()==1){
            var opening=initialProtection(options,config);
            if(opening!=null)opening.validate(shared.available(owned));
        }
        attachTournament(new LuteTournament(options, seed));
        rewards = config;
    }
    void restoreRewards(LuteRewardConfig config,List<LuteRewardCards.Award> history) {
        if (tournament == null) throw new IllegalArgumentException(NeoText.get("lute.rewardsRequireTournament"));
        requireSharedScope(config.scope());
        config.validateFor(tournament.settings(),progression().ongoing());config.validateSources(settings);
        LuteBattleRoyal.validate(tournament.settings(),settings,config,progression(),sharedStock(),recycleEliminated);
        rewards = config;
        var seen = new java.util.HashSet<String>();
        var recoveries=new int[players.size()];
        if(config.careerRecoveryLimit()&&series!=null)for(int i=0;i<recoveries.length;i++)recoveries[i]=(int)series.prior().get(i).recoveries();
        for (var award : history) {
            if (tournament.history().stream().noneMatch(r -> r.match().equals(award.match()))
                    || !seen.add(award.match()+":"+award.player()+":"+award.kind())) throw new IllegalArgumentException(NeoText.get("lute.invalidRewardHistory"));
            if(award.kind()==LuteRewardCards.Kind.ANTE&&!config.ante()||config.ante()&&(award.kind()==LuteRewardCards.Kind.VICTORY_LOOT||award.kind()==LuteRewardCards.Kind.DRAW_LOOT))
                throw new IllegalArgumentException(NeoText.get("lute.rewardModeMismatch"));
            if(award.kind()==LuteRewardCards.Kind.REINFORCEMENT){
                if(!config.reinforcement()||award.player()!=0&&!config.aiReinforcement()||++recoveries[award.player()]>config.recovery().maxRecoveries())throw new IllegalArgumentException(NeoText.get("lute.invalidReinforcementAllowance"));
                if(!config.boosterRecovery()&&!config.reinforcementSets().isEmpty()&&award.cards().stream().anyMatch(c->!config.reinforcementSets().contains(c.getEdition())))throw new IllegalArgumentException(NeoText.get("lute.unexpectedReinforcementExpansion"));
                if(config.boosterRecovery()&&sharedStock()&&award.cards().stream().anyMatch(c->!config.reinforcementPacks().containsKey(c.getEdition())))throw new IllegalArgumentException(NeoText.get("lute.unexpectedSharedBoosterExpansion"));
            }
            if(!config.ante()&&!collectionLimit.enabled()&&!recycleEliminated&&!protectReinforcements){
                var cards = new ArrayList<>(owned(award.player())); cards.addAll(award.cards());
                owned.set(award.player(),List.copyOf(cards));
            }
            awards.add(award);
        }
    }
    public List<LootSnapshot> pendingLoot() { return List.copyOf(pendingLoot.values()); }
    private Deck deckFor(int id) { return id==0?humanDeck():players.get(id).deck(); }

    /** Freeze actual final-game mains (after sideboarding), or owned pools, at complete-match time. */
    public LootSnapshot freezeLoot(LuteTournament.Match match,Deck firstMain,Deck secondMain) {
        if(rewards.ante())return new LootSnapshot(match,List.of(),List.of(),
                LuteAnte.freeze(owned(match.first()),firstMain),LuteAnte.freeze(owned(match.second()),secondMain));
        return new LootSnapshot(match,lootCards(match.first(),firstMain),lootCards(match.second(),secondMain));
    }
    private List<PaperCard> lootCards(int player,Deck played) {
        var source=rewards.lootSource()==LuteRewardConfig.LootSource.ENTIRE_POOL
                ? owned(player) : played.getMain().toFlatList();
        // Engine deck must contain only owned nonbasic copies, even after sideboarding.
        var available=new ArrayList<>(owned(player));
        var result=new ArrayList<PaperCard>();
        for(var p:source) if(!basic(p)) {
            if(!available.remove(p)) throw new IllegalArgumentException(NeoText.get("lute.matchLootSourceContainsAnUnownedCopy"));
            result.add(p);
        }
        return List.copyOf(result);
    }

    void restoreLootSnapshots(List<LootSnapshot> sources,boolean legacy) {
        pendingLoot.clear();
        if(tournament==null||tournament.finished()||!usesOpponentLoot()) {
            if(!sources.isEmpty()) throw new IllegalArgumentException(NeoText.get("lute.unexpectedPendingLootSnapshots"));
            return;
        }
        var expected=tournament.history().stream().map(LuteTournament.Result::match)
                .filter(m->m.round()==tournament.round().number()).toList();
        for(var snapshot:sources) {
            if((snapshot.firstAnte()!=null)!=rewards.ante()||!expected.contains(snapshot.match())||pendingLoot.putIfAbsent(snapshot.match(),snapshot)!=null)
                throw new IllegalArgumentException(NeoText.get("lute.invalidPendingLootSnapshot"));
        }
        // V1–V4 could not record a historical deck. Migrate their currently available
        // source once, then persist it so subsequent edits cannot affect the pending reward.
        if(legacy) for(var m:expected)
            pendingLoot.putIfAbsent(m,freezeLoot(m,deckFor(m.first()),deckFor(m.second())));
        if(rewards.ante())for(var snap:pendingLoot.values())for(int id:new int[]{snap.match().first(),snap.match().second()})
            LuteAnte.apply(settings,snap.ante(id),new LuteAnte.Transfer(List.of()),owned(id),List.of(),0);
        for(var snap:pendingLoot.values()){
            var result=tournament.history().stream().filter(r->r.match().equals(snap.match())).findFirst().orElseThrow();
            validateChoice(result,snap);
        }
        if(pendingLoot.size()!=expected.size()) throw new IllegalArgumentException(NeoText.get("lute.missingPendingLootSnapshot"));
    }

    private void validateChoice(LuteTournament.Result result,LootSnapshot snapshot){
        var plan=humanAntePlan(result,snapshot);
        if(plan!=null&&plan.total()>0){
            if(snapshot.choice()==null)throw new IllegalArgumentException(NeoText.get("lute.chooseAnteCardsBeforeSettlingTheLoss"));
            validateHumanTransfer(result,plan,snapshot.choice().picks(),snapshot);
        }else if(snapshot!=null&&snapshot.choice()!=null)throw new IllegalArgumentException(NeoText.get("lute.unexpectedAnteCardSelection"));
    }

    /**
     * Commit the completed result and all earned cards in memory together.
     * At a round boundary final eligibility is known. Every participant's loot
     * source is the pre-award deck/pool, so nobody can loot newly won cards.
     */
    public List<LuteRewardCards.Award> recordTournament(LuteTournament.Result result,
                     List<LutePools.Card<PaperCard>> catalog) {
        return recordTournament(result,catalog,usesOpponentLoot()
                ? freezeLoot(result.match(),deckFor(result.match().first()),deckFor(result.match().second())) : null);
    }
    public List<LuteRewardCards.Award> recordTournament(LuteTournament.Result result,
                     List<LutePools.Card<PaperCard>> catalog,LootSnapshot snapshot) {
        if (tournament == null) throw new IllegalStateException(NeoText.get("lute.noTournament"));
        if(pendingAnte!=null&&(!pendingAnte.result().equals(result)||snapshot==null||!pendingAnte.snapshot().equals(snapshot.withChoice(null))))
            throw new IllegalStateException(NeoText.get("lute.settleThePendingAntePaymentFirst"));
        validateChoice(result,snapshot);
        if((result.match().first()==0||result.match().second()==0)&&collectionExcess(0)>0)
            throw new IllegalStateException(NeoText.get("lute.resolveCollectionLimitBeforeTheNextMatch"));
        var next = LuteTournament.restore(tournament.snapshot());
        next.record(result);
        var sources=new java.util.LinkedHashMap<>(pendingLoot);
        if(usesOpponentLoot()) {
            if(snapshot==null||(snapshot.firstAnte()!=null)!=rewards.ante()||!snapshot.match().equals(result.match())||sources.putIfAbsent(result.match(),snapshot)!=null)
                throw new IllegalArgumentException(NeoText.get("lute.missingOrDuplicateMatchTimeLootSnapshot"));
            if(rewards.ante())for(int id:new int[]{result.match().first(),result.match().second()})
                LuteAnte.apply(settings,snapshot.ante(id),new LuteAnte.Transfer(List.of()),owned(id),List.of(),0);
        }
        List<LuteRewardCards.Award> earned = new ArrayList<>();
        var workingOwned=new ArrayList<>(owned);
        var anteRebuilt=new HashMap<Integer,Deck>();
        var reserve=sharedStock()?shared.available(owned):null;
        var notices=new ArrayList<String>();
        boolean lethal=next.battleRoyal();
        boolean boundary = next.awaitingDepletion() || next.finished() || next.round().number() != result.match().round();
        if (boundary && (rewards.reinforcement() || rewards.victory().enabled())) {
            var roundResults=new ArrayList<>(next.history().stream().filter(r->r.match().round()==result.match().round()).toList());
            // Randomized deterministic arbitration when several seats compete for scarce rewards.
            // Settlement order is independent of which match actually finished first.
            if(sharedStock()){
                roundResults.sort(java.util.Comparator.comparingInt(r->r.match().table()));
                java.util.Collections.shuffle(roundResults,new Random(seed ^ ((long)result.match().round()<<32) ^ 0x534841524544L));
            }
            if(rewards.ante()){
                // Resolve transfers before reinforcement, even for the final match.
                var transferOrder=new ArrayList<>(roundResults);
                transferOrder.sort(java.util.Comparator.comparingInt(r->r.match().table()));
                for(var r:transferOrder) {
                    if(r.outcome()==LuteMatchSeries.Outcome.DRAW)continue;
                    int winner=r.outcome()==LuteMatchSeries.Outcome.FIRST?r.match().first():r.match().second();
                    int loser=winner==r.match().first()?r.match().second():r.match().first();
                    int wins=next.standings().stream().filter(v->v.id()==winner).findFirst().orElseThrow().wins();
                    if(!LuteAnte.qualifies(rewards.victory(),r,winner,wins))continue;
                    var frozen=sources.get(r.match()).ante(loser);
                    LuteAnte.Transfer transfer;
                    if(rewards.stagesAnte()){
                        var choicePlan=plan(r,frozen,winner,workingOwned.get(winner));
                        var tiers=choicePlan.tiers();
                        choicePlan=rivalAnteTier(r,sources.get(r.match()),winner,workingOwned.get(winner),choicePlan);
                        if(winner!=0&&rewards.rarityChoice()&&Boolean.getBoolean("lute.acquisition.trace"))
                            System.out.printf("ANTE SETTLE round=%d seat=%d tiers=%s chosen=%s%n",r.match().round(),winner,tiers,choicePlan.rarity());
                        var choice=sources.get(r.match()).choice();
                        boolean humanChoice=rewards.rarityChoice()&&winner==0||rewards.choosesAnte()&&(rewards.winnerChoosesAnte()?winner:loser)==0;
                        transfer=humanChoice&&choicePlan.total()>0?validateHumanTransfer(r,choicePlan,choice.picks(),sources.get(r.match()))
                                :aiPayment(r,choicePlan,sources.get(r.match()),winner,loser,workingOwned.get(winner));
                    }else transfer=LuteAnte.select(rewards.anteAtRound(r.match().round()),settings,rewards.lootSource().anteSource(),workingOwned.get(winner),frozen,anteTransferFloor(),settings.colors().deckMask(loser),anteRng(r.match(),winner));
                    var moved=LuteAnte.apply(settings,frozen,transfer,workingOwned.get(loser),workingOwned.get(winner),anteTransferFloor(),settings.colors().deckMask(loser));
                    if(!lethal&&loser!=0&&!transfer.isEmpty()){
                        // A spell count is only a first filter: verify the real sealed builder.
                        // If no legal rebuild is available, withhold the transfer rather than break the event.
                        try {
                            var rebuilt=LuteStartingEvent.aiDeck(loser,players.get(loser).edition(),moved.loser(),settings.deckSize(),settings.colors());
                            if(ownershipProblem(moved.loser(),rebuilt)!=null)throw new IllegalStateException(NeoText.get("lute.anteRebuildOwnershipMismatch"));
                            anteRebuilt.put(loser,rebuilt);
                        } catch(RuntimeException ex){
                            if(winner==0)notices.add(NeoText.get("lute.anteWithheldRivalCouldNotRebuildA"));
                            continue;
                        }
                    }
                    if(!transfer.isEmpty()){
                        workingOwned.set(loser,moved.loser());workingOwned.set(winner,moved.winner());
                        earned.add(LuteRewardCards.Award.ante(r.match(),winner,frozen,transfer));
                    }else if(winner==0||loser==0)notices.add(NeoText.get("lute.noEligibleAnteCardsRarityChanceSingleton"));
                }
            }
            for (var r : roundResults) {
                for (int id : new int[]{r.match().first(),r.match().second()}) {
                    int rival = id == r.match().first() ? r.match().second() : r.match().first();
                    var score = next.standings().stream().filter(s -> s.id() == id).findFirst().orElseThrow();
                    boolean future = lethal || next.hasPotentialFutureMatch(id) || series!=null&&series.futureCollection(next);
                    int used = (int) awards.stream().filter(a -> a.player() == id && a.kind() == LuteRewardCards.Kind.REINFORCEMENT).count()+(rewards.careerRecoveryLimit()&&series!=null?(int)series.prior().get(id).recoveries():0);
                    Random rng = new Random(seed ^ ((long)r.match().round()<<42) ^ ((long)r.match().table()<<24) ^ ((long)id<<8) ^ 0x4c555445L);
                    if (rewards.reinforcement() && (id == 0 || rewards.aiReinforcement())
                            && rewards.recovery().qualifies(r,id,score.losses(),used,future)) {
                        // Persistent rival colors receive useful recovery cards first.
                        // Battle Royal also favors the human's configured opening colors,
                        // without restricting the human's deck or changing pack sizes.
                        int recoveryMask=settings.colors().locked(id)||lethal?settings.colors().mask(id):LuteColorPlan.UNRESTRICTED;
                        List<PaperCard> cards;
                        if(reserve!=null){
                            var draw=reserve.reinforcement(rewards,settings,workingOwned.get(id),rng,null,recoveryMask);cards=draw.cards();
                            if(id==0&&!draw.note().isEmpty())notices.add(draw.note());
                        }else cards=LuteRewardCards.reinforcements(rewards,settings,players.get(id).edition(),workingOwned.get(id),catalog,rng,recoveryMask);
                        if (!cards.isEmpty()) earned.add(new LuteRewardCards.Award(r.match(),id,LuteRewardCards.Kind.REINFORCEMENT,cards));
                    }
                    if (!rewards.ante() && rewards.victory().qualifies(r,id,score.wins(),future,rng.nextInt(100))) {
                        List<PaperCard> cards;
                        if(reserve!=null){
                            var draw=reserve.loot(rewards,settings,owned(id),rng,null);cards=draw.cards();
                            if(id==0&&!draw.note().isEmpty())notices.add(draw.note());
                        }else{
                            var frozen=sources.get(r.match());
                            if(frozen==null) throw new IllegalStateException(NeoText.get("lute.missingMatchTimeLootSource"));
                            cards=LuteRewardCards.loot(rewards,settings,owned(id),frozen.source(rival),rng);
                        }
                        if (!cards.isEmpty()) earned.add(new LuteRewardCards.Award(r.match(),id,
                                r.outcome() == LuteMatchSeries.Outcome.DRAW ? LuteRewardCards.Kind.DRAW_LOOT : LuteRewardCards.Kind.VICTORY_LOOT,cards));
                    }
                }
            }
        }
        // Stage changes; no partial reward mutation on errors.
        var nextOwned = new ArrayList<>(owned);
        var nextPlayers = new ArrayList<>(players);
        Deck nextHuman = new Deck(humanDeck());
        var nextAlternatives=new LinkedHashMap<String,Deck>();
        otherDecks.forEach((name,deck)->nextAlternatives.put(name,new Deck(deck)));
        for (var award : earned) {
            int id = award.player();
            if(award.kind()==LuteRewardCards.Kind.ANTE){
                int loser=award.loser();var transfer=award.transfer();
                var moved=LuteAnte.apply(settings,award.anteSource(),transfer,nextOwned.get(loser),nextOwned.get(id),anteTransferFloor(),settings.colors().deckMask(loser));
                nextOwned.set(loser,moved.loser());
                if(loser==0){
                    nextHuman=LuteAnte.removeFromBuild(nextHuman,transfer,true);
                    nextAlternatives.replaceAll((name,d)->LuteAnte.removeFromBuild(d,transfer,false));
                }else {
                    var old=nextPlayers.get(loser);var rebuilt=lethal?LuteAnte.removeFromBuild(old.deck(),transfer,true):anteRebuilt.get(loser);
                    rebuilt.setName(playerName(loser));
                    nextPlayers.set(loser,new LuteStartingEvent.Participant(loser,old.edition(),old.startingPool(),rebuilt));
                }
            }
            var cards = new ArrayList<>(nextOwned.get(id)); cards.addAll(award.cards());
            nextOwned.set(id,List.copyOf(cards));
            if (id == 0) {
                nextHuman.getOrCreate(DeckSection.Sideboard).add(award.cards());
                nextAlternatives.values().forEach(d->d.getOrCreate(DeckSection.Sideboard).add(award.cards()));
            }
            else {
                var old = nextPlayers.get(id);
                Deck rebuilt;
                try {
                    if(lethal){rebuilt=new Deck(old.deck());rebuilt.getOrCreate(DeckSection.Sideboard).add(award.cards());}
                    else {
                        var candidate=LuteStartingEvent.aiDeck(id,old.edition(),cards,settings.deckSize(),settings.colors());
                        var prior=new Deck(old.deck());prior.getOrCreate(DeckSection.Sideboard).add(award.cards());
                        rebuilt=LuteCollectionPolicy.retain(prior,candidate,cards,settings.deckSize(),settings.colors().deckMask(id),
                                settings.colors().mask(id),collectionContext(award.match().round(),id,false).risk());
                    }
                }
                catch (RuntimeException ex) {
                    // Legal existing main deck is better than discarding a completed result.
                    System.err.println("LUTE AI deck rebuild failed; retained prior legal main: " + ex.getMessage());
                    rebuilt = new Deck(old.deck()); rebuilt.getOrCreate(DeckSection.Sideboard).add(award.cards());
                }
                if (ownershipProblem(cards,rebuilt) != null) throw new IllegalStateException(NeoText.get("lute.rewardDeckOwnershipMismatch"));
                rebuilt.setName(playerName(id));
                nextPlayers.set(id,new LuteStartingEvent.Participant(id,old.edition(),old.startingPool(),rebuilt));
            }
        }
        if (ownershipProblem(nextOwned.get(0),nextHuman) != null || nextAlternatives.values().stream().anyMatch(d->ownershipProblem(nextOwned.get(0),d)!=null)) throw new IllegalStateException(NeoText.get("lute.humanRewardOwnershipMismatch"));
        // Battle Royal checks the *settled* collection, not the damaged main:
        // Ante may have removed its last usable spells, Reinforcements may rescue it.
        var depleted=lethal&&boundary?LuteBattleRoyal.depleted(settings,nextOwned,next.survivors()):List.<Integer>of();
        if(lethal&&boundary){
            for(int id:next.survivors())if(id>0&&!depleted.contains(id)&&earned.stream().anyMatch(a->a.involves(id))){
                var old=nextPlayers.get(id);
                // Actual builder failure is an error, not an invented elimination.
                var candidate=LuteStartingEvent.aiDeck(id,old.edition(),nextOwned.get(id),settings.deckSize(),settings.colors());
                var rebuilt=LuteCollectionPolicy.retain(old.deck(),candidate,nextOwned.get(id),settings.deckSize(),settings.colors().deckMask(id),
                        settings.colors().mask(id),collectionContext(result.match().round(),id,false).risk());
                if(ownershipProblem(nextOwned.get(id),rebuilt)!=null)throw new IllegalStateException(NeoText.get("lute.battleRoyalRebuildOwnershipMismatch"));
                rebuilt.setName(playerName(id));
                nextPlayers.set(id,new LuteStartingEvent.Participant(id,old.edition(),old.startingPool(),rebuilt));
            }
            if(!depleted.isEmpty())notices.add(NeoText.get("lute.depleted")+String.join(", ",depleted.stream().map(this::playerName).toList())+".");
        }
        var newDiscards=new ArrayList<LuteCollectionLimit.Discard>();
        var returning=boundary&&recycleEliminated?LuteEliminationRecycling.eligible(next,series).stream()
                .filter(id->!collectionReturned(id)).toList():List.<Integer>of();
        var deferredTrims=new LinkedHashMap<Integer,LuteOverflowTrade.Plan>();
        boolean carryWindow=carryTrades(next);
        int exchangeWindow=result.match().round();
        if(boundary&&collectionLimit.enabled())for(int id=1;id<nextOwned.size();id++){
            if(returning.contains(id)||eliminated(id)||depleted.contains(id))continue;
            var old=nextPlayers.get(id);var trimContext=collectionContext(result.match().round(),id,true);
            var drop=LuteCollectionPolicy.trim(collectionLimit,nextOwned.get(id),old.deck(),anteFloor(),
                    settings.colors().deckMask(id),settings.colors().mask(id),settings.deckSize(),trimContext);
            if(drop.isEmpty())continue;
            // Do not throw away the cards before the existing legal trade
            // window. The plan is private and may be abandoned without a draw.
            boolean canTrade=tradeConfig.aiTrading()&&tradePermitted(id,exchangeWindow)
                    &&(carryWindow||next.awaitingDepletion()||!next.finished()&&next.hasPotentialFutureMatch(id))
                    &&LuteOverflowTrade.unusedDrops(nextOwned.get(id),old.deck().getMain().toFlatList(),drop);
            if(canTrade)deferredTrims.put(id,new LuteOverflowTrade.Plan(drop,trimContext));
            else newDiscards.add(trimRival(nextOwned,nextPlayers,id,drop,awards.size()+earned.size(),trades.size()));
        }
        if(lethal&&boundary){
            next.settleDepletion(new LuteTournament.Depletion(result.match().round(),depleted,awards.size()+earned.size(),trades.size(),discards.size()+newDiscards.size()));
            if(recycleEliminated)returning=depleted;
        }
        var newReturns=new ArrayList<LuteEliminationRecycling.Return>();
        for(int id:returning){
            var returned=nextOwned.get(id);
            newReturns.add(new LuteEliminationRecycling.Return(result.match().round(),awards.size()+earned.size(),
                    trades.size(),discards.size()+newDiscards.size(),id,returned));
            nextOwned.set(id,List.of());
            if(id==0){
                nextHuman=new Deck(nextHuman.getName());
                nextAlternatives.replaceAll((name,deck)->new Deck(name));
            }else{
                var old=nextPlayers.get(id);
                nextPlayers.set(id,new LuteStartingEvent.Participant(id,old.edition(),old.startingPool(),new Deck(playerName(id))));
            }
        }
        if(!newReturns.isEmpty()){
            int cardCount=newReturns.stream().mapToInt(r->r.cards().size()).sum();
            notices.add(newReturns.size()+NeoText.get("lute.eliminatedParticipantSReturned")+cardCount+NeoText.get("lute.cardsToTheSharedReserve"));
            if(returning.contains(0))notices.add(NeoText.get("lute.yourCollectionWasReturnedYourRewardAnd"));
        }
        var newTrades=new ArrayList<LuteTradeCards.Trade>();
        if(boundary&&tradeConfig.aiTrading()&&(!next.finished()||carryWindow)){
            var order=new ArrayList<>(carryWindow?next.standings().stream().map(LuteTournament.Standing::id).toList():next.survivors());
            order.remove(Integer.valueOf(0));
            order.removeIf(id->(!carryWindow&&!next.hasPotentialFutureMatch(id))||nextOwned.get(id).isEmpty());
            int round=result.match().round();
            java.util.Collections.shuffle(order,new Random(seed^((long)round<<32)^0x41495452414445L));
            // Fair rotating passes: a rival stops after its first hold, and each
            // successful receipt changes its next forecast. Bound expensive
            // projections across the entire round, not per exchange.
            var acquisitionBudget=LuteForgeAcquisition.RoundBudget.strategic(order.size());
            var active=new ArrayList<>(order);
            var used=new int[players.size()];var totalUsed=new int[players.size()];
            for(int id:order){used[id]=tradeCount(id,round);totalUsed[id]=totalTradeCount(id);}
            for(int pass=0;pass<LuteRivalTrade.MAX_EXCHANGES_PER_WINDOW&&!active.isEmpty();pass++){
              var again=new ArrayList<Integer>();
              for(int id:active){
                if(totalUsed[id]>=LuteTradeConfig.MAX_EXCHANGES||!LuteTradeCards.permits(tradeConfig,used[id]))continue;
                var prior=nextPlayers.get(id);
                var standing=next.standings().stream().filter(v->v.id()==id).findFirst().orElseThrow();
                long usedRecovery=awards.stream().filter(a->a.player()==id&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT).count()
                        +earned.stream().filter(a->a.player()==id&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT).count()
                        +(rewards.careerRecoveryLimit()&&series!=null?series.prior().get(id).recoveries():0);
                if(carryWindow&&!rewards.careerRecoveryLimit())usedRecovery=0;
                int upcomingLosses=carryWindow?0:standing.losses(),upcomingWins=carryWindow?0:standing.wins();
                boolean recoveryDue=rewards.reinforcement()&&rewards.aiReinforcement()&&usedRecovery<rewards.recovery().maxRecoveries()
                        &&(upcomingLosses+1)%rewards.recovery().everyLosses()==0;
                var safetyContext=new LuteTradeSafety.Context(rewards,lethal,carryWindow?1:Math.max(round+1,next.round().number()),recoveryDue);
                // A speculative saving goal is useful only if another between-round
                // trading window is possible after the upcoming match. For
                // elimination, two remaining seats are treated conservatively.
                boolean laterWindow=next.round().bye()==null||!Objects.equals(next.round().bye(),id);
                laterWindow&=next.settings().format()==LuteTournament.Format.ELIMINATION
                        ?next.survivors().size()>2:next.round().number()<next.settings().rounds();
                if(carryWindow)laterWindow=true;
                var savingContext=LuteTradeSavings.Context.nextMatch(rewards,laterWindow,upcomingWins,recoveryDue);
                var strategy=LuteTradeStrategy.Context.nextMatch(rewards,laterWindow,upcomingWins,safetyContext.nextRound());
                var overflow=deferredTrims.get(id);
                var move=LuteRivalTrade.plan(tradeConfig,settings,shared,null,nextOwned,prior,used[id],
                        awards.size()+earned.size(),round,new Random(seed^((long)round<<42)^((long)id<<16)^0x524956414cL^((long)pass*0x9e3779b97f4a7c15L)),collectionLimit,acquisitionBudget,safetyContext,savingContext,strategy,overflow,totalUsed[id]+1<LuteTradeConfig.MAX_EXCHANGES&&LuteTradeCards.permits(tradeConfig,used[id]+1),
                        LuteTradeStyle.assign(tradeConfig.styleMask(),tradeStyleSeed,id));
                if(move==null)continue;
                move.deck().setName(playerName(id));
                // Planner proves a safe fallback trim, but don't actually
                // discard it yet. Keep these unused copies available for the
                // next exchange, without altering its validated main deck.
                var held=new ArrayList<>(nextOwned.get(id));
                for(var offered:move.trade().offered())if(!held.remove(offered))
                    throw new IllegalStateException(NeoText.get("lute.unownedExchangeCopy"));
                held.addAll(move.trade().receivedCards());
                move.discarded().forEach(move.deck().getOrCreate(forge.deck.DeckSection.Sideboard)::add);
                if(ownershipProblem(held,move.deck())!=null)
                    throw new IllegalStateException(NeoText.get("lute.deferredOverflowOwnershipMismatch"));
                nextOwned.set(id,List.copyOf(held));
                nextPlayers.set(id,new LuteStartingEvent.Participant(id,prior.edition(),prior.startingPool(),move.deck()));
                newTrades.add(move.trade());used[id]++;totalUsed[id]++;
                deferredTrims.remove(id);
                if(!move.discarded().isEmpty())
                    deferredTrims.put(id,new LuteOverflowTrade.Plan(move.discarded(),overflow.context()));
                again.add(id);
              }
              active=again;
              if(Boolean.getBoolean("lute.acquisition.metrics"))System.out.printf(
                      "AI TRADE PASS round=%d pass=%d total=%d continuing=%d%n",round,pass+1,newTrades.size(),active.size());
            }
            if(Boolean.getBoolean("lute.acquisition.metrics"))System.out.printf(java.util.Locale.ROOT,
                    "ACQUISITION ROUND round=%d rivals=%d native=%d/%d blocked=%s%n",
                    round,order.size(),acquisitionBudget.calls(),acquisitionBudget.cap(),acquisitionBudget.blocked());
            if(!newTrades.isEmpty())notices.add(newTrades.size()+NeoText.get("lute.rivalExchangeSCompleted"));
        }
        // A Battle Royal depletion settlement may close the trade window.
        // Trim survivors not reached by the exchange loop (never returned pools).
        for(var e:deferredTrims.entrySet()){
            int id=e.getKey();
            if(nextOwned.get(id).isEmpty()||depleted.contains(id)||returning.contains(id))continue;
            newDiscards.add(trimRival(nextOwned,nextPlayers,id,e.getValue().drop(),awards.size()+earned.size(),trades.size()+newTrades.size()));
        }
        if(sharedStock())shared.available(nextOwned);
        if(sharedStock()||rewards.ante()){
            if(boundary&&next.history().stream().anyMatch(r->r.match().round()==result.match().round()&&(r.match().first()==0||r.match().second()==0)))
                sharedNotice=String.join(" ",notices);
        }
        tournament = next;
        pendingAnte=null;
        pendingLoot.clear(); if(!boundary) pendingLoot.putAll(sources);
        owned.clear(); owned.addAll(nextOwned); players.clear(); players.addAll(nextPlayers);
        restoreHumanDeck(nextHuman); otherDecks.clear();otherDecks.putAll(nextAlternatives); awards.addAll(earned);discards.addAll(newDiscards);recycled.addAll(newReturns);trades.addAll(newTrades);
        return List.copyOf(earned);
    }
    private LuteCollectionLimit.Discard trimRival(List<List<PaperCard>> nextOwned,List<LuteStartingEvent.Participant> nextPlayers,
                                                   int id,List<PaperCard> drop,int awardsBefore,int tradesBefore){
        var old=nextPlayers.get(id);
        var left=collectionLimit.remove(nextOwned.get(id),drop,anteFloor(),settings.colors().deckMask(id));
        var kept=LuteCollectionLimit.keepAi(id,old.edition(),old.deck(),left,drop,settings.deckSize(),settings.colors());
        kept.setName(playerName(id));
        if(kept.getMain().countAll()!=settings.deckSize()||ownershipProblem(left,kept)!=null)
            throw new IllegalStateException(NeoText.get("lute.aiCollectionTrimChangedLegalDeck"));
        nextOwned.set(id,left);nextPlayers.set(id,new LuteStartingEvent.Participant(id,old.edition(),old.startingPool(),kept));
        return new LuteCollectionLimit.Discard(awardsBefore,tradesBefore,id,drop);
    }
    void attachTournament(LuteTournament value) {
        if (tournament != null || value.settings().players() != players.size()
                || value.snapshot().seed() != seed) throw new IllegalArgumentException(NeoText.get("lute.tournamentDoesNotMatchRoster"));
        tournament = value;
    }
    public long seed() { return seed; }
    public LutePools.Settings settings() { return settings; }
    public String saveStatus() { return saveStatus; }
    public void saveStatus(String value) { saveStatus = value; }
    public int opponent() { return opponent; }
    public int games() { return games; }
    public void select(int opponent, int games) {
        if (opponent < 1 || opponent >= players.size() || (games != 1 && games != 2 && games != 3)) {
            throw new IllegalArgumentException(NeoText.get("lute.invalidPracticeMatchSelection"));
        }
        this.opponent = opponent;
        this.games = games;
    }
    void restoreRecord(int wins, int losses, String message) {
        if (wins < 0 || losses < 0) throw new IllegalArgumentException(NeoText.get("lute.negativeResultCount"));
        this.wins = wins;
        this.losses = losses;
        this.message = java.util.Objects.requireNonNull(message);
    }
    public String activeDeckName() { return activeDeck; }
    public List<String> deckNames() {
        var names=new ArrayList<String>();names.add(activeDeck);names.addAll(otherDecks.keySet());return List.copyOf(names);
    }
    /** A detached deck view; callers cannot mutate an inactive build. */
    public Deck deck(String name) {
        var d=activeDeck.equals(name)?humanDeck():otherDecks.get(name);
        if(d==null)throw new IllegalArgumentException(NeoText.get("lute.unknownDeck"));
        return new Deck(d);
    }
    public List<Deck> inactiveDecks() { return otherDecks.values().stream().map(Deck::new).toList(); }
    public record DeckState(String active,List<Deck> decks) {}
    public DeckState deckState() { return new DeckState(activeDeck,deckNames().stream().map(this::deck).toList()); }
    public void restoreDeckState(DeckState state) {
        if(state.decks().isEmpty()||state.decks().size()>MAX_DECKS)throw new IllegalArgumentException(NeoText.get("lute.invalidSavedDeckCount"));
        var options=new LinkedHashMap<String,Deck>();
        for(var deck:state.decks()) {
            var name=LuteLocalFiles.name(deck.getName());
            if(!name.equals(deck.getName())||options.keySet().stream().anyMatch(n->n.equalsIgnoreCase(name)))
                throw new IllegalArgumentException(NeoText.get("lute.duplicateOrInvalidSavedDeckName"));
            if(ownershipProblem(owned(0),deck)!=null)throw new IllegalArgumentException(NeoText.get("lute.aSavedDeckDoesNotMatchThe"));
            options.put(name,new Deck(deck));
        }
        var active=options.remove(state.active());
        if(active==null)throw new IllegalArgumentException(NeoText.get("lute.missingActiveDeck"));
        installActive(state.active(),active);otherDecks.clear();otherDecks.putAll(options);
    }
    private String availableName(String requested,String except) {
        var name=LuteLocalFiles.name(requested);
        if(name.contains("/"))throw new IllegalArgumentException(NeoText.get("lute.deckNamesCannotContain"));
        if(deckNames().stream().anyMatch(n->!n.equals(except)&&n.equalsIgnoreCase(name)))
            throw new IllegalArgumentException(NeoText.get("lute.aDeckAlreadyHasThatName"));
        return name;
    }
    public String nextDeckName() {
        for(int i=1;i<=MAX_DECKS+1;i++){
            String name=NeoText.get("lute.deck")+i;if(deckNames().stream().noneMatch(n->n.equalsIgnoreCase(name)))return name;
        }
        throw new IllegalStateException(NeoText.get("lute.noAvailableDeckName"));
    }
    public void createDeck(String requested) {
        if(eliminated(0))throw new IllegalStateException(NeoText.get("lute.youHaveBeenEliminatedFromThisEvent"));
        if(antePendingHuman())throw new IllegalStateException(NeoText.get("lute.waitForPendingAnteSettlementBeforeChanging"));
        if(deckNames().size()>=MAX_DECKS)throw new IllegalArgumentException(NeoText.get("lute.maximum")+MAX_DECKS+NeoText.get("lute.savedDecksPerEvent"));
        var name=availableName(requested,null);
        var fresh=new Deck(name);fresh.getOrCreate(DeckSection.Sideboard).add(owned(0));
        otherDecks.put(activeDeck,new Deck(humanDeck()));installActive(name,fresh);
    }
    public void switchDeck(String name) {
        if(eliminated(0))throw new IllegalStateException(NeoText.get("lute.youHaveBeenEliminatedFromThisEvent"));
        if(antePendingHuman())throw new IllegalStateException(NeoText.get("lute.waitForPendingAnteSettlementBeforeChanging"));
        if(activeDeck.equals(name))return;
        var target=otherDecks.remove(name);
        if(target==null)throw new IllegalArgumentException(NeoText.get("lute.unknownDeck"));
        otherDecks.put(activeDeck,new Deck(humanDeck()));installActive(name,target);
    }
    public void renameDeck(String old,String requested) {
        if(eliminated(0))throw new IllegalStateException(NeoText.get("lute.youHaveBeenEliminatedFromThisEvent"));
        if(antePendingHuman())throw new IllegalStateException(NeoText.get("lute.waitForPendingAnteSettlementBeforeChanging"));
        var name=availableName(requested,old);
        if(old.equals(name))return;
        if(activeDeck.equals(old)){installActive(name,humanDeck());return;}
        var d=otherDecks.remove(old);if(d==null)throw new IllegalArgumentException(NeoText.get("lute.unknownDeck"));
        otherDecks.put(name,new Deck(d,name));
    }
    public void deleteDeck(String name) {
        if(eliminated(0))throw new IllegalStateException(NeoText.get("lute.youHaveBeenEliminatedFromThisEvent"));
        if(antePendingHuman())throw new IllegalStateException(NeoText.get("lute.waitForPendingAnteSettlementBeforeChanging"));
        if(deckNames().size()==1)throw new IllegalArgumentException(NeoText.get("lute.keepAtLeastOneDeck"));
        if(activeDeck.equals(name)) {
            var replacement=otherDecks.keySet().iterator().next();switchDeck(replacement);
        }
        if(otherDecks.remove(name)==null)throw new IllegalArgumentException(NeoText.get("lute.unknownDeck"));
    }
    private void installActive(String name,Deck deck) {
        var group=new DeckGroup(name);group.setHumanDeck(new Deck(deck,name));
        storage.clearDecks();storage.add(group);activeDeck=name;
    }
    public Deck humanDeck() { return storage.get(activeDeck).getHumanDeck(); }
    public void restoreHumanDeck(Deck deck) { storage.get(activeDeck).setHumanDeck(new Deck(deck,activeDeck)); }
    public DraftDeckContext editorContext() { return editorContext(null); }
    public DraftDeckContext editorContext(Runnable onSave) { return new DraftDeckContext(activeDeck, storage, true, onSave, settings.deckSize(),
            cards -> battleRoyal()?LuteDeckBuilder.buildColored(cards,players.get(0).edition(),settings.deckSize(),LuteColorPlan.ALL)
                    :LuteDeckBuilder.build(cards,players.get(0).edition(),settings.deckSize())); }
    public int wins() { return wins; }
    public int losses() { return losses; }
    public String message() { return message; }
    public void message(String message) { this.message = message; }

    /** Prevent both unowned cards and missing cards, even if an editor bug occurs. */
    public String deckProblem() {
        if(collectionReturned(0))return NeoText.get("lute.eliminatedYourCollectionWasReturnedToThe");
        if(eliminated(0))return NeoText.get("lute.eliminatedTooFewUsableSpellsRemain");
        int excess=collectionExcess(0);
        if(excess>0)return NeoText.get("lute.collectionLimitExceededBy")+excess+NeoText.get("lute.card")+(excess==1?"":"s")+NeoText.get("lute.tradeOrDiscardExcessCardsBeforePlaying");
        Deck deck = humanDeck();
        if (deck.getMain().countAll() < settings.deckSize()) return NeoText.get("lute.buildAtLeast")+settings.deckSize()+NeoText.get("lute.cards");
        if(battleRoyal()&&deck.getMain().toFlatList().stream().filter(LuteCollectionLimit::spell).count()<anteFloor())return NeoText.get("lute.battleRoyalRequiresAtLeast")+anteFloor()+NeoText.get("lute.nonlandSpellsInYourDeck");
        String ownership = ownershipProblem(owned(0), deck);
        if (ownership != null) return ownership;
        if (deck.getMain().toFlatList().stream().noneMatch(c -> c.getRules().getType().isLand())) {
            return NeoText.get("lute.addLandsToYourDeck");
        }
        return editorContext().conformanceProblem(deck);
    }

    /** An incomplete build may be saved; unowned or missing spells may not. */
    static String ownershipProblem(List<PaperCard> pool, Deck deck) {
        var remaining = new ArrayList<>(pool);
        remaining.removeIf(LutePracticeSession::basic);
        for (var entry : deck) {
            if (entry.getKey() != DeckSection.Main && entry.getKey() != DeckSection.Sideboard
                    && !entry.getValue().isEmpty()) return NeoText.get("lute.unsupportedExtraDeckSection");
            for (PaperCard card : entry.getValue().toFlatList()) {
                if (!basic(card) && !remaining.remove(card)) {
                    return NeoText.get("lute.cardOutsideYourOwnedPool") + card.getName();
                }
            }
        }
        return remaining.isEmpty() ? null : NeoText.get("lute.theDeckLostOneOrMoreOwned");
    }

    private static boolean basic(PaperCard c) { return c.getRules().getType().isBasicLand(); }

    public void record(Outcome outcome) {
        switch (outcome) {
            case WIN -> { wins++; message = NeoText.get("lute.matchWon"); }
            case LOSS -> { losses++; message = NeoText.get("lute.matchLost"); }
            case NO_RESULT -> message = NeoText.get("lute.matchEndedWithoutAQualifyingResult");
        }
    }
}
