package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;

/** Persistent series metadata. Per-tournament results stay in the original event;
 * the carried lifetime record contains only completed earlier tournaments. */
public record LuteSeries(UUID id, Mode mode, int number, String predecessor, List<Stats> prior, int qualifyingPlaces, int trackedTournaments) {
    public LuteSeries(UUID id,Mode mode,int number,String predecessor,List<Stats> prior,int qualifyingPlaces){this(id,mode,number,predecessor,prior,qualifyingPlaces,0);}
    public enum Mode {
        STANDALONE("lute.singleTournament"), CAREER("lute.career"), IRONMAN("lute.ironman");
        private final String label;
        Mode(String label){this.label=label;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
        public boolean ongoing(){return this!=STANDALONE;}
    }
    public record Stats(long wins,long losses,long draws,long championships,
                        long winsVsYou,long lossesVsYou,long drawsVsYou,long silver,long bronze,long recoveries) {
        public Stats(long w,long l,long d,long g,long wv,long lv,long dv){this(w,l,d,g,wv,lv,dv,0,0,0);}
        public Stats {
            if(silver<0||bronze<0||recoveries<0||wins<0||losses<0||draws<0||championships<0||winsVsYou<0||lossesVsYou<0||drawsVsYou<0
                    ||winsVsYou>wins||lossesVsYou>losses||drawsVsYou>draws)
                throw new IllegalArgumentException(NeoText.get("lute.invalidLifetimeStatistics"));
        }
        public static Stats empty(){return new Stats(0,0,0,0,0,0,0);}
        public String record(){return wins+"–"+losses+"–"+draws;}
        /** Head-to-head from the human player's point of view. */
        public String versusYou(){return lossesVsYou+"–"+winsVsYou+"–"+drawsVsYou;}
        Stats plus(Stats b){return new Stats(Math.addExact(wins,b.wins),Math.addExact(losses,b.losses),
                Math.addExact(draws,b.draws),Math.addExact(championships,b.championships),
                Math.addExact(winsVsYou,b.winsVsYou),Math.addExact(lossesVsYou,b.lossesVsYou),Math.addExact(drawsVsYou,b.drawsVsYou),Math.addExact(silver,b.silver),Math.addExact(bronze,b.bronze),Math.addExact(recoveries,b.recoveries));}
    }
    public LuteSeries {
        Objects.requireNonNull(id);Objects.requireNonNull(mode);prior=List.copyOf(prior);
        if(trackedTournaments<0||trackedTournaments>=number||(mode==Mode.IRONMAN?(qualifyingPlaces<1||qualifyingPlaces>=prior.size()):qualifyingPlaces!=0)||!mode.ongoing()||number<1||number>100000||prior.size()<2||prior.size()>32
                ||(number==1)!=(predecessor==null))
            throw new IllegalArgumentException(NeoText.get("lute.invalidTournamentSeries"));
        if(predecessor!=null&&!UUID.fromString(predecessor).toString().equals(predecessor))
            throw new IllegalArgumentException(NeoText.get("lute.invalidPredecessorIdentity"));
        long wins=0,losses=0,draws=0,champions=0;
        for(Stats s:prior){
            long limit=(long)(number-1)*1024;
            if(s.wins()>limit||s.losses()>limit||s.draws()>limit||s.championships()+s.silver()+s.bronze()>number-1)
                throw new IllegalArgumentException(NeoText.get("lute.lifetimeRecordExceedsCompletedTournaments"));
            wins+=s.wins();losses+=s.losses();draws+=s.draws();champions+=s.championships();
        }
        var human=prior.get(0);
        if(wins!=losses||draws%2!=0||champions>number-1
                ||human.winsVsYou()!=0||human.lossesVsYou()!=0||human.drawsVsYou()!=0
                ||prior.stream().mapToLong(Stats::winsVsYou).sum()!=human.losses()
                ||prior.stream().mapToLong(Stats::lossesVsYou).sum()!=human.wins()
                ||prior.stream().mapToLong(Stats::drawsVsYou).sum()!=human.draws()
                ||mode==Mode.IRONMAN&&qualifyingPlaces==1&&human.championships()!=number-1)
            throw new IllegalArgumentException(NeoText.get("lute.inconsistentLifetimeStatistics"));
    }
    public static LuteSeries start(Mode mode,int players){
        return start(mode,players,mode==Mode.IRONMAN?Math.min(3,players-1):0);
    }
    public static LuteSeries start(Mode mode,int players,int qualifyingPlaces){
        if(!mode.ongoing())return null;
        return new LuteSeries(UUID.randomUUID(),mode,1,null,Collections.nCopies(players,Stats.empty()),qualifyingPlaces);
    }
    public boolean canContinue(LuteTournament t){
        return t!=null&&t.finished()&&(mode==Mode.CAREER||!t.champions().isEmpty()&&t.finalPlace(0)<=qualifyingPlaces);
    }
    /** Rivals still have another tournament in a surviving series. In Ironman
     * the final placement determines whether the run ends; settled rounds are never reversed. */
    public boolean futureCollection(LuteTournament t){
        if(t.battleRoyal())return false;
        return mode==Mode.CAREER|| (t.finished()?canContinue(t):
                qualifyingPlaces>1||t.settings().format()!=LuteTournament.Format.ELIMINATION||t.hasPotentialFutureMatch(0));
    }
    public List<Stats> through(LuteTournament t){
        if(t==null||t.settings().players()!=prior.size())throw new IllegalArgumentException(NeoText.get("lute.seriesRosterMismatch"));
        var result=new ArrayList<Stats>(prior);
        for(var standing:t.standings()){
            int i=standing.id();
            long w=0,l=0,d=0;
            if(i!=0)for(var r:t.history()){
                var m=r.match();
                if(!(m.first()==0&&m.second()==i||m.first()==i&&m.second()==0))continue;
                if(r.outcome()==LuteMatchSeries.Outcome.DRAW)d++;
                else if(m.first()==i&&r.outcome()==LuteMatchSeries.Outcome.FIRST
                        ||m.second()==i&&r.outcome()==LuteMatchSeries.Outcome.SECOND)w++;
                else l++;
            }
            result.set(i,prior.get(i).plus(new Stats(standing.wins(),standing.losses(),standing.draws(),
                    t.finished()&&t.champions().contains(i)?1:0,w,l,d,t.finished()&&!t.champions().isEmpty()&&t.finalPlace(i)==2?1:0,t.finished()&&!t.champions().isEmpty()&&t.finalPlace(i)==3?1:0,0)));
        }
        return List.copyOf(result);
    }
    LuteSeries next(String parent,LuteTournament t){return next(parent,t,List.of());}
    LuteSeries next(String parent,LuteTournament t,List<LuteRewardCards.Award> awards){
        if(!canContinue(t))throw new IllegalStateException(NeoText.get("lute.thisTournamentCannotContinue"));
        var records=new ArrayList<>(through(t));
        for(int i=0;i<records.size();i++){final int seat=i;long count=awards.stream().filter(a->a.player()==seat&&a.kind()==LuteRewardCards.Kind.REINFORCEMENT).count();records.set(i,records.get(i).plus(new Stats(0,0,0,0,0,0,0,0,0,count)));}
        return new LuteSeries(id,mode,number+1,parent,records,qualifyingPlaces,trackedTournaments+1);
    }
}
