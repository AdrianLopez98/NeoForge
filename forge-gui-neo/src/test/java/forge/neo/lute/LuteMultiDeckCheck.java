package forge.neo.lute;

import forge.deck.*;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteMultiDeckCheck {
    static void run(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog) {
        Path dir=null;
        try{
            var s=new LutePracticeSession(LuteStartingEvent.create(settings,4,781,catalog),781,settings);
            s.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.OWN_SET,true));
            var format=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO2);
            s.startTournament(format,new LuteRewardConfig(true,false,new LuteRewardPolicy.Recovery(1,2),
                    LuteRewardConfig.Scope.OWN_SET,true,LuteRewardConfig.values(1,3,5,10),
                    LuteRewardPolicy.Victory.defaults(),LuteRewardConfig.LootSource.MAIN_DECK,
                    LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,1,3,5)));
            var original=s.owned(0);
            var offer=original.stream().filter(c->LuteTradeCards.rarity(c)==LutePools.Rarity.RARE).limit(2).toList();
            move(s,offer.get(0));s.renameDeck("Deck 1","Control");
            s.createDeck("Aggro");move(s,offer.get(1));
            s.createDeck("Unused");
            check(s.owned(0).equals(original)&&s.deckNames().size()==3,"three builds share one exact owned pool");
            rejected(()->s.createDeck("control"),"case-insensitive duplicate");
            rejected(()->s.createDeck("bad/name"),"unsupported slash");
            s.switchDeck("Control");
            check(s.humanDeck().getName().equals("Control")&&s.humanDeck().getMain().count(offer.get(0))==1,"active switch retains original build");
            var prior=s.deckState();
            check(new HashSet<>(s.tradeAffectedDecks(offer)).equals(Set.of("Control","Aggro")),"trade preview names all affected builds");
            var trade=s.trade(offer,LuteTradeCards.Color.ANY,catalog);
            check(s.owned(0).size()==56,"one transaction, not per-build card spending");
            for(var name:s.deckNames()){
                var deck=s.deck(name);
                check(deck.getMain().isEmpty()&&deck.get(DeckSection.Sideboard).count(trade.received())==1
                        &&LutePracticeSession.ownershipProblem(s.owned(0),deck)==null,"trade reconciles "+name);
            }
            s.rollbackTrade(trade,prior,original);
            check(s.activeDeckName().equals("Control")&&s.deck("Control").getMain().count(offer.get(0))==1
                    &&s.deck("Aggro").getMain().count(offer.get(1))==1&&s.owned(0).equals(original)&&s.trades().isEmpty(),"failed save rollback restores all builds");
            trade=s.trade(offer,LuteTradeCards.Color.ANY,catalog);
            var my=s.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
            var ai=s.tournament().pending().stream().filter(m->!m.equals(my)).findFirst().orElseThrow();
            s.recordTournament(LuteTournament.Result.forfeit(my,my.first()==0?Outcome.SECOND:Outcome.FIRST),catalog);
            var series=new LuteMatchSeries(Format.BO2);series.game(Outcome.FIRST);series.game(Outcome.SECOND);
            s.recordTournament(LuteTournament.Result.played(ai,series),catalog);
            check(s.owned(0).size()==75&&s.awards().size()==1,"match loss adds one reinforcement pool");
            for(var name:s.deckNames())check(LutePracticeSession.ownershipProblem(s.owned(0),s.deck(name))==null,"reward available in "+name);
            move(s,s.owned(0).get(0));
            s.switchDeck("Aggro");move(s,s.owned(0).get(1));s.humanDeck().setComment("Red test build");
            dir=Files.createTempDirectory("lute-decks-");
            var store=new LuteSaveStore(dir);store.save(s);
            var restored=store.load().session();
            check(restored.activeDeckName().equals("Aggro")&&restored.deckNames().equals(s.deckNames())&&restored.owned(0).equals(s.owned(0)),"V9 exact active selection and collection restored");
            for(var name:s.deckNames())check(s.deck(name).getMain().toFlatList().equals(restored.deck(name).getMain().toFlatList()),"exact saved main "+name);
            check(restored.humanDeck().getComment().equals("Red test build"),"deck metadata retained");
            restored.deleteDeck("Aggro");check(!restored.deckNames().contains("Aggro")&&restored.owned(0).equals(s.owned(0)),"active build deletion keeps collection");
            restored.deleteDeck("Unused");rejected(()->restored.deleteDeck("Control"),"last build protected");
            store.save(restored);check(store.load().session().deckNames().equals(List.of("Control")),"deletion persisted");
            System.out.println("LUTE MULTI-DECK PASS");
        }catch(Exception ex){throw new IllegalStateException("Multi-deck regression failed",ex);}
        finally{if(dir!=null)try(var files=Files.walk(dir)){for(var f:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}catch(Exception ex){throw new IllegalStateException(ex);}}
    }
    private static void move(LutePracticeSession s,PaperCard card){var d=s.humanDeck();if(!d.getOrCreate(DeckSection.Sideboard).remove(card))throw new AssertionError("missing");d.getMain().add(card);}
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("[LUTE DECKS OK] "+label);}
    private static void rejected(Runnable r,String label){try{r.run();throw new AssertionError("accepted "+label);}catch(IllegalArgumentException expected){check(true,label);}}
}
