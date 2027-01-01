package forge.neo.lute;

import forge.neo.NeoText;

import forge.card.CardEdition;
import forge.item.BoosterPack;
import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;

/** Independent, genuine Forge boosters, not sampled rarity quotas or finite set stock.
 * The opened printings (including bonus-sheet cards and foils) are frozen in the
 * event save; never re-open a pack to restore or continue an event. */
public final class LuteSealedPool {
    private LuteSealedPool(){}
    public static final int DEFAULT_PACKS=6, MAX_PACKS=24, MAX_OWNED_OPENING=1000;

    public static LutePools.Settings settings(List<String> sets, Map<String,Integer> packs,int size){
        var rules=new EnumMap<LutePools.Rarity,LutePools.Rule>(LutePools.Rarity.class);
        for(var r:LutePools.Rarity.values())rules.put(r,new LutePools.Rule(0,false));
        if(packs.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.selectAtLeastOneBooster"));
        return new LutePools.Settings(sets,LutePools.Distribution.EVERYONE_RANDOM,null,rules,true,size,LuteColorPlan.NONE,Map.of(),false,packs);
    }

    public static boolean available(CardEdition edition){return edition!=null&&edition.hasBoosterTemplate();}
    public static boolean playable(PaperCard card){
        return card!=null&&LuteForgeCatalog.canPlay(card)&&LuteForgeCatalog.rarity(card.getRarity())!=null&&!card.getRules().getType().isBasicLand();
    }

    public static List<PaperCard> open(LutePools.Settings settings){
        if(!settings.sealed())throw new IllegalArgumentException(NeoText.get("lute.noBoosterMixConfigured"));
        var result=new ArrayList<PaperCard>();
        for(String code:settings.sets()){
            CardEdition edition=FModel.getMagicDb().getEditions().get(code);
            if(!available(edition))throw new IllegalArgumentException(NeoText.get("lute.noInstalledBoosterTemplateFor")+code+".");
            for(int i=0;i<settings.boosterPacks().get(code);i++){
                // A fresh product for each pack is essential: Forge caches contents per product.
                var pack=BoosterPack.fromSet(edition);
                if(pack==null)throw new IllegalStateException(NeoText.get("lute.couldNotOpen")+code+NeoText.get("lute.booster"));
                var cards=pack.getCards();
                if(cards==null||cards.isEmpty())throw new IllegalStateException(NeoText.get("lute.empty")+code+NeoText.get("lute.booster"));
                cards.stream().filter(LuteSealedPool::playable).forEach(result::add);
            }
        }
        validateOpening(settings,result);
        return List.copyOf(result);
    }

    /** Use the installed Draft template for recuperation. Native bonus sheets
     * and foils are retained for independent pools; shared pools use its rolled
     * rarity composition and exact copies from the selected expansion. */
    public static List<PaperCard> recoveryPack(String code){
        var edition=FModel.getMagicDb().getEditions().get(code);
        if(!available(edition))throw new IllegalArgumentException(NeoText.get("lute.noInstalledBoosterTemplateFor")+code+".");
        var pack=new BoosterPack(edition.getName(),edition.getBoosterTemplate());
        return pack.getCards().stream().filter(LuteSealedPool::playable).toList();
    }
    public static Map<LutePools.Rarity,Integer> packMaximum(String code){
        var edition=FModel.getMagicDb().getEditions().get(code);
        if(!available(edition))throw new IllegalArgumentException(NeoText.get("lute.noInstalledBoosterTemplateFor")+code+".");
        var result=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
        for(var r:LutePools.Rarity.values())result.put(r,0);
        for(var slot:edition.getBoosterTemplate().getSlots()){
            String type=slot.getLeft().split("[ :!]")[0].toLowerCase(Locale.ROOT);
            var rarities=switch(type){
                case "basicland"->List.<LutePools.Rarity>of();
                case "common"->List.of(LutePools.Rarity.COMMON);
                case "uncommon"->List.of(LutePools.Rarity.UNCOMMON);
                case "rare"->List.of(LutePools.Rarity.RARE);
                case "mythic"->List.of(LutePools.Rarity.MYTHIC);
                case "raremythic"->List.of(LutePools.Rarity.RARE,LutePools.Rarity.MYTHIC);
                case "uncommonrare"->List.of(LutePools.Rarity.UNCOMMON,LutePools.Rarity.RARE);
                case "uncommonraremythic"->List.of(LutePools.Rarity.UNCOMMON,LutePools.Rarity.RARE,LutePools.Rarity.MYTHIC);
                default->List.of(LutePools.Rarity.values());
            };
            for(var r:rarities)result.merge(r,slot.getRight(),Integer::sum);
        }
        // A foil or land replacement can add an eligible card of any rarity.
        for(var r:LutePools.Rarity.values())result.merge(r,2,Integer::sum);
        return Map.copyOf(result);
    }
    public static void validateOpening(LutePools.Settings settings,List<PaperCard> cards){
        if(cards.isEmpty()||cards.size()>MAX_OWNED_OPENING||cards.stream().anyMatch(c->!playable(c)))
            throw new IllegalArgumentException(NeoText.get("lute.invalidPlayableSealedCollection"));
        if(cards.stream().filter(c->!c.getRules().getType().isLand()).count()<LuteDeckBuilder.nonlandTarget(settings.deckSize()))
            throw new IllegalArgumentException(NeoText.get("lute.notEnoughNonlandCardsOpenedForA")+settings.deckSize()+NeoText.get("lute.cardDeckAddBoosters"));
    }
}
