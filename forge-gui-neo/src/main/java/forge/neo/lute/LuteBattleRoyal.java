package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;

/** Economy rules unique to depletion-based tournaments. No upstream engine changes. */
public final class LuteBattleRoyal {
    private LuteBattleRoyal(){}
    public static boolean enabled(LuteTournament.Settings t){return t!=null&&t.format()==LuteTournament.Format.BATTLE_ROYAL;}
    public static void validate(LuteTournament.Settings t,LutePools.Settings pool,LuteRewardConfig rewards,
                                LuteSeries.Mode mode,boolean shared,boolean recycle){
        if(!enabled(t))return;
        if(pool.colors().human()==LuteColorPlan.UNRESTRICTED||!pool.colors().lockAi())
            throw new IllegalArgumentException(NeoText.get("lute.battleRoyalRequiresAssignedColorsAndLocked"));
        if(!rewards.ante()||!rewards.victory().aiEnabled()||rewards.victory().everyWins()>t.rounds()
                ||!rewards.expandedAnte()&&rewards.lootChance().entrySet().stream().noneMatch(e->e.getValue()>0&&rewards.lootAmounts().get(e.getKey())>0))
            throw new IllegalArgumentException(NeoText.get("lute.battleRoyalRequiresEffectiveAnteRewardsFor"));
        if(shared&&!recycle)throw new IllegalArgumentException(NeoText.get("lute.battleRoyalReturnsDepletedCollectionsToThe"));
    }
    public static int minimumSpells(LutePools.Settings pool){return LuteDeckBuilder.nonlandTarget(pool.deckSize());}
    public static long usableSpells(LutePools.Settings pool,int seat,List<PaperCard> owned){
        return owned.stream().filter(p->LuteColorPlan.playableSpell(p,pool.colors().deckMask(seat))).count();
    }
    public static boolean viable(LutePools.Settings pool,int seat,List<PaperCard> owned){
        return usableSpells(pool,seat,owned)>=minimumSpells(pool);
    }
    static List<Integer> depleted(LutePools.Settings pool,List<List<PaperCard>> owned,Collection<Integer> eligible){
        return eligible.stream().filter(i->!viable(pool,i,owned.get(i))).sorted().toList();
    }
}
