package forge.neo.deck;

import forge.card.CardType;
import forge.card.mana.ManaCostShard;
import forge.item.PaperCard;
import java.util.*;

/** Statistics of the entire main deck, weighted by physical card copies.
 * Mana curve and card colors exclude lands; types can overlap. */
public final class DeckReviewData {
    public record TypeCount(int total, Map<String,Integer> subtypes) {}
    public final int[] creatures=new int[8],otherSpells=new int[8];
    public final int[] colors=new int[6],manaSymbols=new int[6];
    public final Map<CardType.CoreType,TypeCount> types=new LinkedHashMap<>();
    public int lands,basicLands,multicolor,spells,creatureCount,otherCount,cards;
    public double average;
    private DeckReviewData(){}

    public static DeckReviewData from(Iterable<Map.Entry<PaperCard,Integer>> main){
        var data=new DeckReviewData();
        var typeTotals=new EnumMap<CardType.CoreType,Integer>(CardType.CoreType.class);
        var subtypeTotals=new EnumMap<CardType.CoreType,Map<String,Integer>>(CardType.CoreType.class);
        long sumMana=0;
        for(var entry:main){
            var rules=entry.getKey().getRules();int copies=entry.getValue();
            var type=rules.getType();data.cards+=copies;
            for(var core:type.getCoreTypes()){
                typeTotals.merge(core,copies,Integer::sum);
                var subtypes=subtypeTotals.computeIfAbsent(core,k->new TreeMap<>(String.CASE_INSENSITIVE_ORDER));
                for(String subtype:new LinkedHashSet<>(type.getSubtypes()))subtypes.merge(subtype,copies,Integer::sum);
            }
            if(type.isLand()){
                data.lands+=copies;if(type.isBasicLand())data.basicLands+=copies;
                continue;
            }
            data.spells+=copies;
            var cost=rules.getManaCost();
            int mv=Math.max(0,cost.getCMC());sumMana+=(long)copies*mv;
            if(type.isCreature()){data.creatures[Math.min(7,mv)]+=copies;data.creatureCount+=copies;}
            else{data.otherSpells[Math.min(7,mv)]+=copies;data.otherCount+=copies;}
            var color=rules.getColor();
            if(color.isColorless())data.colors[5]+=copies;
            if(color.isMulticolor())data.multicolor+=copies;
            for(int i=0;i<5;i++)if(color.hasAnyColor(1<<i))data.colors[i]+=copies;
            for(var symbol:cost){
                for(int i=0;i<5;i++)if((symbol.getColorMask()&(1<<i))!=0)data.manaSymbols[i]+=copies;
                if(symbol==ManaCostShard.COLORLESS)data.manaSymbols[5]+=copies;
            }
        }
        data.average=data.spells==0?0:sumMana/(double)data.spells;
        var order=new ArrayList<>(List.of(CardType.CoreType.Creature,CardType.CoreType.Instant,CardType.CoreType.Sorcery,
                CardType.CoreType.Artifact,CardType.CoreType.Enchantment,CardType.CoreType.Planeswalker,CardType.CoreType.Battle,CardType.CoreType.Land));
        for(var core:CardType.CoreType.values())if(!order.contains(core))order.add(core);
        for(var core:order)if(typeTotals.containsKey(core))
            data.types.put(core,new TypeCount(typeTotals.get(core),Collections.unmodifiableMap(subtypeTotals.get(core))));
        return data;
    }
}
