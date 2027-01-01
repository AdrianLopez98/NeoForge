package forge.neo.lute;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardType;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Adapts Forge's actual installed card database to the independent LUTE sampler. */
public final class LuteForgeCatalog {
    private LuteForgeCatalog() {}

    /** Any installed edition with ordinary playable nonbasic cards, including
     * Commander decks, supplemental releases and products without boosters.
     * LUTE deals cards directly; it does not require a booster template. */
    public static List<CardEdition> editions() {
        var playable = new HashSet<String>();
        for (var card : FModel.getMagicDb().getCommonCards().getAllCards())
            if (canPlay(card) && rarity(card.getRarity()) != null && !card.getRules().getType().isBasicLand())
                playable.add(card.getEdition());
        var out = new ArrayList<CardEdition>();
        for (var edition : FModel.getMagicDb().getEditions())
            if (edition != null && playable.contains(edition.getCode())) out.add(edition);
        out.sort(Comparator.comparing(CardEdition::getDate).reversed().thenComparing(CardEdition::getCode));
        return List.copyOf(out);
    }

    public static List<LutePools.Card<PaperCard>> cards(final List<String> setCodes) {
        final Set<String> requested = new HashSet<>(setCodes);
        final var db = FModel.getMagicDb().getCommonCards();
        final List<PaperCard> candidates = new ArrayList<>();
        for (final PaperCard card : db.getAllCards()) {
            if (requested.contains(card.getEdition()) && canPlay(card)) {
                candidates.add(card);
            }
        }
        // Stable input ordering makes the seeded pool reproducible within a
        // given version of the same card database, independent of hash order.
        candidates.sort(Comparator.comparing(PaperCard::getEdition)
                .thenComparing(PaperCard::getName)
                .thenComparing(PaperCard::getCollectorNumber)
                .thenComparingInt(PaperCard::getArtIndex));
        final List<LutePools.Card<PaperCard>> out = new ArrayList<>();
        for (PaperCard card : candidates) {
            final LutePools.Rarity rarity = rarity(card.getRarity());
            if (rarity != null) {
                out.add(new LutePools.Card<>(db.getNormalizedName(card.getName()),
                        card.getEdition(), rarity, card.getRules().getType().isBasicLand(), card,LuteColorPlan.colors(card),card.getRules().getType().isLand()));
            }
        }
        return List.copyOf(out);
    }

    static boolean canPlay(final PaperCard card) {
        if (card.getRules() == null || card.getName().startsWith("A-")
                || AscentPool.isAnte(card) || AscentPool.needsUnPieces(card)) {
            return false;
        }
        final CardType type = card.getRules().getType();
        // This is ordinary, no-ante 1v1 Limited, not a variant with an
        // auxiliary conspiracy, scheme, planar or attraction deck.
        return !type.isConspiracy() && !type.isVanguard() && !type.isScheme()
                && !type.isPlane() && !type.isPhenomenon() && !type.isDungeon()
                && !type.isAttraction() && !type.isContraption() && !type.isStickers();
    }

    /** Basic Land is Forge's separate printed rarity; count it as common only
     * when the optional basic-land exclusion is disabled. */
    static LutePools.Rarity rarity(final CardRarity rarity) {
        if (rarity == null) return null;
        return switch (rarity) {
            case MythicRare -> LutePools.Rarity.MYTHIC;
            case Rare -> LutePools.Rarity.RARE;
            case Uncommon -> LutePools.Rarity.UNCOMMON;
            case Common, BasicLand -> LutePools.Rarity.COMMON;
            default -> null;
        };
    }

    /** Distinct eligible names by rarity, for the set selector's validation. */
    public static Map<LutePools.Rarity, Integer> capacities(
            final List<LutePools.Card<PaperCard>> cards, final String set, final boolean excludeBasic) {
        final Map<LutePools.Rarity, Set<String>> names = new EnumMap<>(LutePools.Rarity.class);
        for (LutePools.Rarity rarity : LutePools.Rarity.values()) names.put(rarity, new HashSet<>());
        for (var card : cards) {
            if (card.set().equals(set) && !(excludeBasic && card.basicLand())) {
                names.get(card.rarity()).add(card.name());
            }
        }
        final Map<LutePools.Rarity, Integer> out = new EnumMap<>(LutePools.Rarity.class);
        names.forEach((r, n) -> out.put(r, n.size()));
        return Map.copyOf(out);
    }
}
