package forge.neo.lute;

import java.util.*;
import java.util.stream.Collectors;
import static forge.neo.lute.LuteTournament.*;

/** Publicly visible pairing information shared by both board presentations.
 * Replaying the actual tournament is local; no seed or private collection
 * information is included in the resulting projection. */
public record LuteBoardSchedule(List<Wave> waves,List<Round> fixtures,List<Integer> seeds,
                                List<Retirement> retirements,List<Integer> champions) {
    public record Wave(Round round,Map<Integer,Standing> before){
        public Wave{before=Map.copyOf(before);}
    }
    public record Retirement(int round,List<Integer> eliminated){
        public Retirement{eliminated=List.copyOf(eliminated);}
    }
    public LuteBoardSchedule{
        waves=List.copyOf(waves);fixtures=List.copyOf(fixtures);seeds=List.copyOf(seeds);
        retirements=List.copyOf(retirements);champions=List.copyOf(champions);
    }
    public static LuteBoardSchedule capture(LuteTournament event){
        var waves=new ArrayList<Wave>();
        // Dynamic rounds must use actual past pairings and round-start records,
        // not recalculate pairings using the current standings.
        if(event.bracket()==null&&event.settings().format()!=Format.ROUND_ROBIN){
            var replay=new LuteTournament(event.settings(),event.snapshot().seed());
            var depletions=event.depletions();int cursor=0,last=-1;
            for(var result:event.history()){
                if(replay.round().number()!=last){
                    last=replay.round().number();
                    waves.add(wave(replay));
                }
                replay.record(result);
                if(replay.awaitingDepletion()&&cursor<depletions.size()){
                    var checkpoint=depletions.get(cursor++);
                    if(checkpoint.round()!=result.match().round())throw new IllegalStateException("Board depletion mismatch");
                    replay.settleDepletion(checkpoint);
                }
            }
            if(cursor!=depletions.size())throw new IllegalStateException("Unreplayed depletion");
            if(!replay.finished()&&replay.round().number()!=last)waves.add(wave(replay));
        }
        var fixtures=event.settings().format()==Format.ROUND_ROBIN?event.roundRobinSchedule():List.<Round>of();
        var seeds=new ArrayList<Integer>();
        if(event.bracket()!=null)for(var s:event.bracket().slots())if(s.lane()==LuteBracket.Lane.UPPER&&s.stage()==1){
            seeds.add(s.first().seat());seeds.add(s.second().seat());
        }
        return new LuteBoardSchedule(waves,fixtures,seeds,event.depletions().stream()
            .map(x->new Retirement(x.round(),x.eliminated())).toList(),event.champions());
    }
    private static Wave wave(LuteTournament t){
        return new Wave(t.round(),t.standings().stream().collect(Collectors.toMap(Standing::id,s->s)));
    }
    public LuteBracket bracket(Settings settings){return seeds.isEmpty()?null:LuteBracket.create(seeds,settings.lossLimit()==2);}
}
