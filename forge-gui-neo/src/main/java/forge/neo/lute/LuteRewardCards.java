package forge.neo.lute;

import forge.neo.NeoText;

import java.util.*;
import forge.item.PaperCard;
import static forge.neo.lute.LutePools.Rarity;

/** Card selection from the real database or the opponent's actual owned copies.
 * Rarity fallback is downwards only; ordinary loot never surrenders cards. */
public final class LuteRewardCards {
    private LuteRewardCards() {}
    public enum Kind { REINFORCEMENT, VICTORY_LOOT, DRAW_LOOT, ANTE }
    public record Award(LuteTournament.Match match,int player,Kind kind,List<PaperCard> cards,
                        LuteAnte.Snapshot anteSource,List<LuteAnte.Zone> zones) {
        public Award(LuteTournament.Match match,int player,Kind kind,List<PaperCard> cards){
            this(match,player,kind,cards,null,List.of());
        }
        public static Award ante(LuteTournament.Match match,int player,LuteAnte.Snapshot source,LuteAnte.Transfer transfer){
            return new Award(match,player,Kind.ANTE,transfer.cards(),source,transfer.picks().stream().map(LuteAnte.Pick::zone).toList());
        }
        public int loser(){return player==match.first()?match.second():match.first();}
        public boolean involves(int id){return player==id||kind==Kind.ANTE&&loser()==id;}
        public LuteAnte.Transfer transfer(){
            if(kind!=Kind.ANTE)throw new IllegalStateException(NeoText.get("lute.notAnte"));
            var picks=new ArrayList<LuteAnte.Pick>();
            for(int i=0;i<cards.size();i++)picks.add(new LuteAnte.Pick(cards.get(i),zones.get(i)));
            return new LuteAnte.Transfer(picks);
        }
        public Award {
            Objects.requireNonNull(match); Objects.requireNonNull(kind);
            cards = List.copyOf(cards); zones=List.copyOf(zones);
            if(kind==Kind.ANTE ? anteSource==null||zones.size()!=cards.size() : anteSource!=null||!zones.isEmpty())
                throw new IllegalArgumentException(NeoText.get("lute.invalidAnteProvenance"));
            if (cards.isEmpty() || player != match.first() && player != match.second()
                    || cards.stream().anyMatch(LuteRewardCards::basic)) throw new IllegalArgumentException(NeoText.get("lute.invalidReward"));
        }
    }
    private static boolean basic(PaperCard p) { return p.getRules().getType().isBasicLand(); }
    public static List<PaperCard> reinforcements(LuteRewardConfig cfg,LutePools.Settings start,
            String ownSet,List<PaperCard> owned,List<LutePools.Card<PaperCard>> catalog,Random rng) {
        return reinforcements(cfg,start,ownSet,owned,catalog,rng,LuteColorPlan.UNRESTRICTED);
    }
    /** Prefer playable nonlands within the requested colors, without changing rarity quotas or singleton rules. */
    public static List<PaperCard> reinforcements(LuteRewardConfig cfg,LutePools.Settings start,
            String ownSet,List<PaperCard> owned,List<LutePools.Card<PaperCard>> catalog,Random rng,int preferredMask) {
        List<PaperCard> added = new ArrayList<>();
        var index = new LuteAcquisitionRules.OwnedNames(start,owned);
        if(cfg.boosterRecovery()){
            for(var entry:new TreeMap<>(cfg.reinforcementPacks()).entrySet())for(int i=0;i<entry.getValue();i++)
                for(var card:LuteSealedPool.recoveryPack(entry.getKey()))if(index.canReceive(card)){added.add(card);index.add(card);}
            return List.copyOf(added);
        }
        for (Rarity r : Rarity.values()) {
            // Uniform by name rather than number of alternate printing artworks.
            Map<String,List<PaperCard>> bucket = new LinkedHashMap<>();
            for (var c : catalog) {
                if (c.rarity() != r || c.basicLand() || !cfg.reinforcementSetAllowed(start,ownSet,c.set())) continue;
                if (!index.canReceive(c.value())) continue;
                bucket.computeIfAbsent(LuteAcquisitionRules.name(c.value()), k -> new ArrayList<>()).add(c.value());
            }
            List<String> options = new ArrayList<>(bucket.keySet());
            Map<String,List<PaperCard>> preferred = new LinkedHashMap<>();
            if(preferredMask!=LuteColorPlan.UNRESTRICTED)bucket.forEach((name,printings)->{
                var playable=printings.stream().filter(p->LuteColorPlan.playableSpell(p,preferredMask)).toList();
                if(!playable.isEmpty())preferred.put(name,playable);
            });
            List<String> preferredNames=new ArrayList<>(preferred.keySet());
            for (int i=0;i<cfg.reinforcementAmounts().get(r) && !options.isEmpty();i++) {
                boolean usePreferred=!preferredNames.isEmpty();
                var names=usePreferred?preferredNames:options;
                String chosen=names.get(rng.nextInt(names.size()));
                var printings=(usePreferred?preferred:bucket).get(chosen);
                PaperCard card=printings.get(rng.nextInt(printings.size()));
                added.add(card); index.add(card);
                if(start.rules().get(r).singleton()){options.remove(chosen);preferredNames.remove(chosen);}
            }
        }
        return List.copyOf(added);
    }

    public static List<PaperCard> loot(LuteRewardConfig cfg,LutePools.Settings start,
            List<PaperCard> owned,List<PaperCard> opponentCards,Random rng) {
        int roll = rng.nextInt(100);
        Rarity selected = null;
        for (var r : Rarity.values()) {
            roll -= cfg.lootChance().get(r);
            if (roll < 0) { selected = r; break; }
        }
        if (selected == null) return List.of(); // Unallocated probability means no prize.
        var index = new LuteAcquisitionRules.OwnedNames(start,owned);
        for (var r : Rarity.values()) {
            if (r.ordinal() < selected.ordinal()) continue;
            int qty = cfg.lootAmounts().get(r);
            if (qty == 0) return List.of();
            List<PaperCard> eligible = new ArrayList<>();
            for (PaperCard p : opponentCards)
                if (!basic(p) && LuteForgeCatalog.rarity(p.getRarity()) == r
                        && index.canReceive(p)) eligible.add(p);
            if (eligible.isEmpty()) continue;
            List<PaperCard> added = new ArrayList<>();
            while (added.size() < qty && !eligible.isEmpty()) {
                PaperCard chosen = eligible.remove(rng.nextInt(eligible.size()));
                added.add(chosen); index.add(chosen);
                eligible.removeIf(p -> !index.canReceive(p));
            }
            return List.copyOf(added);
        }
        return List.of();
    }
}
