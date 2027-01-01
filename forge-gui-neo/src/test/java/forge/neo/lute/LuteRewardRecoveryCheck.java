package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteRewardRecoveryCheck {
    private static void check(boolean ok,String description){if(!ok)throw new AssertionError(description);System.out.println("[LUTE REWARD RECOVERY OK] "+description);}
    private static LuteTournament.Result result(LuteTournament.Match m,int winner){return LuteTournament.Result.forfeit(m,m.first()==winner?Outcome.FIRST:Outcome.SECOND);}
    private static LuteTournament.Match human(LutePracticeSession s){return s.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();}
    private static LuteRewardConfig config(boolean reinforcement, boolean ante, boolean winner,Set<String> sets,Map<String,Integer> packs,boolean career){
        return new LuteRewardConfig(reinforcement,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                LuteRewardConfig.values(0,0,0,2),new LuteRewardPolicy.Victory(ante,true,1,LuteRewardPolicy.DrawPrize.NONE),
                ante?LuteRewardConfig.LootSource.ANTE_RANDOM:LuteRewardConfig.LootSource.ENTIRE_POOL,
                LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2),0,false,winner,sets,packs,career);
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        try{
            Path tmp=Files.createTempDirectory("lute-rewardRecovery");
            long seed=98113;
            var opts=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1);
            var s=new LutePracticeSession(LuteStartingEvent.create(base,4,seed,catalog),seed,base);
            s.startTournament(opts,config(false,true,true,Set.of(),Map.of(),false));
            var m=human(s);var other=s.tournament().pending().stream().filter(v->!v.equals(m)).findFirst().orElseThrow();
            var win=result(m,0);
            var snapshot=s.freezeLoot(m,m.first()==0?s.humanDeck():s.players().get(m.first()).deck(),m.second()==0?s.humanDeck():s.players().get(m.second()).deck());
            check(s.stageAnteChoice(win,snapshot),"winner chooses on human win");
            var store=new LuteSaveStore(tmp.resolve("winner"));store.save(s);s=store.load().session();
            check(s.rewards().winnerChoosesAnte()&&s.pendingAnte()!=null,"winner choice survives V27 restart");
            var picks=new ArrayList<LuteAnte.Pick>();var plan=s.pendingAntePlan();
            while(picks.size()<plan.total()){var choices=plan.options(picks);picks.add(choices.get(choices.size()-1));}
            s.recordTournament(win,catalog,s.chosenAnte(picks));s.recordTournament(result(other,other.first()),catalog);
            check(s.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.ANTE&&a.transfer().picks().equals(picks)),"exact selected Ante claimed");
            store.save(s);check(store.load().session().awards().equals(s.awards()),"winner Ante replay exact");
            String source=base.sets().get(0);
            var restricted=config(true,false,false,Set.of(source),Map.of(),true);
            s=new LutePracticeSession(LuteStartingEvent.create(base,4,seed,catalog),seed,base);
            s.configureSeries(LuteSeries.Mode.CAREER);s.startTournament(opts,restricted);
            while(!s.tournament().finished())for(var game:List.copyOf(s.tournament().pending()))s.recordTournament(result(game,game.first()==0?game.second():game.first()),catalog);
            check(s.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.REINFORCEMENT).flatMap(a->a.cards().stream()).allMatch(c->c.getEdition().equals(source)),"restricted Reinforcement source honored");
            var next=s.continueSeries(UUID.randomUUID().toString());
            check(next.series().prior().get(0).recoveries()==1&&next.series().trackedTournaments()==1,"career reinforcement count and medals carried");
            store=new LuteSaveStore(tmp.resolve("career"));store.save(next);next=store.load().session();
            while(!next.tournament().finished())for(var game:List.copyOf(next.tournament().pending()))next.recordTournament(result(game,game.first()==0?game.second():game.first()),catalog);
            check(next.awards().stream().noneMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT),"career cap does not reset");
            var presets=new LutePresetStore(tmp.resolve("presets"));presets.remember(LuteEventOptions.from(next));check(presets.last().options().equals(LuteEventOptions.from(next)),"extended preset roundtrip");
            var sets=List.of("FIN","TDM");
            var pool=LuteSealedPool.settings(sets,Map.of("FIN",3,"TDM",3),40);
            var booster=config(true,false,false,Set.of(),Map.of("FIN",1,"TDM",1),false);
            var opened=LuteRewardCards.reinforcements(booster,pool,"FIN",List.of(),List.of(),new Random(42));
            check(opened.size()>=20&&opened.stream().noneMatch(LuteCollectionLimit::basic),"independent real mixed boosters");
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);for(var r:Rarity.values())rules.put(r,new Rule(r==Rarity.COMMON?23:0,false));
            var settings=new Settings(sets,Distribution.EVERYONE_RANDOM,"FIN",rules,true,40,new LuteColorPlan(31,LuteColorPlan.SAME,true),Map.of("FIN",4,"TDM",4),true);
            var stock=LuteSharedSupply.create(settings,4,LuteForgeCatalog.cards(sets));
            var reserve=stock.available(List.of());
            var reserved=new LuteReinforcementReserve.Budget(settings,LuteReinforcementReserve.amounts(booster,1),booster,1);
            reserved.validate(reserve);
            var pack=reserve.reinforcement(booster,settings,List.of(),new Random(876),reserved,LuteColorPlan.UNRESTRICTED);
            check(pack.cards().size()>=20&&pack.cards().stream().allMatch(c->sets.contains(c.getEdition())),"finite protected mixed booster draws exact stock");
            var sourceCfg=config(true,false,false,Set.of("FIN"),Map.of(),false);
            var restrictedDraw=reserve.reinforcement(sourceCfg,settings,List.of(),new Random(42),null);
            check(restrictedDraw.cards().size()==2&&restrictedDraw.cards().stream().allMatch(c->c.getEdition().equals("FIN")),"shared restricted rarity draw");
            // Safety-limit career has no champion, but can continue with entirely new pools.
            var br=new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,4,0,0,1,Format.BO1);
            var brs=new LutePracticeSession(LuteStartingEvent.createShared(settings,4,seed,stock),seed,settings);
            brs.configureShared(stock);brs.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));brs.configureRecycling(true);brs.configureSeries(LuteSeries.Mode.CAREER);brs.startTournament(br,config(false,true,false,Set.of(),Map.of(),false));
            for(var game:List.copyOf(brs.tournament().pending()))brs.recordTournament(result(game,game.first()),List.of());
            check(brs.tournament().finished()&&brs.canContinueSeries(),"Battle Royal Career can continue");
            var fresh=brs.continueSeries(UUID.randomUUID().toString());
            check(fresh.series().number()==2&&fresh.tournament().survivors().size()==4&&fresh.awards().isEmpty()&&fresh.rivalNames().equals(brs.rivalNames())&&fresh.owned(0).size()==23,"fresh Battle Royal pools and roster");
            store=new LuteSaveStore(tmp.resolve("battlecareer"));store.save(fresh);check(store.load().session().series().equals(fresh.series()),"Battle Royal Career metadata saves");
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
}
