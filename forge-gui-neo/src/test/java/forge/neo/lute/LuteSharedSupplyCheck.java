package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.nio.ByteBuffer;
import java.util.*;
import static forge.neo.lute.LutePools.*;

final class LuteSharedSupplyCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE SHARED OK] "+label);
    }
    interface Attempt{void run()throws Exception;}
    private static void refuse(Attempt a,String label)throws Exception{
        try{a.run();}catch(IllegalArgumentException|IllegalStateException|java.io.IOException ex){check(true,label);return;}
        throw new AssertionError(label);
    }
    private static Map<PaperCard,Integer> counts(List<PaperCard> cards){
        var result=new HashMap<PaperCard,Integer>();cards.forEach(p->result.merge(p,1,Integer::sum));return result;
    }
    private static LuteTournament.Result result(LuteTournament.Match match){
        var series=new LuteMatchSeries(LuteMatchSeries.Format.BO1);
        series.game(match.second()==0?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST);
        return LuteTournament.Result.played(match,series);
    }
    private static LutePracticeSession create(Settings settings,LuteSharedSupply supply,LuteSeries.Mode mode,boolean reinforcement){
        long seed=884;
        var s=new LutePracticeSession(LuteStartingEvent.createShared(settings,4,seed,supply),seed,settings);
        s.configureShared(supply);s.configureSeries(mode);
        var t=new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,4,1,0,0,LuteMatchSeries.Format.BO1);
        s.startTournament(t,new LuteRewardConfig(reinforcement,true,new LuteRewardPolicy.Recovery(1,mode.ongoing()?1:0),
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(0,0,0,1),
                new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),LuteRewardConfig.LootSource.ENTIRE_POOL,
                LuteRewardConfig.values(0,0,100,0),LuteRewardConfig.values(0,0,3,5)));
        s.configureTrading(new LuteTradeConfig(true,2,2,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
        return s;
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        Path dir=null;
        try{
            var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.sets().get(0),base.rules(),true,40);
            var fra=new Settings(List.of("FRA"),Distribution.EVERYONE_RANDOM,"FRA",base.rules(),true,40);
            var fraCards=LuteForgeCatalog.cards(fra.sets());
            var fraOne=LuteSharedSupply.create(fra,1,fraCards);
            refuse(()->fraOne.deal(fra,4,new Random(42)),"four-seat FRA global singleton rejects shortage");
            var fraTwo=LuteSharedSupply.create(fra,2,fraCards);
            var doubleDeal=LuteStartingEvent.createShared(fra,4,42,fraTwo);
            var doubleReserve=fraTwo.available(doubleDeal.stream().map(LuteStartingEvent.Participant::startingPool).toList());
            check(doubleReserve.counts().get(Rarity.COMMON)==40,"global doubleton FRA four participants leaves 40 commons");
            check(doubleDeal.stream().allMatch(p->p.startingPool().size()==57&& (p.id()==0||p.deck().getMain().countAll()==40)),"real global doubleton decks built");
            var canonical=LuteSharedSupply.create(settings,1,catalog);
            var limited=new ArrayList<PaperCard>();
            for(var r:Rarity.values()){
                int size=4*settings.rules().get(r).quantity()+(r==Rarity.RARE?2:r==Rarity.COMMON?1:0);
                var cards=canonical.representatives().stream().filter(p->LuteTradeCards.rarity(p)==r).limit(size).toList();
                check(cards.size()==size,"fixture has enough "+r);
                limited.addAll(cards);
            }
            var supply=new LuteSharedSupply(settings,1,limited);
            var s=create(settings,supply,LuteSeries.Mode.CAREER,false);
            check(s.sharedRemaining().equals(Map.of(Rarity.MYTHIC,0,Rarity.RARE,2,Rarity.UNCOMMON,0,Rarity.COMMON,1)),"precise starting reserve");
            check(s.players().stream().flatMap(p->p.startingPool().stream()).map(LuteAcquisitionRules::name).distinct().count()==228,"all 228 starting names globally distinct");
            var bad=s.players().get(1).startingPool().get(0);
            refuse(()->supply.available(List.of(List.of(bad),List.of(bad))),"reject global duplicate");
            var outside=canonical.representatives().stream().filter(p->!limited.contains(p)).findFirst().orElseThrow();
            refuse(()->supply.available(List.of(List.of(outside))),"reject card absent from persisted supply");
            var beforeFailed=counts(s.owned(0));
            var commons=s.owned(0).stream().filter(p->LuteTradeCards.rarity(p)==Rarity.UNCOMMON).limit(2).toList();
            refuse(()->s.trade(commons,LuteTradeCards.Color.ANY,catalog),"exhausted rarity cannot trade offered names back");
            check(counts(s.owned(0)).equals(beforeFailed)&&s.trades().isEmpty(),"failed trade spends nothing");
            var offer=s.owned(0).stream().filter(p->LuteTradeCards.rarity(p)==Rarity.RARE).limit(2).toList();
            var trade=s.trade(offer,LuteTradeCards.Color.ANY,List.of());
            check(s.sharedRemaining().get(Rarity.RARE)==3&&!offer.contains(trade.received()),"trade takes exact reserve copy and returns both offers");
            check(s.sharedSupply().available(s.players().stream().map(p->s.owned(p.id())).toList()).counts().equals(s.sharedRemaining()),"reserve derived from ownership");
            s.validateSharedJournal();
            dir=Files.createTempDirectory("lute-shared-real-");
            var lib=new LuteEventLibrary(dir);var root=lib.create("Shared career",s);
            var pairs=List.copyOf(s.tournament().pending());
            s.recordTournament(result(pairs.get(0)),List.of());
            check(s.pendingLoot().isEmpty()&&s.awards().isEmpty(),"shared loot does not snapshot opponents and waits for round boundary");
            lib.store(root.id()).save(s);
            var bytes=Files.readAllBytes(dir.resolve("events").resolve(root.id()).resolve("practice.lute"));
            check(ByteBuffer.wrap(bytes).getInt(4)==11,"shared series save uses V11");
            var resumed=lib.store(root.id()).load().session();
            check(resumed.sharedRemaining().equals(s.sharedRemaining())&&resumed.sharedSupply().representatives().equals(s.sharedSupply().representatives()),"mid-round save retains exact supply, reserve and trade");
            resumed.recordTournament(result(pairs.get(1)),List.of());
            check(resumed.sharedRemaining().get(Rarity.COMMON)==0,"competing awards exhaust last common exactly once");
            check(resumed.awards().stream().mapToInt(a->a.cards().size()).sum()==1,"one common awarded total despite multiple requests");
            check(!resumed.sharedNotice().isBlank(),"human sees scarcity/fallback explanation");
            resumed.validateSharedJournal();
            // Reverse the completion order: the deterministic allocation must be identical.
            var reverse=create(settings,supply,LuteSeries.Mode.CAREER,false);
            reverse.trade(offer,LuteTradeCards.Color.ANY,List.of());
            reverse.recordTournament(result(pairs.get(1)),List.of());reverse.recordTournament(result(pairs.get(0)),List.of());
            check(reverse.awards().equals(resumed.awards()),"scarce-reward arbitration independent of result completion order");
            while(!resumed.tournament().finished())resumed.recordTournament(result(resumed.tournament().pending().get(0)),List.of());
            lib.store(root.id()).save(resumed);
            var settled=lib.store(root.id()).load().session();
            check(settled.canContinueSeries()&&settled.sharedNotice().equals(resumed.sharedNotice()),"completed shared career persisted notices and ownership");
            var child=lib.continueSeries(root.id()).loaded().session();
            check(child.sharedCopies()==1&&child.sharedSupply().representatives().equals(settled.sharedSupply().representatives())
                    &&child.sharedRemaining().equals(settled.sharedRemaining()),"series carries supply without redeal");
            for(int i=0;i<4;i++)check(counts(child.owned(i)).equals(counts(settled.owned(i))),"exact participant "+i+" ownership carried");
            check(child.awards().isEmpty()&&child.trades().isEmpty(),"no spent stock or award replay in successor");
            var preset=new LutePresetStore(dir).create("Shared preset",LuteEventOptions.from(child));
            check(new LutePresetStore(dir).named().get(0).options().equals(preset.options()),"shared mode persists in preset");
            var independent=create(settings,supply,LuteSeries.Mode.STANDALONE,false);
            var one=lib.create("Shared standalone",independent);
            check(lib.store(one.id()).load().session().series()==null&&lib.store(one.id()).load().session().sharedCopies()==1,"shared standalone V11 with no series metadata");
            var rein=create(settings,supply,LuteSeries.Mode.CAREER,true);
            while(rein.tournament().round().number()==1&&!rein.tournament().finished())rein.recordTournament(result(rein.tournament().pending().get(0)),List.of());
            check(rein.awards().stream().mapToInt(a->a.cards().size()).sum()==1&&rein.sharedRemaining().get(Rarity.COMMON)==0,"reinforcement and victory share one staged reserve");
            rein.validateSharedJournal();
            System.out.println("LUTE SHARED SUPPLY INTEGRATION PASS");
        }catch(Exception ex){throw new IllegalStateException("Shared supply integration",ex);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(Exception ex){throw new IllegalStateException(ex);}}
    }
}
