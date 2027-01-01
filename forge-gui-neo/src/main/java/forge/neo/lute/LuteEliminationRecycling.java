package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;

/** Edition-independent classification of actual, permanent loss-limit eliminations.
 * A retired Swiss winner and a completed league are not eliminations. */
public final class LuteEliminationRecycling {
    private LuteEliminationRecycling(){}
    public record SeatRound(int round,int player){}
    public record Return(int round,int awardsBefore,int tradesBefore,int discardsBefore,int player,List<PaperCard> cards){
        public Return{
            cards=List.copyOf(cards);
            if(round<1||awardsBefore<0||tradesBefore<0||discardsBefore<0||player<0
                    ||cards.stream().anyMatch(LuteCollectionLimit::basic))
                throw new IllegalArgumentException("Invalid elimination return.");
        }
    }
    static List<Integer> eligible(LuteTournament event,LuteSeries series){
        if(event.battleRoyal())return event.standings().stream().filter(s->event.depleted(s.id())).map(LuteTournament.Standing::id).sorted().toList();
        int limit=event.settings().lossLimit();
        if(limit==0)return List.of();
        // Career preserves the entire roster across tournaments. Ironman can
        // preserve the entire roster only if the human qualifies; defer recycling
        // until the outcome of the run is known, not merely bracket status.
        if(series!=null&&(series.mode()==LuteSeries.Mode.CAREER||!event.finished()||series.canContinue(event)))return List.of();
        return event.standings().stream().filter(s->s.losses()>=limit).map(LuteTournament.Standing::id).sorted().toList();
    }
    /** Independently replay schedule boundaries to verify every expected return. */
    static List<SeatRound> expected(LuteTournament finalState,LuteSeries series){
        if(finalState.battleRoyal())return finalState.depletions().stream().flatMap(s->s.eliminated().stream().map(id->new SeatRound(s.round(),id))).toList();
        var replay=new LuteTournament(finalState.settings(),finalState.snapshot().seed());
        var expected=new ArrayList<SeatRound>();var seen=new HashSet<Integer>();
        for(var result:finalState.history()){
            replay.record(result);int round=result.match().round();
            if(replay.finished()||replay.round().number()!=round)
                for(int seat:eligible(replay,series))if(seen.add(seat))expected.add(new SeatRound(round,seat));
        }
        return List.copyOf(expected);
    }
    static void validateSchedule(LuteTournament event,LuteSeries series,List<Return> returns,List<LuteRewardCards.Award> awards){
        var expected=expected(event,series);
        if(!returns.stream().map(r->new SeatRound(r.round(),r.player())).toList().equals(expected))
            throw new IllegalArgumentException("Missing, duplicate or premature elimination return.");
        int previousRound=0;
        for(var award:awards){
            if(award.match().round()<previousRound)throw new IllegalArgumentException("Reward ledger round order differs.");
            previousRound=award.match().round();
        }
        for(var r:returns){
            long count=awards.stream().filter(a->a.match().round()<=r.round()).count();
            if(r.awardsBefore()!=count)throw new IllegalArgumentException("Elimination return must follow its round rewards.");
        }
    }
}
