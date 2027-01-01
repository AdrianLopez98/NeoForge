package forge.neo.lute;

import forge.deck.Deck;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteCollectionLimitCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE CAP OK] "+label);
    }
    private static void refuse(Runnable attempt,String label){
        try{attempt.run();}catch(IllegalArgumentException|IllegalStateException ex){check(true,label);return;}
        throw new AssertionError(label);
    }
    private static LuteTournament.Match human(LutePracticeSession s){
        return s.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
    }
    private static LuteTournament.Result loss(LuteTournament.Match m){
        return LuteTournament.Result.forfeit(m,m.first()==0?Outcome.SECOND:Outcome.FIRST);
    }
    private static List<PaperCard> chooseDiscard(LutePracticeSession s,int amount){
        return s.owned(0).stream().filter(p->!LuteCollectionLimit.basic(p)).limit(amount).toList();
    }
    private static void deckChecks(LutePracticeSession s){
        for(var name:s.deckNames())check(LutePracticeSession.ownershipProblem(s.owned(0),s.deck(name))==null,"exact ownership in "+name);
        for(var p:s.players())if(p.id()>0)check(s.collectionExcess(p.id())==0&&p.deck().getMain().countAll()==s.settings().deckSize()
                &&LutePracticeSession.ownershipProblem(s.owned(p.id()),p.deck())==null,"AI "+p.id()+" within cap with legal main");
    }
    static void run(Settings base,List<Card<PaperCard>> catalog) {
        Path dir=null;
        try{
            refuse(()->new LuteCollectionLimit(40).validateFor(base),"cap below opening pool refused");
            dir=Files.createTempDirectory("lute-cap");
            var spell=catalog.stream().map(Card::value).filter(LuteCollectionLimit::spell).findFirst().orElseThrow();
            var land=catalog.stream().map(Card::value).filter(p->!LuteCollectionLimit.basic(p)&&!LuteCollectionLimit.spell(p)).findFirst().orElseThrow();
            var extreme=new Deck("Land-heavy AI");
            extreme.getMain().add(spell,20);extreme.getMain().add(land,20);
            extreme.getOrCreate(forge.deck.DeckSection.Sideboard).add(spell,3);
            var extremeOwned=new ArrayList<>(extreme.getMain().toFlatList());extremeOwned.addAll(extreme.getOrCreate(forge.deck.DeckSection.Sideboard).toFlatList());
            var extremeLimit=new LuteCollectionLimit(40);
            var extremeDrops=extremeLimit.selectAi(extremeOwned,extreme,23);
            var extremeLeft=extremeLimit.remove(extremeOwned,extremeDrops,23);
            var repaired=LuteCollectionLimit.keepAi(1,land.getEdition(),extreme,extremeLeft,extremeDrops,40);
            check(extremeDrops.size()==3&&extremeDrops.stream().allMatch(p->p.equals(land))&&repaired.getMain().countAll()==40&&LutePracticeSession.ownershipProblem(extremeLeft,repaired)==null,
                "land-heavy AI at exact deck-size cap preserves spell floor and rebuilds legal deck");
            for(boolean shared:List.of(false,true)){
                long seed=2734;
                var settings=new Settings(base.sets(),shared?Distribution.EVERYONE_RANDOM:base.distribution(),base.humanSet(),base.rules(),true,40);
                var stock=shared?LuteSharedSupply.create(settings,2,catalog):null;
                var s=new LutePracticeSession(shared?LuteStartingEvent.createShared(settings,4,seed,stock):LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
                if(shared){s.configureShared(stock);s.configureSeries(LuteSeries.Mode.CAREER);}
                s.configureCollectionLimit(new LuteCollectionLimit(57));
                var cfg=new LuteRewardConfig(true,true,new LuteRewardPolicy.Recovery(1,2),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                        LuteRewardConfig.values(0,0,0,5),new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                        shared?LuteRewardConfig.LootSource.ANTE_COLLECTION_FIRST:LuteRewardConfig.LootSource.ENTIRE_POOL,
                        LuteRewardConfig.values(0,0,0,100),LuteRewardConfig.values(0,0,0,2));
                s.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1),cfg);
                s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true));
                s.restoreHumanDeck(LuteStartingEvent.aiDeck(0,s.players().get(0).edition(),s.owned(0),40));
                s.createDeck("Alternative");s.switchDeck("Deck 1");
                check(s.collectionExcess(0)==0&&LuteCollectionLimit.count(s.owned(0))==57,"deck builds and basic lands do not increase cap count");
                var my=human(s);var other=s.tournament().pending().stream().filter(m->!m.equals(my)).findFirst().orElseThrow();
                s.recordTournament(loss(my),catalog);
                s.recordTournament(LuteTournament.Result.forfeit(other,Outcome.FIRST),catalog);
                check(s.collectionExcess(0)==(shared?3:5)&&s.canDiscard()&&s.deckProblem().contains("Collection limit"),"human may retain overflow until ready; match is blocked");
                check(s.discards().stream().anyMatch(d->d.player()>0),"AI automatically trimmed excess");
                deckChecks(s);
                var store=new LuteSaveStore(dir.resolve(shared?"shared":"independent"));store.save(s);
                var v=java.nio.ByteBuffer.wrap(Files.readAllBytes(dir.resolve(shared?"shared":"independent").resolve("practice.lute"))).getInt(4);
                check(v==13,"capped events use new save version");
                var loaded=store.load().session();
                check(loaded.collectionExcess(0)==s.collectionExcess(0)&&loaded.discards().equals(s.discards()),"over-limit state and automatic discards resume");
                refuse(()->loaded.recordTournament(loss(human(loaded)),catalog),"cannot bypass cap through match API");
                var prior=loaded.owned(0);var decks=loaded.deckState();
                var before=loaded.sharedRemaining();
                var drop=chooseDiscard(loaded,1);
                var discarded=loaded.discard(drop);
                check(loaded.collectionExcess(0)==s.collectionExcess(0)-1,"human may discard a single exact copy");
                if(shared){
                    var r=LuteTradeCards.rarity(drop.get(0));
                    check(loaded.sharedRemaining().get(r)==before.get(r)+1,"human discard returns exact shared copy");
                }
                loaded.rollbackDiscard(discarded,decks,prior);
                check(loaded.owned(0).equals(prior)&&loaded.sharedRemaining().equals(before),"failed save rollback restores ownership and stock");
                loaded.discard(drop);
                var offer=loaded.owned(0).stream().filter(p->LuteTradeCards.rarity(p)==Rarity.COMMON).limit(2).toList();
                loaded.trade(offer,LuteTradeCards.Color.ANY,catalog);
                check(loaded.collectionExcess(0)==s.collectionExcess(0)-2,"trade also reduces overflow");
                loaded.discard(chooseDiscard(loaded,loaded.collectionExcess(0)));
                check(!loaded.canDiscard()&&loaded.collectionExcess(0)==0,"cap satisfied; no forced excess discard");
                refuse(()->loaded.discard(chooseDiscard(loaded,1)),"cannot discard more than excess");
                deckChecks(loaded);store.save(loaded);
                var restored=store.load().session();
                check(restored.discards().equals(loaded.discards())&&restored.trades().equals(loaded.trades())
                        &&restored.owned(0).equals(loaded.owned(0))&&restored.sharedRemaining().equals(loaded.sharedRemaining()),"discard/trade/discard chronology restores exact holdings and reserve");
                var preset=new LutePresetStore(dir.resolve(shared?"shared":"independent"));
                preset.remember(LuteEventOptions.from(restored));
                check(preset.last().options().collectionLimit().maximum()==57,"maximum survives saved settings");
            }
            System.out.println("LUTE COLLECTION LIMIT CHECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Collection limit test failed",ex);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(Exception ignored){}}
    }
}
