package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/**
 * Experimental pure finite-stock model. It does not alter the independent
 * sampler, the Forge engine or any existing save. A name has one fixed
 * rarity/representative printing in the stock. Selected-set order determines
 * the representative when reprints have different rarities; this prevents
 * e.g. one name being counted as both a common and a rare supply.
 */
public final class LuteSharedStock<T> {
    public record Capacity(long available,long requested,long surplus,boolean personalLimitFits) {
        public boolean fits(){return surplus>=0 && personalLimitFits;}
    }
    private final int limit;
    private final Map<String,LutePools.Card<T>> stock;
    private final Map<Rarity,List<LutePools.Card<T>>> buckets;

    public LuteSharedStock(List<String> sets,int limit,List<LutePools.Card<T>> catalog) {
        if(limit<1||limit>100)throw new IllegalArgumentException(NeoText.get("lute.maximumSharedCopiesMustBe1100"));
        if(sets.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.selectAtLeastOneExpansion"));
        this.limit=limit;
        var priority=new HashMap<String,Integer>();
        for(int i=0;i<sets.size();i++)priority.putIfAbsent(sets.get(i),i);
        var entries=new LinkedHashMap<String,LutePools.Card<T>>();
        catalog.stream().filter(c->!c.basicLand()&&priority.containsKey(c.set()))
                .sorted(Comparator.comparingInt((LutePools.Card<T> c)->priority.get(c.set()))
                        .thenComparing(LutePools.Card::name).thenComparing(c->c.rarity().ordinal()))
                .forEach(c->entries.putIfAbsent(c.name(),c));
        stock=Collections.unmodifiableMap(entries);
        var byRarity=new EnumMap<Rarity,List<LutePools.Card<T>>>(Rarity.class);
        for(var rarity:Rarity.values())byRarity.put(rarity,entries.values().stream().filter(c->c.rarity()==rarity).toList());
        buckets=Collections.unmodifiableMap(byRarity);
    }

    public int limit(){return limit;}
    public List<LutePools.Card<T>> representatives(){return List.copyOf(stock.values());}
    public Map<Rarity,Capacity> capacities(Map<Rarity,LutePools.Rule> rules,int participants){
        if(participants<2||participants>32)throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantCount"));
        var result=new EnumMap<Rarity,Capacity>(Rarity.class);
        for(var rarity:Rarity.values()){
            var rule=Objects.requireNonNull(rules.get(rarity));
            int names=buckets.get(rarity).size();
            long available=(long)names*limit,required=(long)rule.quantity()*participants;
            result.put(rarity,new Capacity(available,required,available-required,!rule.singleton()||rule.quantity()<=names));
        }
        return Collections.unmodifiableMap(result);
    }

    /** Draw equal rarity allocations without replacement across the whole
     * tournament. Cycling shuffled unique names ensures every participant's
     * contiguous slice is unique when their personal rule requires it. */
    public List<List<LutePools.Card<T>>> deal(Map<Rarity,LutePools.Rule> rules,int participants,Random random){
        return deal(rules,participants,random,LuteReinforcementReserve.zero());
    }
    public List<List<LutePools.Card<T>>> deal(Map<Rarity,LutePools.Rule> rules,int participants,Random random,Map<Rarity,Integer> budget){
        for(var entry:capacities(rules,participants).entrySet())if(!entry.getValue().fits())
            throw new IllegalArgumentException(NeoText.get("lute.insufficientShared")+entry.getKey()+NeoText.get("lute.stock")+entry.getValue());
        for(var entry:capacities(rules,participants).entrySet()){
            String problem=LuteReinforcementReserve.capacityProblem(entry.getKey(),entry.getValue(),rules,limit,budget);
            if(problem!=null)throw new IllegalArgumentException(problem);
        }
        var pools=new ArrayList<List<LutePools.Card<T>>>();
        for(int i=0;i<participants;i++)pools.add(new ArrayList<>());
        for(var rarity:Rarity.values()){
            var names=new ArrayList<>(buckets.get(rarity));
            var seats=new ArrayList<Integer>();
            for(int i=0;i<participants;i++)seats.add(i);
            Collections.shuffle(names,random);Collections.shuffle(seats,random);
            if(rules.get(rarity).singleton())names.subList(names.size()-budget.getOrDefault(rarity,0),names.size()).clear();
            int cursor=0;
            for(int seat:seats)for(int j=0;j<rules.get(rarity).quantity();j++)
                pools.get(seat).add(names.get(cursor++%names.size()));
        }
        return pools.stream().map(List::copyOf).toList();
    }

    /** Recompute, do not independently mutate a second reserve ledger.
     * This detects unknown cards and overdraw before selecting later rewards.
     * Basic lands remain free and never consume reserve. */
    public List<LutePools.Card<T>> remaining(List<? extends List<LutePools.Card<T>>> ownership){
        var used=new HashMap<String,Integer>();
        for(var owned:ownership)for(var c:owned){
            if(c.basicLand())continue;
            if(!stock.containsKey(c.name()))throw new IllegalArgumentException(NeoText.get("lute.cardNotInSharedStock")+c.name());
            if(used.merge(c.name(),1,Integer::sum)>limit)throw new IllegalArgumentException(NeoText.get("lute.globalCopyLimitExceeded")+c.name());
        }
        var result=new ArrayList<LutePools.Card<T>>();
        for(var card:stock.values())for(int i=used.getOrDefault(card.name(),0);i<limit;i++)result.add(card);
        return List.copyOf(result);
    }
}
