package forge.neo.lute;

import forge.neo.NeoText;

import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.Rarity;
import static forge.neo.lute.LuteAnte.*;

/** Extended Ante contracts. All draws use one frozen match snapshot and one
 * shared singleton/floor budget. No independent tier can spend a copy twice. */
final class LuteAnteRolls {
    private LuteAnteRolls(){}
    static Rarity rarity(Pick p){return LuteTradeCards.rarity(p.card());}
    static record Variant(Rarity tier,Transfer baseline,Map<Rarity,Integer> counts){}
    static final class Plan {
        final LuteRewardConfig cfg;
        final LutePools.Settings settings;
        final Source source;
        final Snapshot loser;
        final List<PaperCard> winner;
        final int mask;
        final long budget;
        final List<Pick> candidates;
        final List<Variant> variants;
        final Variant active;
        Plan(LuteRewardConfig cfg,LutePools.Settings settings,Source source,List<PaperCard> winner,Snapshot loser,int floor,int mask,Random rng){
            this.cfg=cfg;this.settings=settings;this.source=source;this.loser=loser;this.winner=List.copyOf(winner);this.mask=mask;
            budget=Math.max(0,loser.owned().stream().filter(p->LuteColorPlan.playableSpell(p,mask)).count()-floor);
            var all=new ArrayList<Pick>();loser.main().forEach(p->all.add(new Pick(p,Zone.MAIN)));
            if(source!=Source.DECK_ONLY)loser.reserve().forEach(p->all.add(new Pick(p,Zone.RESERVE)));
            candidates=List.copyOf(all);
            var hits=new ArrayList<Rarity>();
            for(var r:Rarity.values())if(rng.nextInt(100)<cfg.lootChance().get(r)&&cfg.lootAmounts().get(r)>0)hits.add(r);
            if(hits.isEmpty())hits.add(Rarity.COMMON);
            var options=new ArrayList<Variant>();
            if(cfg.rarityChoice()){
                int ceiling=hits.get(0).ordinal();
                for(var r:Rarity.values())if(r.ordinal()>=ceiling&&cfg.lootAmounts().get(r)>0){
                    var v=draw(List.of(r),new Random(rng.nextLong()),r);
                    if(!v.baseline().isEmpty())options.add(v);
                }
            }else{
                var v=draw(hits,rng,null);
                if(v.baseline().isEmpty()&&!hits.contains(Rarity.COMMON))v=draw(List.of(Rarity.COMMON),rng,null);
                if(!v.baseline().isEmpty())options.add(v);
            }
            variants=List.copyOf(options);
            active=variants.isEmpty()?new Variant(null,new Transfer(List.of()),Map.of()):variants.get(0);
        }
        private Plan(Plan p,Variant v){
            cfg=p.cfg;settings=p.settings;source=p.source;loser=p.loser;winner=p.winner;mask=p.mask;budget=p.budget;candidates=p.candidates;variants=p.variants;active=v;
        }
        Plan forTier(Rarity r){
            if(!cfg.rarityChoice())throw new IllegalArgumentException(NeoText.get("lute.thisAnteModeDoesNotSelectA"));
            return new Plan(this,variants.stream().filter(v->v.tier()==r).findFirst().orElseThrow(()->new IllegalArgumentException(NeoText.get("lute.unavailableAnteTier"))));
        }
        List<Rarity> tiers(){return variants.stream().map(Variant::tier).filter(Objects::nonNull).toList();}
        private record State(List<Pick> remaining,List<PaperCard> owned,long budget){}
        private State initial(){return new State(candidates,winner,budget);}
        private State take(State s,Pick p){
            var remaining=new ArrayList<>(s.remaining());if(!remaining.remove(p))throw new IllegalArgumentException(NeoText.get("lute.anteCopyUnavailable"));
            var owned=new ArrayList<>(s.owned());owned.add(p.card());
            return new State(remaining,owned,s.budget()-(LuteColorPlan.playableSpell(p.card(),mask)?1:0));
        }
        private List<Pick> legal(State s,Rarity r){
            var index=new LuteAcquisitionRules.OwnedNames(settings,s.owned());
            var eligible=s.remaining().stream().filter(p->rarity(p)==r&&index.canReceive(p.card())&&(s.budget()>0||!LuteColorPlan.playableSpell(p.card(),mask))).toList();
            Zone preferred=switch(source){case COLLECTION_FIRST->Zone.RESERVE;case DECK_FIRST,DECK_ONLY->Zone.MAIN;case RANDOM->null;};
            if(preferred==null)return eligible;
            var first=eligible.stream().filter(p->p.zone()==preferred).toList();return first.isEmpty()?eligible:first;
        }
        private Variant draw(List<Rarity> hits,Random rng,Rarity tier){
            var s=initial();var picks=new ArrayList<Pick>();var counts=new EnumMap<Rarity,Integer>(Rarity.class);
            for(var r:hits)for(int i=0;i<cfg.lootAmounts().get(r);i++){
                var options=legal(s,r);if(options.isEmpty())break;
                var p=options.get(rng.nextInt(options.size()));picks.add(p);s=take(s,p);counts.merge(r,1,Integer::sum);
            }
            return new Variant(tier,new Transfer(picks),Map.copyOf(counts));
        }
        Map<Rarity,Integer> required(){return active.counts();}
        int total(){return active.baseline().picks().size();}
        Rarity activeRarity(int i){return i>=total()?null:rarity(active.baseline().picks().get(i));}
        List<Pick> preview(Rarity r,List<Pick> prefix){return legal(progress(prefix).state(),r).stream().distinct().toList();}
        // A witness is a complete, legal continuation. Each exposed option
        // must preserve one, so a manual choice cannot strand later tiers.
        // Prefer original witness copies then cheap (off-color/land) alternatives.
        private List<Pick> complete(State s,int pos,List<Pick> witness){
            var selected=new ArrayList<Pick>();
            var remainingWitness=new ArrayList<>(witness);
            for(int i=pos;i<total();i++){
                var options=legal(s,activeRarity(i));if(options.isEmpty())return null;
                Pick p=null;for(var w:remainingWitness)if(options.contains(w)){p=w;break;}
                if(p==null)p=options.stream().min(Comparator.comparing(x->LuteColorPlan.playableSpell(x.card(),mask))).orElseThrow();
                remainingWitness.remove(p);selected.add(p);s=take(s,p);
            }
            return selected;
        }
        private record Progress(State state,List<Pick> witness,int pos){}
        private Progress progress(List<Pick> prefix){
            var s=initial();var witness=active.baseline().picks();int pos=0;
            for(var p:prefix){
                if(pos>=total()||!legal(s,activeRarity(pos)).contains(p))throw new IllegalArgumentException(NeoText.get("lute.invalidAnteRaritySourceOrOwnership"));
                s=take(s,p);pos++;
                if(!witness.isEmpty()&&p.equals(witness.get(0)))witness=witness.subList(1,witness.size());
                else {witness=complete(s,pos,witness);if(witness==null)throw new IllegalArgumentException(NeoText.get("lute.choiceWouldStrandAnotherAnteRarity"));}
            }
            return new Progress(s,witness,pos);
        }
        List<Pick> options(List<Pick> prefix){
            var p=progress(prefix);if(p.pos()>=total())return List.of();
            var options=new ArrayList<Pick>();
            for(var pick:legal(p.state(),activeRarity(p.pos())).stream().distinct().toList()){
                if(pick.equals(p.witness().get(0))||complete(take(p.state(),pick),p.pos()+1,p.witness())!=null)options.add(pick);
            }
            if(options.isEmpty())throw new IllegalStateException(NeoText.get("lute.anteContractLostItsLegalWitness"));
            return List.copyOf(options);
        }
        Transfer confirm(List<Pick> picks){
            progress(picks);if(picks.size()!=total())throw new IllegalArgumentException(NeoText.get("lute.completeEachAnteRaritySection"));
            return new Transfer(picks);
        }
        Transfer autoChoose(List<PaperCard> winnerPlayed,int winnerMask,int winnerFallback){
            if(total()==0)return active.baseline();
            var chooser=cfg.winnerChoosesAnte()
                    ?new LuteAiAnte.Chooser(true,winnerPlayed,winner,winnerMask,winnerFallback,settings.deckSize())
                    :new LuteAiAnte.Chooser(false,loser.main(),loser.owned(),mask,mask,settings.deckSize());
            var picks=new ArrayList<Pick>();
            while(picks.size()<total()){
                var p=chooser.choose(options(picks));picks.add(p);chooser.accept(p);
            }
            return confirm(picks);
        }
    }
}
