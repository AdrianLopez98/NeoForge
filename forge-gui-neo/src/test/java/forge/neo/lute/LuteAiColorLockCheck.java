package forge.neo.lute;

import forge.item.PaperCard;
import forge.deck.Deck;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;

final class LuteAiColorLockCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE LOCK OK] "+label);
    }
    private static void rejects(Runnable action,String label){
        try{action.run();}catch(IllegalArgumentException ex){check(true,label);return;}
        throw new AssertionError(label);
    }
    private static void legal(LutePracticeSession s){
        for(var p:s.players())if(p.id()>0&&!s.collectionReturned(p.id())){
            int mask=s.settings().colors().mask(p.id());var main=p.deck().getMain().toFlatList();
            check(main.size()==40&&main.stream().allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),mask))
                    &&main.stream().filter(c->LuteColorPlan.playableSpell(c,mask)).count()>=23
                    &&LutePracticeSession.ownershipProblem(s.owned(p.id()),p.deck())==null,"Rival "+p.id()+" legal locked main and exact collection");
        }
    }
    static void run(){
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-ai-lock");
            var sets=List.of("FIN","TDM","FRA","BLB","DSK","MKM");
            var catalog=LuteForgeCatalog.cards(sets);
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);
            int[] amounts={0,2,8,30};for(var r:Rarity.values())rules.put(r,new Rule(amounts[r.ordinal()],true));
            var plan=new LuteColorPlan(3,LuteColorPlan.BALANCED,true);
            var settings=new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,plan);
            var stock=LuteSharedSupply.create(settings,2,catalog);
            var commons=stock.representatives().stream().filter(p->LuteTradeCards.rarity(p)==Rarity.COMMON&&!p.getRules().getType().isLand()).toList();
            int mask=plan.mask(1);
            var on=commons.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).limit(23).toList();
            var off=commons.stream().filter(p->!LuteColorPlan.playableSpell(p,mask)).limit(25).toList();
            check(on.size()==23&&off.size()==25,"Real exact-floor and off-color fixture");
            var owned=new ArrayList<>(on);owned.addAll(off);
            var deck=LuteStartingEvent.aiDeck(1,"FIN",owned,40,plan);
            check(deck.getMain().toFlatList().stream().allMatch(p->LuteColorPlan.fits(LuteColorPlan.colors(p),mask))
                    &&LutePracticeSession.ownershipProblem(owned,deck)==null,"Mixed collection rebuild excludes off-color cards but retains ownership");
            var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                    LuteRewardConfig.values(0,0,1,4),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ANTE_DECK_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,3));
            var fixture=catalog.stream().filter(c->c.rarity()==Rarity.COMMON&&
                    (c.value().equals(on.get(0))||c.value().equals(off.get(0)))).toList();
            var smallReward=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                    LuteRewardConfig.values(0,0,0,2),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ANTE_DECK_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,3));
            var granted=LuteRewardCards.reinforcements(smallReward,settings,"FIN",List.of(),fixture,new Random(7),mask);
            check(granted.size()==2&&LuteColorPlan.playableSpell(granted.get(0),mask)&&!LuteColorPlan.playableSpell(granted.get(1),mask),"Independent reinforcement prefers compatible spell, then same-rarity fallback");
            var smallStock=new LuteSharedSupply(settings,1,List.of(on.get(0),off.get(0)));
            var drawn=smallStock.available(List.of()).reinforcement(smallReward,settings,List.of(),new Random(7),null,mask).cards();
            check(drawn.equals(granted),"Finite-stock reinforcement prefers compatible spell, then same-rarity fallback");
            var snap=LuteAnte.freeze(owned,deck);
            var transfer=LuteAnte.select(rewards,settings,LuteAnte.Source.DECK_FIRST,List.of(),snap,23,mask,new Random(7));
            check(transfer.cards().size()==3&&transfer.cards().stream().allMatch(off::contains),"Ante can transfer off-color reserve, never usable spells at floor");
            check(LuteAnte.select(rewards,settings,LuteAnte.Source.DECK_ONLY,List.of(),snap,23,mask,new Random(7)).isEmpty(),"Deck-only Ante cannot breach locked floor");
            check(!LuteAnte.select(rewards,settings,LuteAnte.Source.DECK_ONLY,List.of(),snap,23,new Random(7)).isEmpty(),"Unrestricted original floor semantics preserved");
            rejects(()->LuteAnte.apply(settings,snap,new LuteAnte.Transfer(List.of(new LuteAnte.Pick(on.get(0),LuteAnte.Zone.MAIN))),owned,List.of(),23,mask),"Forged transfer rejected despite abundant off-color spells");
            var moved=LuteAnte.apply(settings,snap,transfer,owned,List.of(),23,mask);
            check(moved.loser().containsAll(on)&&moved.winner().equals(transfer.cards()),"Exact Ante ownership");
            var cap=new LuteCollectionLimit(40);var drop=cap.selectAi(owned,deck,23,mask);
            check(drop.size()==8&&drop.stream().allMatch(off::contains),"AI trims off-color holdings first");
            rejects(()->cap.remove(owned,List.of(on.get(0)),23,mask),"Discard cannot breach color-specific spell floor");
            var left=cap.remove(owned,drop,23,mask);
            check(left.containsAll(on)&&LutePracticeSession.ownershipProblem(left,LuteCollectionLimit.keepAi(1,"FIN",deck,left,drop,40,plan))==null,"Trim reconciles all physical holdings");
            var tournament=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            for(boolean shared:List.of(false,true)){
                var roster=shared?LuteStartingEvent.createShared(settings,4,815,stock):LuteStartingEvent.create(settings,4,815,catalog);
                var s=new LutePracticeSession(roster,815,settings);
                if(shared)s.configureShared(stock);
                s.configureSeries(LuteSeries.Mode.CAREER);s.configureCollectionLimit(new LuteCollectionLimit(40));
                s.startTournament(tournament,rewards);
                s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
                s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),40));
                legal(s);
                var saveDir=dir.resolve("save"+shared);var save=new LuteSaveStore(saveDir);save.save(s);
                check(java.nio.ByteBuffer.wrap(Files.readAllBytes(saveDir.resolve("practice.lute"))).getInt(4)==17,"Persistent lock uses V17");
                s=save.load().session();check(s.settings().colors().equals(plan),"Save restores exact locked palettes");
                var preset=new LutePresetStore(dir.resolve("preset"+shared));preset.remember(LuteEventOptions.from(s));
                check(preset.last().options().equals(LuteEventOptions.from(s)),"V9 preset round trip");
                while(!s.tournament().finished()){
                    for(var m:List.copyOf(s.tournament().pending()))s.recordTournament(LuteTournament.Result.forfeit(m,m.first()==0?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST),catalog);
                    legal(s);
                    while(s.collectionExcess(0)>0){
                        var p=s.owned(0).stream().filter(c->!LuteCollectionLimit.basic(c)).findFirst().orElseThrow();
                        s.discard(List.of(p));
                    }
                    save.save(s);s=save.load().session();legal(s);
                }
                check(s.awards().stream().anyMatch(a->a.kind()==LuteRewardCards.Kind.ANTE),"Ante journal persisted");
                check(s.awards().stream().anyMatch(a->a.kind()==LuteRewardCards.Kind.REINFORCEMENT),"Reinforcement journal persisted");
                check(s.discards().stream().anyMatch(d->d.player()>0),"AI trimmed during event");
                check(s.awards().stream().filter(a->a.player()>0).anyMatch(a->a.cards().stream().anyMatch(c->!LuteColorPlan.fits(LuteColorPlan.colors(c),plan.mask(a.player())))),"Event rewards include off-color acquisitions without changing AI palette");
                var next=s.continueSeries(UUID.randomUUID().toString());
                check(next.settings().colors().equals(plan),"Career lock carries forward");
                legal(next);
                var successor=new LuteSaveStore(dir.resolve("career"+shared));successor.save(next);legal(successor.load().session());
            }
            System.out.println("LUTE PERSISTENT AI COLOR LOCK CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("AI color lock check failed",ex);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}catch(Exception ignored){}}
    }
}
