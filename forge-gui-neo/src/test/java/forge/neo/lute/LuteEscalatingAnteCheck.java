package forge.neo.lute;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.Outcome.*;

/** Verify increasing Ante uses the committed match round, including saved replay,
 * and the extended safety limit persists histories beyond the old 1024-match cap. */
final class LuteEscalatingAnteCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE ESCALATING ANTE OK] "+label);
    }
    private static LuteRewardConfig config(int interval,Map<Rarity,Integer> quantities,Map<Rarity,Integer> odds){
        return new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
            LuteRewardConfig.values(1,3,5,10),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
            LuteRewardConfig.LootSource.ANTE_DECK_FIRST,odds,quantities,interval);
    }
    private static void build(LutePracticeSession s){
        var deck=new forge.deck.Deck("Deck 1");
        var spells=s.owned(0).stream().filter(LuteCollectionLimit::spell).limit(23).toList();
        check(spells.size()==23,"Human has enough nonland spells");
        deck.getMain().add(spells);
        deck.getMain().add(forge.model.FModel.getMagicDb().getCommonCards().getCard("Plains"),17);
        var left=new ArrayList<>(s.owned(0));spells.forEach(left::remove);
        deck.getOrCreate(forge.deck.DeckSection.Sideboard).add(left);
        s.restoreHumanDeck(deck);
        check(s.deckProblem()==null,"Human deck remains playable: "+s.deckProblem());
    }
    static void run(){
        Path dir=null;
        try{
            var base=config(4,LuteRewardConfig.values(1,1,3,5),LuteRewardConfig.values(10,15,25,50));
            check(base.anteBonus(3)==0&&base.anteBonus(4)==1&&base.anteBonus(7)==1&&base.anteBonus(8)==2&&base.anteBonus(128)==32,"Milestone starts exactly on rounds 4, 8, ... 128");
            check(base.anteAtRound(1).lootAmounts().equals(LuteRewardConfig.values(1,1,3,5))
                &&base.anteAtRound(4).lootAmounts().equals(LuteRewardConfig.values(2,2,4,6))
                &&base.anteAtRound(8).lootAmounts().equals(LuteRewardConfig.values(3,3,5,7)),"Exact requested rarity quantity progression");
            check(base.anteAtRound(8).lootChance().equals(base.lootChance())&&base.anteAtRound(8).reinforcementAmounts().equals(base.reinforcementAmounts()),"Odds and Reinforcements unchanged");
            var custom=config(4,LuteRewardConfig.values(0,100,3,0),LuteRewardConfig.values(0,100,0,0));
            check(custom.anteAtRound(8).lootAmounts().equals(LuteRewardConfig.values(0,100,5,0)),"Zero quantities stay disabled; amount bounded at 100");
            try {base.validateFor(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1));
                throw new AssertionError("Escalation allowed outside Battle Royal");}
            catch(IllegalArgumentException expected){check(true,"Ordinary tournaments reject escalation");}
            var sets=List.of("FIN","TDM","FRA","BLB","DSK","MKM");
            var cards=LuteForgeCatalog.cards(sets);
            var quantities=new LinkedHashMap<String,Integer>();sets.forEach(set->quantities.put(set,2));
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);
            for(var r:Rarity.values())rules.put(r,new Rule(r==Rarity.COMMON?57:0,false));
            var colors=new LuteColorPlan(31,LuteColorPlan.SAME,true);
            var pool=new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,colors,quantities,true);
            var supply=LuteSharedSupply.create(pool,2,cards);
            var t=new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,4,0,0,128,LuteMatchSeries.Format.BO1);
            var reward=config(4,LuteRewardConfig.values(0,0,0,1),LuteRewardConfig.values(0,0,0,100));
            dir=Files.createTempDirectory("lute-escalating-ante-");
            long seed=452;
            var s=new LutePracticeSession(LuteStartingEvent.createShared(pool,4,seed,supply),seed,pool);
            s.configureShared(supply);s.configureRecycling(true);
            s.startTournament(t,reward);
            s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
            build(s);
            var preset=new LutePresetStore(dir);preset.remember(LuteEventOptions.from(s));
            check(preset.last().options().equals(LuteEventOptions.from(s)),"New full stock preset retains interval and 128 rounds");
            var save=new LuteSaveStore(dir.resolve("battle"));
            for(int round=1;round<=8;round++){
                int expected=1+round/4;
                for(var m:List.copyOf(s.tournament().pending())){
                    int winner=round%2==0?m.first():m.second();
                    s.recordTournament(LuteTournament.Result.forfeit(m,winner==m.first()?FIRST:SECOND),cards);
                    save.save(s);s=save.load().session();
                    check(s.rewards().equals(reward)&&s.tournament().settings().rounds()==128,"V22 roundtrip keeps original Ante quantities and interval");
                }
                final int n=round;
                check(s.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.ANTE&&a.match().round()==n).count()==2
                    &&s.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.ANTE&&a.match().round()==n)
                        .allMatch(a->a.cards().size()==expected),"Round "+n+" actual transfers use "+expected+" cards per match");
                check(s.tournament().survivors().size()==4,"All four still viable for milestone demonstration");
                build(s);
            }
            check(ByteBuffer.wrap(Files.readAllBytes(dir.resolve("battle/practice.lute"))).getInt(4)==22,"New feature uses explicit V22");
            var ended=s;
            check(s.sharedRemaining().values().stream().mapToInt(Integer::intValue).sum()+s.players().stream().mapToInt(p->ended.owned(p.id()).size()).sum()==supply.savedStock().size(),"No generated or missing cards from escalated Ante");
            // 32-player draw-only stress reaches the 128-round safety limit and
            // verifies reading 2048 committed matches without inventing a winner.
            for(var r:Rarity.values())rules.put(r,new Rule(r==Rarity.COMMON?23:0,false));
            var independent=new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,colors);
            long longSeed=9151;
            var longEvent=new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,32,0,0,128,LuteMatchSeries.Format.BO2);
            var longSession=new LutePracticeSession(LuteStartingEvent.create(independent,32,longSeed,cards),longSeed,independent);
            var scheduler=new LuteTournament(longEvent,longSeed);
            while(!scheduler.finished()){
                for(var m:List.copyOf(scheduler.pending())){
                    var series=new LuteMatchSeries(longEvent.matchFormat());series.game(FIRST);series.game(SECOND);
                    scheduler.record(LuteTournament.Result.played(m,series));
                }
                scheduler.settleDepletion(new LuteTournament.Depletion(scheduler.round().number(),List.of(),0,0,0));
            }
            check(scheduler.history().size()==2048&&scheduler.champions().isEmpty(),"128-round safety limit: 2048 matches, no false champion");
            var staticReward=config(0,LuteRewardConfig.values(0,0,0,1),LuteRewardConfig.values(0,0,0,100));
            longSession.attachTournament(scheduler);longSession.restoreRewards(staticReward,List.of());
            build(longSession);
            var longStore=new LuteSaveStore(dir.resolve("long"));
            longStore.save(longSession);var reloaded=longStore.load().session();
            check(reloaded.tournament().snapshot().equals(scheduler.snapshot())&&reloaded.rewards().equals(staticReward)
                &&!reloaded.sharedStock()&&!reloaded.settings().mixedExpansions(),"128-round V22 independent event with escalation OFF reloads all 2048 matches");
            System.out.println("LUTE ESCALATING ANTE INTEGRATION PASS");
        }catch(Exception e){throw new IllegalStateException("Escalating Ante integration failed",e);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var p:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}catch(Exception ignored){}}
    }
}
