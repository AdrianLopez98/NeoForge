package forge.neo.quest;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import forge.deck.Deck;
import forge.gamemodes.quest.data.QuestPreferences;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;

/**
 * Empezar una Quest abriendo sobres ({@link QuestSealedStart}), sin ventana:
 * que el mazo sea jugable y que TODO lo abierto, ni mas ni menos, acabe en la
 * coleccion, tambien al volver a cargarla. {@code run.cmd questsealedcheck}.
 */
public final class QuestSealedCheck {

    private static final String NAME = "neo-check-sellado";

    private static int passed;
    private static int failed;

    private QuestSealedCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        final QuestPreferences prefs = FModel.getQuestPreferences();
        final String current = prefs.getPref(QuestPreferences.QPref.CURRENT_QUEST);
        try {
            one("todas las cartas", null, AscentPool.ALL);
            one("una expansion", null, AscentPool.sets(List.of("ZEN")));
            one("un bloque", null, AscentPool.sets(List.of("ZEN", "WWK", "ROE")));
            one("sobres pequenyos", null, AscentPool.sets(List.of("ARN", "ATQ", "LEG", "DRK")));
            one("un tramo de anyos", null, AscentPool.range("LEA", "8ED"));
            one("un mundo", "Shandalar", AscentPool.ALL);
            // Que salga siempre: es lo primero que se ve de la Quest.
            int good = 0;
            for (int i = 0; i < 12; i++) {
                good += QuestSealedStart.open(null, AscentPool.ALL) == null ? 0 : 1;
            }
            check("al azar, 12 de 12 dan un mazo jugable (" + good + ")", good == 12);
        } finally {
            NeoQuest.delete(NAME);
            prefs.setPref(QuestPreferences.QPref.CURRENT_QUEST, current);
            prefs.save();
        }
        System.out.printf(java.util.Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de empezar con sobres han fallado");
        }
    }

    private static void one(final String what, final String world, final AscentPool pool) {
        System.out.println("  " + what + " | " + QuestSealedStart.describe(world, pool));
        NeoQuest.delete(NAME);
        final QuestSealedStart opened = QuestSealedStart.open(world, pool);
        check("salen los sobres y un mazo", opened != null);
        if (opened == null) {
            return;
        }
        final Map<String, Integer> packs = count(opened.getCards());
        final Deck built = opened.getDeck();
        System.out.println("    " + opened.openedTitle() + " | " + opened.getCards().size() + " cartas, mazo de "
                + built.getMain().countAll());
        NeoQuest.startSealed(NAME, NeoQuest.Dificultad.NORMAL, opened, world, pool);
        final Deck mine = NeoQuest.currentDeck();
        check("el mazo queda elegido y entero", mine != null
                && mine.getMain().countAll() == built.getMain().countAll() && mine.getMain().countAll() >= 40);
        check("y es legal", mine != null
                && forge.game.GameType.Quest.getDeckFormat().getDeckConformanceProblem(mine) == null);
        check("tienes todo lo de los sobres, y nada mas", same(packs, count(NeoQuest.collection().toFlatList())));
        check("no falta ninguna carta del mazo", NeoQuest.missingCards(mine).isEmpty());
        check("al volver a cargarla sigue igual", NeoQuest.load(NAME)
                && same(packs, count(NeoQuest.collection().toFlatList())) && NeoQuest.currentDeck() != null);
    }

    /** Las basicas no cuentan: el mazo trae las suyas, y Forge regala nevadas y Wastes en toda Quest. */
    private static boolean same(final Map<String, Integer> packs, final Map<String, Integer> have) {
        if (packs.equals(have)) {
            return true;
        }
        final Map<String, Integer> lost = new TreeMap<>(packs);
        lost.entrySet().removeIf(e -> e.getValue().equals(have.get(e.getKey())));
        final Map<String, Integer> extra = new TreeMap<>(have);
        extra.entrySet().removeIf(e -> e.getValue().equals(packs.get(e.getKey())));
        System.out.println("    en los sobres: " + lost + " | en la coleccion: " + extra);
        return false;
    }

    private static Map<String, Integer> count(final List<PaperCard> cards) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final PaperCard c : cards) {
            if (!c.getRules().getType().isBasicLand()) {
                out.merge(c.getName() + "|" + c.getEdition(), 1, Integer::sum);
            }
        }
        return out;
    }

    private static void check(final String what, final boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "    [ok ] " : "    [MAL] ") + what);
    }
}
