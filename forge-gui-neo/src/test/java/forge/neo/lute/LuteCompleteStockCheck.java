package forge.neo.lute;

import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;

/** Cross-feature regression for complete edition inventories (V21).
 * Scripted completed matches make the economy and persistence assertions repeatable. */
final class LuteCompleteStockCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE COMPLETE STOCK OK] "+label);
    }
    private static void verify(LutePracticeSession s){
        var holdings=s.players().stream().map(p->s.owned(p.id())).toList();
        int reserve=s.sharedRemaining().values().stream().mapToInt(Integer::intValue).sum();
        check(reserve+holdings.stream().mapToInt(List::size).sum()==s.sharedSupply().savedStock().size(),
                "Physical stock conserved");
        s.validateSharedJournal();
        for(var p:s.players()){
            var owned=s.owned(p.id());
            check(owned.stream().map(LuteAcquisitionRules::name).distinct().count()==owned.size(),"Personal singleton seat "+p.id());
            var deck=p.id()==0?s.humanDeck():p.deck();
            check(LutePracticeSession.ownershipProblem(owned,deck)==null,"Exact deck ownership seat "+p.id());
            if(p.id()>0&&!s.eliminated(p.id())){
                check(deck.getMain().countAll()==s.settings().deckSize()&&deck.getMain().toFlatList().stream()
                        .allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),s.settings().colors().deckMask(p.id()))),
                        "Legal color-locked rival deck seat "+p.id());
                check(s.collectionExcess(p.id())==0,"AI collection cap seat "+p.id());
            }
        }
    }
    private static LutePracticeSession reload(LuteSaveStore store,LutePracticeSession s)throws Exception{
        store.save(s);
        var r=store.load().session();
        check(r.settings().equals(s.settings())&&r.sharedSupply().savedStock().equals(s.sharedSupply().savedStock())
                &&r.sharedRemaining().equals(s.sharedRemaining())&&r.protectedRemaining().equals(s.protectedRemaining()),"Exact inventory and protection restored");
        check(r.tournament().snapshot().equals(s.tournament().snapshot())&&r.awards().equals(s.awards())
                &&r.trades().equals(s.trades())&&r.discards().equals(s.discards())&&r.recycled().equals(s.recycled())
                &&r.pendingLoot().equals(s.pendingLoot()),"Tournament and economy journals restored");
        for(var p:s.players())check(r.owned(p.id()).equals(s.owned(p.id())),"Exact collection restored seat "+p.id());
        verify(r);
        return r;
    }
    private static LuteTournament.Result result(LuteTournament.Match m,boolean humanWins){
        int winner=m.first()==0||m.second()==0?(humanWins?0:(m.first()==0?m.second():m.first())):m.first();
        var series=new LuteMatchSeries(LuteMatchSeries.Format.BO1);
        series.game(winner==m.first()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND);
        return LuteTournament.Result.played(m,series);
    }
    private static void build(LutePracticeSession s){
        s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),s.settings().deckSize(),s.settings().colors()));
        check(s.deckProblem()==null,"Playable human deck");
    }
    private static void reduce(LutePracticeSession s){
        if(s.collectionExcess(0)>0){
            var offer=s.humanDeck().getOrCreate(DeckSection.Sideboard).toFlatList().stream()
                    .filter(p->!p.getRules().getType().isBasicLand()).limit(s.collectionExcess(0)).toList();
            s.discard(offer);
        }
        check(s.collectionExcess(0)==0&&s.deckProblem()==null,"Human cap resolved without touching main deck");
    }
    static void run() {
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-full-stock-career");
            var sets=List.of("M20","M21","FRA","FIN");
            var quantities=Map.of("M20",2,"M21",1,"FRA",2,"FIN",2);
            var catalog=LuteForgeCatalog.cards(sets);
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);
            int n=0;int[] quantitiesPerRarity={3,9,15,30};
            for(var r:Rarity.values())rules.put(r,new Rule(quantitiesPerRarity[n++],true));
            var pool=new Settings(sets,Distribution.EVERYONE_RANDOM,"M20",rules,true,40,new LuteColorPlan(7,LuteColorPlan.THREE_COLORS,true),quantities,true);
            var stock=LuteSharedSupply.create(pool,2,catalog);
            var event=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,2),
                    LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(0,0,0,2),
                    new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,3));
            var budget=LuteReinforcementReserve.amounts(event,rewards,LuteSeries.Mode.CAREER);
            long seed=4421;
            var s=new LutePracticeSession(LuteStartingEvent.createShared(pool,4,seed,stock,budget),seed,pool);
            s.configureShared(stock);s.configureSeries(LuteSeries.Mode.CAREER);
            s.configureCollectionLimit(new LuteCollectionLimit(57));s.configureProtection(true);
            s.startTournament(event,rewards);
            s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
            build(s);verify(s);
            var lib=new LuteEventLibrary(dir);
            var root=lib.create("Complete stock career",s);
            var store=lib.store(root.id());
            // Spend two reserve commons; the entered trade must consume exactly one and return two.
            var offer=s.humanDeck().getOrCreate(DeckSection.Sideboard).toFlatList().stream()
                    .filter(p->LuteTradeCards.rarity(p)==Rarity.COMMON&&!p.getRules().getType().isBasicLand()).limit(2).toList();
            int commons=s.sharedRemaining().get(Rarity.COMMON);
            s.trade(offer,LuteTradeCards.Color.ANY,catalog);
            check(s.owned(0).size()==56&&s.sharedRemaining().get(Rarity.COMMON)==commons+1,"Trade returns two physical cards and spends one");
            s=reload(store,s);
            for(int round=1;round<=3;round++){
                var pairs=List.copyOf(s.tournament().pending());
                var human=pairs.stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
                int awards=s.awards().size();
                s.recordTournament(result(human,round!=2),catalog);
                check(s.awards().size()==awards,"No duplicate or early shared rewards mid-round");
                s=reload(store,s);
                for(var m:pairs)if(!m.equals(human))s.recordTournament(result(m,true),catalog);
                reduce(s);s=reload(store,s);
            }
            check(s.tournament().finished()&&s.canContinueSeries(),"Completed career can continue with protected reserve");
            check(s.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.VICTORY_LOOT)
                    &&s.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT),"Both reward types earned by human");
            check(s.discards().stream().anyMatch(d->d.player()==0)&&s.discards().stream().anyMatch(d->d.player()>0),"Both human and AI returned excess cards");
            var child=lib.continueSeries(root.id());
            var next=child.loaded().session();
            check(next.series().number()==2&&next.sharedSupply().savedStock().equals(s.sharedSupply().savedStock())
                    &&next.sharedRemaining().equals(s.sharedRemaining())&&next.awards().isEmpty()&&next.trades().isEmpty()&&next.discards().isEmpty(),
                    "Career retains exact full expansion reserve without replaying old grants");
            for(var p:s.players())check(next.owned(p.id()).equals(s.owned(p.id())),"Career carries exact collection seat "+p.id());
            verify(next);
            check(lib.continueSeries(root.id()).id().equals(child.id()),"Continuation is idempotent");
            System.out.println("LUTE COMPLETE STOCK CAREER INTEGRATION PASS");
        }catch(Exception e){throw new IllegalStateException("Complete expansion integration failed",e);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}catch(Exception ignored){}}
    }
}
