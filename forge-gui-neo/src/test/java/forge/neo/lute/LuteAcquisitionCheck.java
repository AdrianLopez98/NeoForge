package forge.neo.lute;

import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Forced candidate sets make exclusions deterministic rather than hoping a
 * randomly selected replacement happens not to be a duplicate. */
final class LuteAcquisitionCheck {
    private LuteAcquisitionCheck(){}
    private static int checks;
    private static void require(boolean ok,String what) {
        if(!ok) throw new AssertionError(what);
        checks++;
        System.out.println("[LUTE ACQUISITION OK] "+what);
    }
    private static LutePools.Settings singletonSettings(LutePools.Settings old,Rarity... protectedRarities) {
        var rules=new EnumMap<Rarity,LutePools.Rule>(Rarity.class);
        var enabled=Set.of(protectedRarities);
        old.rules().forEach((r,rule)->rules.put(r,new LutePools.Rule(rule.quantity(),enabled.contains(r))));
        return new LutePools.Settings(old.sets(),old.distribution(),old.humanSet(),rules,old.excludeBasicLands(),old.deckSize());
    }
    private static LutePools.Card<PaperCard> wrap(PaperCard p) {
        return new LutePools.Card<>(LuteAcquisitionRules.name(p),p.getEdition(),LuteTradeCards.rarity(p),LuteTradeCards.basic(p),p);
    }
    private static LuteRewardConfig config(Rarity r) {
        var quantities = new EnumMap<Rarity,Integer>(Rarity.class);
        var chances = new EnumMap<Rarity,Integer>(Rarity.class);
        for(var rarity:Rarity.values()) { quantities.put(rarity,rarity==r?3:0); chances.put(rarity,rarity==r?100:0); }
        return new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.ALL_SETS,false,
                quantities,new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.FULL_CHANCE),
                LuteRewardConfig.LootSource.ENTIRE_POOL,chances,quantities);
    }
    static void run(LutePools.Settings base,List<LutePools.Card<PaperCard>> catalog) {
        checks=0;
        var uniqueRares=new LinkedHashMap<String,PaperCard>();
        catalog.stream().filter(c->c.rarity()==Rarity.RARE&&!c.basicLand()&&c.set().equals("FIN"))
                .forEach(c->uniqueRares.putIfAbsent(c.name(),c.value()));
        var sample=new ArrayList<>(uniqueRares.values());
        require(sample.size()>=5,"real rare fixture available");
        PaperCard a=sample.get(0),b=sample.get(1),c=sample.get(2),d=sample.get(3),e=sample.get(4);
        var protectedRares=singletonSettings(base,Rarity.RARE);
        var nonSingleton=singletonSettings(base);
        var cfg=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.ALL_SETS,false);
        var offer=List.of(a,b);
        var remaining=LuteTradeCards.reduce(cfg,0,List.of(a,b,c),offer,LuteTradeCards.Color.ANY);
        require(!LuteTradeCards.eligible(cfg,nonSingleton,"FIN",remaining,offer,LuteTradeCards.Color.ANY,a)
                &&!LuteTradeCards.eligible(cfg,nonSingleton,"FIN",remaining,offer,LuteTradeCards.Color.ANY,b),"offered names blocked even with Singleton off");
        require(!LuteTradeCards.eligible(cfg,protectedRares,"FIN",remaining,offer,LuteTradeCards.Color.ANY,c),"owned rare blocked despite old preserve flag off");
        require(LuteTradeCards.eligible(cfg,nonSingleton,"FIN",remaining,offer,LuteTradeCards.Color.ANY,c),"non-singleton trade can receive an unoffered owned name");
        require(LuteTradeCards.eligibleHistorical(cfg,protectedRares,"FIN",remaining,offer,LuteTradeCards.Color.ANY,c),"historic trade with old opt-out remains readable");
        var restricted=List.of(wrap(a),wrap(b),wrap(c));
        try { LuteTradeCards.choose(cfg,protectedRares,"FIN",remaining,offer,LuteTradeCards.Color.ANY,restricted,new Random(1));
            throw new AssertionError("Only forbidden cards were accepted");
        } catch(IllegalArgumentException expected) { require(remaining.equals(List.of(c)),"empty trade candidates refuse without spending"); }
        var possible=new ArrayList<>(restricted);possible.add(wrap(d));
        require(LuteTradeCards.choose(cfg,protectedRares,"FIN",remaining,offer,LuteTradeCards.Color.ANY,possible,new Random(2)).equals(d),
                "trade cannot return offered or retained owned names");
        var colors=Arrays.stream(LuteTradeCards.Color.values()).filter(x->x!=LuteTradeCards.Color.ANY && x.matches(d)).toList();
        if(!colors.isEmpty()) {
            var color=colors.get(0);var colorOffer=List.of(a,b,e);
            require(LuteTradeCards.choose(cfg,protectedRares,"FIN",remaining,colorOffer,color,possible,new Random(3)).equals(d),"color trade applies identical exclusion");
        }

        var reward=config(Rarity.RARE);
        var rewardPool=List.of(wrap(c),wrap(d),wrap(d));
        var reinforcement=LuteRewardCards.reinforcements(reward,protectedRares,"FIN",List.of(c),rewardPool,new Random(4));
        require(reinforcement.equals(List.of(d)),"singleton reinforcement blocks owned and repeated batch names");
        require(LuteRewardCards.reinforcements(reward,nonSingleton,"FIN",List.of(c),List.of(wrap(c)),new Random(5)).equals(List.of(c,c,c)),
                "non-singleton reinforcement may repeat cards");
        var loot=LuteRewardCards.loot(reward,protectedRares,List.of(c),List.of(c,d,d),new Random(6));
        require(loot.equals(List.of(d)),"singleton loot copies only unowned name once");
        require(LuteRewardCards.loot(reward,protectedRares,List.of(c),List.of(c,c),new Random(7)).isEmpty(),"exhausted singleton loot awards nothing");
        require(LuteRewardCards.loot(reward,nonSingleton,List.of(c),List.of(c,c),new Random(8)).size()==2,"non-singleton loot copies available repeated names");

        // Find a real rarity-shifted reprint from the installed card database.
        Map<String,PaperCard> seen=new HashMap<>();
        PaperCard first=null,second=null;
        for(PaperCard p:FModel.getMagicDb().getCommonCards().getAllCards()) {
            if(LuteTradeCards.basic(p)||LuteTradeCards.rarity(p)==null||!LuteForgeCatalog.canPlay(p))continue;
            var q=seen.putIfAbsent(LuteAcquisitionRules.name(p),p);
            if(q!=null&&LuteTradeCards.rarity(q)!=LuteTradeCards.rarity(p)) {first=q;second=p;break;}
        }
        require(first!=null,"real rarity-shift reprint fixture available");
        var protectOld=singletonSettings(base,LuteTradeCards.rarity(first));
        var protectNew=singletonSettings(base,LuteTradeCards.rarity(second));
        require(!new LuteAcquisitionRules.OwnedNames(protectOld,List.of(first)).canReceive(second),"owned protected printing blocks incoming different-rarity reprint");
        require(!new LuteAcquisitionRules.OwnedNames(protectNew,List.of(first)).canReceive(second),"incoming protected rarity checks all owned printings");
        require(new LuteAcquisitionRules.OwnedNames(nonSingleton,List.of(first)).canReceive(second),"both unrestricted rarities may duplicate");
        var shiftReward=config(LuteTradeCards.rarity(second));
        require(LuteRewardCards.reinforcements(shiftReward,protectOld,first.getEdition(),List.of(first),List.of(wrap(second)),new Random(9)).isEmpty(),
                "reinforcement cannot evade singleton using another rarity");
        require(LuteRewardCards.loot(shiftReward,protectOld,List.of(first),List.of(second),new Random(10)).isEmpty(),
                "loot cannot evade singleton using another rarity");
        System.out.println("LUTE ACQUISITION PASS: "+checks+" forced candidate checks");
    }
}
