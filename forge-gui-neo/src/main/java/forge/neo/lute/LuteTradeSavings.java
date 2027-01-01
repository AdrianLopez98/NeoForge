package forge.neo.lute;

import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** A bounded, one-spare-short option value. Not a prediction of wins or
 * future stock: forecast the currently plausible order and discount waiting.
 * No external rankings, new random draws, or native builder calls. */
final class LuteTradeSavings {
    private LuteTradeSavings(){}
    record Context(Map<Rarity,Double> earnable) {
        static final Context NONE=new Context(Map.of());
        Context { earnable=Map.copyOf(earnable); }
        boolean canEarn(Rarity rarity){return weight(rarity)>0;}
        double weight(Rarity rarity){return earnable.getOrDefault(rarity,0.0);}
        static Context nextMatch(LuteRewardConfig cfg,boolean laterWindow,
                                 int wins,boolean recoveryDue){
            if(!laterWindow)return NONE;
            var earn=new EnumMap<Rarity,Double>(Rarity.class);
            if(cfg.reinforcement()&&cfg.aiReinforcement()&&recoveryDue){
                // Booster contents vary by set: do not predict a rarity from
                // a sealed grant without opening it.
                if(!cfg.boosterRecovery())for(var r:Rarity.values())
                    if(cfg.reinforcementAmounts().getOrDefault(r,0)>0)earn.put(r,1.0);
            }
            if(cfg.victory().enabled()&&cfg.victory().aiEnabled()
                    &&(wins+1)%cfg.victory().everyWins()==0){
                double higherMiss=1;
                double classicFallback=0;
                for(var r:Rarity.values()){
                    boolean pays=cfg.lootAmounts().getOrDefault(r,0)>0;
                    double hit=pays?cfg.lootChance().getOrDefault(r,0)/100.0:0;
                    double weight=switch(cfg.anteRollMode()){
                        case CLASSIC -> Math.min(1,hit+classicFallback*.25);
                        case INDEPENDENT -> hit+(r==Rarity.COMMON?(1-hit)*higherMiss:0);
                        case RARITY_CHOICE -> r==Rarity.COMMON?1:1-higherMiss*(1-hit);
                    };
                    // Classic fallback is conditional on higher tiers being
                    // unavailable, not a second direct rarity roll.
                    classicFallback=pays?Math.min(1,classicFallback+hit):0;
                    higherMiss*=1-hit;
                    if(pays&&weight>0)earn.merge(r,weight,Math::max);
                }
            }
            return earn.isEmpty()?NONE:new Context(earn);
        }
    }
    record Goal(Rarity currency,Rarity target,LuteTradeCards.Color color,int cost,double expectedNet,double receiptWeight) {
        // Judgmental delay/uncertainty discount. Weight describes the
        // configured reward opportunity conditional on a qualifying result,
        // not the probability of obtaining an expendable card or winning.
        double value(){return Math.max(0,expectedNet)*.50*receiptWeight;}
    }
    static Goal competing(List<Goal> goals,Rarity currency,int spent){
        return goals.stream().filter(g->g.currency()==currency&&spent>0)
                .max(Comparator.comparingDouble(Goal::value)).orElse(null);
    }
    static double reservation(List<Goal> goals,Rarity currency,int spent){
        var goal=competing(goals,currency,spent);
        return goal==null?0:goal.value();
    }
}
