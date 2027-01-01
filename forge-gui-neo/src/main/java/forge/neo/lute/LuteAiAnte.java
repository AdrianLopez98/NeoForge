package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;

/** Scores only the legal Ante choices supplied by ChoicePlan. Uses the
 * chooser's match-time deck, not the entire collection's union of colors.
 * The projection is local to this payment: it never edits ownership, builds,
 * the roll, source priority, or the underlying Forge gameplay AI. */
final class LuteAiAnte {
    private LuteAiAnte(){}
    private static final Comparator<LuteAnte.Pick> TIE=Comparator
            .comparing((LuteAnte.Pick p)->p.card().getName())
            .thenComparing(p->p.card().getEdition()).thenComparing(p->p.card().getCollectorNumber())
            .thenComparing(p->p.zone().ordinal());

    private record Swap(double gain,List<PaperCard> spells){}
    private record Choice(LuteAnte.Pick pick,int fit,boolean floor,boolean main,double value){}
    static final class Chooser {
        private final boolean claim;
        private final int palette,allowed,target;
        private final List<PaperCard> owned,projected;
        Chooser(boolean claim,List<PaperCard> played,List<PaperCard> collection,int allowed,int fallback,int deckSize){
            this.claim=claim;this.allowed=allowed;
            int active=0;
            for(var p:played)if(LuteCollectionLimit.spell(p))active|=LuteColorPlan.colors(p);
            active&=allowed;
            palette=active!=0?active:(fallback&allowed)!=0?fallback&allowed:allowed;
            target=LuteDeckBuilder.nonlandTarget(deckSize);
            owned=new ArrayList<>(collection);
            projected=new ArrayList<>(LuteAiEvaluator.spells(played));
        }
        int fit(PaperCard p){
            int colors=LuteColorPlan.colors(p);
            return LuteColorPlan.fits(colors,palette)?0:LuteColorPlan.fits(colors,allowed)?1:2;
        }
        private double deckScore(List<PaperCard> spells){
            // The same role/curve score as AI Lab, but explicitly account for
            // a missing spell slot rather than comparing different-sized sums.
            return (spells.isEmpty()?0:LuteAiEvaluator.score(spells))-40*Math.max(0,target-spells.size());
        }
        private double fixingValue(PaperCard p){
            // Basic lands are never Ante. Value a compatible two-color source
            // higher than a generic utility land; no invented mana sources.
            if(fit(p)!=0)return 0;
            var t=p.getRules().getOracleText().toLowerCase(Locale.ROOT);
            // In L.U.T.E. limited there is no commander; these lands may
            // otherwise look like attractive colorless fixing to the AI.
            if(t.contains("commander's color identity")&&!t.contains("{t}: add {"))return 0;
            if(t.contains("add one mana of the chosen color")||t.contains("add one mana of any color"))return 46;
            int colors=0;
            for(int i=0;i<5;i++)if((palette&(1<<i))!=0&&t.contains("{"+Character.toLowerCase("WUBRG".charAt(i))+"}"))colors|=1<<i;
            return t.contains("{t}: add")&&!t.contains("sacrifice")&&Integer.bitCount(colors)>=2?52:24;
        }
        private Swap bestAddition(PaperCard p,List<PaperCard> deck){
            if(!LuteCollectionLimit.spell(p)||fit(p)!=0)return new Swap(0,deck);
            double base=deckScore(deck);
            var trial=new ArrayList<>(deck);
            if(trial.size()<target){
                trial.add(p);return new Swap(deckScore(trial)-base,List.copyOf(trial));
            }
            double best=0;int index=-1;
            for(int i=0;i<trial.size();i++){
                var old=trial.set(i,p);
                double delta=deckScore(trial)-base;
                trial.set(i,old);
                if(delta>best+.0001){best=delta;index=i;}
            }
            if(index<0)return new Swap(0,deck);
            trial.set(index,p);return new Swap(best,List.copyOf(trial));
        }
        private int copies(List<PaperCard> pool,PaperCard p){
            return (int)pool.stream().filter(x->x.getName().equals(p.getName())).count();
        }
        private double quality(PaperCard p){
            return LuteCollectionLimit.spell(p)?LuteAiEvaluator.spareValue(p,palette):fixingValue(p);
        }
        private double claimValue(PaperCard p){
            if(fit(p)!=0)return LuteAiEvaluator.profile(p).value();
            if(!LuteCollectionLimit.spell(p))return fixingValue(p)*.35;
            var a=LuteAiEvaluator.profile(p);
            // Gain is computed by replacing an actual main-deck slot with
            // the candidate; fills deficient curve/interaction/body roles.
            // A tie values future options without assuming every gain is played.
            double duplicatePenalty=(a.legendary()?10:4)*Math.max(0,copies(owned,p)-(a.legendary()?0:2));
            return quality(p)*.35+bestAddition(p,projected).gain()*1.35-duplicatePenalty;
        }
        private List<PaperCard> spareAfter(List<PaperCard> deck,List<PaperCard> inventory){
            var spare=new ArrayList<>(inventory);
            for(var p:deck)spare.remove(p);
            return spare.stream().filter(p->LuteCollectionLimit.spell(p)&&fit(p)==0).distinct()
                    .sorted(Comparator.comparingDouble((PaperCard p)->LuteAiEvaluator.spareValue(p,palette)).reversed()
                        .thenComparing(PaperCard::getName).thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber))
                    .limit(32).toList();
        }
        private List<PaperCard> afterLoss(PaperCard card,List<PaperCard> inventory){
            var next=new ArrayList<>(projected);
            // Only remove a projected copy if there are no longer enough
            // physical copies. This handles duplicates in main and reserve.
            if(Collections.frequency(next,card)>Collections.frequency(inventory,card)){
                next.remove(card);
                // Consider replacements from the same owned collection.
                // A fixed shortlist bounds work even on very large careers.
                if(next.size()<target){
                    Swap best=new Swap(0,next);
                    for(var replacement:spareAfter(next,inventory)){
                        var s=bestAddition(replacement,next);
                        if(s.gain()>best.gain())best=s;
                    }
                    if(best.gain()>0)return best.spells();
                }
            }
            return next;
        }
        private double surrenderValue(PaperCard p){
            if(fit(p)!=0)return LuteAiEvaluator.profile(p).value()*.25;
            double duplicateDiscount=7*Math.min(3,Math.max(0,copies(owned,p)-2));
            double cost=quality(p)-duplicateDiscount;
            if(!LuteCollectionLimit.spell(p))return cost;
            // An unused card that would substantially improve this deck is
            // an option worth retaining even if its raw set rank is low.
            if(Collections.frequency(owned,p)>Collections.frequency(projected,p))cost+=bestAddition(p,projected).gain();
            var remaining=new ArrayList<>(owned);remaining.remove(p);
            if(Collections.frequency(projected,p)>Collections.frequency(remaining,p)){
                double loss=deckScore(projected)-deckScore(afterLoss(p,remaining));
                cost+=1.5*Math.max(0,loss);
            }
            return cost;
        }
        LuteAnte.Pick choose(List<LuteAnte.Pick> legal){
            long playable=owned.stream().filter(p->LuteColorPlan.playableSpell(p,allowed)).count();
            Comparator<Choice> order;
            if(claim){
                order=Comparator.comparingInt(Choice::fit).thenComparing(Comparator.comparingDouble(Choice::value).reversed())
                        .thenComparing(Choice::pick,TIE);
            }else {
                // Source priority is already enforced by ChoicePlan. Among
                // permitted options avoid depletion first, then off-color,
                // then unused, then the least valuable/replaceable card.
                order=Comparator.comparing(Choice::floor)
                        .thenComparing(Comparator.comparingInt(Choice::fit).reversed())
                        .thenComparing(Choice::main).thenComparingDouble(Choice::value).thenComparing(Choice::pick,TIE);
            }
            return legal.stream().map(p->new Choice(p,fit(p.card()),
                    !claim&&playable<=target&&LuteColorPlan.playableSpell(p.card(),allowed),p.zone()==LuteAnte.Zone.MAIN,
                    claim?claimValue(p.card()):surrenderValue(p.card())))
                    .min(order).orElseThrow(()->new IllegalStateException("No legal Ante choice")).pick();
        }
        void accept(LuteAnte.Pick pick){
            var p=pick.card();
            List<PaperCard> revised;
            if(claim){
                owned.add(p);
                revised=bestAddition(p,projected).spells();
            }else{
                if(!owned.remove(p))throw new IllegalStateException("Ante projection missing owned copy");
                revised=afterLoss(p,owned);
            }
            var copy=List.copyOf(revised);projected.clear();projected.addAll(copy);
        }
    }
}
