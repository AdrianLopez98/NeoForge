package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import java.util.Map;
import java.util.Objects;
import static forge.neo.lute.LutePools.Rarity;

/** Immutable event options. Both progression systems are opt-in. */
public record LuteRewardConfig(boolean reinforcement, boolean aiReinforcement,
        LuteRewardPolicy.Recovery recovery, Scope scope, boolean preserveSingleton,
        Map<Rarity,Integer> reinforcementAmounts,
        LuteRewardPolicy.Victory victory, LootSource lootSource,
        Map<Rarity,Integer> lootChance, Map<Rarity,Integer> lootAmounts, int anteEscalationInterval, boolean loserChoosesAnte, boolean winnerChoosesAnte, Set<String> reinforcementSets, Map<String,Integer> reinforcementPacks, boolean careerRecoveryLimit, AnteRollMode anteRollMode) {
    public enum AnteRollMode {
        CLASSIC("lute.classicSingleRarity"), INDEPENDENT("lute.independentMultipleRarities"), RARITY_CHOICE("lute.rarityChoiceRolledRarityOrLower");
        private final String label;
        AnteRollMode(String label){this.label=label;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
    }
    // Keep the previous constructor bytecode signature for compatible callers.
    public LuteRewardConfig(boolean reinforcement, boolean aiReinforcement, LuteRewardPolicy.Recovery recovery, Scope scope,
            boolean preserveSingleton, Map<Rarity,Integer> reinforcementAmounts, LuteRewardPolicy.Victory victory,
            LootSource lootSource, Map<Rarity,Integer> lootChance, Map<Rarity,Integer> lootAmounts, int interval,
            boolean loserChoosesAnte, boolean winnerChoosesAnte, Set<String> reinforcementSets, Map<String,Integer> reinforcementPacks, boolean careerRecoveryLimit) {
        this(reinforcement,aiReinforcement,recovery,scope,preserveSingleton,reinforcementAmounts,victory,lootSource,lootChance,lootAmounts,interval,
                loserChoosesAnte,winnerChoosesAnte,reinforcementSets,reinforcementPacks,careerRecoveryLimit,AnteRollMode.CLASSIC);
    }
    public boolean rarityChoice(){return anteRollMode==AnteRollMode.RARITY_CHOICE;}
    public boolean expandedAnte(){return anteRollMode!=AnteRollMode.CLASSIC;}
    public boolean stagesAnte(){return choosesAnte()||rarityChoice();}
    public static final int DEFAULT_ANTE_ESCALATION_INTERVAL=4;
    public LuteRewardConfig(boolean reinforcement, boolean aiReinforcement, LuteRewardPolicy.Recovery recovery,
            Scope scope, boolean preserveSingleton, Map<Rarity,Integer> reinforcementAmounts,
            LuteRewardPolicy.Victory victory, LootSource lootSource, Map<Rarity,Integer> lootChance, Map<Rarity,Integer> lootAmounts) {
        this(reinforcement,aiReinforcement,recovery,scope,preserveSingleton,reinforcementAmounts,victory,lootSource,lootChance,lootAmounts,0);
    }
    public LuteRewardConfig(boolean reinforcement, boolean aiReinforcement, LuteRewardPolicy.Recovery recovery,
            Scope scope, boolean preserveSingleton, Map<Rarity,Integer> reinforcementAmounts,
            LuteRewardPolicy.Victory victory, LootSource lootSource, Map<Rarity,Integer> lootChance,
            Map<Rarity,Integer> lootAmounts, int anteEscalationInterval) {
        this(reinforcement,aiReinforcement,recovery,scope,preserveSingleton,reinforcementAmounts,victory,lootSource,lootChance,lootAmounts,anteEscalationInterval,false);
    }
    public LuteRewardConfig(boolean reinforcement, boolean aiReinforcement, LuteRewardPolicy.Recovery recovery, Scope scope,
            boolean preserveSingleton, Map<Rarity,Integer> reinforcementAmounts, LuteRewardPolicy.Victory victory,
            LootSource lootSource, Map<Rarity,Integer> lootChance, Map<Rarity,Integer> lootAmounts, int interval, boolean loserChoosesAnte) {
        this(reinforcement,aiReinforcement,recovery,scope,preserveSingleton,reinforcementAmounts,victory,lootSource,lootChance,lootAmounts,interval,loserChoosesAnte,false,Set.of(),Map.of(),false);
    }
    /** Display vocabulary is intentionally separate from the serialized
     * booleans: old saves and presets keep exactly their original rules. */
    public enum AnteSelection {
        STANDARD("lute.standardLoserChooses"), HARDCORE("lute.hardcoreRandom"), BRUTAL("lute.brutalWinnerChooses");
        private final String label;
        AnteSelection(String label){this.label=label;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
    }
    public AnteSelection anteSelection(){
        return winnerChoosesAnte?AnteSelection.BRUTAL:loserChoosesAnte||!ante()?AnteSelection.STANDARD:AnteSelection.HARDCORE;
    }
    public String anteSelectionLabel(){return ante()?anteSelection().toString():NeoText.get("lute.noAnte");}
    public boolean choosesAnte(){return loserChoosesAnte||winnerChoosesAnte;}
    public boolean extended(){return winnerChoosesAnte||!reinforcementSets.isEmpty()||!reinforcementPacks.isEmpty()||careerRecoveryLimit;}
    public boolean boosterRecovery(){return !reinforcementPacks.isEmpty();}
    public boolean reinforcementSetAllowed(LutePools.Settings start,String ownSet,String code){
        if(!reinforcementSets.isEmpty())return reinforcementSets.contains(code);
        return switch(scope){case OWN_SET->start.ownSource(ownSet,code);case TOURNAMENT_SETS->start.sets().contains(code);case ALL_SETS->true;};
    }
    public void validateSources(LutePools.Settings start){
        if(!start.sets().containsAll(reinforcementSets)||!start.sets().containsAll(reinforcementPacks.keySet()))
            throw new IllegalArgumentException(NeoText.get("lute.reinforcementsMustUseExpansionsSelectedForThis"));
        int size=0;
        for(String code:reinforcementPacks.keySet()){
            var edition=forge.model.FModel.getMagicDb().getEditions().get(code);
            if(!LuteSealedPool.available(edition))throw new IllegalArgumentException(NeoText.get("lute.noInstalledBoosterTemplateFor")+code+".");
            size+=(edition.getBoosterTemplate().getNumberOfCardsExpected()+1)*reinforcementPacks.get(code);
        }
        if(size>400)throw new IllegalArgumentException(NeoText.get("lute.chooseASmallerReinforcementBoosterMix400"));
    }
    public int anteBonus(int round) {
        if(round<1)throw new IllegalArgumentException(NeoText.get("lute.invalidRound"));
        return anteEscalationInterval==0?0:round/anteEscalationInterval;
    }
    /** Always evaluate from the match's own round, including historical replay. */
    public LuteRewardConfig anteAtRound(int round) {
        int bonus=anteBonus(round);
        if(bonus==0)return this;
        var adjusted=new EnumMap<Rarity,Integer>(Rarity.class);
        lootAmounts.forEach((r,n)->adjusted.put(r,n==0?0:Math.min(100,n+bonus)));
        return new LuteRewardConfig(reinforcement,aiReinforcement,recovery,scope,preserveSingleton,reinforcementAmounts,
                victory,lootSource,lootChance,adjusted,0,loserChoosesAnte,winnerChoosesAnte,reinforcementSets,reinforcementPacks,careerRecoveryLimit,anteRollMode);
    }

    public enum Scope { OWN_SET, TOURNAMENT_SETS, ALL_SETS }
    public enum LootSource {
        MAIN_DECK, ENTIRE_POOL, ANTE_COLLECTION_FIRST, ANTE_DECK_FIRST, ANTE_RANDOM, ANTE_DECK_ONLY;
        public LuteAnte.Source anteSource(){return switch(this){
            case MAIN_DECK, ENTIRE_POOL -> null;
            case ANTE_COLLECTION_FIRST -> LuteAnte.Source.COLLECTION_FIRST;
            case ANTE_DECK_FIRST -> LuteAnte.Source.DECK_FIRST;
            case ANTE_RANDOM -> LuteAnte.Source.RANDOM;
            case ANTE_DECK_ONLY -> LuteAnte.Source.DECK_ONLY;
        };}
    }
    public boolean ante(){return victory.enabled()&&lootSource.anteSource()!=null;}
    public LuteRewardConfig {
        Objects.requireNonNull(recovery); Objects.requireNonNull(scope);
        Objects.requireNonNull(victory); Objects.requireNonNull(lootSource); Objects.requireNonNull(anteRollMode);
        if(anteRollMode!=AnteRollMode.CLASSIC&&(!victory.enabled()||lootSource.anteSource()==null))throw new IllegalArgumentException(NeoText.get("lute.newRollModesRequireActiveAnte"));
        if(anteEscalationInterval<0||anteEscalationInterval>LuteTournament.MAX_BATTLE_ROUNDS
                ||anteEscalationInterval>0&&(!victory.enabled()||lootSource.anteSource()==null))
            throw new IllegalArgumentException(NeoText.get("lute.escalatingAnteRequiresActiveAnteAndA"));
        if(loserChoosesAnte&&winnerChoosesAnte)throw new IllegalArgumentException(NeoText.get("lute.chooseExactlyOneAnteSelectionMode"));
        if((loserChoosesAnte||winnerChoosesAnte)&&(!victory.enabled()||lootSource.anteSource()==null))throw new IllegalArgumentException(NeoText.get("lute.cardChoiceRequiresActiveAnte"));
        if(lootSource.anteSource()!=null&&victory.drawPrize()!=LuteRewardPolicy.DrawPrize.NONE)
            throw new IllegalArgumentException(NeoText.get("lute.anteDoesNotAwardCardsOnDraws"));
        reinforcementSets=Set.copyOf(reinforcementSets);
        reinforcementPacks=Map.copyOf(reinforcementPacks);
        if(reinforcementPacks.values().stream().anyMatch(n->n<1||n>24)||reinforcementPacks.values().stream().mapToInt(Integer::intValue).sum()>24)
            throw new IllegalArgumentException(NeoText.get("lute.chooseAtMost24ReinforcementBoosters"));
        if(!reinforcementPacks.isEmpty()&&!reinforcementSets.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.chooseARarityPoolOrBoostersNot"));
        reinforcementAmounts = validate(reinforcementAmounts, 100);
        lootChance = validate(lootChance, 100);
        lootAmounts = validate(lootAmounts, 100);
        if (anteRollMode==AnteRollMode.CLASSIC&&lootChance.values().stream().mapToInt(Integer::intValue).sum() > 100)
            throw new IllegalArgumentException(NeoText.get("lute.victoryLootPercentagesMustTotal100Or"));
        if(anteRollMode!=AnteRollMode.CLASSIC&&lootAmounts.get(Rarity.COMMON)==0)throw new IllegalArgumentException(NeoText.get("lute.chooseAtLeastOneCommonForThe"));
        if (reinforcement && reinforcementPacks.isEmpty() && reinforcementAmounts.values().stream().noneMatch(n -> n > 0))
            throw new IllegalArgumentException(NeoText.get("lute.chooseAtLeastOneReinforcementCard"));
    }
    private static Map<Rarity,Integer> validate(Map<Rarity,Integer> input,int max) {
        var values = new EnumMap<Rarity,Integer>(Rarity.class);
        for (var r : Rarity.values()) {
            Integer n = input.get(r);
            if (n == null || n < 0 || n > max) throw new IllegalArgumentException(NeoText.get("lute.invalid") + r + NeoText.get("lute.rewardValue"));
            values.put(r,n);
        }
        return Map.copyOf(values);
    }
    public void validateFor(LuteTournament.Settings event) {
        validateFor(event,false);
    }
    public void validateFor(LuteTournament.Settings event,boolean series) {
        if(anteEscalationInterval>0&&!LuteBattleRoyal.enabled(event))
            throw new IllegalArgumentException(NeoText.get("lute.escalatingAnteIsAvailableOnlyInBattle"));
        if (reinforcement) {
            if (!recovery.enabled()) throw new IllegalArgumentException(NeoText.get("lute.reinforcementsRequireAFutureMatchAfterLosing"));
            if(careerRecoveryLimit){
                if(!series||recovery.maxRecoveries()>100000||recovery.everyLosses()>Math.min(5,LuteRewardPolicy.Recovery.eligibleLossLimit(event,true)))throw new IllegalArgumentException(NeoText.get("lute.invalidCareerReinforcementAllowance"));
            }else recovery.validateFor(event,series);
        }
        if (victory.everyWins() > 32) throw new IllegalArgumentException(NeoText.get("lute.victoryFrequencyExceeds32"));
    }
    public static LuteRewardConfig defaults(LuteTournament.Settings event) {
        return new LuteRewardConfig(false,false,event == null ? new LuteRewardPolicy.Recovery(1,0)
                : LuteRewardPolicy.Recovery.defaults(event),Scope.OWN_SET,true,
                values(1,3,5,10), LuteRewardPolicy.Victory.defaults(), LootSource.MAIN_DECK,
                values(10,15,25,50),values(1,1,3,5));
    }
    public static Map<Rarity,Integer> values(int m,int r,int u,int c) {
        return Map.of(Rarity.MYTHIC,m,Rarity.RARE,r,Rarity.UNCOMMON,u,Rarity.COMMON,c);
    }
}
