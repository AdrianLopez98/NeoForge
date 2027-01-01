package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.deck.DeckEditor;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LuteMatchSeries.*;
import static forge.neo.lute.LutePools.Rarity;

final class LuteDeckLootCheck {
    private LuteDeckLootCheck() {}
    static void run(LutePools.Settings defaults,List<LutePools.Card<PaperCard>> catalog) {
        Path dir=null;
        try {
            dir=Files.createTempDirectory("lute-deck-loot");
            var store=new LuteSaveStore(dir);
            for(int size:new int[]{45,60,80,100}) {
                var rules=size>60?Map.of(Rarity.MYTHIC,new LutePools.Rule(3,true),Rarity.RARE,new LutePools.Rule(9,true),
                        Rarity.UNCOMMON,new LutePools.Rule(30,false),Rarity.COMMON,new LutePools.Rule(65,false)):defaults.rules();
                var settings=new LutePools.Settings(defaults.sets(),defaults.distribution(),defaults.humanSet(),rules,true,size);
                var s=new LutePracticeSession(LuteStartingEvent.create(settings,4,451+size,catalog),451+size,settings);
                for(var p:s.players().subList(1,4)) {
                    require(p.deck().getMain().countAll()==size,"AI exact "+size);
                    require(LutePracticeSession.ownershipProblem(s.owned(p.id()),p.deck())==null,"AI owns every "+size+"-card deck pick");
                    require(p.deck().getMain().countAll(c->c.getRules().getType().isLand())==size-LuteDeckBuilder.nonlandTarget(size),"scaled land count "+size);
                }
                var ed=DeckEditor.copyOf(s.editorContext(),s.humanDeck());
                require(ed.mainTarget()==size,"editor target "+size);
                var oldMain=new Deck(s.humanDeck());
                var auto=s.editorContext().autoBuild(s.owned(0));
                require(auto!=null&&auto.countAll()==size,"human auto build "+size);
                var main=oldMain.getMain(); main.add(auto.toFlatList());
                var side=oldMain.get(DeckSection.Sideboard);
                for(var p:auto.toFlatList()) if(!LuteTradeCards.basic(p)) side.remove(p);
                s.restoreHumanDeck(oldMain);
                require(s.deckProblem()==null,"legal custom main "+size);
                var reduced=new Deck(s.humanDeck());
                var remove=reduced.getMain().toFlatList().get(0);
                reduced.getMain().remove(remove);
                if(!LuteTradeCards.basic(remove)) reduced.getOrCreate(DeckSection.Sideboard).add(remove);
                s.restoreHumanDeck(reduced);
                require(s.deckProblem()!=null&&s.deckProblem().contains(Integer.toString(size)),"undersized deck blocked "+size);
                s.restoreHumanDeck(oldMain);
                store.save(s);
                var restored=store.load().session();
                require(restored.settings().deckSize()==size&&restored.deckProblem()==null,"custom deck saved "+size);
            }
            require(LuteDeckBuilder.build(List.of(catalog.get(0).value()),"FIN",60)==null,"undersized pool refused");
            var session=new LutePracticeSession(LuteStartingEvent.create(defaults,4,1234,catalog),1234,defaults);
            var opts=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO2);
            var config=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),
                    LuteRewardConfig.Scope.OWN_SET,false,LuteRewardConfig.values(1,3,5,10),
                    new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.MAIN_DECK,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(1,1,3,5));
            session.startTournament(opts,config);
            session.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.OWN_SET,false));
            var commons=session.owned(0).stream().filter(p->LuteTradeCards.rarity(p)==Rarity.COMMON&&!LuteTradeCards.basic(p)).toList();
            var played=commons.get(0);
            var offered=List.of(played,commons.stream().filter(p->!p.getName().equals(played.getName())).findFirst().orElseThrow());
            var finalMain=new Deck("Final sideboard configuration");
            finalMain.getMain().add(played); // fixture: only eligible loot is this exact card
            var mine=session.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
            int rival=mine.first()==0?mine.second():mine.first();
            var other=session.tournament().pending().stream().filter(m->!m.equals(mine)).findFirst().orElseThrow();
            var ai=session.players().get(rival).deck();
            var frozen=session.freezeLoot(mine,mine.first()==0?finalMain:ai,mine.first()==0?ai:finalMain);
            var loss=LuteTournament.Result.forfeit(mine,mine.first()==0?Outcome.SECOND:Outcome.FIRST);
            require(session.recordTournament(loss,catalog,frozen).isEmpty(),"round still pending");
            require(session.pendingLoot().get(0).source(0).equals(List.of(played)),"uses supplied final played main, not saved editor deck");
            session.trade(offered,LuteTradeCards.Color.ANY,catalog);
            require(session.pendingLoot().get(0).source(0).equals(List.of(played)),"trading does not rewrite played deck");
            store.save(session);
            session=store.load().session();
            require(session.pendingLoot().get(0).equals(frozen),"match source survived restart and trade");
            var draw=new LuteMatchSeries(Format.BO2); draw.game(Outcome.FIRST);draw.game(Outcome.SECOND);
            var earned=session.recordTournament(LuteTournament.Result.played(other,draw),catalog);
            var award=earned.stream().filter(a->a.player()==rival).findFirst().orElseThrow();
            require(award.cards().equals(List.of(played)),"AI receives exact copied played card even after human trade");
            require(session.pendingLoot().isEmpty(),"resolved source snapshots released");
            store.save(session);
            require(store.load().session().awards().equals(session.awards()),"resolved loot persisted");
            System.out.println("LUTE DECK SIZE AND MATCH SNAPSHOT CHECK PASS");
        } catch(Exception e) {throw new IllegalStateException("Deck/loot check failed",e);}
        finally {if(dir!=null) try(var paths=Files.walk(dir)) {for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);} catch(Exception ignored) {}}
    }
    private static void require(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);
        System.out.println("[LUTE SIZE/LOOT OK] "+label);
    }
}
