package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** L.U.T.E.-only rarity choice. The hidden branch receives only legal tier
 * quantities and public catalogue printings; it cannot inspect a frozen
 * random payment or the payer's inventory. No extra rolls/native builds. */
final class LuteAnteTierPolicy {
    private LuteAnteTierPolicy(){}
    static final int PUBLIC_NAMES=64, KNOWN_PICKS=6;
    record Estimate(Rarity rarity,int quantity,double deck,double buffer,double currency) {
        double score(){return deck+buffer+currency;}
    }
    record Decision(Rarity rarity,List<Estimate> estimates){}
    static int palette(List<PaperCard> played,int allowed,int fallback){
        int active=0;
        for(var p:played)if(LuteCollectionLimit.spell(p))active|=LuteColorPlan.colors(p);
        active&=allowed;
        return active!=0?active:(fallback&allowed)!=0?fallback&allowed:allowed;
    }
    /** Fixed event policy and own snapshot only. No opponent or stock lookup,
     * no live standings dependence (the human-loss tier is durably staged). */
    record Context(LuteTradeConfig trade,LuteCollectionLimit limit,LuteTradeSafety.Context risk,boolean future){
        static final Context NONE=new Context(null,LuteCollectionLimit.UNLIMITED,LuteTradeSafety.Context.NONE,false);
    }
    static final class Options {
        final Context context;
        final int target,playable,headroom,playableRoom,desired;
        final int[] currency=new int[Rarity.values().length];
        Options(Context context,List<PaperCard> owned,List<PaperCard> played,int palette,int target){
            this.context=context;this.target=target;
            playable=(int)owned.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count();
            var unused=new ArrayList<>(owned);for(var p:played)if(!LuteTradeCards.basic(p))unused.remove(p);
            int off=0;
            for(var p:unused)if(!LuteTradeCards.basic(p)&&!LuteColorPlan.fits(LuteColorPlan.colors(p),palette)){
                off++;var r=LuteTradeCards.rarity(p);if(r!=null)currency[r.ordinal()]++;
            }
            headroom=context.limit().enabled()?Math.max(0,context.limit().maximum()-LuteCollectionLimit.count(owned)):KNOWN_PICKS;
            // A playable spare can survive by displacing an existing off-color
            // spare; a newly won currency card may instead be trimmed.
            playableRoom=Math.min(KNOWN_PICKS,headroom+off);
            int reserve=0;
            if(context.future()){
                reserve=2;
                if(context.risk().active()){
                    var risk=new LuteTradeSafety.Policy(context.risk(),owned,played,palette,target).before;
                    reserve=Math.max(reserve,context.risk().lethal()?risk.worstLoss():(int)Math.ceil(risk.expectedLoss()*1.5));
                }
            }
            desired=target+reserve;
        }
        double buffer(int count){
            double v=0;
            for(int i=0;i<Math.min(count,playableRoom);i++){
                int have=playable+i;
                // Missing functional spells are worth more than speculative
                // backups; Battle Royal retains worst-loss protection.
                if(have<target)v+=8;
                else if(have<desired)v+=context.risk().lethal()?5:2.5;
                else if(context.future()&&have<desired+2)v+=.5;
            }
            return v;
        }
        int cost(Rarity rarity){
            var cfg=context.trade();
            if(cfg==null||!cfg.aiTrading()||!context.future())return 0;
            int n=Math.min(cfg.randomCost(),cfg.colorCost());
            for(var d:LuteTradeCards.Direction.values())if(d.target(rarity)!=null){
                int cost=cfg.cost(LuteTradeCards.Color.ANY,d);
                if(cost>0)n=Math.min(n,cost);
            }
            return n;
        }
        double tradeValue(Rarity rarity,int count){
            int cost=cost(rarity),owned=currency[rarity.ordinal()];
            if(cost==0||owned>=cost||count<=0)return 0;
            int progress=Math.min(cost-owned,Math.min(count,headroom));
            // Credit only progress towards the first new affordable order;
            // neither a guarantee of stock nor a speculative rarity bonus.
            return progress==0?0:2.0*progress/cost+(owned+progress>=cost?1:0);
        }
    }
    private static double expectation(int draws,double probability,java.util.function.IntToDoubleFunction value){
        double[] mass=new double[draws+1];mass[0]=1;
        for(int i=0;i<draws;i++)for(int k=i+1;k>=0;k--)
            mass[k]=mass[k]*(1-probability)+(k==0?0:mass[k-1]*probability);
        double sum=0;for(int k=0;k<=draws;k++)sum+=mass[k]*value.applyAsDouble(k);
        return sum;
    }
    private static Decision best(List<Estimate> estimates){
        // Keep the highest eligible tier on ties; no automatic rarity bonus.
        var best=estimates.stream().max(Comparator.comparingDouble(Estimate::score)
                .thenComparingInt(e->-e.rarity().ordinal())).orElseThrow();
        return new Decision(best.rarity(),List.copyOf(estimates));
    }
    /** Fits/canReceive are own information only. Sample evenly from sorted,
     * distinct public names (including off-color candidates). Not exact Ante odds. */
    static List<LutePools.Card<PaperCard>> sample(List<LutePools.Card<PaperCard>> catalog,Rarity r,
                                                  LuteAcquisitionRules.OwnedNames names){
        var unique=new TreeMap<String,LutePools.Card<PaperCard>>();
        for(var c:catalog)if(c.rarity()==r&&!c.basicLand()&&names.canReceive(c.value()))
            unique.putIfAbsent(c.name(),c);
        var values=new ArrayList<>(unique.values());
        if(values.size()<=PUBLIC_NAMES)return List.copyOf(values);
        var out=new ArrayList<LutePools.Card<PaperCard>>();
        for(int i=0;i<PUBLIC_NAMES;i++)out.add(values.get((int)((i+.5)*values.size()/PUBLIC_NAMES)));
        return List.copyOf(out);
    }
    static Decision hidden(Map<Rarity,Integer> quantities,LuteRewardConfig.AnteSelection difficulty,LutePools.Settings settings,
                           List<PaperCard> played,List<PaperCard> owned,int allowed,int fallback,Context context,
                           List<LutePools.Card<PaperCard>> catalog){
        if(difficulty==LuteRewardConfig.AnteSelection.BRUTAL)throw new IllegalArgumentException("Visible Ante requires known options");
        int palette=palette(played,allowed,fallback),target=LuteDeckBuilder.nonlandTarget(settings.deckSize());
        var screen=new LuteForgeAcquisition.Screen(played,palette,target,owned);
        var names=new LuteAcquisitionRules.OwnedNames(settings,owned);
        var options=new Options(context,owned,played,palette,target);
        var estimates=new ArrayList<Estimate>();
        for(var rarity:Rarity.values()){
            int qty=quantities.getOrDefault(rarity,0);if(qty<=0)continue;
            var cards=sample(catalog,rarity,names);
            int draws=Math.min(qty,KNOWN_PICKS);
            // Public catalogue proxy: one best improvement, not the sum of
            // multiple incompatible improvements. Standard discounts sharply
            // because the loser may deliberately give a less useful card.
            double discount=difficulty==LuteRewardConfig.AnteSelection.STANDARD?.35:1;
            double first=LuteForgeAcquisition.bestOfDraws(cards,screen::value,1);
            double best=LuteForgeAcquisition.bestOfDraws(cards,screen::value,draws);
            // Additional public-catalogue draws are speculative, not actual
            // independent samples from an opponent's hidden inventory.
            double deck=(first+.60*(best-first))*discount;
            double playable=cards.isEmpty()?0:cards.stream().filter(c->LuteColorPlan.playableSpell(c.value(),palette)).count()/(double)cards.size();
            double off=cards.isEmpty()?0:cards.stream().filter(c->!LuteColorPlan.fits(LuteColorPlan.colors(c.value()),palette)).count()/(double)cards.size();
            double buffer=expectation(draws,playable,options::buffer)*discount;
            double currency=expectation(draws,off,n->options.tradeValue(rarity,n));
            estimates.add(new Estimate(rarity,qty,deck,buffer,currency));
        }
        return best(estimates);
    }
    /** Deterministic projected additions with the same card chooser used
     * for actual Brutal payment. A new card can improve only one slot at a
     * time; later additions see the previous slot change. Existing spare
     * copies of a name are not credited as a new deck improvement. */
    static Estimate knownEstimate(Rarity rarity,int quantity,List<LuteAnte.Pick> prefix,LutePools.Settings settings,
                                  List<PaperCard> played,List<PaperCard> owned,int allowed,int fallback,Context context){
        int palette=palette(played,allowed,fallback),target=LuteDeckBuilder.nonlandTarget(settings.deckSize());
        var plan=LuteDeckNeeds.Plan.infer(LuteAiEvaluator.spells(played),target);
        var projected=new ArrayList<>(LuteAiEvaluator.spells(played));
        var inventory=new ArrayList<>(owned);
        var options=new Options(context,owned,played,palette,target);
        double gain=0;int playable=0,off=0;
        for(var pick:prefix){
            var p=pick.card();
            if(LuteColorPlan.playableSpell(p,palette)){
                playable++;
                var spare=new ArrayList<>(inventory);
                for(var x:projected)spare.remove(x);
                boolean already=spare.stream().anyMatch(x->LuteAcquisitionRules.name(x).equals(LuteAcquisitionRules.name(p)));
                if(!already){
                    double base=LuteDeckNeeds.quality(projected,plan),best=base;int index=-1;
                    if(projected.size()<target){
                        var trial=new ArrayList<>(projected);trial.add(p);
                        double q=LuteDeckNeeds.quality(trial,plan);
                        if(q>best){best=q;index=projected.size();}
                    }else for(int i=0;i<projected.size();i++){
                        var old=projected.set(i,p);double q=LuteDeckNeeds.quality(projected,plan);projected.set(i,old);
                        if(q>best+1e-6){best=q;index=i;}
                    }
                    if(index>=0){
                        if(index==projected.size())projected.add(p);else projected.set(index,p);
                        gain+=best-base;
                    }
                }
            }else if(!LuteCollectionLimit.spell(p)&&LuteColorPlan.fits(LuteColorPlan.colors(p),palette)){
                // Compatible utility lands have modest optional value; no
                // invented fixing or native manabase projection.
                gain+=2;
            }
            if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette))off++;
            inventory.add(p);
        }
        return new Estimate(rarity,quantity,gain,options.buffer(playable),options.tradeValue(rarity,off));
    }
    static Decision known(LuteAnte.ChoicePlan plan,LutePools.Settings settings,List<PaperCard> played,
                          List<PaperCard> owned,int allowed,int fallback,Context context){
        var estimates=new ArrayList<Estimate>();
        for(var rarity:plan.tiers()){
            var variant=plan.forTier(rarity);
            boolean bounded=owned.size()<=LuteCollectionPolicy.MAX_POOL&&variant.total()<=LuteCollectionPolicy.MAX_PAYMENT;
            var chooser=bounded?new LuteCollectionPolicy.Chooser(true,played,owned,allowed,fallback,settings.deckSize(),context):null;
            var legacy=bounded?null:new LuteAiAnte.Chooser(true,played,owned,allowed,fallback,settings.deckSize());
            var prefix=new ArrayList<LuteAnte.Pick>();
            // Large custom quantities make witness validation expensive.
            // Bound the inspected prefix, retaining the real full quota.
            int cap=Math.min(variant.total(),variant.total()>12?3:KNOWN_PICKS);
            while(prefix.size()<cap){
                var legal=variant.options(prefix);
                var pick=bounded?chooser.choose(legal):legacy.choose(legal);prefix.add(pick);
                if(bounded)chooser.accept(pick);else legacy.accept(pick);
            }
            estimates.add(knownEstimate(rarity,variant.total(),prefix,settings,played,owned,allowed,fallback,context));
        }
        return best(estimates);
    }
    static LuteAnte.ChoicePlan select(LuteAnte.ChoicePlan plan,LuteRewardConfig cfg,LutePools.Settings settings,
                                     List<PaperCard> played,List<PaperCard> owned,int allowed,int fallback,Context context,
                                     java.util.function.Supplier<List<LutePools.Card<PaperCard>>> publicCatalog){
        if(!cfg.rarityChoice()||plan.tiers().size()<2)return plan;
        Decision decision;
        if(cfg.winnerChoosesAnte())decision=known(plan,settings,played,owned,allowed,fallback,context);
        else{
            var quantities=new EnumMap<Rarity,Integer>(Rarity.class);
            for(var r:plan.tiers())quantities.put(r,plan.forTier(r).total());
            decision=hidden(quantities,cfg.anteSelection(),settings,played,owned,allowed,fallback,context,publicCatalog.get());
        }
        if(Boolean.getBoolean("lute.acquisition.trace"))
            System.out.printf(Locale.ROOT,"ANTE TIER mode=%s highest=%s chosen=%s estimates=%s%n",
                cfg.anteSelection(),plan.tiers().get(0),decision.rarity(),decision.estimates());
        return plan.forTier(decision.rarity());
    }
}
