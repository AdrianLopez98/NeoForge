package forge.neo.lute;

import forge.neo.NeoText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Shared set selection rules for All, From/To and Pick Sets. */
public final class LuteSetChoices {
    private final List<String> editions;
    private final Map<String, Map<LutePools.Rarity, Integer>> withBasics;
    private final Map<String, Map<LutePools.Rarity, Integer>> withoutBasics;
    private final Map<String,List<LutePools.Card<String>>> sharedNames;
    private List<String> cachedSets=List.of();
    private int cachedLimit;
    private LuteSharedStock<String> cachedStock;
    private record ColorQuery(LutePools.Settings settings,int players,int copies,Map<LutePools.Rarity,Integer> budget){}
    private ColorQuery lastColorQuery;
    private String lastColorProblem;

    public LuteSetChoices(List<String> editions, List<? extends LutePools.Card<?>> catalog) {
        this.editions = List.copyOf(editions);
        withBasics = capacities(catalog, false);
        withoutBasics = capacities(catalog, true);
        var index=new HashMap<String,Map<String,LutePools.Card<String>>>();
        for(var card:catalog)if(!card.basicLand()){
            var c=new LutePools.Card<>(card.name(),card.set(),card.rarity(),false,card.name(),card.colors(),card.land());
            // Mirror the stock model's stable rarity ordering for a same-set duplicate name.
            index.computeIfAbsent(c.set(),k->new HashMap<>()).merge(c.name(),c,
                    (a,b)->a.rarity().ordinal()<=b.rarity().ordinal()?a:b);
        }
        var compact=new HashMap<String,List<LutePools.Card<String>>>();
        index.forEach((set,cards)->compact.put(set,List.copyOf(cards.values())));
        sharedNames=Map.copyOf(compact);
    }

    public List<String> sharedEligible(){return editions.stream().filter(sharedNames::containsKey).toList();}
    public Map<LutePools.Rarity,LuteSharedStock.Capacity> sharedCapacities(List<String> sets,int limit,
            Map<LutePools.Rarity,LutePools.Rule> rules,int players){
        if(cachedStock==null||!cachedSets.equals(sets)||cachedLimit!=limit){
            var entries=new ArrayList<LutePools.Card<String>>();
            for(var set:sets)entries.addAll(sharedNames.getOrDefault(set,List.of()));
            cachedStock=new LuteSharedStock<>(sets,limit,entries);cachedSets=List.copyOf(sets);cachedLimit=limit;
        }
        return cachedStock.capacities(rules,players);
    }

    /** Use the exact same allocator as the host, with a deterministic feasibility seed. */
    public String colorProblem(LutePools.Settings settings,int players,int global,Map<LutePools.Rarity,Integer> budget){
        if(!settings.colors().enabled())return null;
        var query=new ColorQuery(settings,players,global,Map.copyOf(budget));
        if(query.equals(lastColorQuery))return lastColorProblem;
        String problem=null;
        try{
            if(global==0){
                var entries=new ArrayList<LutePools.Card<String>>();
                for(var set:settings.sets())entries.addAll(sharedNames.getOrDefault(set,List.of()));
                LuteColorAllocation.validateIndependent(settings,players,entries);
            }else{
                sharedCapacities(settings.sets(),global,settings.rules(),players);
                LuteColorAllocation.shared(settings,players,cachedStock,new Random(123),budget);
            }
        }catch(IllegalArgumentException ex){problem=ex.getMessage();}
        lastColorQuery=query;lastColorProblem=problem;
        return problem;
    }

    public record MixedPreview(Map<LutePools.Rarity,LuteSharedStock.Capacity> capacities,
            int trimmed,Map<LutePools.Rarity,Integer> protectedCopies,String problem,Map<LutePools.Rarity,Long> openingCopies){}
    private ColorQuery lastMixedQuery;
    private MixedPreview lastMixedPreview;
    /** Same allocator as the host, cached by every setup input affecting it. */
    public MixedPreview mixedPreview(LutePools.Settings settings,int players,int cap,Map<LutePools.Rarity,Integer> budget){
        var query=new ColorQuery(settings,players,cap,Map.copyOf(budget));
        if(query.equals(lastMixedQuery))return lastMixedPreview;
        var cards=new ArrayList<LutePools.Card<String>>();
        for(String set:settings.sets())cards.addAll(sharedNames.getOrDefault(set,List.of()));
        var inventory=new LuteExpansionInventory<>(settings.sets(),settings.expansionQuantities(),cap,cards,settings.completeExpansions());
        var caps=new EnumMap<LutePools.Rarity,LuteSharedStock.Capacity>(LutePools.Rarity.class);
        var counts=inventory.counts();
        var opening=new EnumMap<LutePools.Rarity,Long>(LutePools.Rarity.class);
        for(var rarity:LutePools.Rarity.values()){
            var rule=settings.rules().get(rarity);long available=counts.get(rarity),requested=(long)rule.quantity()*players;
            long names=inventory.entries().stream().filter(e->e.card().rarity()==rarity&&settings.openingAllows(e.card().set())).map(e->e.card().name()).distinct().count();
            opening.put(rarity,inventory.entries().stream().filter(e->e.card().rarity()==rarity&&settings.openingAllows(e.card().set())).mapToLong(e->settings.openingCopies(e.card().set(),e.copies())).sum());
            caps.put(rarity,new LuteSharedStock.Capacity(available,requested,available-requested,!rule.singleton()||names>=rule.quantity()));
        }
        String problem=null;var held=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
        for(var r:LutePools.Rarity.values())if(!caps.get(r).fits()||opening.get(r)<caps.get(r).requested()){problem=r+NeoText.get("lute.startingExpansionsHaveInsufficientStockIncludeMore");break;}
        if(problem==null)try{
            var pools=LuteMixedAllocation.deal(settings,players,inventory.entries(),new Random(123),budget);
            var eligible=LuteMixedAllocation.protectionNames(inventory.entries());
            var usedNames=new HashSet<String>();pools.forEach(pool->pool.forEach(c->usedNames.add(c.name())));
            var remaining=inventory.remaining(pools);
            for(var r:LutePools.Rarity.values()){
                int units=budget.getOrDefault(r,0);
                if(settings.rules().get(r).singleton()){
                    var sizes=new HashMap<String,Integer>();
                    for(var e:remaining)if(e.card().rarity()==r&&eligible.contains(e.card().name())&&!usedNames.contains(e.card().name()))
                        sizes.merge(e.card().name(),e.copies(),Integer::sum);
                    held.put(r,sizes.values().stream().sorted().limit(units).mapToInt(Integer::intValue).sum());
                }else held.put(r,units);
            }
        }catch(IllegalArgumentException ex){problem=ex.getMessage();}
        lastMixedQuery=query;lastMixedPreview=new MixedPreview(Map.copyOf(caps),inventory.trimmedReprints(),Map.copyOf(held),problem,Map.copyOf(opening));
        return lastMixedPreview;
    }

    private record ScopedQuery(LutePools.Settings settings,int players,int cap,LuteRewardConfig config,int grants){}
    private ScopedQuery scopedQuery;private String scopedProblem;
    public String scopedProtectionProblem(LutePools.Settings settings,int players,int cap,LuteRewardConfig config,int grants){
        if(config.reinforcementSets().isEmpty()&&!config.boosterRecovery())return null;
        var query=new ScopedQuery(settings,players,cap,config,grants);
        if(query.equals(scopedQuery))return scopedProblem;
        var cards=new ArrayList<LutePools.Card<String>>();for(String set:settings.sets())cards.addAll(sharedNames.getOrDefault(set,List.of()));
        var inventory=new LuteExpansionInventory<>(settings.sets(),settings.expansionQuantities(),cap,cards,settings.completeExpansions());
        var groups=new java.util.LinkedHashMap<Set<String>,Map<LutePools.Rarity,Integer>>();
        if(config.boosterRecovery())for(var entry:new java.util.TreeMap<>(config.reinforcementPacks()).entrySet()){
            var maximum=LuteSealedPool.packMaximum(entry.getKey());var map=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
            for(var r:LutePools.Rarity.values())map.put(r,maximum.get(r)*grants*entry.getValue());groups.put(Set.of(entry.getKey()),map);
        }else groups.put(config.reinforcementSets(),LuteReinforcementReserve.amounts(config,grants));
        var eligible=LuteMixedAllocation.protectionNames(inventory.entries());
        var assigned=new HashMap<String,Set<String>>();
        for(var scope:groups.keySet())for(var e:inventory.entries())if(scope.contains(e.card().set())&&eligible.contains(e.card().name()))assigned.putIfAbsent(e.card().name(),scope);
        String problem=null;
        for(int attempt=0;attempt<4;attempt++){
            try{
                var pools=LuteMixedAllocation.deal(settings,players,inventory.entries(),new Random(123+attempt),LuteReinforcementReserve.amounts(config,grants));
                var used=new HashSet<String>();pools.forEach(pool->pool.forEach(c->used.add(c.name())));
                var remaining=inventory.remaining(pools);
                var shortfalls=new ArrayList<String>();
                for(var scope:groups.keySet())for(var r:LutePools.Rarity.values()){
                    int needed=groups.get(scope).get(r);if(needed==0)continue;
                    var candidates=remaining.stream().filter(e->e.card().rarity()==r&&scope.contains(e.card().set())&&eligible.contains(e.card().name())).toList();
                    long have=settings.rules().get(r).singleton()?candidates.stream().filter(e->!used.contains(e.card().name())&&scope.equals(assigned.get(e.card().name()))).map(e->e.card().name()).distinct().count():candidates.stream().mapToLong(e->e.copies()).sum();
                    if(have<needed)shortfalls.add(String.join("/",scope)+" "+r+" "+(needed-have)+NeoText.get("lute.short2"));
                }
                problem=shortfalls.isEmpty()?null:String.join(", ",shortfalls)+NeoText.get("lute.forProtectedReinforcements");
                if(problem==null)break;
            }catch(IllegalArgumentException ex){problem=ex.getMessage();}
        }
        scopedQuery=query;scopedProblem=problem;return problem;
    }

    private static Map<String, Map<LutePools.Rarity, Integer>> capacities(
            List<? extends LutePools.Card<?>> catalog, boolean excludeBasics) {
        Map<String, Map<LutePools.Rarity, Set<String>>> names = new HashMap<>();
        for (var card : catalog) {
            if (excludeBasics && card.basicLand()) continue;
            names.computeIfAbsent(card.set(), k -> new EnumMap<>(LutePools.Rarity.class))
                    .computeIfAbsent(card.rarity(), k -> new HashSet<>()).add(card.name());
        }
        Map<String, Map<LutePools.Rarity, Integer>> result = new HashMap<>();
        names.forEach((set, rarityNames) -> {
            Map<LutePools.Rarity, Integer> counts = new EnumMap<>(LutePools.Rarity.class);
            rarityNames.forEach((rarity, list) -> counts.put(rarity, list.size()));
            result.put(set, Map.copyOf(counts));
        });
        return Map.copyOf(result);
    }

    public String problem(String set, Map<LutePools.Rarity, LutePools.Rule> rules, boolean excludeBasics) {
        var available = (excludeBasics ? withoutBasics : withBasics).getOrDefault(set, Map.of());
        for (var rarity : LutePools.Rarity.values()) {
            var rule = rules.get(rarity);
            if (rule == null) return NeoText.get("lute.missing") + rarity + NeoText.get("lute.rule");
            if (rule.quantity() == 0) continue;
            int n = available.getOrDefault(rarity, 0);
            if (n == 0 || (rule.singleton() && n < rule.quantity())) {
                return set + ": " + n + NeoText.get("lute.eligible") + rarity.name().toLowerCase(java.util.Locale.ROOT)
                        + NeoText.get("lute.cardNames") + rule.quantity() + NeoText.get("lute.requested")
                        + (rule.singleton() ? NeoText.get("lute.singleton") : "");
            }
        }
        return null;
    }

    public List<String> eligible(Map<LutePools.Rarity, LutePools.Rule> rules, boolean excludeBasics) {
        return editions.stream().filter(set -> problem(set, rules, excludeBasics) == null).toList();
    }

    /** Inclusive range in catalog release order; either endpoint can come first. */
    public List<String> range(String from, String to, List<String> eligible) {
        int a = editions.indexOf(from), b = editions.indexOf(to);
        if (a < 0 || b < 0) return List.of();
        Set<String> valid = Set.copyOf(eligible);
        return editions.subList(Math.min(a, b), Math.max(a, b) + 1)
                .stream().filter(valid::contains).toList();
    }

    public List<String> random(List<String> eligible, int amount, Random rng) {
        if (amount < 1 || amount > eligible.size()) {
            throw new IllegalArgumentException(NeoText.get("lute.choose1To") + eligible.size() + NeoText.get("lute.eligibleSets"));
        }
        var result = new ArrayList<>(eligible);
        Collections.shuffle(result, rng);
        return List.copyOf(result.subList(0, amount));
    }
}
