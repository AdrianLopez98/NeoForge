package forge.neo.lute;

import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;

/** Real-card multi-event isolation and configuration-only preset regression. */
final class LuteEventLibraryCheck {
    private LuteEventLibraryCheck(){}
    static void run(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog) {
        Path dir=null;
        try {
            dir=Files.createTempDirectory("lute-events-test-");
            var library=new LuteEventLibrary(dir);var presets=new LutePresetStore(dir);
            check(!library.hasEvents()&&library.entries().isEmpty(),"empty library");
            var legacy=make(settings,catalog,41,4);
            var oldStore=new LuteSaveStore(dir);oldStore.save(legacy);
            byte[] legacyBytes=Files.readAllBytes(dir.resolve("practice.lute"));
            check(library.ids().equals(List.of(LuteEventLibrary.LEGACY)),"legacy identified without copying or regeneration");
            var first=make(settings,catalog,42,4); first.configureAiProfiles(List.of("Default","Experimental"));
            var second=make(settings,catalog,43,8);second.configureAiProfiles(List.of("Reckless"));
            var a=library.create("A – Reality draft",first);var b=library.create("B / Swiss",second);
            check(!a.id().equals(b.id())&&library.entries().size()==3,"three isolated events, including legacy");
            var bPath=dir.resolve("events").resolve(b.id()).resolve("practice.lute");
            byte[] bBytes=Files.readAllBytes(bPath);
            var m=first.tournament().pending().get(0);
            first.recordTournament(LuteTournament.Result.forfeit(m,LuteMatchSeries.Outcome.FIRST),catalog);
            library.store(a.id()).save(first);
            check(library.store(a.id()).load().session().tournament().history().size()==1,"active event result persisted");
            check(library.store(b.id()).load().session().tournament().history().isEmpty()&&Arrays.equals(bBytes,Files.readAllBytes(bPath)),"other event byte-identical");
            check(Arrays.equals(legacyBytes,Files.readAllBytes(dir.resolve("practice.lute"))),"legacy primary byte-identical");
            var restored=library.store(a.id()).load().session();
            check(restored.owned(0).equals(first.owned(0))&&restored.rivalNames().equals(first.rivalNames())
                    &&restored.assignedProfiles().equals(first.assignedProfiles()),"exact pool and opponents retained");
            library.rename(a.id(),"Kvothe's tournament");
            check(library.name(a.id()).equals("Kvothe's tournament")&&library.store(a.id()).load().session().seed()==42,"rename keeps identity");
            library.archive(b.id());
            check(!library.ids().contains(b.id())&&Arrays.equals(bBytes,Files.readAllBytes(bPath)),"archive hides but preserves primary");
            library.archive(LuteEventLibrary.LEGACY);
            check(library.ids().equals(List.of(a.id()))&&Arrays.equals(legacyBytes,Files.readAllBytes(dir.resolve("practice.lute"))),"archive legacy without destroying save");
            var lib2=new LuteEventLibrary(dir);
            check(lib2.ids().equals(List.of(a.id()))&&lib2.name(a.id()).equals("Kvothe's tournament"),"independent reopen");
            // Failed/corrupt entry is still listed, not silently lost.
            var corrupt=library.create("Unreadable",second);
            Files.write(dir.resolve("events").resolve(corrupt.id()).resolve("practice.lute"),new byte[]{1,2});
            check(library.entries().stream().anyMatch(e->e.id().equals(corrupt.id())&&!e.readable()),"corrupt event visible and preserved");
            var options=LuteEventOptions.from(first);
            var named=presets.create("My singleton settings",options);
            presets.remember(LuteEventOptions.from(second));
            var p2=new LutePresetStore(dir);
            check(p2.named().get(0).options().equals(options)&&p2.named().get(0).id().equals(named.id()),"named preset exact config");
            check(p2.last().options().equals(LuteEventOptions.from(second)),"last-used independent of named presets");
            p2.delete(named);check(p2.named().isEmpty()&&p2.last()!=null&&lib2.store(a.id()).load().session().tournament().history().size()==1,"deleting preset does not touch tournament or last settings");
            System.out.println("LUTE MULTI-EVENT AND PRESET PASS");
        }catch(Exception e){throw new IllegalStateException("LUTE event library regression",e);}
        finally{
            if(dir!=null)try(var files=Files.walk(dir)){
                for(var file:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);
            }catch(Exception e){throw new IllegalStateException(e);}
        }
    }
    private static LutePracticeSession make(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog,long seed,int players){
        var s=new LutePracticeSession(LuteStartingEvent.create(settings,players,seed,catalog),seed,settings);
        var t=new LuteTournament.Settings(LuteTournament.Format.SWISS,players,2,0,3,LuteMatchSeries.Format.BO2);
        s.startTournament(t,new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,1),
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(1,3,5,10),
                new LuteRewardPolicy.Victory(true,true,2,LuteRewardPolicy.DrawPrize.HALF_CHANCE),
                LuteRewardConfig.LootSource.ENTIRE_POOL,LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,1,3,5)));
        s.configureTrading(new LuteTradeConfig(true,2,4,5,LuteRewardConfig.Scope.ALL_SETS,true));
        return s;
    }
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);System.out.println("[LUTE LIBRARY OK] "+label);
    }
}
