package forge.neo.lute;

import forge.neo.NeoText;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Independent event folders; the old single-slot save is recognized in place.
 * A deleted event is archived by a durable marker rather than destroying cards
 * or its recovery copy. Names are never used as path components. */
public final class LuteEventLibrary {
    public static final String LEGACY="legacy";
    private final Path root;
    private final Path events;
    public record Entry(String id,String name,String summary,Instant savedAt,boolean readable) {}
    public record Created(String id,Instant savedAt) {}
    public LuteEventLibrary(Path root) { this.root=root; events=root.resolve("events"); }
    public static LuteEventLibrary profile() { return new LuteEventLibrary(LuteLocalFiles.root()); }
    public Path root() { return root; }
    private static boolean idValid(String id) {
        if(LEGACY.equals(id)) return true;
        try { return UUID.fromString(id).toString().equals(id); }
        catch(RuntimeException e) { return false; }
    }
    private Path dir(String id) {
        if(!idValid(id)) throw new IllegalArgumentException(NeoText.get("lute.invalidLUTEEventIdentity"));
        return LEGACY.equals(id)?root:events.resolve(id);
    }
    public LuteSaveStore store(String id) { return new LuteSaveStore(dir(id),()->hasSuccessor(id)||retired(id)); }
    /** Stable identity even after a crash or repeat click; archived and unreadable
     * children also reserve this identity, so they can never be replaced. */
    private static String successorId(String parent){
        return UUID.nameUUIDFromBytes(("L.U.T.E. successor:"+parent).getBytes(StandardCharsets.UTF_8)).toString();
    }
    public boolean hasSuccessor(String id){
        if(LEGACY.equals(id))return false;
        return !Files.notExists(dir(successorId(id)),LinkOption.NOFOLLOW_LINKS);
    }
    public boolean retired(String id){return !Files.notExists(dir(id).resolve("series-ended.marker"),LinkOption.NOFOLLOW_LINKS);}
    /** Explicitly end a completed run while retaining its result and collection. */
    public void retireSeries(String id) throws IOException {
        synchronized(LuteSaveStore.SERIES_LOCK){
            if(!visible(id)||hasSuccessor(id))throw new IOException(NeoText.get("lute.onlyTheLatestCompletedTournamentCanEnd"));
            if(retired(id))return;
            var saved=store(id).load();
            if(saved==null||saved.recovered()||saved.session().series()==null||!saved.session().tournament().finished())
                throw new IOException(NeoText.get("lute.completeAndSaveTheTournamentBeforeEnding"));
            LuteLocalFiles.write(dir(id).resolve("series-ended.marker"),new byte[]{1});
        }
    }
    public record Continued(String id,String name,LuteSaveStore.Loaded loaded,boolean reused){}
    public Continued continueSeries(String parent) throws IOException {
        synchronized(LuteSaveStore.SERIES_LOCK){
            if(LEGACY.equals(parent)||!visible(parent)||retired(parent))throw new IOException(NeoText.get("lute.theParentEventIsUnavailable"));
            var saved=store(parent).load();
            if(saved==null||saved.session().series()==null||!saved.session().canContinueSeries())
                throw new IOException(NeoText.get("lute.thisTournamentCannotContinue"));
            String child=successorId(parent);
            if(hasSuccessor(parent)){
                // Never regenerate, even if the successor is corrupt or archived.
                if(!visible(child))throw new IOException(NeoText.get("lute.theNextTournamentAlreadyExistsButIs"));
                var loaded=store(child).load();
                var series=loaded==null?null:loaded.session().series();
                var prior=saved.session().series();
                if(series==null||!parent.equals(series.predecessor())||!prior.id().equals(series.id())||series.number()!=prior.number()+1)
                    throw new IOException(NeoText.get("lute.nextTournamentIdentityMismatchFilesRetained"));
                return new Continued(child,name(child),loaded,true);
            }
            if(saved.recovered())throw new IOException(NeoText.get("lute.saveTheRecoveredParentSuccessfullyBeforeContinuing"));
            var next=saved.session().continueSeries(parent);
            String title=name(parent);
            var result=createWithId(title,next,child);
            return new Continued(child,title,new LuteSaveStore.Loaded(next,result.savedAt(),false),false);
        }
    }
    private boolean visible(String id) {
        Path d=dir(id);
        return Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)&&!Files.exists(d.resolve("archived.marker"))&&store(id).exists();
    }
    public List<String> ids() throws IOException {
        var ids=new ArrayList<String>();
        if(visible(LEGACY)) ids.add(LEGACY);
        if(Files.isDirectory(events,LinkOption.NOFOLLOW_LINKS)) try(var dirs=Files.list(events)) {
            for(var d:dirs.toList()) {
                String id=d.getFileName().toString();
                if(!LEGACY.equals(id)&&idValid(id)&&visible(id)) ids.add(id);
            }
        }
        return List.copyOf(ids);
    }
    public boolean hasEvents() {
        try { return !ids().isEmpty(); }
        catch(IOException e) { return true; } // don't imply missing saves on an I/O failure
    }
    public String name(String id) throws IOException {
        var path=dir(id).resolve("name.txt");
        if(!Files.exists(path)) return LEGACY.equals(id)?NeoText.get("lute.previousLUTEEvent"):NeoText.get("lute.lUTEEvent");
        return LuteLocalFiles.name(new String(LuteLocalFiles.read(path,1024),StandardCharsets.UTF_8));
    }
    public List<Entry> entries() throws IOException {
        var out=new ArrayList<Entry>();
        for(String id:ids()) {
            String name;
            try { name=name(id); } catch(Exception e) { name=NeoText.get("lute.unnamedEvent"); }
            try {
                var loaded=store(id).load();
                if(loaded==null) throw new IOException(NeoText.get("lute.missingSave"));
                var s=loaded.session();
                var event=s.tournament();
                String summary;
                if(event==null) summary=NeoText.get("lute.practice")+s.wins()+"–"+s.losses()+" W–L";
                else {
                    var standing=event.standings().stream().filter(p->p.id()==0).findFirst().orElseThrow();
                    summary=format(event.settings())+" · "+event.settings().players()+NeoText.get("lute.players")
                            +standing.wins()+"–"+standing.losses()+"–"+standing.draws()+" W–L–D · "
                            +(event.finished()?NeoText.get("lute.complete"):NeoText.get("lute.round")+event.round().number());
                }
                if(s.series()!=null)summary=s.progression()+NeoText.get("lute.tournament")+s.series().number()
                        +(retired(id)?NeoText.get("lute.ended"):hasSuccessor(id)?NeoText.get("lute.history"):"")+" · "+summary;
                summary+=" · "+(s.settings().sealed()?NeoText.get("lute.sealed")+s.settings().packCount()+NeoText.get("lute.boosters"):s.sharedStock()?(s.settings().completeExpansions()?NeoText.get("lute.shared")+s.settings().expansionQuantities().values().stream().mapToInt(Integer::intValue).sum()+NeoText.get("lute.sets"):NeoText.get("lute.shared2")+s.sharedCopies()+"×"):s.players().get(0).edition())+(loaded.recovered()?NeoText.get("lute.backupAvailable"):"");
                out.add(new Entry(id,name,summary,loaded.savedAt(),true));
            } catch(Exception e) {
                out.add(new Entry(id,name,NeoText.get("lute.unableToReadSavedProgressFilesKept"),Instant.EPOCH,false));
            }
        }
        out.sort(Comparator.comparing(Entry::savedAt).reversed().thenComparing(Entry::id));
        return List.copyOf(out);
    }
    /** Read-only leaderboard derived from the latest readable checkpoint of each
     * career. Archived results remain available; never sum overlapping checkpoints.
     * Only completed tournaments count, even if the next tournament is underway. */
    public record CareerRecord(UUID id,String name,int tournament,int completed,LuteSeries.Stats stats,
            String mode,String status,String challenge,boolean incompleteMedals,boolean recovered,Instant savedAt){
        public String share(){
            return NeoText.get("lute.lUTEHallOfFame")+name+" · "+mode+" · "+status+"\n"+
                completed+NeoText.get("lute.tournamentsCompleted")+stats.record()+NeoText.get("lute.wLDGold")+stats.championships()+
                NeoText.get("lute.silver")+stats.silver()+NeoText.get("lute.bronze")+stats.bronze()+"\n"+challenge+
                (incompleteMedals?NeoText.get("lute.nearlierSilverBronzeTotalsMayBeIncomplete"):"")+
                (recovered?NeoText.get("lute.nrecordFromBackupCheckpoint"):"")+NeoText.get("lute.nlocalRecordNotOnlineVerified");
        }
    }
    public record HallOfFame(List<CareerRecord> careers,int unreadable){
        public HallOfFame { careers=List.copyOf(careers); }
    }
    public HallOfFame hallOfFame() throws IOException {
        var ids=new ArrayList<String>();
        if(store(LEGACY).exists())ids.add(LEGACY);
        if(Files.isDirectory(events,LinkOption.NOFOLLOW_LINKS))try(var dirs=Files.list(events)){
            for(var d:dirs.toList()){
                String id=d.getFileName().toString();
                if(!LEGACY.equals(id)&&idValid(id)&&Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)&&store(id).exists())ids.add(id);
            }
        }
        Map<UUID,CareerRecord> latest=new HashMap<>();
        int unreadable=0;
        for(String id:ids)try{
            var loaded=store(id).load();
            if(loaded==null)throw new IOException(NeoText.get("lute.missingSave2"));
            var session=loaded.session();var career=session.series();var t=session.tournament();
            if(career==null||t==null)continue;
            boolean finished=t.finished();
            int completed=career.number()-1+(finished?1:0);
            var stats=(finished?career.through(t):career.prior()).get(0);
            String mode=career.mode()==LuteSeries.Mode.IRONMAN?NeoText.get("lute.ironCareerTop")+career.qualifyingPlaces():NeoText.get("lute.career");
            boolean archived=Files.exists(dir(id).resolve("archived.marker"));
            String status=archived?NeoText.get("lute.archived"):retired(id)?NeoText.get("lute.ended2"):hasSuccessor(id)?NeoText.get("lute.priorCheckpoint"):
                    !finished?NeoText.get("lute.inProgress"):career.canContinue(t)?NeoText.get("lute.qualifiedToContinue"):NeoText.get("lute.careerEnded");
            String title;
            try{title=name(id);}catch(Exception e){title=NeoText.get("lute.unnamedEvent");}
            var record=new CareerRecord(career.id(),title,career.number(),completed,stats,mode,status,
                challenge(session)+NeoText.get("lute.deckMin")+session.settings().deckSize()+" · "+String.join(", ",session.settings().expansionLabels()),
                career.trackedTournaments()<career.number()-1,loaded.recovered(),loaded.savedAt());
            latest.merge(career.id(),record,(a,b)->{
                if(a.tournament()!=b.tournament())return a.tournament()>b.tournament()?a:b;
                if(a.completed()!=b.completed())return a.completed()>b.completed()?a:b;
                return a.savedAt().isAfter(b.savedAt())?a:b;
            });
        }catch(Exception e){unreadable++;}
        var sorted=latest.values().stream().filter(r->r.completed()>0).sorted(
                Comparator.<CareerRecord>comparingLong(r->r.stats().championships()).reversed()
                .thenComparing(Comparator.comparingLong((CareerRecord r)->r.stats().silver()).reversed())
                .thenComparing(Comparator.comparingLong((CareerRecord r)->r.stats().bronze()).reversed())
                .thenComparing(Comparator.comparingInt(CareerRecord::completed).reversed())
                .thenComparing(CareerRecord::name).thenComparing(CareerRecord::id)).toList();
        return new HallOfFame(sorted,unreadable);
    }
    public static String challenge(LutePracticeSession s){
        var t=s.tournament().settings();var r=s.rewards();
        String ante=r.anteSelectionLabel()+(r.expandedAnte()?" · "+r.anteRollMode():"");
        String recovery=r.reinforcement()?NeoText.get("lute.recovery")+r.recovery().maxRecoveries()+" / "+(r.careerRecoveryLimit()?NeoText.get("lute.career2"):"tournament")+NeoText.get("lute.every")+r.recovery().everyLosses()+NeoText.get("lute.losses"):NeoText.get("lute.noReinforcements");
        return format(t)+" · "+t.players()+NeoText.get("lute.players")+t.matchFormat()+NeoText.get("lute.ai")+String.join(", ",s.aiProfiles())+" · "+ante+
                (r.anteEscalationInterval()>0?NeoText.get("lute.ante1Every")+r.anteEscalationInterval()+NeoText.get("lute.rounds"):"")+" · "+recovery+" · "+(s.sharedStock()?NeoText.get("lute.sharedStock"):NeoText.get("lute.independentPools"))+" · "+(s.collectionLimit().enabled()?NeoText.get("lute.cap")+s.collectionLimit().maximum():NeoText.get("lute.noCollectionCap"))+
                (s.settings().colors().lockAi()?NeoText.get("lute.lockedRivalColors"):"")+(s.settings().restrictedOpening()?NeoText.get("lute.opening")+String.join("/",s.settings().openingLabels()):"");
    }
    public static String format(LuteTournament.Settings s) {
        return switch(s.format()) {
            case SWISS -> NeoText.get("lute.swiss");
            case ROUND_ROBIN -> NeoText.get("lute.roundRobin");
            case BATTLE_ROYAL -> NeoText.get("lute.battleRoyal");
            case ELIMINATION -> switch(s.lossLimit()) {
                case 1 -> NeoText.get("lute.singleElimination"); case 2 -> NeoText.get("lute.doubleElimination"); default -> NeoText.get("lute.tripleElimination");
            };
        };
    }
    public Created create(String name,LutePracticeSession session) throws IOException {
        if(session.series()!=null&&session.series().number()!=1)throw new IOException(NeoText.get("lute.useTheLinkedContinuationOperation"));
        return createWithId(name,session,UUID.randomUUID().toString());
    }
    private Created createWithId(String name,LutePracticeSession session,String id) throws IOException {
        String title=LuteLocalFiles.name(name);
        Files.createDirectories(events);
        if(!Files.notExists(dir(id),LinkOption.NOFOLLOW_LINKS))throw new IOException(NeoText.get("lute.eventIdentityAlreadyExistsFilesRetained"));
        Path staged=Files.createTempDirectory(events,".pending-");
        try {
            Instant time=new LuteSaveStore(staged).save(session);
            LuteLocalFiles.write(staged.resolve("name.txt"),title.getBytes(StandardCharsets.UTF_8));
            Files.move(staged,dir(id),StandardCopyOption.ATOMIC_MOVE);
            return new Created(id,time);
        } finally {
            if(Files.exists(staged)) {
                // Only removes known files written within this newly created private stage.
                for(String file:List.of("practice.lute","practice.previous.lute","name.txt"))
                    Files.deleteIfExists(staged.resolve(file));
                Files.deleteIfExists(staged);
            }
        }
    }
    public void rename(String id,String title) throws IOException {
        if(!visible(id)) throw new IOException(NeoText.get("lute.eventNoLongerExists"));
        LuteLocalFiles.write(dir(id).resolve("name.txt"),LuteLocalFiles.name(title).getBytes(StandardCharsets.UTF_8));
    }
    public void archive(String id) throws IOException {
        if(!visible(id)) throw new IOException(NeoText.get("lute.eventNoLongerExists"));
        LuteLocalFiles.write(dir(id).resolve("archived.marker"),new byte[]{1});
    }
}
