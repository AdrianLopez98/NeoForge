package forge.neo.lute;

import forge.neo.NeoText;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/**
 * Detached, LUTE-only Ante transaction primitives. A prize is an exact owned
 * printing transferred from loser to winner, never a generated card. The
 * caller must commit both inventories, deck builds and match history together.
 */
public final class LuteAnte {
    private LuteAnte() {}
    public enum Source { COLLECTION_FIRST, DECK_FIRST, RANDOM, DECK_ONLY }
    public enum Zone { MAIN, RESERVE }

    /** Snapshot the final played main and unused owned copies, not saved builds. */
    public record Snapshot(List<PaperCard> main, List<PaperCard> reserve) {
        public Snapshot {
            main=List.copyOf(main);
            reserve=List.copyOf(reserve);
            if(main.stream().anyMatch(LuteAnte::basic)||reserve.stream().anyMatch(LuteAnte::basic))
                throw new IllegalArgumentException(NeoText.get("lute.basicLandsAreNotAnteCurrency"));
        }
        public List<PaperCard> owned() {
            var cards=new ArrayList<>(main);
            cards.addAll(reserve);
            return List.copyOf(cards);
        }
    }
    public record Pick(PaperCard card, Zone zone) {
        public Pick {
            Objects.requireNonNull(card);
            Objects.requireNonNull(zone);
            if(basic(card)) throw new IllegalArgumentException(NeoText.get("lute.basicLandsCannotBeTransferred"));
        }
    }
    public record Transfer(List<Pick> picks) {
        public Transfer { picks=List.copyOf(picks); }
        public List<PaperCard> cards() { return picks.stream().map(Pick::card).toList(); }
        public List<PaperCard> fromMain() {
            return picks.stream().filter(p->p.zone()==Zone.MAIN).map(Pick::card).toList();
        }
        public boolean isEmpty(){ return picks.isEmpty(); }
    }
    public record Ownership(List<PaperCard> loser,List<PaperCard> winner) {
        public Ownership { loser=List.copyOf(loser); winner=List.copyOf(winner); }
    }
    private static boolean basic(PaperCard card){return card.getRules().getType().isBasicLand();}
    private static long spells(List<PaperCard> cards,int mask){return cards.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count();}
    private static List<PaperCard> nonbasic(List<PaperCard> cards){return cards.stream().filter(p->!basic(p)).toList();}

    public static Snapshot freeze(List<PaperCard> owned,Deck finalPlayed) {
        var reserve=new ArrayList<>(nonbasic(owned));
        var main=nonbasic(finalPlayed.getMain().toFlatList());
        for(var card:main) if(!reserve.remove(card))
            throw new IllegalArgumentException(NeoText.get("lute.playedMainContainsAnUnownedAnteCopy"));
        return new Snapshot(main,reserve);
    }

    /** Ante uses the existing every-X-wins/AI eligibility, but a draw has no
     * losing seat. Final played wins are eligible because ownership persists
     * in history and potentially in the next Career event. */
    public static boolean qualifies(LuteRewardPolicy.Victory victory,LuteTournament.Result result,
                                    int winner,int cumulativeWins) {
        return result.outcome()!=LuteMatchSeries.Outcome.DRAW
                && victory.qualifies(result,winner,cumulativeWins,true,0);
    }

    /**
     * Same rarity roll, downward fallback and partial-quantity behavior as
     * ordinary Victory Loot. Source priority is applied within each rarity.
     * A nonland floor protects ordinary tournaments; a future survivor mode
     * can pass zero and evaluate elimination after settlement.
     */
    public static Transfer select(LuteRewardConfig config,LutePools.Settings start,Source source,
                                  List<PaperCard> winnerOwned,Snapshot loser,int minimumSpells,Random rng) {
        return select(config,start,source,winnerOwned,loser,minimumSpells,LuteColorPlan.ALL,rng);
    }
    public static Transfer select(LuteRewardConfig config,LutePools.Settings start,Source source,
                                  List<PaperCard> winnerOwned,Snapshot loser,int minimumSpells,int loserMask,Random rng) {
        Objects.requireNonNull(source);
        Objects.requireNonNull(rng);
        if(minimumSpells<0)throw new IllegalArgumentException(NeoText.get("lute.negativeAnteSpellFloor"));
        if(config.expandedAnte())return new LuteAnteRolls.Plan(config,start,source,winnerOwned,loser,minimumSpells,loserMask,rng).active.baseline();
        int roll=rng.nextInt(100);
        Rarity chosen=null;
        for(var r:Rarity.values()) {
            roll-=config.lootChance().get(r);
            if(roll<0){chosen=r;break;}
        }
        if(chosen==null)return new Transfer(List.of());
        var index=new LuteAcquisitionRules.OwnedNames(start,winnerOwned);
        var candidates=new ArrayList<Pick>();
        loser.main().forEach(p->candidates.add(new Pick(p,Zone.MAIN)));
        if(source!=Source.DECK_ONLY)loser.reserve().forEach(p->candidates.add(new Pick(p,Zone.RESERVE)));
        long budget=Math.max(0,spells(loser.owned(),loserMask)-minimumSpells);
        for(var rarity:Rarity.values()){
            if(rarity.ordinal()<chosen.ordinal())continue;
            int qty=config.lootAmounts().get(rarity);
            if(qty==0)return new Transfer(List.of());
            var eligible=new ArrayList<>(candidates.stream().filter(p->LuteForgeCatalog.rarity(p.card().getRarity())==rarity).toList());
            var picks=new ArrayList<Pick>();
            while(picks.size()<qty){
                final long remaining=budget;
                eligible.removeIf(p->!index.canReceive(p.card())||LuteColorPlan.playableSpell(p.card(),loserMask)&&remaining==0);
                if(eligible.isEmpty())break;
                Zone preferred=switch(source){
                    case COLLECTION_FIRST -> Zone.RESERVE;
                    case DECK_FIRST,DECK_ONLY -> Zone.MAIN;
                    case RANDOM -> null;
                };
                var priority=preferred==null?eligible:eligible.stream().filter(p->p.zone()==preferred).toList();
                if(priority.isEmpty())priority=eligible;
                var pick=priority.get(rng.nextInt(priority.size()));
                eligible.remove(pick);
                picks.add(pick);
                index.add(pick.card());
                if(LuteColorPlan.playableSpell(pick.card(),loserMask))budget--;
            }
            if(!picks.isEmpty())return new Transfer(picks);
        }
        return new Transfer(List.of());
    }

    /** Fixed rarity and quantity from the original deterministic roll. The
     * loser may choose only eligible copies, in source-priority order, and
     * may not deliberately strand the remainder of the required payment. */
    private static final class ClassicPlan {
        private final LutePools.Settings settings;
        private final Source source;
        private final List<PaperCard> winner;
        private final List<Pick> candidates;
        private final int mask,total;
        private final Snapshot loser;
        private final long budget;
        private final Rarity rarity;
        private final Transfer baseline;
        private final boolean winnerChooses;

        private ClassicPlan(LuteRewardConfig config,LutePools.Settings settings,Source source,List<PaperCard> winner,
                           Snapshot loser,int floor,int mask,Random rng){
            this.settings=settings;this.source=source;this.winner=List.copyOf(winner);this.mask=mask;winnerChooses=config.winnerChoosesAnte();
            this.loser=loser;
            baseline=select(config,settings,source,winner,loser,floor,mask,rng);
            total=baseline.picks().size();
            rarity=total==0?null:LuteForgeCatalog.rarity(baseline.picks().get(0).card().getRarity());
            var list=new ArrayList<Pick>();
            loser.main().forEach(c->list.add(new Pick(c,Zone.MAIN)));
            if(source!=Source.DECK_ONLY)loser.reserve().forEach(c->list.add(new Pick(c,Zone.RESERVE)));
            candidates=list.stream().filter(p->LuteForgeCatalog.rarity(p.card().getRarity())==rarity).toList();
            budget=Math.max(0,spells(loser.owned(),mask)-floor);
        }
        public int total(){return total;}
        public Rarity rarity(){return rarity;}
        private record State(List<Pick> cards,List<PaperCard> gained,long budget){}
        private State initial(){return new State(new ArrayList<>(candidates),new ArrayList<>(winner),budget);}
        private List<Pick> eligible(State state){
            var index=new LuteAcquisitionRules.OwnedNames(settings,state.gained());
            return state.cards().stream().filter(p->index.canReceive(p.card())&&
                    (state.budget()>0||!LuteColorPlan.playableSpell(p.card(),mask))).toList();
        }
        private State take(State state,Pick pick){
            var cards=new ArrayList<>(state.cards());cards.remove(pick);
            var gained=new ArrayList<>(state.gained());gained.add(pick.card());
            return new State(cards,gained,state.budget()-(LuteColorPlan.playableSpell(pick.card(),mask)?1:0));
        }
        private List<Pick> priority(State state){
            var all=eligible(state);
            Zone preferred=switch(source){case COLLECTION_FIRST->Zone.RESERVE;case DECK_FIRST,DECK_ONLY->Zone.MAIN;case RANDOM->null;};
            if(preferred==null)return all;
            var first=all.stream().filter(p->p.zone()==preferred).toList();
            return first.isEmpty()?all:first;
        }
        private boolean canComplete(State state,int count){
            // All candidates have the same rarity so singleton can only
            // constrain a name once. Prefer nonplayable cards to preserve the floor.
            var all=eligible(state);
            if(!settings.rules().get(rarity).singleton()){
                long free=all.stream().filter(p->!LuteColorPlan.playableSpell(p.card(),mask)).count();
                return free+Math.min(state.budget(),all.size()-free)>=count;
            }
            var free=new HashSet<String>();var cost=new HashSet<String>();
            for(var p:all)(LuteColorPlan.playableSpell(p.card(),mask)?cost:free).add(LuteAcquisitionRules.name(p.card()));
            cost.removeAll(free);
            return free.size()+Math.min(state.budget(),cost.size())>=count;
        }
        private List<Pick> next(State state,int selected){
            if(selected>=total)return List.of();
            int left=total-selected-1;
            return priority(state).stream().distinct().filter(p->left==0||canComplete(take(state,p),left)).toList();
        }
        public List<Pick> options(List<Pick> prefix){
            var state=initial();int selected=0;
            for(var pick:prefix){
                if(selected>=total||!priority(state).contains(pick))throw new IllegalArgumentException(NeoText.get("lute.invalidAnteChoiceOrSourcePriority"));
                state=take(state,pick);selected++;
                if(selected<total&&!canComplete(state,total-selected))throw new IllegalArgumentException(NeoText.get("lute.anteChoiceWouldPreventACompletePayment"));
            }
            return next(state,selected);
        }
        public Transfer confirm(List<Pick> picks){
            options(picks);
            if(picks.size()!=total)throw new IllegalArgumentException(NeoText.get("lute.chooseExactly")+total+NeoText.get("lute.anteCards"));
            return new Transfer(picks);
        }
        public Transfer autoChoose(){
            // Direct callers without a winner deck retain a neutral fallback.
            // Actual tournament settlement always provides the played snapshot.
            return autoChoose(List.of(),LuteColorPlan.ALL,LuteColorPlan.ALL);
        }
        Transfer autoChoose(List<PaperCard> winnerPlayed,int winnerMask,int winnerFallback){
            if(total==0)return baseline;
            var chooser=winnerChooses
                    ?new LuteAiAnte.Chooser(true,winnerPlayed,winner,winnerMask,winnerFallback,settings.deckSize())
                    :new LuteAiAnte.Chooser(false,loser.main(),loser.owned(),mask,mask,settings.deckSize());
            var state=initial();var picks=new ArrayList<Pick>();
            while(picks.size()<total){
                var pick=chooser.choose(next(state,picks.size()));
                picks.add(pick);state=take(state,pick);chooser.accept(pick);
            }
            return confirm(picks);
        }
    }
    public static final class ChoicePlan {
        private final ClassicPlan classic;
        private final LuteAnteRolls.Plan expanded;
        private ChoicePlan(LuteRewardConfig cfg,LutePools.Settings settings,Source source,List<PaperCard> winner,
                           Snapshot loser,int floor,int mask,Random rng){
            if(cfg.expandedAnte()){classic=null;expanded=new LuteAnteRolls.Plan(cfg,settings,source,winner,loser,floor,mask,rng);}
            else{classic=new ClassicPlan(cfg,settings,source,winner,loser,floor,mask,rng);expanded=null;}
        }
        private ChoicePlan(LuteAnteRolls.Plan expanded){this.expanded=expanded;classic=null;}
        public int total(){return expanded==null?classic.total():expanded.total();}
        public Rarity rarity(){return expanded==null?classic.rarity():expanded.activeRarity(0);}
        public Map<Rarity,Integer> required(){return expanded==null?(total()==0?Map.of():Map.of(rarity(),total())):expanded.required();}
        public List<Rarity> tiers(){return expanded==null?List.of():expanded.tiers();}
        public ChoicePlan forTier(Rarity tier){return new ChoicePlan(expanded.forTier(tier));}
        public Rarity activeRarity(int selected){return expanded==null?(selected<total()?rarity():null):expanded.activeRarity(selected);}
        public List<Pick> preview(Rarity tier,List<Pick> prefix){return expanded==null?classic.candidates:expanded.preview(tier,prefix);}
        public List<Pick> options(List<Pick> prefix){return expanded==null?classic.options(prefix):expanded.options(prefix);}
        public Transfer confirm(List<Pick> picks){return expanded==null?classic.confirm(picks):expanded.confirm(picks);}
        public Transfer randomTransfer(){return expanded==null?classic.baseline:expanded.active.baseline();}
        public Transfer autoChoose(){return autoChoose(List.of(),LuteColorPlan.ALL,LuteColorPlan.ALL);}
        Transfer autoChoose(List<PaperCard> played,int mask,int fallback){return expanded==null?classic.autoChoose(played,mask,fallback):expanded.autoChoose(played,mask,fallback);}
    }
    public static ChoicePlan choicePlan(LuteRewardConfig config,LutePools.Settings settings,Source source,
                                        List<PaperCard> winner,Snapshot loser,int floor,int mask,Random rng){
        return new ChoicePlan(config,settings,source,winner,loser,floor,mask,rng);
    }

    /**
     * Verify exact owned copies and acquisition constraints before staging
     * both sides. Reject stale match snapshots instead of silently replacing
     * the lost cards. No mutations on failure.
     */
    public static Ownership apply(LutePools.Settings start,Snapshot frozen,Transfer transfer,
                                  List<PaperCard> loserOwned,List<PaperCard> winnerOwned,int minimumSpells) {
        return apply(start,frozen,transfer,loserOwned,winnerOwned,minimumSpells,LuteColorPlan.ALL);
    }
    public static Ownership apply(LutePools.Settings start,Snapshot frozen,Transfer transfer,
                                  List<PaperCard> loserOwned,List<PaperCard> winnerOwned,int minimumSpells,int loserMask) {
        if(minimumSpells<0)throw new IllegalArgumentException(NeoText.get("lute.negativeAnteSpellFloor"));
        var current=new ArrayList<>(nonbasic(loserOwned));
        for(var card:frozen.owned())if(!current.remove(card))throw new IllegalArgumentException(NeoText.get("lute.staleAnteSnapshot"));
        if(!current.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.staleAnteSnapshot"));
        var main=new ArrayList<>(frozen.main());
        var reserve=new ArrayList<>(frozen.reserve());
        var remaining=new ArrayList<>(loserOwned);
        var gained=new ArrayList<>(winnerOwned);
        var index=new LuteAcquisitionRules.OwnedNames(start,gained);
        for(var pick:transfer.picks()){
            var card=pick.card();
            if(!(pick.zone()==Zone.MAIN?main:reserve).remove(card)||!remaining.remove(card)||!index.canReceive(card))
                throw new IllegalArgumentException(NeoText.get("lute.invalidAnteTransfer")+card.getName());
            gained.add(card);
            index.add(card);
        }
        // A player previously under the floor may still surrender a nonbasic
        // land but cannot lose more spells; never worsen an existing deficit.
        if(spells(remaining,loserMask)<Math.min(minimumSpells,spells(loserOwned,loserMask)))
            throw new IllegalArgumentException(NeoText.get("lute.anteWouldLeaveTooFewSpells"));
        return new Ownership(remaining,gained);
    }

    /**
     * All saved builds reference the same collection. The played/active build
     * honors the recorded zone where possible, other builds preserve their
     * mains if an unused copy is available. A saved build may need repair.
     */
    public static Deck removeFromBuild(Deck prior,Transfer transfer,boolean preferPlayedZone){
        var out=new Deck(prior);
        // Main picks first so a reserve pick of the same printing cannot
        // accidentally consume a main-origin copy first.
        var picks=new ArrayList<>(transfer.picks());
        if(preferPlayedZone)picks.sort(Comparator.comparing(p->p.zone()!=Zone.MAIN));
        for(var pick:picks){
            var primary=preferPlayedZone&&pick.zone()==Zone.MAIN?out.getMain():out.getOrCreate(DeckSection.Sideboard);
            var secondary=primary==out.getMain()?out.getOrCreate(DeckSection.Sideboard):out.getMain();
            if(!primary.remove(pick.card())&&!secondary.remove(pick.card()))
                throw new IllegalArgumentException(NeoText.get("lute.anteCopyIsMissingFromASaved"));
        }
        return out;
    }
    public static Deck addToBuild(Deck prior,Transfer transfer){
        var out=new Deck(prior);
        out.getOrCreate(DeckSection.Sideboard).add(transfer.cards());
        return out;
    }
}
