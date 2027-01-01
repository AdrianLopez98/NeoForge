package forge.neo.lute;

import forge.item.PaperCard;
import forge.model.FModel;
import java.util.*;

/** Event-wide duplicate policy for all NEW acquisitions. A card is identified
 * by normalized name, not expansion, collector number, art or foil state.
 * Basic lands are never acquisition currency or prizes. */
final class LuteAcquisitionRules {
    private LuteAcquisitionRules() {}
    /** Recordados: Forge los busca en un arbol sin mayusculas, y elegir una apuesta pregunta por miles. */
    private static final Map<String,String> NAMES=new java.util.concurrent.ConcurrentHashMap<>();
    static String name(PaperCard card) {
        return NAMES.computeIfAbsent(card.getName(),FModel.getMagicDb().getCommonCards()::getNormalizedName);
    }

    static final class OwnedNames {
        private final LutePools.Settings settings;
        private final Set<String> all=new HashSet<>(), protectedNames=new HashSet<>();
        OwnedNames(LutePools.Settings settings,List<PaperCard> owned) {
            this.settings=settings;
            owned.forEach(this::add);
        }
        private boolean singleton(PaperCard p) {
            var rarity=LuteForgeCatalog.rarity(p.getRarity());
            return rarity!=null&&settings.rules().get(rarity).singleton();
        }
        boolean canReceive(PaperCard p) {
            return canReceive(p,false);
        }
        boolean canReceive(PaperCard p,boolean forceUnique) {
            if(p.getRules().getType().isBasicLand())return false;
            String key=name(p);
            // A reprint rising or falling in rarity cannot evade either the
            // already-owned singleton printing or the incoming singleton rule.
            return !protectedNames.contains(key)&&(!(forceUnique||singleton(p))||!all.contains(key));
        }
        void add(PaperCard p) {
            if(p.getRules().getType().isBasicLand())return;
            String key=name(p); all.add(key);
            if(singleton(p))protectedNames.add(key);
        }
    }
}
