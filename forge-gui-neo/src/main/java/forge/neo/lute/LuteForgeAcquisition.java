package forge.neo.lute;

import forge.item.PaperCard;
import forge.util.MyRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.ToDoubleFunction;

/** L.U.T.E. acquisition sandbox. Forge's original builder runs only on copied
 * collections on a dedicated daemon thread with its own RNG. No simulated
 * reward is committed; the real trade still uses LuteTradeCards.chooseBundle.
 * A bounded inexpensive screen uses the existing fundamentals evaluator;
 * final comparisons use actual Forge decks with a common random seed. */
final class LuteForgeAcquisition {
    private LuteForgeAcquisition(){}
    private static final ThreadPoolExecutor WORKER=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1),r->{
        Thread t=new Thread(r,"LUTE acquisition probe");t.setDaemon(true);return t;
    });
    /** One fresh budget per settled round, allocated in the existing seeded
     * shuffled rival order. No save-state or dependence on the real draw RNG.
     * Never start a baseline without room for at least one counterfactual.
     * On a native timeout stop further native rebuilds in this round. */
    static final class RoundBudget {
        private final int max, perDecision;
        private int calls,remainingRivals;
        private boolean nativeBlocked,screenBlocked;
        RoundBudget(int rivals){remainingRivals=Math.max(0,rivals);max=Math.min(24,remainingRivals*2);perDecision=MAX_BUILDS;}
        private RoundBudget(){max=MAX_BUILDS;remainingRivals=1;perDecision=MAX_BUILDS;}
        private RoundBudget(int rivals,boolean strategic){remainingRivals=Math.max(0,rivals);max=Math.min(24,Math.max(5,rivals*8));perDecision=5;}
        static RoundBudget strategic(int rivals){return new RoundBudget(rivals,true);}
        static RoundBudget single(){return new RoundBudget();}
        int cap(){return max;}
        int calls(){return calls;}
        boolean canStart(){return !nativeBlocked&&max-calls>=2;}
        // Allocate two builds before granting a third. Reserve coverage for
        // later rivals when capacity suffices; skipped trades leave headroom.
        int beginRival(){
            int rivals=Math.max(1,remainingRivals);
            remainingRivals=Math.max(0,remainingRivals-1);
            return Math.min(perDecision,Math.max(0,Math.min(max-calls,Math.max(2,max-calls-2*(rivals-1)))));
        }
        boolean take(){if(nativeBlocked||calls>=max)return false;calls++;return true;}
        void blockNative(){nativeBlocked=true;}
        void blockScreen(){screenBlocked=true;blockNative();}
        boolean screenAllowed(){return !screenBlocked;}
        boolean blocked(){return nativeBlocked;}
    }
    private static final long PROBE_SEED=0x4c555445L;
    static final int SHORTLIST=2, SAMPLES=2, MAX_BUILDS=3;
    record Odds(int names,double chance,double mean){}
    /** Exact one-draw distribution: uniform name, then uniform eligible printing.
     * Do not weight a name by the count of its printings or physical copies. */
    static Odds odds(List<LutePools.Card<PaperCard>> candidates,ToDoubleFunction<PaperCard> value){
        var groups=new LinkedHashMap<String,List<PaperCard>>();
        for(var c:candidates)groups.computeIfAbsent(c.name(),k->new ArrayList<>()).add(c.value());
        if(groups.isEmpty())return new Odds(0,0,0);
        double chance=0,mean=0;
        for(var group:groups.values()){
            double positive=0,sum=0;
            for(var p:group){double v=value.applyAsDouble(p);sum+=v;if(v>1e-6)positive++;}
            chance+=positive/group.size();mean+=sum/group.size();
        }
        return new Odds(groups.size(),chance/groups.size(),mean/groups.size());
    }
    /** Approximate best single improvement in a multi-card reward, not a
     * sum of incompatible swaps for the same weakest slot. Independent
     * name-first draws are a conservative single-improvement proxy, NOT
     * exact bundle odds under changing stock/singleton eligibility.
     * The actual native probe, when measured, evaluates the complete bundle. */
    static double bestOfDraws(List<LutePools.Card<PaperCard>> candidates,ToDoubleFunction<PaperCard> value,int draws){
        if(candidates.isEmpty()||draws<=0)return 0;
        var sizes=new HashMap<String,Integer>();
        for(var c:candidates)sizes.merge(c.name(),1,Integer::sum);
        record Outcome(double value,double weight){}
        var outcomes=new ArrayList<Outcome>();
        for(var c:candidates)outcomes.add(new Outcome(Math.max(0,value.applyAsDouble(c.value())),1.0/sizes.size()/sizes.get(c.name())));
        outcomes.sort(Comparator.comparingDouble(Outcome::value));
        double cum=0,prev=0,total=0;
        for(var o:outcomes){cum=Math.min(1,cum+o.weight());double next=Math.pow(cum,draws);total+=o.value()*(next-prev);prev=next;}
        return total;
    }
    /** Screen uses one-card swaps against a real active main. No hypothetical
     * card may be cast outside the current palette. No rarity bonus. Cache per
     * exact printing for this one decision; no stale results across rounds. */
    static final class Screen {
        private final LuteAiEvaluator.MarginalScore scorer;
        private final int palette,target;
        private final LuteDeckNeeds.Plan plan;
        private final double activeQuality,activeScore;
        private final Set<String> unusedNames;
        private final Map<PaperCard,Double> cache=new HashMap<>();
        Screen(List<PaperCard> main,int palette,int target){
            this(main,palette,target,main);
        }
        Screen(List<PaperCard> main,int palette,int target,List<PaperCard> owned){
            var spells=LuteAiEvaluator.spells(main);
            plan=LuteDeckNeeds.Plan.infer(spells,target);
            this.scorer=new LuteAiEvaluator.MarginalScore(spells,plan);
            activeQuality=scorer.quality(target);activeScore=LuteAiEvaluator.score(spells);
            this.palette=palette;this.target=target;
            var available=new ArrayList<>(owned);
            for(var p:main)if(!LuteTradeCards.basic(p))available.remove(p);
            var unused=new HashSet<String>();
            for(var p:available)if(!LuteTradeCards.basic(p))unused.add(LuteAcquisitionRules.name(p));
            unusedNames=Set.copyOf(unused);
        }
        LuteDeckNeeds.Plan plan(){return plan;}
        double activeQuality(){return activeQuality;}
        double activeScore(){return activeScore;}
        double value(PaperCard p){return cache.computeIfAbsent(p,this::compute);}
        private double compute(PaperCard p){
            if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette))return 0;
            // A name already sitting in the spare collection can already
            // perform this hypothetical single swap. Don't pay to rediscover
            // it; copies entirely used by the active main remain eligible.
            if(unusedNames.contains(LuteAcquisitionRules.name(p)))return 0;
            if(!LuteCollectionLimit.spell(p))return 2;
            return Math.min(120,scorer.bestWith(p,target));
        }
    }
    /** All cheap speculative scoring is performed on the same dedicated
     * worker as native Forge probes, so even a future random hint implementation
     * cannot consume the real caller's RNG. Populate the entire decision cache
     * before handing it back. A failed screen skips this optional trade. */
    static Screen prepare(List<PaperCard> main,int palette,int target,Collection<PaperCard> cards){
        return prepare(main,palette,target,cards,RoundBudget.single());
    }
    static Screen prepare(List<PaperCard> main,int palette,int target,Collection<PaperCard> cards,RoundBudget budget){
        return prepare(main,palette,target,cards,budget,main);
    }
    static Screen prepare(List<PaperCard> main,int palette,int target,Collection<PaperCard> cards,RoundBudget budget,List<PaperCard> owned){
        if(!budget.screenAllowed())return null;
        var snapshot=List.copyOf(main);var candidates=List.copyOf(cards);var collection=List.copyOf(owned);
        Future<Screen> job;
        try{job=WORKER.submit(()->{
            MyRandom.setRandom(new Random(PROBE_SEED));
            var screen=new Screen(snapshot,palette,target,collection);
            for(var p:candidates)screen.value(p);
            return screen;
        });}catch(RejectedExecutionException ex){budget.blockScreen();return null;}
        try{return job.get(4,TimeUnit.SECONDS);}
        catch(InterruptedException ex){job.cancel(true);WORKER.purge();budget.blockScreen();Thread.currentThread().interrupt();return null;}
        catch(ExecutionException|TimeoutException ex){job.cancel(true);WORKER.purge();budget.blockScreen();if(Boolean.getBoolean("lute.acquisition.trace"))System.out.println("PROBE DIAGNOSTIC screen unavailable "+ex);return null;}
    }
    private static double quality(List<PaperCard> spells,int target){
        return (spells.isEmpty()?0:LuteAiEvaluator.score(spells))-40*Math.max(0,target-spells.size());
    }
    record Projection(List<PaperCard> main,double quality,double score){}
    record Gain(boolean available,int selected,double utility,double nativeDelta,double nativeScoreDelta,double activeDelta,double activeScoreDelta){}
    static final class Probe {
        private final int size,palette,target;
        private final String set;
        private final Projection baseline;
        private final LuteDeckNeeds.Plan plan;
        private final RoundBudget budget;
        private final int allowance;
        private final double activeQuality,activeScore;
        private int calls;
        private final Map<List<PaperCard>,Projection> projections=new HashMap<>();
        private boolean failed;
        private final long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        private static void trace(String msg){if(Boolean.getBoolean("lute.acquisition.trace"))System.out.println("PROBE DIAGNOSTIC "+msg);}
        Probe(List<PaperCard> owned,String set,int size,int palette){
            this(owned,set,size,palette,RoundBudget.single(),MAX_BUILDS);
        }
        Probe(List<PaperCard> owned,String set,int size,int palette,RoundBudget budget,int allowance){
            this(owned,set,size,palette,budget,allowance,null);
        }
        Probe(List<PaperCard> owned,String set,int size,int palette,RoundBudget budget,int allowance,LuteDeckNeeds.Plan plan){
            this(owned,set,size,palette,budget,allowance,plan,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY);
        }
        Probe(List<PaperCard> owned,String set,int size,int palette,RoundBudget budget,int allowance,
              LuteDeckNeeds.Plan plan,double activeQuality,double activeScore){
            this.size=size;this.palette=palette;this.set=set;this.plan=plan;
            this.activeQuality=activeQuality;this.activeScore=activeScore;
            this.budget=budget;this.allowance=Math.max(0,Math.min(budget.perDecision,allowance));
            this.target=LuteDeckBuilder.nonlandTarget(size);
            // Forge's original Limited builder is 40-card only. Other sizes
            // retain the set-agnostic screen; no fake deck-size conversion.
            baseline=size==40&&this.allowance>=2&&budget.canStart()&&LuteForgeAdapter.probeAvailable()?build(owned):null;
        }
        int calls(){return calls;}
        boolean usable(){return baseline!=null&&!failed;}
        private Projection build(List<PaperCard> inventory){
            var input=inventory.stream().filter(p->LuteColorPlan.fits(LuteColorPlan.colors(p),palette))
                .sorted(Comparator.comparing(PaperCard::getName).thenComparing(PaperCard::getEdition)
                    .thenComparing(PaperCard::getCollectorNumber).thenComparingInt(PaperCard::getArtIndex)).toList();
            if(projections.containsKey(input)){trace("cache hit");return projections.get(input);}
            if(failed||calls>=allowance)return null;
            long timeLeft=deadline-System.nanoTime();
            if(timeLeft<=0){failed=true;trace("decision time budget reached");return null;}
            if(!budget.take())return null;
            calls++;
            long started=System.nanoTime();

            Future<Projection> future;
            try{future=WORKER.submit(()->{
                // MyRandom is thread-local on pinned NeoForge. Never reseed
                // the calling thread or the exchange/match random stream.
                MyRandom.setRandom(new Random(PROBE_SEED));
                var deck=LuteForgeAdapter.fixedPalette(input,set,palette);
                if(deck==null||deck.countAll()!=size){trace("Forge returned "+(deck==null?"null":deck.countAll())+" cards");return null;}
                var main=new ArrayList<PaperCard>();
                var copies=new ArrayList<>(input);
                for(var p:deck.toFlatList()){
                    if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette)){trace("color outside palette "+p.getName());return null;}
                    if(!LuteTradeCards.basic(p)){
                        int idx=copies.indexOf(p);
                        if(idx<0)for(int i=0;i<copies.size();i++)if(copies.get(i).getName().equalsIgnoreCase(p.getName())){idx=i;break;}
                        if(idx<0){trace("unowned "+p.getName());return null;}
                        p=copies.remove(idx);
                    }
                    main.add(p);
                }
                return new Projection(List.copyOf(main),plan==null?quality(LuteAiEvaluator.spells(main),target):LuteDeckNeeds.quality(main,plan),LuteAiEvaluator.deckScore(main));
            });}catch(RejectedExecutionException ex){failed=true;budget.blockNative();return null;}
            try{
                var result=future.get(Math.min(timeLeft,TimeUnit.SECONDS.toNanos(4)),TimeUnit.NANOSECONDS);
                trace("call "+calls+" "+(result==null?"invalid":"valid")+" in "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started)+"ms");
                projections.put(input,result);
                return result;
            }catch(InterruptedException ex){future.cancel(true);WORKER.purge();budget.blockNative();Thread.currentThread().interrupt();failed=true;trace("interrupted");return null;}
            catch(ExecutionException|TimeoutException ex){future.cancel(true);WORKER.purge();budget.blockNative();failed=true;trace(ex.toString());return null;}
        }
        Gain project(List<PaperCard> remaining,List<PaperCard> receipts){
            if(!usable())return new Gain(false,0,0,0,0,0,0);
            var hypothetical=new ArrayList<>(remaining);hypothetical.addAll(receipts);
            var after=build(hypothetical);
            if(after==null)return new Gain(false,0,0,0,0,0,0);
            // Receipt inclusion may not prove a better deck. Count only copies
            // newly made available, then measure the actual rebuilt quality.
            int selected=0;
            var count=new HashMap<String,Integer>();
            for(var p:receipts)count.merge(LuteAcquisitionRules.name(p),1,Integer::sum);
            for(var e:count.entrySet()){
                long used=after.main().stream().filter(p->LuteAcquisitionRules.name(p).equals(e.getKey())).count();
                long prior=remaining.stream().filter(p->LuteAcquisitionRules.name(p).equals(e.getKey())).count();
                selected+=(int)Math.min(e.getValue(),Math.max(0,used-prior));
            }
            // A spare identical copy might replace an unplayed copy. If that
            // name was already available, the new receipt is not credited.
            double nativeDelta=after.quality()-baseline.quality();
            double nativeScoreDelta=after.score()-baseline.score();
            double activeDelta=Double.isFinite(activeQuality)?after.quality()-activeQuality:nativeDelta;
            double activeScoreDelta=Double.isFinite(activeScore)?after.score()-activeScore:after.score()-baseline.score();
            // Compare like with like: the raw native builder before/after
            // uses the same seed/palette. Its level can differ from the
            // optimized L.U.T.E. active main even before an exchange.
            // Do not credit a native decline merely because the active-main
            // marginal screen is positive. Original active-main retention
            // after the actual draw is a separate guard.
            double utility=nativeScoreDelta< -1e-7?Math.min(nativeDelta,nativeScoreDelta):nativeDelta;
            if(selected==0)utility=Math.min(0,utility);
            trace("selected "+selected+" / "+receipts.size()+" score "+after.quality()+" vs "+baseline.quality()
                    +" nativeDelta="+nativeDelta+" nativeCoreDelta="+nativeScoreDelta+" activeDelta="+activeDelta+" coreDelta="+activeScoreDelta+" signed="+utility);
            return new Gain(true,selected,utility,nativeDelta,nativeScoreDelta,activeDelta,activeScoreDelta);
        }
    }
}
