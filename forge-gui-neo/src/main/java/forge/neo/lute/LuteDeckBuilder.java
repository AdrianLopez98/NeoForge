package forge.neo.lute;

import forge.card.MagicColor;
import forge.deck.CardPool;
import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;

/** Standard sealed builder for 40, rank-based scalable builder for larger events. */
public final class LuteDeckBuilder {
    private LuteDeckBuilder() {}
    public static int nonlandTarget(int size) { return Math.round(size * 0.58f); }

    public static CardPool build(List<PaperCard> owned,String set,int size) {
        if(size==40) {
            var own=own(owned,set,size,LuteColorPlan.ALL);
            if(own!=null)return own;
            var base=LuteForgeAdapter.seed(owned,set);
            int mask=base==null?0:activeMask(base,0);
            if(mask!=0&&countPlayable(owned,mask)>=nonlandTarget(size)){
                var improved=optimize(owned,set,size,mask,base);
                if(improved!=null)return improved;
            }
            // The unrestricted Forge seed can be under the L.U.T.E. spell
            // target, for example if its preferred palette is too shallow.
            // Search the smallest viable palette instead of blindly widening
            // to five colors. Keep the existing legal fallback for genuinely
            // scarce collections.
            int viable=viableMask(owned,nonlandTarget(size),LuteColorPlan.ALL,mask);
            if(viable!=0){
                var improved=optimize(owned,set,size,viable,base);
                if(improved!=null)return improved;
            }
            return base==null?ranked(owned,set,size,LuteColorPlan.ALL):base;
        }
        return ranked(owned,set,size,LuteColorPlan.ALL);
    }
    static CardPool buildColored(List<PaperCard> owned,String set,int size,int mask){
        var eligible=owned.stream().filter(p->LuteColorPlan.fits(LuteColorPlan.colors(p),mask)).toList();
        if(size==40){
            var own=own(eligible,set,size,mask);
            if(own!=null)return own;
            var built=LuteForgeAdapter.seed(eligible,set);
            if(built!=null&&built.countAll()==size&&built.toFlatList().stream().allMatch(p->LuteColorPlan.fits(LuteColorPlan.colors(p),mask))
                    &&built.toFlatList().stream().filter(p->!p.getRules().getType().isLand()).count()>=nonlandTarget(size)){
                final int active=activeMask(built,mask);
                int narrowed=Integer.bitCount(mask)>2&&eligible.stream().filter(p->LuteColorPlan.playableSpell(p,active)).count()>=nonlandTarget(size)?active:mask;
                var improved=optimize(eligible,set,size,narrowed,built);
                return improved==null?built:improved;
            }
            var seed=ranked(eligible,set,size,mask);
            var improved=optimize(eligible,set,size,seed==null?mask:activeMask(seed,mask),seed);
            if(improved!=null)return improved;
        }
        return ranked(eligible,set,size,mask);
    }
    /**
     * El mejor mazo de 40 con la mejor pareja de colores de las permitidas, o null si ninguna pareja da para uno.
     *
     * <p>Antes se partia del mazo que monta Forge y se afinaba. Su constructor repasa <b>todas</b> las
     * cartas del juego en cada mazo, para una lista que en limitado no se usa: era el 70% de cerrar una
     * ronda, que con 32 jugadores rehace 32 mazos. En el PC, dos segundos; en un movil, medio minuto.
     */
    static CardPool own(List<PaperCard> owned,String set,int size,int allowed){
        int target=nonlandTarget(size), palette=0;double best=-Double.MAX_VALUE;
        for(int pair:Integer.bitCount(allowed)<=2?List.of(allowed):LuteColorPlan.PAIRS){
            if(!LuteColorPlan.fits(pair,allowed))continue;
            var fit=owned.stream().filter(p->LuteColorPlan.playableSpell(p,pair))
                .sorted(Comparator.comparingDouble((PaperCard p)->LuteAiEvaluator.profile(p).value()).reversed())
                .limit(target).toList();
            if(fit.size()!=target)continue;
            double score=LuteAiEvaluator.score(fit);
            if(score>best){best=score;palette=pair;}
        }
        return palette==0?null:optimize(owned,set,size,palette,null);
    }
    private static long countPlayable(List<PaperCard> owned,int mask){
        return owned.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count();
    }
    static int viableMask(List<PaperCard> owned,int target,int allowed,int preferred){
        int bestMask=0, fewest=6;double best=-Double.MAX_VALUE;
        for(int m=1;m<=LuteColorPlan.ALL;m++){
            if(!LuteColorPlan.fits(m,allowed)||Integer.bitCount(m)>fewest)continue;
            final int palette=m;
            var fit=owned.stream().filter(p->LuteColorPlan.playableSpell(p,palette))
                .sorted(Comparator.comparingDouble((PaperCard p)->LuteAiEvaluator.profile(p).value()).reversed())
                .limit(target).toList();
            if(fit.size()!=target)continue;
            int n=Integer.bitCount(m);
            double score=LuteAiEvaluator.score(fit)+Integer.bitCount(m&preferred)*.01;
            if(n<fewest||score>best){
                bestMask=m;fewest=n;best=score;
            }
        }
        return bestMask;
    }
    private static int activeMask(CardPool base,int fallback){
        int mask=0;for(var p:base.toFlatList())if(LuteCollectionLimit.spell(p))mask|=LuteColorPlan.colors(p);
        return mask==0?fallback:mask;
    }
    /** Bounded local search over real owned copies; preserve original Forge builder
     * as the seed and fallback. Target 23 spells / 17 lands for 40 cards. */
    private static CardPool optimize(List<PaperCard> owned,String set,int size,int mask,CardPool base){
        int target=nonlandTarget(size), landCount=size-target;
        var candidates=new ArrayList<>(owned.stream().filter(p->LuteColorPlan.playableSpell(p,mask)).toList());
        if(candidates.size()<target)return null;
        candidates.sort(Comparator.comparingDouble((PaperCard p)->LuteAiEvaluator.profile(p).value()).reversed()
                .thenComparing(PaperCard::getName).thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber));
        var chosen=new ArrayList<PaperCard>();
        if(base!=null)for(var p:base.toFlatList())if(LuteColorPlan.playableSpell(p,mask)&&candidates.remove(p))chosen.add(p);
        while(chosen.size()>target){
            int worst=0;double best=-Double.MAX_VALUE;
            for(int i=0;i<chosen.size();i++){
                var test=new ArrayList<>(chosen);test.remove(i);
                double v=LuteAiEvaluator.score(test);if(v>best){best=v;worst=i;}
            }
            candidates.add(chosen.remove(worst));
        }
        while(chosen.size()<target)chosen.add(candidates.remove(0));
        double score=LuteAiEvaluator.score(chosen);
        // At most 12 accepted swaps; compare all individual spare copies.
        for(int pass=0;pass<12;pass++){
            int out=-1,in=-1;double best=score+0.01;
            for(int i=0;i<chosen.size();i++){
                PaperCard before=chosen.get(i);
                for(int j=0;j<candidates.size();j++){
                    var after=candidates.get(j);if(before.equals(after))continue;
                    chosen.set(i,after);
                    double v=LuteAiEvaluator.score(chosen);
                    if(v>best){best=v;out=i;in=j;}
                }
                chosen.set(i,before);
            }
            if(out<0)break;
            candidates.set(in,chosen.set(out,candidates.get(in)));score=best;
        }
        var out=new CardPool();out.add(chosen);
        // Weight actual colored mana pips and early costs, not only card colors.
        double[] demand=new double[5];int used=0;
        for(var p:chosen){
            int pips=0;
            for(var shard:p.getRules().getManaCost()){
                int c=shard.getColorMask()&31&mask;
                if(c==0)continue;
                pips|=c;double w=LuteAiEvaluator.profile(p).mv()<=3?1.6:1.0;
                for(int i=0;i<5;i++)if((c&(1<<i))!=0)demand[i]+=w/Integer.bitCount(c);
            }
            used|=pips;
            // Keep a source for activated/other-face colors not in the primary cost.
            int extra=LuteColorPlan.colors(p)&mask&~pips;
            for(int i=0;i<5;i++)if((extra&(1<<i))!=0){demand[i]+=.35;used|=1<<i;}
        }
        if(used==0){int fallback=Integer.numberOfTrailingZeros(mask==0?31:mask);used=1<<fallback;demand[fallback]=1;}
        int[] sources=new int[5], basics=new int[5];int left=landCount;
        var nonbasics=new ArrayList<PaperCard>();
        for(var p:owned){
            if(left<=landCount-3||!p.getRules().getType().isLand()||p.getRules().getType().isBasicLand())continue;
            int identity=LuteColorPlan.colors(p);if(!LuteColorPlan.fits(identity,mask))continue;
            String t=p.getRules().getOracleText().toLowerCase(Locale.ROOT);
            int produces=0;
            for(int i=0;i<5;i++)if((used&(1<<i))!=0&&t.contains("{"+Character.toLowerCase("WUBRG".charAt(i))+"}"))produces|=1<<i;
            // Prefer reliable two-color lands; skip utility/fetch/conditional-only
            // lands rather than inventing a source for them.
            if(Integer.bitCount(produces)<2||!t.contains("{t}: add")||t.contains("sacrifice"))continue;
            out.add(p);nonbasics.add(p);left--;for(int i=0;i<5;i++)if((produces&(1<<i))!=0)sources[i]++;
        }
        // Allocate sufficient early colored sources before proportional remainder.
        for(int i=0;i<5;i++)if(demand[i]>0&&left>0&&sources[i]==0){basics[i]++;sources[i]++;left--;}
        while(left-->0){
            int best=0;
            for(int i=1;i<5;i++)if(demand[i]/(sources[i]+1)>demand[best]/(sources[best]+1))best=i;
            basics[best]++;sources[best]++;
        }
        LuteManaPlanner.apply(size,chosen,nonbasics,basics,used);
        var db=FModel.getMagicDb().getCommonCards();var names=MagicColor.Constant.BASIC_LANDS;
        for(int i=0;i<5;i++)if(basics[i]>0){
            PaperCard land=set==null?null:db.getCard(names.get(i),set);
            if(land==null)land=db.getCard(names.get(i));if(land==null)return null;
            out.add(land,basics[i]);
        }
        return out.countAll()==size?out:null;
    }
    private static CardPool ranked(List<PaperCard> owned,String set,int size,int allowedMask){
        if(size<40 || size>100) throw new IllegalArgumentException("Unsupported deck target");
        int spells=nonlandTarget(size), lands=size-spells;
        var spellsOnly=owned.stream().filter(p->!p.getRules().getType().isLand()).toList();
        if(spellsOnly.size()<spells) return null;
        var ranked=LuteForgeAdapter.rankedSpells(spellsOnly);
        ranked.sort(Comparator.comparingDouble((org.apache.commons.lang3.tuple.Pair<Double,PaperCard> p)->p.getLeft()).reversed());
        List<PaperCard> chosen=null; int chosenMask=0;
        double best=Double.NEGATIVE_INFINITY;
        // Favor ranked cards and compact mana bases; widen colors only when necessary.
        for(int mask=0;mask<=MagicColor.ALL_COLORS;mask++) {
            if((mask&~allowedMask)!=0)continue;
            var candidate=new ArrayList<PaperCard>();
            double score=0;
            for(var pair:ranked) {
                var p=pair.getRight();
                if(((allowedMask==LuteColorPlan.ALL?p.getRules().getDeckbuildingColors().getColor():LuteColorPlan.colors(p)) & ~mask)!=0) continue;
                candidate.add(p); score+=pair.getLeft();
                if(candidate.size()==spells) break;
            }
            if(candidate.size()!=spells) continue;
            // Scores are intentionally penalized for every extra color.
            score-=spells*4.0*Math.max(0,Integer.bitCount(mask)-2);
            if(score>best) {best=score;chosen=candidate;chosenMask=mask;}
        }
        if(chosen==null) return null;
        var out=new CardPool(); out.add(chosen);
        var names=MagicColor.Constant.BASIC_LANDS;
        int[] weights=new int[5], counts=new int[5];
        for(var p:chosen) {
            int colors=allowedMask==LuteColorPlan.ALL?p.getRules().getDeckbuildingColors().getColor():LuteColorPlan.colors(p);
            for(int c=0;c<5;c++) if((colors & (1<<c))!=0) weights[c]++;
        }
        // Include on-color nonbasic lands, conservatively, from the actual pool.
        int nonbasic=0;
        for(var p:owned) {
            if(nonbasic>=lands/6 || !p.getRules().getType().isLand() || p.getRules().getType().isBasicLand()) continue;
            int colors=p.getRules().getColorIdentity().getColor();
            if(colors==0 || (colors & ~chosenMask)!=0) continue;
            out.add(p); nonbasic++;
        }
        int basics=lands-nonbasic;
        if(Arrays.stream(weights).sum()==0) weights[Integer.numberOfTrailingZeros(allowedMask)]=1;
        // Proportional distribution, with a land for each used color when possible.
        for(int c=0;c<5;c++) if(weights[c]>0 && basics>0) {counts[c]++;basics--;}
        while(basics-->0) {
            int c=0;
            for(int i=1;i<5;i++) if((double)weights[i]/(counts[i]+1)>(double)weights[c]/(counts[c]+1)) c=i;
            counts[c]++;
        }
        var db=FModel.getMagicDb().getCommonCards();
        for(int c=0;c<5;c++) if(counts[c]>0) {
            PaperCard basic=set==null?null:db.getCard(names.get(c),set);
            if(basic==null) basic=db.getCard(names.get(c));
            if(basic==null) return null;
            out.add(basic,counts[c]);
        }
        return out.countAll()==size?out:null;
    }
}
