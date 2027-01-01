package forge.neo.lute;

import forge.neo.NeoText;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.model.FModel;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;

/**
 * Isolated, versioned LUTE practice and tournament saves. No Java object deserialization, no
 * external card files, no re-generation from seed, no DeckGroup player limit.
 * Explicit card identities are resolved against the installed database.
 */
public final class LuteSaveStore {
    private static final int MAGIC = 0x4C555445; // LUTE
    private static final int EXTENDED_REWARD_VERSION = 27;
    private static final int MIX_COLOR_VERSION = 28; // opt-in color mix journal
    private static final int OPENING_SET_VERSION = 29;
    private static final int OPENING_QUANTITY_VERSION = 30;
    private static final int RIVAL_TRADE_VERSION = 31;
    private static final int EXPANDED_ANTE_VERSION = 32;
    private static final int DOWNGRADE_VERSION = 33;
    private static final int VERSION = 35;
    private static final int PERIOD_VERSION = 34; // trade period and continuing-series exchange journal
    private static final int TRADE_VERSION = 26;
    private static final int SEALED_VERSION = 25;
    private static final int CHOICE_VERSION = 24;
    private static final int PODIUM_VERSION = 23;
    private static final int ESCALATING_VERSION = 22;
    private static final int COMPLETE_VERSION = 21;
    private static final int MIXED_VERSION = 20;
    private static final int RIVAL_VERSION = 19;
    private static final int BATTLE_VERSION = 18;
    private static final int LOCK_VERSION = 17;
    private static final int COLOR_VERSION = 16;
    private static final int PROTECTION_VERSION = 15;
    private static final int RECYCLE_VERSION = 14;
    private static final int CAP_VERSION = 13;
    private static final int ANTE_VERSION = 12;
    private static final int SHARED_VERSION = 11;
    private static final int SERIES_VERSION = 10;
    private static final int STANDALONE_VERSION = 9;
    static final Object SERIES_LOCK=new Object();
    private static final int DIGEST_BYTES = 32;
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_POOL = 1000;
    private static final int MAX_DECK_CARDS = 10000;
    private final Path directory;
    private final Path current;
    private final Path previous;
    private final java.util.function.BooleanSupplier readOnly;

    public record Loaded(LutePracticeSession session, Instant savedAt, boolean recovered) {}
    private record Payload(LutePracticeSession session, Instant savedAt) {}
    private static final class UnsupportedVersion extends IOException {
        UnsupportedVersion(int version) { super("Unsupported L.U.T.E. save version " + version + ". Keep this file for a compatible build."); }
    }

    public LuteSaveStore(Path directory) {
        this(directory,()->false);
    }
    LuteSaveStore(Path directory,java.util.function.BooleanSupplier readOnly) {
        this.readOnly=readOnly;
        this.directory = directory;
        current = directory.resolve("practice.lute");
        previous = directory.resolve("practice.previous.lute");
    }

    public static LuteSaveStore profile() {
        return new LuteSaveStore(LuteLocalFiles.root());
    }

    public boolean exists() { return Files.exists(current) || Files.exists(previous); }

    /** One active slot. The previous save is only replaced by a validated primary. */
    public synchronized Instant save(LutePracticeSession session) throws IOException {
        synchronized(SERIES_LOCK){
            if(readOnly.getAsBoolean())throw new IOException(NeoText.get("lute.thisTournamentIsReadOnlyHistoryOr"));
            return saveLocked(session);
        }
    }
    private Instant saveLocked(LutePracticeSession session) throws IOException {
        validate(session);
        Instant time = Instant.now();
        byte[] data = encode(session, time);
        Files.createDirectories(directory);
        byte[] goodPrevious = null;
        if (Files.exists(current)) {
            try {
                byte[] old = readBytes(current);
                decode(old);
                goodPrevious = old;
            } catch (UnsupportedVersion future) {
                // Never overwrite a save from an incompatible/newer build.
                throw future;
            } catch (IOException | RuntimeException damaged) {
                // If recovery occurred, leave backup intact; never copy damaged primary over it.
                if (Files.exists(previous)) decode(readBytes(previous));
                else throw new IOException(NeoText.get("lute.existingSaveIsUnreadableOriginalKept"), damaged);
            }
        } else if (Files.exists(previous)) {
            decode(readBytes(previous));
        }
        if (goodPrevious != null) atomicWrite(previous, goodPrevious);
        atomicWrite(current, data);
        return time;
    }

    public synchronized Loaded load() throws IOException {
        if (!exists()) return null;
        IOException problem;
        try {
            var p = decode(readBytes(current));
            return new Loaded(p.session(), p.savedAt(), false);
        } catch (UnsupportedVersion future) {
            throw future;
        } catch (IOException | RuntimeException error) {
            problem = new IOException(NeoText.get("lute.couldNotReadNewestLUT"), error);
        }
        if (Files.exists(previous)) {
            try {
                var p = decode(readBytes(previous));
                return new Loaded(p.session(), p.savedAt(), true);
            } catch (IOException | RuntimeException backupError) {
                problem.addSuppressed(backupError);
            }
        }
        throw problem;
    }

    private static byte[] readBytes(Path path) throws IOException {
        long size = Files.size(path);
        if (size < 12 + DIGEST_BYTES || size > MAX_BYTES) throw new IOException(NeoText.get("lute.invalidSaveLength"));
        byte[] bytes = Files.readAllBytes(path);
        if (bytes.length != size || bytes.length > MAX_BYTES) throw new IOException(NeoText.get("lute.saveChangedWhileLoading"));
        return bytes;
    }

    private void atomicWrite(Path target, byte[] data) throws IOException {
        Path tmp = Files.createTempFile(directory, "lute-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                var buffer = java.nio.ByteBuffer.wrap(data);
                while (buffer.hasRemaining()) channel.write(buffer);
                channel.force(true);
            }
            // Do not silently fall back to a non-atomic replacement on an unsupported filesystem.
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static byte[] sha(byte[] bytes) {
        try { return MessageDigest.getInstance("SHA-256").digest(bytes); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static byte[] encode(LutePracticeSession session, Instant time) throws IOException {
        boolean anteVersion=session.rewards().lootSource().anteSource()!=null;
        boolean capVersion=session.collectionLimit().enabled();
        boolean recyclingVersion=session.recycleEliminated();
        boolean protectionVersion=session.protectReinforcements();
        boolean mixedVersion=session.settings().mixedExpansions();
        boolean colorVersion=session.settings().colors().enabled()||mixedVersion;
        boolean extended=anteVersion||capVersion||recyclingVersion||protectionVersion||colorVersion;
        int baseVersion=session.settings().completeExpansions()?COMPLETE_VERSION:mixedVersion?MIXED_VERSION:session.settings().colors().expandedRivalOptions()?RIVAL_VERSION:session.battleRoyal()?BATTLE_VERSION:session.settings().colors().lockAi()?LOCK_VERSION:colorVersion?COLOR_VERSION:protectionVersion?PROTECTION_VERSION:recyclingVersion?RECYCLE_VERSION:capVersion?CAP_VERSION:anteVersion?ANTE_VERSION:session.sharedStock()?SHARED_VERSION:session.series()==null?STANDALONE_VERSION:SERIES_VERSION;
        boolean escalatingVersion=session.battleRoyal()&&(session.rewards().anteEscalationInterval()>0||session.tournament().settings().rounds()>64);
        boolean podiumVersion=session.series()!=null&&session.series().qualifyingPlaces()>1;
        boolean choiceVersion=session.rewards().stagesAnte();
        boolean mixVersion=session.tradeJournal().stream().anyMatch(t->t.color().includesMixes());
        boolean newVersion=mixVersion||session.rewards().extended()||session.series()!=null&&session.series().trackedTournaments()>0;
        int innerVersion=choiceVersion?CHOICE_VERSION:escalatingVersion?ESCALATING_VERSION:podiumVersion?PODIUM_VERSION:baseVersion;
        boolean sealed=session.settings().sealed();
        boolean tradeVersion=mixVersion||session.tradeConfig().extended()||session.tradeJournal().stream().anyMatch(t->Integer.bitCount(Math.max(0,t.color().mask()))>1);
        int outerVersion=sealed?SEALED_VERSION:innerVersion;
        int previousVersion=mixVersion?MIX_COLOR_VERSION:newVersion?EXTENDED_REWARD_VERSION:tradeVersion?TRADE_VERSION:outerVersion;
        boolean openingVersion=session.settings().restrictedOpening();
        boolean partialOpening=session.settings().partialOpening();
        boolean rivalTrades=session.tradeConfig().aiTrading();
        boolean multiDowngrade=session.tradeConfig().downgradeQuantity()>1;
        boolean tradePeriodVersion=session.tradeConfig().perRound()||rivalTrades;
        int wrappedVersion=openingVersion?(partialOpening?OPENING_QUANTITY_VERSION:OPENING_SET_VERSION):previousVersion;
        int priorOuter=multiDowngrade?DOWNGRADE_VERSION:session.rewards().expandedAnte()?EXPANDED_ANTE_VERSION:rivalTrades?RIVAL_TRADE_VERSION:wrappedVersion;
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(body)) {
            if(tradePeriodVersion){out.writeInt(priorOuter);out.writeUTF(session.tradeConfig().limitPeriod().name());out.writeInt(session.tradeConfig().styleMask());out.writeLong(session.tradeStyleSeed());}
            if(multiDowngrade)out.writeInt(session.rewards().expandedAnte()?EXPANDED_ANTE_VERSION:rivalTrades?RIVAL_TRADE_VERSION:wrappedVersion);
            if(session.rewards().expandedAnte()){
                out.writeInt(rivalTrades?RIVAL_TRADE_VERSION:wrappedVersion);
                out.writeUTF(session.rewards().anteRollMode().name());out.writeBoolean(session.rewards().loserChoosesAnte());
            }
            if(rivalTrades)out.writeInt(wrappedVersion);
            if(openingVersion){out.writeInt(previousVersion);out.writeInt(session.settings().startingSets().size());for(String code:session.settings().openingSets()){out.writeUTF(code);if(partialOpening)out.writeInt(session.settings().openingQuantity(code));}}
            if(newVersion){
                out.writeInt(tradeVersion?TRADE_VERSION:outerVersion);
                var cfg=session.rewards();out.writeBoolean(cfg.winnerChoosesAnte());out.writeBoolean(cfg.careerRecoveryLimit());
                out.writeInt(cfg.reinforcementSets().size());for(String code:cfg.reinforcementSets())out.writeUTF(code);
                out.writeInt(cfg.reinforcementPacks().size());for(var entry:cfg.reinforcementPacks().entrySet()){out.writeUTF(entry.getKey());out.writeInt(entry.getValue());}
            }
            if(tradeVersion){
                out.writeInt(outerVersion);var tr=session.tradeConfig();
                out.writeInt(tr.upgradeCost());out.writeInt(tr.downgradeCost());out.writeUTF(tr.visibility().name());
            }
            if(sealed){
                out.writeInt(innerVersion);
                out.writeInt(session.settings().sets().size());
                for(String code:session.settings().sets()){
                    out.writeUTF(code);out.writeInt(session.settings().boosterPacks().get(code));
                }
            }
            if(choiceVersion){out.writeInt(baseVersion);out.writeInt(session.rewards().anteEscalationInterval());out.writeInt(session.series()==null?0:session.series().qualifyingPlaces());}
            else if(escalatingVersion){out.writeInt(baseVersion);out.writeInt(session.rewards().anteEscalationInterval());}
            else if(podiumVersion){out.writeInt(baseVersion);out.writeInt(session.series().qualifyingPlaces());}
            out.writeLong(time.toEpochMilli());
            out.writeLong(session.seed());
            out.writeInt(session.settings().deckSize());
            writeSettings(out, session.settings());
            out.writeInt(session.wins());
            out.writeInt(session.losses());
            out.writeUTF(session.message());
            out.writeInt(session.opponent());
            out.writeInt(session.games());
            out.writeInt(session.players().size());
            for (var player : session.players()) {
                out.writeInt(player.id());
                out.writeUTF(player.edition());
                writeCards(out, player.startingPool());
                writeDeck(out, player.id() == 0 ? session.humanDeck() : player.deck());
            }
            // Version 9 remains byte-compatible for standalone events.
            if(extended||session.sharedStock())out.writeBoolean(session.series()!=null);
            if(session.series()!=null)writeSeries(out,session.series(),newVersion);
            if(extended)out.writeBoolean(session.sharedStock());
            if(session.sharedStock()){
                out.writeInt(session.sharedCopies());
                writeCards(out,session.sharedSupply().savedStock());
                out.writeUTF(session.sharedNotice());
            }else if(extended)out.writeUTF(session.sharedNotice());
            if(capVersion||recyclingVersion||protectionVersion||colorVersion)out.writeInt(session.collectionLimit().maximum());
            if(protectionVersion||colorVersion)out.writeBoolean(recyclingVersion);
            if(colorVersion)out.writeBoolean(protectionVersion);
            out.writeBoolean(session.tournament() != null);
            if (session.tournament() != null) {
                writeTournament(out, session.tournament().snapshot());
                writeRewards(out,session.rewards(),session.awards());
            }
            writeTrades(out,session.tradeConfig(),session.tradeJournal(),rivalTrades||session.tradeConfig().perRound());
            if(capVersion||recyclingVersion||protectionVersion||colorVersion){
                out.writeInt(session.discards().size());
                for(var d:session.discards()){
                    out.writeInt(d.awardsBefore());out.writeInt(d.tradesBefore());out.writeInt(d.player());writeCards(out,d.cards());
                }
            }
            if(recyclingVersion||protectionVersion||colorVersion){
                out.writeInt(session.recycled().size());
                for(var r:session.recycled()){
                    out.writeInt(r.round());out.writeInt(r.awardsBefore());out.writeInt(r.tradesBefore());out.writeInt(r.discardsBefore());
                    out.writeInt(r.player());writeCards(out,r.cards());
                }
            }
            writeLootSnapshots(out,session.pendingLoot(),choiceVersion);
            out.writeInt(session.rivalNames().size());
            for(String name:session.rivalNames()) out.writeUTF(name);
            out.writeInt(session.aiProfiles().size());
            for(String profile:session.aiProfiles()) out.writeUTF(profile);
            out.writeInt(session.assignedProfiles().size());
            for(String profile:session.assignedProfiles()) out.writeUTF(profile);
            out.writeInt(session.inactiveDecks().size());
            for(var deck:session.inactiveDecks()) writeDeck(out,deck);
            if(choiceVersion){
                var pending=session.pendingAnte();
                out.writeBoolean(pending!=null);
                if(pending!=null){writeMatchResult(out,pending.result());writeLootSnapshots(out,List.of(pending.snapshot()),true);}
            }
        }
        byte[] payload = body.toByteArray();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(MAGIC); out.writeInt(tradePeriodVersion?VERSION:priorOuter); out.writeInt(payload.length);
            out.write(payload); out.write(sha(payload));
        }
        if (bytes.size() > MAX_BYTES) throw new IOException(NeoText.get("lute.saveExceedsSupportedSize"));
        return bytes.toByteArray();
    }

    private static Payload decode(byte[] bytes) throws IOException {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            if (in.readInt() != MAGIC) throw new IOException(NeoText.get("lute.notALUTESave"));
            int version = in.readInt();
            if (version < 1 || version > VERSION) throw new UnsupportedVersion(version);
            int count = in.readInt();
            if (count < 0 || count > MAX_BYTES || bytes.length != 12L + count + DIGEST_BYTES) {
                throw new IOException(NeoText.get("lute.invalidSaveLength"));
            }
            byte[] body = in.readNBytes(count);
            if (!MessageDigest.isEqual(sha(body), in.readNBytes(DIGEST_BYTES))) {
                throw new IOException(NeoText.get("lute.saveChecksumMismatch"));
            }
            try (DataInputStream p = new DataInputStream(new ByteArrayInputStream(body))) {
                var startingQuantities=new LinkedHashMap<String,Integer>();
                var rollMode=LuteRewardConfig.AnteRollMode.CLASSIC;
                boolean expandedLoserChoice=false;
                var tradePeriod=LuteTradeConfig.LimitPeriod.TOURNAMENT;
                int styleMask=LuteTradeStyle.STRATEGIST.bit;
                Long styleSeed=null;
                if(version>=PERIOD_VERSION){
                    boolean hasStyles=version==VERSION;
                    version=bounded(p.readInt(),STANDALONE_VERSION,DOWNGRADE_VERSION,"Trade period base version");
                    tradePeriod=LuteTradeConfig.LimitPeriod.valueOf(p.readUTF());
                    if(hasStyles){styleMask=LuteTradeStyle.checked(p.readInt());styleSeed=p.readLong();}
                }
                boolean multiDowngrade=version==DOWNGRADE_VERSION;
                if(multiDowngrade)version=bounded(p.readInt(),TRADE_VERSION,EXPANDED_ANTE_VERSION,"Downgrade exchange base version");
                if(version==EXPANDED_ANTE_VERSION){
                    version=bounded(p.readInt(),ANTE_VERSION,RIVAL_TRADE_VERSION,"Expanded Ante base version");
                    rollMode=LuteRewardConfig.AnteRollMode.valueOf(p.readUTF());expandedLoserChoice=p.readBoolean();
                    if(rollMode==LuteRewardConfig.AnteRollMode.CLASSIC)throw new IOException(NeoText.get("lute.invalidExpandedAnteWrapper"));
                }
                boolean rivalTrades=version==RIVAL_TRADE_VERSION;
                if(rivalTrades)version=bounded(p.readInt(),SHARED_VERSION,OPENING_QUANTITY_VERSION,"Rival trading base version");
                if(version>=OPENING_SET_VERSION){
                    boolean partial=version==OPENING_QUANTITY_VERSION;
                    version=bounded(p.readInt(),COMPLETE_VERSION,MIX_COLOR_VERSION,"Opening expansion base version");
                    int n=bounded(p.readInt(),1,4096,"Starting expansions");
                    for(int i=0;i<n;i++)if(startingQuantities.put(p.readUTF(),partial?bounded(p.readInt(),1,LuteExpansionInventory.MAX_QUANTITY,NeoText.get("lute.openingExpansionQuantity")):-1)!=null)throw new IOException(NeoText.get("lute.duplicateStartingExpansion"));
                }
                int upgrade=0,downgrade=0;
                var visibility=LuteTradeConfig.ReserveVisibility.HIDDEN;
                boolean newVersion=version>=EXTENDED_REWARD_VERSION,winnerChooses=false,careerLimit=false;
                var reinforcementSets=new LinkedHashSet<String>();var reinforcementPacks=new LinkedHashMap<String,Integer>();
                if(newVersion){
                    version=bounded(p.readInt(),STANDALONE_VERSION,TRADE_VERSION,"Extended reward base version");
                    winnerChooses=p.readBoolean();careerLimit=p.readBoolean();
                    int n=bounded(p.readInt(),0,10000,NeoText.get("lute.reinforcementSets"));for(int i=0;i<n;i++)if(!reinforcementSets.add(p.readUTF()))throw new IOException(NeoText.get("lute.duplicateReinforcementSet"));
                    n=bounded(p.readInt(),0,24,NeoText.get("lute.reinforcementBoosterSets"));for(int i=0;i<n;i++)if(reinforcementPacks.put(p.readUTF(),bounded(p.readInt(),1,24,NeoText.get("lute.reinforcementBoosters")))!=null)throw new IOException(NeoText.get("lute.duplicateBoosterSet"));
                }
                if(version==TRADE_VERSION){
                    version=bounded(p.readInt(),STANDALONE_VERSION,SEALED_VERSION,"Trading base save version");
                    upgrade=bounded(p.readInt(),0,20,"upgrade cost");downgrade=bounded(p.readInt(),0,20,"downgrade cost");
                    visibility=LuteTradeConfig.ReserveVisibility.valueOf(p.readUTF());
                    if(downgrade>1&&!multiDowngrade)throw new IOException(NeoText.get("lute.legacyDowngradeCostIsUnsupportedInThis"));
                }
                var boosterPacks=new LinkedHashMap<String,Integer>();
                if(version==SEALED_VERSION){
                    version=bounded(p.readInt(),STANDALONE_VERSION,CHOICE_VERSION,"Sealed base save version");
                    int packs=bounded(p.readInt(),1,LuteSealedPool.MAX_PACKS,"booster set count");
                    for(int i=0;i<packs;i++){
                        String code=p.readUTF();
                        if(boosterPacks.put(code,bounded(p.readInt(),1,LuteSealedPool.MAX_PACKS,"booster quantity"))!=null)
                            throw new IOException(NeoText.get("lute.repeatedBoosterSet"));
                    }
                }
                boolean choiceVersion=version==CHOICE_VERSION;
                boolean podiumVersion=version==PODIUM_VERSION;
                boolean escalatingVersion=version==ESCALATING_VERSION;
                int anteEscalationInterval=0;
                if(escalatingVersion){
                    version=bounded(p.readInt(),BATTLE_VERSION,COMPLETE_VERSION,"Battle Royal base save version");
                    anteEscalationInterval=bounded(p.readInt(),0,LuteTournament.MAX_BATTLE_ROUNDS,"Ante escalation interval");
                }
                int qualifyingPlaces=0;
                if(podiumVersion){version=bounded(p.readInt(),SERIES_VERSION,COMPLETE_VERSION,"Ironman base save version");qualifyingPlaces=bounded(p.readInt(),2,31,"Ironman qualification cutoff");}
                if(choiceVersion){
                    version=bounded(p.readInt(),ANTE_VERSION,COMPLETE_VERSION,"Ante choice base save version");
                    anteEscalationInterval=bounded(p.readInt(),0,LuteTournament.MAX_BATTLE_ROUNDS,"Ante escalation interval");
                    qualifyingPlaces=bounded(p.readInt(),0,31,"Ironman qualification cutoff");
                }
                Instant savedAt = Instant.ofEpochMilli(p.readLong());
                long seed = p.readLong();
                int deckSize=version>=5?bounded(p.readInt(),40,100,"minimum deck size"):40;
                var settings = readSettings(p,deckSize,version,boosterPacks,startingQuantities);
                if(version<MIXED_VERSION&&settings.colors().expandedRivalOptions()!=(version==RIVAL_VERSION))throw new IOException(NeoText.get("lute.invalidRivalColorOptionsSaveVersion"));
                int wins = p.readInt(), losses = p.readInt();
                String message = p.readUTF();
                int opponent = p.readInt(), games = p.readInt();
                int players = bounded(p.readInt(), 2, 32, "players");
                List<LuteStartingEvent.Participant> roster = new ArrayList<>();
                for (int i = 0; i < players; i++) {
                    int id = p.readInt();
                    String edition = p.readUTF();
                    List<PaperCard> pool = readCards(p, version>=10?MAX_DECK_CARDS:MAX_POOL);
                    Deck deck = readDeck(p);
                    roster.add(new LuteStartingEvent.Participant(id, edition, pool, deck));
                }
                var result = new LutePracticeSession(roster, seed, settings);
                result.restoreRecord(wins, losses, message);
                result.select(opponent, games);
                if(version==10||version>=11&&p.readBoolean())result.restoreSeries(readSeries(p,players,qualifyingPlaces,newVersion));
                if(podiumVersion&&(result.series()==null||result.series().qualifyingPlaces()<2)||choiceVersion&&(result.series()==null?qualifyingPlaces!=0:result.series().qualifyingPlaces()!=qualifyingPlaces))throw new IOException(NeoText.get("lute.invalidPodiumIronmanSave"));
                if(version==11||version>=12&&p.readBoolean()){
                    int copies=bounded(p.readInt(),1,LuteSharedSupply.MAX_COPIES,"shared copy limit");
                    result.configureShared(new LuteSharedSupply(settings,copies,readCards(p,version>=MIXED_VERSION?LuteSharedSupply.MAX_NAMES*LuteSharedSupply.MAX_COPIES:LuteSharedSupply.MAX_NAMES)));
                    result.restoreSharedNotice(p.readUTF());
                }else if(version>=12)result.restoreSharedNotice(p.readUTF());
                if(version>=13)result.configureCollectionLimit(new LuteCollectionLimit(bounded(p.readInt(),version>=14?0:1,LuteCollectionLimit.MAXIMUM,"collection maximum")));
                if(version>=14)result.configureRecycling(version==14||p.readBoolean());
                if(version>=15)result.configureProtection(version==15||p.readBoolean());
                if (version >= 2 && p.readBoolean()) {
                    result.attachTournament(LuteTournament.restore(readTournament(p,version,escalatingVersion||choiceVersion)));
                    if (version >= 3) readRewards(p,result,version,anteEscalationInterval,choiceVersion,winnerChooses,reinforcementSets,reinforcementPacks,careerLimit,rollMode,expandedLoserChoice);
                }
                if(escalatingVersion&&(!result.battleRoyal()||anteEscalationInterval==0&&result.tournament().settings().rounds()<=64))
                    throw new IOException(NeoText.get("lute.invalidExtendedBattleRoyalSave"));
                if(version<13&&(version>=12)!=(result.rewards().lootSource().anteSource()!=null))throw new IOException(NeoText.get("lute.invalidAnteSaveVersion"));
                if (version >= 4) readTrades(p,result,version,upgrade,downgrade,visibility,rivalTrades,multiDowngrade,tradePeriod,styleMask);
                if(styleSeed!=null)result.restoreTradeStyleSeed(styleSeed);
                if (version >= 5) result.restoreLootSnapshots(readLootSnapshotList(p,result,choiceVersion),false);
                else result.restoreLootSnapshots(List.of(),true);
                if(version>=7) {
                    int n=bounded(p.readInt(),2,32,"rival names");
                    var names=new ArrayList<String>();
                    for(int i=0;i<n;i++) names.add(p.readUTF());
                    result.restoreRivalNames(names);
                } else {
                    // Old generated status text was the only persisted opponent number.
                    var matcher=java.util.regex.Pattern.compile("Opponent (\\d{1,2})(?!\\d)").matcher(result.message());
                    result.message(matcher.replaceAll(m->{
                        int id=Integer.parseInt(m.group(1));
                        return id>0&&id<players?result.playerName(id):m.group();
                    }));
                }
                if(version>=8) {
                    int n=bounded(p.readInt(),1,LuteAiProfiles.OPTIONS.size(),"selected AI profiles");
                    var selected=new ArrayList<String>();
                    for(int i=0;i<n;i++) selected.add(p.readUTF());
                    int m=bounded(p.readInt(),players-1,players-1,"assigned AI profiles");
                    var assigned=new ArrayList<String>();
                    for(int i=0;i<m;i++) assigned.add(p.readUTF());
                    result.restoreAiProfiles(selected,assigned);
                }
                if(version>=9) {
                    int n=bounded(p.readInt(),0,LutePracticeSession.MAX_DECKS-1,"alternate decks");
                    var decks=new ArrayList<Deck>();
                    decks.add(roster.get(0).deck());
                    for(int i=0;i<n;i++)decks.add(readDeck(p));
                    result.restoreDeckState(new LutePracticeSession.DeckState(roster.get(0).deck().getName(),decks));
                }
                if(choiceVersion){
                    if(!result.rewards().stagesAnte())throw new IOException(NeoText.get("lute.invalidAnteSelectionSave"));
                    if(p.readBoolean()){
                        var staged=readMatchResult(p);
                        var snapshots=readLootSnapshotList(p,result,true);
                        if(snapshots.size()!=1)throw new IOException(NeoText.get("lute.missingStagedAnteSnapshot"));
                        result.restorePendingAnte(new LutePracticeSession.PendingAnte(staged,snapshots.get(0)));
                    }
                }
                if (p.read() != -1) throw new IOException(NeoText.get("lute.unexpectedExtraSaveData"));
                validate(result);
                return new Payload(result, savedAt);
            }
        } catch (RuntimeException invalid) {
            throw new IOException(NeoText.get("lute.invalidLUTESaveData") + invalid.getMessage(), invalid);
        }
    }

    private static void writeSeries(DataOutputStream out,LuteSeries series,boolean extended) throws IOException {
        out.writeUTF(series.id().toString());out.writeUTF(series.mode().name());out.writeInt(series.number());
        out.writeUTF(series.predecessor()==null?"":series.predecessor());
        if(extended)out.writeInt(series.trackedTournaments());
        out.writeInt(series.prior().size());
        for(var v:series.prior()){
            out.writeLong(v.wins());out.writeLong(v.losses());out.writeLong(v.draws());out.writeLong(v.championships());
            out.writeLong(v.winsVsYou());out.writeLong(v.lossesVsYou());out.writeLong(v.drawsVsYou());
            if(extended){out.writeLong(v.silver());out.writeLong(v.bronze());out.writeLong(v.recoveries());}
        }
    }
    private static LuteSeries readSeries(DataInputStream in,int players,int qualifyingPlaces,boolean extended) throws IOException {
        var id=UUID.fromString(in.readUTF());var mode=LuteSeries.Mode.valueOf(in.readUTF());int stage=in.readInt();
        String parent=in.readUTF();
        int tracked=extended?bounded(in.readInt(),0,stage-1,"tracked tournaments"):0;
        int size=bounded(in.readInt(),players,players,"series roster");
        var prior=new ArrayList<LuteSeries.Stats>();
        for(int i=0;i<size;i++)prior.add(new LuteSeries.Stats(in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),in.readLong(),extended?in.readLong():0,extended?in.readLong():0,extended?in.readLong():0));
        return new LuteSeries(id,mode,stage,parent.isEmpty()?null:parent,prior,mode==LuteSeries.Mode.IRONMAN?Math.max(1,qualifyingPlaces):qualifyingPlaces,tracked);
    }

    private static void writeLootSnapshots(DataOutputStream out,List<LutePracticeSession.LootSnapshot> sources,boolean choiceVersion) throws IOException {
        out.writeInt(sources.size());
        for(var s:sources) {
            var m=s.match();
            out.writeInt(m.round());out.writeInt(m.table());out.writeInt(m.first());out.writeInt(m.second());
            if(s.firstAnte()!=null){
                writeCards(out,s.firstAnte().main());writeCards(out,s.firstAnte().reserve());
                writeCards(out,s.secondAnte().main());writeCards(out,s.secondAnte().reserve());
            }else{writeCards(out,s.first());writeCards(out,s.second());}
            if(choiceVersion){
                out.writeBoolean(s.choice()!=null);
                if(s.choice()!=null){
                    writeCards(out,s.choice().cards());
                    for(var pick:s.choice().picks())out.writeUTF(pick.zone().name());
                }
            }
        }
    }
    private static List<LutePracticeSession.LootSnapshot> readLootSnapshotList(DataInputStream in,LutePracticeSession session,boolean choiceVersion) throws IOException {
        int count=bounded(in.readInt(),0,16,"pending loot snapshots");
        var list=new ArrayList<LutePracticeSession.LootSnapshot>();
        for(int i=0;i<count;i++) {
            var m=new LuteTournament.Match(in.readInt(),in.readInt(),in.readInt(),in.readInt());
            if(session.rewards().ante()){
                var first=new LuteAnte.Snapshot(readCards(in,MAX_DECK_CARDS),readCards(in,MAX_DECK_CARDS));
                var second=new LuteAnte.Snapshot(readCards(in,MAX_DECK_CARDS),readCards(in,MAX_DECK_CARDS));
                list.add(new LutePracticeSession.LootSnapshot(m,List.of(),List.of(),first,second));
            }else list.add(new LutePracticeSession.LootSnapshot(m,readCards(in,MAX_DECK_CARDS),readCards(in,MAX_DECK_CARDS)));
            if(choiceVersion&&in.readBoolean()){
                var cards=readCards(in,session.rewards().expandedAnte()?400:100);var picks=new ArrayList<LuteAnte.Pick>();
                for(var card:cards)picks.add(new LuteAnte.Pick(card,LuteAnte.Zone.valueOf(in.readUTF())));
                list.set(list.size()-1,list.get(list.size()-1).withChoice(new LuteAnte.Transfer(picks)));
            }
        }
        return list;
    }
    private static void writeTrades(DataOutputStream out,LuteTradeConfig c,List<LuteTradeCards.Trade> trades,boolean rivalTrades) throws IOException {
        out.writeBoolean(c.enabled()); out.writeInt(c.randomCost()); out.writeInt(c.colorCost()); out.writeInt(c.limit());
        out.writeUTF(c.scope().name()); out.writeBoolean(c.preserveSingleton());
        out.writeInt(trades.size());
        for(var t:trades) {
            if(rivalTrades){out.writeInt(t.player());out.writeInt(t.round());}
            out.writeInt(t.awardsBefore()); out.writeUTF(t.color().name()); writeCards(out,t.offered());
            writeCards(out,t.receivedCards());
        }
    }
    private static void readTrades(DataInputStream in,LutePracticeSession session,int version,int upgrade,int downgrade,LuteTradeConfig.ReserveVisibility visibility,boolean rivalTrades,boolean multiDowngrade,LuteTradeConfig.LimitPeriod period,int styleMask) throws IOException {
        var c=new LuteTradeConfig(in.readBoolean(),in.readInt(),in.readInt(),in.readInt(),
                LuteRewardConfig.Scope.valueOf(in.readUTF()),in.readBoolean(),upgrade,downgrade,visibility,rivalTrades,period,styleMask);
        boolean timedJournal=rivalTrades||c.perRound();
        int count=bounded(in.readInt(),0,(rivalTrades?session.players().size():1)*LuteTradeConfig.MAX_EXCHANGES,"trade count");
        var trades=new ArrayList<LuteTradeCards.Trade>();
        for(int i=0;i<count;i++) {
            int seat=timedJournal?bounded(in.readInt(),0,session.players().size()-1,"trade seat"):0;
            int round=timedJournal?bounded(in.readInt(),0,LuteTournament.MAX_BATTLE_ROUNDS,"trade round"):0;
            int awardsBefore=in.readInt(); var color=LuteTradeCards.Color.valueOf(in.readUTF());
            var offered=readCards(in,20); var received=readCards(in,multiDowngrade?20:1);
            if(received.isEmpty()) throw new IOException(NeoText.get("lute.invalidReceivedTradeCardCount"));
            trades.add(new LuteTradeCards.Trade(awardsBefore,offered,received,color,seat,round));
        }
        if(version>=13){
            int countDiscards=bounded(in.readInt(),0,10000,"discard count");
            var discards=new ArrayList<LuteCollectionLimit.Discard>();
            for(int i=0;i<countDiscards;i++)discards.add(new LuteCollectionLimit.Discard(in.readInt(),in.readInt(),in.readInt(),readCards(in,MAX_DECK_CARDS)));
            var returned=new ArrayList<LuteEliminationRecycling.Return>();
            if(version>=14){
                int n=bounded(in.readInt(),0,session.players().size(),"elimination return count");
                for(int i=0;i<n;i++)returned.add(new LuteEliminationRecycling.Return(in.readInt(),in.readInt(),in.readInt(),in.readInt(),in.readInt(),readCards(in,MAX_DECK_CARDS)));
            }
            if(version>=16&&!rivalTrades&&!session.battleRoyal()&&!session.collectionLimit().enabled()&&!session.recycleEliminated()&&!session.protectReinforcements()){
                if(!discards.isEmpty()||!returned.isEmpty())throw new IOException(NeoText.get("lute.unexpectedCollectionJournal"));
                session.restoreTrades(c,trades);
            }else session.restoreCollectionJournal(c,trades,discards,returned);
        }else if(rivalTrades)session.restoreCollectionJournal(c,trades,List.of(),List.of());
        else session.restoreTrades(c,trades);
    }

    private static void writeRewards(DataOutputStream out,LuteRewardConfig c,List<LuteRewardCards.Award> awards) throws IOException {
        out.writeBoolean(c.reinforcement()); out.writeBoolean(c.aiReinforcement());
        out.writeInt(c.recovery().everyLosses()); out.writeInt(c.recovery().maxRecoveries());
        out.writeUTF(c.scope().name()); out.writeBoolean(c.preserveSingleton());
        out.writeBoolean(c.victory().enabled()); out.writeBoolean(c.victory().aiEnabled());
        out.writeInt(c.victory().everyWins()); out.writeUTF(c.victory().drawPrize().name());
        out.writeUTF(c.lootSource().name());
        for (var r : LutePools.Rarity.values()) {
            out.writeInt(c.reinforcementAmounts().get(r)); out.writeInt(c.lootChance().get(r)); out.writeInt(c.lootAmounts().get(r));
        }
        out.writeInt(awards.size());
        for (var a : awards) {
            var m = a.match();
            out.writeInt(m.round()); out.writeInt(m.table()); out.writeInt(m.first()); out.writeInt(m.second());
            out.writeInt(a.player()); out.writeUTF(a.kind().name()); writeCards(out,a.cards());
            if(a.kind()==LuteRewardCards.Kind.ANTE){
                writeCards(out,a.anteSource().main());writeCards(out,a.anteSource().reserve());
                for(var zone:a.zones())out.writeUTF(zone.name());
            }
        }
    }

    private static void readRewards(DataInputStream in,LutePracticeSession session,int version,int anteEscalationInterval,boolean choiceVersion,boolean winnerChooses,Set<String> reinforcementSets,Map<String,Integer> reinforcementPacks,boolean careerLimit,LuteRewardConfig.AnteRollMode rollMode,boolean expandedLoserChoice) throws IOException {
        boolean packs = in.readBoolean(), aiPacks = in.readBoolean();
        var recovery = new LuteRewardPolicy.Recovery(in.readInt(),in.readInt());
        var scope = LuteRewardConfig.Scope.valueOf(in.readUTF());
        boolean singleton = in.readBoolean();
        var victory = new LuteRewardPolicy.Victory(in.readBoolean(),in.readBoolean(),in.readInt(),
                LuteRewardPolicy.DrawPrize.valueOf(in.readUTF()));
        var source = LuteRewardConfig.LootSource.valueOf(in.readUTF());
        Map<LutePools.Rarity,Integer> pack = new EnumMap<>(LutePools.Rarity.class), chances = new EnumMap<>(LutePools.Rarity.class), loot = new EnumMap<>(LutePools.Rarity.class);
        for (var r : LutePools.Rarity.values()) { pack.put(r,in.readInt()); chances.put(r,in.readInt()); loot.put(r,in.readInt()); }
        var cfg = new LuteRewardConfig(packs,aiPacks,recovery,scope,singleton,pack,victory,source,chances,loot,anteEscalationInterval,rollMode==LuteRewardConfig.AnteRollMode.CLASSIC?choiceVersion&&!winnerChooses:expandedLoserChoice,winnerChooses,reinforcementSets,reinforcementPacks,careerLimit,rollMode);
        if(cfg.stagesAnte()!=choiceVersion)throw new IOException(NeoText.get("lute.anteChoiceWrapperDiffersFromSettings"));
        int count = bounded(in.readInt(),0,4096,"reward count");
        var awards = new ArrayList<LuteRewardCards.Award>();
        for (int i=0;i<count;i++) {
            var match = new LuteTournament.Match(in.readInt(),in.readInt(),in.readInt(),in.readInt());
            int who = bounded(in.readInt(),0,session.players().size()-1,"reward player");
            var kind = LuteRewardCards.Kind.valueOf(in.readUTF());
            var cards=readCards(in,400);
            if(kind==LuteRewardCards.Kind.ANTE){
                if(version<12)throw new IOException(NeoText.get("lute.anteAwardInOldSave"));
                var frozen=new LuteAnte.Snapshot(readCards(in,MAX_DECK_CARDS),readCards(in,MAX_DECK_CARDS));
                var zones=new ArrayList<LuteAnte.Zone>();
                for(int j=0;j<cards.size();j++)zones.add(LuteAnte.Zone.valueOf(in.readUTF()));
                awards.add(new LuteRewardCards.Award(match,who,kind,cards,frozen,zones));
            }else awards.add(new LuteRewardCards.Award(match,who,kind,cards));
        }
        session.restoreRewards(cfg,awards);
    }

    private static void writeTournament(DataOutputStream out, LuteTournament.Snapshot snap) throws IOException {
        var s = snap.settings();
        out.writeUTF(s.format().name()); out.writeInt(s.players());
        out.writeInt(s.lossLimit()); out.writeInt(s.winLimit()); out.writeInt(s.rounds());
        out.writeUTF(s.matchFormat().name()); out.writeBoolean(s.fixedBracket()); out.writeLong(snap.seed());
        out.writeInt(snap.results().size());
        for (var r : snap.results()) {
            var m = r.match();
            out.writeInt(m.round()); out.writeInt(m.table()); out.writeInt(m.first()); out.writeInt(m.second());
            out.writeUTF(r.outcome().name()); out.writeUTF(r.completion().name());
            out.writeInt(r.games().size());
            for (var g : r.games()) out.writeUTF(g.name());
        }
        if(LuteBattleRoyal.enabled(s)){
            out.writeInt(snap.depletions().size());
            for(var d:snap.depletions()){
                out.writeInt(d.round());out.writeInt(d.awardsBefore());out.writeInt(d.tradesBefore());out.writeInt(d.discardsBefore());
                out.writeInt(d.eliminated().size());for(int id:d.eliminated())out.writeInt(id);
            }
        }
    }

    private static void writeMatchResult(DataOutputStream out,LuteTournament.Result r) throws IOException {
        var m=r.match();out.writeInt(m.round());out.writeInt(m.table());out.writeInt(m.first());out.writeInt(m.second());
        out.writeUTF(r.outcome().name());out.writeUTF(r.completion().name());out.writeInt(r.games().size());
        for(var game:r.games())out.writeUTF(game.name());
    }
    private static LuteTournament.Result readMatchResult(DataInputStream in) throws IOException {
        var m=new LuteTournament.Match(in.readInt(),in.readInt(),in.readInt(),in.readInt());
        var outcome=LuteMatchSeries.Outcome.valueOf(in.readUTF());var completion=LuteTournament.Completion.valueOf(in.readUTF());
        var games=new ArrayList<LuteMatchSeries.Outcome>();int count=bounded(in.readInt(),0,1024,"staged games");
        for(int i=0;i<count;i++)games.add(LuteMatchSeries.Outcome.valueOf(in.readUTF()));
        return new LuteTournament.Result(m,outcome,completion,games);
    }

    private static LuteTournament.Snapshot readTournament(DataInputStream in,int version,boolean escalatingVersion) throws IOException {
        var s = new LuteTournament.Settings(LuteTournament.Format.valueOf(in.readUTF()),
                in.readInt(), in.readInt(), in.readInt(), in.readInt(),
                LuteMatchSeries.Format.valueOf(in.readUTF()), version>=6 && in.readBoolean());
        if(LuteBattleRoyal.enabled(s)&&s.rounds()>64&&!escalatingVersion)throw new IOException(NeoText.get("lute.extendedBattleRoyalRoundsRequireV22"));
        long seed = in.readLong();
        int maxMatches=escalatingVersion&&LuteBattleRoyal.enabled(s)?s.rounds()*(s.players()/2):1024;
        int count = bounded(in.readInt(), 0, maxMatches, "completed matches");
        var results = new ArrayList<LuteTournament.Result>();
        for (int i = 0; i < count; i++) {
            var m = new LuteTournament.Match(in.readInt(), in.readInt(), in.readInt(), in.readInt());
            var outcome = LuteMatchSeries.Outcome.valueOf(in.readUTF());
            var completion = LuteTournament.Completion.valueOf(in.readUTF());
            var games = new ArrayList<LuteMatchSeries.Outcome>();
            int n = bounded(in.readInt(), 0, 1024, "completed games");
            for (int j = 0; j < n; j++) games.add(LuteMatchSeries.Outcome.valueOf(in.readUTF()));
            results.add(new LuteTournament.Result(m, outcome, completion, games));
        }
        var depletions=new ArrayList<LuteTournament.Depletion>();
        if(LuteBattleRoyal.enabled(s)){
            if(version<18)throw new IOException(NeoText.get("lute.battleRoyalRequiresSaveV18"));
            int n=bounded(in.readInt(),0,s.rounds(),"depletion rounds");
            for(int i=0;i<n;i++){
                int round=in.readInt(),a=in.readInt(),t=in.readInt(),d=in.readInt();
                var seats=new ArrayList<Integer>();int k=bounded(in.readInt(),0,s.players(),"depleted participants");
                for(int j=0;j<k;j++)seats.add(bounded(in.readInt(),0,s.players()-1,"depleted seat"));
                depletions.add(new LuteTournament.Depletion(round,seats,a,t,d));
            }
        }else if(version==BATTLE_VERSION)throw new IOException(NeoText.get("lute.invalidBattleRoyalSaveFormat"));
        return new LuteTournament.Snapshot(s, seed, results,depletions);
    }

    private static void writeSettings(DataOutputStream out, LutePools.Settings settings) throws IOException {
        out.writeInt(settings.sets().size());
        for (String set : settings.sets()) out.writeUTF(set);
        out.writeUTF(settings.distribution().name());
        out.writeUTF(settings.humanSet() == null ? "" : settings.humanSet());
        out.writeBoolean(settings.excludeBasicLands());
        for (var rarity : LutePools.Rarity.values()) {
            var rule = settings.rules().get(rarity);
            out.writeInt(rule.quantity()); out.writeBoolean(rule.singleton());
        }
        if(settings.colors().enabled()||settings.mixedExpansions()){out.writeInt(settings.colors().human());out.writeInt(settings.colors().ai());if(settings.mixedExpansions()||settings.colors().lockAi()||settings.colors().expandedRivalOptions())out.writeBoolean(settings.colors().lockAi());}
        if(settings.mixedExpansions())for(String set:settings.sets())out.writeInt(settings.expansionQuantities().get(set));
    }

    private static LutePools.Settings readSettings(DataInputStream in,int deckSize,int version,Map<String,Integer> boosterPacks,Map<String,Integer> startingQuantities) throws IOException {
        List<String> sets = new ArrayList<>();
        int n = bounded(in.readInt(), 1, 4096, "sets");
        for (int i = 0; i < n; i++) sets.add(in.readUTF());
        var distribution = LutePools.Distribution.valueOf(in.readUTF());
        String humanSet = in.readUTF();
        boolean excludeBasics = in.readBoolean();
        Map<LutePools.Rarity, LutePools.Rule> rules = new EnumMap<>(LutePools.Rarity.class);
        for (var rarity : LutePools.Rarity.values()) {
            rules.put(rarity, new LutePools.Rule(bounded(in.readInt(), 0, 250, "rarity quantity"), in.readBoolean()));
        }
        var colors=version>=16?new LuteColorPlan(in.readInt(),in.readInt(),version>=17&&in.readBoolean()):LuteColorPlan.NONE;
        var quantities=new LinkedHashMap<String,Integer>();
        if(version>=MIXED_VERSION)for(String set:sets)quantities.put(set,bounded(in.readInt(),1,LuteExpansionInventory.MAX_QUANTITY,"expansion quantity"));
        startingQuantities.replaceAll((set,nq)->nq<0?quantities.getOrDefault(set,0):nq);
        return new LutePools.Settings(sets,distribution,humanSet.isEmpty()?null:humanSet,rules,excludeBasics,deckSize,colors,quantities,version>=COMPLETE_VERSION,boosterPacks,startingQuantities);
    }

    private static void writeDeck(DataOutputStream out, Deck deck) throws IOException {
        out.writeUTF(deck.getName());
        out.writeUTF(deck.getComment() == null ? "" : deck.getComment());
        out.writeUTF(deck.getSleeveArtKey());
        out.writeInt(deck.getSleeveArtOffset());
        for (var section : List.of(DeckSection.Main, DeckSection.Sideboard)) {
            var pool = deck.get(section);
            writeCards(out, pool == null ? List.of() : pool.toFlatList());
        }
    }

    private static Deck readDeck(DataInputStream in) throws IOException {
        Deck deck = new Deck(in.readUTF());
        deck.setComment(in.readUTF());
        deck.setSleeveArtKey(in.readUTF());
        deck.setSleeveArtOffset(in.readInt());
        for (var section : List.of(DeckSection.Main, DeckSection.Sideboard)) {
            deck.getOrCreate(section).add(readCards(in, MAX_DECK_CARDS));
        }
        return deck;
    }

    private static void writeCards(DataOutputStream out, List<PaperCard> cards) throws IOException {
        out.writeInt(cards.size());
        for (PaperCard card : cards) {
            out.writeUTF(card.getName()); out.writeUTF(card.getEdition());
            out.writeUTF(card.getCollectorNumber()); out.writeInt(card.getArtIndex());
            out.writeUTF(card.getFunctionalVariant()); out.writeBoolean(card.isFoil());
            Map<String,String> flags = card.getMarkedFlags().toMap();
            out.writeInt(flags.size());
            for (var flag : flags.entrySet()) {
                out.writeUTF(flag.getKey()); out.writeUTF(flag.getValue());
            }
        }
    }

    private static List<PaperCard> readCards(DataInputStream in, int max) throws IOException {
        int n = bounded(in.readInt(), 0, max, "cards");
        List<PaperCard> cards = new ArrayList<>(n);
        var db = FModel.getMagicDb().getCommonCards();
        for (int i = 0; i < n; i++) {
            String name = in.readUTF(), edition = in.readUTF(), number = in.readUTF();
            int art = in.readInt();
            String variant = in.readUTF();
            boolean foil = in.readBoolean();
            int flagCount = bounded(in.readInt(), 0, 64, "card flags");
            Map<String,String> flags = new HashMap<>();
            for (int f = 0; f < flagCount; f++) flags.put(in.readUTF(), in.readUTF());
            PaperCard card = db.getCard(name, edition, art);
            if (!matches(card, name, edition, number, art, variant)) {
                card = db.getCard(name, edition, number);
            }
            if (!matches(card, name, edition, number, art, variant)) {
                throw new IOException(NeoText.get("lute.exactPrintingUnavailable") + name + " [" + edition + " #" + number + "]");
            }
            card = foil ? card.getFoiled() : card.getUnFoiled();
            if (!flags.isEmpty()) card = card.copyWithFlags(flags);
            if (!card.getMarkedFlags().toMap().equals(flags)) throw new IOException(NeoText.get("lute.couldNotRestoreCardFlags"));
            cards.add(card);
        }
        return cards;
    }

    private static boolean matches(PaperCard card, String name, String edition, String number, int art, String variant) {
        return card != null && card.getName().equals(name) && card.getEdition().equals(edition)
                && card.getCollectorNumber().equals(number) && card.getArtIndex() == art
                && card.getFunctionalVariant().equals(variant);
    }

    private static int bounded(int n, int min, int max, String field) throws IOException {
        if (n < min || n > max) throw new IOException(NeoText.get("lute.invalid") + field + ": " + n);
        return n;
    }

    private static void validate(LutePracticeSession session) throws IOException {
        var settings = session.settings();
        var series=session.series();
        if(settings.sealed()&&(session.sharedStock()||session.battleRoyal()))throw new IOException(NeoText.get("lute.sealedUsesUnrestrictedIndependentPools"));
        if(settings.mixedExpansions()&&(!session.sharedStock()||!session.sharedSupply().mixed()))throw new IOException(NeoText.get("lute.explicitQuantitiesRequireMixedSharedStock"));
        if(session.sharedStock()){
            if(session.tournament()==null||settings.distribution()!=LutePools.Distribution.EVERYONE_RANDOM)
                throw new IOException(NeoText.get("lute.sharedStockRequiresATournamentWithCommon"));
            session.validateSharedJournal();
        }
        if((session.collectionLimit().enabled()||session.battleRoyal())&&!session.sharedStock())session.validateCollectionJournal();
        if(session.collectionLimit().enabled()&&session.tournament()==null)throw new IOException(NeoText.get("lute.collectionLimitRequiresATournament"));
        if(session.battleRoyal()){
            LuteBattleRoyal.validate(session.tournament().settings(),settings,session.rewards(),session.progression(),session.sharedStock(),session.recycleEliminated());
            if(session.tournament().awaitingDepletion())throw new IOException(NeoText.get("lute.cannotSaveUnsettledBattleRoyalRound"));
            for(int id:session.tournament().survivors())if(!LuteBattleRoyal.viable(settings,id,session.owned(id)))
                throw new IOException(NeoText.get("lute.survivorLacksViableCollection"));
        }
        boolean carried=series!=null&&series.number()>1&&!(session.battleRoyal()&&settings.restrictedOpening());
        if(series!=null&&(session.tournament()==null||series.prior().size()!=session.players().size()))
            throw new IOException(NeoText.get("lute.aPersistentSeriesRequiresItsTournamentAnd"));
        bounded(session.deckNames().size(),1,LutePracticeSession.MAX_DECKS,"human saved decks");
        for(var deck:session.inactiveDecks()) {
            String problem=LutePracticeSession.ownershipProblem(session.owned(0),deck);
            if(session.collectionReturned(0)&&(deck.getMain().countAll()!=0||deck.getOrCreate(DeckSection.Sideboard).countAll()!=0))
                throw new IOException(NeoText.get("lute.returnedCollectionHasANonemptyAlternateDeck"));
            if(problem!=null)throw new IOException(NeoText.get("lute.deck")+deck.getName()+": "+problem);
            for(var section:List.of(DeckSection.Main,DeckSection.Sideboard)) {
                var pool=deck.get(section);if(pool!=null)bounded(pool.countAll(),0,MAX_DECK_CARDS,"deck cards");
            }
        }
        for (var rule : settings.rules().values()) bounded(rule.quantity(), 0, 250, "rarity quantity");
        int total = settings.rules().values().stream().mapToInt(LutePools.Rule::quantity).sum();
        if(!settings.sealed())bounded(total, 1, MAX_POOL, "pool size");
        bounded(settings.sets().size(), 1, 4096, "sets");
        if(!carried&&settings.restrictedOpening()){
            var openingUsed=new HashMap<PaperCard,Integer>();
            for(var player:session.players())for(var card:player.startingPool())
                if(openingUsed.merge(card,1,Integer::sum)>settings.openingQuantity(card.getEdition()))
                    throw new IOException(NeoText.get("lute.openingPrintingExceedsSelectedExpansionQuantity")+card.getName()+" ("+card.getEdition()+")");
        }
        for (var p : session.players()) {
            if (!settings.sets().contains(p.edition()) || (!carried && !settings.sealed() && p.startingPool().size() != total)) {
                throw new IOException(NeoText.get("lute.invalidSetOrPoolSizeForParticipant") + p.id());
            }
            if (p.id() == 0 && settings.distribution() == LutePools.Distribution.HUMAN_CHOOSES
                    && settings.sets().size() > 1 && !p.edition().equals(settings.humanSet())) {
                throw new IOException(NeoText.get("lute.humanExpansionDiffersFromSettings"));
            }
            if(carried){
                // A continued collection can include trades or other-set rewards,
                // and may be smaller or larger than the initial rarity quotas.
                bounded(p.startingPool().size(),0,MAX_DECK_CARDS,"carried collection");
                for(var card:p.startingPool())if(card.getRules().getType().isBasicLand()||!LuteForgeCatalog.canPlay(card)||LuteForgeCatalog.rarity(card.getRarity())==null)
                    throw new IOException(NeoText.get("lute.invalidCarriedCard")+card.getName());
            } else if(settings.sealed()){
                LuteSealedPool.validateOpening(settings,p.startingPool());
                if(!p.edition().equals(settings.sets().get(0)))throw new IOException(NeoText.get("lute.invalidSealedLandAnchor"));
                if(session.collectionLimit().enabled()&&LuteCollectionLimit.count(p.startingPool())>session.collectionLimit().maximum())
                    throw new IOException(NeoText.get("lute.openingSealedPoolExceedsCollectionLimit"));
            } else {
            if(settings.mixedExpansions()){
                var index=new LuteAcquisitionRules.OwnedNames(settings,List.of());
                for(var card:p.startingPool()){
                    if(!index.canReceive(card))throw new IOException(NeoText.get("lute.mixedOpeningPoolViolatesPersonalSingletonAcross"));
                    index.add(card);
                }
            }
            Map<LutePools.Rarity, List<String>> names = new EnumMap<>(LutePools.Rarity.class);
            for (var rarity : LutePools.Rarity.values()) names.put(rarity, new ArrayList<>());
            for (PaperCard card : p.startingPool()) {
                var rarity = LuteForgeCatalog.rarity(card.getRarity());
                if (!((session.sharedStock()?settings.sets().contains(card.getEdition())&&settings.openingAllows(card.getEdition()):card.getEdition().equals(p.edition())) && rarity != null
                        && !(settings.excludeBasicLands() && card.getRules().getType().isBasicLand()))) {
                    throw new IOException(NeoText.get("lute.invalidStartingCard") + card.getName());
                }
                if(settings.colors().enabled()&&!LuteColorPlan.fits(LuteColorPlan.colors(card),settings.colors().mask(p.id())))throw new IOException(NeoText.get("lute.openingCardOutsideAssignedColors")+card.getName());
                names.get(rarity).add(FModel.getMagicDb().getCommonCards().getNormalizedName(card.getName()));
            }
            if(settings.colors().enabled()&&p.startingPool().stream().filter(c->!c.getRules().getType().isLand()).count()<LuteDeckBuilder.nonlandTarget(settings.deckSize()))throw new IOException(NeoText.get("lute.insufficientNonlandOpeningCards"));
            for (var rarity : LutePools.Rarity.values()) {
                var rule = settings.rules().get(rarity);
                var list = names.get(rarity);
                if (list.size() != rule.quantity() || rule.singleton() && new HashSet<>(list).size() != list.size()) {
                    throw new IOException(NeoText.get("lute.startingPoolViolates") + rarity + NeoText.get("lute.rule"));
                }
            }
            }
            Deck deck = p.id() == 0 ? session.humanDeck() : p.deck();
            String problem = LutePracticeSession.ownershipProblem(session.owned(p.id()), deck);
            if (problem != null) throw new IOException(NeoText.get("lute.participant") + p.id() + ": " + problem);
            if(session.collectionReturned(p.id())&&(deck.getMain().countAll()!=0||!session.owned(p.id()).isEmpty()||
                   deck.getOrCreate(DeckSection.Sideboard).countAll()!=0))throw new IOException(NeoText.get("lute.returnedCollectionHasANonemptyDeck"));
            if (p.id() > 0 && !session.eliminated(p.id()) && deck.getMain().countAll() != settings.deckSize()) {
                throw new IOException(NeoText.get("lute.invalidAiDeckSize"));
            }
            if(settings.colors().locked(p.id())&&!session.eliminated(p.id())){
                int mask=settings.colors().mask(p.id());
                var main=deck.getMain().toFlatList();
                if(main.stream().anyMatch(c->!LuteColorPlan.fits(LuteColorPlan.colors(c),mask))||main.stream().filter(c->LuteColorPlan.playableSpell(c,mask)).count()<LuteDeckBuilder.nonlandTarget(settings.deckSize()))
                    throw new IOException(NeoText.get("lute.aiDeckViolatesPersistentColorAssignment"));
            }
            for (var section : List.of(DeckSection.Main, DeckSection.Sideboard)) {
                var pool = deck.get(section);
                if (pool != null) bounded(pool.countAll(), 0, MAX_DECK_CARDS, "deck cards");
            }
        }
    }
}
