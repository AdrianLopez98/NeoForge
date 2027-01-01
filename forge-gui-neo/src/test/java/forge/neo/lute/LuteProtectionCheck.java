package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteProtectionCheck {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        System.out.println("[LUTE PROTECTION OK] "+message);
    }
    private static LuteRewardConfig config(int frequency,int max,boolean ai,int qty,boolean ante){
        return new LuteRewardConfig(true,ai,new LuteRewardPolicy.Recovery(frequency,max),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                LuteRewardConfig.values(0,0,0,qty),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                ante?LuteRewardConfig.LootSource.ANTE_COLLECTION_FIRST:LuteRewardConfig.LootSource.ENTIRE_POOL,
                LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,10));
    }
    private static LutePracticeSession create(Settings settings,LuteSharedSupply stock,LuteTournament.Settings t,
            LuteRewardConfig cfg,LuteSeries.Mode mode,boolean recycle){
        long seed=815;
        var budget=LuteReinforcementReserve.amounts(t,cfg,mode);
        var s=new LutePracticeSession(LuteStartingEvent.createShared(settings,t.players(),seed,stock,budget),seed,settings);
        s.configureShared(stock);s.configureSeries(mode);s.configureRecycling(recycle);s.configureProtection(true);
        s.startTournament(t,cfg);s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
        s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),40));
        return s;
    }
    private static void round(LutePracticeSession s,List<Card<PaperCard>> catalog){
        for(var m:List.copyOf(s.tournament().pending()))s.recordTournament(LuteTournament.Result.forfeit(m,m.first()==0?Outcome.SECOND:Outcome.FIRST),catalog);
    }
    private static LutePracticeSession restore(LutePracticeSession s,Path path)throws Exception{
        var store=new LuteSaveStore(path);store.save(s);var r=store.load().session();
        check(r.protectReinforcements()&&r.recycleEliminated()==s.recycleEliminated()&&r.protectedRemaining().equals(s.protectedRemaining())&&r.sharedRemaining().equals(s.sharedRemaining())&&r.awards().equals(s.awards()),"Exact protected state and awards restored");
        check(java.nio.ByteBuffer.wrap(Files.readAllBytes(path.resolve("practice.lute"))).getInt(4)==15,"Protected save V15");
        return r;
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        Path dir=null;
        try{
            dir=Files.createTempDirectory("lute-protection");
            var swiss8=new LuteTournament.Settings(LuteTournament.Format.SWISS,8,0,0,5,Format.BO1);
            check(LuteReinforcementReserve.packs(swiss8,config(1,1,true,10,false),LuteSeries.Mode.STANDALONE)==8&&
                LuteReinforcementReserve.firstRoundPacks(swiss8,config(1,1,true,10,false),LuteSeries.Mode.STANDALONE)==4,"8-player first round four packs; whole event eight");
            check(LuteReinforcementReserve.packs(swiss8,config(2,2,true,10,false),LuteSeries.Mode.STANDALONE)==8,"Every second loss bounded by aggregate losses");
            check(LuteReinforcementReserve.packs(swiss8,config(2,2,false,10,false),LuteSeries.Mode.STANDALONE)==2,"Human-only budget");
            var bracket=new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,8,2,0,0,Format.BO1);
            check(LuteReinforcementReserve.packs(bracket,config(1,1,true,10,false),LuteSeries.Mode.STANDALONE)==8,"Double elimination accounts for nonfinal losses");
            var t=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1);
            var cfg=config(1,1,true,2,false);
            for(int global:List.of(1,2)){
                for(boolean singleton:List.of(false,true)){
                    var rules=new EnumMap<Rarity,Rule>(base.rules());rules.put(Rarity.COMMON,new Rule(30,singleton));
                    var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.humanSet(),rules,true,40);
                    var budget=LuteReinforcementReserve.amounts(t,cfg,LuteSeries.Mode.STANDALONE);
                    var canonical=LuteSharedSupply.create(settings,global,catalog);
                    var tight=new ArrayList<PaperCard>();
                    for(var r:Rarity.values()){
                        int names=(4*rules.get(r).quantity()+LuteReinforcementReserve.copies(r,rules,global,budget)+global-1)/global;
                        var prints=canonical.representatives().stream().filter(c->LuteTradeCards.rarity(c)==r).limit(names).toList();
                        check(prints.size()==names,"Enough "+r+" fixture names");
                        tight.addAll(prints);
                    }
                    var supply=new LuteSharedSupply(settings,global,tight);
                    var missing=tight.stream().filter(c->LuteTradeCards.rarity(c)==Rarity.COMMON).findFirst().orElseThrow();
                    var insufficient=new ArrayList<>(tight);insufficient.remove(missing);
                    try{new LuteSharedSupply(settings,global,insufficient).deal(settings,4,new Random(815),budget);
                        throw new AssertionError("Shortage accepted");}
                    catch(IllegalArgumentException ex){check(true,"One name short: protected generation blocked");}
                    boolean recycle=global==2&&singleton;
                    var s=create(settings,supply,t,cfg,LuteSeries.Mode.STANDALONE,recycle);
                    int protectedCopies=LuteReinforcementReserve.copies(Rarity.COMMON,rules,global,budget);
                    check(s.sharedRemaining().get(Rarity.COMMON)==protectedCopies,"Exact common holdback after deal");
                    var available=supply.available(s.players().stream().map(LuteStartingEvent.Participant::startingPool).toList());
                    check(!available.ordinaryCandidates(Rarity.COMMON,null).isEmpty(),"Held stock released after opening");
                    check(s.protectedRemaining().equals(LuteReinforcementReserve.zero()),"No live holdback");
                    round(s,catalog);
                    s=restore(s,dir.resolve(global+"-"+singleton+"-first"));
                    if(global==1){
                        var offer=s.owned(0).stream().filter(c->LuteTradeCards.rarity(c)==Rarity.COMMON).limit(2).toList();
                        // A depleted reserve may still have no legal replacement.
                        var pre=s.owned(0);try{s.trade(offer,LuteTradeCards.Color.ANY,catalog);}catch(IllegalArgumentException ex){check(s.owned(0).equals(pre),"Blocked trade spends nothing");}
                    }
                    while(!s.tournament().finished())round(s,catalog);
                    check(s.awards().stream().filter(a->a.kind()==LuteRewardCards.Kind.REINFORCEMENT).allMatch(a->a.cards().size()<=2),"Grants never exceed configured count");
                    s=restore(s,dir.resolve(global+"-"+singleton+"-final"));
                    var preset=new LutePresetStore(dir.resolve(global+"-"+singleton));preset.remember(LuteEventOptions.from(s));
                    check(preset.last().options().protectReinforcements()&&preset.last().options().recycleEliminated()==recycle,"V7 preset remembers both independent options");
                }
            }
            // Actual return and Ante transactions must compose with untouched-name protection.
            var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.humanSet(),base.rules(),true,40);
            var supply=LuteSharedSupply.create(settings,2,catalog);
            var doubleBracket=new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,4,2,0,0,Format.BO1);
            var mixed=create(settings,supply,doubleBracket,config(1,1,true,2,true),LuteSeries.Mode.STANDALONE,true);
            while(!mixed.tournament().finished())round(mixed,catalog);
            check(!mixed.recycled().isEmpty()&&mixed.awards().stream().anyMatch(a->a.kind()==LuteRewardCards.Kind.ANTE),"Ante plus elimination recycling plus protection");
            restore(mixed,dir.resolve("mixed"));
            // Opening stock is not reserved again on continuation.
            var career=create(settings,supply,t,config(1,1,true,2,false),LuteSeries.Mode.CAREER,false);
            while(!career.tournament().finished())round(career,catalog);
            career=restore(career,dir.resolve("career"));
            check(career.canContinueSeries(),"Ample stock allows protected career continuation");
            var next=career.continueSeries(UUID.randomUUID().toString());
            check(next.protectReinforcements()&&next.protectedRemaining().equals(LuteReinforcementReserve.zero()),"No new holdback");
            var tightRules=new EnumMap<Rarity,Rule>(base.rules());tightRules.put(Rarity.COMMON,new Rule(30,false));
            var tightSettings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.humanSet(),tightRules,true,40);
            var tightBudget=LuteReinforcementReserve.amounts(t,cfg,LuteSeries.Mode.CAREER);
            var tightCanonical=LuteSharedSupply.create(tightSettings,1,catalog);
            var tightCards=new ArrayList<PaperCard>();
            for(var r:Rarity.values())tightCards.addAll(tightCanonical.representatives().stream()
                    .filter(c->LuteTradeCards.rarity(c)==r).limit(4*tightRules.get(r).quantity()+tightBudget.get(r)).toList());
            var tightCareer=create(tightSettings,new LuteSharedSupply(tightSettings,1,tightCards),t,cfg,LuteSeries.Mode.CAREER,false);
            while(!tightCareer.tournament().finished())round(tightCareer,catalog);
            check(tightCareer.canContinueSeries()&&tightCareer.continuationReserveProblem()==null,"Depleted reserve does not end career");
            restore(tightCareer,dir.resolve("tight-career"));
            System.out.println("LUTE PROTECTED RESERVE CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Protection check failed",ex);}
        finally{if(dir!=null)try(var paths=Files.walk(dir)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);}catch(Exception ignored){}}
    }
}
