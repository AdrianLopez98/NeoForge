package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;

/** Exchanges use actual owned prints; never spend or award basic lands. */
public final class LuteTradeCards {
    private LuteTradeCards() {}
    public enum Direction {
        SAME("lute.sameRarity",0), UP("lute.upgrade", -1), DOWN("lute.downgrade",1);
        private final String label;private final int delta;
        Direction(String label,int delta){this.label=label;this.delta=delta;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
        public LutePools.Rarity target(LutePools.Rarity rarity){
            if(rarity==null)return null;
            int n=rarity.ordinal()+delta;return n<0||n>=LutePools.Rarity.values().length?null:LutePools.Rarity.values()[n];
        }
        public static Direction between(LutePools.Rarity offered,LutePools.Rarity received){
            if(offered==null||received==null)throw new IllegalArgumentException(NeoText.get("lute.unsupportedTradeRarity"));
            for(var d:values())if(d.target(offered)==received)return d;
            throw new IllegalArgumentException(NeoText.get("lute.aTradeCanMoveOnlyOneRarity"));
        }
    }
    public enum Color {
        ANY("lute.randomColor",0), WHITE("lute.white",1), BLUE("lute.blue",2), BLACK("lute.black",4), RED("lute.red",8), GREEN("lute.green",16), COLORLESS("lute.colorless",-1),
        WU("WU",3), WB("WB",5), UB("UB",6), WUB("WUB",7), WR("WR",9), UR("UR",10), WUR("WUR",11), BR("BR",12), WBR("WBR",13), UBR("UBR",14), WUBR("WUBR",15), WG("WG",17), UG("UG",18), WUG("WUG",19), BG("BG",20), WBG("WBG",21), UBG("UBG",22), WUBG("WUBG",23), RG("RG",24), WRG("WRG",25), URG("URG",26), WURG("WURG",27), BRG("BRG",28), WBRG("WBRG",29), UBRG("UBRG",30), WUBRG("WUBRG",31),
        WHITE_MIX("lute.whiteMixes",1,true), BLUE_MIX("lute.blueMixes",2,true), BLACK_MIX("lute.blackMixes",4,true), RED_MIX("lute.redMixes",8,true), GREEN_MIX("lute.greenMixes",16,true), WU_MIX("lute.wuMixes",3,true), WB_MIX("lute.wbMixes",5,true), UB_MIX("lute.ubMixes",6,true), WUB_MIX("lute.wubMixes",7,true), WR_MIX("lute.wrMixes",9,true), UR_MIX("lute.urMixes",10,true), WUR_MIX("lute.wurMixes",11,true), BR_MIX("lute.brMixes",12,true), WBR_MIX("lute.wbrMixes",13,true), UBR_MIX("lute.ubrMixes",14,true), WUBR_MIX("lute.wubrMixes",15,true), WG_MIX("lute.wgMixes",17,true), UG_MIX("lute.ugMixes",18,true), WUG_MIX("lute.wugMixes",19,true), BG_MIX("lute.bgMixes",20,true), WBG_MIX("lute.wbgMixes",21,true), UBG_MIX("lute.ubgMixes",22,true), WUBG_MIX("lute.wubgMixes",23,true), RG_MIX("lute.rgMixes",24,true), WRG_MIX("lute.wrgMixes",25,true), URG_MIX("lute.urgMixes",26,true), WURG_MIX("lute.wurgMixes",27,true), BRG_MIX("lute.brgMixes",28,true), WBRG_MIX("lute.wbrgMixes",29,true), UBRG_MIX("lute.ubrgMixes",30,true);
        private final String label;private final int mask;private final boolean mixes;
        Color(String label,int mask) { this(label,mask,false); }
        Color(String label,int mask,boolean mixes) { this.label=label;this.mask=mask;this.mixes=mixes; }
        @Override public String toString() { return label.startsWith("lute.") ? NeoText.get(label) : label; }
        public int mask(){return mask;}
        public boolean includesMixes(){return mixes;}
        public static Color fromMask(int mask,boolean mixes){
            var exact=fromMask(mask);return mixes&&mask>0&&mask<31?valueOf(exact.name()+"_MIX"):exact;
        }
        public String selectionLabel(){return this==ANY?NeoText.get("lute.randomColor"):mixes?NeoText.get("lute.contains")+fromMask(mask):NeoText.get("lute.exactly")+this;}
        public boolean matchesMask(int actual){return this==ANY||(this==COLORLESS?actual==0:mixes?(actual&mask)==mask:actual==mask);}
        public static Color fromMask(int mask){
            for(var c:values())if(c.mask==mask&&!c.mixes)return c;
            throw new IllegalArgumentException(NeoText.get("lute.invalidReplacementColors"));
        }
        public boolean matches(PaperCard card) {
            int actual=card.getRules().getColor().getColor()&31;
            return matchesMask(actual);
        }
        // Previously saved trades used subset matching. Do not invalidate their journal.
        private boolean matchesHistorical(PaperCard card) {
            int actual=card.getRules().getColor().getColor()&31;
            return this==ANY || (this==COLORLESS ? actual==0 : (actual&mask)==mask);
        }
    }
    public record Trade(int awardsBefore, List<PaperCard> offered, List<PaperCard> receivedCards, Color color, int player, int round) {
        public Trade(int awardsBefore,List<PaperCard> offered,PaperCard received,Color color){
            this(awardsBefore,offered,List.of(received),color,0,0);
        }
        public Trade(int awardsBefore,List<PaperCard> offered,PaperCard received,Color color,int player,int round){
            this(awardsBefore,offered,List.of(received),color,player,round);
        }
        public Trade(int awardsBefore,List<PaperCard> offered,List<PaperCard> receivedCards,Color color){
            this(awardsBefore,offered,receivedCards,color,0,0);
        }
        public PaperCard received(){return receivedCards.get(0);}
        public Trade {
            offered=List.copyOf(offered); receivedCards=List.copyOf(receivedCards); Objects.requireNonNull(color);
            if(receivedCards.isEmpty()||receivedCards.size()>20)throw new IllegalArgumentException(NeoText.get("lute.invalidExchangePayout"));
            var tier=rarity(receivedCards.get(0));
            if(tier==null||receivedCards.stream().anyMatch(p->basic(p)||rarity(p)!=tier))throw new IllegalArgumentException(NeoText.get("lute.invalidReceivedRarity"));
            if(offered.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.emptyTrade"));
            if (awardsBefore < 0 || player<0 || player>31 || (player==0?round<0:round<1)) throw new IllegalArgumentException(NeoText.get("lute.invalidTradeAwardPosition"));
        }
    }
    static void validatePayout(LuteTradeConfig cfg,Trade trade){
        if(trade.receivedCards().size()!=cfg.payout(direction(trade)))throw new IllegalArgumentException(NeoText.get("lute.incorrectExchangePayout"));
    }
    static List<PaperCard> chooseBundle(LuteTradeConfig cfg,LutePools.Settings settings,String ownSet,
            List<PaperCard> remaining,List<PaperCard> offer,Color color,Direction direction,
            List<LutePools.Card<PaperCard>> catalog,Random rng,LuteSharedSupply.Availability stock,LuteReinforcementReserve.Budget protection){
        var working=new ArrayList<>(remaining);
        var result=new ArrayList<PaperCard>();
        for(int i=0;i<cfg.payout(direction);i++){
            var candidates=stock==null?catalog:stock.ordinaryCandidates(direction.target(rarity(offer.get(0))),protection);
            var card=choose(cfg,settings,ownSet,working,offer,color,direction,candidates,rng);
            if(stock!=null)stock.take(card);
            working.add(card);result.add(card);
        }
        if(stock!=null&&protection!=null)protection.validate(stock);
        return List.copyOf(result);
    }
    public static Direction direction(Trade trade){return Direction.between(rarity(trade.offered().get(0)),rarity(trade.received()));}
    public static LutePools.Rarity rarity(PaperCard card) { return LuteForgeCatalog.rarity(card.getRarity()); }
    public static boolean basic(PaperCard card) { return card.getRules().getType().isBasicLand(); }
    private static String name(PaperCard p) { return LuteAcquisitionRules.name(p); }
    static boolean permits(LuteTradeConfig config, int count) {
        return config.enabled() && count < LuteTradeConfig.MAX_EXCHANGES && (config.limit()==0 || count < config.limit());
    }
    static List<PaperCard> reduce(LuteTradeConfig cfg, int count, List<PaperCard> owned, List<PaperCard> offer, Color color) {
        return reduce(cfg,count,owned,offer,color,Direction.SAME);
    }
    static List<PaperCard> reduce(LuteTradeConfig cfg,int count,List<PaperCard> owned,List<PaperCard> offer,Color color,Direction direction){
        if (!permits(cfg,count)) throw new IllegalArgumentException(NeoText.get("lute.tradingDisabledOrTradeLimitReached"));
        int cost=cfg.cost(color,direction);
        if(cost==0||direction!=Direction.SAME&&color!=Color.ANY)throw new IllegalArgumentException(NeoText.get("lute.thisExchangeIsUnavailable"));
        if (offer.size()!=cost) throw new IllegalArgumentException(NeoText.get("lute.selectExactly")+cost+NeoText.get("lute.cards"));
        var r=rarity(offer.get(0));
        if (direction.target(r)==null) throw new IllegalArgumentException(NeoText.get("lute.noRarityInThatDirection"));
        var remaining=new ArrayList<>(owned);
        for (var p:offer) {
            if (basic(p) || rarity(p)!=r) throw new IllegalArgumentException(NeoText.get("lute.tradeOnlyNonbasicCardsOfOneRarity"));
            if (!remaining.remove(p)) throw new IllegalArgumentException(NeoText.get("lute.youDoNotOwnEveryOfferedCopy"));
        }
        return remaining;
    }
    private static boolean baseEligible(LuteTradeConfig cfg,LutePools.Settings settings,String ownSet,
            LutePools.Rarity r,Set<String> offeredNames,PaperCard card) {
        return !basic(card) && rarity(card)==r && LuteForgeCatalog.canPlay(card)
                && switch(cfg.scope()) {
                    case OWN_SET -> settings.ownSource(ownSet,card.getEdition());
                    case TOURNAMENT_SETS -> settings.sets().contains(card.getEdition());
                    case ALL_SETS -> true;
                }
                && !offeredNames.contains(name(card));
    }
    private static Set<String> offeredNames(List<PaperCard> offer) {
        var names=new HashSet<String>();
        offer.forEach(p->names.add(name(p)));
        return names;
    }
    static boolean eligible(LuteTradeConfig cfg, LutePools.Settings settings, String ownSet,
                            List<PaperCard> remaining, List<PaperCard> offer, Color color, PaperCard card) {
        return color.matches(card) && baseEligible(cfg,settings,ownSet,rarity(offer.get(0)),offeredNames(offer),card)
                && new LuteAcquisitionRules.OwnedNames(settings,remaining).canReceive(card);
    }
    static boolean eligibleCurrent(LuteTradeConfig cfg,LutePools.Settings settings,String ownSet,
                            List<PaperCard> remaining,List<PaperCard> offer,Color color,PaperCard card) {
        var direction=Direction.between(rarity(offer.get(0)),rarity(card));
        return (direction==Direction.SAME||color==Color.ANY)&&color.matches(card)
                &&baseEligible(cfg,settings,ownSet,rarity(card),offeredNames(offer),card)
                &&new LuteAcquisitionRules.OwnedNames(settings,remaining).canReceive(card);
    }
    /** Candidate scan for one fixed offer. Index owned and offered names
     * once, rather than rebuilding the same sets for every printing. */
    static java.util.function.Predicate<PaperCard> currentEligibility(
            LuteTradeConfig cfg,LutePools.Settings settings,String ownSet,
            List<PaperCard> remaining,List<PaperCard> offer,Color color) {
        var given=rarity(offer.get(0));
        var names=offeredNames(offer);
        var owned=new LuteAcquisitionRules.OwnedNames(settings,remaining);
        return card->{
            var r=rarity(card);
            var direction=Direction.between(given,r);
            return (direction==Direction.SAME||color==Color.ANY)&&color.matches(card)
                    &&baseEligible(cfg,settings,ownSet,r,names,card)&&owned.canReceive(card);
        };
    }
    /** Replay previously committed trades with their historical rules. A new
     * stricter policy must not render a legitimate old save unreadable. All
     * subsequent trades use the new automatic singleton rule in choose(). */
    static boolean eligibleHistorical(LuteTradeConfig cfg, LutePools.Settings settings, String ownSet,
                            List<PaperCard> remaining, List<PaperCard> offer, Color color, PaperCard card) {
        var r=rarity(card);
        var direction=Direction.between(rarity(offer.get(0)),r);
        return (direction==Direction.SAME||color==Color.ANY)&&color.matchesHistorical(card)&&baseEligible(cfg,settings,ownSet,r,offeredNames(offer),card)
                && !(cfg.preserveSingleton() && settings.rules().get(r).singleton()
                     && remaining.stream().anyMatch(p->name(p).equals(name(card))));
    }
    static PaperCard choose(LuteTradeConfig cfg, LutePools.Settings settings, String ownSet,
                            List<PaperCard> remaining,List<PaperCard> offer,Color color,
                            List<LutePools.Card<PaperCard>> catalog,Random rng) {
        return choose(cfg,settings,ownSet,remaining,offer,color,Direction.SAME,catalog,rng);
    }
    static PaperCard choose(LuteTradeConfig cfg,LutePools.Settings settings,String ownSet,List<PaperCard> remaining,List<PaperCard> offer,Color color,Direction direction,List<LutePools.Card<PaperCard>> catalog,Random rng){
        Map<String,List<PaperCard>> choices=new LinkedHashMap<>();
        var index=new LuteAcquisitionRules.OwnedNames(settings,remaining);
        var offered=offeredNames(offer);
        var r=direction.target(rarity(offer.get(0)));
        for(var c:catalog) {
            if(c.rarity()!=r || c.basicLand()
                    || (cfg.scope()==LuteRewardConfig.Scope.OWN_SET && !settings.ownSource(ownSet,c.set()))
                    || (cfg.scope()==LuteRewardConfig.Scope.TOURNAMENT_SETS && !settings.sets().contains(c.set()))) continue;
            if(color.matches(c.value())&&baseEligible(cfg,settings,ownSet,r,offered,c.value())&&index.canReceive(c.value()))
                choices.computeIfAbsent(c.name(), k -> new ArrayList<>()).add(c.value());
        }
        if(choices.isEmpty()) throw new IllegalArgumentException(color==Color.ANY?NeoText.get("lute.noEligibleCardForThisTradeNothing"):NeoText.get("lute.noEligibleCardMatchesThisColorSelection"));
        var bucket=new ArrayList<>(choices.values()).get(rng.nextInt(choices.size()));
        return bucket.get(rng.nextInt(bucket.size()));
    }
}
