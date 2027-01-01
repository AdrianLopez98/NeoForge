package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;
import java.util.function.*;

/** A bounded urgency premium, not a change to draw odds or native deck quality.
 * Uses actual eligible stock only when visible and public color assignments,
 * never the opponents' collections. No rarity floor or mandatory exchange. */
final class LuteReserveRace {
    private LuteReserveRace(){}
    record Premium(double access,double scarcity) {
        static final Premium NONE=new Premium(0,0);
        double bonus(double gain){return Math.min(8,Math.min(.30,access+scarcity)*Math.max(0,gain));}
    }
    // The expected award volume conditional on a win is a rough measure
    // of access, not a probability of acquiring a specific opponent card.
    static double access(LuteTradeStrategy.Context strategy,LutePools.Rarity target){
        if(!strategy.active())return 0;
        double max=0,own=0;
        for(var tier:LutePools.Rarity.values()){
            double volume=strategy.weights().getOrDefault(tier,0.0)*strategy.amounts().getOrDefault(tier,0);
            max=Math.max(max,volume);if(tier==target)own=volume;
        }
        if(max<=0)return 0;
        // A disabled/zero-payout tier can still be traded for.
        double mode=switch(strategy.mode()){case BRUTAL->1;case HARDCORE->.5;case STANDARD->.25;};
        double scope=switch(strategy.source()){case ANTE_RANDOM->1;case ANTE_COLLECTION_FIRST,ANTE_DECK_FIRST->.8;case ANTE_DECK_ONLY->.65;default->0;};
        return .22*mode*scope*Math.max(0,(max-own)/max);
    }
    static double competition(LuteColorPlan colors,int seat,int seats,int mask){
        if(seats<=1)return 0;
        double total=0;
        for(int id=0;id<seats;id++)if(id!=seat){
            // Unlocked colors are uncertain: use a small prior instead of
            // inspecting the player's hand, deck, or collection.
            total+=colors.locked(id)?(LuteColorPlan.fits(mask,colors.deckMask(id))?1:0):.25;
        }
        return Math.min(1,total/2);
    }
    static Premium assess(LuteTradeStrategy.Context strategy,LutePools.Rarity target,
            List<LutePools.Card<PaperCard>> candidates,boolean visible,
            ToDoubleFunction<PaperCard> value,ToIntFunction<PaperCard> remaining,
            ToDoubleFunction<PaperCard> competition){
        double a=access(strategy,target);
        // No reference to remaining or competition suppliers in hidden mode.
        if(!visible)return new Premium(a,0);
        var copies=new HashMap<String,Integer>();
        for(var c:candidates)copies.merge(c.name(),Math.max(0,remaining.applyAsInt(c.value())),Integer::sum);
        double weighted=0,total=0;
        for(var e:LuteTradePortfolio.distribution(candidates)){
            double gain=value.applyAsDouble(e.card());
            if(gain<3)continue;
            double w=e.weight()*gain;
            int n=copies.getOrDefault(LuteAcquisitionRules.name(e.card()),0);
            // Only eligible physical copies; a plentiful name has no scarcity premium.
            double scarcity=n==1?1:n==2?.5:0;
            weighted+=w*scarcity*Math.max(0,Math.min(1,competition.applyAsDouble(e.card())));total+=w;
        }
        return new Premium(a,total>0?.24*weighted/total:0);
    }
    /** Preserve the top-ranked opportunity. Reserve one of the existing
     * two slots for a positive, safe upgrade if neither top choice is an
     * upgrade. Native comparison still decides whether to trade or hold. */
    static <T> List<T> shortlist(List<T> ranked,int limit,boolean enabled,
             Predicate<T> isUpgrade,ToDoubleFunction<T> priority){
        var result=new ArrayList<>(ranked.subList(0,Math.min(limit,ranked.size())));
        if(enabled&&result.size()>=2&&result.stream().noneMatch(isUpgrade)){
            for(T p:ranked)if(isUpgrade.test(p)&&priority.applyAsDouble(p)>0){
                result.set(result.size()-1,p);break;
            }
        }
        return List.copyOf(result);
    }
}
