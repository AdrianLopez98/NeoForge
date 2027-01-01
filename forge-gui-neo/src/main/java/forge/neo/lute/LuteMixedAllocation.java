package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import static forge.neo.lute.LutePools.*;

/** Exact printing capacity, joint seat/color flow, and conservative disjoint
 * recovery stock. Reprints whose rarity changes remain playable, but are not
 * used to guarantee a protected pack: one physical name must not promise two
 * different singleton rarities. All accepted deals satisfy the actual ledger. */
final class LuteMixedAllocation {
    private LuteMixedAllocation(){}
    static <T> Set<String> protectionNames(List<LuteExpansionInventory.Entry<T>> entries){
        var rarities=new HashMap<String,Set<Rarity>>();
        for(var e:entries)rarities.computeIfAbsent(e.card().name(),k->EnumSet.noneOf(Rarity.class)).add(e.card().rarity());
        var out=new HashSet<String>();rarities.forEach((n,r)->{if(r.size()==1)out.add(n);});return Set.copyOf(out);
    }
    static <T> List<List<Card<T>>> deal(Settings settings,int seats,List<LuteExpansionInventory.Entry<T>> entries,
            Random random,Map<Rarity,Integer> budget){
        if(seats<2||seats>32)throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantCount"));
        var floors=LuteColorAllocation.spellFloors(settings);
        var eligible=protectionNames(entries);
        String problem=NeoText.get("lute.mixedPoolCannotCoverOpeningAllocation");
        for(int attempt=0;attempt<12;attempt++){
            try{return attempt(settings,seats,entries,random,budget,eligible,floors);}
            catch(IllegalArgumentException ex){problem=ex.getMessage();}
        }
        throw new IllegalArgumentException(problem+NeoText.get("lute.addStockOrRelaxTheOpeningProtection"));
    }
    private static <T> List<List<Card<T>>> attempt(Settings settings,int seats,List<LuteExpansionInventory.Entry<T>> entries,
            Random rng,Map<Rarity,Integer> budget,Set<String> eligible,Map<Rarity,Integer> floors){
        var output=new ArrayList<List<Card<T>>>();var seen=new ArrayList<Set<String>>();var locked=new ArrayList<Set<String>>();
        for(int i=0;i<seats;i++){output.add(new ArrayList<>());seen.add(new HashSet<>());locked.add(new HashSet<>());}
        var stock=new EnumMap<Rarity,Map<String,List<Card<T>>>>(Rarity.class);
        for(var r:Rarity.values())stock.put(r,new LinkedHashMap<>());
        var outside=new EnumMap<Rarity,Integer>(Rarity.class);
        var allEligibleNames=new EnumMap<Rarity,Set<String>>(Rarity.class);
        for(var r:Rarity.values()){outside.put(r,0);allEligibleNames.put(r,new LinkedHashSet<>());}
        for(var e:entries){
            var c=e.card();int opening=settings.openingCopies(c.set(),e.copies());
            if(eligible.contains(c.name())){allEligibleNames.get(c.rarity()).add(c.name());outside.merge(c.rarity(),e.copies()-opening,Integer::sum);}
            if(opening==0)continue;
            var bucket=stock.get(c.rarity()).computeIfAbsent(c.name(),k->new ArrayList<>());
            for(int i=0;i<opening;i++)bucket.add(c);
        }
        // Unopened copies are already unavailable to the opening deal. Use
        // those first for protection without subtracting them twice. For
        // singleton protection an entire name (all printings) must be untouched.
        for(var rarity:Rarity.values()){
            var byName=stock.get(rarity);int hold=budget.getOrDefault(rarity,0);
            if(hold==0)continue;
            if(settings.rules().get(rarity).singleton()){
                var names=new ArrayList<>(allEligibleNames.get(rarity));
                Collections.shuffle(names,rng);
                if(names.size()<hold)throw new IllegalArgumentException(rarity+NeoText.get("lute.needs2")+hold+NeoText.get("lute.unusedSingleRarityNamesForProtection")+names.size()+NeoText.get("lute.available"));
                names.sort(Comparator.comparingInt(n->byName.getOrDefault(n,List.of()).size()));
                for(int i=0;i<hold;i++)byName.remove(names.get(i));
            }else{
                hold=Math.max(0,hold-outside.get(rarity));
                if(hold==0)continue;
                var names=new ArrayList<>(byName.keySet().stream().filter(eligible::contains).toList());
                Collections.shuffle(names,rng);
                for(String n:names){
                    var copies=byName.get(n);int take=Math.min(hold,copies.size());
                    copies.subList(0,take).clear();hold-=take;
                    if(copies.isEmpty())byName.remove(n);
                    if(hold==0)break;
                }
                if(hold>0)throw new IllegalArgumentException(rarity+NeoText.get("lute.lacks")+hold+NeoText.get("lute.sameRarityProtectionCopies"));
            }
        }
        var order=new ArrayList<>(List.of(Rarity.values()));Collections.shuffle(order,rng);
        order.sort(Comparator.comparing(r->!settings.rules().get(r).singleton()));
        for(var rarity:order){
            var rule=settings.rules().get(rarity);int qty=rule.quantity();if(qty==0)continue;
            int needed=qty*seats,landLimit=qty-floors.get(rarity);
            var names=new ArrayList<>(stock.get(rarity).values());Collections.shuffle(names,rng);
            if(names.stream().mapToInt(List::size).sum()<needed)
                throw new IllegalArgumentException(rarity+NeoText.get("lute.hasInsufficientOpeningCopiesAfterProtection"));
            var seatOrder=new ArrayList<Integer>();for(int i=0;i<seats;i++)seatOrder.add(i);Collections.shuffle(seatOrder,rng);
            int landBase=1+names.size(),seatBase=landBase+seats,sink=seatBase+seats;
            var flow=new LuteColorAllocation.Flow(sink+1);
            for(int seat:seatOrder){flow.add(landBase+seat,seatBase+seat,landLimit);flow.add(seatBase+seat,sink,qty);}
            var edges=new LuteColorAllocation.Edge[names.size()][seats];
            for(int g=0;g<names.size();g++){
                var copies=names.get(g);var card=copies.get(0);
                if(copies.stream().anyMatch(c->c.colors()!=card.colors()||c.land()!=card.land()))
                    throw new IllegalArgumentException(NeoText.get("lute.inconsistentRulesForSharedName")+card.name()+".");
                flow.add(0,g+1,copies.size());
                for(int seat:seatOrder)if(LuteColorPlan.fits(card.colors(),settings.colors().mask(seat))
                        &&!locked.get(seat).contains(card.name())&&(!rule.singleton()||!seen.get(seat).contains(card.name())))
                    edges[g][seat]=flow.add(g+1,(card.land()?landBase:seatBase)+seat,1);
            }
            int filled=flow.max(0,sink);
            // Prefer different names for each player. Only permit duplicates
            // when the joint one-copy allocation cannot fill their slots.
            if(filled<needed&&!rule.singleton()){
                for(int g=0;g<names.size();g++)for(int seat:seatOrder)
                    if(edges[g][seat]!=null)edges[g][seat].expand(Math.min(qty,names.get(g).size()));
                filled+=flow.max(0,sink);
            }
            if(filled<needed)throw new IllegalArgumentException(rarity+NeoText.get("lute.jointOpeningAllocationFillsOnly")+filled+NeoText.get("lute.of")+needed+NeoText.get("lute.slotsColorsNonlandsOrSingleton"));
            for(int g=0;g<names.size();g++){
                var copies=names.get(g);Collections.shuffle(copies,rng);int cursor=0;
                for(int seat:seatOrder){var edge=edges[g][seat];if(edge==null)continue;
                    for(int n=0;n<edge.flow();n++){
                        var card=copies.get(cursor++);output.get(seat).add(card);seen.get(seat).add(card.name());
                        if(rule.singleton())locked.get(seat).add(card.name());
                    }
                }
            }
        }
        return output.stream().map(List::copyOf).toList();
    }
}
