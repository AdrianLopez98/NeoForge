package forge.neo.lute;

import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.limited.LimitedDeckBuilder;
import forge.item.PaperCard;
import forge.neo.draft.LimitedAutoBuild;
import org.apache.commons.lang3.tuple.Pair;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** L.U.T.E.'s limited-building/ranking compatibility boundary.
 * The original engine is not modified. A failed public API is not a poor
 * card score. The caller still validates deck size, colors and ownership. */
final class LuteForgeAdapter {
    private LuteForgeAdapter(){}
    private static final AtomicBoolean RAW_WARN=new AtomicBoolean(),SEED_WARN=new AtomicBoolean(),
            PROBE_WARN=new AtomicBoolean(),RANK_WARN=new AtomicBoolean();
    private static volatile boolean rawLinked=true,seedLinked=true,probeLinked=true,rankLinked=true;
    private static void warn(AtomicBoolean once,String operation,Throwable ex){
        if(once.compareAndSet(false,true))System.err.println("LUTE Forge adapter: "+operation+" unavailable; using L.U.T.E. fallback ("+ex.getClass().getSimpleName()+").");
    }
    static double rawRank(PaperCard p){
        if(!rawLinked)return -1;
        try {
            double x=CardRanker.getRawScore(p);
            return Double.isFinite(x)&&x>=0&&x<=100?x:-1;
        }catch(LinkageError ex){rawLinked=false;warn(RAW_WARN,"raw limited rank",ex);return -1;}
        catch(RuntimeException ex){warn(RAW_WARN,"raw limited rank",ex);return -1;}
    }
    static boolean rawAvailable(){return rawLinked;}
    static CardPool seed(List<PaperCard> owned,String set){
        if(!seedLinked)return null;
        try{return LimitedAutoBuild.build(new ArrayList<>(owned),set);}
        catch(LinkageError ex){seedLinked=false;warn(SEED_WARN,"limited auto-builder",ex);return null;}
        catch(RuntimeException ex){warn(SEED_WARN,"limited auto-builder",ex);return null;}
    }
    static boolean probeAvailable(){return probeLinked;}
    static CardPool fixedPalette(List<PaperCard> owned,String set,int palette){
        if(!probeLinked)return null;
        try {
            var builder=new LimitedDeckBuilder(new ArrayList<>(owned));
            builder.setColors(ColorSet.fromMask((byte)palette));
            var deck=builder.buildDeck(set);
            return deck==null?null:deck.getMain();
        }catch(LinkageError ex){probeLinked=false;warn(PROBE_WARN,"fixed-palette limited builder",ex);return null;}
        catch(RuntimeException ex){warn(PROBE_WARN,"fixed-palette limited builder",ex);return null;}
    }
    static List<Pair<Double,PaperCard>> rankedSpells(List<PaperCard> spells){
        if(rankLinked)try{
            var ranks=CardRanker.getScores(new ArrayList<>(spells));
            if(ranks!=null&&ranks.size()==spells.size()&&ranks.stream().allMatch(p->p!=null&&p.getLeft()!=null&&Double.isFinite(p.getLeft())&&p.getRight()!=null))
                return new ArrayList<>(ranks);
        }catch(LinkageError ex){rankLinked=false;warn(RANK_WARN,"contextual limited ranking",ex);}
        catch(RuntimeException ex){warn(RANK_WARN,"contextual limited ranking",ex);}
        return fallbackRanks(spells);
    }
    static List<Pair<Double,PaperCard>> fallbackRanks(List<PaperCard> spells){
        var ranks=new ArrayList<Pair<Double,PaperCard>>();
        for(var p:spells)ranks.add(Pair.of(LuteAiEvaluator.profile(p).value(),p));
        return ranks;
    }
}
