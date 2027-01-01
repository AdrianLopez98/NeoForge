package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;

/** Immutable feeder graph for new single/double elimination tournaments.
 * A reset is only scheduled if the upper finalist loses the first final. */
public final class LuteBracket {
    public enum Lane { UPPER, LOWER, FINAL }
    public record Feed(Integer seat, String source, boolean loser) {
        static Feed seat(int seat) { return new Feed(seat,null,false); }
        static Feed win(Slot s) { return new Feed(null,s.id(),false); }
        static Feed lose(Slot s) { return new Feed(null,s.id(),true); }
        public String description() { return seat != null ? NeoText.get("lute.seededPlayer") : (loser?NeoText.get("lute.loserOf"):NeoText.get("lute.winnerOf"))+source; }
    }
    public record Slot(String id, Lane lane, int stage, int index, int wave, int table, Feed first, Feed second) {}
    private final List<Slot> slots = new ArrayList<>();
    private final Map<String,Slot> byId = new LinkedHashMap<>();
    private final Map<Integer,Integer> tables = new HashMap<>();
    private Slot add(Lane lane,int stage,int index,int wave,Feed a,Feed b) {
        String prefix = lane==Lane.UPPER?"U":lane==Lane.LOWER?"L":"F";
        var slot = new Slot(prefix+stage+"-"+(index+1),lane,stage,index,wave,tables.merge(wave,1,Integer::sum),a,b);
        slots.add(slot); byId.put(slot.id(),slot); return slot;
    }
    public static LuteBracket create(List<Integer> seats,boolean doubled) {
        var p=new LuteBracket();
        var upper=new ArrayList<Slot>();
        for(int i=0;i<seats.size()/2;i++) upper.add(p.add(Lane.UPPER,1,i,1,Feed.seat(seats.get(2*i)),Feed.seat(seats.get(2*i+1))));
        if(!doubled) {
            for(int stage=2;upper.size()>1;stage++) {
                var next=new ArrayList<Slot>();
                for(int i=0;i<upper.size()/2;i++) next.add(p.add(Lane.UPPER,stage,i,stage,Feed.win(upper.get(2*i)),Feed.win(upper.get(2*i+1))));
                upper=next;
            }
            return p;
        }
        List<Slot> lower=new ArrayList<>();
        for(int i=0;i<upper.size()/2;i++) lower.add(p.add(Lane.LOWER,1,i,2,Feed.lose(upper.get(2*i)),Feed.lose(upper.get(2*i+1))));
        int wave=2, uStage=2, lStage=2;
        while(upper.size()>1) {
            var next=new ArrayList<Slot>();
            for(int i=0;i<upper.size()/2;i++) next.add(p.add(Lane.UPPER,uStage,i,wave,Feed.win(upper.get(2*i)),Feed.win(upper.get(2*i+1))));
            upper=next;
            wave++;
            // Cross adjacent upper-drop slots when possible to reduce immediate rematches.
            var drop=new ArrayList<Slot>();
            for(int i=0;i<upper.size();i++) {
                int crossed=upper.size()>1?i^1:i;
                drop.add(p.add(Lane.LOWER,lStage,i,wave,Feed.win(lower.get(i)),Feed.lose(upper.get(crossed))));
            }
            lower=drop;
            if(upper.size()>1) {
                wave++; lStage++;
                var reduced=new ArrayList<Slot>();
                for(int i=0;i<lower.size()/2;i++) reduced.add(p.add(Lane.LOWER,lStage,i,wave,Feed.win(lower.get(2*i)),Feed.win(lower.get(2*i+1))));
                lower=reduced;
                lStage++; uStage++;
            }
        }
        var grand=p.add(Lane.FINAL,1,0,++wave,Feed.win(upper.get(0)),Feed.win(lower.get(0)));
        p.add(Lane.FINAL,2,0,++wave,Feed.win(grand),Feed.lose(grand));
        return p;
    }
    public List<Slot> slots() { return List.copyOf(slots); }
    public Slot slot(String id) { return byId.get(id); }
    public LuteTournament.Result result(Slot slot,List<LuteTournament.Result> history) {
        return history.stream().filter(r -> r.match().round()==slot.wave()&&r.match().table()==slot.table()).findFirst().orElse(null);
    }
    public Integer resolve(Feed feed,List<LuteTournament.Result> history) {
        if(feed.seat()!=null) return feed.seat();
        var r=result(byId.get(feed.source()),history);
        if(r==null) return null;
        boolean first=r.outcome()==LuteMatchSeries.Outcome.FIRST;
        if(feed.loser()) first=!first;
        return first?r.match().first():r.match().second();
    }
    List<LuteTournament.Match> matches(int wave,List<LuteTournament.Result> history) {
        var matches=new ArrayList<LuteTournament.Match>();
        for(var s:slots) if(s.wave()==wave) {
            Integer a=resolve(s.first(),history), b=resolve(s.second(),history);
            if(a==null||b==null||a.equals(b)) throw new IllegalStateException(NeoText.get("lute.unresolvedBracketFeeder")+s.id());
            matches.add(new LuteTournament.Match(wave,s.table(),a,b));
        }
        matches.sort(Comparator.comparingInt(LuteTournament.Match::table));
        return matches;
    }
}
