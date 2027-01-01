package forge.neo.lute;

import forge.neo.NeoText;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.draft.LimitedAutoBuild;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Real starting event with separate pools and decks. This class does not write
 * any existing Sealed saves and imposes no eight-player DeckGroup limit.
 * Standard 40 cards use Forge's normal sealed builder; larger decks use a size-aware builder.
 */
public final class LuteStartingEvent {
    private LuteStartingEvent() {}
    public static final int DECK_SIZE = 40;

    public record Participant(int id, String edition, List<PaperCard> startingPool, Deck deck) {
        public Participant {
            startingPool = List.copyOf(startingPool);
        }
    }

    public static List<Participant> create(final LutePools.Settings settings,
                                           final int players, final long seed) {
        return create(settings, players, seed, LuteForgeCatalog.cards(settings.sets()));
    }

    public static List<Participant> create(final LutePools.Settings settings,
                                          final int players, final long seed,
                                          final List<LutePools.Card<PaperCard>> catalog) {
        if(settings.sealed())return createSealed(settings,players);
        final var pools = LutePools.generate(settings, players, catalog, new Random(seed));
        final List<Participant> out = new ArrayList<>();
        for (int i = 0; i < pools.size(); i++) {
            var pool = pools.get(i);
            final List<PaperCard> cards = pool.cards().stream().map(LutePools.Card::value).toList();
            final Deck deck = i == 0 ? humanDeck(cards) : openingDeck(i,pool.set(),cards,settings);
            out.add(new Participant(i, pool.set(), cards, deck));
        }
        return List.copyOf(out);
    }

    private static List<Participant> createSealed(LutePools.Settings settings,int players){
        if(players<2||players>32)throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantCount"));
        var result=new ArrayList<Participant>();
        String anchor=settings.sets().get(0);
        for(int id=0;id<players;id++){
            var cards=LuteSealedPool.open(settings);
            var deck=id==0?humanDeck(cards):openingDeck(id,anchor,cards,settings);
            result.add(new Participant(id,anchor,cards,deck));
        }
        return List.copyOf(result);
    }

    public static List<Participant> createShared(LutePools.Settings settings,int players,long seed,LuteSharedSupply supply){
        return createShared(settings,players,seed,supply,LuteReinforcementReserve.zero());
    }
    public static List<Participant> createShared(LutePools.Settings settings,int players,long seed,LuteSharedSupply supply,Map<LutePools.Rarity,Integer> budget){
        var pools=supply.deal(settings,players,new Random(seed),budget);
        var out=new ArrayList<Participant>();
        // The first selected edition is only a basic-land/deck-builder art anchor.
        String anchor=settings.openingSets().get(0);
        for(int i=0;i<pools.size();i++){
            var cards=pools.get(i).stream().map(LutePools.Card::value).toList();
            var deck=i==0?humanDeck(cards):openingDeck(i,anchor,cards,settings);
            out.add(new Participant(i,anchor,cards,deck));
        }
        return List.copyOf(out);
    }

    public static List<Participant> createSharedProtected(LutePools.Settings settings,int players,long seed,LuteSharedSupply supply,LuteRewardConfig config,int grants){
        var amounts=LuteReinforcementReserve.amounts(config,grants);
        var budget=new LuteReinforcementReserve.Budget(settings,amounts,config,grants);
        budget.validate(supply.available(List.of()));
        String problem=null;
        var random=new Random(seed);
        for(int attempt=0;attempt<8;attempt++){
            long candidate=attempt==0?seed:random.nextLong();
            var roster=createShared(settings,players,candidate,supply,amounts);
            problem=budget.shortage(supply.available(roster.stream().map(Participant::startingPool).toList()));
            if(problem==null)return roster;
        }
        throw new IllegalArgumentException(problem+NeoText.get("lute.increaseReinforcementExpansionQuantitiesOrReduceOpening"));
    }

    private static Deck humanDeck(final List<PaperCard> cards) {
        final Deck deck = new Deck(NeoText.get("lute.you2"));
        deck.getOrCreate(DeckSection.Sideboard).add(cards);
        return deck;
    }

    /** Use existing AI card selection, map printings back into the actual
     * owned pool and derive the residual sideboard from ownership. */
    static Deck aiDeck(final int id, final String set, final List<PaperCard> cards) {
        return aiDeck(id,set,cards,DECK_SIZE);
    }
    static Deck aiDeck(final int id, final String set, final List<PaperCard> cards, final int size) {
        return deckFromBuild(id,set,cards,size,LuteDeckBuilder.build(cards,set,size));
    }
    static Deck aiDeck(int id,String set,List<PaperCard> cards,int size,LuteColorPlan plan){
        return plan.locked(id)?deckFromBuild(id,set,cards,size,LuteDeckBuilder.buildColored(cards,set,size,plan.mask(id))):aiDeck(id,set,cards,size);
    }
    private static Deck openingDeck(int id,String set,List<PaperCard> cards,LutePools.Settings settings){
        int size=settings.deckSize();
        return settings.colors().enabled()?deckFromBuild(id,set,cards,size,LuteDeckBuilder.buildColored(cards,set,size,settings.colors().mask(id))):aiDeck(id,set,cards,size);
    }
    private static Deck deckFromBuild(int id,String set,List<PaperCard> cards,int size,CardPool built){
        if (built == null || built.countAll() != size) {
            throw new IllegalStateException(NeoText.get("lute.unableToBuildALegal")+size+NeoText.get("lute.cardDeckForOpponent")
                    + id + " (" + set + NeoText.get("lute.tryALargerCardPool"));
        }
        final Deck deck = new Deck(NeoText.get("lute.opponent") + id);
        deck.getMain().add(built.toFlatList());
        final List<PaperCard> remaining = new ArrayList<>(cards);
        for (PaperCard card : built.toFlatList()) {
            if (card.getRules().getType().isBasicLand()) {
                // Basic lands are unlimited. An owned basic is consumed when
                // the exact printing was used, otherwise it remains in the pool.
                remaining.remove(card);
            } else if (!remaining.remove(card)) {
                throw new IllegalStateException(NeoText.get("lute.aiSelectedACardOutsideItsPool") + card.getName());
            }
        }
        deck.getOrCreate(DeckSection.Sideboard).add(remaining);
        return deck;
    }
}
