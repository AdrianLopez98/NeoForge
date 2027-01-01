package forge.neo.lute;

import forge.deck.Deck;
import forge.item.PaperCard;
import java.util.*;

/**
 * Mandatory-discard alternative for a single existing between-round exchange.
 * The discard-only baseline is an exact physical multiset, not extra stock.
 * Do not assume any playable receipt before the real random transaction.
 */
final class LuteOverflowTrade {
    private LuteOverflowTrade(){}
    record Plan(List<PaperCard> drop,LuteAnteTierPolicy.Context context) {
        Plan {drop=List.copyOf(drop);}
        int excess(){return drop.size();}
        int relief(int cost,int payout){return Math.min(excess(),Math.max(0,cost-payout));}
        boolean reduces(int cost,int payout){return cost>payout;}
        double bonus(int cost,int payout,LuteTradeCards.Direction direction,boolean targeted){
            int relief=relief(cost,payout);
            return 8.0*relief+(direction==LuteTradeCards.Direction.UP?2:targeted?1:0);
        }
        // Preserve the exact number of copies, especially a used duplicate.
        boolean safeCurrency(List<PaperCard> offer,int palette){
            var unusedDrops=new ArrayList<>(drop);
            for(var p:offer)if(!unusedDrops.remove(p)&&LuteColorPlan.fits(LuteColorPlan.colors(p),palette))return false;
            return true;
        }
        // Retain as many already-designated discard copies as needed to
        // complete the cap. Any shortfall can be paid by the actual receipt.
        List<PaperCard> residual(List<PaperCard> offer,int cost,int payout){
            var left=new ArrayList<>(drop);
            offer.forEach(left::remove);
            int need=Math.max(0,excess()-(cost-payout));
            return List.copyOf(left.subList(0,Math.min(need,left.size())));
        }
        // Don't create a new cost merely to avoid a discard. If net spend
        // exceeds the compulsory trim, charge the additional currency.
        int extraSpend(int cost,int payout){return Math.max(0,cost-payout-excess());}
    }
    static List<PaperCard> minus(List<PaperCard> values,List<PaperCard> remove){
        var left=new ArrayList<>(values);
        for(var p:remove)if(!left.remove(p))throw new IllegalArgumentException("Overflow plan refers to an unowned copy");
        return List.copyOf(left);
    }
    static boolean unusedDrops(List<PaperCard> owned,List<PaperCard> main,List<PaperCard> drops){
        var spare=new ArrayList<>(owned);
        for(var p:main)if(!LuteTradeCards.basic(p)&&!spare.remove(p))return false;
        for(var p:drops)if(!spare.remove(p))return false;
        return true;
    }
    static long playable(List<PaperCard> cards,int palette){
        return cards.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count();
    }
    static LuteTradeSafety.Assessment assess(LuteTradeSafety.Policy safety,List<PaperCard> baseline,
                                              List<PaperCard> remaining,List<PaperCard> main){
        if(playable(remaining,safety.palette)<playable(baseline,safety.palette))
            return new LuteTradeSafety.Assessment(true,0,safety.before,null);
        if(safety.config==null)return new LuteTradeSafety.Assessment(false,0,null,null);
        var after=LuteTradeSafety.risk(LuteTradeSafety.Counts.from(remaining,main,safety.palette),safety.config,safety.target,safety.context.recoveryDue());
        return safety.compare(safety.before,after);
    }
    /** Actual draw is irrevocable. Choose residual trim after it, with the
     * discard-only baseline as the guard. The prevalidated fallback always
     * exists and may include the received card if keeping it is unsafe.
     * No reroll, even if it is another off-color card. */
    static List<PaperCard> finish(Plan plan,LuteCollectionLimit limit,List<PaperCard> owned,
                                  List<PaperCard> offered,List<PaperCard> received,Deck kept,
                                  int floor,int allowed,int fallback,int size,LuteTradeSafety.Policy safety,
                                  List<PaperCard> baseline){
        int n=limit.excess(owned);
        if(n==0)return List.of();
        var safe=new ArrayList<>(plan.residual(offered,offered.size(),received.size()));
        for(var p:received){if(safe.size()==n)break;safe.add(p);}
        if(safe.size()!=n)throw new IllegalStateException("Missing overflow fallback");
        var guaranteed=limit.remove(owned,safe,floor,allowed);
        var main=kept.getMain().toFlatList();
        var baseAssessment=assess(safety,baseline,guaranteed,main);
        if(baseAssessment.blocked())throw new IllegalStateException("Unsafe overflow fallback");
        var adaptive=LuteCollectionPolicy.trim(limit,owned,kept,floor,allowed,fallback,size,plan.context());
        // Avoid main-land fallback here: the unchanged legal main is our
        // comparison point. A normal mandatory trim may still use it.
        if(!unusedDrops(owned,main,adaptive))return List.copyOf(safe);
        var after=limit.remove(owned,adaptive,floor,allowed);
        var actual=assess(safety,baseline,after,main);
        return !actual.blocked()&&actual.cost()<=baseAssessment.cost()+1e-7?adaptive:List.copyOf(safe);
    }
}
