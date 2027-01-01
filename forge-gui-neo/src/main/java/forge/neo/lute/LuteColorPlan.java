package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;

/** Optional opening-pool palette. WUBRG masks are stable across saves/series.
 * Optional persistent rival deck restrictions do not affect reward ownership. */
public record LuteColorPlan(int human, int ai, boolean lockAi) {
    public LuteColorPlan(int human,int ai){this(human,ai,false);}
    public static final int UNRESTRICTED=-1, SAME=-2, BALANCED=-3, THREE_COLORS=-4, TWO_OR_THREE=-5, ALL=31;
    public static final LuteColorPlan NONE=new LuteColorPlan(UNRESTRICTED,UNRESTRICTED);
    // Ten two-color combinations, ordered so early seats cover multiple colors.
    public static final List<Integer> PAIRS=List.of(3,12,17,6,24,5,10,20,9,18);
    // The complement ordering also distributes three-color combinations evenly.
    public static final List<Integer> TRIPLES=PAIRS.stream().map(pair->ALL^pair).toList();
    public LuteColorPlan {
        if(human!=UNRESTRICTED&&(human<1||human>ALL))throw new IllegalArgumentException("Invalid human starting colors.");
        if(!(ai==UNRESTRICTED||ai==SAME||ai==BALANCED||ai==THREE_COLORS||ai==TWO_OR_THREE||ai>=1&&ai<=ALL)
                ||ai==SAME&&human==UNRESTRICTED||lockAi&&ai==UNRESTRICTED)
            throw new IllegalArgumentException("Invalid rival starting colors.");
    }
    public boolean enabled(){return human!=UNRESTRICTED||ai!=UNRESTRICTED;}
    public boolean expandedRivalOptions(){return enabled()&&(human==UNRESTRICTED||ai==UNRESTRICTED||ai==THREE_COLORS||ai==TWO_OR_THREE);}
    public int mask(int seat){
        if(seat<0)throw new IllegalArgumentException("Invalid seat.");
        if(seat==0)return human==UNRESTRICTED?ALL:human;
        int index=seat-1;
        return switch(ai){
            case UNRESTRICTED -> ALL;
            case SAME -> human;
            case BALANCED -> PAIRS.get(index%PAIRS.size());
            case THREE_COLORS -> TRIPLES.get(index%TRIPLES.size());
            case TWO_OR_THREE -> (index%2==0?PAIRS:TRIPLES).get(index/2%PAIRS.size());
            default -> ai;
        };
    }
    public String seatLabel(int seat){return shortName(seat==0&&human==UNRESTRICTED||seat>0&&ai==UNRESTRICTED?UNRESTRICTED:mask(seat));}
    public boolean locked(int seat){return lockAi&&seat>0;}
    public int deckMask(int seat){return locked(seat)?mask(seat):ALL;}
    public static boolean playableSpell(PaperCard p,int mask){return !p.getRules().getType().isLand()&&fits(colors(p),mask);}
    public List<Integer> masks(int count){return java.util.stream.IntStream.range(0,count).map(this::mask).boxed().toList();}
    public static List<Integer> choices(){
        return java.util.stream.IntStream.rangeClosed(1,ALL).boxed()
                .sorted(Comparator.comparingInt(Integer::bitCount).thenComparingInt(i->i)).toList();
    }
    public static String shortName(int mask){
        if(mask==UNRESTRICTED)return "Unrestricted";
        if(mask==SAME)return "Same as you";
        if(mask==BALANCED)return "Two colors";
        if(mask==THREE_COLORS)return "Three colors";
        if(mask==TWO_OR_THREE)return "Two or three colors";
        StringBuilder s=new StringBuilder();
        for(int i=0;i<5;i++)if((mask&(1<<i))!=0)s.append("WUBRG".charAt(i));
        return s.length()==0?"Colorless":s.toString();
    }
    public static String label(int mask){
        if(mask<0)return shortName(mask);
        var names=new ArrayList<String>();
        var colors=List.of("White","Blue","Black","Red","Green");
        for(int i=0;i<5;i++)if((mask&(1<<i))!=0)names.add(colors.get(i));
        return String.join(" / ",names);
    }
    public static int colors(PaperCard p){
        // Include mana costs (including devoid and multifaced cards), activated
        // abilities, and the engine's more conservative land-text classification.
        return (p.getRules().getColorIdentity().getColor()|p.getRules().getDeckbuildingColors().getColor())&ALL;
    }
    public static boolean fits(int cardMask,int seatMask){return (cardMask&~seatMask)==0;}
    public String roster(int count){
        var groups=new LinkedHashMap<Integer,Long>();
        for(int i=1;i<count;i++)groups.merge(ai==UNRESTRICTED?UNRESTRICTED:mask(i),1L,Long::sum);
        return "You: "+shortName(human)+" · Rivals: "+String.join(", ",groups.entrySet().stream()
                .map(e->shortName(e.getKey())+" ×"+e.getValue()).toList());
    }
}
