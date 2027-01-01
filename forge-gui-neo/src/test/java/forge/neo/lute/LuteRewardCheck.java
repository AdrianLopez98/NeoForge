package forge.neo.lute;

import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteRewardCheck {
    private LuteRewardCheck() {}
    static void run(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog) {
        try {
            var opts = new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO2);
            var cfg = new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,2),
                    LuteRewardConfig.Scope.OWN_SET,true,LuteRewardConfig.values(1,3,5,10),
                    new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.FULL_CHANCE),
                    LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(0,0,0,100),
                    LuteRewardConfig.values(1,1,3,5));
            var session = new LutePracticeSession(LuteStartingEvent.create(settings,4,123,catalog),123,settings);
            session.startTournament(opts,cfg);
            var initial = session.players().stream().map(p -> p.startingPool()).toList();
            var mine = session.tournament().pending().stream().filter(m -> m.first()==0 || m.second()==0).findFirst().orElseThrow();
            var other = session.tournament().pending().stream().filter(m -> !m.equals(mine)).findFirst().orElseThrow();
            var loss = LuteTournament.Result.forfeit(mine,mine.first()==0?Outcome.SECOND:Outcome.FIRST);
            require(session.recordTournament(loss,catalog).isEmpty(),"wait for round completion");
            require(session.owned(0).size()==57,"no premature award");
            Path directory = Files.createTempDirectory("lute-reward-check");
            try {
                var store = new LuteSaveStore(directory);
                store.save(session);
                session = store.load().session();
                var draw = new LuteMatchSeries(Format.BO2); draw.game(Outcome.FIRST); draw.game(Outcome.SECOND);
                var earned = session.recordTournament(LuteTournament.Result.played(other,draw),catalog);
                require(earned.size()==4,"loser reinforcement, winner loot, both draws");
                var human = earned.stream().filter(a->a.player()==0).findFirst().orElseThrow();
                require(human.kind()==LuteRewardCards.Kind.REINFORCEMENT && human.cards().size()==19,"19 reinforcement cards");
                require(human.cards().stream().allMatch(c->c.getEdition().equals("FIN")&&!c.getRules().getType().isBasicLand()),"own set; no basics");
                require(session.owned(0).size()==76 && session.humanDeck().get(DeckSection.Sideboard).countAll()==76,"new cards enter human sideboard");
                require(session.players().get(0).startingPool().equals(initial.get(0)),"initial pool unchanged");
                for (int i=1;i<4;i++) {
                    require(session.owned(i).size()==62,"AI copied five cards");
                    require(session.players().get(i).deck().getMain().countAll()==40,"AI main rebuilt");
                    require(LutePracticeSession.ownershipProblem(session.owned(i),session.players().get(i).deck())==null,"AI deck exact ownership");
                }
                var names = new HashSet<String>();
                for (var c:session.owned(0)) if (c.getRarity()==forge.card.CardRarity.MythicRare || c.getRarity()==forge.card.CardRarity.Rare)
                    require(names.add(c.getName()),"singleton maintained across pack");
                for (var a:earned) if (a.kind()!=LuteRewardCards.Kind.REINFORCEMENT) {
                    int rival = a.match().first()==a.player()?a.match().second():a.match().first();
                    var source = new ArrayList<>(initial.get(rival));
                    for (var c:a.cards()) require(source.remove(c),"loot is a copy of exact opponent printing");
                }
                store.save(session);
                var restored = store.load().session();
                require(restored.rewards().equals(cfg) && restored.awards().equals(session.awards()),"reward config and ledger roundtrip");
                for (int i=0;i<4;i++) require(restored.owned(i).equals(session.owned(i)),"no reroll or lost ownership on restore");
                try { restored.recordTournament(loss,catalog); throw new AssertionError("duplicate result accepted"); }
                catch (IllegalArgumentException expected) { require(restored.owned(0).size()==76,"duplicate award refused"); }
                // Force an absent mythic to fall back to commons, at their configured quantity.
                var fallback = new LuteRewardConfig(false,false,cfg.recovery(),cfg.scope(),false,cfg.reinforcementAmounts(),
                        cfg.victory(),cfg.lootSource(),LuteRewardConfig.values(100,0,0,0),cfg.lootAmounts());
                var commons = initial.get(1).stream().filter(p->p.getRarity()==forge.card.CardRarity.Common).limit(3).toList();
                var copied = LuteRewardCards.loot(fallback,settings,List.of(),commons,new Random(1));
                require(copied.size()==3 && commons.containsAll(copied),"fallback to lower rarity and available copies");
                var uncommonRoll = new LuteRewardConfig(false,false,cfg.recovery(),cfg.scope(),false,cfg.reinforcementAmounts(),
                        cfg.victory(),cfg.lootSource(),LuteRewardConfig.values(0,0,100,0),cfg.lootAmounts());
                var uniqueCommons = new LinkedHashMap<String,PaperCard>();
                var uniqueUncommons = new LinkedHashMap<String,PaperCard>();
                for(var entry:catalog) if(!entry.basicLand()){
                    if(entry.rarity()==LutePools.Rarity.COMMON)uniqueCommons.putIfAbsent(entry.name(),entry.value());
                    if(entry.rarity()==LutePools.Rarity.UNCOMMON)uniqueUncommons.putIfAbsent(entry.name(),entry.value());
                }
                var fiveCommons=uniqueCommons.values().stream().limit(5).toList();
                var twoUncommons=uniqueUncommons.values().stream().limit(2).toList();
                require(fiveCommons.size()==5&&twoUncommons.size()==2,"real uncommon and common fixtures");
                var mixed=new ArrayList<>(fiveCommons);mixed.addAll(twoUncommons);
                require(new HashSet<>(LuteRewardCards.loot(uncommonRoll,settings,List.of(),fiveCommons,new Random(2))).equals(new HashSet<>(fiveCommons)),
                        "uncommon roll with no uncommons falls to five configured commons");
                require(LuteRewardCards.loot(uncommonRoll,settings,List.of(),mixed,new Random(3)).size()==2,
                        "partial uncommon roll awards only available two uncommons without extra commons");
                var singletonRules=new EnumMap<LutePools.Rarity,LutePools.Rule>(LutePools.Rarity.class);
                settings.rules().forEach((r,rule)->singletonRules.put(r,new LutePools.Rule(rule.quantity(),true)));
                var singleton=new LutePools.Settings(settings.sets(),settings.distribution(),settings.humanSet(),singletonRules,settings.excludeBasicLands(),settings.deckSize());
                require(new HashSet<>(LuteRewardCards.loot(uncommonRoll,singleton,twoUncommons,mixed,new Random(4))).equals(new HashSet<>(fiveCommons)),
                        "all opponent uncommons owned under singleton: fall back to unowned commons");
                require(LuteRewardCards.loot(uncommonRoll,singleton,mixed,mixed,new Random(5)).isEmpty(),
                        "no eligible loot at any lower rarity under singleton: no cards");
                require(LuteRewardCards.loot(uncommonRoll,settings,twoUncommons,mixed,new Random(6)).size()==2,
                        "owned uncommons remain eligible with singleton off");
                System.out.println("LUTE REAL REWARD CHECK PASS: 19 reinforcement cards, 3 x 5 copied AI cards, round transaction and save replay");
            } finally {
                try(var paths=Files.walk(directory)) { for (var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); }
            }
        } catch(Exception ex) { throw new IllegalStateException("Reward check failed",ex); }
    }
    private static void require(boolean ok,String label) {
        if (!ok) throw new AssertionError(label);
        System.out.println("[LUTE REWARD OK] "+label);
    }
}
