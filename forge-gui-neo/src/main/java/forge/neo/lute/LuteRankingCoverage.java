package forge.neo.lute;

import forge.neo.NeoText;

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
            var out=new StringBuilder(NeoText.get("lute.installedForgeLimitedRankingsDistinctNonlandCard"));
            out.append(NeoText.get("lute.directRankedInThisExpansionReprintRanking"));
            out.append(NeoText.get("lute.fallbackGenericCardRoleEstimatesUsedBy"));
            out.append(NeoText.get("lute.rankCoverageIsNotAMeasureOf"));
            if(!apiAvailable)out.append(NeoText.get("lute.nnativeRankingApiUnavailableCheckCompatibilityBefore"));
            if(editions.isEmpty())out.append(NeoText.get("lute.nselectExpansionsFirstN"));
            for(var e:editions){
                out.append("\n").append(e.code()).append(" · ");
                if(e.total()==0)out.append(NeoText.get("lute.noEligibleNonlandNamesFound"));
                else out.append(e.ranked()).append("/").append(e.total()).append(NeoText.get("lute.ranked"))
                    .append(e.direct()).append(NeoText.get("lute.direct")).append(e.reprint()).append(NeoText.get("lute.reprint"))
                    .append(e.fallback()).append(NeoText.get("lute.fallback"));
            }
            return out.append(NeoText.get("lute.nNinformationalOnlyNoExpansionIsBlocked")).toString();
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
