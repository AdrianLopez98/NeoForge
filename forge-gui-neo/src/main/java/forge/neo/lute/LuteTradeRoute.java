package forge.neo.lute;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Bounded currency goal values. These are opportunity scores, not predicted
 * future wins or hidden-stock probabilities. A route can begin empty and
 * build toward a targeted order over several windows. No synthetic receipt
 * is ever added to a real pool. */
final class LuteTradeRoute {
    private LuteTradeRoute(){}
    record Goal(Rarity tier,int cost,double value){}
    static final class Plan {
        private final Map<Rarity,Integer> count;
        private final Map<Rarity,Goal> goals;
        Plan(Map<Rarity,Integer> count,Collection<Goal> choices){
            this.count=Map.copyOf(count);
            var g=new EnumMap<Rarity,Goal>(Rarity.class);
            for(var o:choices)if(o.cost()>0&&o.value()>0)
                g.merge(o.tier(),o,(a,b)->a.value()/a.cost()>=b.value()/b.cost()?a:b);
            goals=Map.copyOf(g);
        }
        Goal goal(Rarity tier){return goals.get(tier);}
        int count(Rarity tier){return count.getOrDefault(tier,0);}
        double progress(Rarity tier,int n){
            var g=goals.get(tier);if(g==null||n<=0)return 0;
            // A bounded single order, not an unlimited value for hoarding.
            double fraction=Math.min(1,n/(double)g.cost());
            return g.value()*(.65*fraction+.35*fraction*fraction);
        }
        double receive(Rarity tier,int n){
            if(n<=0)return 0;
            int have=count(tier);
            return Math.max(0,progress(tier,have+n)-progress(tier,have));
        }
        double sacrifice(Rarity tier,int n){
            int have=count(tier);
            return Math.max(0,progress(tier,have)-progress(tier,Math.max(0,have-n)));
        }
    }
    /** Bounded upward-only currency-route search. Every intermediate order
     * pays its full recipe, is discounted by chance of a tradeable receipt,
     * and consumes one of at most three future exchanges. A terminal order
     * must actually be affordable; no hypothetical free cards or rerolls. */
    static final class Chain {
        final int cost;
        final Map<Rarity,Double> cash;
        final List<Goal> terminal;
        Chain(int cost,Map<Rarity,Double> cash,Collection<Goal> goals){
            this.cost=cost;this.cash=Map.copyOf(cash);
            // Retain best goal for each tier/price. No combinatorial catalog search.
            var best=new HashMap<String,Goal>();
            for(var g:goals)if(g.value()>0&&g.cost()>0)
                best.merge(g.tier()+":"+g.cost(),g,(a,b)->a.value()>=b.value()?a:b);
            terminal=List.copyOf(best.values());
        }
        double best(Map<Rarity,Integer> counts,Rarity target,int steps){
            int[] n=new int[Rarity.values().length];
            for(var r:Rarity.values())n[r.ordinal()]=counts.getOrDefault(r,0);
            return best(n,target,Math.min(3,Math.max(0,steps)));
        }
        private double best(int[] n,Rarity target,int steps){
            if(steps==0)return 0;
            double best=0;
            for(var g:terminal)if(g.tier().ordinal()<=target.ordinal()&&n[g.tier().ordinal()]>=g.cost())
                best=Math.max(best,g.value());
            if(steps==1||cost<=1)return best;
            for(int t=1;t<n.length;t++){
                double probability=Math.max(0,Math.min(1,cash.getOrDefault(Rarity.values()[t-1],0.0)));
                if(n[t]<cost||probability==0)continue;
                n[t]-=cost;n[t-1]++;
                // Assume failed currency draws end this plan. Probability
                // is for the next exchange, not certainty of later stock.
                double value=.85*probability*best(n,target,steps-1)-LuteRivalTrade.paymentCost(cost,0);
                n[t-1]--;n[t]+=cost;
                best=Math.max(best,value);
            }
            return best;
        }
        double receive(Map<Rarity,Integer> afterPayment,Rarity target,int steps){
            var paid=new EnumMap<Rarity,Integer>(Rarity.class);paid.putAll(afterPayment);
            paid.merge(target,1,Integer::sum);
            return Math.max(0,best(paid,target,steps)-best(afterPayment,target,steps));
        }
    }
}
