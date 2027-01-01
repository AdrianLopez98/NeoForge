package forge.neo.lute;

import forge.deck.DeckSection;
import forge.item.PaperCard;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static forge.neo.lute.LutePools.*;

/** Headless integration smoke test using installed Magic card data and AI. */
public final class LuteForgeCheck {
    private LuteForgeCheck() {}

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void run() {
        Map<Rarity, Rule> rules = new EnumMap<>(Rarity.class);
        rules.put(Rarity.MYTHIC, new Rule(3, true));
        rules.put(Rarity.RARE, new Rule(9, true));
        rules.put(Rarity.UNCOMMON, new Rule(15, false));
        rules.put(Rarity.COMMON, new Rule(30, false));
        var editions = LuteForgeCatalog.editions();
        require(!editions.isEmpty(), "No expansions in card database");
        if(Boolean.getBoolean("lute.check.allEditions")){
            var codes=editions.stream().map(forge.card.CardEdition::getCode).toList();
            for(String code:List.of("CMD","C21","CMM","FIC","DRC","FIN"))
                require(codes.contains(code),"Missing installed Commander or regular set: "+code);
            var all=LuteForgeCatalog.cards(codes);
            var actual=new LuteSetChoices(codes,all);
            require(actual.sharedEligible().equals(codes),"Every listed edition has a playable nonbasic card");
            require(codes.size()>forge.neo.draft.NeoSealed.editions().size(),"Non-booster products expand catalog");
            var commanderCards=LuteForgeCatalog.cards(List.of("C21","FIC","DRC"));
            for(String code:List.of("C21","FIC","DRC"))require(commanderCards.stream().anyMatch(c->c.set().equals(code)&&!c.basicLand()),"Commander cards dealable: "+code);
            var sharedPool=new LuteSharedStock<>(List.of("C21","FIC","DRC"),2,commanderCards);
            require(sharedPool.capacities(rules,4).values().stream().allMatch(LuteSharedStock.Capacity::fits),"Commander combined stock supports deal");
            require(sharedPool.deal(rules,4,new java.util.Random(815)).stream().allMatch(cards->cards.size()==57),"Commander combined stock produced four full pools");
            var commanderSettings=new Settings(List.of("C21","FIC","DRC"),Distribution.EVERYONE_RANDOM,"C21",rules,true,40);
            var commanderParticipants=LuteStartingEvent.createShared(commanderSettings,4,815,LuteSharedSupply.create(commanderSettings,2,commanderCards));
            require(commanderParticipants.stream().allMatch(p->p.id()==0||p.deck().getMain().countAll()==40&&LutePracticeSession.ownershipProblem(p.startingPool(),p.deck())==null),"Commander-only AI decks are legal exact-owned builds");
            System.out.println("[LUTE ALL EDITIONS PASS] "+codes.size()+" playable editions ("+forge.neo.draft.NeoSealed.editions().size()+" booster-template editions); "+all.size()+" eligible printings");
        }
        List<String> selected = List.of("FIN", "TDM");
        var settings = new Settings(selected, Distribution.HUMAN_CHOOSES, "FIN", rules, true);
        var catalog = LuteForgeCatalog.cards(selected);
        require(!catalog.isEmpty(), "No cards found in FIN/TDM");
        checkEvent(settings, catalog, rules, 8, 42L, true);
        checkEvent(settings, catalog, rules, 32, 42L, false);
        System.out.println("LUTE real-card starting event: PASS");
        if(Boolean.getBoolean("lute.check.profiles")){
            var actual=forge.ai.AiProfileUtil.getAvailableProfiles();
            require(actual.containsAll(LuteAiProfiles.OPTIONS),"All six factory profiles present in engine");
            for(String name:List.of("Hard","Hardest")){
                var ai=(forge.ai.LobbyPlayerAi)forge.player.GamePlayerUtil.createAiPlayer(name,0,name);
                require(name.equals(ai.getAiProfile()),"Assigned engine profile "+name);
                String value=forge.ai.AiProfileUtil.getAIProp(ai,forge.ai.AiProps.valueOf("FLAT_MC_DECISION_BUDGET_MS"));
                require(value.equals(name.equals("Hard")?"800":"1500"),"Actual engine Monte Carlo budget for "+name+": "+value);
            }
            System.out.println("LUTE HARD/HARDEST PROFILE CHECK PASS");
        }
        if (Boolean.getBoolean("lute.check.sharedStock")) {
            var fra=List.of("FRA");
            var real=new LuteSharedStock<>(fra,1,LuteForgeCatalog.cards(fra));
            var check=real.capacities(rules,4);
            System.out.println("[LUTE REAL SHARED STOCK CAPACITY] FRA single global copies, four seats: "+check);
            if(check.values().stream().allMatch(LuteSharedStock.Capacity::fits)){
                var pools=real.deal(rules,4,new java.util.Random(29));
                require(pools.stream().allMatch(p->p.size()==57),"Real FRA equal starting allocation");
                var reserve=real.remaining(pools);
                System.out.println("[LUTE REAL SHARED STOCK RESERVE] "+reserve.size());
            }
            var two=List.of("FIN","TDM");
            var mixed=new LuteSharedStock<>(two,2,catalog);
            var pools=mixed.deal(rules,4,new java.util.Random(30));
            require(pools.stream().allMatch(p->p.size()==57),"Real mixed set starting allocation");
            mixed.remaining(pools);
            System.out.println("[LUTE REAL SHARED STOCK PASS]");
        }
        if (Boolean.getBoolean("lute.check.rewardRecovery")) LuteRewardRecoveryCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.challenge")) LuteChallengeCheck.run(settings);
        if (Boolean.getBoolean("lute.check.openingExpansions")) LuteOpeningExpansionCheck.run();
        if (Boolean.getBoolean("lute.check.rewards")) LuteRewardCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.ante")) LuteAnteCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.anteSession")) LuteAnteSessionCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.collectionLimit")) LuteCollectionLimitCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.recycling")) LuteRecyclingCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.protection")) LuteProtectionCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.colors")) LuteColorCheck.run();
        if (Boolean.getBoolean("lute.check.aiColorLock")) LuteAiColorLockCheck.run();
        if (Boolean.getBoolean("lute.check.battleRoyal")) LuteBattleRoyalCheck.run();
        if (Boolean.getBoolean("lute.check.acquisition")) LuteAcquisitionCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.trades")) LuteTradeCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.deckLoot")) LuteDeckLootCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.series")) LuteSeriesCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.sharedSupply")) LuteSharedSupplyCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.completeStock")) LuteCompleteStockCheck.run();
        if (Boolean.getBoolean("lute.check.sealed")) LuteSealedCheck.run();
        if (Boolean.getBoolean("lute.check.completeBattle")) LuteBattleRoyalCheck.runComplete();
        if (Boolean.getBoolean("lute.check.escalatingAnte")) LuteEscalatingAnteCheck.run();
        if (Boolean.getBoolean("lute.check.saves")) LuteSaveCheck.run(settings, catalog);
        if (Boolean.getBoolean("lute.check.events")) LuteEventLibraryCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.multidecks")) LuteMultiDeckCheck.run(settings,catalog);
        if (Boolean.getBoolean("lute.check.autoProgress")) LuteAutoProgressCheck.run();
        if (Boolean.getBoolean("lute.check.matches")) checkMatches(settings, catalog);
        if (Boolean.getBoolean("lute.check.tournament")) checkTournament(settings, catalog);
        if (Boolean.getBoolean("lute.check.playerSeries")) checkPlayerSeries(settings, catalog);
        if (System.getProperty("lute.check.restoreDirectories") != null) {
            String[] dirs = System.getProperty("lute.check.restoreDirectories").split(java.io.File.pathSeparator);
            try {
                var old = new LuteSaveStore(java.nio.file.Path.of(dirs[0])).load().session();
                require(old.tournament().history().size()==1 && old.awards().isEmpty(), "V2 tournament history restored");
                var updated = new LuteSaveStore(java.nio.file.Path.of(dirs[1])).load().session();
                require(updated.tournament().history().size()==2 && updated.owned(0).size()==76
                        && updated.awards().stream().filter(a->a.player()==0).count()==1 && updated.deckProblem()==null,
                        "real V3 reward save restored");
                System.out.println("LUTE V2/V3 INDEPENDENT PROCESS RESTORE PASS");
                if(dirs.length>2) {
                    var traded=new LuteSaveStore(java.nio.file.Path.of(dirs[2])).load().session();
                    require(traded.settings().deckSize()==40 && traded.owned(0).size()==56 && traded.trades().size()==1,
                            "V4 trade migrated with default 40-card minimum");
                    System.out.println("LUTE V4 INDEPENDENT PROCESS RESTORE PASS");
                }
            } catch(java.io.IOException ex) { throw new IllegalStateException(ex); }
        }
    }

    private static void checkTournament(Settings settings, List<Card<PaperCard>> catalog) {
        var players = LuteStartingEvent.create(settings, 4, 42L, catalog);
        try {
            for (var format : LuteMatchSeries.Format.values()) {
                var pairing = new LuteTournament.Match(1,1,1,2);
                long start = System.nanoTime();
                var result = LuteAiSimulation.play(pairing, format, players.get(1).deck(), players.get(2).deck());
                require(result != null, "Real AI-vs-AI match result");
                System.out.println("LUTE REAL " + format + " AI MATCH PASS: " + result.games() + " => " + result.outcome() + " (" + (System.nanoTime()-start)/1_000_000 + "ms)");
            }
        } catch (Exception ex) {
            throw new IllegalStateException("LUTE real tournament match test failed", ex);
        }
    }

    /** AUTO_PLAY uses the same hosted player seat and fixed-length match logic,
     * without requiring thousands of human clicks during integration tests. */
    private static void checkPlayerSeries(Settings settings, List<Card<PaperCard>> catalog) {
        var players = LuteStartingEvent.create(settings,4,42L,catalog);
        System.setProperty("neo.bo3.auto", "true");
        try {
            var result = forge.neo.match.NeoGame.play(players.get(1).deck(), 1,
                    forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 120, false, null, "Default", true,
                    forge.neo.match.NeoFormat.SELLADO, List.of(players.get(2).deck()), 2,
                    new LuteSeating(), forge.neo.match.NeoMatchUI.Ending.LUTE);
            var pairing = new LuteTournament.Match(1,1,2,0);
            var mapped = LuteMatchResults.fromEngine(LuteMatchSeries.Format.BO2, pairing, result, true, true);
            require(result.completed && result.gameWinners.size() == 2 && mapped != null,
                    "Hosted BO2 must terminate after exactly two games: " + result.gameWinners);
            require(mapped.games().size() == 2, "Hosted BO2 mapped both games");
            System.out.println("LUTE HOSTED BO2 PASS " + result.gameWinners + " => " + mapped.outcome());
        } catch (Exception ex) {
            throw new IllegalStateException("LUTE hosted BO2 check failed",ex);
        } finally { System.clearProperty("neo.bo3.auto"); }
    }

    private static void checkMatches(Settings settings, List<Card<PaperCard>> catalog) {
        var players = LuteStartingEvent.create(settings, 4, 42L, catalog);
        System.setProperty("neo.bo3.auto", "true");
        try {
            for (int games : new int[] {1, 3}) {
                var start = System.nanoTime();
                var result = forge.neo.match.NeoGame.play(players.get(1).deck(), 1,
                        forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 120, false, null, "Default", true,
                        forge.neo.match.NeoFormat.SELLADO, List.of(players.get(2).deck()),
                        games, new LuteSeating());
                require(result.completed && result.matchWinner != null, "Completed match with winner");
                require(games == 1 ? result.games == 1 : result.games >= 2, "Expected game count");
                System.out.printf("LUTE BO%d complete: %d games, winner %s (%d ms)%n",
                        games, result.games, result.matchWinner, (System.nanoTime() - start) / 1_000_000);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("LUTE match test failed", ex);
        } finally {
            System.clearProperty("neo.bo3.auto");
        }
    }

    private static void checkEvent(final Settings settings, final List<Card<PaperCard>> catalog,
                                   final Map<Rarity, Rule> rules, final int count, final long seed,
                                   final boolean verbose) {
        final long start = System.nanoTime();
        var players = LuteStartingEvent.create(settings, count, seed);
        final long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        require(players.size() == count, "Expected " + count + " players");
        require(players.get(0).edition().equals("FIN"), "Human's set must be FIN");
        require(players.get(0).deck().getMain().isEmpty(), "Human builds deck manually");
        require(players.stream().map(LuteStartingEvent.Participant::edition).distinct().count() == 2,
                "Both allowed sets should be assigned with this test seed");
        for (var player : players) {
            require(player.startingPool().size() == 57, "Exact pool size");
            Map<Rarity, List<String>> names = new EnumMap<>(Rarity.class);
            for (Rarity rarity : Rarity.values()) names.put(rarity, new ArrayList<>());
            for (PaperCard card : player.startingPool()) {
                require(!card.getRules().getType().isBasicLand(), "No basic lands in initial pool");
                require(card.getEdition().equals(player.edition()), "Card from wrong expansion");
                var mapped = catalog.stream().filter(c -> c.value().equals(card)).findFirst().orElseThrow();
                names.get(mapped.rarity()).add(mapped.name());
            }
            for (Rarity rarity : Rarity.values()) {
                require(names.get(rarity).size() == rules.get(rarity).quantity(), "Wrong count: " + rarity);
                if (rules.get(rarity).singleton()) {
                    require(new HashSet<>(names.get(rarity)).size() == names.get(rarity).size(),
                            "Duplicate singleton: " + rarity);
                }
            }
            if (player.id() > 0) require(player.deck().getMain().countAll() == 40, "AI size");
            // Subtract every nonbasic in the main and sideboard from the
            // original pool. A duplicate or an invented card fails here.
            List<PaperCard> remaining = new ArrayList<>(player.startingPool());
            for (var section : List.of(DeckSection.Main, DeckSection.Sideboard)) {
                var cardPool = player.deck().get(section);
                if (cardPool == null) continue;
                for (var card : cardPool.toFlatList()) {
                    if (!card.getRules().getType().isBasicLand()) {
                        require(remaining.remove(card), "Invented/duplicated card " + card.getName());
                    }
                }
            }
            require(remaining.isEmpty(), "Lost original cards");
            if (verbose) {
                System.out.printf("LUTE player %d: %s; pool %d; main %d%n", player.id(), player.edition(),
                        player.startingPool().size(), player.deck().getMain().countAll());
            }
        }
        System.out.printf("LUTE %d-player pool and deck generation: PASS (%d ms)%n", count, elapsedMs);
    }
}
