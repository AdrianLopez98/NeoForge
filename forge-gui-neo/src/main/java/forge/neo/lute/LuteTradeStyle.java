package forge.neo.lute;

import forge.neo.NeoText;

import java.util.Random;

/** Fixed bit IDs are part of the save and preset formats. Never use the match RNG. */
public enum LuteTradeStyle {
    STRATEGIST(1,"lute.strategist","lute.balancesUpgradesFutureTradesAndPlayableBackups"),
    OPPORTUNIST(2,"lute.opportunist","lute.competesForScarceCardsWhenTheReserve"),
    GAMBLER(4,"lute.gambler","lute.takesMoreChancesOnLowOddsImprovements"),
    COLLECTOR(8,"lute.collector","lute.keepsExtraPlayableCardsAndSavesFor"),
    AGGRESSIVE(16,"lute.aggressive","lute.spendsSpareCardsMoreFreelyToImprove");

    public final int bit;
    private final String label, hint;
    public String label() { return NeoText.get(label); }
    public String hint() { return NeoText.get(hint); }
    LuteTradeStyle(int bit,String label,String hint){this.bit=bit;this.label=label;this.hint=hint;}
    public static int checked(int mask){
        int known=0;
        for(var style:values())known|=style.bit;
        if(mask==0||(mask&~known)!=0)throw new IllegalArgumentException("lute.chooseAtLeastOneValidTradingPersonality");
        return mask;
    }
    static LuteTradeStyle assign(int mask,long seed,int seat){
        int draw=new Random(seed^(0x9e3779b97f4a7c15L*seat)^0x54524144454cL).nextInt(Integer.bitCount(checked(mask)));
        for(var style:values())if((mask&style.bit)!=0&&draw--==0)return style;
        throw new IllegalStateException("lute.invalidTradingPersonality");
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
