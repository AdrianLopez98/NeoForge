package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import static forge.neo.lute.LutePools.*;

/** A grouped-capacity flow allocator: a card group may serve several color
 * combinations, but its stock can only be spent once. Personal singleton is
 * enforced on name allocation, not just on total copy count. */
public final class LuteColorAllocation {
    private LuteColorAllocation(){}
    private record Group<T>(int mask,boolean land,List<Card<T>> names){}
    static final class Edge {
        final int to,reverse;
        int capacity,left;
        Edge(int to,int reverse,int capacity){this.to=to;this.reverse=reverse;this.capacity=capacity;left=capacity;}
        int flow(){return capacity-left;}
        void expand(int limit){left+=limit-capacity;capacity=limit;}
    }
    static final class Flow {
        final List<List<Edge>> graph;
        Flow(int n){graph=new ArrayList<>(n);for(int i=0;i<n;i++)graph.add(new ArrayList<>());}
        Edge add(int a,int b,int capacity){
            Edge f=new Edge(b,graph.get(b).size(),capacity),r=new Edge(a,graph.get(a).size(),0);
            graph.get(a).add(f);graph.get(b).add(r);return f;
        }
        int max(int source,int sink){
            int total=0,n=graph.size();
            for(;;){
                int[] level=new int[n];Arrays.fill(level,-1);level[source]=0;
                var q=new ArrayDeque<Integer>();q.add(source);
                while(!q.isEmpty()){int v=q.remove();for(var e:graph.get(v))if(e.left>0&&level[e.to]<0){level[e.to]=level[v]+1;q.add(e.to);}}
                if(level[sink]<0)return total;
                int[] cursor=new int[n];int pushed;
                while((pushed=push(source,sink,Integer.MAX_VALUE,level,cursor))>0)total+=pushed;
            }
        }
        private int push(int v,int sink,int cap,int[] level,int[] cursor){
            if(v==sink)return cap;
            var edges=graph.get(v);
            for(;cursor[v]<edges.size();cursor[v]++){
                var e=edges.get(cursor[v]);if(e.left==0||level[e.to]!=level[v]+1)continue;
                int n=push(e.to,sink,Math.min(cap,e.left),level,cursor);
                if(n>0){e.left-=n;graph.get(e.to).get(e.reverse).left+=n;return n;}
            }
            return 0;
        }
    }
    /** Guaranteed minimum number of spells by rarity. Apportion the total
     * floor proportionally; no rarity can exceed its configured quantity. */
    static Map<Rarity,Integer> spellFloors(Settings settings){
        int target=LuteDeckBuilder.nonlandTarget(settings.deckSize());
        int total=settings.rules().values().stream().mapToInt(Rule::quantity).sum();
        if(total<target)throw new IllegalArgumentException(NeoText.get("lute.colorPoolsNeedAtLeast")+target+NeoText.get("lute.nonlandCardsForA")+settings.deckSize()+NeoText.get("lute.cardDeck"));
        var floors=new EnumMap<Rarity,Integer>(Rarity.class);
        for(var r:Rarity.values())floors.put(r,target*settings.rules().get(r).quantity()/total);
        int leftover=target-floors.values().stream().mapToInt(Integer::intValue).sum();
        var order=new ArrayList<>(List.of(Rarity.values()));
        order.sort(Comparator.comparingInt((Rarity r)->target*settings.rules().get(r).quantity()%total).reversed());
        for(int i=0;i<leftover;i++)floors.merge(order.get(i),1,Integer::sum);
        return floors;
    }
    private static <T> List<Group<T>> groups(List<Card<T>> stock,Rarity rarity){
        var index=new TreeMap<Integer,List<Card<T>>>();
        for(var c:stock)if(c.rarity()==rarity&&!c.basicLand())index.computeIfAbsent(c.colors()*2+(c.land()?1:0),k->new ArrayList<>()).add(c);
        var out=new ArrayList<Group<T>>();
        index.forEach((k,v)->{v.sort(Comparator.comparing(Card::name));out.add(new Group<>(k/2,k%2==1,v));});
        return out;
    }
    private static <T> List<List<Card<T>>> allocate(Settings settings,List<Integer> masks,List<Card<T>> stock,int global,
            Random random,Map<Rarity,Integer> budget){
        var floors=spellFloors(settings);
        int seats=masks.size();
        var result=new ArrayList<List<Card<T>>>();
        for(int i=0;i<seats;i++)result.add(new ArrayList<>());
        for(var rarity:Rarity.values()){
            var rule=settings.rules().get(rarity);int qty=rule.quantity(),need=qty*seats,hold=budget.getOrDefault(rarity,0);
            var groups=groups(stock,rarity);int names=groups.stream().mapToInt(g->g.names().size()).sum();
            if(need==0){if((rule.singleton()?names:names*global)<hold)throw new IllegalArgumentException(rarity+NeoText.get("lute.protectedReserveTooSmall"));continue;}
            if((long)names*global<need+(rule.singleton()?(long)hold*global:hold))
                throw new IllegalArgumentException(rarity+NeoText.get("lute.stockCannotCoverOpeningPoolsAndProtected"));
            int landLimit=qty-floors.get(rarity);
            // Fail early with the actual palette and rarity, before resolving
            // overlapping participant demand in the joint graph.
            for(int mask:new LinkedHashSet<>(masks)){
                int spells=0,lands=0;
                for(var g:groups)if(LuteColorPlan.fits(g.mask(),mask)){
                    int n=g.names().size()*(rule.singleton()?1:global);
                    if(g.land())lands+=n;else spells+=n;
                }
                if(spells<floors.get(rarity)||spells+Math.min(lands,landLimit)<qty)
                    throw new IllegalArgumentException(LuteColorPlan.shortName(mask)+" "+rarity+NeoText.get("lute.needs")+qty+NeoText.get("lute.cards3")+floors.get(rarity)+NeoText.get("lute.nonlands")+spells+NeoText.get("lute.eligibleNonlandCopiesAnd")+lands+NeoText.get("lute.landCopies"));
            }
            boolean allocated=false;int maxFlow=0;int bestFresh=-1;
            // Shuffled group orders give different legal allocations and prevent
            // a greedy color order from deciding which players get scarce names.
            // Singleton with a whole-name holdback is checked after compressing
            // each group's allocation to the fewest distinct names.
            for(int attempt=0;attempt<12&&!allocated;attempt++){
                Collections.shuffle(groups,random);
                var order=new ArrayList<Integer>();for(int i=0;i<seats;i++)order.add(i);Collections.shuffle(order,random);
                int ng=groups.size(),landBase=1+ng,seatBase=landBase+seats,sink=seatBase+seats;
                var f=new Flow(sink+1);
                for(int seat:order){f.add(landBase+seat,seatBase+seat,landLimit);f.add(seatBase+seat,sink,qty);}
                var edges=new Edge[ng][seats];
                int[] eligibleNames=new int[seats];
                for(var group:groups)for(int seat:order)if(LuteColorPlan.fits(group.mask(),masks.get(seat)))eligibleNames[seat]+=group.names().size();
                for(int g=0;g<ng;g++){
                    var group=groups.get(g);int n=group.names().size();
                    f.add(0,1+g,Math.min(need,n*global));
                    for(int seat:order)if(LuteColorPlan.fits(group.mask(),masks.get(seat)))
                        edges[g][seat]=f.add(1+g,(group.land()?landBase:seatBase)+seat,Math.min(Math.min(qty,n*(rule.singleton()?1:global)),
                                (qty*n+eligibleNames[seat]-1)/eligibleNames[seat]));
                }
                int flow=f.max(0,sink);
                if(flow<need){
                    for(int g=0;g<ng;g++)for(int seat:order)if(edges[g][seat]!=null)
                        edges[g][seat].expand(Math.min(qty,groups.get(g).names().size()*(rule.singleton()?1:global)));
                    flow+=f.max(0,sink);
                }
                maxFlow=Math.max(flow,maxFlow);
                if(flow<need)break; // max-flow certifies a joint shortage under the spell quota
                int[] used=new int[ng],minimum=new int[ng],perGroup=new int[ng];
                for(int g=0;g<ng;g++){
                    int maxSeat=0;
                    for(var e:edges[g])if(e!=null){int n=e.flow();perGroup[g]+=n;maxSeat=Math.max(maxSeat,n);}
                    minimum[g]=Math.max(rule.singleton()?maxSeat:0,(perGroup[g]+global-1)/global);
                    used[g]=Math.min(groups.get(g).names().size(),perGroup[g]);
                }
                if(rule.singleton()&&hold>0){
                    int minNames=Arrays.stream(minimum).sum();bestFresh=Math.max(bestFresh,names-minNames);
                    if(names-minNames<hold)continue;
                    int excess=Math.max(0,Arrays.stream(used).sum()-(names-hold));
                    for(int g=0;g<ng&&excess>0;g++){int cut=Math.min(excess,used[g]-minimum[g]);used[g]-=cut;excess-=cut;}
                }
                for(int g=0;g<ng;g++){
                    if(used[g]==0)continue;
                    var list=new ArrayList<>(groups.get(g).names());Collections.shuffle(list,random);
                    int cursor=0;
                    for(int seat:order){
                        int n=edges[g][seat]==null?0:edges[g][seat].flow();
                        for(int j=0;j<n;j++)result.get(seat).add(list.get(cursor++%used[g]));
                    }
                }
                allocated=true;
            }
            if(!allocated){
                if(maxFlow<need)throw new IllegalArgumentException(rarity+NeoText.get("lute.jointColorAllocationFillsOnly")+maxFlow+NeoText.get("lute.of")+need+NeoText.get("lute.slotsOverlappingColorDemandOrNonlandMinimum"));
                throw new IllegalArgumentException(rarity+NeoText.get("lute.couldNotAllocateAllColorPoolsWhile")+hold+NeoText.get("lute.whollyUnusedNamesForReinforcementsFound")+Math.max(0,bestFresh)+".");
            }
        }
        return result.stream().map(List::copyOf).toList();
    }
    public static <T> List<List<Card<T>>> shared(Settings settings,int seats,LuteSharedStock<T> stock,Random random,Map<Rarity,Integer> budget){
        if(seats<2||seats>32)throw new IllegalArgumentException(NeoText.get("lute.invalidParticipantCount"));
        try{return allocate(settings,settings.colors().masks(seats),stock.representatives(),stock.limit(),random,budget);}
        catch(IllegalArgumentException ex){return allocate(settings,settings.colors().masks(seats),stock.representatives(),stock.limit(),new Random(123),budget);}
    }
    private static <T> Map<String,List<Card<T>>> independentStock(Settings settings,List<Card<T>> catalog){
        var index=new LinkedHashMap<String,Map<String,Card<T>>>();
        settings.sets().forEach(s->index.put(s,new LinkedHashMap<>()));
        for(var c:catalog)if(!c.basicLand()&&index.containsKey(c.set()))
            index.get(c.set()).merge(c.name(),c,(a,b)->a.rarity().ordinal()<=b.rarity().ordinal()?a:b);
        var out=new LinkedHashMap<String,List<Card<T>>>();
        index.forEach((set,names)->out.put(set,List.copyOf(names.values())));return out;
    }
    private static <T> List<Card<T>> one(Settings settings,int mask,List<Card<T>> entries,Random rng){
        int copies=settings.rules().values().stream().mapToInt(Rule::quantity).max().orElse(1);
        return allocate(settings,List.of(mask),entries,Math.max(1,copies),rng,LuteReinforcementReserve.zero()).get(0);
    }
    private static <T> String problem(Settings settings,int mask,List<Card<T>> entries,Map<Rarity,Integer> floors){
        int[][] counts=new int[Rarity.values().length][2];
        for(var c:entries)if(!c.basicLand()&&LuteColorPlan.fits(c.colors(),mask))counts[c.rarity().ordinal()][c.land()?1:0]++;
        for(var rarity:Rarity.values()){
            var rule=settings.rules().get(rarity);int qty=rule.quantity(),floor=floors.get(rarity);
            int spells=counts[rarity.ordinal()][0],lands=counts[rarity.ordinal()][1];
            int spellCopies=rule.singleton()?spells:spells>0?qty:0;
            int landCopies=rule.singleton()?lands:lands>0?qty:0;
            if(spellCopies<floor||spellCopies+Math.min(landCopies,qty-floor)<qty)
                return LuteColorPlan.shortName(mask)+" "+rarity+NeoText.get("lute.needs")+qty+NeoText.get("lute.cards3")+floor+NeoText.get("lute.nonlands")+spells+NeoText.get("lute.nonlandNames")+lands+NeoText.get("lute.landNames");
        }
        return null;
    }
    private static <T> Map<Integer,List<String>> eligible(Settings settings,int players,Map<String,List<Card<T>>> stock){
        var floors=spellFloors(settings);
        var eligible=new LinkedHashMap<Integer,List<String>>();
        for(int mask:new LinkedHashSet<>(settings.colors().masks(players))){
            var valid=new ArrayList<String>();String firstProblem=null;
            for(var entry:stock.entrySet()){
                String why=problem(settings,mask,entry.getValue(),floors);
                if(why==null)valid.add(entry.getKey());else if(firstProblem==null)firstProblem=entry.getKey()+": "+why;
            }
            if(valid.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.noSelectedSetSupports")+LuteColorPlan.shortName(mask)+". "+firstProblem);
            eligible.put(mask,valid);
        }
        if(settings.distribution()==Distribution.HUMAN_CHOOSES&&settings.sets().size()>1
                &&!eligible.get(settings.colors().mask(0)).contains(settings.humanSet()))
            throw new IllegalArgumentException(settings.humanSet()+NeoText.get("lute.cannotSupportYour")+LuteColorPlan.shortName(settings.colors().human())+NeoText.get("lute.pool"));
        return eligible;
    }
    public static <T> void validateIndependent(Settings settings,int players,List<Card<T>> catalog){
        eligible(settings,players,independentStock(settings,catalog));
    }
    public static <T> List<Pool<T>> independent(Settings settings,int players,List<Card<T>> catalog,Random rng){
        var stock=independentStock(settings,catalog);
        var eligible=eligible(settings,players,stock);
        var out=new ArrayList<Pool<T>>();
        for(int i=0;i<players;i++){
            int mask=settings.colors().mask(i);var valid=eligible.get(mask);
            String set=i==0&&settings.distribution()==Distribution.HUMAN_CHOOSES&&settings.sets().size()>1?settings.humanSet():valid.get(rng.nextInt(valid.size()));
            out.add(new Pool<>(set,one(settings,mask,stock.get(set),rng)));
        }
        return List.copyOf(out);
    }
}
