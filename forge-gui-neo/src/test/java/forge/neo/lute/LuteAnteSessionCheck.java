package forge.neo.lute;

import forge.deck.Deck;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteAnteSessionCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE ANTE SESSION OK] "+label);
    }
    private static LuteTournament.Result result(LuteTournament.Match m,int winner){
        return LuteTournament.Result.forfeit(m,m.first()==winner?Outcome.FIRST:Outcome.SECOND);
    }
    private static LuteTournament.Match human(LutePracticeSession s){
        return s.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
    }
    private static int rival(LuteTournament.Match m){return m.first()==0?m.second():m.first();}
    private static Map<PaperCard,Integer> counts(LutePracticeSession s){
        var out=new HashMap<PaperCard,Integer>();
        for(var p:s.players())for(var c:s.owned(p.id()))out.merge(c,1,Integer::sum);
        return out;
    }
    private static void checkDecks(LutePracticeSession s){
        for(var p:s.players())if(p.id()!=0){
            check(p.deck().getMain().countAll()==s.settings().deckSize()&&LutePracticeSession.ownershipProblem(s.owned(p.id()),p.deck())==null,"legal AI deck "+p.id());
        }
        for(var n:s.deckNames())check(LutePracticeSession.ownershipProblem(s.owned(0),s.deck(n))==null,"all cards accounted for in "+n);
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        Path dir=null;
        try {
            dir=Files.createTempDirectory("lute-ante-session");
            for(boolean shared:List.of(false,true)){
                long seed=2927;
                var settings=new Settings(base.sets(),shared?Distribution.EVERYONE_RANDOM:base.distribution(),base.humanSet(),base.rules(),true,40);
                var stock=shared?LuteSharedSupply.create(settings,1,catalog):null;
                var s=new LutePracticeSession(shared?LuteStartingEvent.createShared(settings,4,seed,stock):LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
                if(shared){s.configureShared(stock);s.configureSeries(LuteSeries.Mode.CAREER);}
                var cfg=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                        LuteRewardConfig.values(1,3,5,10),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                        LuteRewardConfig.LootSource.ANTE_DECK_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(1,1,3,2));
                s.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1),cfg);
                s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
                var tradeOffer=s.owned(0).stream().filter(p->LuteTradeCards.rarity(p)==Rarity.RARE).limit(2).toList();
                s.trade(tradeOffer,LuteTradeCards.Color.ANY,catalog);
                s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),40));
                s.createDeck("Alternate");
                s.switchDeck("Deck 1");
                var before=counts(s);var reserve=s.sharedRemaining();
                var my=human(s);var other=s.tournament().pending().stream().filter(m->!m.equals(my)).findFirst().orElseThrow();
                int loserBefore=s.owned(0).size(),winnerBefore=s.owned(rival(my)).size();
                check(s.recordTournament(result(my,rival(my)),catalog).isEmpty()&&!s.canTrade(),"human loss waits for round and locks trading");
                var snapshot=s.pendingLoot();var store=new LuteSaveStore(dir.resolve(shared?"shared":"independent"));store.save(s);
                s=store.load().session();
                check(s.pendingLoot().equals(snapshot)&&!s.canTrade(),"pending Ante exact match-time cards restored");
                try{s.createDeck("Forbidden");throw new AssertionError("Changed build before Ante settlement");}catch(IllegalStateException expected){check(true,"pending Ante locks build changes");}
                var awards=s.recordTournament(result(other,other.first()),catalog);
                var loss=awards.stream().filter(a->a.kind()==LuteRewardCards.Kind.ANTE&&a.loser()==0).findFirst().orElseThrow();
                check(loss.cards().size()==2&&loss.transfer().fromMain().size()==2,"deck-first loss takes two played cards");
                check(s.owned(0).size()==loserBefore-2&&s.owned(rival(my)).size()==winnerBefore+2,"winner gains precisely what loser surrenders");
                check(s.canTrade()&&counts(s).equals(before)&&reserve.equals(s.sharedRemaining()),"settlement conserves entire inventory and unlocks trading");
                checkDecks(s);store.save(s);
                var loaded=store.load().session();
                check(loaded.awards().equals(s.awards())&&counts(loaded).equals(before)&&loaded.trades().equals(s.trades()),"settled journal and pre-match trade survive restart");
                var my2=human(loaded);var other2=loaded.tournament().pending().stream().filter(m->!m.equals(my2)).findFirst().orElseThrow();
                loaded.recordTournament(result(other2,other2.first()),catalog);
                var won=loaded.recordTournament(result(my2,0),catalog);
                check(won.stream().anyMatch(a->a.kind()==LuteRewardCards.Kind.ANTE&&a.player()==0),"human wins actual Ante from rebuilt AI");
                var my3=human(loaded);
                for(var m:List.copyOf(loaded.tournament().pending()))loaded.recordTournament(result(m,m.equals(my3)?0:m.first()),catalog);
                check(loaded.tournament().finished()&&loaded.awards().stream().anyMatch(a->a.match().round()==3&&a.kind()==LuteRewardCards.Kind.ANTE&&a.player()==0),"final win still eligible");
                check(counts(loaded).equals(before)&&loaded.sharedRemaining().equals(reserve),"full tournament conserves inventory and reserve");
                checkDecks(loaded);store.save(loaded);
                var fin=store.load().session();
                check(fin.awards().equals(loaded.awards())&&counts(fin).equals(before),"completed event fully restored");
                if(shared){
                    var continued=fin.continueSeries(java.util.UUID.randomUUID().toString());
                    check(counts(continued).equals(before)&&continued.awards().isEmpty()&&continued.rewards().ante(),"Career carries each transferred card once");
                }
                var presets=new LutePresetStore(dir.resolve(shared?"shared":"independent"));
                var options=LuteEventOptions.from(fin);
                presets.remember(options);
                check(presets.last().options().equals(options),"Ante settings preset restored");
            }
            for(boolean shared:List.of(false,true)){
                long seed=2927;
                var settings=new Settings(base.sets(),shared?Distribution.EVERYONE_RANDOM:base.distribution(),base.humanSet(),base.rules(),true,40);
                var stock=shared?LuteSharedSupply.create(settings,1,catalog):null;
                var session=new LutePracticeSession(shared?LuteStartingEvent.createShared(settings,4,seed,stock):LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
                if(shared){session.configureShared(stock);session.configureSeries(LuteSeries.Mode.IRONMAN,3);}
                var cfg=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                        LuteRewardConfig.values(1,3,5,10),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                        LuteRewardConfig.LootSource.ANTE_COLLECTION_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(1,1,3,2),0,true);
                session.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1),cfg);
                session.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
                session.restoreHumanDeck(LuteStartingEvent.aiDeck(0,session.players().get(0).edition(),session.owned(0),40));
                session.createDeck("Alternate");session.switchDeck("Deck 1");
                var my=human(session);var other=session.tournament().pending().stream().filter(m->!m.equals(my)).findFirst().orElseThrow();
                var loss=result(my,rival(my));
                var snapshot=session.freezeLoot(my,my.first()==0?session.humanDeck():session.players().get(my.first()).deck(),my.second()==0?session.humanDeck():session.players().get(my.second()).deck());
                var before=counts(session);var reserve=session.sharedRemaining();
                check(session.stageAnteChoice(loss,snapshot)&&session.pendingAntePlan().total()==2&&!session.canTrade(),"completed loss staged with fixed payment");
                var store=new LuteSaveStore(dir.resolve("choice-"+shared));store.save(session);
                var restored=store.load().session();
                check(restored.pendingAnte().equals(session.pendingAnte())&&restored.rewards().loserChoosesAnte()&&counts(restored).equals(before),"unconfirmed choice survives V24 restart without moving cards");
                var picks=new ArrayList<LuteAnte.Pick>();var plan=restored.pendingAntePlan();
                while(picks.size()<plan.total()){var options=plan.options(picks);picks.add(options.get(options.size()-1));}
                try{restored.chosenAnte(picks.subList(0,1));throw new AssertionError("Partial payment accepted");}catch(IllegalArgumentException expected){check(true,"partial payment blocked");}
                restored.recordTournament(loss,catalog,restored.chosenAnte(picks));
                check(restored.pendingAnte()==null&&restored.pendingLoot().get(0).choice().picks().equals(picks),"choice recorded with match before round settlement");
                store.save(restored);restored=store.load().session();
                check(restored.pendingLoot().get(0).choice().picks().equals(picks),"confirmed choice survives partial round reload");
                restored.recordTournament(result(other,other.first()),catalog);
                var paid=restored.awards().stream().filter(a->a.match().equals(my)&&a.kind()==LuteRewardCards.Kind.ANTE).findFirst().orElseThrow();
                check(paid.transfer().picks().equals(picks)&&counts(restored).equals(before)&&restored.sharedRemaining().equals(reserve),"exact selected cards transferred once; shared reserve conserved");
                checkDecks(restored);store.save(restored);var settled=store.load().session();
                check(settled.awards().equals(restored.awards())&&settled.owned(0).equals(restored.owned(0)),"manual transfer and AI chosen transfers replay correctly");
                var presets=new LutePresetStore(dir.resolve("choice-"+shared));presets.remember(LuteEventOptions.from(settled));
                check(presets.last().options().equals(LuteEventOptions.from(settled)),"chosen Ante preset V16 roundtrip including progression cutoff");
            }
            // Shared Ante and loss reinforcements compete only for actual
            // reserve cards, never the just-transferred copy.
            var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.humanSet(),base.rules(),true,40);
            var stock=LuteSharedSupply.create(settings,2,catalog);
            var combined=new LutePracticeSession(LuteStartingEvent.createShared(settings,4,729,stock),729,settings);
            combined.configureShared(stock);
            combined.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1),
                    new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,2),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                            LuteRewardConfig.values(0,0,0,3),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                            LuteRewardConfig.LootSource.ANTE_COLLECTION_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2)));
            combined.configureTrading(new LuteTradeConfig(false,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
            var my=human(combined);var initial=combined.owned(0).size();var common=combined.sharedRemaining().get(Rarity.COMMON);
            for(var match:List.copyOf(combined.tournament().pending()))combined.recordTournament(result(match,match.equals(my)?rival(my):match.first()),List.of());
            check(combined.awards().size()==4&&combined.awards().get(0).kind()==LuteRewardCards.Kind.ANTE&&combined.awards().get(1).kind()==LuteRewardCards.Kind.ANTE,"all transfers settle before reinforcement");
            check(combined.owned(0).size()==initial-2+3&&combined.sharedRemaining().get(Rarity.COMMON)==common-6,"loss receives reinforcement after surrender; reserve pays only reinforcements");
            var store=new LuteSaveStore(dir.resolve("combined"));store.save(combined);
            check(store.load().session().awards().equals(combined.awards()),"combined shared Ante and losses replay correctly");
            System.out.println("LUTE ANTE SESSION CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Ante integration test failed",ex);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(Exception ignored){}}
    }
}
