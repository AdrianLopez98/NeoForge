package forge.neo.lute;

import forge.item.PaperCard;
import java.util.List;

/**
 * Optional acquisition opportunity cost: save useful replacements as a deck's
 * role coverage matures. No absolute card/deck score, edition, rarity target,
 * opponent inspection, extra native build or change to transaction legality.
 * All numbers are heuristic utility points, not win probabilities.
 */
final class LuteTradePreservation {
    private LuteTradePreservation(){}
    static double unit(double v){return Math.max(0,Math.min(1,v));}

    static double maturity(LuteDeckNeeds.Snapshot snapshot,LuteDeckNeeds.Plan plan){
        // Deficits are measured relative to the inferred strategy and deck
        // size. A coherent pressure deck need not have an expensive finisher.
        double complete=unit(snapshot.spells()/(double)Math.max(1,plan.target()));
        return complete/(1+Math.max(0,plan.deficit(snapshot))/(3.0*Math.max(1,plan.target())));
    }
    record Policy(boolean active,double maturity,int buffer,double reserveGoal,double frequency,double room,int palette){
        static Policy from(List<PaperCard> main,List<PaperCard> owned,int target,int palette,
                           LuteTradeSafety.Policy safety,LuteCollectionLimit limit){
            if(safety.before==null||safety.before.worstLoss()==0)
                return new Policy(false,0,0,0,0,0,palette);
            var plan=LuteDeckNeeds.Plan.infer(main,target);
            double mature=LuteTradePreservation.maturity(LuteDeckNeeds.snapshot(main),plan);
            var r=safety.before;
            // One possible loss for incomplete decks, increasing toward two
            // as the deck becomes coherent. A due reinforcement is uncertain,
            // so never count unreceived cards as reserves.
            double goal=Math.max(r.worstLoss(),r.worstLoss()*(1+mature));
            double frequency=safety.context.lethal()?1:Math.min(1,1.0/safety.config.victory().everyWins());
            double room=limit.enabled()?unit((limit.maximum()-LuteCollectionLimit.count(owned))/Math.max(1,goal)):1;
            return new Policy(true,mature,r.spares(),goal,frequency,room,palette);
        }
        double cost(List<PaperCard> offer,int payout,double playableMean,boolean visible){
            long playablePaid=offer.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count();
            return cost(offer.size(),(int)playablePaid,payout,playableMean,visible);
        }
        double cost(int paid,int playablePaid,int payout,double playableMean,boolean visible){
            if(!active)return 0;
            // The current candidate portfolio is already visibility-safe.
            // Unknown actual stock receives no assumed replacement credit.
            // A visible random bundle only gets its expected playable count,
            // not a guarantee of safety (the existing worst-case guard stays).
            double replacements=visible?Math.max(0,Math.min(payout,playableMean)):0;
            double consumed=Math.max(0,playablePaid-replacements);
            double after=buffer-consumed;
            double pressure=unit((reserveGoal-after)/Math.max(1,reserveGoal));
            double backupCost=consumed*(1.5+5*maturity)*(1+2*pressure);
            // Even off-color cards are future trade currency/possible Ante
            // sacrifices. Preserve them when there is ample collection room;
            // do not charge card-count opportunity cost near the cap.
            double currencyCost=Math.max(0,paid-payout)*room*(.5+2*maturity);
            return frequency*(backupCost+currencyCost);
        }
    }
}
