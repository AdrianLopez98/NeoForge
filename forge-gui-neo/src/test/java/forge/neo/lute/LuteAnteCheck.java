package forge.neo.lute;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.util.*;
import static forge.neo.lute.LutePools.*;

final class LuteAnteCheck {
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("[LUTE ANTE OK] "+label);
    }
    private static void refuse(Runnable attempt,String label){
        try{attempt.run();}catch(IllegalArgumentException ex){check(true,label);return;}
        throw new AssertionError(label);
    }
    private static LuteRewardConfig config(Map<Rarity,Integer> chance,int qty){
        return new LuteRewardConfig(false,false,new LuteRewardPolicy.Recovery(1,0),
                LuteRewardConfig.Scope.TOURNAMENT_SETS,true,LuteRewardConfig.values(1,3,5,10),
                new LuteRewardPolicy.Victory(true,true,1,LuteRewardPolicy.DrawPrize.NONE),
                LuteRewardConfig.LootSource.MAIN_DECK,chance,LuteRewardConfig.values(qty,qty,qty,qty));
    }
    private static Deck build(List<PaperCard> main,List<PaperCard> reserve){
        var deck=new Deck("Ante check");
        deck.getMain().add(main);deck.getOrCreate(DeckSection.Sideboard).add(reserve);
        return deck;
    }
    static void run(Settings base,List<Card<PaperCard>> catalog){
        var settings=new Settings(base.sets(),Distribution.EVERYONE_RANDOM,base.sets().get(0),base.rules(),true,40);
        var stock=LuteSharedSupply.create(settings,2,catalog);
        var commons=stock.representatives().stream().filter(p->LuteTradeCards.rarity(p)==Rarity.COMMON&&!p.getRules().getType().isLand()).limit(6).toList();
        var rares=stock.representatives().stream().filter(p->LuteTradeCards.rarity(p)==Rarity.RARE&&!p.getRules().getType().isLand()).limit(3).toList();
        var basic=forge.model.FModel.getMagicDb().getCommonCards().getCard("Forest","FIN");
        if(basic==null)basic=forge.model.FModel.getMagicDb().getCommonCards().getCard("Forest");
        check(commons.size()==6&&rares.size()==3&&basic!=null,"real card fixture");
        PaperCard a=commons.get(0),b=commons.get(1),c=commons.get(2),d=commons.get(3),e=commons.get(4),f=commons.get(5);
        var played=build(List.of(a,b,basic),List.of(a,c,d));
        var loser=List.of(a,b,a,c,d);
        var winner=List.of(e);
        var snap=LuteAnte.freeze(loser,played);
        check(snap.main().equals(List.of(a,b))&&snap.reserve().equals(List.of(a,c,d)),"exact main/reserve multiset; free basics excluded");
        var common=config(LuteRewardConfig.values(0,0,0,100),4);
        var first=LuteAnte.select(common,settings,LuteAnte.Source.COLLECTION_FIRST,winner,snap,0,new Random(2));
        check(first.picks().size()==4&&first.picks().subList(0,3).stream().allMatch(p->p.zone()==LuteAnte.Zone.RESERVE)
                &&first.fromMain().size()==1,"collection priority spills into main only when required");
        var deck=LuteAnte.select(common,settings,LuteAnte.Source.DECK_FIRST,winner,snap,0,new Random(2));
        check(deck.picks().subList(0,2).stream().allMatch(p->p.zone()==LuteAnte.Zone.MAIN)&&deck.fromMain().size()==2,"deck priority spills into reserve");
        var only=LuteAnte.select(common,settings,LuteAnte.Source.DECK_ONLY,winner,snap,0,new Random(2));
        check(only.cards().size()==2&&only.fromMain().size()==2,"deck-only cannot touch reserve");
        var random=LuteAnte.select(common,settings,LuteAnte.Source.RANDOM,winner,snap,0,new Random(2));
        check(random.equals(LuteAnte.select(common,settings,LuteAnte.Source.RANDOM,winner,snap,0,new Random(2))),"seeded random repeatable");
        var protectedFloor=LuteAnte.select(common,settings,LuteAnte.Source.DECK_FIRST,winner,snap,4,new Random(2));
        check(protectedFloor.cards().size()==1,"ordinary Ante preserves configured nonland floor");
        check(LuteAnte.select(common,settings,LuteAnte.Source.DECK_FIRST,winner,snap,5,new Random(2)).isEmpty(),"no transfer of a spell at floor");
        check(LuteAnte.select(config(LuteRewardConfig.values(0,0,0,0),4),settings,LuteAnte.Source.RANDOM,winner,snap,0,new Random(2)).isEmpty(),"unassigned odds yield nothing");
        check(LuteAnte.select(config(LuteRewardConfig.values(100,0,0,0),4),settings,LuteAnte.Source.DECK_ONLY,winner,snap,0,new Random(2)).cards().size()==2,"missing rarity falls down, never up");
        var rareSnap=new LuteAnte.Snapshot(List.of(rares.get(0)), List.of(rares.get(1)));
        var rare=config(LuteRewardConfig.values(0,100,0,0),3);
        var rareLoot=LuteAnte.select(rare,settings,LuteAnte.Source.DECK_FIRST,List.of(rares.get(0)),rareSnap,0,new Random(2));
        check(rareLoot.cards().equals(List.of(rares.get(1))),"personal singleton filters by owned name before transfer");
        var choice=LuteAnte.choicePlan(common,settings,LuteAnte.Source.COLLECTION_FIRST,winner,snap,0,LuteColorPlan.ALL,new Random(2));
        check(choice.total()==4&&choice.rarity()==Rarity.COMMON,"choice keeps deterministic rarity and quantity");
        check(choice.options(List.of()).stream().allMatch(p->p.zone()==LuteAnte.Zone.RESERVE),"only unused cards offered first");
        var selected=new ArrayList<LuteAnte.Pick>();
        while(selected.size()<choice.total()){
            var options=choice.options(selected);selected.add(options.get(options.size()-1));
        }
        check(choice.confirm(selected).fromMain().size()==1,"exact priority payment with human choices");
        refuse(()->choice.confirm(selected.subList(0,3)),"partial Ante payment rejected");
        refuse(()->choice.confirm(List.of(new LuteAnte.Pick(b,LuteAnte.Zone.MAIN))),"cannot bypass collection priority");
        check(choice.confirm(choice.autoChoose().picks()).cards().size()==4,"AI ranked payment satisfies same restrictions");
        var floorChoice=LuteAnte.choicePlan(common,settings,LuteAnte.Source.DECK_FIRST,winner,snap,4,LuteColorPlan.ALL,new Random(2));
        check(floorChoice.total()==1&&floorChoice.autoChoose().cards().size()==1,"ordinary deck floor still enforced");
        var before=stock.available(List.of(loser,winner)).counts();
        var transfer=new LuteAnte.Transfer(List.of(new LuteAnte.Pick(a,LuteAnte.Zone.MAIN)));
        var owned=LuteAnte.apply(settings,snap,transfer,loser,winner,0);
        check(owned.loser().size()==4&&owned.winner().size()==2&&Collections.frequency(owned.loser(),a)==1
                &&owned.winner().contains(a),"one exact copy moves between owners");
        check(stock.available(List.of(owned.loser(),owned.winner())).counts().equals(before),"finite shared reserve unchanged by transfer");
        check(loser.size()==5&&winner.size()==1,"staging leaves originals unchanged");
        var updated=LuteAnte.removeFromBuild(played,transfer,true);
        check(!updated.getMain().contains(a)&&updated.get(DeckSection.Sideboard).contains(a),"active build honors main-origin copy");
        var alternate=LuteAnte.removeFromBuild(played,transfer,false);
        check(alternate.getMain().contains(a)&&!alternate.get(DeckSection.Sideboard).contains(a),"alternate builds preserve main if unused copy exists");
        var receiving=LuteAnte.addToBuild(build(List.of(e),List.of()),transfer);
        check(LutePracticeSession.ownershipProblem(owned.loser(),updated)==null
                &&LutePracticeSession.ownershipProblem(owned.loser(),alternate)==null
                &&LutePracticeSession.ownershipProblem(owned.winner(),receiving)==null,"all builds reconcile to the single owner ledger");
        refuse(()->LuteAnte.apply(settings,snap,transfer,List.of(a,b,c,d,f),winner,0),"stale loser inventory rejected");
        refuse(()->LuteAnte.apply(settings,snap,new LuteAnte.Transfer(List.of(new LuteAnte.Pick(c,LuteAnte.Zone.MAIN))),loser,winner,0),"forged provenance rejected");
        refuse(()->LuteAnte.apply(settings,snap,new LuteAnte.Transfer(List.of(new LuteAnte.Pick(b,LuteAnte.Zone.MAIN),new LuteAnte.Pick(b,LuteAnte.Zone.MAIN))),loser,winner,0),"double-spend rejected");
        refuse(()->LuteAnte.apply(settings,snap,transfer,loser,winner,5),"floor enforced even in direct transaction");
        refuse(()->LuteAnte.apply(settings,rareSnap,new LuteAnte.Transfer(List.of(new LuteAnte.Pick(rares.get(0),LuteAnte.Zone.MAIN))),rareSnap.owned(),List.of(rares.get(0)),0),"forged singleton transfer rejected");
        var match=new LuteTournament.Match(1,1,0,1);
        var result=LuteTournament.Result.forfeit(match,LuteMatchSeries.Outcome.FIRST);
        var victory=new LuteRewardPolicy.Victory(true,true,2,LuteRewardPolicy.DrawPrize.FULL_CHANCE);
        check(!LuteAnte.qualifies(victory,result,0,1)&&LuteAnte.qualifies(victory,result,0,2)&&!LuteAnte.qualifies(victory,result,1,2),"every X wins, winner only, forfeits don't bypass Ante");
        var draw=new LuteMatchSeries(LuteMatchSeries.Format.BO2);
        draw.game(LuteMatchSeries.Outcome.FIRST);draw.game(LuteMatchSeries.Outcome.SECOND);
        check(!LuteAnte.qualifies(victory,LuteTournament.Result.played(match,draw),0,2),"no Ante when nobody lost, even if draw loot enabled");
        System.out.println("LUTE ANTE TRANSACTION CHECK PASS");
    }
}
