package forge.neo.lute;

import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;

/** Reports the native ranking data used by L.U.T.E.'s acquisition descriptors.
 * Never adds ranks, changes Forge's builder, or changes reward/stock eligibility. */
public final class LuteRankingCoverage {
    private LuteRankingCoverage(){}
    enum Source { DIRECT, REPRINT, FALLBACK }
    record Rank(double value, Source source){}
    // Same lookup and averaging semantics as V14's evaluator.
    static Rank rank(PaperCard p){
        double raw=LuteForgeAdapter.rawRank(p);
        if(raw>=0)return new Rank(raw,Source.DIRECT);
        var known=FModel.getMagicDb().getCommonCards().getAllCards(p.getName()).stream()
            .filter(c->c.getRules().getName().equals(p.getRules().getName()))
            .mapToDouble(LuteForgeAdapter::rawRank).filter(x->x>=0).average();
        return known.isPresent()?new Rank(known.getAsDouble(),Source.REPRINT):new Rank(-1,Source.FALLBACK);
    }
    public record Edition(String code,int direct,int reprint,int fallback){
        public int total(){return direct+reprint+fallback;}
        public int ranked(){return direct+reprint;}
    }
    public record Report(List<Edition> editions, boolean apiAvailable){
        public Report { editions=List.copyOf(editions); }
        public String details(){
            var out=new StringBuilder("Installed Forge limited rankings · distinct nonland card names per expansion\n");
            out.append("Direct = ranked in this expansion; reprint = ranking found on another printing.\n");
            out.append("Fallback = generic card-role estimates used by L.U.T.E.; AI acquisition quality may be less reliable.\n");
            out.append("Rank coverage is not a measure of synergy, deck quality, or in-game AI competence.\n");
            if(!apiAvailable)out.append("\nNative ranking API unavailable. Check compatibility before using this build.\n");
            if(editions.isEmpty())out.append("\nSelect expansions first.\n");
            for(var e:editions){
                out.append("\n").append(e.code()).append(" · ");
                if(e.total()==0)out.append("No eligible nonland names found");
                else out.append(e.ranked()).append("/").append(e.total()).append(" ranked · ")
                    .append(e.direct()).append(" direct · ").append(e.reprint()).append(" reprint · ")
                    .append(e.fallback()).append(" fallback");
            }
            return out.append("\n\nInformational only. No expansion is blocked. Coverage reflects installed ranking data and is rechecked on demand.").toString();
        }
    }
    public static Report inspect(Collection<String> codes){
        var unique=new LinkedHashSet<>(codes);
        if(unique.isEmpty())return new Report(List.of(),LuteForgeAdapter.rawAvailable());
        var bySet=new LinkedHashMap<String,Map<String,Source>>();
        for(String code:unique)bySet.put(code,new HashMap<>());
        for(var card:LuteForgeCatalog.cards(new ArrayList<>(unique))){
            if(card.land()||card.basicLand())continue;
            var names=bySet.get(card.set());
            if(names==null)continue;
            // One name per set, across alternate art/printings, matching the
            // catalogue's name normalization. A DIRECT rank outranks REPRINT.
            if(names.get(card.name())==Source.DIRECT)continue;
            Source source=rank(card.value()).source();
            names.merge(card.name(),source,(a,b)->a.ordinal()<=b.ordinal()?a:b);
        }
        var result=new ArrayList<Edition>();
        bySet.forEach((code,names)->{
            int d=0,r=0,f=0;
            for(var s:names.values())switch(s){case DIRECT -> d++;case REPRINT -> r++;case FALLBACK -> f++;}
            result.add(new Edition(code,d,r,f));
        });
        return new Report(result,LuteForgeAdapter.rawAvailable());
    }
}
