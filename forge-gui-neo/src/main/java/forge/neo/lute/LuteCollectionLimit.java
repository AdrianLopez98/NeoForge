package forge.neo.lute;

import forge.neo.NeoText;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.util.*;

/** Optional per-participant limit on actual nonbasic holdings, not deck references. */
public record LuteCollectionLimit(int maximum) {
    public static final int MAXIMUM=10000;
    public static final LuteCollectionLimit UNLIMITED=new LuteCollectionLimit(0);
    public LuteCollectionLimit {
        if(maximum<0||maximum>MAXIMUM)throw new IllegalArgumentException(NeoText.get("lute.invalidCollectionLimit"));
    }
    public boolean enabled(){return maximum>0;}
    public void validateFor(LutePools.Settings settings){
        int starting=settings.rules().values().stream().mapToInt(LutePools.Rule::quantity).sum();
        if(enabled()&&maximum<Math.max(starting,settings.deckSize()))
            throw new IllegalArgumentException(NeoText.get("lute.collectionLimitMustBeAtLeast")+Math.max(starting,settings.deckSize())+NeoText.get("lute.startingAllocationOrMinimumDeckSize"));
    }
    static boolean basic(PaperCard p){return p.getRules().getType().isBasicLand();}
    static boolean spell(PaperCard p){return !p.getRules().getType().isLand();}
    public static int count(List<PaperCard> owned){return (int)owned.stream().filter(p->!basic(p)).count();}
    public int excess(List<PaperCard> owned){return enabled()?Math.max(0,count(owned)-maximum):0;}
    /** Position within both existing ordered journals; preserves trade/discard interleaving. */
    public record Discard(int awardsBefore,int tradesBefore,int player,List<PaperCard> cards){
        public Discard{
            cards=List.copyOf(cards);
            if(awardsBefore<0||tradesBefore<0||player<0||cards.isEmpty()||cards.stream().anyMatch(LuteCollectionLimit::basic))
                throw new IllegalArgumentException(NeoText.get("lute.invalidDiscardRecord"));
        }
    }
    public List<PaperCard> remove(List<PaperCard> owned,List<PaperCard> discarded,int spellFloor){
        return remove(owned,discarded,spellFloor,LuteColorPlan.ALL);
    }
    public List<PaperCard> remove(List<PaperCard> owned,List<PaperCard> discarded,int spellFloor,int mask){
        if(discarded.isEmpty()||discarded.size()>excess(owned))
            throw new IllegalArgumentException(NeoText.get("lute.discardOnlyTheCardsNeededToReach"));
        var left=new ArrayList<>(owned);
        long minimum=Math.min(spellFloor,owned.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count());
        for(var p:discarded)if(basic(p)||!left.remove(p))throw new IllegalArgumentException(NeoText.get("lute.cannotDiscardUnownedCopiesOrUnlimitedBasic"));
        if(left.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count()<minimum)
            throw new IllegalArgumentException(NeoText.get("lute.discardWouldLeaveTooFewNonlandSpells"));
        return List.copyOf(left);
    }
    /** Reserve is preferred in every alternate build, preserving actual main copies when possible. */
    public static Deck reconcile(Deck deck,List<PaperCard> discarded){
        var copy=new Deck(deck);
        for(var p:discarded)if(!copy.getOrCreate(DeckSection.Sideboard).remove(p)&&!copy.getMain().remove(p))
            throw new IllegalArgumentException(NeoText.get("lute.discardedCopyMissingFromSavedBuild"));
        return copy;
    }
    /** AI keeps the already legal rebuilt main, then drops the weakest unused
     * copies according to L.U.T.E.'s role-aware evaluation. Nonbasic lands are removed
     * before sacrificing the required spell floor. No change to gameplay AI. */
    public List<PaperCard> selectAi(List<PaperCard> owned,Deck deck,int floor){
        return selectAi(owned,deck,floor,LuteColorPlan.ALL);
    }
    public List<PaperCard> selectAi(List<PaperCard> owned,Deck deck,int floor,int mask){
        int n=excess(owned);if(n==0)return List.of();
        var unused=new ArrayList<>(owned.stream().filter(p->!basic(p)).toList());
        for(var p:deck.getMain().toFlatList())if(!basic(p)&&!unused.remove(p))
            throw new IllegalArgumentException(NeoText.get("lute.aiMainContainsUnownedCopy"));
        if(unused.size()<n)throw new IllegalStateException(NeoText.get("lute.collectionLimitCannotProtectAiMain"));
        unused.sort(Comparator.comparing((PaperCard p)->LuteColorPlan.fits(LuteColorPlan.colors(p),mask))
                .thenComparingDouble(p->LuteAiEvaluator.spareValue(p,mask))
                .thenComparing(PaperCard::getName).thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber));
        var selected=new ArrayList<PaperCard>();
        long budget=Math.max(0,owned.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count()-floor);
        for(var p:unused){
            if(selected.size()==n)break;
            if(LuteColorPlan.playableSpell(p,mask)){if(budget==0)continue;budget--;}
            selected.add(p);
        }
        // Unusual land-heavy builds may have too few unused cards that can
        // be removed while preserving the spell floor. Give up main nonbasic
        // lands only as a last resort; unlimited basics can fill those slots.
        if(selected.size()!=n){
            for(var p:deck.getMain().toFlatList()){
                if(!basic(p)&&!spell(p)){selected.add(p);if(selected.size()==n)break;}
            }
        }
        if(selected.size()!=n)throw new IllegalStateException(NeoText.get("lute.collectionLimitWouldReduceAiBelowViable"));
        remove(owned,selected,floor,mask);
        return List.copyOf(selected);
    }
    /** A main-land fallback must not leave an illegal-size AI deck. Try the
     * existing builder, then preserve spells and fill missing land slots. */
    static Deck keepAi(int id,String edition,Deck original,List<PaperCard> remaining,List<PaperCard> discarded,int size){
        return keepAi(id,edition,original,remaining,discarded,size,LuteColorPlan.NONE);
    }
    static Deck keepAi(int id,String edition,Deck original,List<PaperCard> remaining,List<PaperCard> discarded,int size,LuteColorPlan plan){
        int mask=plan.deckMask(id);
        var kept=reconcile(original,discarded);
        if(kept.getMain().countAll()==size)return kept;
        try{return LuteStartingEvent.aiDeck(id,edition,remaining,size,plan);}
        catch(RuntimeException rebuildFailed){
            var db=forge.model.FModel.getMagicDb().getCommonCards();
            var basics=forge.card.MagicColor.Constant.BASIC_LANDS;
            int[] weights=new int[5],counts=new int[5];
            for(var p:kept.getMain().toFlatList()){
                if(spell(p)){
                    int colors=(plan.locked(id)?LuteColorPlan.colors(p):p.getRules().getDeckbuildingColors().getColor())&mask;
                    for(int i=0;i<5;i++)if((colors&(1<<i))!=0)weights[i]++;
                }
                if(basic(p))for(int i=0;i<5;i++)if(p.getName().equals(basics.get(i)))counts[i]++;
            }
            if(Arrays.stream(weights).sum()==0)weights[Integer.numberOfTrailingZeros(mask)]=1;
            while(kept.getMain().countAll()<size){
                int best=0;
                for(int i=1;i<5;i++)if((double)weights[i]/(counts[i]+1)>(double)weights[best]/(counts[best]+1))best=i;
                var land=db.getCard(basics.get(best),edition);
                if(land==null)land=db.getCard(basics.get(best));
                if(land==null)throw new IllegalStateException(NeoText.get("lute.unableToReplaceDiscardedAiLand"),rebuildFailed);
                kept.getMain().add(land);counts[best]++;
            }
            return kept;
        }
    }
}
