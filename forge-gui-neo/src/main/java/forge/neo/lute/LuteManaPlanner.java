package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;

/** L.U.T.E.-only mana base refinement. Uses exact joint draw probabilities for
 * ordinary two-color costs and unconditional land sources. Retains the prior
 * allocation for unsupported cost/source models; never changes spell choices,
 * land count or nonbasic ownership. Not a match win-rate estimate. */
final class LuteManaPlanner {
    private LuteManaPlanner() {}
    record Cost(int mana,int a,int b) {}
    record Split(int a,int b,double before,double after,int modeled) {}
    private static final double[][] CHOOSE=new double[101][101];
    static {
        for(int n=0;n<=100;n++){
            CHOOSE[n][0]=CHOOSE[n][n]=1;
            for(int k=1;k<n;k++)CHOOSE[n][k]=CHOOSE[n-1][k-1]+CHOOSE[n-1][k];
        }
    }
    private static double choose(int n,int k){return k<0||k>n?0:CHOOSE[n][k];}
    static double probability(int size,int a,int b,int dual,Cost cost){
        int lands=a+b+dual, nonlands=size-1-lands;
        int sample=Math.min(size-1,Math.max(1,cost.mana())+5);
        if(cost.mana()>lands)return 0;
        double sum=0;
        for(int x=0;x<=Math.min(a,sample);x++)
            for(int y=0;y<=Math.min(b,sample-x);y++)
                for(int z=0;z<=Math.min(dual,sample-x-y);z++){
                    if(x+y+z<cost.mana()||x+z<cost.a()||y+z<cost.b()
                        ||x+y+z<cost.a()+cost.b())continue;
                    sum+=choose(a,x)*choose(b,y)*choose(dual,z)*choose(nonlands,sample-x-y-z);
                }
        return sum/choose(size-1,sample);
    }
    static Split chooseSplit(int size,int a,int b,int dual,List<Cost> costs){
        if(costs.isEmpty())return null;
        var freq=new LinkedHashMap<Cost,Integer>();
        for(var c:costs)freq.merge(c,1,Integer::sum);
        double before=score(size,a,b,dual,freq), best=before;
        int bestA=a,n=a+b;
        // Retain at least one basic of a previously supported color (for
        // activated abilities, extra faces, and conservative model omissions).
        for(int v=0;v<=n;v++){
            if(a>0&&v==0||b>0&&v==n)continue;
            double q=score(size,v,n-v,dual,freq);
            if(q>best+1e-10){best=q;bestA=v;}
        }
        return new Split(bestA,n-bestA,before,best,costs.size());
    }
    private static double score(int size,int a,int b,int dual,Map<Cost,Integer> costs){
        double sum=0,weights=0;
        for(var e:costs.entrySet()){
            int w=e.getValue()*(e.getKey().mana()<=3?2:1);
            sum+=w*probability(size,a,b,dual,e.getKey());weights+=w;
        }
        return sum/weights;
    }
    // Strict recognition: avoid assuming a conditional/tapped land is an
    // immediately available source. Pure duals with precisely one mana ability
    // are safe in the deliberately simple goldfish model.
    static boolean simpleDual(PaperCard p,int a,int b){
        String x=String.valueOf("WUBRG".charAt(a)),y=String.valueOf("WUBRG".charAt(b));
        String t=p.getRules().getOracleText().trim().toUpperCase(Locale.ROOT);
        return t.equals("{T}: ADD {"+x+"} OR {"+y+"}.")||t.equals("{T}: ADD {"+y+"} OR {"+x+"}.");
    }
    static Cost ordinaryCost(PaperCard p,int a,int b){
        var mana=p.getRules().getManaCost();
        // Inspect the engine's mana shards rather than guessing from oracle text.
        // Exact single-color symbols only. Hybrid, Phyrexian, X, true colorless
        // and snow costs remain on the established allocator.
        int ca=0,cb=0;
        for(var shard:mana){
            String token=shard.toString();
            if(token.equals("{"+ "WUBRG".charAt(a)+"}")||token.equals(String.valueOf("WUBRG".charAt(a))))ca++;
            else if(token.equals("{"+ "WUBRG".charAt(b)+"}")||token.equals(String.valueOf("WUBRG".charAt(b))))cb++;
            else return null;
        }
        int mv=mana.getCMC();
        if(mv<0||mv<ca+cb||mana.toString().contains("X"))return null;
        return new Cost(mv,ca,cb);
    }
    static Split refine(int size,List<PaperCard> spells,List<PaperCard> nonbasics,int[] basics,int used){
        if(size!=40||Integer.bitCount(used)!=2)return null;
        int a=Integer.numberOfTrailingZeros(used), b=Integer.numberOfTrailingZeros(used&~(1<<a));
        if(Arrays.stream(basics).sum()!=basics[a]+basics[b])return null;
        if(nonbasics.stream().anyMatch(p->!simpleDual(p,a,b)))return null;
        var costs=new ArrayList<Cost>();
        for(var p:spells){
            var cost=ordinaryCost(p,a,b);
            // Do not move sources away from complex costs that are unmodeled.
            if(cost==null)return null;
            costs.add(cost);
        }
        return chooseSplit(size,basics[a],basics[b],nonbasics.size(),costs);
    }
    static void apply(int size,List<PaperCard> spells,List<PaperCard> nonbasics,int[] basics,int used){
        var split=refine(size,spells,nonbasics,basics,used);
        if(split==null)return;
        int a=Integer.numberOfTrailingZeros(used),b=Integer.numberOfTrailingZeros(used&~(1<<a));
        basics[a]=split.a();basics[b]=split.b();
    }
}
