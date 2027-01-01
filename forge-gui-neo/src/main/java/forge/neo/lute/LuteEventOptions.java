package forge.neo.lute;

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
        if(collectionLimit.enabled()&&tournament==null)throw new IllegalArgumentException("Collection limits require a tournament.");
        Objects.requireNonNull(progression); Objects.requireNonNull(pool); Objects.requireNonNull(rewards); Objects.requireNonNull(trading);
        if(progression==LuteSeries.Mode.IRONMAN?(qualifyingPlaces<1||qualifyingPlaces>=players):qualifyingPlaces!=0)throw new IllegalArgumentException("Invalid Ironman qualification cutoff.");
        aiProfiles=LuteAiProfiles.validate(aiProfiles);
        if(pool.sealed()&&(sharedCopies!=0||LuteBattleRoyal.enabled(tournament)))throw new IllegalArgumentException("Sealed uses independent unrestricted pools; select a non-Battle Royal format.");
        if(trading.aiTrading()&&tournament==null)throw new IllegalArgumentException("Rival trading requires a tournament.");
        if(protectReinforcements&&(sharedCopies==0||tournament==null||!rewards.reinforcement()))throw new IllegalArgumentException("Protection requires shared stock and Reinforcements.");
        if(recycleEliminated&&sharedCopies==0)throw new IllegalArgumentException("Elimination recycling requires finite shared stock.");
        // V21 keeps largest per-edition quantity as sharedCopies metadata, not a name cap.
        if(pool.completeExpansions()&&sharedCopies!=pool.expansionQuantities().values().stream().mapToInt(Integer::intValue).max().orElse(0))
            throw new IllegalArgumentException("Complete expansion stock metadata must match the largest selected quantity.");
        if(pool.mixedExpansions()&&!pool.completeExpansions()&&(sharedCopies==0||pool.expansionQuantities().values().stream().anyMatch(q->q>sharedCopies)))
            throw new IllegalArgumentException("Legacy global name cap must be at least the largest expansion quantity.");
        if(sharedCopies<0||sharedCopies>LuteSharedSupply.MAX_COPIES)
            throw new IllegalArgumentException("Invalid shared copy limit.");
        if(sharedCopies>0&&(tournament==null||pool.distribution()!=LutePools.Distribution.EVERYONE_RANDOM
                ||rewards.scope()!=LuteRewardConfig.Scope.TOURNAMENT_SETS
                ||trading.scope()!=LuteRewardConfig.Scope.TOURNAMENT_SETS))
            throw new IllegalArgumentException("Shared events use one selected-set stock for every acquisition.");
        if(!List.of(4,6,8,16,32).contains(players)||tournament==null&&players==6||
                tournament!=null&&tournament.players()!=players)
            throw new IllegalArgumentException("Invalid participant count.");
        if(!pool.excludeBasicLands()||pool.rules().values().stream().anyMatch(r->r.quantity()>250))
            throw new IllegalArgumentException("Invalid starting pool rules.");
        if(tournament!=null){rewards.validateFor(tournament,progression.ongoing());rewards.validateSources(pool);LuteBattleRoyal.validate(tournament,pool,rewards,progression,sharedCopies>0,recycleEliminated);}
        else if(progression.ongoing())throw new IllegalArgumentException("Series require a tournament format.");
        else if(rewards.reinforcement()||rewards.victory().enabled()) throw new IllegalArgumentException("Practice cannot award match rewards.");
    }
    public static LuteEventOptions from(LutePracticeSession session) {
        var t=session.tournament();
        return new LuteEventOptions(session.settings(),session.players().size(),t==null?null:t.settings(),
                session.rewards(),session.tradeConfig(),session.aiProfiles(),session.progression(),session.sharedCopies(),session.collectionLimit(),session.recycleEliminated(),session.protectReinforcements(),session.series()==null?0:session.series().qualifyingPlaces());
    }
}
