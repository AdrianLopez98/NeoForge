package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import static forge.neo.lute.LutePools.*;

/**
 * Immutable inventory specification for a mixed-expansion finite pool.
 * Unlike legacy shared stock, the capacity is defined by selected edition and
 * name. Alternative art/printing variants within one edition do not increase
 * its quantity. Only legacy capped mixed stock limits reprints across editions.
 * Legacy uniform stock remains a separate compatibility path.
 */
public final class LuteExpansionInventory<T> {
    public static final int MAX_QUANTITY=8;
    public record Entry<T>(Card<T> card,int copies) {
        public Entry {
            Objects.requireNonNull(card);
            if(copies<1||card.basicLand())throw new IllegalArgumentException(NeoText.get("lute.invalidExpansionInventoryEntry"));
        }
    }
    private record Identity(String edition,String name){}
    private final Map<String,Integer> quantities;
    private final int nameCap;
    private final List<Entry<T>> entries;
    private final Map<Identity,Entry<T>> byPrinting;
    private final int trimmedReprints;

    /** Edition priority is passed explicitly, avoiding reliance on map order. */
    public LuteExpansionInventory(List<String> editions,Map<String,Integer> quantities,int nameCap,List<Card<T>> catalog) {
        this(editions,quantities,nameCap,catalog,false);
    }
    public LuteExpansionInventory(List<String> editions,Map<String,Integer> quantities,int nameCap,List<Card<T>> catalog,boolean completeExpansions) {
        Objects.requireNonNull(editions);Objects.requireNonNull(quantities);Objects.requireNonNull(catalog);
        if(editions.isEmpty()||editions.stream().anyMatch(String::isBlank)||new HashSet<>(editions).size()!=editions.size()
                ||!quantities.keySet().equals(new HashSet<>(editions)))throw new IllegalArgumentException(NeoText.get("lute.selectAnEditionAndQuantityForEvery"));
        if(nameCap<1||nameCap>MAX_QUANTITY)throw new IllegalArgumentException(NeoText.get("lute.globalNameCapMustBe18"));
        var ordered=new LinkedHashMap<String,Integer>();
        for(String set:editions){
            int quantity=Objects.requireNonNull(quantities.get(set));
            if(quantity<1||quantity>MAX_QUANTITY)throw new IllegalArgumentException(set+NeoText.get("lute.expansionQuantityMustBe18"));
            ordered.put(set,quantity);
        }
        this.quantities=Collections.unmodifiableMap(ordered);this.nameCap=nameCap;
        // Canonical printing per name per edition. Keep the same rarity tie
        // breaking as legacy catalog lookup; reprints across editions remain
        // physically distinct entries with their own printed rarity.
        var index=new LinkedHashMap<String,TreeMap<String,Card<T>>>();
        editions.forEach(s->index.put(s,new TreeMap<>()));
        for(var card:catalog)if(!card.basicLand()&&index.containsKey(card.set()))
            index.get(card.set()).merge(card.name(),card,(a,b)->a.rarity().ordinal()<=b.rarity().ordinal()?a:b);
        var totals=new HashMap<String,Integer>();
        var inventory=new LinkedHashMap<Identity,Entry<T>>();
        int trimmed=0;
        for(String set:editions){
            if(index.get(set).isEmpty())throw new IllegalArgumentException(set+NeoText.get("lute.noEligibleNonbasicCardNames"));
            int count=ordered.get(set);
            for(var card:index.get(set).values()){
                int free=completeExpansions?count:nameCap-totals.getOrDefault(card.name(),0);
                int add=Math.min(free,count);
                trimmed+=count-add;
                if(add==0)continue;
                totals.merge(card.name(),add,Integer::sum);
                inventory.put(new Identity(set,card.name()),new Entry<>(card,add));
            }
        }
        byPrinting=Collections.unmodifiableMap(inventory);entries=List.copyOf(inventory.values());trimmedReprints=trimmed;
    }
    public Map<String,Integer> quantities(){return quantities;}
    public int nameCap(){return nameCap;}
    public List<Entry<T>> entries(){return entries;}
    public int trimmedReprints(){return trimmedReprints;}
    public Map<String,Integer> copiesByName(){
        var counts=new TreeMap<String,Integer>();
        entries.forEach(e->counts.merge(e.card().name(),e.copies(),Integer::sum));
        return Collections.unmodifiableMap(counts);
    }
    public Map<Rarity,Integer> counts(){return counts(entries);}
    private static <T> Map<Rarity,Integer> counts(List<Entry<T>> entries){
        var counts=new EnumMap<Rarity,Integer>(Rarity.class);
        for(var r:Rarity.values())counts.put(r,0);
        entries.forEach(e->counts.merge(e.card().rarity(),e.copies(),Integer::sum));
        return Collections.unmodifiableMap(counts);
    }
    /** Derive available copies from exact physical ownership, never store a
     * second mutable inventory. Returning or transferring ownership therefore
     * cannot create another copy, and alternate art is not silently accepted. */
    public List<Entry<T>> remaining(List<? extends List<Card<T>>> ownership){
        var used=new HashMap<Identity,Integer>();
        for(var cards:ownership)for(var card:cards){
            if(card.basicLand())continue;
            var key=new Identity(card.set(),card.name());
            var entry=byPrinting.get(key);
            if(entry==null||!entry.card().equals(card))
                throw new IllegalArgumentException(NeoText.get("lute.notAnExactSelectedStockPrinting")+card.set()+" / "+card.name());
            if(used.merge(key,1,Integer::sum)>entry.copies())
                throw new IllegalArgumentException(NeoText.get("lute.expansionStockExhausted")+card.set()+" / "+card.name());
        }
        var remaining=new ArrayList<Entry<T>>();
        for(var e:byPrinting.entrySet()){
            var card=e.getValue().card();int count=e.getValue().copies()-used.getOrDefault(e.getKey(),0);
            if(count>0)remaining.add(new Entry<>(card,count));
        }
        return List.copyOf(remaining);
    }
    public Map<Rarity,Integer> remainingCounts(List<? extends List<Card<T>>> ownership){return counts(remaining(ownership));}
}
