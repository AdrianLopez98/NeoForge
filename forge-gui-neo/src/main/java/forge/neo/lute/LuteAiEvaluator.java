package forge.neo.lute;

import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/** L.U.T.E. collection/deck evaluation only; never called by Forge's in-game AI.
 * Rankings are percentiles (not oracle power). Missing rankings are unknown,
 * not poor cards. Role and theme detection is deliberately heuristic. */
final class LuteAiEvaluator {
    private LuteAiEvaluator() {}
    private static final Map<PaperCard,Profile> CACHE=new ConcurrentHashMap<>();
    private static final Pattern BODY=Pattern.compile("create[^.\\n]{0,100}(creature token|[0-9x]/[0-9x])");
    private static final Pattern INTERACTION=Pattern.compile("destroy (up to [^ ]+ )?target|exile (up to [^ ]+ )?target|damage to (up to [^ ]+ )?(any target|target creature|target attacking|target permanent)|counter target (spell|creature|noncreature)|target creature[^.\\n]{0,65}gets [-−][0-9x]|return target (creature|nonland permanent|permanent)[^.\\n]{0,70}hand|fight(s)? (up to [^ ]+ )?target|destroy all (creatures|nonland)|exile all creatures");
    private static final Pattern RAMP=Pattern.compile("add (one mana|two mana|three mana|\\{[wubrgc]\\})|search [^.\\n]{0,95}(land|plains|island|swamp|mountain|forest)[^.\\n]{0,95}battlefield|create [^.\\n]{0,35}treasure token");
    private static final String[] THEMES={"token","artifact","instant or sorcery","graveyard","gain life","+1/+1 counter","enchantment","planeswalker"};
    record Profile(double value,boolean ranked,int mv,boolean body,boolean interaction,boolean ramp,
                   boolean earlyBody,boolean earlyAction,boolean finisher,boolean legendary,int creates,int rewards) {}
    static Profile profile(PaperCard p){return CACHE.computeIfAbsent(p,LuteAiEvaluator::inspect);}
    private static Profile inspect(PaperCard p){
        var q=p.getRules();var t=q.getOracleText().toLowerCase(Locale.ROOT).replace("\\n","\n");var type=q.getType();
        int mv=q.getManaCost().getCMC();
        if(q.getManaCost().toString().contains("{X}"))mv=Math.max(mv+2,3);
        boolean body=type.isCreature()||BODY.matcher(t).find();
        boolean interaction=INTERACTION.matcher(t).find();
        boolean ramp=mv<=3&&RAMP.matcher(t).find();
        boolean earlyBody=body&&mv<=2&&!type.isLand();
        boolean earlyAction=mv<=2&&(body||interaction||ramp||t.contains("draw a card")||t.contains("scry"));
        boolean finisher=(body&&(mv>=4&&(q.getIntPower()>=4&&q.getIntPower()<30||t.contains("flying")||t.contains("trample")||t.contains("menace"))))||type.isPlaneswalker();
        int creates=0,rewards=0;
        for(int i=0;i<THEMES.length;i++){
            String x=THEMES[i];
            if(t.contains(x)){
                // Treat conditions/payoffs separately from ordinary effects.
                if(t.contains("whenever")||t.contains("for each")||t.contains("you control")||t.contains("if you")||t.contains("costs"))rewards|=1<<i;
                if(t.contains("create")||t.contains("put")||t.contains("discard")||t.contains("gain")||t.contains("mill")||t.contains("return"))creates|=1<<i;
            }
        }
        if(type.isArtifact())creates|=2;
        if(type.isInstant()||type.isSorcery())creates|=4;
        if(type.isEnchantment())creates|=64;
        if(type.isPlaneswalker())creates|=128;
        if(type.isLand())return new Profile(30,false,0,false,false,false,false,false,false,false,0,0);
        double rank=LuteRankingCoverage.rank(p).value();
        double heuristic=36+(body?12:0)+(interaction?23:0)+(ramp?11:0)+(earlyBody?7:0)+(finisher?8:0);
        if(type.isCreature()){
            int power=q.getIntPower(), toughness=q.getIntToughness();
            if(power>=0&&power<30&&toughness>=0&&toughness<30)heuristic+=Math.max(-12,Math.min(12,3*(power+toughness-2*mv)));
            if(t.contains("flying")||t.contains("deathtouch")||t.contains("lifelink"))heuristic+=5;
        }
        if(t.contains("draw two cards")||t.contains("draw three cards"))heuristic+=9;
        if(mv>=6&&!finisher)heuristic-=12;
        if(type.isPlaneswalker())heuristic+=12;
        heuristic=Math.max(12,Math.min(95,heuristic));
        double value=rank>=0?.72*rank+.28*heuristic:heuristic;
        return new Profile(value,rank>=0,mv,body,interaction,ramp,earlyBody,earlyAction,finisher,type.isLegendary(),creates,rewards);
    }
    static List<PaperCard> spells(List<PaperCard> cards){return cards.stream().filter(LuteCollectionLimit::spell).toList();}
    static double score(List<PaperCard> spells){
        int n=spells.size();if(n==0)return -1e9;
        double scale=n/23.0,score=0;
        int body=0,interaction=0,early=0,earlyBody=0,finish=0,expensive=0,ramp=0;
        int[] creates=new int[THEMES.length],rewards=new int[THEMES.length];
        Map<String,Integer> legends=new HashMap<>();
        for(var p:spells){
            var a=profile(p);score+=a.value();
            if(a.body())body++;if(a.interaction())interaction++;if(a.earlyAction())early++;if(a.earlyBody())earlyBody++;if(a.finisher())finish++;
            if(a.mv()>=6)expensive++;if(a.ramp())ramp++;
            if(a.legendary()&&legends.merge(p.getName(),1,Integer::sum)>2)score-=15;
            for(int i=0;i<THEMES.length;i++){if((a.creates()&(1<<i))!=0)creates[i]++;if((a.rewards()&(1<<i))!=0)rewards[i]++;}
        }
        score-=22*Math.max(0,12*scale-body)+18*Math.max(0,4*scale-earlyBody)
                +18*Math.max(0,6*scale-early)+21*Math.max(0,4*scale-interaction)+13*Math.max(0,2*scale-finish);
        score-=23*Math.max(0,expensive-(3*scale+Math.min(2,ramp)));
        for(int i=0;i<THEMES.length;i++)score+=Math.min(4,rewards[i])*Math.min(5,Math.max(0,creates[i]-1))*1.8;
        return score;
    }
    /** An isolated score accumulator for acquisition previews. A swap updates
     * two cached profiles rather than rescanning the whole main. Identical
     * terms to score(), including legendary duplicates and theme counts. */
    static final class MarginalScore {
        private final List<PaperCard> cards;
        private final List<Profile> profiles;
        private final LuteDeckNeeds.Plan plan;
        private final Map<String,Integer> legends=new HashMap<>();
        private final int[] creates=new int[THEMES.length],rewards=new int[THEMES.length];
        private int n,body,interaction,early,earlyBody,finish,expensive,ramp,legendPenalty;
        private int answers,cheapAnswers,fivePlus,extraEarly;
        private double value,advantage,finishUnits;
        MarginalScore(List<PaperCard> spells){this(spells,null);}
        MarginalScore(List<PaperCard> spells,LuteDeckNeeds.Plan plan){
            this.plan=plan;
            cards=List.copyOf(spells);profiles=cards.stream().map(LuteAiEvaluator::profile).toList();
            for(int i=0;i<cards.size();i++)adjust(cards.get(i),profiles.get(i),1);
        }
        private void adjust(PaperCard p,Profile a,int delta){
            n+=delta;value+=delta*a.value();
            if(a.body())body+=delta;if(a.interaction())interaction+=delta;if(a.earlyAction())early+=delta;
            if(a.earlyBody())earlyBody+=delta;if(a.finisher())finish+=delta;
            if(a.mv()>=6)expensive+=delta;if(a.ramp())ramp+=delta;
            if(plan!=null){
                var role=LuteDeckNeeds.role(p);
                if(role.answer())answers+=delta;if(role.cheapAnswer())cheapAnswers+=delta;
                if(role.cheapAnswer()&&a.mv()<=2&&!a.earlyAction())extraEarly+=delta;
                if(a.mv()>=5)fivePlus+=delta;
                advantage+=delta*role.advantage();finishUnits+=delta*role.finish();
            }
            if(a.legendary()){
                String name=p.getName();int prev=legends.getOrDefault(name,0),next=prev+delta;
                legendPenalty+=Math.max(0,next-2)-Math.max(0,prev-2);
                if(next==0)legends.remove(name);else legends.put(name,next);
            }
            for(int i=0;i<THEMES.length;i++){
                if((a.creates()&(1<<i))!=0)creates[i]+=delta;
                if((a.rewards()&(1<<i))!=0)rewards[i]+=delta;
            }
        }
        double quality(int target){
            if(n==0&&plan==null)return -40.0*Math.max(0,target);
            double scale=n/23.0,score=value-15*legendPenalty;
            if(plan==null){
                score-=22*Math.max(0,12*scale-body)+18*Math.max(0,4*scale-earlyBody)
                        +18*Math.max(0,6*scale-early)+21*Math.max(0,4*scale-interaction)+13*Math.max(0,2*scale-finish);
                score-=23*Math.max(0,expensive-(3*scale+Math.min(2,ramp)));
            }else score-=plan.penalty(body,earlyBody,early+extraEarly,answers,cheapAnswers,advantage,finishUnits,fivePlus,expensive,ramp);
            for(int i=0;i<THEMES.length;i++)score+=Math.min(4,rewards[i])*Math.min(5,Math.max(0,creates[i]-1))*1.8;
            return score-40*Math.max(0,target-n);
        }
        double bestWith(PaperCard p,int target){
            double base=quality(target),best=base,saved=value,savedAdvantage=advantage,savedFinish=finishUnits;
            var a=profile(p);
            adjust(p,a,1);
            if(cards.size()<target||cards.isEmpty())best=Math.max(best,quality(target));
            else for(int i=0;i<cards.size();i++){
                adjust(cards.get(i),profiles.get(i),-1);
                best=Math.max(best,quality(target));
                adjust(cards.get(i),profiles.get(i),1);
            }
            adjust(p,a,-1);
            value=saved;advantage=savedAdvantage;finishUnits=savedFinish; // prevent accumulated floating-point drift across candidates
            return Math.max(0,best-base);
        }
    }
    static double deckScore(List<PaperCard> cards){return score(spells(cards));}
    /** Optional trades are much more conservative than mandatory discards. */
    static boolean expendable(PaperCard p,List<PaperCard> owned,int palette){
        if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette))return true;
        if(!LuteCollectionLimit.spell(p))return false; // preserve nonbasic fixing/options
        var a=profile(p);
        if(!a.ranked()||a.interaction()||a.ramp()||a.earlyBody()||a.finisher())return false;
        long redundant=owned.stream().filter(x->x.getName().equals(p.getName())).count();
        return a.value()<36||(redundant>=4&&a.value()<53);
    }
    static double spareValue(PaperCard p,int palette){
        if(!LuteColorPlan.fits(LuteColorPlan.colors(p),palette))return -100;
        var a=profile(p);
        return a.value()+(a.interaction()?10:0)+(a.earlyBody()?8:0)+(a.ramp()?8:0)+(!a.ranked()?10:0);
    }
}
