package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;

/** Real and synthetic opening color capacity, physical stock and save checks. */
final class LuteColorCheck {
    private static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        System.out.println("[LUTE COLOR OK] "+name);
    }
    private static void rejects(Runnable action,String contains){
        try{action.run();throw new AssertionError("Unexpected allocation success");}
        catch(IllegalArgumentException ex){check(ex.getMessage().contains(contains),"Rejected: "+ex.getMessage());}
    }
    private static List<Card<String>> names(String prefix,int n,int mask,boolean land){
        var out=new ArrayList<Card<String>>();
        for(int i=0;i<n;i++)out.add(new Card<>(prefix+i,"S",Rarity.COMMON,false,prefix+i,mask,land));
        return out;
    }
    private static Map<Rarity,Rule> rules(int m,int r,int u,int c,boolean singleton){
        var out=new EnumMap<Rarity,Rule>(Rarity.class);
        var quantities=new int[]{m,r,u,c};for(var rarity:Rarity.values())out.put(rarity,new Rule(quantities[rarity.ordinal()],singleton));return out;
    }
    private static Settings settings(List<String> sets,Map<Rarity,Rule> rules,LuteColorPlan colors){
        return new Settings(sets,Distribution.EVERYONE_RANDOM,sets.get(0),rules,true,40,colors);
    }
    private static <T> void verify(List<List<Card<T>>> pools,Settings settings,int maxCopies){
        var all=new HashMap<String,Integer>();
        for(int i=0;i<pools.size();i++){
            var pool=pools.get(i);int mask=settings.colors().mask(i);
            check(pool.stream().allMatch(c->LuteColorPlan.fits(c.colors(),mask)),"Seat "+i+" respects "+LuteColorPlan.shortName(mask));
            check(pool.stream().filter(c->!c.land()).count()>=23,"Seat "+i+" has 23+ spells");
            for(var rarity:Rarity.values()){
                var cards=pool.stream().filter(c->c.rarity()==rarity).toList();var rule=settings.rules().get(rarity);
                if(cards.size()!=rule.quantity()||rule.singleton()&&cards.stream().map(Card::name).distinct().count()!=cards.size())
                    throw new AssertionError("Rarity or singleton violation");
            }
            for(var card:pool)if(all.merge(card.name(),1,Integer::sum)>maxCopies)throw new AssertionError("Global stock exceeded");
        }
        check(true,"Exact rarity quantities and global/personal limits");
    }
    private static void synthetic(){
        var config=settings(List.of("S"),rules(0,0,0,24,true),new LuteColorPlan(1,2));
        var stock=new ArrayList<>(names("neutral",24,0,false));stock.addAll(names("red",72,8,false));
        rejects(()->LuteColorAllocation.shared(config,4,new LuteSharedStock<>(config.sets(),1,stock),new Random(31),LuteReinforcementReserve.zero()),"joint color allocation");
        var lands=new ArrayList<>(names("white",10,1,false));lands.addAll(names("white-land",50,1,true));
        rejects(()->LuteColorAllocation.shared(config,2,new LuteSharedStock<>(config.sets(),1,lands),new Random(31),LuteReinforcementReserve.zero()),"nonlands");
        var good=new ArrayList<>(names("white",28,1,false));good.addAll(names("blue",78,2,false));good.addAll(names("neutral",8,0,false));
        var finite=new LuteSharedStock<>(config.sets(),1,good);
        var budget=LuteRewardConfig.values(0,0,0,10);
        var pools=LuteColorAllocation.shared(config,4,finite,new Random(31),budget);
        verify(pools,config,1);check(finite.remaining(pools).size()>=10,"Physical reinforcement reserve retained");
        // Exact fresh-name floor under global Doubleton: 48 names used twice,
        // 12 entirely untouched; using random names separately would strand recovery packs.
        var two=settings(List.of("S"),rules(0,0,0,24,true),new LuteColorPlan(3,LuteColorPlan.SAME));
        var doubleStock=new LuteSharedStock<>(two.sets(),2,names("WU",60,3,false));
        var d=LuteColorAllocation.shared(two,4,doubleStock,new Random(12),LuteRewardConfig.values(0,0,0,12));
        verify(d,two,2);
        var remaining=doubleStock.remaining(d);
        check(remaining.size()==24&&remaining.stream().map(Card::name).distinct().count()==12,"12 whole names (24 copies) protected");
        var repeat=LuteColorAllocation.shared(two,4,doubleStock,new Random(12),LuteRewardConfig.values(0,0,0,12));
        check(d.equals(repeat),"Seeded deal reproducible");
        var flexible=settings(List.of("S"),rules(0,0,0,24,false),new LuteColorPlan(3,LuteColorPlan.BALANCED));
        var large=new LuteSharedStock<>(flexible.sets(),8,names("neutral",100,0,false));
        var l=LuteColorAllocation.shared(flexible,32,large,new Random(12),LuteRewardConfig.values(0,0,0,32));
        verify(l,flexible,8);check(large.remaining(l).size()==32,"32-player exact shared reserve");
    }
    static void run(){
        synthetic();
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-colors");
            var sets=List.of("FIN","TDM","FRA","BLB","DSK","MKM");
            var catalog=LuteForgeCatalog.cards(sets);
            var rules=rules(0,2,8,25,true);
            var config=settings(sets,rules,new LuteColorPlan(3,LuteColorPlan.BALANCED));
            var stock=LuteSharedSupply.create(config,2,catalog);
            var t=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,LuteMatchSeries.Format.BO1);
            var rewards=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                    LuteRewardConfig.values(0,0,1,2),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                    LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2));
            var trade=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true);
            var budget=LuteReinforcementReserve.amounts(t,rewards,LuteSeries.Mode.CAREER);
            var choice=new LuteSetChoices(sets,catalog);
            check(choice.colorProblem(config,4,2,budget)==null,"UI allocator checks real selected stock");
            var dealt=stock.deal(config,4,new Random(815),budget);
            verify(dealt,config,2);
            for(var mode:List.of(0,1,2)){
                boolean shared=mode!=0,protect=mode==2;
                var roster=shared?LuteStartingEvent.createShared(config,4,815,stock,protect?budget:LuteReinforcementReserve.zero())
                        :LuteStartingEvent.create(config,4,815,catalog);
                for(var p:roster){
                    int mask=config.colors().mask(p.id());
                    check(p.startingPool().stream().allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),mask)),"Real seat "+p.id()+" opens on-color");
                    if(p.id()>0){
                        check(p.deck().getMain().countAll()==40&&LutePracticeSession.ownershipProblem(p.startingPool(),p.deck())==null,"Legal initial AI deck");
                        check(p.deck().getMain().toFlatList().stream().allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),mask)),"Initial AI deck stays in assigned colors");
                    }
                }
                var session=new LutePracticeSession(roster,815,config);
                if(shared)session.configureShared(stock);
                session.configureSeries(LuteSeries.Mode.CAREER);
                session.configureProtection(protect);
                session.startTournament(t,rewards);session.configureTrading(trade);
                var saveDir=dir.resolve("save"+mode);var save=new LuteSaveStore(saveDir);
                save.save(session);var restored=save.load().session();
                check(restored.settings().equals(config)&&restored.protectReinforcements()==protect&&restored.sharedStock()==shared,"V16 restores palette, stock and protection independently");
                check(java.nio.ByteBuffer.wrap(Files.readAllBytes(saveDir.resolve("practice.lute"))).getInt(4)==16,"Color save uses V16");
                var preset=new LutePresetStore(dir.resolve("preset"+mode));preset.remember(LuteEventOptions.from(session));
                check(preset.last().options().equals(LuteEventOptions.from(session)),"V8 preset round-trips complete configuration");
                for(var m:List.copyOf(restored.tournament().pending()))restored.recordTournament(LuteTournament.Result.forfeit(m,m.first()==0?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST),catalog);
                save.save(restored);var again=save.load().session();
                check(again.awards().equals(restored.awards())&&again.owned(0).equals(restored.owned(0)),"Post-reward save restores exact ownership without locking future colors");
                if(mode==2){
                    while(!again.tournament().finished())for(var m:List.copyOf(again.tournament().pending()))again.recordTournament(LuteTournament.Result.forfeit(m,m.first()==0?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST),catalog);
                    if(again.canContinueSeries()){
                        var successor=again.continueSeries(UUID.randomUUID().toString());check(successor.settings().colors().equals(config.colors()),"Career retains same seat palettes");
                        var newSave=new LuteSaveStore(dir.resolve("career"));newSave.save(successor);check(newSave.load().session().settings().colors().equals(config.colors()),"Carried evolved collections may include other colors");
                    }else throw new AssertionError("Expected ample protected career stock");
                }
            }
            var practice=new LutePracticeSession(LuteStartingEvent.create(config,4,819,catalog),819,config);
            var practiceDir=dir.resolve("practice");var practiceSave=new LuteSaveStore(practiceDir);
            practiceSave.save(practice);check(practiceSave.load().session().settings().equals(config),"Color-enabled practice saves without tournament journal");
            var practicePreset=new LutePresetStore(dir.resolve("practice-preset"));practicePreset.remember(LuteEventOptions.from(practice));
            check(practicePreset.last().options().equals(LuteEventOptions.from(practice)),"Color-only practice preset preserves disabled tournament features");
            // New independent rival choices must preserve the explicitly chosen human set,
            // exact assigned masks, and both locked/unlocked save layouts.
            int n=0;
            for(var plan:List.of(new LuteColorPlan(LuteColorPlan.UNRESTRICTED,LuteColorPlan.BALANCED),
                    new LuteColorPlan(LuteColorPlan.UNRESTRICTED,LuteColorPlan.THREE_COLORS),
                    new LuteColorPlan(LuteColorPlan.UNRESTRICTED,LuteColorPlan.TWO_OR_THREE,true),
                    new LuteColorPlan(6,LuteColorPlan.UNRESTRICTED))){
                var independent=new Settings(sets,Distribution.HUMAN_CHOOSES,"FIN",rules,true,40,plan);
                // A human color choice may be incompatible with FIN; use random distribution
                // for that case, so we test actual generation instead of bypassing validation.
                if(plan.human()!=LuteColorPlan.UNRESTRICTED)independent=settings(sets,rules,plan);
                var roster=LuteStartingEvent.create(independent,4,501+n,catalog);
                if(plan.human()==LuteColorPlan.UNRESTRICTED)check(roster.get(0).edition().equals("FIN"),"Unrestricted human retains chosen expansion");
                for(var player:roster){
                    int mask=plan.mask(player.id());
                    check(player.startingPool().stream().allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),mask)),"New mode "+plan.ai()+" seat "+player.id()+" respects palette");
                    if(player.id()>0)check(player.deck().getMain().countAll()==40&&player.deck().getMain().toFlatList().stream().allMatch(c->LuteColorPlan.fits(LuteColorPlan.colors(c),mask)),"New mode legal opening rival deck");
                }
                var current=new LutePracticeSession(roster,501+n,independent);
                var path=dir.resolve("flexible"+n);var saved=new LuteSaveStore(path);
                saved.save(current);check(saved.load().session().settings().equals(independent),"V19 practice round-trip with new color option");
                check(java.nio.ByteBuffer.wrap(Files.readAllBytes(path.resolve("practice.lute"))).getInt(4)==19,"New color options use V19 only");
                var preset=new LutePresetStore(dir.resolve("flexible-preset"+n));preset.remember(LuteEventOptions.from(current));
                check(preset.last().options().equals(LuteEventOptions.from(current)),"V11 preset round-trip with new color option");n++;
            }
            check(LuteColorPlan.TRIPLES.size()==10&&LuteColorPlan.TRIPLES.stream().distinct().count()==10&&LuteColorPlan.TRIPLES.stream().allMatch(m->Integer.bitCount(m)==3),"Ten distinct three-color palettes");
            rejects(()->new LuteColorPlan(6,LuteColorPlan.UNRESTRICTED,true),"Invalid rival");
            // Explicit human set incompatibility is not silently randomized.
            var impossible=new Settings(sets,Distribution.HUMAN_CHOOSES,"FIN",rules(100,0,0,24,true),true,40,new LuteColorPlan(1,1));
            rejects(()->LuteColorAllocation.validateIndependent(impossible,4,catalog),"No selected set supports");
            System.out.println("LUTE OPENING COLORS CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Color integration check failed",ex);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}catch(Exception ignored){}}
    }
}
