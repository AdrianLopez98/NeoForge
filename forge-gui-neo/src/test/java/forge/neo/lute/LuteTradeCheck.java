package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.file.*;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;
import static forge.neo.lute.LuteMatchSeries.*;

final class LuteTradeCheck {
    private LuteTradeCheck() {}
    static void run(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog) {
        try {
            var session=new LutePracticeSession(LuteStartingEvent.create(settings,4,123,catalog),123,settings);
            var original=session.owned(0);
            var opponents=session.players().subList(1,4).stream().map(p->p.startingPool()).toList();
            var rar=select(original,Rarity.RARE,2);
            refused(()->session.trade(rar,LuteTradeCards.Color.ANY,catalog),"disabled by default");
            var cfg=new LuteTradeConfig(true,2,3,2,LuteRewardConfig.Scope.OWN_SET,true);
            session.configureTrading(cfg);
            var event=new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO2);
            session.startTournament(event,new LuteRewardConfig(true,false,new LuteRewardPolicy.Recovery(1,2),
                    LuteRewardConfig.Scope.OWN_SET,true,LuteRewardConfig.values(1,3,5,10),
                    LuteRewardPolicy.Victory.defaults(),LuteRewardConfig.LootSource.MAIN_DECK,
                    LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,1,3,5)));
            refused(()->session.trade(List.of(rar.get(0)),LuteTradeCards.Color.ANY,catalog),"under cost");
            refused(()->session.trade(List.of(rar.get(0),select(original,Rarity.COMMON,1).get(0)),LuteTradeCards.Color.ANY,catalog),"mixed rarity");
            refused(()->session.trade(List.of(rar.get(0),rar.get(0)),LuteTradeCards.Color.ANY,catalog),"unowned duplicate");
            var basic=catalog.stream().filter(LutePools.Card::basicLand).findFirst().orElseThrow().value();
            refused(()->session.trade(List.of(basic,basic),LuteTradeCards.Color.ANY,catalog),"basic lands excluded");
            refused(()->session.trade(rar,LuteTradeCards.Color.ANY,List.of()),"no candidates");
            require(session.owned(0).equals(original)&&session.trades().isEmpty(),"failed offers leave ledger and pool unchanged");
            // Spend one copy in main and one in sideboard.
            var deck=new Deck(session.humanDeck());
            deck.get(DeckSection.Sideboard).remove(rar.get(0)); deck.getMain().add(rar.get(0));
            session.restoreHumanDeck(deck);
            var deckState=session.deckState();
            var first=session.trade(rar,LuteTradeCards.Color.ANY,catalog);
            require(session.owned(0).size()==56 && session.humanDeck().getMain().isEmpty(),"main copy removed if needed");
            require(!session.owned(0).contains(rar.get(0))&&!session.owned(0).contains(rar.get(1)),"offered copies permanently removed");
            require(first.received().getEdition().equals("FIN") && session.humanDeck().get(DeckSection.Sideboard).count(first.received())==1,"replacement enters sideboard from own set");
            String receivedName=first.received().getName();
            require(session.owned(0).stream().filter(p->p.getName().equals(receivedName)).count()==1,"singleton preserved");
            session.rollbackTrade(first,deckState,original);
            require(session.trades().isEmpty() && session.owned(0).equals(original) && session.humanDeck().getMain().countAll()==1,"rollback restores exact cards and deck");
            first=session.trade(rar,LuteTradeCards.Color.ANY,catalog);
            require(session.players().get(0).startingPool().equals(original),"original pool unchanged");
            for(int i=1;i<4;i++) require(session.owned(i).equals(opponents.get(i-1)),"AI cannot trade");
            Path path=Files.createTempDirectory("lute-trades");
            try {
                var store=new LuteSaveStore(path);
                store.save(session);
                var restored=store.load().session();
                require(restored.owned(0).equals(session.owned(0))&&restored.trades().equals(session.trades())&&restored.tradeConfig().equals(cfg),"first trade saved exactly");
                var mine=session.tournament().pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElseThrow();
                var other=session.tournament().pending().stream().filter(m->!m.equals(mine)).findFirst().orElseThrow();
                session.recordTournament(LuteTournament.Result.forfeit(mine,mine.first()==0?Outcome.SECOND:Outcome.FIRST),catalog);
                var draw=new LuteMatchSeries(Format.BO2);draw.game(Outcome.FIRST);draw.game(Outcome.SECOND);
                session.recordTournament(LuteTournament.Result.played(other,draw),catalog);
                require(session.owned(0).size()==75,"reinforcement adds 19 after trade");
                var offer=select(session.owned(0),Rarity.COMMON,3);
                var second=session.trade(offer,LuteTradeCards.Color.BLUE,catalog);
                require((second.received().getRules().getColor().getColor()&31)==2&&!LuteTradeCards.basic(second.received()),"chosen actual color and nonbasic");
                require(session.owned(0).size()==73 && second.awardsBefore()>first.awardsBefore(),"interleaved rewards and trade history");
                require(!session.canTrade(),"configured limit enforced");
                var finalOffer=select(session.owned(0),Rarity.COMMON,2);
                refused(()->session.trade(finalOffer,LuteTradeCards.Color.ANY,catalog),"limit reached");
                store.save(session);
                restored=store.load().session();
                require(restored.owned(0).equals(session.owned(0))&&restored.trades().equals(session.trades())&&restored.awards().equals(session.awards()),"interleaved exact replay");
                require(LutePracticeSession.ownershipProblem(restored.owned(0),restored.humanDeck())==null,"restored pool and deck consistent");
            } finally {
                try(var paths=Files.walk(path)) {for(var p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);}
            }
            exactColors(settings,catalog);
            // A downgrade offers one higher-tier copy and receives the full configured bundle.
            var multi=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.OWN_SET,true,4,3,LuteTradeConfig.ReserveVisibility.HIDDEN);
            var independent=new LutePracticeSession(LuteStartingEvent.create(settings,4,777,catalog),777,settings);
            independent.configureTrading(multi);
            var initial=independent.owned(0);
            var mythics=select(initial,Rarity.MYTHIC,2);
            refused(()->independent.trade(mythics,LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,catalog),"downgrade always costs one");
            refused(()->independent.trade(List.of(mythics.get(0)),LuteTradeCards.Color.BLUE,LuteTradeCards.Direction.DOWN,catalog),"downgrade random only");
            var one=List.of(catalog.stream().filter(c->c.rarity()==Rarity.RARE&&c.set().equals("FIN")&&!c.basicLand()&&!initial.stream().anyMatch(p->p.getName().equals(c.value().getName()))).findFirst().orElseThrow());
            refused(()->independent.trade(List.of(mythics.get(0)),LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,one),"partial payout forbidden");
            require(independent.owned(0).equals(initial)&&independent.trades().isEmpty(),"failed bundle is atomic");
            independent.createDeck("Alternate");
            var state=independent.deckState();
            var bundle=independent.trade(List.of(mythics.get(0)),LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,catalog);
            require(bundle.receivedCards().size()==3&&bundle.receivedCards().stream().allMatch(p->LuteTradeCards.rarity(p)==Rarity.RARE)&&bundle.receivedCards().stream().map(PaperCard::getName).distinct().count()==3,"3 distinct rare receipts for one mythic");
            require(independent.owned(0).size()==initial.size()+2&&independent.trades().size()==1,"one exchange costs one and grants three");
            for(var name:independent.deckNames())require(LutePracticeSession.ownershipProblem(independent.owned(0),independent.deck(name))==null,"all alternate decks reconcile full bundle");
            independent.rollbackTrade(bundle,state,initial);
            require(independent.owned(0).equals(initial)&&independent.trades().isEmpty(),"bundle rollback exact");
            var commonOffer=select(initial,Rarity.COMMON,1);
            refused(()->independent.trade(commonOffer,LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,catalog),"common cannot downgrade");
            independent.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.OWN_SET,true,4,0,LuteTradeConfig.ReserveVisibility.HIDDEN));
            refused(()->independent.trade(List.of(mythics.get(0)),LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,catalog),"zero disables downgrade");

            // Practice mode, multiple-set scope, configurable cost, and unlimited use.
            var practice=new LutePracticeSession(LuteStartingEvent.create(settings,4,124,catalog),124,settings);
            var otherSet=catalog.stream().filter(c->c.set().equals("TDM")).toList();
            var common=select(practice.owned(0),Rarity.COMMON,4);
            practice.configureTrading(new LuteTradeConfig(true,4,5,0,LuteRewardConfig.Scope.OWN_SET,false));
            refused(()->practice.trade(common,LuteTradeCards.Color.ANY,otherSet),"out-of-scope replacement");
            practice.configureTrading(new LuteTradeConfig(true,4,5,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,false));
            var cross=practice.trade(common,LuteTradeCards.Color.ANY,otherSet);
            require(cross.received().getEdition().equals("TDM") && practice.owned(0).size()==54 && practice.canTrade(),"practice, custom costs, unlimited and selected-set scope");
            var otherConfig=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.ALL_SETS,false);
            var two=select(practice.owned(0),Rarity.COMMON,2);
            var remaining=LuteTradeCards.reduce(otherConfig,0,practice.owned(0),two,LuteTradeCards.Color.ANY);
            var replacement=LuteTradeCards.choose(otherConfig,settings,"FIN",remaining,two,LuteTradeCards.Color.ANY,otherSet,new Random(321));
            require(replacement.getEdition().equals("TDM") && !LuteTradeCards.basic(replacement),"all-set scope");
            // Cross-rarity exchanges use the same exact shared stock and durable journal.
            var sharedSettings=new LutePools.Settings(settings.sets(),LutePools.Distribution.EVERYONE_RANDOM,settings.sets().get(0),settings.rules(),true,40);
            var supply=LuteSharedSupply.create(sharedSettings,2,catalog);
            var shared=new LutePracticeSession(LuteStartingEvent.createShared(sharedSettings,4,543,supply),543,sharedSettings);
            shared.configureShared(supply);
            shared.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS,4,0,0,3,Format.BO1),
                new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),LuteRewardConfig.Scope.TOURNAMENT_SETS,true,
                    LuteRewardConfig.values(0,0,0,0),LuteRewardPolicy.Victory.defaults(),LuteRewardConfig.LootSource.ENTIRE_POOL,
                    LuteRewardConfig.values(10,15,25,50),LuteRewardConfig.values(1,1,3,5)));
            var extended=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true,4,3,LuteTradeConfig.ReserveVisibility.KNOWN);
            shared.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true,4,1,LuteTradeConfig.ReserveVisibility.VISIBLE));
            require(shared.visibleReserve().stream().mapToInt(LutePracticeSession.ReserveCard::copies).sum()==shared.sharedRemaining().values().stream().mapToInt(Integer::intValue).sum(),"visible mode exposes every available physical copy");
            shared.configureTrading(new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.TOURNAMENT_SETS,true,4,1,LuteTradeConfig.ReserveVisibility.HIDDEN));
            require(shared.visibleReserve().isEmpty()&&!shared.sharedColorCounts().isEmpty(),"hidden mode exposes only color and rarity counts");
            shared.configureTrading(extended);
            require(shared.visibleReserve().isEmpty(),"known reserve starts without revealed printings");
            var before=shared.sharedRemaining();var four=select(shared.owned(0),Rarity.RARE,4);
            refused(()->shared.trade(four,LuteTradeCards.Color.BLUE,LuteTradeCards.Direction.UP,List.of()),"upgrades must be random");
            refused(()->shared.trade(four.subList(0,3),LuteTradeCards.Color.ANY,LuteTradeCards.Direction.UP,List.of()),"upgrade costs exact configured copies");
            var upgraded=shared.trade(four,LuteTradeCards.Color.ANY,LuteTradeCards.Direction.UP,List.of());
            require(LuteTradeCards.rarity(upgraded.received())==Rarity.MYTHIC&&shared.sharedRemaining().get(Rarity.RARE)==before.get(Rarity.RARE)+4&&shared.sharedRemaining().get(Rarity.MYTHIC)==before.get(Rarity.MYTHIC)-1,"exact shared upgrade");
            require(shared.visibleReserve().size()==four.stream().distinct().count()&&shared.visibleReserve().stream().allMatch(c->four.contains(c.card())&&c.copies()>0),"only revealed returned printings visible");
            var down=shared.trade(List.of(upgraded.received()),LuteTradeCards.Color.ANY,LuteTradeCards.Direction.DOWN,List.of());
            require(down.receivedCards().size()==3&&down.receivedCards().stream().allMatch(p->LuteTradeCards.rarity(p)==Rarity.RARE)&&shared.owned(0).size()==56,"one-for-three downgrade");
            require(shared.sharedRemaining().get(Rarity.RARE)==before.get(Rarity.RARE)+1&&shared.sharedRemaining().get(Rarity.MYTHIC).equals(before.get(Rarity.MYTHIC)),"finite reserve removes all three receipts and returns one mythic");
            var colorOffer=select(shared.owned(0),Rarity.RARE,3);
            var mask=LuteTradeCards.Color.fromMask(6);
            require(mask.matches(supply.representatives().stream().filter(p->mask.matches(p)).findFirst().orElseThrow()),"combined color matcher");
            shared.trade(colorOffer,mask,LuteTradeCards.Direction.SAME,List.of());
            var sharedMixed=shared.trade(select(shared.owned(0),Rarity.RARE,3),LuteTradeCards.Color.fromMask(4,true),LuteTradeCards.Direction.SAME,List.of());
            require((mask(sharedMixed.received())&4)==4,"shared opt-in receives only a Black-containing card");
            for(var r:Rarity.values())require(shared.sharedColorCounts().get(r).values().stream().mapToInt(Integer::intValue).sum()==shared.sharedRemaining().get(r),"reserve color total equals physical "+r+" stock");
            Path more=Files.createTempDirectory("lute-trade-extended");
            try{
                var store=new LuteSaveStore(more);store.save(shared);
                var restored=store.load().session();
                require(restored.trades().equals(shared.trades())&&restored.tradeConfig().equals(extended)&&restored.sharedRemaining().equals(shared.sharedRemaining())&&restored.visibleReserve().equals(shared.visibleReserve()),"extended trade save, known reserve and exact stock replay");
                var preset=new LutePresetStore(more).create("Extended trade",LuteEventOptions.from(restored));
                require(new LutePresetStore(more).named().get(0).options().equals(preset.options()),"extended trade preset round-trip");
                var options=LuteEventOptions.from(restored);
                require(LuteChallengeCode.decode(LuteChallengeCode.encode(options)).equals(options),"multi downgrade challenge round-trip");
            }finally{try(var paths=Files.walk(more)){for(var file:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}}
            System.out.println("LUTE REAL TRADE CHECK PASS: 1:3 downgrade, full-payout atomicity, singleton, alternate decks, stock conservation, save/preset/challenge replay, unchanged same-rarity and upgrades");
        } catch(Exception ex) {throw new IllegalStateException("Trade check failed",ex);}
    }
    private static int mask(PaperCard card){return card.getRules().getColor().getColor()&31;}
    private static void exactColors(LutePools.Settings settings,List<LutePools.Card<PaperCard>> catalog) throws Exception {
        var cfg=new LuteTradeConfig(true,2,3,0,LuteRewardConfig.Scope.ALL_SETS,true);
        long seed=819;
        var session=new LutePracticeSession(LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
        session.configureTrading(cfg);
        var original=session.owned(0);
        var offer=select(original,Rarity.RARE,3);
        var candidates=catalog.stream().filter(c->c.rarity()==Rarity.RARE&&!c.basicLand()&&LuteForgeCatalog.canPlay(c.value())&&
                original.stream().noneMatch(p->LuteAcquisitionRules.name(p).equals(LuteAcquisitionRules.name(c.value())))).toList();
        var black=candidates.stream().filter(c->mask(c.value())==4).findFirst().orElseThrow();
        var ub=candidates.stream().filter(c->mask(c.value())==6).findFirst().orElseThrow();
        var tri=candidates.stream().filter(c->(mask(c.value())&6)==6&&mask(c.value())!=6).findFirst().orElseThrow();
        var colorless=catalog.stream().filter(c->!c.basicLand()&&mask(c.value())==0).findFirst().orElseThrow();
        for(var c:catalog) for(var color:LuteTradeCards.Color.values()){
            int actual=mask(c.value());
            boolean expected=color==LuteTradeCards.Color.ANY||(color==LuteTradeCards.Color.COLORLESS?actual==0:color.includesMixes()?(actual&color.mask())==color.mask():actual==color.mask());
            if(color.matches(c.value())!=expected)throw new AssertionError("Unexpected exact color matching");
        }
        require(LuteTradeCards.Color.COLORLESS.matches(colorless.value())&&!LuteTradeCards.Color.BLACK.matches(ub.value())&&
                LuteTradeCards.Color.UB.matches(ub.value())&&!LuteTradeCards.Color.UB.matches(tri.value()),"all exact color combinations, colorless, and unrestricted");
        refused(()->session.trade(offer,LuteTradeCards.Color.BLACK,List.of(ub)),"blue-black cannot satisfy Black only");
        refused(()->session.trade(offer,LuteTradeCards.Color.UB,List.of(tri)),"three colors cannot satisfy Blue + Black");
        require(session.owned(0).equals(original)&&session.trades().isEmpty(),"color mismatches spend nothing");
        var result=session.trade(offer,LuteTradeCards.Color.BLACK,List.of(ub,black));
        require(result.received().equals(black.value()),"Black-only trade receives only mono-black");
        var mixedSession=new LutePracticeSession(LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
        mixedSession.configureTrading(cfg);
        var mixed=LuteTradeCards.Color.fromMask(4,true);
        require(mixed.includesMixes()&&mixed.matches(black.value())&&mixed.matches(ub.value())&&!mixed.matches(colorless.value()),"opt-in Black matches mono and Black mixes only");
        require(LuteTradeCards.Color.fromMask(6,true).matches(tri.value())&&!LuteTradeCards.Color.fromMask(6,true).matches(black.value()),"mixed dual still requires both colors");
        var mixedTrade=mixedSession.trade(offer,mixed,List.of(ub));
        require(mixedTrade.received().equals(ub.value())&&mixedTrade.color()==mixed,"actual opt-in exchange awards multicolor and records mode");
        Path mixedDir=Files.createTempDirectory("lute-trade-mixes");
        try{
            var store=new LuteSaveStore(mixedDir);store.save(mixedSession);
            require(java.nio.ByteBuffer.wrap(Files.readAllBytes(mixedDir.resolve("practice.lute")),4,4).getInt()==28,"mix journal uses guarded V28 save");
            var restored=store.load().session();
            require(restored.trades().equals(List.of(mixedTrade))&&restored.owned(0).equals(mixedSession.owned(0)),"mixed trade saves and reloads exactly");
        }finally{try(var paths=Files.walk(mixedDir)){for(var file:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}}

        // Reconstruct an actual journal committed under the old subset rule, then save/reload it.
        var old=new LutePracticeSession(LuteStartingEvent.create(settings,4,seed,catalog),seed,settings);
        var oldTrade=new LuteTradeCards.Trade(0,offer,ub.value(),LuteTradeCards.Color.BLACK);
        old.restoreTrades(cfg,List.of(oldTrade));
        var deck=new Deck(old.humanDeck());
        for(var card:offer)deck.get(DeckSection.Sideboard).remove(card);
        deck.get(DeckSection.Sideboard).add(ub.value());
        old.restoreHumanDeck(deck);
        Path dir=Files.createTempDirectory("lute-trade-old-color");
        try {
            var store=new LuteSaveStore(dir);store.save(old);
            var restored=store.load().session();
            require(restored.trades().equals(List.of(oldTrade))&&restored.owned(0).equals(old.owned(0)),"legacy subset-color trade survives save/reload");
        }finally{try(var paths=Files.walk(dir)){for(var file:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(file);}}
    }
    private static List<PaperCard> select(List<PaperCard> cards,Rarity r,int count) {
        return cards.stream().filter(p->LuteTradeCards.rarity(p)==r&&!LuteTradeCards.basic(p)).limit(count).toList();
    }
    private static void refused(Runnable r,String label) {
        try {r.run();throw new AssertionError("Accepted invalid trade: "+label);}
        catch(IllegalArgumentException expected) {System.out.println("[LUTE TRADE OK] refused: "+label);}
    }
    private static void require(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);System.out.println("[LUTE TRADE OK] "+label);
    }
}
