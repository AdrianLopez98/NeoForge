package forge.neo.lute;

import forge.neo.NeoText;

import java.util.Objects;

/** Event-fixed exchanges; reserve visibility is independent of trading. */
public record LuteTradeConfig(boolean enabled, int randomCost, int colorCost, int limit,
                              LuteRewardConfig.Scope scope, boolean preserveSingleton,
                              int upgradeCost, int downgradeCost, ReserveVisibility visibility, boolean aiTrading, LimitPeriod limitPeriod, int styleMask) {
    public LuteTradeConfig(boolean enabled,int randomCost,int colorCost,int limit,
            LuteRewardConfig.Scope scope,boolean preserveSingleton,int upgradeCost,int downgradeCost,
            ReserveVisibility visibility,boolean aiTrading,LimitPeriod limitPeriod){
        this(enabled,randomCost,colorCost,limit,scope,preserveSingleton,upgradeCost,downgradeCost,
                visibility,aiTrading,limitPeriod,LuteTradeStyle.STRATEGIST.bit);
    }
    public static final int MAX_EXCHANGES = 10000;
    public enum LimitPeriod {
        ROUND("lute.perRound"), TOURNAMENT("lute.perTournament");
        private final String label;
        LimitPeriod(String label){this.label=label;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
    }
    public LuteTradeConfig(boolean enabled,int randomCost,int colorCost,int limit,
            LuteRewardConfig.Scope scope,boolean preserveSingleton,int upgradeCost,int downgradeCost,ReserveVisibility visibility,boolean aiTrading){
        this(enabled,randomCost,colorCost,limit,scope,preserveSingleton,upgradeCost,downgradeCost,visibility,aiTrading,LimitPeriod.TOURNAMENT);
    }
    public boolean perRound(){return limitPeriod==LimitPeriod.ROUND;}
    public String limitText(){return limit==0?NeoText.get("lute.unlimitedTrades"):limit+NeoText.get("lute.trades")+limitPeriod.toString().toLowerCase(java.util.Locale.ROOT);}

    public enum ReserveVisibility {
        HIDDEN("lute.invisible"), KNOWN("lute.invisibleUntilSeen"), VISIBLE("lute.visible");
        private final String label;
        ReserveVisibility(String label){this.label=label;}
        @Override public String toString(){return label.startsWith("lute.") ? NeoText.get(label) : label;}
    }
    public LuteTradeConfig(boolean enabled,int randomCost,int colorCost,int limit,
                           LuteRewardConfig.Scope scope,boolean preserveSingleton){
        this(enabled,randomCost,colorCost,limit,scope,preserveSingleton,0,0,ReserveVisibility.HIDDEN);
    }
    public LuteTradeConfig(boolean enabled,int randomCost,int colorCost,int limit,
                           LuteRewardConfig.Scope scope,boolean preserveSingleton,int upgradeCost,int downgradeCost,ReserveVisibility visibility) {
        this(enabled,randomCost,colorCost,limit,scope,preserveSingleton,upgradeCost,downgradeCost,visibility,false);
    }
    public LuteTradeConfig {
        LuteTradeStyle.checked(styleMask); Objects.requireNonNull(scope);Objects.requireNonNull(visibility);Objects.requireNonNull(limitPeriod);
        if(aiTrading&&!enabled)throw new IllegalArgumentException(NeoText.get("lute.rivalTradingRequiresEnabledCardTrading"));
        if (randomCost < 1 || randomCost > 20 || colorCost < 1 || colorCost > 20
                || upgradeCost<0 || upgradeCost>20 || downgradeCost<0 || downgradeCost>20
                || limit < 0 || limit > MAX_EXCHANGES)
            throw new IllegalArgumentException(NeoText.get("lute.sameRarityCosts120CrossRarity"));
    }
    public static LuteTradeConfig defaults() {
        return new LuteTradeConfig(false,2,3,0,LuteRewardConfig.Scope.OWN_SET,true);
    }
    public int cost(LuteTradeCards.Color color) { return cost(color,LuteTradeCards.Direction.SAME); }
    public int cost(LuteTradeCards.Color color,LuteTradeCards.Direction direction) {
        return switch(direction){
            case SAME -> color==LuteTradeCards.Color.ANY?randomCost:colorCost;
            case UP -> upgradeCost;
            case DOWN -> downgradeCost==0?0:1;
        };
    }
    /** The persisted downgrade field now denotes cards received, never cards offered. */
    public int downgradeQuantity(){return downgradeCost;}
    public int payout(LuteTradeCards.Direction direction){return direction==LuteTradeCards.Direction.DOWN?downgradeQuantity():1;}
    public boolean extended(){return upgradeCost!=0||downgradeCost!=0||visibility!=ReserveVisibility.HIDDEN;}
}
