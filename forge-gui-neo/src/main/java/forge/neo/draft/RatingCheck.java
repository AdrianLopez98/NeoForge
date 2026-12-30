package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import forge.StaticData;
import forge.item.PaperCard;
import forge.item.SealedTemplate;
import forge.item.generation.UnOpenedProduct;
import forge.neo.NeoSettings;

/**
 * <b>Las notas de 17Lands</b> — {@code run.cmd ratingcheck}: que en sobres DE
 * VERDAD de cada expansion casi todas las cartas tienen la suya (nombres con
 * acentos, dobles, laminas de regalo), y que el ajuste solo cambia lo que se ve.
 */
public final class RatingCheck {

    private static final int PACKS = 40;

    private RatingCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        check(Ratings17Lands.sets().size() >= 37, Ratings17Lands.sets().size() + " expansiones con notas de 17Lands");
        final List<String> low = new ArrayList<>();
        final TreeSet<String> sets = new TreeSet<>(Ratings17Lands.sets());
        sets.add("SPM"); // las mismas cartas que OM1
        for (final String set : sets) {
            final SealedTemplate t = StaticData.instance().getBoosters().get(set);
            if (t == null) {
                low.add(set + " sin sobre");
                continue;
            }
            int all = 0;
            int with = 0;
            final Map<String, Integer> miss = new TreeMap<>();
            for (int i = 0; i < PACKS; i++) {
                for (final PaperCard c : new UnOpenedProduct(t).get()) {
                    if (c.getRules().getType().isBasicLand()) {
                        continue;
                    }
                    all++;
                    if (Ratings17Lands.of(c) != null) {
                        with++;
                    } else {
                        miss.merge(c.getName() + " " + c.getEdition(), 1, Integer::sum);
                    }
                }
            }
            final double pct = all == 0 ? 0 : 100.0 * with / all;
            System.out.printf("  %s %.1f%% de %d  %s%n", set, pct, all,
                    new ArrayList<>(miss.entrySet()).subList(0, Math.min(6, miss.size())));
            if (pct < 90) {
                low.add(String.format("%s %.0f%%", set, pct));
            }
        }
        check(low.isEmpty(), "en todas, 9 de cada 10 cartas de un sobre llevan su nota " + low);

        final int before = NeoSettings.getInt(NeoSettings.DRAFT_RATINGS_17L, 0);
        try {
            final PaperCard c = StaticData.instance().getCommonCards().getCard("Siege Rhino", "KTK");
            final PaperCard old = StaticData.instance().getCommonCards().getCard("Shivan Dragon", "M10");
            NeoSettings.setInt(NeoSettings.DRAFT_RATINGS_17L, 0);
            final Integer forge = DraftRank.of(c);
            check(forge != null && forge.equals(DraftRank.shown(c)), "apagado, se ve la de Forge: " + forge);
            NeoSettings.setInt(NeoSettings.DRAFT_RATINGS_17L, 1);
            check(Ratings17Lands.of(c).equals(DraftRank.shown(c)) && !forge.equals(DraftRank.shown(c)),
                    "encendido, la de 17Lands: " + DraftRank.shown(c));
            check(forge.equals(DraftRank.of(c)), "y las cuentas siguen con la de Forge");
            check(Ratings17Lands.of(old) == null && DraftRank.of(old) != null
                    && DraftRank.of(old).equals(DraftRank.shown(old)), "sin dato de 17Lands, la de Forge: " + DraftRank.shown(old));
        } finally {
            NeoSettings.setInt(NeoSettings.DRAFT_RATINGS_17L, before);
        }
        System.out.println();
        System.out.println(passed + " bien, " + failed + " mal");
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobaciones en rojo");
        }
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  OK - " : "  [MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
