package forge.neo.lute;

import forge.neo.NeoText;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * LUTE's deterministic, UI-independent starting-pool generator.
 * T is the integration layer's card type (e.g. a Forge PaperCard).
 * Names, rather than printings, determine singleton identity and sampling weight.
 */
public final class LutePools {
    public enum Rarity { MYTHIC, RARE, UNCOMMON, COMMON }
    public enum Distribution { HUMAN_CHOOSES, EVERYONE_RANDOM }

    public record Rule(int quantity, boolean singleton) {
        public Rule {
            if (quantity < 0) throw new IllegalArgumentException(NeoText.get("lute.negativeRarityQuantity"));
        }
    }

    public record Card<T>(String name, String set, Rarity rarity, boolean basicLand, T value, int colors, boolean land) {
        public Card(String name,String set,Rarity rarity,boolean basicLand,T value){
            this(name,set,rarity,basicLand,value,0,basicLand);
        }
        public Card {
            Objects.requireNonNull(name);
            Objects.requireNonNull(set);
            Objects.requireNonNull(rarity);
            Objects.requireNonNull(value);
            if(colors<0||colors>LuteColorPlan.ALL||basicLand&&!land)throw new IllegalArgumentException(NeoText.get("lute.invalidColorMetadata"));
            if (name.isBlank() || set.isBlank()) throw new IllegalArgumentException(NeoText.get("lute.missingCardIdentity"));
        }
    }

    public record Settings(List<String> sets, Distribution distribution, String humanSet,
                           Map<Rarity, Rule> rules, boolean excludeBasicLands, int deckSize, LuteColorPlan colors, Map<String,Integer> expansionQuantities, boolean completeExpansions, Map<String,Integer> boosterPacks, Map<String,Integer> startingQuantities) {
        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize,LuteColorPlan colors,Map<String,Integer> expansionQuantities,boolean completeExpansions,Map<String,Integer> boosterPacks){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,colors,expansionQuantities,completeExpansions,boosterPacks,Map.of());
        }
        /** V29 compatibility: selected sets used their entire configured quantity. */
        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize,LuteColorPlan colors,Map<String,Integer> expansionQuantities,boolean completeExpansions,Map<String,Integer> boosterPacks,java.util.Set<String> startingSets){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,colors,expansionQuantities,completeExpansions,boosterPacks,fullOpeningQuantities(expansionQuantities,startingSets));
        }
        private static Map<String,Integer> fullOpeningQuantities(Map<String,Integer> full,java.util.Set<String> sets){
            var out=new LinkedHashMap<String,Integer>();
            for(String s:sets){if(!full.containsKey(s))throw new IllegalArgumentException(NeoText.get("lute.unknownStartingExpansion")+s);out.put(s,full.get(s));}
            return out;
        }
        private static boolean validOpeningQuantities(Map<String,Integer> opening,Map<String,Integer> full){return opening.entrySet().stream().allMatch(e->e.getValue()>=1&&e.getValue()<=full.getOrDefault(e.getKey(),0));}
        public boolean restrictedOpening(){return !startingQuantities.isEmpty();}
        public boolean partialOpening(){return startingQuantities.entrySet().stream().anyMatch(e->!e.getValue().equals(expansionQuantities.get(e.getKey())));}
        public java.util.Set<String> startingSets(){return startingQuantities.keySet();}
        public int openingQuantity(String set){return restrictedOpening()?startingQuantities.getOrDefault(set,0):expansionQuantities.getOrDefault(set,0);}
        public int openingCopies(String set,int available){return restrictedOpening()?Math.min(available,openingQuantity(set)):available;}
        public boolean openingAllows(String set){return !restrictedOpening()||openingQuantity(set)>0;}
        public List<String> openingSets(){return sets.stream().filter(this::openingAllows).toList();}
        public List<String> openingLabels(){return openingSets().stream().map(s->mixedExpansions()?s+" ×"+openingQuantity(s):s).toList();}
        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize,LuteColorPlan colors,Map<String,Integer> expansionQuantities,boolean completeExpansions){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,colors,expansionQuantities,completeExpansions,Map.of());
        }
        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize,LuteColorPlan colors,Map<String,Integer> expansionQuantities){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,colors,expansionQuantities,false);
        }
        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize,LuteColorPlan colors){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,colors,Map.of());
        }
        public boolean sealed(){return !boosterPacks.isEmpty();}
        public boolean ownSource(String ownSet,String cardSet){return sealed()?sets.contains(cardSet):cardSet.equals(ownSet);}
        public int packCount(){return boosterPacks.values().stream().mapToInt(Integer::intValue).sum();}
        public boolean mixedExpansions(){return !expansionQuantities.isEmpty();}
        public List<String> expansionLabels(){return sets.stream().map(s->sealed()?s+" ×"+boosterPacks.get(s)+NeoText.get("lute.packs"):mixedExpansions()?s+" ×"+expansionQuantities.get(s):s).toList();}

        public Settings(List<String> sets,Distribution distribution,String humanSet,Map<Rarity,Rule> rules,boolean excludeBasicLands,int deckSize){
            this(sets,distribution,humanSet,rules,excludeBasicLands,deckSize,LuteColorPlan.NONE);
        }
        public Settings(List<String> sets, Distribution distribution, String humanSet,
                        Map<Rarity, Rule> rules, boolean excludeBasicLands) {
            this(sets,distribution,humanSet,rules,excludeBasicLands,40);
        }
        public Settings {
            Objects.requireNonNull(distribution);Objects.requireNonNull(colors);
            if (deckSize < 40 || deckSize > 100) throw new IllegalArgumentException(NeoText.get("lute.minimumMainDeckSizeMustBe40"));
            sets = List.copyOf(sets);
            rules = Map.copyOf(rules);
            expansionQuantities=Map.copyOf(expansionQuantities);
            boosterPacks=Map.copyOf(boosterPacks);
            startingQuantities=Map.copyOf(startingQuantities);
            if(!startingQuantities.isEmpty()){
                if(!completeExpansions||!sets.containsAll(startingQuantities.keySet())||!boosterPacks.isEmpty()
                        ||!validOpeningQuantities(startingQuantities,expansionQuantities))
                    throw new IllegalArgumentException(NeoText.get("lute.startingExpansionQuantitiesMustBePositiveAnd"));
                if(startingQuantities.equals(expansionQuantities))startingQuantities=Map.of();
            }
            if(!boosterPacks.isEmpty()){
                if(!boosterPacks.keySet().equals(new java.util.HashSet<>(sets))||boosterPacks.values().stream().anyMatch(n->n<1||n>LuteSealedPool.MAX_PACKS)||boosterPacks.values().stream().mapToInt(Integer::intValue).sum()>LuteSealedPool.MAX_PACKS||!expansionQuantities.isEmpty()||completeExpansions||!excludeBasicLands||colors.enabled()||distribution!=Distribution.EVERYONE_RANDOM||rules.values().stream().anyMatch(r->r.quantity()!=0||r.singleton()))
                    throw new IllegalArgumentException(NeoText.get("lute.sealedRequires1")+LuteSealedPool.MAX_PACKS+NeoText.get("lute.boostersPerPlayerIndependentUnrestrictedPoolsAnd"));
            }
            if(completeExpansions&&expansionQuantities.isEmpty())throw new IllegalArgumentException(NeoText.get("lute.completeExpansionStockRequiresExplicitQuantities"));
            if(!expansionQuantities.isEmpty()&&(!expansionQuantities.keySet().equals(new java.util.HashSet<>(sets))
                    ||expansionQuantities.values().stream().anyMatch(q->q<1||q>LuteExpansionInventory.MAX_QUANTITY)
                    ||distribution!=Distribution.EVERYONE_RANDOM||!excludeBasicLands))
                throw new IllegalArgumentException(NeoText.get("lute.explicitExpansionQuantitiesRequireSelectedSetShared"));
            if (sets.isEmpty() || sets.stream().anyMatch(String::isBlank)
                    || sets.stream().distinct().count() != sets.size()) {
                throw new IllegalArgumentException(NeoText.get("lute.selectOneOrMoreDistinctSets"));
            }
            if (sets.size() > 1 && distribution == Distribution.HUMAN_CHOOSES
                    && !sets.contains(humanSet)) {
                throw new IllegalArgumentException(NeoText.get("lute.humanSExpansionMustBeSelected"));
            }
            for (Rarity rarity : Rarity.values()) {
                if (!rules.containsKey(rarity)) throw new IllegalArgumentException(NeoText.get("lute.missingRule") + rarity);
            }
            if (boosterPacks.isEmpty() && rules.values().stream().noneMatch(r -> r.quantity() > 0)) {
                throw new IllegalArgumentException(NeoText.get("lute.poolCannotBeEmpty"));
            }
        }
    }

    public record Pool<T>(String set, List<Card<T>> cards) {
        public Pool {
            cards = List.copyOf(cards);
        }
    }

    private LutePools() {}

    /**
     * Generate each participant's independent pool. Validate every selectable
     * expansion before making any draws, so invalid random set configurations
     * cannot produce incomplete pools or fail only after the tournament starts.
     */
    public static <T> List<Pool<T>> generate(Settings settings, int players,
                                              List<Card<T>> catalog, Random rng) {
        Objects.requireNonNull(settings);
        Objects.requireNonNull(catalog);
        Objects.requireNonNull(rng);
        if (players < 2 || players > 32) throw new IllegalArgumentException(NeoText.get("lute.invalidPlayerCount2"));
        if(settings.sealed())throw new IllegalArgumentException(NeoText.get("lute.useTheActualForgeBoosterGeneratorFor"));
        if(settings.mixedExpansions())throw new IllegalArgumentException(NeoText.get("lute.explicitExpansionQuantitiesRequireASharedTournament"));
        if(settings.colors().enabled())return LuteColorAllocation.independent(settings,players,catalog,rng);
        final Map<String, Map<Rarity, Map<String, List<Card<T>>>>> index = new LinkedHashMap<>();
        for (String set : settings.sets()) {
            Map<Rarity, Map<String, List<Card<T>>>> buckets = new EnumMap<>(Rarity.class);
            for (Rarity rarity : Rarity.values()) buckets.put(rarity, new LinkedHashMap<>());
            index.put(set, buckets);
        }
        for (Card<T> card : catalog) {
            if (!index.containsKey(card.set()) || (settings.excludeBasicLands() && card.basicLand())) continue;
            index.get(card.set()).get(card.rarity()).computeIfAbsent(card.name(), k -> new ArrayList<>()).add(card);
        }
        for (String set : settings.sets()) {
            for (Rarity rarity : Rarity.values()) {
                Rule rule = settings.rules().get(rarity);
                int available = index.get(set).get(rarity).size();
                if (rule.quantity() > 0 && (available == 0 || (rule.singleton() && rule.quantity() > available))) {
                    throw new IllegalArgumentException(set + ": " + rarity + NeoText.get("lute.requests") + rule.quantity()
                            + NeoText.get("lute.butOnly") + available + NeoText.get("lute.uniqueEligibleNamesExist"));
                }
            }
        }
        List<Pool<T>> result = new ArrayList<>();
        for (int player = 0; player < players; player++) {
            String set;
            if (settings.sets().size() == 1) set = settings.sets().get(0);
            else if (player == 0 && settings.distribution() == Distribution.HUMAN_CHOOSES) set = settings.humanSet();
            else set = settings.sets().get(rng.nextInt(settings.sets().size()));
            List<Card<T>> cards = new ArrayList<>();
            for (Rarity rarity : Rarity.values()) {
                Rule rule = settings.rules().get(rarity);
                List<List<Card<T>>> names = new ArrayList<>(index.get(set).get(rarity).values());
                for (int i = 0; i < rule.quantity(); i++) {
                    int selected = rng.nextInt(names.size());
                    List<Card<T>> printings = rule.singleton() ? names.remove(selected) : names.get(selected);
                    cards.add(printings.get(rng.nextInt(printings.size())));
                }
            }
            result.add(new Pool<>(set, cards));
        }
        return List.copyOf(result);
    }
}
