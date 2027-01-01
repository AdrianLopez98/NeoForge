package forge.neo.lute;

import java.util.Random;

/** Fixed bit IDs are part of the save and preset formats. Never use the match RNG. */
public enum LuteTradeStyle {
    STRATEGIST(1,"Strategist","Balances upgrades, future trades and playable backups."),
    OPPORTUNIST(2,"Opportunist","Competes for scarce cards when the reserve is visible."),
    GAMBLER(4,"Gambler","Takes more chances on low-odds improvements."),
    COLLECTOR(8,"Collector","Keeps extra playable cards and saves for later trades."),
    AGGRESSIVE(16,"Aggressive","Spends spare cards more freely to improve the deck.");

    public final int bit;
    private final String label, hint;
    public String label() { return label; }
    public String hint() { return hint; }
    LuteTradeStyle(int bit,String label,String hint){this.bit=bit;this.label=label;this.hint=hint;}
    public static int checked(int mask){
        int known=0;
        for(var style:values())known|=style.bit;
        if(mask==0||(mask&~known)!=0)throw new IllegalArgumentException("Choose at least one valid trading personality.");
        return mask;
    }
    static LuteTradeStyle assign(int mask,long seed,int seat){
        int draw=new Random(seed^(0x9e3779b97f4a7c15L*seat)^0x54524144454cL).nextInt(Integer.bitCount(checked(mask)));
        for(var style:values())if((mask&style.bit)!=0&&draw--==0)return style;
        throw new IllegalStateException("Invalid trading personality");
    }
    // Only soft preferences change. Never relax safety, affordability or cap relief.
    double preservation(double cost){
        return switch(this){case AGGRESSIVE -> 0; case COLLECTOR -> 1.6*cost;
            case GAMBLER -> 0.75*cost; default -> cost;};
    }
    double preference(double gain,double chance,double race,double hold,long playablePayment){
        return switch(this){
            case OPPORTUNIST -> gain>0 ? race+Math.min(0.35*hold,race) : 0;
            case GAMBLER -> gain>0 && chance>0 ? 0.35*gain*Math.max(0,1-chance) : 0;
            case COLLECTOR -> -0.4*hold-1.5*playablePayment;
            default -> 0;
        };
    }
}
