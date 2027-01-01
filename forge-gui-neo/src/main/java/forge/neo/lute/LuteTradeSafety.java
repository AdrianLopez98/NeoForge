package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;

/** Acquisition-only loss stress test. No real Ante rolls, opponent collection
 * inspection, card generation, payout changes or original Forge changes.
 * Losses are conditional on an Ante-paying loss, not match-win predictions. */
final class LuteTradeSafety {
    private LuteTradeSafety(){}
    record Context(LuteRewardConfig rewards,boolean lethal,int nextRound,boolean recoveryDue){
        static final Context NONE=new Context(null,false,1,false);
        boolean active(){return rewards!=null&&rewards.ante();}
        LuteRewardConfig next(){return rewards.anteAtRound(nextRound);}
    }
    record Risk(int spares,double expectedLoss,double exposure,double stress,
                int worstLoss,int worstDeficit,double weightedWorstDeficit){}
    record Assessment(boolean blocked,double cost,Risk before,Risk after){}
    /** Own cards only; exact main copies first, unused copies afterwards.
     * The playable buffer is based on the current deck palette, potentially
     * narrower than the real locked-color survival palette. */
    static final class Counts {
        final int[][] bins=new int[Rarity.values().length][4]; // main playable, main other, reserve playable, reserve other
        int playable;
        Counts(){}
        Counts(Counts c){playable=c.playable;for(int i=0;i<bins.length;i++)bins[i]=c.bins[i].clone();}
        void add(PaperCard p,boolean main,int mask,int delta){
            if(LuteTradeCards.basic(p))return;
            boolean fit=LuteColorPlan.playableSpell(p,mask);
            if(fit)playable+=delta;
            Rarity r=LuteTradeCards.rarity(p);
            if(r!=null)bins[r.ordinal()][(main?0:2)+(fit?0:1)]+=delta;
        }
        void credit(Rarity r,boolean fit,int quantity){
            if(quantity<=0)return;
            bins[r.ordinal()][fit?2:3]+=quantity;
            if(fit)playable+=quantity;
        }
        static Counts from(List<PaperCard> owned,List<PaperCard> main,int mask){
            var c=new Counts();var spare=new ArrayList<>(owned);
            for(var p:main)if(!LuteTradeCards.basic(p)){
                if(!spare.remove(p))throw new IllegalArgumentException(NeoText.get("lute.safetySnapshotContainsUnownedCard"));
                c.add(p,true,mask,1);
            }
            for(var p:spare)c.add(p,false,mask,1);
            return c;
        }
    }
    record Loss(double expected,int upper,int payable){}
    private static Loss zone(int play,int other,int qty,LuteRewardConfig.AnteSelection selection){
        int n=Math.min(qty,play+other);
        if(n==0)return new Loss(0,0,0);
        int max=Math.min(play,n);
        double e=switch(selection){
            case STANDARD -> Math.max(0,n-other);
            case HARDCORE -> n*(double)play/(play+other);
            case BRUTAL -> max;
        };
        return new Loss(e,max,n);
    }
    private static Loss loss(Counts c,LuteRewardConfig config,Rarity r){
        var a=c.bins[r.ordinal()];int qty=config.lootAmounts().get(r);
        var sel=config.anteSelection();var src=config.lootSource().anteSource();
        if(src==LuteAnte.Source.DECK_ONLY)return zone(a[0],a[1],qty,sel);
        if(src==LuteAnte.Source.RANDOM)return zone(a[0]+a[2],a[1]+a[3],qty,sel);
        boolean reserve=src==LuteAnte.Source.COLLECTION_FIRST;
        int f=reserve?2:0,s=reserve?0:2;
        var first=zone(a[f],a[f+1],qty,sel);
        var second=zone(a[s],a[s+1],qty-first.payable(),sel);
        // Recipient singleton may block preferred-zone cards, so upper bound
        // must not rely on the existence of disposable preferred copies.
        int upper=Math.min(qty,a[0]+a[2]);
        return new Loss(first.expected()+second.expected(),upper,first.payable()+second.payable());
    }
    private static Loss sum(Loss a,Loss b){return new Loss(a.expected()+b.expected(),a.upper()+b.upper(),a.payable()+b.payable());}
    /** Winner chooses the rarity in Rarity Choice. Lower tiers can also be
     * reached by classic fallback when the higher tier has no eligible cards.
     * For unknown winner singleton restrictions, lower-tier upper bounds remain
     * possible even when a higher tier has candidate cards. */
    private static Loss choice(Loss[] losses,LuteRewardConfig cfg,int start,boolean classic){
        double e=0;int upper=0,pay=0;boolean chosen=false;
        for(int i=start;i<losses.length;i++){
            var r=Rarity.values()[i];
            if(cfg.lootAmounts().get(r)==0){if(classic)break;continue;}
            var l=losses[i];upper=Math.max(upper,l.upper());pay=Math.max(pay,l.payable());
            if(classic){if(!chosen&&l.payable()>0){e=l.expected();chosen=true;}}
            else e=Math.max(e,l.expected());
        }
        return new Loss(e,upper,pay);
    }
    private static final class Aggregate {
        double expected,exposure,stress,weightedWorst;int worst;
        void add(Loss loss,double probability,int buffer,boolean recoveryDue){
            if(probability<=0)return;
            expected+=probability*loss.expected();
            exposure+=probability*Math.max(0,loss.expected()-buffer);
            // Consecutive-loss pressure is a deliberately soft proxy, not a
            // second exact draw. Even a due Reinforcement is NOT guaranteed.
            double horizon=recoveryDue?1.25:2;
            stress+=probability*Math.max(0,horizon*loss.expected()-buffer);
            weightedWorst+=probability*Math.max(0,loss.upper()-buffer);
            worst=Math.max(worst,loss.upper());
        }
        Risk result(int buffer){return new Risk(buffer,expected,exposure,stress,worst,Math.max(0,worst-buffer),weightedWorst);}
    }
    static Risk risk(Counts c,LuteRewardConfig cfg,int target,boolean recoveryDue){
        int buffer=c.playable-target;var losses=new Loss[Rarity.values().length];
        for(var r:Rarity.values())losses[r.ordinal()]=loss(c,cfg,r);
        var agg=new Aggregate();
        if(cfg.anteRollMode()==LuteRewardConfig.AnteRollMode.CLASSIC){
            int total=0;
            for(var r:Rarity.values()){
                int pct=cfg.lootChance().get(r);total+=pct;
                agg.add(choice(losses,cfg,r.ordinal(),true),pct/100.0,buffer,recoveryDue);
            }
            agg.add(new Loss(0,0,0),(100-total)/100.0,buffer,recoveryDue);
        }else{
            // Only 16 outcomes; enumerate independent rarity hits, without
            // sampling or advancing the game's RNG.
            for(int mask=0;mask<(1<<losses.length);mask++){
                double probability=1;int first=-1;Loss combined=new Loss(0,0,0);
                for(var r:Rarity.values()){
                    int i=r.ordinal();boolean hit=(mask&(1<<i))!=0;
                    double chance=cfg.lootAmounts().get(r)>0?cfg.lootChance().get(r)/100.0:0;
                    probability*=hit?chance:1-chance;
                    if(hit){if(first<0)first=i;combined=sum(combined,losses[i]);}
                }
                if(probability<=0)continue;
                var common=losses[Rarity.COMMON.ordinal()];
                if(cfg.rarityChoice())combined=choice(losses,cfg,first<0?Rarity.COMMON.ordinal():first,false);
                else if(first<0||combined.payable()==0)combined=common;
                else if((mask&(1<<Rarity.COMMON.ordinal()))==0)
                    // Fallback could be reached if all hit tiers are blocked.
                    combined=new Loss(combined.expected(),Math.max(combined.upper(),common.upper()),combined.payable());
                agg.add(combined,probability,buffer,recoveryDue);
            }
        }
        return agg.result(buffer);
    }
    static final class Policy {
        final Context context;
        final int palette,target;
        final LuteRewardConfig config;
        final Counts baseline;
        final Risk before;
        Policy(Context context,List<PaperCard> owned,List<PaperCard> main,int palette,int target){
            this.context=context;this.palette=palette;this.target=target;config=context.active()?context.next():null;
            baseline=config==null?null:Counts.from(owned,main,palette);
            before=config==null?null:risk(baseline,config,target,context.recoveryDue());
        }
        Assessment assess(List<PaperCard> offer,List<LutePools.Card<PaperCard>> candidates,int payout,boolean visible){
            if(config==null)return new Assessment(false,0,null,null);
            var c=new Counts(baseline);
            for(var p:offer)c.add(p,false,palette,-1);
            // Credit a homogeneous, visible candidate set only. Unknown stock
            // is not queried for strategic information. Mixed draws get no
            // assumed playable/consumable card; their actual receipts are never rerolled.
            if(visible&&!candidates.isEmpty()){
                boolean allFit=candidates.stream().allMatch(x->LuteColorPlan.playableSpell(x.value(),palette));
                boolean noneFit=candidates.stream().noneMatch(x->LuteColorPlan.playableSpell(x.value(),palette));
                if(allFit||noneFit)c.credit(candidates.get(0).rarity(),allFit,payout);
            }
            var after=risk(c,config,target,context.recoveryDue());
            return compare(before,after);
        }
        Assessment compare(Risk a,Risk b){
            // Battle Royal: never voluntarily increase the modeled immediate
            // depletion exposure, even with a Reinforcement due. Already
            // endangered collections may make neutral or improving exchanges.
            boolean blocked=context.lethal()&&(b.worstDeficit()>a.worstDeficit()||b.weightedWorstDeficit()>a.weightedWorstDeficit()+1e-8);
            double frequency=context.lethal()?1:Math.max(.25,1.0/config.victory().everyWins());
            double cost=frequency*(12*Math.max(0,b.expectedLoss()-a.expectedLoss())
                    +30*Math.max(0,b.exposure()-a.exposure())
                    +8*Math.max(0,b.stress()-a.stress())
                    +6*Math.max(0,b.worstDeficit()-a.worstDeficit())
                    +12*Math.max(0,b.weightedWorstDeficit()-a.weightedWorstDeficit()));
            return new Assessment(blocked,cost,a,b);
        }
        boolean keepsSafety(List<PaperCard> owned,List<PaperCard> oldMain,List<PaperCard> newMain){
            if(config==null||!context.lethal())return true;
            var old=risk(Counts.from(owned,oldMain,palette),config,target,context.recoveryDue());
            var next=risk(Counts.from(owned,newMain,palette),config,target,context.recoveryDue());
            return !compare(old,next).blocked();
        }
    }
}
