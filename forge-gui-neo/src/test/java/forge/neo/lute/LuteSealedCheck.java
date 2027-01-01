package forge.neo.lute;

import java.nio.file.*;
import java.util.*;

/** Real installed booster generator and exact save/preset roundtrip. */
final class LuteSealedCheck {
    private static void check(boolean valid,String label){
        if(!valid)throw new AssertionError(label);
        System.out.println("[LUTE SEALED OK] "+label);
    }
    static void run(){
        Path dir=null;
        try{
            var sets=List.of("FRA","FIN");
            var packs=Map.of("FRA",3,"FIN",3);
            var pool=LuteSealedPool.settings(sets,packs,40);
            var roster=LuteStartingEvent.create(pool,4,413L);
            check(roster.size()==4&&pool.packCount()==6,"Six actual boosters per seat");
            for(var p:roster){
                LuteSealedPool.validateOpening(pool,p.startingPool());
                check(p.startingPool().stream().anyMatch(c->c.getEdition().equals("FRA"))&&p.startingPool().stream().anyMatch(c->c.getEdition().equals("FIN")),"Mixed pack cards in seat "+p.id());
                check(p.id()==0?p.deck().getMain().countAll()==0:p.deck().getMain().countAll()==40,"Correct deck size seat "+p.id());
                check(LutePracticeSession.ownershipProblem(p.startingPool(),p.deck())==null,"Exact deck ownership seat "+p.id());
            }
            check(roster.stream().map(LuteStartingEvent.Participant::startingPool).distinct().count()==4,"Independent packs, not cached repeated product");
            check(pool.ownSource("FRA","FIN")&&!pool.ownSource("FRA","M20"),"Own-set acquisition uses both booster sets");
            var session=new LutePracticeSession(roster,413L,pool);
            var tournament=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,2), LuteRewardConfig.Scope.OWN_SET,false,
                    LuteRewardConfig.values(0,0,0,2),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,1));
            session.configureSeries(LuteSeries.Mode.CAREER);
            session.startTournament(tournament,rewards);
            dir=Files.createTempDirectory("lute-sealed-");
            var store=new LuteSaveStore(dir);
            store.save(session);
            var saved=Files.readAllBytes(dir.resolve("practice.lute"));
            check(java.nio.ByteBuffer.wrap(saved).getInt(4)==25,"V25 tagged wrapper");
            var loaded=store.load().session();
            check(loaded.settings().equals(pool)&&loaded.tournament().snapshot().equals(session.tournament().snapshot()),"Exact V25 settings and tournament");
            for(var p:roster)check(loaded.owned(p.id()).equals(p.startingPool()),"No reopened boosters: exact owned printings seat "+p.id());
            var presetStore=new LutePresetStore(dir.resolve("presets"));
            var options=LuteEventOptions.from(session);
            presetStore.remember(options);
            check(presetStore.last().options().equals(options),"V17 preset restores exact pack mix");
            var humanDeck=LuteStartingEvent.aiDeck(0,sets.get(0),loaded.owned(0),40);
            loaded.restoreHumanDeck(humanDeck);
            var catalog=LuteForgeCatalog.cards(sets);
            while(!loaded.tournament().finished()){
                var round=loaded.tournament().round().number();
                for(var m:List.copyOf(loaded.tournament().pending())){
                    int winner=m.first()==0||m.second()==0?(round==2?(m.first()==0?m.second():m.first()):0):m.first();
                    var match=new LuteMatchSeries(LuteMatchSeries.Format.BO1);
                    match.game(winner==m.first()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND);
                    loaded.recordTournament(LuteTournament.Result.played(m,match),catalog);
                }
                store.save(loaded);
                loaded=store.load().session();
            }
            check(loaded.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT)&&loaded.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.VICTORY_LOOT),"Sealed receives normal victory and recovery rewards");
            var next=loaded.continueSeries(java.util.UUID.randomUUID().toString());
            check(next.series().number()==2&&next.settings().equals(pool)&&next.players().stream().allMatch(p->p.startingPool().equals(next.owned(p.id()))),"Career successor retains actual cards and pack mix without reopening");
            for(var participant:loaded.players())check(next.owned(participant.id()).equals(loaded.owned(participant.id())),"Career exact held cards seat "+participant.id());
            var successorStore=new LuteSaveStore(dir.resolve("successor"));successorStore.save(next);
            check(successorStore.load().session().settings().equals(pool),"Career successor loaded with V25");
            var plain=LuteSealedPool.settings(List.of("M20"),Map.of("M20",6),40);
            var practice=new LutePracticeSession(LuteStartingEvent.create(plain,4,51L),51L,plain);
            var practiceStore=new LuteSaveStore(dir.resolve("practice"));
            practiceStore.save(practice);
            check(practiceStore.load().session().settings().equals(plain),"Independent Sealed practice also restores");
            try{
                LuteSealedPool.settings(List.of("FIN"),Map.of("FIN",25),40);
                throw new AssertionError("Accepted excessive booster quantity");
            }catch(IllegalArgumentException expected){check(true,"Excessive booster quantity rejected");}
            try{
                LuteSealedPool.open(LuteSealedPool.settings(List.of("FIC"),Map.of("FIC",6),40));
                throw new AssertionError("Accepted non-booster edition");
            }catch(IllegalArgumentException expected){check(true,"No booster template rejected");}
            System.out.println("LUTE SEALED CHECK PASS");
        }catch(Exception e){throw new IllegalStateException("LUTE Sealed test",e);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}catch(Exception ignored){}}
    }
}
