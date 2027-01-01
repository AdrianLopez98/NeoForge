package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.Outcome;

final class LuteBattleRoyalCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);System.out.println("[LUTE BATTLE OK] "+label);
    }
    private static void rejects(Runnable run,String label){
        try{run.run();}catch(IllegalArgumentException|IllegalStateException e){check(true,label);return;}throw new AssertionError(label);
    }
    private static LuteTournament.Settings tournament(int rounds){
        return new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,4,0,0,rounds,LuteMatchSeries.Format.BO1);
    }
    private static LuteTournament.Result result(LuteTournament.Match m){
        int winner=m.first()==0?m.second():m.second()==0?m.first():Math.min(m.first(),m.second());
        return LuteTournament.Result.forfeit(m,winner==m.first()?Outcome.FIRST:Outcome.SECOND);
    }
    private static void scheduler(){
        var t=new LuteTournament(tournament(4),12);
        var first=List.copyOf(t.pending());t.record(result(first.get(0)));
        check(!t.awaitingDepletion()&&t.round().number()==1,"Waits for entire round");
        rejects(()->t.settleDepletion(new LuteTournament.Depletion(1,List.of(),0,0,0)),"No early depletion");
        t.record(result(first.get(1)));
        check(t.awaitingDepletion()&&!t.finished()&&t.pending().isEmpty(),"No premature next pairing");
        check(LuteTournament.restore(t.snapshot()).awaitingDepletion(),"Detached unsettled scheduler snapshot restores boundary");
        t.settleDepletion(new LuteTournament.Depletion(1,List.of(0),0,0,0));
        check(t.round().number()==2&&t.round().bye()!=null&&t.pending().size()==1&&!t.survivors().contains(0),"Odd survivors receive rotating bye");
        var m=t.pending().get(0);t.record(result(m));
        int bye=t.round().bye();rejects(()->t.settleDepletion(new LuteTournament.Depletion(2,List.of(bye),0,0,0)),"Unpaired seat cannot be eliminated");
        t.settleDepletion(new LuteTournament.Depletion(2,List.of(m.second()),0,0,0));
        check(t.pending().size()==1&&t.survivors().size()==2,"Two remaining competitors pair");
        m=t.pending().get(0);t.record(result(m));t.settleDepletion(new LuteTournament.Depletion(3,List.of(m.second()),0,0,0));
        check(t.finished()&&t.champions().size()==1&&LuteTournament.restore(t.snapshot()).snapshot().equals(t.snapshot()),"Last survivor wins; replay exact");
        for(int size:List.of(8,16,32)){
            var large=new LuteTournament(new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,size,0,0,32,LuteMatchSeries.Format.BO1),size);
            while(!large.finished()){
                var losers=new ArrayList<Integer>();
                for(var match:List.copyOf(large.pending())){
                    var outcome=result(match);large.record(outcome);
                    losers.add(outcome.outcome()==Outcome.FIRST?match.second():match.first());
                }
                large.settleDepletion(new LuteTournament.Depletion(large.round().number(),losers.stream().sorted().toList(),0,0,0));
                check(LuteTournament.restore(large.snapshot()).snapshot().equals(large.snapshot()),size+"-seat scheduler replay");
            }
            check(large.champions().size()==1,size+"-seat scheduler reaches last survivor");
        }
        var stalemate=new LuteTournament(tournament(1),67);
        for(var match:List.copyOf(stalemate.pending()))stalemate.record(result(match));
        stalemate.settleDepletion(new LuteTournament.Depletion(1,List.of(),0,0,0));
        check(stalemate.finished()&&stalemate.champions().isEmpty()&&stalemate.survivors().size()==4,"Safety limit does not invent a champion");
    }
    private static LuteRewardConfig rewards(int qty,boolean recovery){
        return new LuteRewardConfig(recovery,recovery,new LuteRewardPolicy.Recovery(1,recovery?1:0),
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(0,0,0,10),
                new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                LuteRewardConfig.LootSource.ANTE_DECK_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,qty));
    }
    private static final LuteTradeConfig TRADE=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true);
    private static void buildHuman(LutePracticeSession s){
        var deck=new Deck("Deck 1");var spells=s.owned(0).stream().filter(LuteCollectionLimit::spell).limit(23).toList();
        check(spells.size()==23,"Opening human has 23 usable spells");deck.getMain().add(spells);
        var db=forge.model.FModel.getMagicDb().getCommonCards();
        var basic=db.getCard("Plains","FIN");if(basic==null)basic=db.getCard("Plains");
        deck.getMain().add(basic,17);
        var left=new ArrayList<>(s.owned(0));spells.forEach(left::remove);deck.getOrCreate(DeckSection.Sideboard).add(left);
        s.restoreHumanDeck(deck);check(s.deckProblem()==null,"Human functional deck");
    }
    static void run(){run(false);}
    static void runComplete(){run(true);}
    private static void run(boolean complete){
        if(!complete)scheduler();Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-battle-royal");
            var sets=List.of("FIN","TDM","FRA","BLB","DSK","MKM");
            var catalog=LuteForgeCatalog.cards(sets);
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);
            for(var r:Rarity.values())rules.put(r,new Rule(r==Rarity.COMMON?23:0,false));
            var colors=new LuteColorPlan(31,LuteColorPlan.SAME,true);
            var quantities=Map.of("FIN",2,"TDM",1,"FRA",2,"BLB",1,"DSK",1,"MKM",1);
            var settings=complete?new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,colors,quantities,true)
                    :new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,colors);
            var stock=LuteSharedSupply.create(settings,complete?2:1,catalog);
            var locked=new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,new LuteColorPlan(3,LuteColorPlan.SAME,true));
            var compatible=stock.representatives().stream().filter(c->LuteColorPlan.playableSpell(c,3)).limit(22).toList();
            var incompatible=stock.representatives().stream().filter(c->LuteCollectionLimit.spell(c)&&!LuteColorPlan.playableSpell(c,3)).limit(40).toList();
            var mixed=new ArrayList<>(compatible);mixed.addAll(incompatible);
            check(LuteBattleRoyal.viable(locked,0,mixed)&&!LuteBattleRoyal.viable(locked,1,mixed),"Off-color holdings cannot keep a locked rival alive; player can change colors");
            var opts=tournament(8);
            LuteBattleRoyal.validate(opts,settings,rewards(12,false),LuteSeries.Mode.CAREER,true,true);
            rejects(()->LuteBattleRoyal.validate(opts,settings,rewards(12,false),LuteSeries.Mode.STANDALONE,true,false),"Finite Battle Royal requires returns");
            for(boolean shared:complete?List.of(true):List.of(false,true)){
                var roster=shared?LuteStartingEvent.createShared(settings,4,815,stock):LuteStartingEvent.create(settings,4,815,catalog);
                var s=new LutePracticeSession(roster,815,settings);
                if(shared){s.configureShared(stock);s.configureRecycling(true);}
                s.configureCollectionLimit(new LuteCollectionLimit(40));s.startTournament(opts,rewards(12,false));s.configureTrading(TRADE);buildHuman(s);
                s.createDeck("Alternate");s.switchDeck("Deck 1");
                var saveDir=dir.resolve("save"+shared);var save=new LuteSaveStore(saveDir);save.save(s);
                check(java.nio.ByteBuffer.wrap(Files.readAllBytes(saveDir.resolve("practice.lute"))).getInt(4)==(complete?21:18),"Battle Royal save schema");
                var preset=new LutePresetStore(dir.resolve("preset"+shared));preset.remember(LuteEventOptions.from(s));
                check(preset.last().options().equals(LuteEventOptions.from(s)),"V10 preset stores lethal mode");
                while(!s.tournament().finished()){
                    for(var m:List.copyOf(s.tournament().pending())){
                        check(!s.tournament().depleted(m.first())&&!s.tournament().depleted(m.second()),"Never re-pair a depleted seat");
                        s.recordTournament(result(m),catalog);
                        var snapshot=s.tournament().snapshot();save.save(s);s=save.load().session();
                        check(s.tournament().snapshot().equals(snapshot),"Partial and settled round persists exact matches and depletion");
                    }
                    for(int seat:s.tournament().survivors())if(seat>0){
                        var p=s.players().get(seat);
                        check(LuteBattleRoyal.viable(settings,seat,s.owned(seat))&&s.collectionExcess(seat)==0
                                &&p.deck().getMain().countAll()==40&&LutePracticeSession.ownershipProblem(s.owned(seat),p.deck())==null,"Surviving rival rebuilt and capped");
                    }
                }
                check(s.tournament().champions().size()==1&&s.eliminated(0),"Real-card depleted event reaches a last survivor");
                check(!s.canTrade()&&!s.canDiscard()&&s.deckProblem().contains("Eliminated"),"Eliminated human cannot continue acquisitions or matches");
                for(var name:s.deckNames())check(LutePracticeSession.ownershipProblem(s.owned(0),s.deck(name))==null,"All human saved builds reconcile exact ownership");
                check(s.discards().stream().anyMatch(d->d.player()>0),"Surviving rivals trim hoarded winnings");
                if(shared){
                    check(s.recycled().size()==3&&s.recycled().stream().allMatch(r->!r.cards().isEmpty()),"Three depleted collections return exact leftover cards");
                    int reserve=s.sharedRemaining().values().stream().mapToInt(Integer::intValue).sum();
                    int owned=0;for(var p:s.players())owned+=s.owned(p.id()).size();
                    check(reserve+owned==stock.savedStock().size(),"Finite stock conserved across transfers, discards and returns");
                }else check(s.recycled().isEmpty()&&!s.owned(0).isEmpty(),"Independent depleted collection retained for history");
            }
            // New default: a human chooses exact lethal stakes; extended rounds
            // and escalation must coexist in the V24 envelope.
            var chosen=new LutePracticeSession(LuteStartingEvent.createShared(settings,4,815,stock),815,settings);
            chosen.configureShared(stock);chosen.configureRecycling(true);chosen.configureTrading(TRADE);
            var chosenCfg=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                    LuteRewardConfig.values(0,0,0,10),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ANTE_DECK_FIRST,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,1),4,true);
            chosen.startTournament(tournament(128),chosenCfg);buildHuman(chosen);
            var humanMatch=chosen.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
            var otherMatch=chosen.tournament().pending().stream().filter(m->!m.equals(humanMatch)).findFirst().orElseThrow();
            chosen.recordTournament(result(otherMatch),catalog);
            var source=chosen.freezeLoot(humanMatch,humanMatch.first()==0?chosen.humanDeck():chosen.players().get(humanMatch.first()).deck(),humanMatch.second()==0?chosen.humanDeck():chosen.players().get(humanMatch.second()).deck());
            check(chosen.stageAnteChoice(result(humanMatch),source),"Lethal Ante stages a human choice even at deck floor");
            var choiceSave=new LuteSaveStore(dir.resolve("choice-battle"));choiceSave.save(chosen);
            chosen=choiceSave.load().session();
            check(chosen.rewards().anteEscalationInterval()==4&&chosen.tournament().settings().rounds()==128&&chosen.pendingAntePlan().total()==1,
                    "V24 keeps choice, escalation and extended rounds");
            var picks=List.of(chosen.pendingAntePlan().options(List.of()).get(0));
            chosen.recordTournament(result(humanMatch),catalog,chosen.chosenAnte(picks));
            check(chosen.eliminated(0)&&chosen.recycled().stream().anyMatch(x->x.player()==0),"Chosen lethal card is transferred before elimination and recycling");
            choiceSave.save(chosen);check(choiceSave.load().session().awards().equals(chosen.awards()),"Lethal manual transfer replays exactly");
            var choicePreset=new LutePresetStore(dir.resolve("choice-battle"));choicePreset.remember(LuteEventOptions.from(chosen));
            check(choicePreset.last().options().equals(LuteEventOptions.from(chosen)),"V16 preserves custom choice and escalation settings");
            // One spell lost at the exact floor; repayment occurs even in the last allowed round.
            var r=rewards(1,true);var one=tournament(1);
            check(LuteReinforcementReserve.packs(one,r,LuteSeries.Mode.STANDALONE)==2&&LuteReinforcementReserve.firstRoundPacks(one,r,LuteSeries.Mode.STANDALONE)==2,"Final-round Reinforcements protected");
            var budget=LuteReinforcementReserve.amounts(one,r,LuteSeries.Mode.STANDALONE);
            var roster=LuteStartingEvent.createShared(settings,4,922,stock,budget);
            var rescue=new LutePracticeSession(roster,922,settings);rescue.configureShared(stock);rescue.configureRecycling(true);rescue.configureProtection(true);
            rescue.startTournament(one,r);rescue.configureTrading(TRADE);buildHuman(rescue);
            for(var m:List.copyOf(rescue.tournament().pending()))rescue.recordTournament(result(m),catalog);
            check(rescue.tournament().finished()&&rescue.tournament().champions().isEmpty()&&rescue.tournament().survivors().size()==4,"Reinforcements rescue both losers before survival check; stalemate at round limit");
            check(rescue.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.ANTE).count()==2&&rescue.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.REINFORCEMENT).count()==2,"Ante precedes both actual Reinforcement packs");
            var save=new LuteSaveStore(dir.resolve("rescue"));save.save(rescue);
            check(save.load().session().tournament().snapshot().equals(rescue.tournament().snapshot()),"Protected reserve and empty-depletion checkpoint resume");
            var snap=rescue.tournament().snapshot();var checkpoint=snap.depletions().get(0);
            var forged=new LuteTournament.Depletion(1,List.of(0),checkpoint.awardsBefore(),checkpoint.tradesBefore(),checkpoint.discardsBefore());
            var bad=new LutePracticeSession(roster,922,settings);bad.configureShared(stock);bad.configureRecycling(true);bad.configureProtection(true);
            bad.attachTournament(LuteTournament.restore(new LuteTournament.Snapshot(one,922,snap.results(),List.of(forged))));
            bad.restoreRewards(r,rescue.awards());
            var fakeReturn=new LuteEliminationRecycling.Return(1,checkpoint.awardsBefore(),checkpoint.tradesBefore(),checkpoint.discardsBefore(),0,rescue.owned(0));
            rejects(()->bad.restoreCollectionJournal(TRADE,List.of(),List.of(),List.of(fakeReturn)),"Forged elimination rejected by replaying actual post-reward collection");
            System.out.println(complete?"LUTE COMPLETE STOCK BATTLE ROYAL CHECK PASS":"LUTE BATTLE ROYAL CHECK PASS");
        }catch(Exception e){throw new IllegalStateException("Battle Royal check failed",e);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}catch(Exception ignored){}}
    }
}
