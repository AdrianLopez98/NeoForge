package forge.neo.lute;

import forge.item.PaperCard;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** Set-independent, acquisition-only soft role targets. Inferred ONCE from
 * the existing active main; all hypothetical swaps and Forge rebuilds are
 * evaluated against that same plan. No set-specific archetype vocabulary,
 * rarity bonus, forced color switch, or claims about actual game outcomes. */
final class LuteDeckNeeds {
    private LuteDeckNeeds(){}
    enum Style { PRESSURE, BALANCED, ATTRITION }
    record Role(boolean answer,boolean cheapAnswer,double advantage,double finish) {}
    private static final Map<PaperCard,Role> CACHE=new ConcurrentHashMap<>();
    private static final Pattern MULTI_DRAW=Pattern.compile("\\bdraw (?:two|three|four|five|six|seven|eight|nine|ten|[2-9]|[1-9][0-9]|x) cards\\b");
    private static final Pattern DRAW_ENGINE=Pattern.compile("(?:whenever|at the beginning of)[^.\\n]{0,200}\\bdraw (?:a|one) card\\b");
    private static final Pattern RECURSION=Pattern.compile("return (?:up to )?(?:two|three|[2-9]|all)[^.\\n]{0,110}cards? from your graveyard to your hand");
    private static final Pattern LOCKDOWN=Pattern.compile("enchanted creature (?:can't attack or block|can't attack and can't block)|target creature[^.\\n]{0,90}doesn't untap during its controller's next untap step|enchanted permanent[^.\\n]{0,75}loses all abilities");
    static Role role(PaperCard p){return CACHE.computeIfAbsent(p,LuteDeckNeeds::inspect);}
    private static Role inspect(PaperCard p){
        var a=LuteAiEvaluator.profile(p);
        if(!LuteCollectionLimit.spell(p))return new Role(false,false,0,0);
        String t=p.getRules().getOracleText().toLowerCase(Locale.ROOT).replace("\\n","\n");
        boolean answer=a.interaction()||LOCKDOWN.matcher(t).find();
        double advantage=MULTI_DRAW.matcher(t).find()||RECURSION.matcher(t).find()?1:DRAW_ENGINE.matcher(t).find()?.65:0;
        // A premium *rated finisher* can satisfy a balanced deck's soft
        // threat target alone. Unknown rankings remain uncertain, not weak.
        double finish=a.finisher()?(a.ranked()&&a.value()>=72?1.75:1):0;
        return new Role(answer,answer&&a.mv()<=3,advantage,finish);
    }
    record Snapshot(int spells,int bodies,int earlyBodies,int earlyActions,int answers,int cheapAnswers,
                    int fivePlus,int sixPlus,int ramp,double advantage,double finish,double averageMana){}
    static Snapshot snapshot(List<PaperCard> spells){
        int n=0,bodies=0,earlyBodies=0,early=0,answers=0,cheap=0,five=0,six=0,ramp=0,mana=0;
        double advantage=0,finish=0;
        for(var p:spells){
            if(!LuteCollectionLimit.spell(p))continue;
            var a=LuteAiEvaluator.profile(p);var role=role(p);n++;mana+=a.mv();
            if(a.body())bodies++;if(a.earlyBody())earlyBodies++;if(a.earlyAction()||role.cheapAnswer()&&a.mv()<=2)early++;
            if(role.answer())answers++;if(role.cheapAnswer())cheap++;if(a.mv()>=5)five++;if(a.mv()>=6)six++;
            if(a.ramp())ramp++;advantage+=role.advantage();finish+=role.finish();
        }
        return new Snapshot(n,bodies,earlyBodies,early,answers,cheap,five,six,ramp,advantage,finish,n==0?0:mana/(double)n);
    }
    record Plan(Style style,int target,double bodyGoal,double earlyBodyGoal,double earlyGoal,
                double answerGoal,double cheapAnswerGoal,double advantageGoal,double finishGoal,
                double fiveCap,double sixCap) {
        static Plan infer(List<PaperCard> current,int target){return infer(snapshot(current),target);}
        static Plan infer(Snapshot s,int target){
            double scale=Math.max(1,target)/23.0;
            // Do not infer a strongly specialized strategy from a genuinely
            // incomplete deck. Low curve + sufficient pressure is evidence,
            // not a set archetype label. Attrition requires actual answers
            // and card advantage/late cards; otherwise balanced.
            Style style=Style.BALANCED;
            if(s.spells()>=target*.8){
                if(s.earlyBodies()>=5*scale&&s.bodies()>=12*scale&&s.averageMana()<=3.1)style=Style.PRESSURE;
                else if(s.answers()>=4*scale&&s.earlyBodies()<4*scale
                        &&(s.advantage()>=1.5*scale||s.fivePlus()>=4*scale))style=Style.ATTRITION;
            }
            return switch(style){
                case PRESSURE -> new Plan(style,target,14*scale,6*scale,8*scale,3.5*scale,2*scale,1*scale,0,4*scale,2*scale);
                case ATTRITION -> new Plan(style,target,9*scale,2.5*scale,6*scale,5.5*scale,2.5*scale,3*scale,2.25*scale,7*scale,3.5*scale);
                case BALANCED -> new Plan(style,target,12*scale,4*scale,7*scale,4.5*scale,2*scale,2*scale,1.75*scale,6*scale,3*scale);
            };
        }
        private static double lacking(double goal,double have){return Math.max(0,goal-have);}
        double penalty(int body,int earlyBody,int early,int answers,int cheapAnswers,double advantage,double finish,
                       int fivePlus,int sixPlus,int ramp){
            return 22*lacking(bodyGoal,body)+20*lacking(earlyBodyGoal,earlyBody)+24*lacking(earlyGoal,early)
                    +30*lacking(answerGoal,answers)+8*lacking(cheapAnswerGoal,cheapAnswers)
                    +18*lacking(advantageGoal,advantage)+20*lacking(finishGoal,finish)
                    +9*Math.max(0,fivePlus-(fiveCap+Math.min(2,ramp)*.5))
                    +23*Math.max(0,sixPlus-(sixCap+Math.min(2,ramp)));
        }
        double deficit(Snapshot s){
            return penalty(s.bodies(),s.earlyBodies(),s.earlyActions(),s.answers(),s.cheapAnswers(),s.advantage(),
                    s.finish(),s.fivePlus(),s.sixPlus(),s.ramp());
        }
        String summary(Snapshot s){
            return String.format(Locale.ROOT,"%s bodies=%d/%.1f early=%d/%.1f answers=%d/%.1f cheap_answers=%d/%.1f advantage=%.2f/%.1f finish=%.2f/%.2f",
                    style,s.bodies(),bodyGoal,s.earlyActions(),earlyGoal,s.answers(),answerGoal,s.cheapAnswers(),
                    cheapAnswerGoal,s.advantage(),advantageGoal,s.finish(),finishGoal);
        }
    }
    static double quality(List<PaperCard> cards,Plan plan){
        return new LuteAiEvaluator.MarginalScore(LuteAiEvaluator.spells(cards),plan).quality(plan.target());
    }
}
