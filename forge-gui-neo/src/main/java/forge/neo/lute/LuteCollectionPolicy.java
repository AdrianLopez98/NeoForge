package forge.neo.lute;

import forge.item.PaperCard;
import forge.deck.Deck;
import forge.deck.DeckSection;
import java.util.*;

/** Own collection decisions only. All actual draws, legal payment options,
 * source precedence, ownership and stock remain in the original rule engine. */
final class LuteCollectionPolicy {
    private LuteCollectionPolicy(){}
    static final int MAX_POOL=240, MAX_PAYMENT=12, MAX_TRIM=24, REPLACEMENTS=24;
    private static final Comparator<PaperCard> ORDER=Comparator.comparing(PaperCard::getName)
            .thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber);
    static final class Chooser {
        final boolean claim;
        final int palette,allowed,target;
        final LuteAnteTierPolicy.Context context;
        final LuteDeckNeeds.Plan plan;
        final List<PaperCard> owned,main;
        Chooser(boolean claim,List<PaperCard> played,List<PaperCard> inventory,int allowed,int fallback,int size,LuteAnteTierPolicy.Context ctx){
            this.claim=claim;this.allowed=allowed;target=LuteDeckBuilder.nonlandTarget(size);context=ctx;
            palette=LuteAnteTierPolicy.palette(played,allowed,fallback);
            owned=new ArrayList<>(inventory);main=new ArrayList<>(played);
            plan=LuteDeckNeeds.Plan.infer(LuteAiEvaluator.spells(played),target);
        }
        boolean fits(PaperCard p){return LuteColorPlan.fits(LuteColorPlan.colors(p),palette);}
        int fitCopies(){return (int)owned.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count();}
        List<PaperCard> unused(List<PaperCard> pool,List<PaperCard> deck){
            var spare=new ArrayList<>(pool);
            for(var p:deck)if(!LuteTradeCards.basic(p))spare.remove(p);
            return spare;
        }
        double quality(List<PaperCard> deck){return LuteDeckNeeds.quality(deck,plan);}
        double backup(PaperCard p,int copies,int playable){
            if(!context.future()||!fits(p))return 0;
            if(!LuteCollectionLimit.spell(p))return 2.0/(1+copies);
            var a=LuteAiEvaluator.profile(p);
            double v=Math.max(0,LuteAiEvaluator.spareValue(p,palette));
            int extra=Math.max(0,playable-target);
            double scarcity=extra<3?1:extra<6?.65:.35;
            // Preserve valuable alternatives even after the basic buffer is full.
            return (2+.07*v)*scarcity/(1+Math.max(0,copies-(a.legendary()?0:1))*.7);
        }
        LuteTradeSafety.Risk risk(List<PaperCard> pool,List<PaperCard> deck){
            return context.risk().active()?LuteTradeSafety.risk(LuteTradeSafety.Counts.from(pool,deck,palette),
                    context.risk().next(),target,context.risk().recoveryDue()):null;
        }
        double severity(LuteTradeSafety.Risk r){
            if(r==null)return 0;
            return 8*r.expectedLoss()+18*r.exposure()+5*r.stress()+8*r.weightedWorstDeficit()
                    +(context.risk().lethal()?24:4)*r.worstDeficit();
        }
        /** Marginal loss-risk value, including same-tier expendable shields.
         * No exact next-opponent inventory or guaranteed rescue assumed. */
        double riskDelta(LuteTradeSafety.Risk before,LuteTradeSafety.Risk after){
            return Math.max(-45,Math.min(45,severity(before)-severity(after)));
        }
        List<PaperCard> addToMain(PaperCard p){
            var trial=new ArrayList<>(main);
            if(!fits(p)||!LuteCollectionLimit.spell(p))return trial;
            // An unused copy of this name already represents the option.
            if(unused(owned,main).stream().anyMatch(x->x.getName().equals(p.getName())))return trial;
            int count=LuteAiEvaluator.spells(main).size();
            double base=quality(main),best=base;int index=-1;
            if(count<target){
                trial.add(p);return quality(trial)>base+1e-7?trial:new ArrayList<>(main);
            }
            for(int i=0;i<trial.size();i++)if(LuteCollectionLimit.spell(trial.get(i))){
                var old=trial.set(i,p);double q=quality(trial);trial.set(i,old);
                if(q>best+1e-7){best=q;index=i;}
            }
            if(index>=0)trial.set(index,p);
            return trial;
        }
        List<PaperCard> afterLoss(PaperCard p,List<PaperCard> pool){
            var trial=new ArrayList<>(main);
            if(Collections.frequency(main,p)<=Collections.frequency(pool,p))return trial;
            trial.remove(p);
            if(!LuteCollectionLimit.spell(p))return trial;
            var spare=unused(pool,trial).stream().filter(x->LuteColorPlan.playableSpell(x,palette)).distinct()
                    .sorted(Comparator.comparingDouble((PaperCard x)->LuteAiEvaluator.spareValue(x,palette)).reversed().thenComparing(ORDER))
                    .limit(REPLACEMENTS).toList();
            var score=new LuteAiEvaluator.MarginalScore(LuteAiEvaluator.spells(trial),plan);
            PaperCard best=null;double gain=0;
            for(var x:spare){double g=score.bestWith(x,target);if(g>gain+1e-7){gain=g;best=x;}}
            if(best!=null)trial.add(best);
            return trial;
        }
        record Value(double score,List<PaperCard> projected,int deficit){}
        Value value(PaperCard p,LuteTradeSafety.Risk before,LuteAnteTierPolicy.Options options){
            var next=new ArrayList<>(owned);
            int copies=(int)owned.stream().filter(x->x.getName().equals(p.getName())).count();
            if(claim){
                var projected=addToMain(p);next.add(p);
                double gain=Math.max(0,quality(projected)-quality(main));
                if(!LuteCollectionLimit.spell(p)&&fits(p))gain+=2;
                // Expendable nonplayables may be lost to cap trimming.
                boolean retain=!context.limit().enabled()||options.headroom>0||fits(p);
                var after=retain?risk(next,projected):before;
                double surplus=retain?backup(p,copies,fitCopies()):0;
                if(!fits(p)){var r=LuteTradeCards.rarity(p);if(r!=null)surplus+=options.tradeValue(r,1);}
                return new Value(gain+surplus+riskDelta(before,after),projected,0);
            }
            if(!next.remove(p))throw new IllegalArgumentException("Unowned sacrifice");
            var projected=afterLoss(p,next);
            double cost=Math.max(0,quality(main)-quality(projected));
            if(!LuteCollectionLimit.spell(p)&&projected.size()<main.size())cost+=15;
            boolean unusedCopy=Collections.frequency(owned,p)>Collections.frequency(main,p);
            if(unusedCopy&&LuteColorPlan.playableSpell(p,palette)&&copies==1){
                var score=new LuteAiEvaluator.MarginalScore(LuteAiEvaluator.spells(main),plan);
                cost+=.4*score.bestWith(p,target);
            }
            cost+=backup(p,Math.max(0,copies-1),fitCopies()-1);
            var after=risk(next,projected);
            // Shrinking possible future payment targets is not itself a benefit.
            cost+=Math.max(0,riskDelta(after,before));
            // Preserve a first affordable trade if otherwise comparable.
            var rarity=LuteTradeCards.rarity(p);
            if(unusedCopy&&!fits(p)&&rarity!=null&&options.cost(rarity)>0&&options.currency[rarity.ordinal()]==options.cost(rarity))cost+=3;
            int deficit=after==null||!context.risk().lethal()?0:after.worstDeficit();
            return new Value(cost,projected,deficit);
        }
        LuteAnte.Pick choose(List<LuteAnte.Pick> choices){
            var before=risk(owned,main);
            var options=new LuteAnteTierPolicy.Options(context,owned,main,palette,target);
            var valued=new HashMap<PaperCard,Value>();
            long legalSpells=owned.stream().filter(p->LuteColorPlan.playableSpell(p,allowed)).count();
            Comparator<LuteAnte.Pick> tie=Comparator.comparing(LuteAnte.Pick::card,ORDER).thenComparing(p->p.zone().ordinal());
            Comparator<LuteAnte.Pick> cmp;
            if(claim)cmp=Comparator.comparingDouble((LuteAnte.Pick p)->-valued.get(p.card()).score()).thenComparing(tie);
            else cmp=Comparator.comparing((LuteAnte.Pick p)->legalSpells<=target&&LuteColorPlan.playableSpell(p.card(),allowed))
                    .thenComparingInt(p->valued.get(p.card()).deficit()).thenComparingDouble(p->valued.get(p.card()).score())
                    .thenComparing(p->p.zone()==LuteAnte.Zone.MAIN).thenComparing(tie);
            for(var p:choices)valued.computeIfAbsent(p.card(),c->value(c,before,options));
            return choices.stream().min(cmp).orElseThrow();
        }
        void accept(LuteAnte.Pick pick){
            var p=pick.card();
            List<PaperCard> revised;
            if(claim){revised=addToMain(p);owned.add(p);}
            else{if(!owned.remove(p))throw new IllegalArgumentException("Unowned sacrifice");revised=afterLoss(p,owned);}
            main.clear();main.addAll(revised);
        }
    }
    static LuteAnte.Transfer auto(LuteAnte.ChoicePlan plan,boolean claim,List<PaperCard> played,List<PaperCard> owned,
                                  int allowed,int fallback,int size,LuteAnteTierPolicy.Context ctx){
        if(plan.total()==0)return plan.randomTransfer();
        if(plan.total()>MAX_PAYMENT||owned.size()>MAX_POOL)return claim?plan.autoChoose(played,allowed,fallback):plan.autoChoose();
        var selection=new ArrayList<LuteAnte.Pick>();
        var chooser=new Chooser(claim,played,owned,allowed,fallback,size,ctx);
        while(selection.size()<plan.total()){
            var pick=chooser.choose(plan.options(selection));selection.add(pick);chooser.accept(pick);
        }
        return plan.confirm(selection);
    }
    static List<PaperCard> trim(LuteCollectionLimit limit,List<PaperCard> owned,Deck deck,int floor,int mask,int fallback,int size,LuteAnteTierPolicy.Context context){
        int n=limit.excess(owned);
        if(n==0)return List.of();
        if(n>MAX_TRIM||owned.size()>MAX_POOL)return limit.selectAi(owned,deck,floor,mask);
        var chooser=new Chooser(false,deck.getMain().toFlatList(),owned,mask,fallback,size,context);
        var selected=new ArrayList<PaperCard>();
        while(selected.size()<n){
            long budget=chooser.owned.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count()-floor;
            var legal=chooser.unused(chooser.owned,chooser.main).stream().filter(p->!LuteTradeCards.basic(p))
                    .filter(p->budget>0||!LuteColorPlan.playableSpell(p,mask))
                    .distinct().map(p->new LuteAnte.Pick(p,LuteAnte.Zone.RESERVE)).toList();
            if(legal.isEmpty())return limit.selectAi(owned,deck,floor,mask); // existing main-land fallback
            var p=chooser.choose(legal);selected.add(p.card());chooser.accept(p);
        }
        limit.remove(owned,selected,floor,mask);return List.copyOf(selected);
    }
    /** Evaluate only after the actual random grant. Retain a legal existing
     * main if the native/optimizer rebuild is worse; do not change the draw. */
    static Deck retain(Deck prior,Deck rebuilt,List<PaperCard> owned,int size,int allowed,int fallback,LuteTradeSafety.Context risk){
        if(prior.getMain().countAll()!=size||LutePracticeSession.ownershipProblem(owned,prior)!=null)return rebuilt;
        if(rebuilt.getMain().countAll()!=size||LutePracticeSession.ownershipProblem(owned,rebuilt)!=null)return prior;
        var a=prior.getMain().toFlatList();var b=rebuilt.getMain().toFlatList();
        int target=LuteDeckBuilder.nonlandTarget(size),palette=LuteAnteTierPolicy.palette(a,allowed,fallback);
        var plan=LuteDeckNeeds.Plan.infer(LuteAiEvaluator.spells(a),target);
        boolean keep=LuteAiEvaluator.deckScore(b)+1e-7<LuteAiEvaluator.deckScore(a)
                ||LuteDeckNeeds.quality(b,plan)+1e-7<LuteDeckNeeds.quality(a,plan)
                ||!new LuteTradeSafety.Policy(risk,owned,a,palette,target).keepsSafety(owned,a,b);
        if(keep&&Boolean.getBoolean("lute.acquisition.trace"))System.out.println("COLLECTION RETAIN prior main after actual grant");
        return keep?prior:rebuilt;
    }
}
