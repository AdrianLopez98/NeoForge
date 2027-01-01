package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteRecyclingCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE RECYCLE OK] "+label);
    }
    private static int unused(LutePracticeSession s){return s.sharedRemaining().values().stream().mapToInt(Integer::intValue).sum();}
    private static LutePracticeSession create(Settings base,List<Card<PaperCard>> catalog,
            LuteTournament.Settings t,LuteSeries.Mode mode,boolean ante,boolean recycling){
        long seed=2734;
        var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.humanSet(),base.rules(),true,40);
        var stock=LuteSharedSupply.create(settings,2,catalog);
        var s=new LutePracticeSession(LuteStartingEvent.createShared(settings,4,seed,stock),seed,settings);
        s.configureShared(stock);s.configureSeries(mode);s.configureRecycling(recycling);
        if(ante)s.configureCollectionLimit(new LuteCollectionLimit(57));
        var cfg=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                LuteRewardConfig.values(1,3,5,10),new LuteRewardPolicy.Victory(ante,true,1,LuteRewardPolicy.DrawPrize.NONE),
                ante?LuteRewardConfig.LootSource.ANTE_COLLECTION_FIRST:LuteRewardConfig.LootSource.ENTIRE_POOL,
                LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2));
        s.startTournament(t,cfg);
        s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
        s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),40));
        s.createDeck("Alternative");s.switchDeck("Deck 1");
        return s;
    }
    private static LuteTournament.Result result(LuteTournament.Match m,boolean humanWins){
        return LuteTournament.Result.forfeit(m,m.first()==0?(humanWins?Outcome.FIRST:Outcome.SECOND)
                :m.second()==0?(humanWins?Outcome.SECOND:Outcome.FIRST):Outcome.FIRST);
    }
    private static void finish(LutePracticeSession s,List<Card<PaperCard>> catalog,boolean humanWins){
        for(int n=0;!s.tournament().finished()&&n<100;n++){
            var m=s.tournament().pending().get(0);s.recordTournament(result(m,humanWins),catalog);
        }
        check(s.tournament().finished(),"Tournament settled");
    }
    private static LutePracticeSession reload(LutePracticeSession s,Path path)throws Exception{
        var store=new LuteSaveStore(path);store.save(s);
        var restored=store.load().session();
        check(restored.recycled().equals(s.recycled())&&restored.sharedRemaining().equals(s.sharedRemaining()),"Exact returned cards and reserve restored");
        for(int i=0;i<s.players().size();i++)
            check(restored.owned(i).equals(s.owned(i)),"Exact holdings restored for seat "+i);
        return restored;
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-recycle");
            var single=new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,4,1,0,0,Format.BO1);
            var s=create(base,catalog,single,LuteSeries.Mode.STANDALONE,false,true);
            int initial=unused(s);
            var mine=s.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
            var other=s.tournament().pending().stream().filter(m->!m.equals(mine)).findFirst().orElseThrow();
            var original=s.owned(0);
            s.recordTournament(result(mine,false),catalog);
            check(s.recycled().isEmpty()&&unused(s)==initial,"Pending round never returns cards early");
            s=reload(s,dir.resolve("pending"));
            s.recordTournament(result(other,false),catalog);
            check(s.recycled().size()==2&&unused(s)==initial+114,"Both eliminated collections returned at settlement");
            check(s.recycled().stream().filter(r->r.player()==0).findFirst().orElseThrow().cards().equals(original),"Human return contains exact original copies");
            check(!s.canTrade()&&s.deckProblem().contains("Eliminated")&&s.deckNames().stream().map(s::deck).allMatch(d->d.getMain().countAll()==0),"Returned human builds cleared and trading blocked");
            s=reload(s,dir.resolve("first-round"));
            finish(s,catalog,false);
            check(s.recycled().size()==3&&unused(s)==initial+171,"Only champion retains holdings");
            s=reload(s,dir.resolve("final"));
            var preset=new LutePresetStore(dir);preset.remember(LuteEventOptions.from(s));
            check(preset.last().options().recycleEliminated(),"Setup preset remembers recycling");
            var v=java.nio.ByteBuffer.wrap(Files.readAllBytes(dir.resolve("final/practice.lute"))).getInt(4);
            check(v==14,"Recycle saves use version 14");

            var ante=create(base,catalog,single,LuteSeries.Mode.STANDALONE,true,true);
            int start=unused(ante);
            for(var m:List.copyOf(ante.tournament().pending()))ante.recordTournament(result(m,true),catalog);
            check(ante.recycled().size()==2&&ante.recycled().stream().allMatch(r->r.cards().size()==55),"Ante award transfers before loser returns remainder");
            check(ante.collectionExcess(0)==2&&ante.discards().size()==1&&unused(ante)==start+112,"AI cap and recycling both settle; human excess retained");
            ante=reload(ante,dir.resolve("ante-cap"));
            ante.discard(ante.owned(0).stream().filter(LuteCollectionLimit::spell).limit(2).toList());
            check(ante.collectionExcess(0)==0,"Human discard after return commits separately");
            ante=reload(ante,dir.resolve("ante-cap-discard"));
            finish(ante,catalog,true);reload(ante,dir.resolve("ante-final"));

            for(var mode:List.of(LuteSeries.Mode.CAREER,LuteSeries.Mode.IRONMAN)){
                var ongoing=create(base,catalog,single,mode,false,true);
                finish(ongoing,catalog,true);
                check(ongoing.recycled().isEmpty()&&ongoing.canContinueSeries(),mode+" keeps all rivals");
                ongoing=reload(ongoing,dir.resolve(mode.name()));
                var next=ongoing.continueSeries(UUID.randomUUID().toString());
                check(next.recycleEliminated()&&next.sharedRemaining().equals(ongoing.sharedRemaining()),mode+" successor carries exact stock and option");
            }
            var iron=create(base,catalog,single,LuteSeries.Mode.IRONMAN,false,true);
            LuteSeriesCheck.finishEliminationPlace(iron,catalog,4);
            check(iron.recycled().size()==3&&!iron.canContinueSeries(),"Failed Ironman returns loss-limit collections at the end");
            reload(iron,dir.resolve("failed-ironman"));
            var bronze=create(base,catalog,single,LuteSeries.Mode.IRONMAN,false,true);
            LuteSeriesCheck.finishEliminationPlace(bronze,catalog,3);
            check(bronze.recycled().isEmpty()&&bronze.canContinueSeries(),"Bronze Ironman retains all rival collections");
            bronze=reload(bronze,dir.resolve("bronze-ironman"));
            check(bronze.canContinueSeries(),"Bronze Ironman remains qualified after restart");
            var league=create(base,catalog,new LuteTournament.Settings(LuteTournament.Format.ROUND_ROBIN,4,0,0,3,Format.BO1),LuteSeries.Mode.STANDALONE,false,true);
            finish(league,catalog,false);
            check(league.recycled().isEmpty(),"Completed Round Robin never counts as elimination");
            var doubleElimination=create(base,catalog,new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,4,2,0,0,Format.BO1),LuteSeries.Mode.STANDALONE,false,true);
            for(var m:List.copyOf(doubleElimination.tournament().pending()))doubleElimination.recordTournament(result(m,false),catalog);
            check(doubleElimination.recycled().isEmpty(),"First double-elimination loss keeps the collection");
            finish(doubleElimination,catalog,false);reload(doubleElimination,dir.resolve("double-final"));
            var swiss=create(base,catalog,new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,1,3,Format.BO1),LuteSeries.Mode.STANDALONE,false,true);
            finish(swiss,catalog,true);check(swiss.recycled().isEmpty(),"Swiss win-limit retirement does not count as elimination");
            var swissLoss=create(base,catalog,new LuteTournament.Settings(LuteTournament.Format.SWISS,4,1,0,3,Format.BO1),LuteSeries.Mode.STANDALONE,false,true);
            for(var m:List.copyOf(swissLoss.tournament().pending()))swissLoss.recordTournament(result(m,true),catalog);
            check(swissLoss.recycled().size()==2&&!swissLoss.collectionReturned(0),"Swiss loss-limit elimination returns only the losers");
            var offered=swissLoss.owned(0).stream().filter(c->LuteTradeCards.rarity(c)==Rarity.COMMON).limit(2).toList();
            swissLoss.trade(offered,LuteTradeCards.Color.ANY,catalog);
            swissLoss=reload(swissLoss,dir.resolve("swiss-loss-trade"));
            finish(swissLoss,catalog,true);
            reload(swissLoss,dir.resolve("swiss-loss-final"));
            try{
                LuteEliminationRecycling.validateSchedule(swissLoss.tournament(),null,List.of(),swissLoss.awards());
                throw new AssertionError("Missing returns accepted");
            }catch(IllegalArgumentException expected){check(true,"Missing returns are rejected");}
            var disabled=create(base,catalog,single,LuteSeries.Mode.STANDALONE,false,false);
            finish(disabled,catalog,false);check(disabled.recycled().isEmpty()&&unused(disabled)==initial,"Opt-out keeps eliminated collections");
            System.out.println("LUTE ELIMINATION RECYCLING CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Recycling check failed",ex);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}catch(Exception ignored){}}
    }
}
