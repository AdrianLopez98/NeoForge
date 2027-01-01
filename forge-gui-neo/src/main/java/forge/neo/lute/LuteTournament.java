package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import static forge.neo.lute.LuteMatchSeries.Outcome;

/**
 * Pure, deterministic tournament scheduler. No GUI, engine, or invented AI
 * results. Result history is replayable for future versioned event persistence.
 */
public final class LuteTournament {
    public static final int MAX_BATTLE_ROUNDS=128;
    public enum Format { ELIMINATION, SWISS, ROUND_ROBIN, BATTLE_ROYAL }
    public enum Completion { PLAYED, FORFEIT }
    public record Settings(Format format, int players, int lossLimit, int winLimit, int rounds,
                           LuteMatchSeries.Format matchFormat, boolean fixedBracket) {
        public Settings(Format format, int players, int lossLimit, int winLimit, int rounds,
                        LuteMatchSeries.Format matchFormat) {
            this(format,players,lossLimit,winLimit,rounds,matchFormat,
                    format==Format.ELIMINATION && lossLimit<=2);
        }
        public Settings {
            Objects.requireNonNull(format); Objects.requireNonNull(matchFormat);
            boolean standard = Set.of(4, 8, 16, 32).contains(players);
            if (fixedBracket && (format != Format.ELIMINATION || lossLimit > 2)) invalid();
            switch (format) {
                case ELIMINATION -> {
                    if (!standard || lossLimit < 1 || lossLimit > 3 || winLimit != 0 || rounds != 0
                            || matchFormat == LuteMatchSeries.Format.BO2) invalid();
                }
                case SWISS -> {
                    if (!standard || rounds < 3 || rounds > Math.min(7, players - 1)
                            || lossLimit < 0 || lossLimit > 5 || winLimit < 0 || winLimit > rounds) invalid();
                }
                case BATTLE_ROYAL -> {
                    if (!standard || lossLimit!=0 || winLimit!=0 || rounds<1 || rounds>MAX_BATTLE_ROUNDS) invalid();
                }
                case ROUND_ROBIN -> {
                    if (!Set.of(4, 6, 8).contains(players) || lossLimit != 0 || winLimit != 0
                            || rounds != players - 1) invalid();
                }
            }
        }
        private static void invalid() { throw new IllegalArgumentException(NeoText.get("lute.tournamentSettingsNotSupported")); }
    }

    /** Stable pairing identifier: round number + table index, with exact participant identities. */
    public record Match(int round, int table, int first, int second) {}
    public record Result(Match match, Outcome outcome, Completion completion, List<Outcome> games) {
        public Result {
            Objects.requireNonNull(match); Objects.requireNonNull(outcome); Objects.requireNonNull(completion);
            games = List.copyOf(games);
            if (completion == Completion.FORFEIT && (outcome == Outcome.DRAW || !games.isEmpty())) {
                throw new IllegalArgumentException(NeoText.get("lute.forfeitRequiresAWinnerAndNoPlayed"));
            }
        }
        public static Result played(Match match, LuteMatchSeries series) {
            return new Result(match, series.result().orElseThrow(() -> new IllegalStateException(NeoText.get("lute.matchIsIncomplete"))),
                    Completion.PLAYED, series.games());
        }
        public static Result forfeit(Match match, Outcome winner) {
            return new Result(match, winner, Completion.FORFEIT, List.of());
        }
        /** Whether this completed match produced a win and a loss.
         * Reward eligibility is separate (draws may have an optional prize).
         * Abandoning/interrupting an unfinished match produces no Result. */
        public boolean decisive() { return outcome != Outcome.DRAW; }
    }
    public record Round(int number, List<Match> matches, Integer bye) {
        public Round { matches = List.copyOf(matches); }
    }
    public record Standing(int id, int wins, int losses, int draws, int byes, int points,
                           double opponentMatchPointsPct, boolean active) {}
    /** The independently replayable post-reward ownership checkpoint. Cursors
     * identify the exact collection journal state, before any reserve returns. */
    public record Depletion(int round,List<Integer> eliminated,int awardsBefore,int tradesBefore,int discardsBefore) {
        public Depletion {
            eliminated=List.copyOf(eliminated);
            if(round<1||awardsBefore<0||tradesBefore<0||discardsBefore<0||
                    !eliminated.equals(eliminated.stream().distinct().sorted().toList())||
                    eliminated.stream().anyMatch(i->i<0))throw new IllegalArgumentException(NeoText.get("lute.invalidDepletionCheckpoint"));
        }
    }
    public record Snapshot(Settings settings,long seed,List<Result> results,List<Depletion> depletions) {
        public Snapshot(Settings settings,long seed,List<Result> results){this(settings,seed,results,List.of());}
        public Snapshot { results=List.copyOf(results);depletions=List.copyOf(depletions); }
    }

    private static final class Score {
        int wins, losses, draws, byes;
        final Map<Integer,Integer> opponents = new HashMap<>();
        int points(boolean swiss) { return wins * 3 + draws + (swiss ? byes * 3 : 0); }
        double matchPointsPct() {
            int played = wins + losses + draws;
            return played == 0 ? 0 : (wins * 3.0 + draws) / (played * 3.0);
        }
    }

    private final Settings settings;
    private final long seed;
    private final List<Integer> seats;
    private final int[] seedRank;
    private final Score[] scores;
    private final LuteBracket bracket;
    private final List<Result> history = new ArrayList<>();
    private final Set<Match> pending = new LinkedHashSet<>();
    private Round round;
    private boolean finished;
    private final Set<Integer> depleted=new HashSet<>();
    private final List<Depletion> depletions=new ArrayList<>();
    private int roundNumber;

    public LuteTournament(Settings settings, long seed) {
        this.settings = Objects.requireNonNull(settings); this.seed = seed;
        seats = new ArrayList<>();
        scores = new Score[settings.players()];
        seedRank = new int[settings.players()];
        for (int i = 0; i < scores.length; i++) { seats.add(i); scores[i] = new Score(); }
        Collections.shuffle(seats, new Random(seed));
        for (int i = 0; i < seats.size(); i++) seedRank[seats.get(i)] = i;
        bracket = settings.fixedBracket() ? LuteBracket.create(seats,settings.lossLimit()==2) : null;
        nextRound();
    }

    public LuteBracket bracket() { return bracket; }
    /** Round robin has a known complete schedule without predicting results. */
    public List<Round> roundRobinSchedule() {
        if (settings.format()!=Format.ROUND_ROBIN) return List.of();
        var out=new ArrayList<Round>();
        for(int number=1;number<=settings.rounds();number++) {
            var matches=new ArrayList<Match>(); var pairs=roundRobinPairs(number);
            for(int i=0;i<pairs.size();i++) matches.add(new Match(number,i+1,pairs.get(i)[0],pairs.get(i)[1]));
            out.add(new Round(number,matches,null));
        }
        return List.copyOf(out);
    }
    private List<int[]> roundRobinPairs(int number) {
        var ring=new ArrayList<>(seats);
        Collections.rotate(ring.subList(1,ring.size()),number-1);
        var pairs=new ArrayList<int[]>();
        for(int i=0;i<ring.size()/2;i++) pairs.add(new int[]{ring.get(i),ring.get(ring.size()-1-i)});
        return pairs;
    }
    public Settings settings() { return settings; }
    public Round round() { return round; }
    public List<Match> pending() { return List.copyOf(pending); }
    public boolean finished() { return finished; }
    public boolean battleRoyal(){return settings.format()==Format.BATTLE_ROYAL;}
    public boolean awaitingDepletion(){return battleRoyal()&&!finished&&pending.isEmpty();}
    public boolean depleted(int id){checkId(id);return depleted.contains(id);}
    public List<Integer> survivors(){return activeIds();}
    public List<Depletion> depletions(){return List.copyOf(depletions);}
    public Snapshot snapshot() { return new Snapshot(settings, seed, history,depletions); }
    public List<Result> history() { return List.copyOf(history); }

    public static LuteTournament restore(Snapshot snapshot) {
        var event = new LuteTournament(snapshot.settings(), snapshot.seed());
        int cursor=0;
        for (Result result : snapshot.results()){
            event.record(result);
            if(event.awaitingDepletion()&&cursor<snapshot.depletions().size())
                event.settleDepletion(snapshot.depletions().get(cursor++));
        }
        if(cursor!=snapshot.depletions().size())throw new IllegalArgumentException(NeoText.get("lute.unexpectedDepletionHistory"));
        return event;
    }

    /** Only an explicitly completed played or forfeited match can enter standings.
     * Interrupted games/matches leave the pairing pending. Elimination draws
     * need a decisive replay before crediting either participant. */
    public void record(Result result) {
        Objects.requireNonNull(result);
        if (finished || !pending.contains(result.match())) throw new IllegalArgumentException(NeoText.get("lute.matchNotPending"));
        if (result.completion() == Completion.PLAYED) {
            var series = new LuteMatchSeries(settings.matchFormat());
            for (Outcome game : result.games()) series.game(game);
            if (series.result().orElse(null) != result.outcome()) {
                throw new IllegalArgumentException(NeoText.get("lute.resultDoesNotDescribeACompleteMatch"));
            }
        }
        if (settings.format() == Format.ELIMINATION && result.outcome() == Outcome.DRAW) {
            throw new IllegalArgumentException(NeoText.get("lute.resolveTheEliminationTieBeforeRecordingA"));
        }
        var match = result.match();
        Score a = scores[match.first()], b = scores[match.second()];
        switch (result.outcome()) {
            case FIRST -> { a.wins++; b.losses++; }
            case SECOND -> { a.losses++; b.wins++; }
            case DRAW -> { a.draws++; b.draws++; }
        }
        a.opponents.merge(match.second(), 1, Integer::sum);
        b.opponents.merge(match.first(), 1, Integer::sum);
        history.add(result);
        pending.remove(match);
        if (pending.isEmpty()&&!battleRoyal()) nextRound();
    }

    /** No next pairing may exist before the full round economy has settled. */
    public void settleDepletion(Depletion settlement){
        if(!awaitingDepletion()||settlement.round()!=round.number())throw new IllegalArgumentException(NeoText.get("lute.noCompletedBattleRoyalRoundAwaitingSettlement"));
        if(!depletions.isEmpty()){
            var prior=depletions.get(depletions.size()-1);
            if(settlement.awardsBefore()<prior.awardsBefore()||settlement.tradesBefore()<prior.tradesBefore()||settlement.discardsBefore()<prior.discardsBefore())
                throw new IllegalArgumentException(NeoText.get("lute.depletionJournalMovedBackwards"));
        }
        for(int seat:settlement.eliminated()){
            checkId(seat);
            if(!active(seat)||round.matches().stream().noneMatch(m->m.first()==seat||m.second()==seat))
                throw new IllegalArgumentException(NeoText.get("lute.cannotDepleteARetiredOrUnpairedParticipant"));
        }
        depleted.addAll(settlement.eliminated());depletions.add(settlement);nextRound();
    }

    /** Provisional standings policy: points, average actual opponents'
     * match-points percentage, match wins, then deterministic seed order. */
    public List<Standing> standings() {
        List<Standing> values = new ArrayList<>();
        for (int id = 0; id < scores.length; id++) {
            Score s = scores[id];
            values.add(new Standing(id, s.wins, s.losses, s.draws, s.byes,
                    s.points(settings.format() == Format.SWISS), opponentsPct(id), !finished && active(id)));
        }
        values.sort(Comparator.comparingInt(Standing::points).reversed()
                .thenComparing(Comparator.comparingDouble(Standing::opponentMatchPointsPct).reversed())
                .thenComparing(Comparator.comparingInt(Standing::wins).reversed())
                .thenComparingInt(s -> seedRank[s.id()]));
        return List.copyOf(values);
    }

    /** Final placement in elimination follows the round of the deciding loss.
     * Earlier exits cannot outrank later exits just because they earned more wins.
     * For eliminations in the same round use the ordinary standings tie-breakers. */
    public List<Standing> finalStandings() {
        if (!finished) return standings();
        if(battleRoyal()){
            var exit=new int[scores.length];Arrays.fill(exit,Integer.MAX_VALUE);
            for(var d:depletions)for(int i:d.eliminated())exit[i]=d.round();
            var ranked=new ArrayList<>(standings());ranked.sort(Comparator.<Standing>comparingInt(s->exit[s.id()]).reversed());return List.copyOf(ranked);
        }
        if(settings.format()!=Format.ELIMINATION)return standings();
        var eliminatedRound = new int[scores.length];
        for (var result : history) {
            int loser = result.outcome() == Outcome.FIRST ? result.match().second() : result.match().first();
            eliminatedRound[loser] = result.match().round();
        }
        var ranked = new ArrayList<>(standings());
        var champions = champions();
        ranked.sort(Comparator.<Standing>comparingInt(s -> champions.contains(s.id()) ? Integer.MAX_VALUE : eliminatedRound[s.id()]).reversed());
        return List.copyOf(ranked);
    }

    public int finalPlace(int id) {
        checkId(id);
        if (!finished) throw new IllegalStateException(NeoText.get("lute.tournamentHasNotFinished"));
        var ranked = finalStandings();
        for (int i = 0; i < ranked.size(); i++) if (ranked.get(i).id() == id) return i + 1;
        throw new IllegalStateException(NeoText.get("lute.participantMissingFromFinalStandings"));
    }

    /** Potential future eligibility. At intermediate round states, other
     * unfinished results can still retire the remaining opponents. Reward
     * resolution must re-check at the completed-round boundary. */
    public boolean hasPotentialFutureMatch(int id) {
        checkId(id);
        if (finished || !active(id)) return false;
        if (pending.stream().anyMatch(m -> m.first() == id || m.second() == id)) return true;
        if (settings.format() == Format.ELIMINATION) return activeIds().size() > 1;
        return roundNumber < settings.rounds() && activeIds().size() > 1;
    }

    public List<Integer> champions() {
        if (!finished) return List.of();
        if (settings.format() == Format.ELIMINATION) return activeIds();
        if(battleRoyal())return activeIds().size()==1?activeIds():List.of();
        var ranked = standings();
        return ranked.isEmpty() ? List.of() : List.of(ranked.get(0).id());
    }

    private void checkId(int id) {
        if (id < 0 || id >= scores.length) throw new IllegalArgumentException(NeoText.get("lute.unknownParticipant"));
    }

    private boolean active(int id) {
        Score s = scores[id];
        return !depleted.contains(id) && (settings.lossLimit() == 0 || s.losses < settings.lossLimit())
                && (settings.winLimit() == 0 || s.wins < settings.winLimit());
    }
    private List<Integer> activeIds() {
        return seats.stream().filter(this::active).toList();
    }
    private double opponentsPct(int id) {
        int count = 0; double sum = 0;
        // Iterate in stable ID order so floating-point accumulation is reproducible.
        for (int other = 0; other < scores.length; other++) {
            int times = scores[id].opponents.getOrDefault(other, 0);
            count += times;
            sum += scores[other].matchPointsPct() * times;
        }
        return count == 0 ? 0 : sum / count;
    }

    private void nextRound() {
        if (!pending.isEmpty()) throw new IllegalStateException(NeoText.get("lute.roundStillHasMatches"));
        List<Integer> ids = new ArrayList<>(activeIds());
        if (ids.size() < 2 || (settings.format() != Format.ELIMINATION && roundNumber == settings.rounds())) {
            finished = true;
            return;
        }
        roundNumber++;
        if (bracket != null) {
            var matches = bracket.matches(roundNumber,history);
            if(matches.isEmpty()) throw new IllegalStateException(NeoText.get("lute.bracketHasNoMatchesBeforeEventCompletion"));
            round = new Round(roundNumber,matches,null);
            pending.addAll(matches);
            return;
        }
        List<int[]> pairs;
        Integer bye = null;
        if (settings.format() == Format.ROUND_ROBIN) {
            pairs = roundRobinPairs(roundNumber);
        } else {
            if (settings.format() == Format.SWISS||battleRoyal()) {
                Map<Integer,Integer> rank = new HashMap<>();
                var sorted = standings();
                for (int i = 0; i < sorted.size(); i++) rank.put(sorted.get(i).id(), i);
                ids.sort(Comparator.comparingInt(rank::get));
            } else {
                ids.sort(Comparator.comparingInt((Integer i) -> scores[i].losses)
                        .thenComparing(Comparator.comparingInt((Integer i) -> scores[i].wins).reversed())
                        .thenComparingInt(i -> seedRank[i]));
            }
            if ((ids.size() & 1) != 0) {
                int minByes = ids.stream().mapToInt(i -> scores[i].byes).min().orElseThrow();
                // Lowest-ranked eligible Swiss participant with the fewest byes;
                // elimination gives preference to the higher-ranked same-loss bracket.
                if (settings.format() == Format.SWISS||battleRoyal()) {
                    for (int i = ids.size() - 1; i >= 0; i--) {
                        if (scores[ids.get(i)].byes == minByes) { bye = ids.remove(i); break; }
                    }
                } else {
                    for (int i = 0; i < ids.size(); i++) {
                        if (scores[ids.get(i)].byes == minByes) { bye = ids.remove(i); break; }
                    }
                }
                // Bye is not a played victory; no win cap or loot trigger.
                scores[bye].byes++;
            }
            pairs = pair(ids);
        }
        List<Match> matches = new ArrayList<>();
        for (int i = 0; i < pairs.size(); i++) {
            int[] pair = pairs.get(i);
            matches.add(new Match(roundNumber, i + 1, pair[0], pair[1]));
        }
        round = new Round(roundNumber, matches, bye);
        pending.addAll(matches);
    }

    /** Try to avoid all rematches with bounded deterministic search; if no
     * feasible solution is found, use closest compatible pairing, balancing
     * match history and score/loss bracket preference. */
    private List<int[]> pair(List<Integer> ids) {
        var result = new ArrayList<int[]>();
        if (pairUnique(ids, result, new int[]{50_000})) return result;
        result.clear();
        var remaining = new ArrayList<>(ids);
        while (!remaining.isEmpty()) {
            int a = remaining.remove(0);
            int b = candidateOrder(a, remaining, false).get(0);
            remaining.remove(Integer.valueOf(b));
            result.add(new int[]{a, b});
        }
        return result;
    }

    private boolean pairUnique(List<Integer> ids, List<int[]> out, int[] budget) {
        if (ids.isEmpty()) return true;
        if (--budget[0] < 0) return false;
        int a = ids.get(0);
        List<Integer> remaining = new ArrayList<>(ids.subList(1, ids.size()));
        for (int b : candidateOrder(a, remaining, true)) {
            var next = new ArrayList<>(remaining); next.remove(Integer.valueOf(b));
            out.add(new int[]{a, b});
            if (pairUnique(next, out, budget)) return true;
            out.remove(out.size() - 1);
            if (budget[0] < 0) return false;
        }
        return false;
    }

    private List<Integer> candidateOrder(int a, List<Integer> candidates, boolean unique) {
        var comparator = Comparator.comparingInt((Integer b) -> scores[a].opponents.getOrDefault(b, 0))
                .thenComparingInt(b -> settings.format() == Format.ELIMINATION
                        ? Math.abs(scores[a].losses - scores[b].losses)
                        : Math.abs(scores[a].points(true) - scores[b].points(true)))
                .thenComparingInt(candidates::indexOf);
        return candidates.stream().filter(b -> !unique || !scores[a].opponents.containsKey(b))
                .sorted(comparator).toList();
    }
}
