package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;
import java.util.function.ToDoubleFunction;
import static forge.neo.lute.LutePools.Rarity;

/** A conservative opportunity cost for buying a replaceable deck improvement
 * shortly before a possible Ante acquisition. Does not forecast opponent
 * holdings, inspect hidden reserve, predict match outcomes, or roll rewards.
 * Existing survival loss stress tests remain independent and authoritative. */
final class LuteTradeStrategy {
    private LuteTradeStrategy(){}
    record Context(LuteRewardConfig.AnteSelection mode,LuteRewardConfig.LootSource source,
                   Map<Rarity,Double> weights,Map<Rarity,Integer> amounts) {
        static final Context NONE=new Context(null,null,Map.of(),Map.of());
        Context {weights=Map.copyOf(weights);amounts=Map.copyOf(amounts);}
        boolean active(){return !weights.isEmpty();}
        static Context nextMatch(LuteRewardConfig cfg,boolean laterWindow,int wins,int round){
            if(!laterWindow||!cfg.ante()||!cfg.victory().aiEnabled())return NONE;
            var adjusted=cfg.anteAtRound(round);
            // No reinforcements in this calculation: only winner's access
            // to Ante is relevant. V9 already handles incoming currency.
            var opportunity=LuteTradeSavings.Context.nextMatch(adjusted,true,wins,false);
            if(opportunity.earnable().isEmpty())return NONE;
            return new Context(cfg.anteSelection(),cfg.lootSource(),opportunity.earnable(),adjusted.lootAmounts());
        }
        double flexibility(Rarity rarity){
            if(!active())return 0;
            // Judgmental policy weights, not probabilities or win-rate estimates.
            double selection=switch(mode){case STANDARD->.10;case HARDCORE->.24;case BRUTAL->.45;};
            double scope=switch(source){
                case ANTE_RANDOM->1;
                case ANTE_COLLECTION_FIRST,ANTE_DECK_FIRST->.80;
                case ANTE_DECK_ONLY->.65;
                default->0;
            };
            int quantity=amounts.getOrDefault(rarity,0);
            double breadth=quantity<=0?0:Math.min(1,.5+.125*(quantity-1));
            return selection*scope*breadth*weights.getOrDefault(rarity,0.0);
        }
    }
    record Opportunity(int comparableNames,double comparableValue,double factor){
        static final Opportunity NONE=new Opportunity(0,0,0);
        double cost(double gain){return Math.max(0,Math.min(gain,comparableValue))*factor;}
    }
    /** Reuse the once-per-rival marginal screen. Distinct names, not copies or
     * printings, indicate possible interchangeable improvements. This is a
     * proxy for breadth of deck needs, NOT a distribution of opponents' cards. */
    static final class Alternatives {
        private final Map<Rarity,Map<String,Double>> values=new EnumMap<>(Rarity.class);
        Alternatives(Collection<PaperCard> cards,ToDoubleFunction<PaperCard> score){
            for(var p:cards){
                var r=LuteTradeCards.rarity(p);
                if(r==null)continue;
                double gain=score.applyAsDouble(p);
                if(gain>0)values.computeIfAbsent(r,k->new TreeMap<>()).merge(LuteAcquisitionRules.name(p),gain,Math::max);
            }
        }
        Opportunity forOrder(Context context,Rarity target,double expected){
            return opportunity(context,target,expected,values.getOrDefault(target,Map.of()).values());
        }
    }
    static Opportunity opportunity(Context context,Rarity rarity,double expected,Collection<Double> nameValues){
        double flexibility=context.flexibility(rarity);
        if(!(expected>0)||flexibility<=0)return Opportunity.NONE;
        // Require several distinct plausible improvements. A sole desirable
        // card in the screen is never assumed replaceable by unknown Ante.
        double sum=0;int names=0;
        for(double value:nameValues)if(value>0&&value>=.60*expected){names++;sum+=value;}
        if(names<2)return Opportunity.NONE;
        return new Opportunity(names,sum/names,flexibility*Math.min(1,(names-1)/4.0));
    }
    static double waitValue(double savings,Opportunity opportunity,double gain){
        // Both describe alternatives to trading now; avoid stacking them
        // as if both mutually uncertain opportunities were guaranteed.
        return Math.max(savings,opportunity.cost(gain));
    }
    static boolean canDefer(LuteTradeSafety.Risk risk){
        // Do not defer based on speculative wins when an impending loss
        // can consume the current replacement buffer.
        return risk!=null&&risk.spares()>0&&risk.worstDeficit()==0;
    }
}
