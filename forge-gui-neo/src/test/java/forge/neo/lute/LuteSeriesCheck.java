package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** Real-card save/restart, optional progression and durable history tests. */
final class LuteSeriesCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE SERIES OK] "+label);
    }
    private interface Attempt{void run()throws Exception;}
    private static void refuse(Attempt call,String label)throws Exception{
        try{call.run();}catch(java.io.IOException|IllegalArgumentException|IllegalStateException expected){check(true,label);return;}
        throw new AssertionError(label);
    }
    private static Map<PaperCard,Integer> counts(List<PaperCard> cards){
        var out=new HashMap<PaperCard,Integer>();cards.forEach(c->out.merge(c,1,Integer::sum));return out;
    }
    private static boolean sameDeck(Deck a,Deck b){
        return a.getName().equals(b.getName())&&Objects.equals(Objects.toString(a.getComment(),""),Objects.toString(b.getComment(),""))
                &&Objects.equals(a.getSleeveArtKey(),b.getSleeveArtKey())&&a.getSleeveArtOffset()==b.getSleeveArtOffset()
                &&counts(a.getMain().toFlatList()).equals(counts(b.getMain().toFlatList()))
                &&counts(a.getOrCreate(DeckSection.Sideboard).toFlatList()).equals(counts(b.getOrCreate(DeckSection.Sideboard).toFlatList()));
    }
    private static LutePracticeSession event(LutePools.Settings pool,List<LutePools.Card<PaperCard>> catalog,
            long seed,LuteSeries.Mode mode,LuteTournament.Format format){
        return event(pool,catalog,seed,mode,format,4,mode==LuteSeries.Mode.IRONMAN?3:0);
    }
    private static LutePracticeSession event(LutePools.Settings pool,List<LutePools.Card<PaperCard>> catalog,
            long seed,LuteSeries.Mode mode,LuteTournament.Format format,int players,int qualifyingPlaces){
        var s=new LutePracticeSession(LuteStartingEvent.create(pool,players,seed,catalog),seed,pool);
        s.configureSeries(mode,qualifyingPlaces);
        var t=new LuteTournament.Settings(format,players,format==LuteTournament.Format.ELIMINATION?1:0,0,format==LuteTournament.Format.ELIMINATION?0:3,LuteMatchSeries.Format.BO1);
        var recovery=mode.ongoing()?new LuteRewardPolicy.Recovery(1,1):new LuteRewardPolicy.Recovery(1,0);
        s.startTournament(t,new LuteRewardConfig(mode.ongoing(),true,recovery,
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(0,0,0,1),
                new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2)));
        s.configureTrading(new LuteTradeConfig(true,2,3,2,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
        s.configureAiProfiles(List.of("Default","Hard"));
        return s;
    }
    private static void finish(LutePracticeSession s,List<LutePools.Card<PaperCard>> catalog,boolean humanWins){
        while(!s.tournament().finished()){
            var m=s.tournament().pending().get(0);
            var winner=m.first()==0?(humanWins?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND)
                    :m.second()==0?(humanWins?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST):LuteMatchSeries.Outcome.FIRST;
            var series=new LuteMatchSeries(s.tournament().settings().matchFormat());series.game(winner);
            s.recordTournament(LuteTournament.Result.played(m,series),catalog);
        }
        check(s.tournament().champions().contains(0)==humanWins,"fixture tournament champion correctness");
    }
    /** Four-seat single elimination: a human semifinal loss places third
     * if that opponent wins the final and fourth if they lose it. */
    static void finishEliminationPlace(LutePracticeSession s,List<LutePools.Card<PaperCard>> catalog,int place){
        int opponent=-1;
        while(!s.tournament().finished()){
            var m=s.tournament().pending().get(0);
            int winner;
            if(m.first()==0||m.second()==0){
                if(m.round()==1)opponent=m.first()==0?m.second():m.first();
                winner=place==1||place==2&&m.round()==1?0:m.first()==0?m.second():m.first();
            }else if(m.round()==2&&place>=3){
                winner=place==3?opponent:m.first()==opponent?m.second():m.first();
            }else winner=m.first();
            var series=new LuteMatchSeries(s.tournament().settings().matchFormat());
            series.game(winner==m.first()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND);
            s.recordTournament(LuteTournament.Result.played(m,series),catalog);
        }
        check(s.tournament().finalPlace(0)==place,"exact elimination placement "+place);
    }
    private static void checkFormatPlacements(){
        for(var format:List.of(LuteTournament.Format.SWISS,LuteTournament.Format.ROUND_ROBIN,LuteTournament.Format.ELIMINATION)){
            for(int losses:format==LuteTournament.Format.ELIMINATION?List.of(1,2,3):List.of(0)){
                for(int seed=0;seed<40;seed++){
                    int players=8;
                    var t=new LuteTournament(new LuteTournament.Settings(format,players,losses,0,format==LuteTournament.Format.ELIMINATION?0:format==LuteTournament.Format.SWISS?5:7,LuteMatchSeries.Format.BO1),seed);
                    var rng=new Random(seed);
                    while(!t.finished()){
                        var m=t.pending().get(0);
                        t.record(LuteTournament.Result.forfeit(m,rng.nextBoolean()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND));
                    }
                    for(int cutoff:List.of(1,2,3,5,7)){
                        var series=LuteSeries.start(LuteSeries.Mode.IRONMAN,players,cutoff);
                        if(t.finalStandings().get(0).id()!=t.champions().get(0)||series.canContinue(t)!=(t.finalPlace(0)<=cutoff))throw new AssertionError("Incorrect final placement "+format+" losses "+losses+" cutoff "+cutoff);
                    }
                    if(format==LuteTournament.Format.ELIMINATION){
                        var last=t.history().get(t.history().size()-1);
                        int loser=last.outcome()==LuteMatchSeries.Outcome.FIRST?last.match().second():last.match().first();
                        // Fixed finals and loss-limit elimination finish when the final opponent is eliminated.
                        if(t.finalStandings().get(1).id()!=loser)throw new AssertionError("Wrong finalist placement");
                    }
                }
            }
        }
        check(true,"Swiss, Round Robin, and single/double/triple elimination agree with final placements (200 tournaments)");
    }
    private static void compareCarried(LutePracticeSession parent,LutePracticeSession next){
        check(next.tournament().history().isEmpty()&&next.tournament().round().number()==1
                &&next.tournament().standings().stream().allMatch(v->v.wins()==0&&v.losses()==0&&v.draws()==0),
                "new bracket and standings start at round one");
        check(next.tournament().settings().equals(parent.tournament().settings())&&next.rewards().equals(parent.rewards())
                &&next.tradeConfig().equals(parent.tradeConfig())&&next.settings().equals(parent.settings()),"all event rules retained");
        check(next.rivalNames().equals(parent.rivalNames())&&next.assignedProfiles().equals(parent.assignedProfiles())
                &&next.aiProfiles().equals(parent.aiProfiles()),"exact rival identities and AI profiles retained");
        for(var player:parent.players()){
            int i=player.id();
            check(counts(parent.owned(i)).equals(counts(next.owned(i)))&&counts(next.owned(i)).equals(counts(next.players().get(i).startingPool())),
                    "seat "+i+" exact owned multiset carried once");
            if(i>0)check(sameDeck(player.deck(),next.players().get(i).deck()),"seat "+i+" exact evolved deck carried");
        }
        check(next.deckNames().equals(parent.deckNames())&&next.activeDeckName().equals(parent.activeDeckName()),"active and alternate deck names retained");
        for(var name:parent.deckNames())check(sameDeck(parent.deck(name),next.deck(name)),"exact human build "+name+" retained");
        check(next.awards().isEmpty()&&next.pendingLoot().isEmpty()&&next.trades().isEmpty(),"new award and trade journals empty (no replay)");
        check(next.series().prior().equals(parent.series().next(java.util.UUID.randomUUID().toString(),parent.tournament(),parent.awards()).prior()),"lifetime and rivalry totals carried");
        check(next.series().number()==parent.series().number()+1&&next.series().id().equals(parent.series().id()),"series identity and number retained");
        check(next.seed()!=parent.seed(),"fresh deterministic tournament seed");
    }
    static void run(LutePools.Settings pool,List<LutePools.Card<PaperCard>> catalog){
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-series-check-");var root=dir;
            var lib=new LuteEventLibrary(dir);
            var career=event(pool,catalog,742,LuteSeries.Mode.CAREER,LuteTournament.Format.ELIMINATION);
            var source=career.humanDeck().getOrCreate(DeckSection.Sideboard).toFlatList().get(0);
            career.humanDeck().getOrCreate(DeckSection.Sideboard).remove(source);
            career.humanDeck().getMain().add(source);
            career.humanDeck().setComment("persisted build");career.humanDeck().setSleeveArtKey("test-sleeve");career.humanDeck().setSleeveArtOffset(35);
            career.createDeck("Other build");
            var offer=career.owned(0).stream().filter(c->LuteTradeCards.rarity(c)==LutePools.Rarity.COMMON).limit(2).toList();
            String other=pool.sets().stream().filter(set->!set.equals(career.players().get(0).edition())).findFirst().orElseThrow();
            var trade=career.trade(offer,LuteTradeCards.Color.ANY,catalog.stream().filter(c->c.set().equals(other)).toList());
            check(trade.received().getEdition().equals(other),"cross-set trade before continuing");
            var original=lib.create("Career fixture",career);
            refuse(()->lib.continueSeries(original.id()),"unfinished event cannot continue");
            check(lib.hallOfFame().careers().isEmpty(),"unfinished first career stays off Hall of Fame");
            var createdFirst=lib.store(original.id()).load().session();
            check(createdFirst.series().equals(career.series()),"V10 first tournament restored with series identity");
            finish(career,catalog,false);
            check(career.canContinueSeries(),"career loss can continue");
            check(career.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT),"eliminated career player earns configured reinforcement");
            int finalRound=career.tournament().history().get(career.tournament().history().size()-1).match().round();
            check(career.awards().stream().anyMatch(a->a.match().round()==finalRound&&a.kind()==LuteRewardCards.Kind.VICTORY_LOOT),"final career match winner earns loot");
            lib.store(original.id()).save(career);
            var parent=lib.store(original.id()).load().session();
            check(parent.series().through(parent.tournament()).get(0).losses()==1,"career loss counted exactly once");
            var priorPath=root.resolve("events").resolve(original.id()).resolve("practice.lute");
            byte[] frozen=Files.readAllBytes(priorPath);
            Files.createDirectory(root.resolve("events").resolve(".pending-crash-fixture"));
            check(lib.ids().size()==1,"unfinished staging is not a visible event");
            // Competing calls / retry across separate library handles still select exactly one saved child.
            var workers=Executors.newFixedThreadPool(2);LuteEventLibrary.Continued child,again;
            try{
                var a=workers.submit(()->new LuteEventLibrary(root).continueSeries(original.id()));
                var b=workers.submit(()->new LuteEventLibrary(root).continueSeries(original.id()));
                child=a.get();again=b.get();
            }finally{workers.shutdownNow();}
            check(child.id().equals(again.id())&&child.reused()!=again.reused()&&lib.ids().size()==2,"concurrent continuation creates one child only");
            check(lib.hasSuccessor(original.id())&&Arrays.equals(frozen,Files.readAllBytes(priorPath)),"parent is byte-identical history");
            var second=lib.store(child.id()).load().session();
            compareCarried(parent,second);
            var hall=lib.hallOfFame();
            check(hall.careers().size()==1&&hall.careers().get(0).completed()==1&&hall.careers().get(0).stats().losses()==1,"Hall of Fame counts completed history once while successor is active");
            check(second.series().predecessor().equals(original.id())&&second.canTrade(),"parent link and event-local trade limit reset");
            refuse(()->lib.store(original.id()).save(career),"historical parent cannot be rewritten");
            check(lib.entries().stream().anyMatch(e->e.id().equals(original.id())&&e.summary().contains("History")),"historical event labeled in library");
            // Subsequent event is actually played and persisted; retry old parent opens this progressed child, not a new one.
            finish(second,catalog,true);lib.store(child.id()).save(second);
            var repeat=lib.continueSeries(original.id());
            check(repeat.reused()&&repeat.loaded().session().tournament().finished(),"repeat opens progressed child unchanged");
            var lifetime=second.series().through(second.tournament());
            check(lifetime.get(0).wins()==2&&lifetime.get(0).losses()==1&&lifetime.get(0).championships()==1,
                    "two tournaments accumulate exact W–L–D and championship");
            var third=lib.continueSeries(child.id());compareCarried(second,lib.store(third.id()).load().session());
            check(lib.store(third.id()).load().session().series().number()==3&&lib.ids().size()==3,"third tournament persists and prior events retained");
            lib.archive(third.id());
            refuse(()->lib.continueSeries(child.id()),"archived successor cannot be regenerated");
            check(lib.ids().size()==2,"archive retains exactly the historical visible events");
            hall=lib.hallOfFame();
            check(hall.careers().size()==1&&hall.careers().get(0).completed()==2&&hall.careers().get(0).stats().equals(lifetime.get(0))&&hall.careers().get(0).status().equals("Archived")&&hall.careers().get(0).share().contains("Gold 1"),"archived career retained with correct medals and share text");
            var named=new LutePresetStore(dir).create("Career setup",LuteEventOptions.from(career));
            check(new LutePresetStore(dir).named().get(0).options().equals(named.options()),"mode and series recovery settings roundtrip in preset");
            checkFormatPlacements();
            // Ironman qualification uses final placement, not the last match result.
            var lost=event(pool,catalog,743,LuteSeries.Mode.IRONMAN,LuteTournament.Format.ELIMINATION);
            finishEliminationPlace(lost,catalog,4);var ironLoss=lib.create("Ironman loss",lost);
            check(!lost.canContinueSeries(),"ironman fourth cannot continue");
            hall=lib.hallOfFame();
            check(hall.careers().size()==2&&hall.careers().get(0).stats().championships()==1&&hall.careers().get(1).mode().contains("Top 3"),"separate careers ranked by medals with Iron Career qualification");
            refuse(()->lib.continueSeries(ironLoss.id()),"ironman loss rejected by durable continuation operation");
            for(int place:List.of(2,3)){
                var medal=event(pool,catalog,741+place,LuteSeries.Mode.IRONMAN,LuteTournament.Format.ELIMINATION);
                finishEliminationPlace(medal,catalog,place);
                var entry=lib.create("Ironman podium "+place,medal);
                var restored=lib.store(entry.id()).load().session();
                check(restored.series().qualifyingPlaces()==3&&restored.canContinueSeries(),"saved podium qualifier "+place);
                var successor=lib.continueSeries(entry.id());
                var carried=lib.store(successor.id()).load().session();
                compareCarried(medal,carried);
                check(carried.series().prior().get(0).championships()==0&&carried.series().number()==2,"silver/bronze advance without a false championship");
            }
            var legacy=event(pool,catalog,750,LuteSeries.Mode.IRONMAN,LuteTournament.Format.ELIMINATION,4,1);
            finishEliminationPlace(legacy,catalog,3);
            var old=lib.create("Legacy Ironman bronze",legacy);
            check(!lib.store(old.id()).load().session().canContinueSeries(),"legacy champion-only result loads without rewriting past eligibility");
            var custom=event(pool,catalog,755,LuteSeries.Mode.IRONMAN,LuteTournament.Format.ELIMINATION,8,5);
            // Send the human out in a semifinal; a custom cutoff persists in the
            // saved event, preset, and successor despite no championship.
            while(!custom.tournament().finished()){
                var m=custom.tournament().pending().get(0);
                int winner=m.first()==0||m.second()==0?(m.round()==1?0:m.first()==0?m.second():m.first()):m.first();
                var series=new LuteMatchSeries(custom.tournament().settings().matchFormat());
                series.game(winner==m.first()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND);
                custom.recordTournament(LuteTournament.Result.played(m,series),catalog);
            }
            check(custom.canContinueSeries()&&custom.tournament().finalPlace(0)>=3,"top 5 allows nonchampion");
            var customEntry=lib.create("Custom top five",custom);
            check(lib.store(customEntry.id()).load().session().series().qualifyingPlaces()==5,"custom cutoff survives V23 restart");
            var customNext=lib.continueSeries(customEntry.id());
            check(lib.store(customNext.id()).load().session().series().qualifyingPlaces()==5,"custom cutoff carries to next event");
            var presetStore=new LutePresetStore(dir);
            presetStore.remember(LuteEventOptions.from(custom));
            check(presetStore.last().options().qualifyingPlaces()==5,"custom cutoff survives setup preset");
            var won=event(pool,catalog,744,LuteSeries.Mode.IRONMAN,LuteTournament.Format.SWISS);
            finish(won,catalog,true);var ironWin=lib.create("Ironman win",won);
            check(won.canContinueSeries()&&won.awards().stream().anyMatch(a->a.player()==0&&a.match().round()==3&&a.kind()==LuteRewardCards.Kind.VICTORY_LOOT),
                    "ironman champion can continue and receives final victory loot");
            var ironChild=lib.continueSeries(ironWin.id());
            compareCarried(won,lib.store(ironChild.id()).load().session());
            // A corrupt child blocks recreation even if its files cannot be opened.
            var bad=root.resolve("events").resolve(ironChild.id()).resolve("practice.lute");
            Files.write(bad,new byte[]{1,2,3});
            refuse(()->lib.continueSeries(ironWin.id()),"corrupt successor not regenerated");
            check(Arrays.equals(Files.readAllBytes(bad),new byte[]{1,2,3}),"corrupt successor bytes kept");
            var retiring=event(pool,catalog,746,LuteSeries.Mode.CAREER,LuteTournament.Format.ELIMINATION);
            finish(retiring,catalog,false);var retirement=lib.create("Retired",retiring);
            lib.retireSeries(retirement.id());
            check(lib.retired(retirement.id())&&lib.ids().contains(retirement.id()),"explicit retirement retains visible history");
            refuse(()->lib.continueSeries(retirement.id()),"retired career never continues");
            refuse(()->lib.store(retirement.id()).save(retiring),"retired career cannot be edited");
            var standalone=event(pool,catalog,745,LuteSeries.Mode.STANDALONE,LuteTournament.Format.ELIMINATION);
            finish(standalone,catalog,true);
            var regular=lib.create("Standalone",standalone);
            byte[] bytes=Files.readAllBytes(root.resolve("events").resolve(regular.id()).resolve("practice.lute"));
            check(ByteBuffer.wrap(bytes).getInt(4)==9&&lib.store(regular.id()).load().session().series()==null,
                    "standalone stays V9 and never silently enters a career");
            int lastRound=standalone.tournament().history().get(standalone.tournament().history().size()-1).match().round();
            check(standalone.awards().stream().noneMatch(a->a.match().round()==lastRound),"existing standalone final reward gate unchanged");
            refuse(()->lib.continueSeries(regular.id()),"standalone cannot continue");
            System.out.println("LUTE SERIES CONTINUATION PASS");
        }catch(Exception e){throw new IllegalStateException("LUTE series regression",e);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}
            catch(Exception e){throw new IllegalStateException(e);}}
    }
}
