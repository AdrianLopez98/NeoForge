package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;

/** Real-card persistence tests; deliberately damage only disposable fixture saves. */
final class LuteSaveCheck {
    private LuteSaveCheck() {}

    static void run(LutePools.Settings settings, List<LutePools.Card<PaperCard>> catalog) {
        Path dir = null;
        try {
            dir = Files.createTempDirectory("lute-save-check-");
            Path main = dir.resolve("practice.lute"), backup = dir.resolve("practice.previous.lute");
            var store = new LuteSaveStore(dir);
            check(store.load() == null && !store.exists(), "new profile has no save");
            var players = LuteStartingEvent.create(settings, 32, 719L, catalog);
            var session = new LutePracticeSession(players, 719L, settings);
            store.save(session);
            var loaded = new LuteSaveStore(dir).load();
            compare(session, loaded.session());
            check(!loaded.recovered() && loaded.session().deckProblem() != null, "unfinished 32-player pool saved exactly");
            check(!Files.exists(backup), "first save has no previous revision");
            // V1 body excludes V5 deck size (4 bytes after seed), event flag, trade footer, and snapshot count.
            byte[] v4 = Files.readAllBytes(main);
            int bodyLength = ByteBuffer.wrap(v4).getInt(8);
            int aliasFooter=4;
            for(var name:session.rivalNames()) aliasFooter+=2+name.length(); // ASCII short names.
            byte[] oldBody = new byte[bodyLength-4-1-27-4-aliasFooter-profileFooter(session)-4];
            System.arraycopy(v4,12,oldBody,0,16);
            System.arraycopy(v4,12+20,oldBody,16,oldBody.length-16);
            var oldFile = ByteBuffer.allocate(12 + oldBody.length + 32);
            oldFile.putInt(0x4C555445).putInt(1).putInt(oldBody.length).put(oldBody)
                    .put(java.security.MessageDigest.getInstance("SHA-256").digest(oldBody));
            Files.write(main, oldFile.array());
            var migrated = store.load().session();
            compare(session,migrated);
            check(migrated.tournament() == null, "legacy V1 practice save remains readable");


            // Move a real owned card to the main deck; a partially built deck is valid to save.
            Deck mine = new Deck(session.humanDeck());
            var owned = mine.get(DeckSection.Sideboard).toFlatList().get(0);
            mine.get(DeckSection.Sideboard).remove(owned);
            mine.getMain().add(owned);
            mine.setComment("Save check — exact printings");
            mine.setSleeveArtKey("test-sleeve");
            mine.setSleeveArtOffset(611);
            session.restoreHumanDeck(mine);
            session.select(27, 3);
            session.record(LutePracticeSession.Outcome.WIN);
            session.record(LutePracticeSession.Outcome.LOSS);
            store.save(session);
            byte[] latest = Files.readAllBytes(main);
            loaded = new LuteSaveStore(dir).load();
            compare(session, loaded.session());
            check(loaded.session().humanDeck().getMain().countAll() == 1, "partial edit persisted");
            check(loaded.session().humanDeck().getSleeveArtOffset() == 611
                    && loaded.session().humanDeck().getComment().equals(mine.getComment()), "deck metadata persisted");
            check(loaded.session().opponent() == 27 && loaded.session().games() == 3
                    && loaded.session().wins() == 1 && loaded.session().losses() == 1, "selection and complete-match record persisted");

            // Invalid edit must not replace the previous saved bytes.
            Deck invalid = new Deck(mine);
            invalid.getMain().add(owned);
            session.restoreHumanDeck(invalid);
            expectFailure(() -> store.save(session), "unowned duplicate cannot be saved");
            check(Arrays.equals(latest, Files.readAllBytes(main)), "failed save leaves primary bytes intact");
            session.restoreHumanDeck(mine);

            byte[] corrupted = latest.clone();
            corrupted[corrupted.length - 1] ^= 1;
            Files.write(main, corrupted);
            loaded = new LuteSaveStore(dir).load();
            check(loaded.recovered() && loaded.session().wins() == 0
                    && loaded.session().humanDeck().getMain().isEmpty(), "corrupt newest save restores previous valid state");
            byte[] oldBackup = Files.readAllBytes(backup);
            store.save(session);
            check(Arrays.equals(oldBackup, Files.readAllBytes(backup)), "recovery does not overwrite valid backup with broken file");
            compare(session, store.load().session());

            // A current tournament save retains the exact pending round, history and standings.
            session.startTournament(new LuteTournament.Settings(LuteTournament.Format.SWISS, 32, 3, 5, 6,
                    LuteMatchSeries.Format.BO3));
            var event = session.tournament();
            var series = new LuteMatchSeries(LuteMatchSeries.Format.BO3);
            series.game(LuteMatchSeries.Outcome.SECOND);
            series.game(LuteMatchSeries.Outcome.FIRST);
            series.game(LuteMatchSeries.Outcome.SECOND);
            event.record(LuteTournament.Result.played(event.pending().get(0), series));
            event.record(LuteTournament.Result.forfeit(event.pending().get(0), LuteMatchSeries.Outcome.FIRST));
            store.save(session);
            var restored = store.load().session().tournament();
            check(event.snapshot().equals(restored.snapshot()), "tournament settings and complete results restored");
            check(event.pending().equals(restored.pending()) && event.standings().equals(restored.standings()),
                    "partially completed tournament round restored exactly");

            // Fixed feeders are a saved scheduling policy, not a visual guess.
            var fixed = new LutePracticeSession(LuteStartingEvent.create(settings,8,432L,catalog),432L,settings);
            fixed.startTournament(new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,8,2,0,0,LuteMatchSeries.Format.BO1));
            for(int i=0;i<5;i++) fixed.tournament().record(LuteTournament.Result.forfeit(
                    fixed.tournament().pending().get(0), LuteMatchSeries.Outcome.FIRST));
            var fixedStore=new LuteSaveStore(dir.resolve("fixed"));
            // Swap two names to prove serialized aliases (not just regeneration) win.
            var aliases=new ArrayList<>(fixed.rivalNames());
            Collections.swap(aliases,1,2);
            fixed.restoreRivalNames(aliases);
            fixed.configureAiProfiles(List.of("Hard","Hardest"));
            check(fixed.assignedProfiles().stream().allMatch(p->p.equals("Hard")||p.equals("Hardest")),"only checked Hard/Hardest profiles assigned");
            check(fixed.assignedProfiles().equals(LuteAiProfiles.assign(fixed.aiProfiles(),8,432L)),"AI profiles stable by seed");
            fixedStore.save(fixed);
            var fixedReload=fixedStore.load().session();
            check(fixedReload.rivalNames().equals(aliases)&&fixedReload.players().get(1).deck().getName().equals(aliases.get(1)),
                    "V7 exact saved names preserved, including explicit non-seed order");
            check(fixedReload.aiProfiles().equals(fixed.aiProfiles()) && fixedReload.assignedProfiles().equals(fixed.assignedProfiles()),
                    "V8 selected and per-rival AI profiles restored exactly");
            // Construct a V6 fixture from the same bytes minus the new alias footer.
            byte[] v7=Files.readAllBytes(dir.resolve("fixed").resolve("practice.lute"));
            int v8len=ByteBuffer.wrap(v7).getInt(8)-4;
            byte[] v8body=Arrays.copyOfRange(v7,12,12+v8len);
            var v8=ByteBuffer.allocate(12+v8len+32).putInt(0x4C555445).putInt(8).putInt(v8len)
                    .put(v8body).put(java.security.MessageDigest.getInstance("SHA-256").digest(v8body)).array();
            Path v8dir=dir.resolve("v8");Files.createDirectories(v8dir);
            Files.write(v8dir.resolve("practice.lute"),v8);
            var migratedDeck=new LuteSaveStore(v8dir).load().session();
            check(migratedDeck.deckNames().equals(List.of("Deck 1"))&&migratedDeck.assignedProfiles().equals(fixed.assignedProfiles())
                    &&migratedDeck.tournament().snapshot().equals(fixed.tournament().snapshot()),"V8 restores exact event and one default deck");
            int v6len=ByteBuffer.wrap(v7).getInt(8)-4-profileFooter(fixed)-4;
            for(var name:aliases) v6len-=2+name.length();
            byte[] v6body=Arrays.copyOfRange(v7,12,12+v6len);
            byte[] v6=ByteBuffer.allocate(12+v6len+32).putInt(0x4C555445).putInt(6).putInt(v6len)
                    .put(v6body).put(java.security.MessageDigest.getInstance("SHA-256").digest(v6body)).array();
            Path v6dir=dir.resolve("v6"); Files.createDirectories(v6dir);
            Files.write(v6dir.resolve("practice.lute"),v6);
            var migratedNames=new LuteSaveStore(v6dir).load().session();
            check(migratedNames.aiProfiles().equals(LuteAiProfiles.DEFAULT) &&
                    migratedNames.assignedProfiles().stream().allMatch("Default"::equals),"legacy AI profiles default safely");
            check(migratedNames.rivalNames().equals(LuteRivals.assign(8,432L))
                    &&migratedNames.tournament().snapshot().equals(fixed.tournament().snapshot()),
                    "V6 legacy save gains deterministic aliases without changing event history");
            check(fixedReload.tournament().settings().fixedBracket()&&fixedReload.tournament().snapshot().equals(fixed.tournament().snapshot())
                    &&fixedReload.tournament().pending().equals(fixed.tournament().pending()),"V6 fixed double-bracket saved with exact feeder progression");
            fixed.configureAiProfiles(LuteAiProfiles.OPTIONS);
            fixedStore.save(fixed);
            var allProfiles=fixedStore.load().session();
            check(allProfiles.aiProfiles().equals(LuteAiProfiles.OPTIONS)&&allProfiles.assignedProfiles().equals(fixed.assignedProfiles()),
                    "all six profiles roundtrip including Hard and Hardest");
            String oldV5=System.getProperty("lute.check.v5Directory");
            if(oldV5!=null) {
                var old=new LuteSaveStore(Path.of(oldV5)).load().session();
                check(!old.tournament().settings().fixedBracket()&&old.tournament().history().size()==2
                        &&old.settings().deckSize()==60&&old.owned(0).size()==76,"actual V5 tournament/rewards migrated without altering schedule");
            }

            // A newer schema must never be downgraded, even if an older backup is readable.
            byte[] future = Files.readAllBytes(main);
            ByteBuffer.wrap(future).putInt(4, 99);
            Files.write(main, future);
            expectFailure(store::load, "unknown future version refused");
            expectFailure(() -> store.save(session), "unknown future version not overwritten");
            check(Arrays.equals(future, Files.readAllBytes(main)), "future save preserved byte-for-byte");
            try (var files = Files.list(dir)) {
                check(files.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")), "no stale temp files");
            }
            System.out.println("LUTE save roundtrip, recovery and schema protection: PASS");
        } catch (Exception e) {
            throw new IllegalStateException("LUTE persistence check failed", e);
        } finally {
            if (dir != null) {
                try (var paths = Files.walk(dir)) {
                    for (var p : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
                } catch (IOException e) { throw new IllegalStateException("Failed fixture cleanup", e); }
            }
        }
    }

    private static int profileFooter(LutePracticeSession s) {
        return 8 + java.util.stream.Stream.concat(s.aiProfiles().stream(),s.assignedProfiles().stream())
                .mapToInt(p->2+p.length()).sum();
    }
    private interface IoCall { Object run() throws IOException; }
    private static void expectFailure(IoCall call, String label) throws IOException {
        try { call.run(); } catch (IOException expected) { check(true, label); return; }
        throw new AssertionError(label);
    }
    private static void compare(LutePracticeSession expected, LutePracticeSession actual) {
        check(expected.seed() == actual.seed() && expected.settings().equals(actual.settings()), "settings and seed roundtrip");
        check(expected.players().size() == actual.players().size(), "all players roundtrip");
        check(expected.rivalNames().equals(actual.rivalNames()),"all short rival names roundtrip exactly");
        for (int i = 0; i < expected.players().size(); i++) {
            var a = expected.players().get(i); var b = actual.players().get(i);
            if (!a.edition().equals(b.edition()) || !a.startingPool().equals(b.startingPool())) {
                throw new AssertionError("Exact pool mismatch at player " + i);
            }
            Deck d1 = i == 0 ? expected.humanDeck() : a.deck();
            Deck d2 = i == 0 ? actual.humanDeck() : b.deck();
            for (var section : List.of(DeckSection.Main, DeckSection.Sideboard)) {
                if (!counts(d1, section).equals(counts(d2, section))) {
                    throw new AssertionError("Deck printings or counts mismatch at player " + i + " " + section);
                }
            }
        }
        check(true, "exact pools and both deck sections for every participant");
    }

    private static Map<PaperCard,Integer> counts(Deck d, DeckSection section) {
        Map<PaperCard,Integer> counts = new HashMap<>();
        var cards = d.get(section);
        if (cards != null) for (var c : cards) counts.put(c.getKey(), c.getValue());
        return counts;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        System.out.println("[LUTE SAVE OK] " + label);
    }
}
