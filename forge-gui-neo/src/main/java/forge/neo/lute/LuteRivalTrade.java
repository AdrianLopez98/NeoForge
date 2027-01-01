package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.util.*;

/** Forge-assisted between-round AI exchange policy. All forecasts use
 * copied pools and independent RNG; a single actual transaction follows.
 * Hidden/known reserve strategy uses the public set catalog, never hidden
 * stock identities. No main-deck sacrifices; each committed exchange is journaled. */
final class LuteRivalTrade {
    private LuteRivalTrade(){}
    // No separate six-trade handicap; the shared round/tournament limit and acquisition budget apply.
    static final int MAX_EXCHANGES_PER_WINDOW=LuteTradeConfig.MAX_EXCHANGES;
    record Move(List<PaperCard> owned,Deck deck,LuteTradeCards.Trade trade,List<PaperCard> discarded){}
    private record Proposal(List<PaperCard> offer,List<PaperCard> remaining,
                            List<LutePools.Card<PaperCard>> candidates,LuteTradeCards.Color color,
                            LuteTradeCards.Direction direction,double priority,double expected,double safetyCost,double reservation,LuteTradeStrategy.Opportunity ante,double chance,double bridge,double chanceTwo,double currencyCost,double survival,LuteTradePortfolio.Forecast portfolio,LuteReserveRace.Premium race,double preservation) {}
    private record Option(List<PaperCard> offer,List<PaperCard> remaining,
                          List<LutePools.Card<PaperCard>> candidates,LuteTradeCards.Color color,
                          LuteTradeCards.Direction direction,long off,double safetyCost,int fullCost,boolean future){}
    static boolean surplus(PaperCard p,List<PaperCard> owned,List<PaperCard> main,int palette){
        return new LuteTradeSparePolicy(owned,main,palette,Math.max(1,LuteAiEvaluator.spells(main).size()),false).eligible(p);
    }
    // Only previously screened unused cards may serve as currency. Charge
    // modest card-count opportunity cost; genuine future orders add their
    // own reservation cost. Never use this as permission to sell main cards.
    static double paymentCost(int cost,long onColor){return .65*Math.max(0,cost-1)+1.15*onColor;}
    static int spareFloor(int target,LuteTradeSafety.Policy safety){
        int loss=safety.before==null?0:safety.before.worstLoss();
        return target+(safety.context.lethal()?Math.max(7,2*loss):safety.context.active()?Math.max(3,loss+1):3);
    }
    private record Forecast(Proposal proposal,double utility,int successful,int measured,double hold,double anteCost,String reason) {}
    private static List<LutePools.Card<PaperCard>> allAcquisitions;
    private static synchronized List<LutePools.Card<PaperCard>> allAcquisitions(){
        if(allAcquisitions==null)allAcquisitions=LuteForgeCatalog.cards(
                LuteForgeCatalog.editions().stream().map(e->e.getCode()).toList());
        return allAcquisitions;
    }
    private static List<LutePools.Card<PaperCard>> independentCatalog(LuteTradeConfig cfg,LutePools.Settings settings,String edition){
        return switch(cfg.scope()){
            case ALL_SETS -> allAcquisitions();
            case TOURNAMENT_SETS -> LuteForgeCatalog.cards(settings.sets());
            case OWN_SET -> LuteForgeCatalog.cards(settings.sets().stream().filter(s->settings.ownSource(edition,s)).toList());
        };
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,LuteCollectionLimit.UNLIMITED);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,LuteForgeAcquisition.RoundBudget.single());
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,LuteTradeSafety.Context.NONE);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,context,LuteTradeSavings.Context.NONE);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context,LuteTradeSavings.Context savings){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,context,savings,LuteTradeStrategy.Context.NONE);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context,LuteTradeSavings.Context savings,
                     LuteTradeStrategy.Context strategy){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,context,savings,strategy,null);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context,LuteTradeSavings.Context savings,
                     LuteTradeStrategy.Context strategy,LuteOverflowTrade.Plan overflow){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,context,savings,strategy,overflow,false);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context,LuteTradeSavings.Context savings,
                     LuteTradeStrategy.Context strategy,LuteOverflowTrade.Plan overflow,boolean chainAllowed){
        return plan(cfg,settings,shared,protection,collections,rival,used,awardsBefore,round,rng,limit,budget,context,savings,strategy,overflow,chainAllowed,LuteTradeStyle.STRATEGIST);
    }
    static Move plan(LuteTradeConfig cfg,LutePools.Settings settings,LuteSharedSupply shared,
                     LuteReinforcementReserve.Budget protection,List<List<PaperCard>> collections,
                     LuteStartingEvent.Participant rival,int used,int awardsBefore,int round,Random rng,LuteCollectionLimit limit,
                     LuteForgeAcquisition.RoundBudget budget,LuteTradeSafety.Context context,LuteTradeSavings.Context savings,
                     LuteTradeStrategy.Context strategy,LuteOverflowTrade.Plan overflow,boolean chainAllowed,LuteTradeStyle style){
        int turnAllowance=budget.beginRival();
        if(!cfg.aiTrading()||!LuteTradeCards.permits(cfg,used)||rival.id()==0||!budget.screenAllowed())return null;
        int seat=rival.id();
        var owned=collections.get(seat);
        int preferred=settings.colors().locked(seat)?settings.colors().deckMask(seat):0;
        if(!settings.colors().locked(seat)||Integer.bitCount(preferred)>2){
            preferred=0;
            for(var p:rival.deck().getMain().toFlatList())if(LuteCollectionLimit.spell(p))preferred|=LuteColorPlan.colors(p);
            if(preferred==0)preferred=settings.colors().mask(seat);
        }
        final int palette=preferred;
        var main=rival.deck().getMain().toFlatList();
        boolean capRelief=overflow!=null&&overflow.excess()>0;
        if(capRelief&&(overflow.excess()!=limit.excess(owned)||!LuteOverflowTrade.unusedDrops(owned,main,overflow.drop())))return null;
        var baseline=capRelief?LuteOverflowTrade.minus(owned,overflow.drop()):owned;
        var safety=new LuteTradeSafety.Policy(context,baseline,main,palette,LuteDeckBuilder.nonlandTarget(settings.deckSize()));
        int safetyBlocked=0,roleBlocked=0,floorBlocked=0,unaffordableUp=0;
        int targetSpells=LuteDeckBuilder.nonlandTarget(settings.deckSize());
        var preservation=LuteTradePreservation.Policy.from(main,baseline,targetSpells,palette,safety,limit);
        var spares=new LuteTradeSparePolicy(owned,main,palette,targetSpells,context.lethal());
        int floor=spareFloor(targetSpells,safety);
        var unused=new ArrayList<>(owned);
        for(var p:rival.deck().getMain().toFlatList())if(!LuteTradeCards.basic(p)&&!unused.remove(p))
            throw new IllegalStateException("Rival main contains an unowned copy.");
        unused.removeIf(p->LuteTradeCards.basic(p)||LuteTradeCards.rarity(p)==null||!(capRelief&&overflow.drop().contains(p))&&!spares.eligible(p));
        unused.sort(Comparator.comparing((PaperCard p)->capRelief&&!overflow.drop().contains(p))
                .thenComparingDouble(p->LuteAiEvaluator.spareValue(p,palette))
                .thenComparing(PaperCard::getName).thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumber));
        if(capRelief){
            // Start with the specific planned physical copies, not every
            // matching printing. Then allow still-expendable off-color extras.
            var extras=new ArrayList<>(unused);
            var prioritized=new ArrayList<PaperCard>();
            for(var p:overflow.drop())if(extras.remove(p))prioritized.add(p);
            extras.removeIf(p->LuteColorPlan.fits(LuteColorPlan.colors(p),palette));
            prioritized.addAll(extras);unused=prioritized;
        }
        if(unused.isEmpty())return null;
        var proposals=new ArrayList<Proposal>();
        var options=new ArrayList<Option>();
        long started=System.nanoTime();

        boolean visible=shared!=null&&cfg.visibility()==LuteTradeConfig.ReserveVisibility.VISIBLE;
        // KNOWN is intentionally treated like HIDDEN until per-rival discovery
        // is modeled. Public catalog is independent of actual reserve state.
        var publicCatalog=visible?List.<LutePools.Card<PaperCard>>of():
                shared==null?independentCatalog(cfg,settings,rival.edition()):LuteForgeCatalog.cards(settings.sets());
        // This staged view is local to the current rival; other seats cannot
        // observe speculative releases. Restore it after every offer scan.
        var stock=shared==null?null:shared.available(collections);
        for(var direction:LuteTradeCards.Direction.values()){
            for(var r:LutePools.Rarity.values()){
                var target=direction.target(r);if(target==null)continue;
                var atRarity=unused.stream().filter(p->LuteTradeCards.rarity(p)==r).toList();
                if(atRarity.isEmpty())continue;
                // Exact color orders use the normal human cost. Random orders
                // (including upgrade/downgrade) use the normal random cost.
                for(boolean targeted:direction==LuteTradeCards.Direction.SAME?List.of(true,false):List.of(false)){
                    var costColor=targeted?LuteTradeCards.Color.COLORLESS:LuteTradeCards.Color.ANY;
                    int cost=cfg.cost(costColor,direction);
                    if(cost<=0||capRelief&&!overflow.reduces(cost,cfg.payout(direction)))continue;
                    boolean future=atRarity.size()<cost;
                    if(future&&direction==LuteTradeCards.Direction.UP)unaffordableUp++;
                    // Multi-card-short goals are planning only, never actual
                    // orders until the complete payment becomes affordable.
                    if(future&&(capRelief||!savings.canEarn(r)&&!chainAllowed))continue;
                    int size=Math.min(cost,atRarity.size());
                    var offer=List.copyOf(atRarity.subList(0,size));
                    long off=offer.stream().filter(p->!LuteColorPlan.fits(LuteColorPlan.colors(p),palette)).count();
                    // Compatible weak spares are eligible only after the role
                    // screen and the post-payment playable-buffer check.
                    if(capRelief&&!overflow.safeCurrency(offer,palette))continue;
                    if(direction==LuteTradeCards.Direction.DOWN&&future)continue;
                    List<PaperCard> remaining;
                    if(future){
                        var partial=new ArrayList<>(owned);
                        offer.forEach(partial::remove);
                        remaining=List.copyOf(partial);
                    }else remaining=LuteTradeCards.reduce(cfg,used,owned,offer,costColor,direction);
                    if(!LuteBattleRoyal.viable(settings,seat,remaining)||!capRelief&&limit.enabled()&&LuteCollectionLimit.count(remaining)+cfg.payout(direction)>limit.maximum())continue;
                    if(!capRelief&&off<size){
                        if(remaining.stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count()<floor){floorBlocked++;continue;}
                        if(!spares.keepsRoles(remaining)){roleBlocked++;continue;}
                    }
                    var eligibleCurrent=LuteTradeCards.currentEligibility(cfg,settings,rival.edition(),remaining,offer,LuteTradeCards.Color.ANY);
                    List<LutePools.Card<PaperCard>> candidates;
                    if(visible){
                        offer.forEach(stock::release);
                        try {
                            candidates=stock.ordinaryCandidates(target,protection).stream()
                                    .filter(c->eligibleCurrent.test(c.value())).toList();
                        } finally {offer.forEach(stock::take);}
                    }else{
                        candidates=publicCatalog.stream().filter(c->c.rarity()==target&&eligibleCurrent.test(c.value())).toList();
                    }
                    if(candidates.isEmpty())continue;
                    var colors=new ArrayList<LuteTradeCards.Color>();
                    if(targeted){
                        var masks=new TreeSet<Integer>();
                        for(var card:candidates){
                            int c=card.value().getRules().getColor().getColor()&31;
                            if((c&~palette)==0)masks.add(c);
                        }
                        for(int mask:masks){
                            colors.add(mask==0?LuteTradeCards.Color.COLORLESS:LuteTradeCards.Color.fromMask(mask));
                            if(mask>0 && mask<31 && masks.stream().anyMatch(x->x!=mask&&(x&mask)==mask))
                                colors.add(LuteTradeCards.Color.fromMask(mask,true));
                        }
                    }else colors.add(LuteTradeCards.Color.ANY);
                    for(var color:colors){
                        var eligible=candidates.stream().filter(c->color.matches(c.value())).toList();
                        if(eligible.size()<cfg.payout(direction))continue;

                        var assessment=capRelief?LuteOverflowTrade.assess(safety,baseline,
                                LuteOverflowTrade.minus(remaining,overflow.residual(offer,cost,cfg.payout(direction))),main)
                                :safety.assess(offer,eligible,cfg.payout(direction),visible);
                        if(assessment.blocked()){safetyBlocked++;continue;}
                        options.add(new Option(offer,remaining,eligible,color,direction,off,assessment.cost(),cost,future));
                    }
                }
            }
        }
        if(Boolean.getBoolean("lute.acquisition.metrics")&&context.active())System.out.printf(Locale.ROOT,
                "SAFETY SCAN seat=%d lethal=%s buffer=%d nextRound=%d recoveryDue=%s worst=%d deficit=%d blocked=%d options=%d%n",
                seat,context.lethal(),safety.before.spares(),context.nextRound(),context.recoveryDue(),safety.before.worstLoss(),safety.before.worstDeficit(),safetyBlocked,options.size());
        if(Boolean.getBoolean("lute.acquisition.metrics"))System.out.printf(Locale.ROOT,
                "SPARE SCAN seat=%d floor=%d eligible=%d floorBlocked=%d roleBlocked=%d unaffordableUp=%d options=%d%n",
                seat,floor,unused.size(),floorBlocked,roleBlocked,unaffordableUp,options.size());
        // Discard hypothetical goals for which there is no actual competing
        // order of the same offer rarity. Never send them to native probes.
        var affordable=EnumSet.noneOf(LutePools.Rarity.class);
        for(var o:options)if(!o.future())affordable.add(LuteTradeCards.rarity(o.offer().get(0)));
        if(affordable.isEmpty())return null;
        options.removeIf(o->o.future()&&!chainAllowed&&!affordable.contains(LuteTradeCards.rarity(o.offer().get(0))));
        var union=new LinkedHashSet<PaperCard>();
        for(var o:options)for(var c:o.candidates())union.add(c.value());
        // Independently preview target orders even when a tier currently has
        // no surplus currency. Use public catalog for hidden stock, and
        // exclude singleton-ineligible cards and known reserve copies only
        // when the reserve is visible.
        var goalCatalog=new EnumMap<LutePools.Rarity,List<LutePools.Card<PaperCard>>>(LutePools.Rarity.class);
        if(!capRelief&&(chainAllowed||!savings.earnable().isEmpty())){
            var names=new LuteAcquisitionRules.OwnedNames(settings,baseline);
            for(var tier:LutePools.Rarity.values()){
                var list=(visible?stock.ordinaryCandidates(tier,protection):publicCatalog).stream()
                        .filter(c->c.rarity()==tier&&!c.basicLand()&&LuteForgeCatalog.canPlay(c.value())
                                &&switch(cfg.scope()){case OWN_SET->settings.ownSource(rival.edition(),c.set());case TOURNAMENT_SETS->settings.sets().contains(c.set());case ALL_SETS->true;})
                        .filter(c->names.canReceive(c.value())).toList();
                goalCatalog.put(tier,list);for(var c:list)union.add(c.value());
            }
        }
        var screen=LuteForgeAcquisition.prepare(rival.deck().getMain().toFlatList(),palette,LuteDeckBuilder.nonlandTarget(settings.deckSize()),union,budget,baseline);
        if(screen==null)return null;
        // Use only cards already scored for ordinary/future legal orders.
        // No second full-catalog scan or native projection for strategy.
        boolean strategyActive=!capRelief&&strategy.active()&&LuteTradeStrategy.canDefer(safety.before);
        var alternatives=strategyActive?new LuteTradeStrategy.Alternatives(union,screen::value):null;
        var goals=new ArrayList<LuteTradeSavings.Goal>();
        var strategicGoals=new ArrayList<LuteTradeRoute.Goal>();
        var terminalGoals=new ArrayList<LuteTradeRoute.Goal>();
        var currencyCounts=new EnumMap<LutePools.Rarity,Integer>(LutePools.Rarity.class);
        for(var p:unused)currencyCounts.merge(LuteTradeCards.rarity(p),1,Integer::sum);
        for(var entry:goalCatalog.entrySet()){
            var tier=entry.getKey();var list=entry.getValue();
            for(int mask=0;mask<=31;mask++){
                if((mask&~palette)!=0)continue;
                var color=LuteTradeCards.Color.fromMask(mask);
                int cost=cfg.cost(color,LuteTradeCards.Direction.SAME);
                if(cost<=0)continue;
                var selected=list.stream().filter(c->color.matches(c.value())).toList();
                var odds=LuteForgeAcquisition.odds(selected,screen::value);
                if(odds.mean()>0){
                    var goal=new LuteTradeRoute.Goal(tier,cost,Math.max(0,odds.mean()-paymentCost(cost,0)));
                    strategicGoals.add(goal);terminalGoals.add(goal);
                }
            }
        }
        var portfolios=new IdentityHashMap<Option,LuteTradePortfolio.Forecast>();
        for(var o:options){
            var portfolio=LuteTradePortfolio.forecast(cfg,settings,rival.edition(),collections,shared,protection,o.remaining(),o.offer(),o.color(),o.direction(),o.candidates(),visible,screen::value,palette);
            portfolios.put(o,portfolio);
            var currency=LuteTradeCards.rarity(o.offer().get(0));
            var target=o.direction().target(currency);
            // Long-term goals use public Ante access only; never assume scarce
            // cards visible today will still be available in future windows.
            double accessBonus=strategyActive?new LuteReserveRace.Premium(LuteReserveRace.access(strategy,target),0).bonus(portfolio.mean()):0;
            double net=portfolio.mean()+accessBonus-paymentCost(o.fullCost(),o.offer().size()-o.off())-o.safetyCost();
            if(net>0&&o.direction()!=LuteTradeCards.Direction.DOWN){
                var goal=new LuteTradeRoute.Goal(currency,o.fullCost(),net);
                strategicGoals.add(goal);terminalGoals.add(goal);
                if(o.future()){
                    int missing=o.fullCost()-o.offer().size();
                    goals.add(new LuteTradeSavings.Goal(currency,o.direction().target(currency),o.color(),o.fullCost(),net,
                            Math.pow(savings.weight(currency),missing)));
                }
            }
        }
        // Backward propagation through tiers: a rare target may make
        // collecting uncommon currency worthwhile even if no uncommon is
        // immediately useful. Discount each hop and charge the full recipe.
        if(chainAllowed&&!capRelief){
            for(var tier:LutePools.Rarity.values()){
                var higher=LuteTradeCards.Direction.UP.target(tier);
                int cost=cfg.cost(LuteTradeCards.Color.ANY,LuteTradeCards.Direction.UP);
                if(higher==null||cost<=0)continue;
                var currentRoute=new LuteTradeRoute.Plan(currencyCounts,strategicGoals);
                var receipts=goalCatalog.getOrDefault(higher,List.of());
                double chance=LuteForgeAcquisition.odds(receipts,p->screen.value(p)<3&&spares.eligible(p)?1:0).chance();
                double value=.85*currentRoute.receive(higher,1)*chance-paymentCost(cost,0);
                if(value>0)strategicGoals.add(new LuteTradeRoute.Goal(tier,cost,value));
            }
        }
        var route=new LuteTradeRoute.Plan(currencyCounts,strategicGoals);
        var cashOdds=new EnumMap<LutePools.Rarity,Double>(LutePools.Rarity.class);
        for(var entry:goalCatalog.entrySet())
            cashOdds.put(entry.getKey(),LuteForgeAcquisition.odds(entry.getValue(),
                    p->screen.value(p)<3&&spares.eligible(p)?1:0).chance());
        var chain=new LuteTradeRoute.Chain(cfg.cost(LuteTradeCards.Color.ANY,LuteTradeCards.Direction.UP),cashOdds,terminalGoals);
        var beforeCurrency=chainAllowed&&!capRelief?spares.currency(unused,List.of(),floor):Map.<LutePools.Rarity,Integer>of();
        for(var o:options)if(!o.future()){
            var portfolio=portfolios.get(o);
            int cost=o.offer().size(),payout=cfg.payout(o.direction());
            double expected=portfolio.mean();
            var currency=LuteTradeCards.rarity(o.offer().get(0));
            double reservation=LuteTradeSavings.reservation(goals,currency,cost);
            var target=o.direction().target(currency);
            double bridge=0,currencyCost=0,survival=0;
            if(!capRelief){
                // Where a weak randomly received upgrade would fill a future
                // targeted order, give it discounted option value, not deck
                // gain. Do not double count cards already valued for play.
                if(o.direction()==LuteTradeCards.Direction.UP&&(chainAllowed||savings.canEarn(target))){
                    double spareChance=LuteForgeAcquisition.odds(o.candidates(),p->screen.value(p)<3&&spares.eligible(p)?1:0).chance();
                    var afterCurrency=spares.currency(unused,o.offer(),floor);
                    double reachable=chainAllowed?chain.receive(afterCurrency,target,3):0;
                    // Partial saving only when actual rewards may fill it. A
                    // completed currency path can have much more value than
                    // a fraction of a single order. Never credit both.
                    double partial=savings.canEarn(target)?.90*route.receive(target,1):0;
                    bridge=Math.min(32,Math.max(.90*reachable,partial))*spareChance;
                }
                // An off-color high-tier card can fund a useful later order.
                // Charge that forgone opportunity particularly on downgrades;
                // don't charge for completing the very targeted goal earned.
                if(o.direction()==LuteTradeCards.Direction.DOWN)currencyCost=.75*Math.min(32,route.sacrifice(currency,cost));
                else if(o.direction()==LuteTradeCards.Direction.UP)currencyCost=.10*Math.min(18,route.sacrifice(currency,cost));
                else if(chainAllowed&&LuteTradeCards.Direction.UP.target(currency)!=null){
                    var higher=LuteTradeCards.Direction.UP.target(currency);
                    var afterCurrency=spares.currency(unused,o.offer(),floor);
                    double lost=chain.best(beforeCurrency,higher,3)-chain.best(afterCurrency,higher,3);
                    currencyCost=.55*Math.min(24,Math.max(0,lost));
                }
                if(o.direction()==LuteTradeCards.Direction.DOWN&&safety.before!=null){
                    double buffer=Math.max(0,safety.before.spares());
                    double shortage=Math.max(0,Math.max(6,safety.before.worstLoss()+3)-buffer);
                    long playablePaid=o.offer().stream().filter(p->LuteColorPlan.playableSpell(p,palette)).count();
                    survival=Math.min(16,4*shortage)*Math.max(0,portfolio.playableMean()-playablePaid);
                    // Survival trumps speculative high-rarity goals.
                    currencyCost*=shortage>0?.25:1;
                }
            }
            if(!capRelief&&expected<=1e-6&&bridge<=0&&survival<=0)continue;
            var ante=strategyActive?alternatives.forOrder(strategy,target,expected):LuteTradeStrategy.Opportunity.NONE;
            double hold=LuteTradeStrategy.waitValue(reservation,ante,expected);
            var race=capRelief||stock==null?LuteReserveRace.Premium.NONE:LuteReserveRace.assess(
                    strategyActive?strategy:LuteTradeStrategy.Context.NONE,target,o.candidates(),visible,
                    screen::value,stock::remaining,p->LuteReserveRace.competition(settings.colors(),seat,collections.size(),LuteColorPlan.colors(p)));
            double preserveCost=capRelief?0:style.preservation(preservation.cost(o.offer(),payout,portfolio.playableMean(),visible));
            double priority=capRelief?expected+3*portfolio.chance()+overflow.bonus(cost,payout,o.direction(),o.color()!=LuteTradeCards.Color.ANY)
                    -2*overflow.extraSpend(cost,payout)-o.safetyCost()
                    :expected+race.bonus(expected)+3*portfolio.chance()+bridge+survival-paymentCost(cost,cost-o.off())-currencyCost-o.safetyCost()-hold-preserveCost;
            if(!capRelief)priority+=style.preference(expected,portfolio.chance(),race.bonus(expected),hold,cost-o.off());
            if(priority+hold>0)proposals.add(new Proposal(o.offer(),o.remaining(),o.candidates(),o.color(),o.direction(),priority,expected,o.safetyCost(),reservation,ante,portfolio.chance(),bridge,portfolio.chanceTwo(),currencyCost,survival,portfolio,race,preserveCost));
        }
        if(Boolean.getBoolean("lute.acquisition.trace"))for(var tier:LutePools.Rarity.values()){
            var g=route.goal(tier);if(g!=null)System.out.printf(Locale.ROOT,"ROUTE GOAL seat=%d rarity=%s spare=%d required=%d value=%.3f%n",seat,tier,route.count(tier),g.cost(),g.value());
        }
        if(Boolean.getBoolean("lute.acquisition.trace")&&!goals.isEmpty())for(var g:goals)
            System.out.printf(Locale.ROOT,"SAVINGS GOAL seat=%d currency=%s target=%s color=%s cost=%d net=%.3f reserve=%.3f%n",
                    seat,g.currency(),g.target(),g.color(),g.cost(),g.expectedNet(),g.value());
        if(Boolean.getBoolean("lute.acquisition.trace")&&strategy.active())
            System.out.printf(Locale.ROOT,"ANTE STRATEGY seat=%d mode=%s active=%s discounted=%d maxDiscount=%.3f%n",
                    seat,strategy.mode(),strategyActive,proposals.stream().filter(p->p.ante().cost(p.expected())>0).count(),
                    proposals.stream().mapToDouble(p->p.ante().cost(p.expected())).max().orElse(0));
        if(proposals.isEmpty())return null;
        double screenSecs=(System.nanoTime()-started)/1e9;
        // Fixed shortlist and common deterministic sandbox seeds. Never
        // advance the real draw RNG while ranking possible transactions.
        proposals.sort(Comparator.comparingDouble(Proposal::priority).reversed());
        var shortlist=LuteReserveRace.shortlist(proposals,LuteForgeAcquisition.SHORTLIST,!capRelief,
                p->p.direction()==LuteTradeCards.Direction.UP,Proposal::priority);
        if(Boolean.getBoolean("lute.acquisition.trace"))System.out.printf(Locale.ROOT,
                "RACE SHORTLIST seat=%d options=%d upgrades=%d shortlistedUp=%d diversity=%s%n",
                seat,proposals.size(),proposals.stream().filter(p->p.direction()==LuteTradeCards.Direction.UP&&p.priority()>0).count(),
                shortlist.stream().filter(p->p.direction()==LuteTradeCards.Direction.UP).count(),
                !shortlist.equals(proposals.stream().limit(LuteForgeAcquisition.SHORTLIST).toList()));
        var probe=new LuteForgeAcquisition.Probe(baseline,rival.edition(),settings.deckSize(),palette,budget,turnAllowance,screen.plan(),screen.activeQuality(),screen.activeScore());
        int n=shortlist.size();
        var observations=new ArrayList<List<LuteTradeForecast.StratumObservation>>();
        var strata=new ArrayList<List<LuteTradePortfolio.Stratum>>();
        for(var p:shortlist){observations.add(new ArrayList<>());strata.add(p.portfolio().strata());}
        var successful=new int[n];
        // Probe representative attractive and ordinary outcome groups,
        // assigning them their own probability mass. No lucky selected
        // sample may be treated as the entire random reserve.
        for(int i=0;i<3&&probe.usable();i++)for(int j=0;j<n&&probe.usable();j++){
            if(i>=strata.get(j).size())continue;
            var p=shortlist.get(j);var stratum=strata.get(j).get(i);
            var outcome=stratum.representative().cards();
            if(outcome.isEmpty()){
                observations.get(j).add(new LuteTradeForecast.StratumObservation(0,stratum.mean(),0,stratum.mass(),true));continue;
            }
            var projectedRemaining=p.remaining();
            var projectedOutcome=outcome;
            if(capRelief){
                var residual=overflow.residual(p.offer(),p.offer().size(),outcome.size());
                projectedRemaining=LuteOverflowTrade.minus(projectedRemaining,residual);
                int needed=Math.max(0,overflow.excess()-(p.offer().size()-outcome.size())-residual.size());
                projectedOutcome=outcome.subList(Math.min(needed,outcome.size()),outcome.size());
            }
            var gain=probe.project(projectedRemaining,projectedOutcome);
            if(!gain.available())continue;
            if(gain.utility()>LuteTradeForecast.EPS)successful[j]++;
            double signed=Math.min(120*cfg.payout(p.direction()),gain.utility());
            observations.get(j).add(new LuteTradeForecast.StratumObservation(stratum.representative().score(),stratum.mean(),signed,stratum.mass(),stratum.exact()));
        }
        Forecast best=null;
        boolean anyMeasured=observations.stream().anyMatch(x->!x.isEmpty());
        for(int j=0;j<n;j++){
            var p=shortlist.get(j);
            long onColor=p.offer().stream().filter(x->LuteColorPlan.fits(LuteColorPlan.colors(x),palette)).count();
            var calibration=LuteTradeForecast.portfolio(p.expected(),observations.get(j),anyMeasured,onColor==0);
            double estimated=calibration.gain();
            double hold=LuteTradeStrategy.waitValue(p.reservation(),p.ante(),Math.max(0,estimated));
            int payment=p.offer().size(),payout=cfg.payout(p.direction());
            // No-op native forecast is still preferable to a mandatory
            // discard if the real exchange safely reduces overflow. Charge
            // extra spend and keep negative native evidence when overpaying.
            double utility=capRelief?(overflow.extraSpend(payment,payout)==0?Math.max(0,estimated):estimated)
                    +overflow.bonus(payment,payout,p.direction(),p.color()!=LuteTradeCards.Color.ANY)
                    -2*overflow.extraSpend(payment,payout)-p.safetyCost()
                    :estimated+p.race().bonus(estimated)+(estimated>LuteTradeForecast.EPS?Math.min(estimated,2*p.chance()):0)
                    +(estimated>=-LuteTradeForecast.EPS?p.bridge()+p.survival():0)-paymentCost(payment,onColor)-p.currencyCost()-p.safetyCost()-hold-p.preservation();
            if(!capRelief)utility+=style.preference(estimated,p.chance(),p.race().bonus(estimated),hold,onColor);
            if(Boolean.getBoolean("lute.acquisition.trace"))
                System.out.printf(Locale.ROOT,"TRADE FORECAST seat=%d direction=%s color=%s prior=%.3f native=%.3f samplePrior=%.3f measured=%d positive=%d gain=%.3f utility=%.3f policy=%s%n",
                        seat,p.direction(),p.color(),p.expected(),calibration.nativeMean(),calibration.samplePrior(),observations.get(j).size(),
                        successful[j],estimated,utility,calibration.reason());
            if(Boolean.getBoolean("lute.acquisition.trace")&&!capRelief&&preservation.active())
                System.out.printf(Locale.ROOT,"PRESERVATION seat=%d direction=%s maturity=%.3f buffer=%d goal=%.2f cost=%.3f preCostUtility=%.3f utility=%.3f%n",seat,p.direction(),preservation.maturity(),preservation.buffer(),preservation.reserveGoal(),p.preservation(),utility+p.preservation(),utility);
            if(Boolean.getBoolean("lute.acquisition.trace"))System.out.printf(Locale.ROOT,
                    "RACE PREMIUM seat=%d direction=%s access=%.3f scarcity=%.3f bonus=%.3f%n",
                    seat,p.direction(),p.race().access(),p.race().scarcity(),p.race().bonus(estimated));
            if(capRelief&&overflow.extraSpend(payment,payout)>0&&estimated<=LuteTradeForecast.EPS)continue;
            var estimate=new Forecast(p,utility,successful[j],observations.get(j).size(),hold,p.ante().cost(Math.max(0,estimated)),calibration.reason());
            if(best==null||estimate.utility()>best.utility())best=estimate;
        }
        if(Boolean.getBoolean("lute.acquisition.metrics"))System.out.printf(Locale.ROOT,
                "ACQUISITION METRIC seat=%d candidates=%d options=%d shortlist=%d builds=%d screen=%.3fs decision=%.3fs%n",
                seat,union.size(),options.size(),Math.min(proposals.size(),LuteForgeAcquisition.SHORTLIST),probe.calls(),screenSecs,(System.nanoTime()-started)/1e9);
        if(best==null||best.utility()<=0){
            if(best!=null&&best.hold()>0&&best.utility()+best.hold()>0&&Boolean.getBoolean("lute.acquisition.trace"))
                System.out.printf(Locale.ROOT,"%s HOLD seat=%d currency=%s immediate=%.3f reserve=%.3f ante=%.3f%n",
                        best.anteCost()>best.proposal().reservation()?"ANTE STRATEGY":"SAVINGS",
                        seat,LuteTradeCards.rarity(best.proposal().offer().get(0)),best.utility()+best.hold(),best.proposal().reservation(),best.anteCost());
            return null;
        }
        var chosen=best.proposal();
        if(Boolean.getBoolean("lute.acquisition.trace"))System.out.printf(Locale.ROOT,
                "ACQUISITION PICK seat=%d direction=%s color=%s offered=%d payout=%d forecast=%.3f measured=%d safetyCost=%.3f anteCost=%.3f reserve=%.3f policy=%s%n",
                seat,chosen.direction(),chosen.color(),chosen.offer().size(),cfg.payout(chosen.direction()),best.utility(),best.measured(),chosen.safetyCost(),best.anteCost(),chosen.reservation(),best.reason());
        if(Boolean.getBoolean("lute.acquisition.trace"))System.out.printf(Locale.ROOT,"TRADE ODDS seat=%d round=%d positive=%.3f two=%.3f bridge=%.3f sacrifice=%.3f survival=%.3f%n",seat,round,chosen.chance(),chosen.chanceTwo(),chosen.bridge(),chosen.currencyCost(),chosen.survival());
        var remaining=new ArrayList<>(chosen.remaining());
        if(stock!=null)chosen.offer().forEach(stock::release);
        List<PaperCard> received;
        try{
            received=LuteTradeCards.chooseBundle(cfg,settings,rival.edition(),remaining,chosen.offer(),chosen.color(),chosen.direction(),chosen.candidates(),rng,stock,protection);
        }catch(IllegalArgumentException ex){return null;} // insufficient stock: no trade, no reroll
        // Off-color receipts are legal outcomes of random-color or printed
        // color draws. Keep them as owned spares, never reroll.
        remaining.addAll(received);
        Deck kept=new Deck(rival.deck());
        for(var p:chosen.offer())if(!kept.getOrCreate(DeckSection.Sideboard).remove(p))
            throw new IllegalStateException("Rival trade tried to spend a main-deck copy.");
        received.forEach(kept.getOrCreate(DeckSection.Sideboard)::add);
        List<PaperCard> discarded=List.of();
        if(capRelief){
            discarded=LuteOverflowTrade.finish(overflow,limit,remaining,chosen.offer(),received,kept,
                    LuteDeckBuilder.nonlandTarget(settings.deckSize()),settings.colors().deckMask(seat),
                    settings.colors().mask(seat),settings.deckSize(),safety,baseline);
            for(var p:discarded){
                if(!remaining.remove(p)||!kept.getOrCreate(DeckSection.Sideboard).remove(p))throw new IllegalStateException("Overflow trim must use owned spare copies");
            }
            if(limit.excess(remaining)!=0)throw new IllegalStateException("Overflow exchange did not settle cap");
            if(Boolean.getBoolean("lute.acquisition.trace"))
                System.out.printf("OVERFLOW TRADE seat=%d round=%d excess=%d relief=%d direction=%s offered=%d received=%d residual=%d%n",
                        seat,round,overflow.excess(),overflow.relief(chosen.offer().size(),received.size()),chosen.direction(),chosen.offer().size(),received.size(),discarded.size());
        }
        // Only compare deck quality AFTER committing to the single random draw.
        try{
            var rebuilt=LuteStartingEvent.aiDeck(seat,rival.edition(),remaining,settings.deckSize(),settings.colors());
            if(LutePracticeSession.ownershipProblem(remaining,rebuilt)==null
                    &&rebuilt.getMain().countAll()==settings.deckSize()
                    &&safety.keepsSafety(remaining,kept.getMain().toFlatList(),rebuilt.getMain().toFlatList())
                    &&LuteAiEvaluator.deckScore(rebuilt.getMain().toFlatList())>=LuteAiEvaluator.deckScore(kept.getMain().toFlatList())
                    &&LuteDeckNeeds.quality(rebuilt.getMain().toFlatList(),screen.plan())>=LuteDeckNeeds.quality(kept.getMain().toFlatList(),screen.plan())-1e-7)kept=rebuilt;
        }catch(RuntimeException ignored){/* preserve the valid prior main */}
        if(LutePracticeSession.ownershipProblem(remaining,kept)!=null)
            throw new IllegalStateException("Rival trade deck ownership mismatch.");
        if(stock!=null)discarded.forEach(stock::release);
        if(stock!=null&&protection!=null)protection.validate(stock);
        if(Boolean.getBoolean("lute.acquisition.trace")){
            var actual=kept.getMain().toFlatList();
            int added=0;
            var newlyAvailable=new HashMap<String,Integer>();
            for(var p:received)newlyAvailable.merge(LuteAcquisitionRules.name(p),1,Integer::sum);
            for(var e:newlyAvailable.entrySet()){
                long usedCopies=actual.stream().filter(p->LuteAcquisitionRules.name(p).equals(e.getKey())).count();
                long priorCopies=chosen.remaining().stream().filter(p->LuteAcquisitionRules.name(p).equals(e.getKey())).count();
                added+=(int)Math.min(e.getValue(),Math.max(0,usedCopies-priorCopies));
            }
            System.out.printf(Locale.ROOT,"TRADE REALIZED seat=%d round=%d policy=%s forecast=%.3f activeGain=%.3f coreGain=%.3f receipts=%d newMain=%d%n",
                    seat,round,best.reason(),best.utility(),LuteDeckNeeds.quality(actual,screen.plan())-screen.activeQuality(),
                    LuteAiEvaluator.deckScore(actual)-screen.activeScore(),received.size(),added);
        }
        return new Move(List.copyOf(remaining),kept,new LuteTradeCards.Trade(awardsBefore,chosen.offer(),received,chosen.color(),seat,round),discarded);
    }
}
