package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;

final class LuteOpeningExpansionCheck {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);System.out.println("[LUTE OPENING OK] "+msg);}
    private static void refuses(Runnable run,String msg){try{run.run();throw new AssertionError(msg);}catch(IllegalArgumentException expected){check(true,msg);}}
    private static Settings pool(List<String> sets,Map<String,Integer> quantities,Map<Rarity,Rule> rules,Set<String> opening,LuteColorPlan colors){
        return new Settings(sets,Distribution.EVERYONE_RANDOM,sets.get(0),rules,true,40,colors,quantities,true,Map.of(),opening);
    }
    static void run(){
        Path folder=null;
        try{
            folder=Files.createTempDirectory("lute-opening-sets");
            var sets=List.of("FRA","FRC","FIN");
            var quantities=Map.of("FRA",2,"FRC",1,"FIN",2);
            var rules=new EnumMap<Rarity,Rule>(Rarity.class);
            int i=0;int[] counts={3,9,15,30};for(var r:Rarity.values())rules.put(r,new Rule(counts[i++],false));
            var selected=new Settings(sets,Distribution.EVERYONE_RANDOM,sets.get(0),rules,true,40,LuteColorPlan.NONE,quantities,true,Map.of(),Map.of("FRA",1,"FIN",1));
            check(selected.partialOpening()&&selected.openingQuantity("FRA")==1&&selected.openingQuantity("FIN")==1&&selected.openingQuantity("FRC")==0,"two of five expansion copies enter opening stock");
            refuses(()->new Settings(sets,Distribution.EVERYONE_RANDOM,sets.get(0),rules,true,40,LuteColorPlan.NONE,quantities,true,Map.of(),Map.of("FRA",3)),"opening quantity cannot exceed full stock");
            var cards=LuteForgeCatalog.cards(sets);
            var stock=LuteSharedSupply.create(selected,2,cards);
            var all=pool(sets,quantities,rules,Set.copyOf(sets),LuteColorPlan.NONE);
            check(!all.restrictedOpening()&&all.openingSets().equals(sets),"all selections normalize to existing unrestricted behavior");
            refuses(()->pool(sets,quantities,rules,Set.of("M21"),LuteColorPlan.NONE),"invalid external set rejected");
            check(stock.savedStock().equals(LuteSharedSupply.create(all,2,cards).savedStock()),"full stock identical with opening restriction");
            var t=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                LuteRewardConfig.values(0,0,0,1),LuteRewardPolicy.Victory.defaults(),LuteRewardConfig.LootSource.ENTIRE_POOL,
                LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,1,3,5),0,false,false,Set.of("FRC"),Map.of(),false);
            int grants=LuteReinforcementReserve.packs(t,rewards,LuteSeries.Mode.CAREER);
            var roster=LuteStartingEvent.createSharedProtected(selected,4,613,stock,rewards,grants);
            check(roster.stream().allMatch(p->p.startingPool().size()==57&&p.startingPool().stream().allMatch(c->!c.getEdition().equals("FRC"))),"every seat opens only FRA and FIN with exact quotas");
            var openingCounts=new HashMap<PaperCard,Integer>();
            roster.forEach(p->p.startingPool().forEach(c->openingCounts.merge(c,1,Integer::sum)));
            check(openingCounts.values().stream().allMatch(n->n==1),"opening stock permits at most one copy of each FRA/FIN printing across all seats");
            var session=new LutePracticeSession(roster,613,selected);session.configureShared(stock);session.configureSeries(LuteSeries.Mode.CAREER);session.configureProtection(true);
            session.startTournament(t,rewards);session.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true,4,1,LuteTradeConfig.ReserveVisibility.VISIBLE));
            check(session.visibleReserve().stream().filter(c->c.card().getEdition().equals("FRC")).mapToInt(LutePracticeSession.ReserveCard::copies).sum()==stock.savedStock().stream().filter(c->c.getEdition().equals("FRC")).count(),"every FRC copy stays in the reserve");
            check(session.visibleReserve().stream().filter(c->Set.of("FRA","FIN").contains(c.card().getEdition())).allMatch(c->c.copies()>=1)
                && session.visibleReserve().stream().filter(c->Set.of("FRA","FIN").contains(c.card().getEdition())).count()==stock.savedStock().stream().filter(c->Set.of("FRA","FIN").contains(c.getEdition())).distinct().count(),"every second FRA/FIN printing remains in reserve");
            var opts=LuteEventOptions.from(session);var presets=new LutePresetStore(folder.resolve("presets"));presets.remember(opts);
            check(presets.last().options().equals(opts),"restricted preset roundtrip");
            var store=new LuteSaveStore(folder.resolve("event"));store.save(session);var saved=store.load().session();
            check(saved.settings().equals(selected)&&saved.visibleReserve().equals(session.visibleReserve()),"V30 save/reload preserves selection and exact reserve");
            check(java.nio.ByteBuffer.wrap(Files.readAllBytes(folder.resolve("event/practice.lute"))).getInt(4)==30,"partial opening saves use V30");
            var preview=new LuteSetChoices(sets,cards).mixedPreview(selected,4,2,LuteReinforcementReserve.amounts(t,rewards,LuteSeries.Mode.CAREER));
            check(preview.problem()==null&&preview.openingCopies().get(Rarity.COMMON)<preview.capacities().get(Rarity.COMMON).available(),"setup counts opening stock separately");
            var inadequate=pool(sets,quantities,rules,Set.of("FRC"),LuteColorPlan.NONE);
            check(new LuteSetChoices(sets,cards).mixedPreview(inadequate,4,2,LuteReinforcementReserve.zero()).problem()!=null,"reserve-only copies cannot cover opening shortages");
            refuses(()->LuteStartingEvent.createShared(inadequate,4,614,stock),"actual dealer rejects same shortage");
            // Real economy: random trades can obtain FRC and protected source
            // reinforcement is still available despite opening restriction.
            boolean found=false;
            for(int attempt=0;attempt<16&&!found;attempt++){
                var offer=session.owned(0).stream().filter(c->LuteTradeCards.rarity(c)==Rarity.RARE).limit(2).toList();
                if(offer.size()<2)break;
                found=session.trade(offer,LuteTradeCards.Color.ANY,cards).received().getEdition().equals("FRC");
            }
            check(found,"actual random exchange can obtain an excluded expansion");
            for(var m:List.copyOf(session.tournament().pending())){
                int winner=m.first()==0?m.second():m.first();
                session.recordTournament(LuteTournament.Result.forfeit(m,m.first()==winner?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND),cards);
            }
            check(session.awards().stream().anyMatch(a->a.player()==0&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT&&a.cards().stream().anyMatch(c->c.getEdition().equals("FRC"))),"FRC still enters through protected reinforcement");
            store.save(session);saved=store.load().session();check(saved.owned(0).equals(session.owned(0))&&saved.trades().equals(session.trades()),"acquired excluded cards survive save/replay");
            // Battle Royal fresh careers reuse opening rules.
            var brPool=new Settings(sets,Distribution.EVERYONE_RANDOM,sets.get(0),rules,true,40,new LuteColorPlan(31,31,true),quantities,true,Map.of(),Map.of("FRA",1,"FIN",1));
            var br=new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL,4,0,0,1,LuteMatchSeries.Format.BO1);
            var ante=new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                 LuteRewardConfig.values(0,0,0,0),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),LuteRewardConfig.LootSource.ANTE_RANDOM,
                 LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,1));
            var brSession=new LutePracticeSession(LuteStartingEvent.createShared(brPool,4,714,stock),714,brPool);
            brSession.configureShared(stock);brSession.configureRecycling(true);brSession.configureSeries(LuteSeries.Mode.CAREER);brSession.startTournament(br,ante);brSession.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
            for(var m:List.copyOf(brSession.tournament().pending()))brSession.recordTournament(LuteTournament.Result.forfeit(m,LuteMatchSeries.Outcome.FIRST),cards);
            var next=brSession.continueSeries(UUID.randomUUID().toString());
            check(next.players().stream().allMatch(p->p.startingPool().stream().allMatch(c->brPool.openingAllows(c.getEdition()))),"fresh Battle Royal career redeals only selected opening sets");
            var nextCounts=new HashMap<PaperCard,Integer>();
            next.players().forEach(p->p.startingPool().forEach(c->nextCounts.merge(c,1,Integer::sum)));
            check(nextCounts.values().stream().allMatch(n->n==1),"Battle Royal successor respects partial printing quantities");
            new LuteSaveStore(folder.resolve("br")).save(next);
            check(new LuteSaveStore(folder.resolve("br")).load().session().settings().equals(brPool),"restricted Battle Royal successor reloads");
            System.out.println("LUTE OPENING EXPANSIONS PASS");
        }catch(Exception e){throw new IllegalStateException(e);}
        finally{if(folder!=null)try(var paths=Files.walk(folder)){for(var f:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(Exception ignored){}}
    }
}
