package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;
import java.util.function.ToDoubleFunction;

/** Probability over complete payouts, not just the best receipt. Small visible
 * two-card pools are enumerated against the actual stock and singleton rule.
 * Larger bundles use independent deterministic sandbox draws. Never consult
 * hidden stock, or advance the real exchange RNG. */
final class LuteTradePortfolio {
    private LuteTradePortfolio(){}
    static final int EXACT_PAIR_LIMIT=18, SAMPLES=24;
    record Outcome(List<PaperCard> cards,double weight,double score,int good,int playable) {}
    record Stratum(Outcome representative,double mass,double mean,boolean exact) {}
    record Forecast(List<Outcome> outcomes,double mean,double chance,double chanceTwo,double playableMean,boolean exact) {
        List<Stratum> strata(){
            if(outcomes.size()<=2&&exact)return outcomes.stream()
                    .map(o->new Stratum(o,o.weight(),o.score(),true)).toList();
            var useful=outcomes.stream().filter(o->o.score()>1e-6).sorted(Comparator.comparingDouble(Outcome::score)).toList();
            var miss=outcomes.stream().filter(o->o.score()<=1e-6).toList();
            var result=new ArrayList<Stratum>();
            if(!useful.isEmpty()){
                double mass=useful.stream().mapToDouble(Outcome::weight).sum(),cum=0;
                int cut=0;
                while(cut<useful.size()-1&&cum<mass*.5)cum+=useful.get(cut++).weight();
                if(useful.size()>=4&&cut>0&&cut<useful.size()){
                    // Highest-value region first, then ordinary useful region.
                    result.add(group(useful.subList(cut,useful.size())));
                    result.add(group(useful.subList(0,cut)));
                }else result.add(group(useful));
            }
            if(!miss.isEmpty())result.add(group(miss));
            return List.copyOf(result);
        }
        private static Stratum group(List<Outcome> group){
            double mass=group.stream().mapToDouble(Outcome::weight).sum();
            double mean=group.stream().mapToDouble(o->o.weight()*o.score()).sum()/mass;
            var p=group.stream().filter(o->!o.cards().isEmpty()).min(Comparator.comparingDouble(o->Math.abs(o.score()-mean))).orElse(group.get(0));
            return new Stratum(p,mass,mean,group.size()==1);
        }
    }
    record Entry(PaperCard card,double weight){}
    static List<Entry> distribution(List<LutePools.Card<PaperCard>> candidates){
        var groups=new LinkedHashMap<String,List<PaperCard>>();
        for(var c:candidates)groups.computeIfAbsent(c.name(),k->new ArrayList<>()).add(c.value());
        var list=new ArrayList<Entry>();
        for(var g:groups.values())for(var p:g)list.add(new Entry(p,1.0/groups.size()/g.size()));
        return list;
    }
    // Additional receipts have diminishing marginal value because both may
    // compete for the same slot; do not double-count the same named spell.
    static double score(List<PaperCard> cards,ToDoubleFunction<PaperCard> value){
        var scores=new HashMap<String,Double>();
        for(var p:cards)scores.merge(LuteAcquisitionRules.name(p),Math.max(0,value.applyAsDouble(p)),Math::max);
        var sorted=scores.values().stream().sorted(Comparator.reverseOrder()).toList();
        double weight=1,total=0;
        for(double v:sorted){total+=weight*v;weight*=.60;}
        return total;
    }
    private static Outcome outcome(List<PaperCard> cards,double w,ToDoubleFunction<PaperCard> value,int palette){
        return new Outcome(List.copyOf(cards),w,score(cards,value),
                (int)cards.stream().filter(p->value.applyAsDouble(p)>=3).count(),
                (int)cards.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count());
    }
    static Forecast summarize(List<Outcome> list,boolean exact){
        double mean=0,p=0,p2=0,playable=0,weight=0;
        for(var o:list){weight+=o.weight();mean+=o.weight()*o.score();if(o.good()>0)p+=o.weight();if(o.good()>1)p2+=o.weight();playable+=o.weight()*o.playable();}
        if(weight<=0)return new Forecast(List.of(),0,0,0,0,exact);
        return new Forecast(List.copyOf(list),mean/weight,p/weight,p2/weight,playable/weight,exact);
    }
    static Forecast forecast(LuteTradeConfig cfg,LutePools.Settings settings,String edition,
            List<List<PaperCard>> collections,LuteSharedSupply shared,LuteReinforcementReserve.Budget protection,
            List<PaperCard> remaining,List<PaperCard> offer,LuteTradeCards.Color color,LuteTradeCards.Direction dir,
            List<LutePools.Card<PaperCard>> candidates,boolean visible,ToDoubleFunction<PaperCard> value,int palette){
        var outcomes=new ArrayList<Outcome>();
        int payout=cfg.payout(dir);
        if(payout==1){
            for(var e:distribution(candidates))outcomes.add(outcome(List.of(e.card()),e.weight(),value,palette));
            return summarize(outcomes,true);
        }
        if(payout==2&&candidates.size()<=EXACT_PAIR_LIMIT){
            LuteSharedSupply.Availability stock=visible?shared.available(collections):null;
            if(stock!=null)offer.forEach(stock::release);
            for(var e:distribution(candidates)){
                var left=new ArrayList<>(remaining);left.add(e.card());
                if(stock!=null)stock.take(e.card());
                try{
                    var fit=LuteTradeCards.currentEligibility(cfg,settings,edition,left,offer,color);
                    var next=(stock==null?candidates:stock.ordinaryCandidates(dir.target(LuteTradeCards.rarity(offer.get(0))),protection))
                            .stream().filter(c->color.matches(c.value())&&fit.test(c.value())).toList();
                    var entries=distribution(next);
                    if(entries.isEmpty())outcomes.add(outcome(List.of(),e.weight(),value,palette));
                    else for(var f:entries)outcomes.add(outcome(List.of(e.card(),f.card()),e.weight()*f.weight(),value,palette));
                }finally{if(stock!=null)stock.release(e.card());}
            }
            return summarize(outcomes,true);
        }
        for(int i=0;i<SAMPLES;i++){
            try{
                LuteSharedSupply.Availability stock=visible?shared.available(collections):null;
                if(stock!=null)offer.forEach(stock::release);
                var receipt=LuteTradeCards.chooseBundle(cfg,settings,edition,remaining,offer,color,dir,candidates,
                        new Random(0x21d0a4c3L+i*0x9e3779b97f4a7c15L),stock,visible?protection:null);
                outcomes.add(outcome(receipt,1.0/SAMPLES,value,palette));
            }catch(IllegalArgumentException ex){outcomes.add(outcome(List.of(),1.0/SAMPLES,value,palette));}
        }
        return summarize(outcomes,false);
    }
}
