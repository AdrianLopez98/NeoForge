package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Conservative entire-tournament recovery capacity, not a second inventory.
 * Singleton rarities protect wholly unowned names (all physical copies), so
 * other acquisitions cannot strand a pack behind a personal name restriction. */
public final class LuteReinforcementReserve {
    private LuteReinforcementReserve(){}
    public static int packs(LuteTournament.Settings t,LuteRewardConfig r,LuteSeries.Mode mode){
        if(t==null||!r.reinforcement())return 0;
        int frequency=r.recovery().everyLosses();
        int eligible=LuteRewardPolicy.Recovery.eligibleLossLimit(t,mode.ongoing());
        int perSeat=Math.min(r.recovery().maxRecoveries(),Math.max(0,eligible)/frequency);
        int seats=r.aiReinforcement()?t.players():1;
        int upper=seats*perSeat;
        if(t.format()!=LuteTournament.Format.ELIMINATION&&r.aiReinforcement()){
            int rounds=t.rounds()-(mode.ongoing()||t.format()==LuteTournament.Format.BATTLE_ROYAL?0:1);
            upper=Math.min(upper,(t.players()/2)*rounds/frequency);
        }
        return upper;
    }
    public static int firstRoundPacks(LuteTournament.Settings t,LuteRewardConfig r,LuteSeries.Mode mode){
        return packs(t,r,mode)==0||r.recovery().everyLosses()!=1?0:r.aiReinforcement()?t.players()/2:1;
    }
    public static Map<Rarity,Integer> amounts(LuteTournament.Settings t,LuteRewardConfig r,LuteSeries.Mode mode){return amounts(r,packs(t,r,mode));}
    public static int packs(LuteTournament.Settings t,LuteRewardConfig r,LuteSeries series){
        int original=packs(t,r,series==null?LuteSeries.Mode.STANDALONE:series.mode());
        if(series==null||!r.careerRecoveryLimit())return original;
        long remaining=0;for(int i=0;i<series.prior().size();i++)if(i==0||r.aiReinforcement())remaining+=Math.max(0,r.recovery().maxRecoveries()-series.prior().get(i).recoveries());
        return (int)Math.min(original,remaining);
    }
    public static Map<Rarity,Integer> amounts(LuteRewardConfig r,int packs){
        var m=new EnumMap<Rarity,Integer>(Rarity.class);
        for(var rarity:Rarity.values())m.put(rarity,packs*r.reinforcementAmounts().get(rarity));
        if(r.boosterRecovery()){
            m.clear();m.putAll(zero());
            for(var entry:r.reinforcementPacks().entrySet())for(var rarity:Rarity.values())
                m.merge(rarity,packs*entry.getValue()*LuteSealedPool.packMaximum(entry.getKey()).get(rarity),Integer::sum);
        }
        return Map.copyOf(m);
    }
    public static Map<Rarity,Integer> zero(){return LuteRewardConfig.values(0,0,0,0);}
    public static int copies(Rarity r,Map<Rarity,LutePools.Rule> rules,int global,Map<Rarity,Integer> budget){
        return budget.getOrDefault(r,0)*(rules.get(r).singleton()?global:1);
    }
    public static String capacityProblem(Rarity r,LuteSharedStock.Capacity c,Map<Rarity,LutePools.Rule> rules,int global,Map<Rarity,Integer> budget){
        long hold=copies(r,rules,global,budget);
        long names=c.available()/global-(rules.get(r).singleton()?budget.getOrDefault(r,0):0);
        if(c.surplus()<hold)return r+NeoText.get("lute.needs2")+(c.requested()+hold)+NeoText.get("lute.copiesIncludingProtection")+(hold-c.surplus())+NeoText.get("lute.short");
        if(rules.get(r).singleton()&&names<rules.get(r).quantity())return r+NeoText.get("lute.hasTooFewDistinctOpeningNamesAfter");
        return null;
    }
    /** Each transaction/replay derives the protection budget from the same rules and grants.
     * Any unused budget remains protected for the entire event, including its results screen. */
    static final class Budget {
        private final LutePools.Settings settings;
        private final Map<Set<String>,EnumMap<Rarity,Integer>> groups=new LinkedHashMap<>();
        private final Map<Set<String>,EnumMap<Rarity,Integer>> perGrant=new LinkedHashMap<>();
        Budget(LutePools.Settings settings,Map<Rarity,Integer> initial){this(settings,initial,null,0);}
        Budget(LutePools.Settings settings,Map<Rarity,Integer> initial,LuteRewardConfig config,int grants){
            this.settings=settings;
            if(config!=null&&config.boosterRecovery()){
                for(var entry:new TreeMap<>(config.reinforcementPacks()).entrySet()){
                    var map=new EnumMap<Rarity,Integer>(Rarity.class);var one=new EnumMap<Rarity,Integer>(Rarity.class);
                    var max=LuteSealedPool.packMaximum(entry.getKey());
                    for(var r:Rarity.values()){one.put(r,max.get(r)*entry.getValue());map.put(r,one.get(r)*grants);}
                    var scope=Set.of(entry.getKey());groups.put(scope,map);perGrant.put(scope,one);
                }
            }else{
                var map=new EnumMap<Rarity,Integer>(Rarity.class);map.putAll(initial);
                groups.put(config==null?Set.of():config.reinforcementSets(),map);
            }
        }
        Set<Set<String>> scopes(){return groups.keySet();}
        int units(Set<String> scope,Rarity r){return groups.get(scope).getOrDefault(r,0);}
        int units(Rarity r){return scopes().stream().mapToInt(scope->units(scope,r)).sum();}
        boolean fresh(Rarity r){return settings.rules().get(r).singleton()&&units(r)>0;}
        boolean fresh(Set<String> scope,Rarity r){return settings.rules().get(r).singleton()&&units(scope,r)>0;}
        Map<Rarity,Integer> units(){var all=new EnumMap<Rarity,Integer>(Rarity.class);for(var r:Rarity.values())all.put(r,units(r));return Map.copyOf(all);}
        boolean includes(Set<String> scope,PaperCard card){return scope.isEmpty()||scope.contains(card.getEdition());}
        Set<String> scopeFor(PaperCard card){
            for(var scope:scopes())if(includes(scope,card))return scope;return null;
        }
        void spend(PaperCard card){
            var r=LuteTradeCards.rarity(card);var scope=scopeFor(card);
            if(scope==null||units(scope,r)<=0)throw new IllegalArgumentException(NeoText.get("lute.reinforcementExceededProtected")+r+NeoText.get("lute.budget"));
            groups.get(scope).put(r,units(scope,r)-1);
        }
        void finishGrant(List<PaperCard> cards){
            for(var scope:perGrant.keySet())for(var r:Rarity.values()){
                long drawn=cards.stream().filter(c->includes(scope,c)&&LuteTradeCards.rarity(c)==r).count();
                int unused=perGrant.get(scope).get(r)-(int)drawn;
                if(unused<0||unused>units(scope,r))throw new IllegalArgumentException(NeoText.get("lute.boosterExceededProtectedSlotBounds"));
                groups.get(scope).put(r,units(scope,r)-unused);
            }
        }
        void spendAll(List<PaperCard> cards){cards.forEach(this::spend);finishGrant(cards);}
        String shortage(LuteSharedSupply.Availability available){
            var notes=new ArrayList<String>();
            for(var scope:scopes())for(var r:Rarity.values()){
                int have=available.scopedProtection(this,scope,r,fresh(scope,r));
                if(have<units(scope,r))notes.add((scope.isEmpty()?"":String.join("/",scope)+" ")+r+" "+(units(scope,r)-have)+(fresh(scope,r)?NeoText.get("lute.unusedNames"):NeoText.get("lute.copies")));
            }
            return notes.isEmpty()?null:String.join(", ",notes)+NeoText.get("lute.shortForProtectedReinforcements");
        }
        void validate(LuteSharedSupply.Availability available){
            String problem=shortage(available);if(problem!=null)throw new IllegalArgumentException(problem);
        }
    }
}
