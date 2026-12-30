package forge.neo.quest;

import java.util.List;
import java.util.Locale;

import forge.gamemodes.quest.QuestController;
import forge.gamemodes.quest.data.QuestPreferences;
import forge.model.FModel;

/**
 * Desbloquear expansiones en una Quest con expansiones elegidas
 * ({@link NeoQuestUnlock}), sin ventana: el caso del que lo pidio (9th Edition y
 * Ravnica, y luego Guildpact). {@code run.cmd questunlockcheck}.
 */
public final class QuestUnlockCheck {

    private QuestUnlockCheck() {
    }

    private static final String NAME = "neo-check-desbloqueo";

    public static void run() {
        final QuestPreferences prefs = FModel.getQuestPreferences();
        final String current = prefs.getPref(QuestPreferences.QPref.CURRENT_QUEST);
        boolean ok = false;
        try {
            ok = runAll();
        } catch (final RuntimeException e) {
            System.out.println("  FALLO: " + e);
            e.printStackTrace(System.out);
        } finally {
            NeoQuest.delete(NAME);
            prefs.setPref(QuestPreferences.QPref.CURRENT_QUEST, current);
            prefs.save();
        }
        System.out.println();
        System.out.println(ok ? "  OK - desbloquear expansiones en la Quest"
                : "  FALLO - revisa el desbloqueo de expansiones");
    }

    private static boolean check(final boolean good, final String what) {
        System.out.println("  " + (good ? "[ok]  " : "[MAL] ") + what);
        return good;
    }

    private static boolean runAll() {
        boolean ok = true;
        NeoQuest.delete(NAME);
        final forge.neo.ascent.AscentPool pool = forge.neo.ascent.AscentPool.sets(java.util.Arrays.asList("9ED", "RAV"));
        NeoQuest.start(NAME, NeoQuest.Modalidad.ESTANDAR, NeoQuest.Dificultad.NORMAL,
                NeoQuest.colourStarter("neo-check-desbloqueo-mazo", forge.neo.ascent.AscentSeedDeck.NO_COLOURS, null),
                null, pool);
        final QuestController q = FModel.getQuest();
        ok &= check(NeoQuestUnlock.available(), "una Quest con expansiones elegidas desbloquea");
        ok &= check(NeoQuestUnlock.tokens() == 0, "sin victorias, ningun desbloqueo");
        final int per = NeoQuestUnlock.winsPerUnlock();
        ok &= check(NeoQuestUnlock.winsToNext() == per, "el siguiente, en " + per + " victorias");
        for (int i = 0; i < per; i++) {
            q.getAchievements().addWin();
        }
        ok &= check(NeoQuestUnlock.tokens() == 1, "con " + per + " victorias, un desbloqueo");
        final List<NeoQuestUnlock.Offer> offers = NeoQuestUnlock.offers();
        ok &= check(!offers.isEmpty(), "hay expansiones que ofrecer (" + offers.size() + ")");
        boolean hasGuildpact = false;
        for (final NeoQuestUnlock.Offer o : offers.subList(0, Math.min(8, offers.size()))) {
            System.out.printf(Locale.ROOT, "     %s %s: %d%n", o.edition.getCode(), o.edition.getName(), o.price);
            hasGuildpact |= "GPT".equals(o.edition.getCode());
        }
        ok &= check(hasGuildpact, "Guildpact sale entre las mas cercanas");
        ok &= check(offers.stream().noneMatch(o -> pool.codes().contains(o.edition.getCode())),
                "no ofrece las que ya tienes");
        NeoQuestUnlock.Offer gpt = null;
        for (final NeoQuestUnlock.Offer o : offers) {
            if ("GPT".equals(o.edition.getCode())) {
                gpt = o;
            }
        }
        if (gpt == null) {
            return false;
        }
        q.getAssets().setCredits(gpt.price - 1);
        ok &= check(NeoQuestUnlock.unlock(gpt) == null, "sin creditos no se desbloquea");
        q.getAssets().setCredits(gpt.price + 500);
        final NeoQuestUnlock.Result r = NeoQuestUnlock.unlock(gpt);
        ok &= check(r != null, "con creditos, se desbloquea");
        ok &= check(NeoQuest.credits() == 500, "y se cobra (" + NeoQuest.credits() + ")");
        ok &= check(NeoQuest.chosenSets().contains("GPT"), "Guildpact entra en las expansiones de la Quest");
        ok &= check(NeoQuestShop.editions().stream().anyMatch(e -> "GPT".equals(e.getCode())),
                "y la tienda ya vende sus sobres");
        ok &= check(r != null && r.packs.size() == 3, "tres sobres de regalo ("
                + (r == null ? 0 : r.packs.size()) + ")");
        ok &= check(NeoQuestUnlock.tokens() == 0 && NeoQuestUnlock.used() == 1, "gastado el desbloqueo");
        ok &= check(NeoQuestUnlock.unlock(gpt) == null, "no se desbloquea dos veces");
        NeoQuest.save();
        ok &= check(NeoQuest.load(NAME) && NeoQuest.chosenSets().contains("GPT"), "se guarda con la Quest");

        // Retirarlas y devolverlas (Discord, 30-12-2026).
        ok &= rotation(q);

        // Una Quest con todas las expansiones: nada que desbloquear.
        NeoQuest.delete(NAME);
        NeoQuest.start(NAME, NeoQuest.Modalidad.ESTANDAR, NeoQuest.Dificultad.NORMAL,
                NeoQuest.colourStarter("neo-check-desbloqueo-mazo", forge.neo.ascent.AscentSeedDeck.NO_COLOURS, null),
                null, null);
        ok &= check(!NeoQuestUnlock.available(), "con todas las expansiones, no sale");
        ok &= check(!NeoQuestRotation.available() && !NeoQuestRotation.due(), "ni nada que retirar");
        return ok;
    }

    private static boolean rotation(final QuestController old) {
        boolean ok = true;
        final forge.game.GameFormat f = NeoQuest.engine().getMainFormat();
        // Solo de Ravnica, y una de Ravnica que esta tambien en Novena.
        final forge.item.PaperCard only = FModel.getMagicDb().getCommonCards().getCard("Watery Grave", "RAV") != null
                ? FModel.getMagicDb().getCommonCards().getCard("Watery Grave", "RAV")
                : FModel.getMagicDb().getCommonCards().getCard("Lightning Helix", "RAV");
        NeoQuest.engine().getCards().addSingleCard(only, 4);
        final int cards = NeoQuest.collection().countAll();
        ok &= check(f.getFilterRules().test(only) && f.isSetLegal("RAV"), "antes, " + only.getName() + " vale");
        ok &= check(NeoQuestRotation.available() && NeoQuestRotation.options().size() == 3, "hay tres que retirar");
        ok &= check(NeoQuestRotation.problem(java.util.Set.of("9ED", "RAV", "GPT")) != null
                && !NeoQuestRotation.retire(java.util.Set.of("9ED", "RAV", "GPT")), "todas no");
        ok &= check(!NeoQuestRotation.due(), "la primera vez que se mira no pregunta nada");
        ok &= check(NeoQuestRotation.retire(java.util.Set.of("RAV")), "se retira Ravnica");
        ok &= check(!f.getFilterRules().test(only) && !f.isSetLegal("RAV"), "el filtro del motor ya no la deja (tienda, premios y rivales)");
        ok &= check(NeoQuestRotation.isOut(only), only.getName() + " no se juega");
        // Una reimpresa en otra que sigue se juega aunque la tuya sea de la retirada; y una ajena a todo, tambien.
        final forge.item.PaperCard bolt = FModel.getMagicDb().getCommonCards().getCard("Lightning Bolt", "M10");
        ok &= check(forge.neo.deck.SetRotation.isOut(bolt, java.util.Set.of("9ED"), java.util.Set.of("M10"))
                && !forge.neo.deck.SetRotation.isOut(bolt, java.util.Set.of("M11"), java.util.Set.of("M10"))
                && !forge.neo.deck.SetRotation.isOut(only, java.util.Set.of("9ED"), java.util.Set.of("M10")),
                "la reimpresa en otra que sigue no se pierde");
        ok &= check(NeoQuest.collection().countAll() == cards, "y no pierdes ninguna carta");
        ok &= check(NeoQuestUnlock.offers().stream().noneMatch(o -> o.edition.getCode().equals("RAV")),
                "no se vende como si estuviera sin desbloquear");
        ok &= check(NeoQuestShop.editions().stream().noneMatch(e -> "RAV".equals(e.getCode())), "la tienda no vende sus sobres");
        ok &= check(FModel.getQuest().getAssets().getShopList().toFlatList().stream().noneMatch(i -> i instanceof forge.item.PaperCard
                && NeoQuestRotation.isOut((forge.item.PaperCard) i)), "ni quedan cartas suyas a la venta");
        ok &= check(new QuestDeckContext().pool().stream().noneMatch(NeoQuestRotation::isOut), "el editor no las ofrece");
        final forge.deck.Deck auto = NeoQuest.buildStarterDeck("neo-check-desbloqueo-solo", null);
        ok &= check(auto == null || auto.getAllCardsInASinglePool().toFlatList().stream().noneMatch(NeoQuestRotation::isOut),
                "montar solo no las mete" + (auto == null ? " (no da para un mazo)" : ""));
        final forge.deck.Deck d = new forge.deck.Deck("con una retirada");
        d.getMain().add(only, 1);
        d.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Island"), 60);
        final String why = NeoQuest.problemWith(d);
        ok &= check(why != null && why.contains(forge.util.CardTranslation.getTranslatedName(only.getName())), "un mazo con una no vale: " + why);
        ok &= check(NeoQuest.load(NAME) && NeoQuestRotation.retired().equals(java.util.Set.of("RAV"))
                && !NeoQuest.chosenSets().contains("RAV"), "se guarda con la Quest");
        // Al subir de nivel, una vez.
        final Object tier = NeoQuest.tier();
        int guard = 0;
        while (NeoQuest.tier() == tier && guard++ < 500) {
            NeoQuest.engine().getAchievements().addWin();
        }
        ok &= check(NeoQuestRotation.due(), "los rivales suben a " + NeoQuest.tierLabel() + ": lo propone " + NeoQuestRotation.suggested());
        NeoQuestRotation.asked();
        ok &= check(!NeoQuestRotation.due() && NeoQuestRotation.retired().size() == 1, "una vez por subida");
        ok &= check(NeoQuestRotation.restore("RAV") && NeoQuestRotation.retired().isEmpty() && !NeoQuestRotation.isOut(only)
                && NeoQuest.engine().getMainFormat().getFilterRules().test(only), "y se devuelve cuando quieras");
        return ok;
    }
}
