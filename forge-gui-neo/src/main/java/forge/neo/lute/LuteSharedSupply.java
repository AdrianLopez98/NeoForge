package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Immutable canonical supply. Mutable counts exist only inside a staged
 * transaction/replay, never as a second saved inventory. */
public final class LuteSharedSupply {
    public static final int MAX_COPIES=8, MAX_NAMES=100000;
    private final LuteSharedStock<PaperCard> legacy;
    private final int limit;
    private final boolean completeExpansions;
    private final List<LuteExpansionInventory.Entry<PaperCard>> entries;
    private final Map<PaperCard,LuteExpansionInventory.Entry<PaperCard>> exact;
    private final Set<String> protectionNames;
    private final Map<String,Integer> nameCounts;
    public static LuteSharedSupply create(LutePools.Settings settings,int limit,List<LutePools.Card<PaperCard>> catalog){
        if(settings.mixedExpansions()){
            var inventory=new LuteExpansionInventory<>(settings.sets(),settings.expansionQuantities(),limit,catalog,settings.completeExpansions());
            return new LuteSharedSupply(settings,limit,inventory.entries().stream().flatMap(e->Collections.nCopies(e.copies(),e.card().value()).stream()).toList());
        }
        return new LuteSharedSupply(settings,limit,new LuteSharedStock<>(settings.sets(),limit,catalog).representatives().stream().map(LutePools.Card::value).toList());
    }
    /** Legacy saves carry one representative per name; V20 carries every
     * physical copy, with immutable exact printing capacities. */
    public LuteSharedSupply(LutePools.Settings settings,int limit,List<PaperCard> representatives){
        boolean mixed=settings.mixedExpansions();
        if(limit<1||limit>MAX_COPIES||representatives.isEmpty()||representatives.size()>(mixed?MAX_NAMES*MAX_COPIES:MAX_NAMES))
            throw new IllegalArgumentException(NeoText.get("lute.invalidSharedStockSizeOrCopyLimit"));
        if(settings.completeExpansions()&&limit!=settings.expansionQuantities().values().stream().mapToInt(Integer::intValue).max().orElse(0))
            throw new IllegalArgumentException(NeoText.get("lute.invalidCompleteExpansionQuantityMetadata"));
        if(mixed&&!settings.completeExpansions()&&settings.expansionQuantities().values().stream().anyMatch(n->n>limit))
            throw new IllegalArgumentException(NeoText.get("lute.legacyGlobalNameCapBelowExpansionQuantity"));
        this.limit=limit;completeExpansions=settings.completeExpansions();
        var selectedSets=new HashSet<>(settings.sets());
        var counts=new LinkedHashMap<PaperCard,Integer>();
        var setNames=new HashMap<String,Map<String,PaperCard>>();
        var normalized=new HashMap<String,Integer>();
        var indexed=new ArrayList<LuteExpansionInventory.Entry<PaperCard>>();
        for(var p:representatives){
            String name=LuteAcquisitionRules.name(p);var rarity=LuteTradeCards.rarity(p);
            if(!selectedSets.contains(p.getEdition())||LuteTradeCards.basic(p)||rarity==null||!LuteForgeCatalog.canPlay(p))
                throw new IllegalArgumentException(NeoText.get("lute.invalidSharedPrinting")+p.getName());
            var previous=setNames.computeIfAbsent(p.getEdition(),k->new HashMap<>()).putIfAbsent(name,p);
            if(previous!=null&&!previous.equals(p))throw new IllegalArgumentException(NeoText.get("lute.duplicateEditionNamePrinting")+name);
            if(mixed){
                if(counts.merge(p,1,Integer::sum)>settings.expansionQuantities().get(p.getEdition())
                        ||(!completeExpansions&&normalized.getOrDefault(name,0)>=limit))
                    throw new IllegalArgumentException(NeoText.get("lute.mixedExpansionStockExceedsRequestedCopies")+name);
                normalized.merge(name,1,Integer::sum);
            }else{
                if(normalized.putIfAbsent(name,limit)!=null)throw new IllegalArgumentException(NeoText.get("lute.duplicateSharedName")+name);
                counts.put(p,limit);
            }
        }
        for(var pair:counts.entrySet()){
            var p=pair.getKey();
            indexed.add(new LuteExpansionInventory.Entry<>(new LutePools.Card<>(LuteAcquisitionRules.name(p),p.getEdition(),LuteTradeCards.rarity(p),false,p,LuteColorPlan.colors(p),p.getRules().getType().isLand()),pair.getValue()));
        }
        if(mixed){
            // The frozen inventory uses selected-edition priority and can
            // omit a reprint whose cap is already exhausted.
            var allocated=new HashMap<String,Integer>();
            var order=new HashMap<String,Integer>();for(int i=0;i<settings.sets().size();i++)order.put(settings.sets().get(i),i);
            indexed.sort(Comparator.comparingInt((LuteExpansionInventory.Entry<PaperCard> e)->order.get(e.card().set())).thenComparing(e->e.card().name()));
            for(var e:indexed){
                var c=e.card();int expected=completeExpansions?settings.expansionQuantities().get(c.set()):Math.min(settings.expansionQuantities().get(c.set()),limit-allocated.getOrDefault(c.name(),0));
                if(e.copies()!=expected)throw new IllegalArgumentException(NeoText.get("lute.invalidFrozenExpansionQuantityFor")+c.name());
                allocated.merge(c.name(),e.copies(),Integer::sum);
            }
            legacy=null;
        }else{
            legacy=new LuteSharedStock<>(settings.sets(),limit,indexed.stream().map(LuteExpansionInventory.Entry::card).toList());
            var lookup=new HashMap<PaperCard,LuteExpansionInventory.Entry<PaperCard>>();indexed.forEach(e->lookup.put(e.card().value(),e));
            indexed=new ArrayList<>(legacy.representatives().stream().map(c->lookup.get(c.value())).toList());
        }
        entries=List.copyOf(indexed);var lookup=new LinkedHashMap<PaperCard,LuteExpansionInventory.Entry<PaperCard>>();
        entries.forEach(e->lookup.put(e.card().value(),e));exact=Collections.unmodifiableMap(lookup);
        nameCounts=Map.copyOf(normalized);protectionNames=LuteMixedAllocation.protectionNames(entries);
    }
    public int limit(){return limit;}
    public boolean mixed(){return legacy==null;}
    public boolean completeExpansions(){return completeExpansions;}
    public List<PaperCard> representatives(){return entries.stream().map(e->e.card().value()).toList();}
    public List<PaperCard> savedStock(){return mixed()?entries.stream().flatMap(e->Collections.nCopies(e.copies(),e.card().value()).stream()).toList():representatives();}
    List<List<LutePools.Card<PaperCard>>> deal(LutePools.Settings settings,int players,Random rng){
        return deal(settings,players,rng,LuteReinforcementReserve.zero());
    }
    List<List<LutePools.Card<PaperCard>>> deal(LutePools.Settings settings,int players,Random rng,Map<Rarity,Integer> budget){
        if(mixed()){
            try{return LuteMixedAllocation.deal(settings,players,entries,rng,budget);}
            catch(IllegalArgumentException ex){return LuteMixedAllocation.deal(settings,players,entries,new Random(123),budget);}
        }
        return settings.colors().enabled()?LuteColorAllocation.shared(settings,players,legacy,rng,budget):legacy.deal(settings.rules(),players,rng,budget);
    }
    public Availability available(List<? extends List<PaperCard>> owned){
        var a=new Availability();
        for(var cards:owned)for(var p:cards)a.take(p);
        return a;
    }
    public final class Availability {
        private final Map<PaperCard,Integer> used=new HashMap<>();
        private final Map<String,Integer> usedNames=new HashMap<>();
        private final EnumMap<Rarity,Integer> free=new EnumMap<>(Rarity.class),fresh=new EnumMap<>(Rarity.class),protectable=new EnumMap<>(Rarity.class);
        private Availability(){
            for(var r:Rarity.values()){free.put(r,0);fresh.put(r,0);protectable.put(r,0);}
            var counted=new HashSet<String>();
            for(var e:entries){var c=e.card();free.merge(c.rarity(),e.copies(),Integer::sum);
                if(protectionNames.contains(c.name())){
                    protectable.merge(c.rarity(),e.copies(),Integer::sum);
                    if(counted.add(c.name()))fresh.merge(c.rarity(),1,Integer::sum);
                }
            }
        }
        int count(Rarity r){return free.get(r);}
        int protectionCount(Rarity r){return protectable.get(r);}
        int fresh(Rarity r){return fresh.get(r);}
        boolean untouched(PaperCard p){var c=entry(p).card();return protectionNames.contains(c.name())&&usedNames.getOrDefault(c.name(),0)==0;}
        private LuteReinforcementReserve.Budget cachedBudget;
        private final Map<String,Set<String>> reservedNames=new HashMap<>();
        private final Map<Set<String>,Map<Rarity,Integer>> scopedFresh=new HashMap<>(),scopedCopies=new HashMap<>();
        private void ensureScopes(LuteReinforcementReserve.Budget budget){
            if(cachedBudget==budget)return;
            cachedBudget=budget;reservedNames.clear();scopedFresh.clear();scopedCopies.clear();
            // Assign each singleton name to at most one source group; otherwise
            // overlapping reprints could promise the same name to two boosters.
            for(var scope:budget.scopes())for(var e:entries){
                var c=e.card();
                if(protectionNames.contains(c.name())&&budget.includes(scope,c.value()))reservedNames.putIfAbsent(c.name(),scope);
            }
        }
        int scopedProtection(LuteReinforcementReserve.Budget budget,Set<String> scope,Rarity r,boolean freshNames){
            if(scope.isEmpty())return freshNames?fresh(r):protectionCount(r);
            ensureScopes(budget);
            var cache=freshNames?scopedFresh:scopedCopies;
            var counts=cache.computeIfAbsent(scope,key->{
                var out=new EnumMap<Rarity,Integer>(Rarity.class);for(var rarity:Rarity.values())out.put(rarity,0);
                var seen=new HashSet<String>();
                for(var e:entries){
                    var c=e.card();if(!budget.includes(scope,c.value())||!protectionNames.contains(c.name()))continue;
                    if(freshNames){
                        if(scope.equals(reservedNames.get(c.name()))&&untouched(c.value())&&seen.add(c.name()))out.merge(c.rarity(),1,Integer::sum);
                    }else out.merge(c.rarity(),remaining(c.value()),Integer::sum);
                }
                return out;
            });
            return counts.get(r);
        }
        boolean ordinaryAllowed(PaperCard p,LuteReinforcementReserve.Budget protection){
            if(protection==null)return true;
            var c=entry(p).card();var r=c.rarity();
            if(!protectionNames.contains(c.name()))return true;
            ensureScopes(protection);
            for(var scope:protection.scopes()){
                if(protection.units(scope,r)<=0)continue;
                boolean freshNames=protection.fresh(scope,r);
                boolean affects=freshNames?scope.equals(reservedNames.get(c.name()))&&untouched(p):protection.includes(scope,p);
                if(affects&&scopedProtection(protection,scope,r,freshNames)<=protection.units(scope,r))return false;
            }
            return true;
        }
        boolean reinforcementAllowed(PaperCard p,LuteReinforcementReserve.Budget protection){
            if(protection==null)return true;
            var c=entry(p).card();var r=c.rarity();var scope=protection.scopeFor(p);
            if(scope==null||!protectionNames.contains(c.name())||protection.units(scope,r)<=0)return false;
            ensureScopes(protection);
            return !protection.fresh(scope,r)||scope.equals(reservedNames.get(c.name()))&&untouched(p);
        }
        List<LutePools.Card<PaperCard>> ordinaryCandidates(Rarity r,LuteReinforcementReserve.Budget protection){
            return candidates(r).stream().filter(c->ordinaryAllowed(c.value(),protection)).toList();
        }
        private LuteExpansionInventory.Entry<PaperCard> entry(PaperCard p){
            var e=exact.get(p);if(e==null)throw new IllegalArgumentException(NeoText.get("lute.cardIsNotAnExactSharedStock")+p.getName());return e;
        }
        void take(PaperCard p){
            scopedFresh.clear();scopedCopies.clear();
            var e=entry(p);var c=e.card();
            if(used.getOrDefault(p,0)>=e.copies())throw new IllegalArgumentException(NeoText.get("lute.sharedStockExhausted")+p.getName()+" ("+p.getEdition()+")");
            if(protectionNames.contains(c.name())){
                if(usedNames.getOrDefault(c.name(),0)==0)fresh.merge(c.rarity(),-1,Integer::sum);
                protectable.merge(c.rarity(),-1,Integer::sum);
            }
            used.merge(p,1,Integer::sum);usedNames.merge(c.name(),1,Integer::sum);free.merge(c.rarity(),-1,Integer::sum);
        }
        void release(PaperCard p){
            scopedFresh.clear();scopedCopies.clear();
            var c=entry(p).card();int n=used.getOrDefault(p,0);
            if(n==0)throw new IllegalArgumentException(NeoText.get("lute.cannotReturnUnownedStock"));
            if(n==1)used.remove(p);else used.put(p,n-1);
            int total=usedNames.get(c.name());
            if(total==1)usedNames.remove(c.name());else usedNames.put(c.name(),total-1);
            if(protectionNames.contains(c.name())){
                if(total==1)fresh.merge(c.rarity(),1,Integer::sum);
                protectable.merge(c.rarity(),1,Integer::sum);
            }
            free.merge(c.rarity(),1,Integer::sum);
        }
        public Map<Rarity,Integer> counts(){return Map.copyOf(free);}
        int remaining(PaperCard p){return entry(p).copies()-used.getOrDefault(p,0);}
        Map<Rarity,Integer> protectedCopies(LuteReinforcementReserve.Budget budget){
            var result=new EnumMap<Rarity,Integer>(Rarity.class);ensureScopes(budget);
            for(var r:Rarity.values()){
                int held=0;
                for(var scope:budget.scopes()){
                    if(!budget.fresh(scope,r)){held+=budget.units(scope,r);continue;}
                    var sizes=new HashMap<String,Integer>();
                    for(var e:entries){var c=e.card();if(c.rarity()==r&&untouched(c.value())&&scope.equals(reservedNames.get(c.name())))sizes.put(c.name(),nameCounts.get(c.name()));}
                    held+=sizes.values().stream().sorted().limit(budget.units(scope,r)).mapToInt(Integer::intValue).sum();
                }
                result.put(r,held);
            }
            return Map.copyOf(result);
        }
        List<LutePools.Card<PaperCard>> candidates(Rarity r){
            return entries.stream().filter(e->e.card().rarity()==r&&used.getOrDefault(e.card().value(),0)<e.copies()).map(LuteExpansionInventory.Entry::card).toList();
        }
        private List<PaperCard> draw(Rarity r,int qty,LuteAcquisitionRules.OwnedNames own,Random random,LuteReinforcementReserve.Budget protection,boolean reinforcement){
            return draw(r,qty,own,random,protection,reinforcement,LuteColorPlan.UNRESTRICTED);
        }
        private List<PaperCard> draw(Rarity r,int qty,LuteAcquisitionRules.OwnedNames own,Random random,LuteReinforcementReserve.Budget protection,boolean reinforcement,int preferredMask){
            return draw(r,qty,own,random,protection,reinforcement,preferredMask,Set.of());
        }
        private List<PaperCard> draw(Rarity r,int qty,LuteAcquisitionRules.OwnedNames own,Random random,LuteReinforcementReserve.Budget protection,boolean reinforcement,int preferredMask,Set<String> sources){
            var list=new ArrayList<>(candidates(r));list.removeIf(c->!own.canReceive(c.value())||!sources.isEmpty()&&!sources.contains(c.set()));
            var result=new ArrayList<PaperCard>();
            while(result.size()<qty&&!list.isEmpty()){
                // Select only from eligible preferred cards. If they are exhausted,
                // preserve the same-rarity pack quantity using unrestricted eligible stock.
                var preferred=preferredMask==LuteColorPlan.UNRESTRICTED?List.<LutePools.Card<PaperCard>>of():list.stream()
                        .filter(c->LuteColorPlan.playableSpell(c.value(),preferredMask))
                        .filter(c->protection==null||(reinforcement?reinforcementAllowed(c.value(),protection):ordinaryAllowed(c.value(),protection))).toList();
                var choices=preferred.isEmpty()?list:preferred;
                var c=choices.get(random.nextInt(choices.size()));var card=c.value();
                int i=list.indexOf(c);
                if(protection!=null&&!(reinforcement?reinforcementAllowed(card,protection):ordinaryAllowed(card,protection))){
                    list.remove(i);continue;
                }
                take(card);if(protection!=null&&reinforcement)protection.spend(card);
                own.add(card);result.add(card);
                if(used.get(card)>=entry(card).copies()||!own.canReceive(card))list.remove(i);
                // Other printings of the same name may have become illegal
                // under the receiving player's rarity singleton restriction.
                if(mixed())list.removeIf(other->!own.canReceive(other.value()));
            }
            return List.copyOf(result);
        }
        Reward reinforcement(LuteRewardConfig cfg,LutePools.Settings start,List<PaperCard> owned,Random rng){
            return reinforcement(cfg,start,owned,rng,null);
        }
        Reward reinforcement(LuteRewardConfig cfg,LutePools.Settings start,List<PaperCard> owned,Random rng,LuteReinforcementReserve.Budget protection){
            return reinforcement(cfg,start,owned,rng,protection,LuteColorPlan.UNRESTRICTED);
        }
        Reward reinforcement(LuteRewardConfig cfg,LutePools.Settings start,List<PaperCard> owned,Random rng,LuteReinforcementReserve.Budget protection,int preferredMask){
            var own=new LuteAcquisitionRules.OwnedNames(start,owned);
            var cards=new ArrayList<PaperCard>();var shortfalls=new ArrayList<String>();
            if(cfg.boosterRecovery()){
                for(var entry:new TreeMap<>(cfg.reinforcementPacks()).entrySet())for(int pack=0;pack<entry.getValue();pack++){
                    var rolled=LuteSealedPool.recoveryPack(entry.getKey());
                    for(var r:Rarity.values()){
                        int qty=(int)rolled.stream().filter(c->LuteTradeCards.rarity(c)==r).count();
                        var drawn=draw(r,qty,own,rng,protection,true,LuteColorPlan.UNRESTRICTED,Set.of(entry.getKey()));cards.addAll(drawn);
                        if(drawn.size()<qty)shortfalls.add(entry.getKey()+" "+r+" "+drawn.size()+"/"+qty);
                    }
                }
            }else for(var r:Rarity.values()){
                int qty=cfg.reinforcementAmounts().get(r);var drawn=draw(r,qty,own,rng,protection,true,preferredMask,cfg.reinforcementSets());cards.addAll(drawn);
                if(drawn.size()<qty)shortfalls.add(r.name().toLowerCase(Locale.ROOT)+" "+drawn.size()+"/"+qty);
            }
            if(protection!=null&&!shortfalls.isEmpty())throw new IllegalStateException(NeoText.get("lute.protectedReinforcementInvariantFailed")+String.join(", ",shortfalls));
            if(protection!=null&&!cards.isEmpty())protection.finishGrant(cards);
            return new Reward(cards,shortfalls.isEmpty()?"":NeoText.get("lute.reinforcementsLimitedByRemainingEligibleStock")+String.join(", ",shortfalls)+".");
        }
        Reward loot(LuteRewardConfig cfg,LutePools.Settings start,List<PaperCard> owned,Random rng){
            return loot(cfg,start,owned,rng,null);
        }
        Reward loot(LuteRewardConfig cfg,LutePools.Settings start,List<PaperCard> owned,Random rng,LuteReinforcementReserve.Budget protection){
            int roll=rng.nextInt(100);Rarity chosen=null;
            for(var r:Rarity.values()){roll-=cfg.lootChance().get(r);if(roll<0){chosen=r;break;}}
            if(chosen==null)return new Reward(List.of(),NeoText.get("lute.victoryLootNoRarityRolled"));
            var own=new LuteAcquisitionRules.OwnedNames(start,owned);
            for(var r:Rarity.values()){
                if(r.ordinal()<chosen.ordinal())continue;
                int qty=cfg.lootAmounts().get(r);
                if(qty==0)return new Reward(List.of(),NeoText.get("lute.victoryLoot")+r.name().toLowerCase(Locale.ROOT)+NeoText.get("lute.quantityIsZero"));
                var cards=draw(r,qty,own,rng,protection,false);
                if(!cards.isEmpty()){
                    String note=r==chosen?"":NeoText.get("lute.victoryLootNoEligible")+chosen.name().toLowerCase(Locale.ROOT)+NeoText.get("lute.remainedDrew")+r.name().toLowerCase(Locale.ROOT)+NeoText.get("lute.instead");
                    if(cards.size()<qty)note+= NeoText.get("lute.only")+cards.size()+NeoText.get("lute.of")+qty+NeoText.get("lute.eligible2")+(protection==null?"":NeoText.get("lute.unprotected"))+NeoText.get("lute.cardsRemained");
                    return new Reward(cards,note.strip());
                }
            }
            return new Reward(List.of(),NeoText.get("lute.victoryLootNoEligibleCardsRemainAt")+(protection==null?"":NeoText.get("lute.protectedReinforcementsOr"))+NeoText.get("lute.personalSingleton"));
        }
    }
    record Reward(List<PaperCard> cards,String note){Reward{cards=List.copyOf(cards);}}
}
