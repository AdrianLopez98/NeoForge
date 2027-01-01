package forge.neo.lute;

import forge.neo.NeoText;

import java.util.List;
import java.util.Objects;

/** Only setup choices; no random seed, owned cards, decks or tournament history. */
public record LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
        LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression,int sharedCopies,LuteCollectionLimit collectionLimit,boolean recycleEliminated,boolean protectReinforcements,int qualifyingPlaces) {
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles){
        this(pool,players,tournament,rewards,trading,aiProfiles,LuteSeries.Mode.STANDALONE,0);
    }
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression){
        this(pool,players,tournament,rewards,trading,aiProfiles,progression,0);
    }
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression,int sharedCopies){
        this(pool,players,tournament,rewards,trading,aiProfiles,progression,sharedCopies,LuteCollectionLimit.UNLIMITED);
    }
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression,int sharedCopies,LuteCollectionLimit collectionLimit){
        this(pool,players,tournament,rewards,trading,aiProfiles,progression,sharedCopies,collectionLimit,false);
    }
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression,int sharedCopies,LuteCollectionLimit collectionLimit,boolean recycleEliminated){
        this(pool,players,tournament,rewards,trading,aiProfiles,progression,sharedCopies,collectionLimit,recycleEliminated,false);
    }
    public LuteEventOptions(LutePools.Settings pool,int players,LuteTournament.Settings tournament,
            LuteRewardConfig rewards,LuteTradeConfig trading,List<String> aiProfiles,LuteSeries.Mode progression,int sharedCopies,LuteCollectionLimit collectionLimit,boolean recycleEliminated,boolean protectReinforcements){
        this(pool,players,tournament,rewards,trading,aiProfiles,progression,sharedCopies,collectionLimit,recycleEliminated,protectReinforcements,progression==LuteSeries.Mode.IRONMAN?Math.min(3,players-1):0);
    }
    public java.util.Map<LutePools.Rarity,Integer> reinforcementBudget(){
        return protectReinforcements?LuteReinforcementReserve.amounts(tournament,rewards,progression):LuteReinforcementReserve.zero();
    }
    public LuteEventOptions {
        Objects.requireNonNull(collectionLimit);collectionLimit.validateFor(pool);
        if(collectionLimit.enabled()&&tournament==null)throw new IllegalArgumentException(NeoText.get("lute.collectionLimitsRequireATournament"));
        Objects.requireNonNull(progression); Objects.requireNonNull(pool); Objects.requireNonNull(rewards); Objects.requireNonNull(trading);
        if(progression==LuteSeries.Mode.IRONMAN?(qualifyingPlaces<1||qualifyingPlaces>=players):qualifyingPlaces!=0)throw new IllegalArgumentException(NeoText.get("lute.invalidIronmanQualificationCutoff"));
        aiProfiles=LuteAiProfiles.validate(aiProfiles);
        if(pool.sealed()&&(sharedCopies!=0||LuteBattleRoyal.enabled(tournament)))throw new IllegalArgumentException(NeoText.get("lute.sealedUsesIndependentUnrestrictedPoolsSelectA"));
        if(trading.aiTrading()&&tournament==null)throw new IllegalArgumentException(NeoText.get("lute.rivalTradingRequiresATournament"));
        if(protectReinforcements&&(sharedCopies==0||tournament==null||!rewards.reinforcement()))throw new IllegalArgumentException(NeoText.get("lute.protectionRequiresSharedStockAndReinforcements"));
        if(recycleEliminated&&sharedCopies==0)throw new IllegalArgumentException(NeoText.get("lute.eliminationRecyclingRequiresFiniteSharedStock"));
        // V21 keeps largest per-edition quantity as sharedCopies metadata, not a name cap.
        if(pool.completeExpansions()&&sharedCopies!=pool.expansionQuantities().values().stream().mapToInt(Integer::intValue).max().orElse(0))
            throw new IllegalArgumentException(NeoText.get("lute.completeExpansionStockMetadataMustMatchThe"));
        if(pool.mixedExpansions()&&!pool.completeExpansions()&&(sharedCopies==0||pool.expansionQuantities().values().stream().anyMatch(q->q>sharedCopies)))
            throw new IllegalArgumentException(NeoText.get("lute.legacyGlobalNameCapMustBeAt"));
        if(sharedCopies<0||sharedCopies>LuteSharedSupply.MAX_COPIES)
            throw new IllegalArgumentException(NeoText.get("lute.invalidSharedCopyLimit"));
        if(sharedCopies>0&&(tournament==null||pool.distribution()!=LutePools.Distribution.EVERYONE_RANDOM
                ||rewards.scope()!=LuteRewardConfig.Scope.TOURNAMENT_SETS
                ||trading.scope()!=LuteRewardConfig.Scope.TOURNAMENT_SETS))
            throw new IllegalArgumentException(NeoText.get("lute.sharedEventsUseOneSelectedSetStock"));
        if(!List.of(4,6,8,16,32).contains(players)||tournament==null&&players==6||
                tournament!=null&&tournament.players()!=players)
            throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantCount"));
        if(!pool.excludeBasicLands()||pool.rules().values().stream().anyMatch(r->r.quantity()>250))
            throw new IllegalArgumentException(NeoText.get("lute.invalidStartingPoolRules"));
        if(tournament!=null){rewards.validateFor(tournament,progression.ongoing());rewards.validateSources(pool);LuteBattleRoyal.validate(tournament,pool,rewards,progression,sharedCopies>0,recycleEliminated);}
        else if(progression.ongoing())throw new IllegalArgumentException(NeoText.get("lute.seriesRequireATournamentFormat"));
        else if(rewards.reinforcement()||rewards.victory().enabled()) throw new IllegalArgumentException(NeoText.get("lute.practiceCannotAwardMatchRewards"));
    }
    public static LuteEventOptions from(LutePracticeSession session) {
        var t=session.tournament();
        return new LuteEventOptions(session.settings(),session.players().size(),t==null?null:t.settings(),
                session.rewards(),session.tradeConfig(),session.aiProfiles(),session.progression(),session.sharedCopies(),session.collectionLimit(),session.recycleEliminated(),session.protectReinforcements(),session.series()==null?0:session.series().qualifyingPlaces());
    }
}
