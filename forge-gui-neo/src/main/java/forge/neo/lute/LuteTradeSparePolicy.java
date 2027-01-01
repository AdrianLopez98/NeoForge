package forge.neo.lute;
import forge.item.PaperCard;
import java.util.*;
import java.util.function.Predicate;

/** Quantity-aware spare screen. Main cards are excluded by the caller.
 * Unranked cards, nonbasic lands and the strongest alternatives are not
 * automatically converted to currency. Protect a reserve of any undersupplied
 * role, and test the complete offer together, not card by card in isolation. */
final class LuteTradeSparePolicy {
    record Need(Predicate<PaperCard> role,int minimum){}
    private final List<PaperCard> owned,main;
    private final int palette;
    private final boolean lethal;
    private final List<Need> needs;
    private final double average;
    LuteTradeSparePolicy(List<PaperCard> owned,List<PaperCard> main,int palette,int target,boolean lethal){
        this.owned=owned;this.main=main;this.palette=palette;this.lethal=lethal;
        var plan=LuteDeckNeeds.Plan.infer(main,target);
        double scale=target/23.0;
        needs=List.of(new Need(p->LuteDeckNeeds.role(p).answer(),ceil(plan.answerGoal())),
                new Need(p->LuteDeckNeeds.role(p).cheapAnswer(),ceil(plan.cheapAnswerGoal())),
                new Need(p->LuteAiEvaluator.profile(p).earlyBody(),ceil(plan.earlyBodyGoal())),
                new Need(p->LuteAiEvaluator.profile(p).body(),ceil(plan.bodyGoal())),
                new Need(p->LuteAiEvaluator.profile(p).earlyAction(),ceil(plan.earlyGoal())),
                new Need(p->LuteAiEvaluator.profile(p).ramp(),ceil((LuteDeckNeeds.snapshot(main).fivePlus()>=4*scale?2:1)*scale)),
                new Need(p->LuteDeckNeeds.role(p).finish()>0,ceil(plan.finishGoal())),
                new Need(p->LuteDeckNeeds.role(p).advantage()>0,ceil(plan.advantageGoal())));
        average=main.stream().filter(LuteCollectionLimit::spell).mapToDouble(p->LuteAiEvaluator.profile(p).value()).average().orElse(40);
    }
    private static int ceil(double n){return (int)Math.ceil(n);}
    private boolean fits(PaperCard p){return LuteColorPlan.playableSpell(p,palette);}
    private long count(List<PaperCard> p,Need n){return p.stream().filter(this::fits).filter(n.role()).count();}
    boolean eligible(PaperCard p){
        if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette))return true;
        if(!fits(p))return false;
        var a=LuteAiEvaluator.profile(p);
        if(!a.ranked())return false;
        // Unknown ranks and strong nonbasic options remain protected.
        long copies=owned.stream().filter(c->LuteAcquisitionRules.name(c).equals(LuteAcquisitionRules.name(p))).count();
        boolean redundant=a.value()<=Math.min(62,average+1) && copies>=3;
        // Allow an unused, adequately covered role even when its absolute
        // rank isn't terrible. Preserve stronger-than-main alternatives.
        if(!(a.value()<=Math.min(65,average+3)||redundant||LuteAiEvaluator.expendable(p,owned,palette)))return false;
        for(Need n:needs)if(n.role().test(p)){
            long have=count(owned,n),inMain=count(main,n);
            if(have<=n.minimum() || lethal&&inMain<n.minimum()&&have<=n.minimum()+1)return false;
        }
        return true;
    }
    boolean keepsRoles(List<PaperCard> remaining){
        for(Need n:needs){
            long before=count(owned,n);
            int desired=n.minimum()+(lethal?1:0);
            if(count(remaining,n)<Math.min(before,desired))return false;
        }
        return true;
    }
    /** Jointly safe currency counts for a route. Count only compatible spares
     * that can actually be paid while preserving the current floor and roles.
     * Used as a conservative forecast, not a pre-authorized multi-trade. */
    Map<LutePools.Rarity,Integer> currency(List<PaperCard> sortedUnused,List<PaperCard> offer,int floor){
        var left=new ArrayList<>(owned);
        for(var p:offer)if(!left.remove(p))return Map.of();
        var spare=new ArrayList<>(sortedUnused);offer.forEach(spare::remove);
        var counts=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
        int playable=(int)left.stream().filter(this::fits).count();
        for(var p:spare){
            if(!left.remove(p))continue;
            boolean on=fits(p);
            if(on&&(playable-1<floor||!keepsRoles(left))){left.add(p);continue;}
            if(on)playable--;
            var r=LuteTradeCards.rarity(p);if(r!=null)counts.merge(r,1,Integer::sum);
        }
        return counts;
    }
}
