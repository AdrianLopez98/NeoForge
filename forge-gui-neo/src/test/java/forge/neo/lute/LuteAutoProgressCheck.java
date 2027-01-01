package forge.neo.lute;

import java.util.List;
import java.util.Random;

/** Scheduler transition stress, using scripted valid results only in this
 * fixture. Runtime simulation always plays the actual Forge engine. */
public final class LuteAutoProgressCheck {
    private LuteAutoProgressCheck() {}
    private static void require(boolean value,String text) {
        if(!value)throw new AssertionError(text);
    }
    public static void run() {
        var options=List.of(
            new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,8,1,0,0,LuteMatchSeries.Format.BO1),
            new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,8,2,0,0,LuteMatchSeries.Format.BO3),
            new LuteTournament.Settings(LuteTournament.Format.ELIMINATION,8,3,0,0,LuteMatchSeries.Format.BO1),
            new LuteTournament.Settings(LuteTournament.Format.SWISS,8,2,3,5,LuteMatchSeries.Format.BO2),
            new LuteTournament.Settings(LuteTournament.Format.ROUND_ROBIN,6,0,0,5,LuteMatchSeries.Format.BO2));
        int events=0,byeRounds=0,inactiveRounds=0,draws=0,aiCount=0;
        for(var opts:options)for(int seed=0;seed<32;seed++) {
            var event=new LuteTournament(opts,seed);
            var rng=new Random(seed);
            int lastRound=0;
            while(!event.finished()) {
                var next=LuteAutoProgress.next(event);
                var human=event.pending().stream().filter(m->m.first()==0||m.second()==0).findFirst().orElse(null);
                require((human!=null)==(next==null),"Automatic progression must wait for a human pairing");
                if(event.round().number()!=lastRound) {
                    lastRound=event.round().number();
                    if(Integer.valueOf(0).equals(event.round().bye())) {byeRounds++;require(next!=null,"Human bye needs automatic AI work");}
                    if(event.standings().stream().anyMatch(s->s.id()==0&&!s.active())) {inactiveRounds++;require(next!=null,"Inactive human needs automatic AI work");}
                }
                var pair=human!=null?human:next;
                require(pair!=null,"An unfinished event must have a human or AI pairing");
                int old=event.history().size();
                LuteTournament.Result result;
                if(human!=null && seed%3==0) result=LuteTournament.Result.forfeit(pair,pair.first()==0?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST);
                else {
                    var series=new LuteMatchSeries(opts.matchFormat());
                    var outcome=rng.nextBoolean()?LuteMatchSeries.Outcome.FIRST:LuteMatchSeries.Outcome.SECOND;
                    series.game(outcome);
                    if(opts.matchFormat()!=LuteMatchSeries.Format.BO1)series.game(opts.matchFormat()==LuteMatchSeries.Format.BO2&&rng.nextBoolean()?
                        (outcome==LuteMatchSeries.Outcome.FIRST?LuteMatchSeries.Outcome.SECOND:LuteMatchSeries.Outcome.FIRST):outcome);
                    result=LuteTournament.Result.played(pair,series);
                }
                if(human==null)aiCount++;
                if(result.outcome()==LuteMatchSeries.Outcome.DRAW)draws++;
                event.record(result);
                require(event.history().size()==old+1,"Exactly one result committed");
                // Simulate a process exit at every boundary. No separate cursor
                // should be needed and no completed pairing may be repeated.
                var restored=LuteTournament.restore(event.snapshot());
                require(java.util.Objects.equals(LuteAutoProgress.next(restored),LuteAutoProgress.next(event)),"Restored scheduling differs");
                require(restored.history().equals(event.history())&&restored.pending().equals(event.pending()),"Restore lost or replayed saved pairing");
                event=restored;
                require(old<200,"Unbounded scheduling loop");
            }
            require(LuteAutoProgress.next(event)==null,"Finished event cannot simulate");
            events++;
        }
        require(byeRounds>0&&inactiveRounds>0&&draws>0,"Tests did not exercise bye, elimination and draws");
        System.out.printf("LUTE AUTO PROGRESS PASS: %d events, %d AI decisions, %d human byes, %d inactive-human rounds, %d draws%n",events,aiCount,byeRounds,inactiveRounds,draws);
    }
    public static void main(String[] args) {run();}
}
