package forge.neo.draft;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;

/**
 * {@code run.cmd dailydraftcheck}: el draft del dia ({@link DailyDraft}) y su imagen
 * ({@link DraftShare}). Que todas las expansiones de la lista abren sobres normales, que
 * no se repiten en una vuelta, que ningun ajuste del jugador cambia los sobres, el primer
 * intento, la racha y que en la imagen caben todas las cartas.
 */
public final class DailyDraftCheck {

    private static int passed;
    private static int failed;

    private DailyDraftCheck() {
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  OK   " : "  [MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    public static void run() {
        passed = 0;
        failed = 0;
        if (Boolean.getBoolean("neo.dailydraft.keep")) {
            // Deja jugado el de hoy (5-2), para capturar la pantalla y la imagen.
            final DraftRun run = DraftRun.of(draft(DailyDraft.today()));
            DraftCheck.autoBuildSaved(run);
            for (int i = 0; i < run.games(); i++) {
                run.record(i != 2 && i != 5);
            }
            run.makeCurrent();
            System.out.println("  se queda " + run.displayName() + " " + run.shownRecord());
            return;
        }
        final LocalDate day = LocalDate.of(2027, 1, 15);
        sets();
        calendar(day);
        sameForAll(day);
        attempts(day);
        picture();
        System.out.println();
        System.out.println("  " + passed + " bien, " + failed + " mal");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** Todas existen y abren tres sobres de catorce cartas o mas, de una en una. */
    private static void sets() {
        final List<String> all = List.of(DailyDraft.SETS.split(" "));
        check(new HashSet<>(all).size() == all.size(), all.size() + " expansiones, sin repetir");
        String bad = "";
        for (final String code : all) {
            final CardEdition e = FModel.getMagicDb().getEditions().get(code);
            final NeoDraft d = e == null ? null : DraftSeason.startDraft("set:" + code, 7L);
            if (d == null || d.currentCards().size() < 14 || CommanderDraft.isNative(e) || d.packs() != 3) {
                bad += " " + code + "(" + (e == null ? "no existe" : d == null ? "no se abre"
                        : d.currentCards().size() + " cartas, " + d.packs() + " sobres") + ")";
            }
        }
        check(bad.isEmpty(), "todas abren tres sobres de un draft normal" + bad);
    }

    private static void calendar(final LocalDate day) {
        final int n = DailyDraft.SETS.split(" ").length;
        final LocalDate lap = LocalDate.ofEpochDay(Math.floorDiv(day.toEpochDay(), n) * n);
        final Set<String> seen = new HashSet<>();
        final Set<Long> seeds = new HashSet<>();
        for (int i = 0; i < n; i++) {
            seen.add(DailyDraft.codeOf(lap.plusDays(i)));
            seeds.add(DailyDraft.seedOf(lap.plusDays(i)));
        }
        check(seen.size() == n && seeds.size() == n, "en " + n + " dias salen todas una vez, con otra semilla cada dia");
        final StringBuilder next = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            next.append(' ').append(DailyDraft.codeOf(day.plusDays(i)));
        }
        final StringBuilder again = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            again.append(' ').append(DailyDraft.codeOf(day.plusDays(i)));
        }
        check(next.toString().contentEquals(again), "la semana del " + day + ":" + next);
    }

    /** Con lo que cada uno tenga puesto, los mismos sobres y los mismos rivales. */
    private static void sameForAll(final LocalDate day) {
        final String base = DraftSeedCheck.fromCode("dia:" + day.toEpochDay(), 0);
        check(base.length() > 500 && base.equals(DraftSeedCheck.fromCode("dia:" + day.toEpochDay(), 0)),
                "el del mismo dia, dos veces: identico hasta los mazos de los rivales");
        final String other = DraftSeedCheck.fromCode("dia:" + (day.toEpochDay() + 1), 0);
        check(!base.equals(other), "el del dia siguiente es otro");

        // Las cartas excluidas del jugador: aqui, dos de las que salen en el primer sobre.
        final NeoDraft d = DailyDraft.start(day);
        final Set<String> hidden = new HashSet<>();
        for (final PaperCard c : d.currentCards()) {
            if (hidden.size() < 2 && !c.getRules().getType().isBasicLand()) {
                hidden.add(c.getName());
            }
        }
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();
        db.setHiddenCards(hidden);
        try {
            check(base.equals(DraftSeedCheck.fromCode("dia:" + day.toEpochDay(), 0)),
                    "con cartas excluidas en los ajustes, los mismos sobres " + hidden);
        } finally {
            db.setHiddenCards(Set.of());
        }

        final boolean was = forge.neo.custom.CustomEverywhere.isOn();
        final forge.neo.custom.CustomCard mine = new forge.neo.custom.CustomCard();
        mine.name = "Prueba del draft del dia";
        mine.cost = "1 R";
        mine.power = "2";
        mine.toughness = "2";
        try {
            forge.neo.custom.CustomCards.save(mine, null);
            forge.neo.custom.CustomEverywhere.set(true);
            check(forge.neo.custom.CustomEverywhere.active(), "(con una carta creada y «en todos lados»)");
            boolean same = true;
            for (int i = 0; i < 3; i++) {
                same &= base.equals(DraftSeedCheck.fromCode("dia:" + day.toEpochDay(), 0));
            }
            check(same, "las cartas creadas no entran en el draft del dia");
        } catch (final java.io.IOException e) {
            check(false, "no se ha podido guardar la carta de prueba: " + e);
        } finally {
            forge.neo.custom.CustomEverywhere.set(was);
            final forge.neo.custom.CustomCards.Entry e = forge.neo.custom.CustomCards.byName(mine.name);
            if (e != null) {
                forge.neo.custom.CustomCards.delete(e);
            }
        }
    }

    private static String draft(final LocalDate day) {
        final NeoDraft d = DailyDraft.start(day);
        while (!d.isDone()) {
            // La mejor de un color par de colores: que salga un mazo creible.
            d.pick(d.currentCards().stream().max(java.util.Comparator.comparingInt((PaperCard c) ->
                    (c.getRules().getColor().hasNoColorsExcept(forge.card.MagicColor.RED | forge.card.MagicColor.GREEN)
                            ? 200 : 0) + (DraftRank.of(c) == null ? 0 : DraftRank.of(c)))).get());
        }
        final String name = DailyDraft.eventName(day);
        d.save(name);
        return name;
    }

    private static void attempts(final LocalDate day) {
        final String key = NeoSettings.get("draftDaily", null);
        final String streak = NeoSettings.get("draftDaily.streak", null);
        NeoSettings.set("draftDaily", null);
        NeoSettings.set("draftDaily.streak", null);
        final java.util.List<String> made = new java.util.ArrayList<>();
        try {
            check(!DailyDraft.status(day).drafted && DailyDraft.streak(day) == 0, "sin jugar: ni hecho ni racha");
            made.add(draft(day));
            final DraftRun first = DraftRun.of(made.get(0));
            check(first.isDailyFirst() && day.equals(first.dailyDay()) && made.get(0).equals(DailyDraft.status(day).event)
                    && DailyDraft.status(day).result == null, "el primero cuenta: " + first.displayName());
            final boolean three = NeoSettings.bo3();
            NeoSettings.setBool(NeoSettings.DRAFT_BO3, true);
            check(first.gamesPerMatch(1) == 1, "siempre a una partida, aunque el jugador tenga puesto el mejor de 3");
            NeoSettings.setBool(NeoSettings.DRAFT_BO3, three);
            check(!first.canChangeArena(), "sin modo Arena: borraria el draft a la segunda derrota");
            check(!DraftShare.ready(first), "sin jugar no hay nada que compartir");
            made.add(draft(day));
            final DraftRun second = DraftRun.of(made.get(1));
            check(!second.isDailyFirst() && !made.get(1).equals(made.get(0))
                    && made.get(0).equals(DailyDraft.status(day).event), "el segundo no: " + second.displayName());

            final int games = first.games();
            for (int i = 0; i < games; i++) {
                first.record(i != 1);
            }
            final String result = (games - 1) + "-1";
            check(result.equals(DailyDraft.status(day).result) && result.equals(first.shownRecord()),
                    "al acabar la tanda, " + result);
            first.restart();
            first.record(false);
            check(result.equals(DraftRun.of(made.get(0)).shownRecord()) && result.equals(DailyDraft.status(day).result),
                    "repetir la tanda no lo cambia");
            first.discard();
            check(DailyDraft.status(day).drafted && DailyDraft.status(day).event == null
                    && result.equals(DailyDraft.status(day).result), "borrarlo no da otro primer intento");
            check(DraftRun.of(made.get(0)).dailyDay() == null, "y no deja nada suyo guardado");

            check(DailyDraft.streak(day) == 1 && DailyDraft.streak(day.plusDays(1)) == 1
                    && DailyDraft.streak(day.plusDays(2)) == 0, "racha de un dia; al saltarse uno se rompe");
            made.add(draft(day.plusDays(1)));
            check(DailyDraft.streak(day.plusDays(1)) == 2 && DailyDraft.bestStreak() == 2
                    && !DailyDraft.status(day).drafted, "dos dias seguidos: racha de 2, y es otro reto");
        } finally {
            for (final String name : made) {
                DraftRun.of(name).discard();
            }
            NeoSettings.set("draftDaily", key);
            NeoSettings.set("draftDaily.streak", streak);
            NeoSettings.save();
        }
    }

    /** Mazos de 40, 60 y uno todo del mismo coste: dentro de la imagen y sin perder ninguna. */
    private static void picture() {
        final NeoDraft d = DailyDraft.start(LocalDate.of(2027, 1, 15));
        while (!d.isDone()) {
            d.pick(d.currentCards().get(0));
        }
        for (final int size : new int[] {23, 45}) {
            final Deck deck = new Deck("prueba");
            int n = 0;
            for (final PaperCard c : d.picked()) {
                if (n < size && !c.getRules().getType().isBasicLand()) {
                    deck.getMain().add(c, 1);
                    n++;
                }
            }
            deck.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Island"), 17);
            fits(deck, n);
        }
        final Deck same = new Deck("prueba");
        same.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Lightning Bolt"), 30);
        fits(same, 30);
        fits(new Deck("vacio"), 0);
    }

    private static void fits(final Deck deck, final int spells) {
        final DraftShare s = DraftShare.of(deck, "Dominaria", "x", "5-2", null);
        boolean inside = true;
        for (final DraftShare.Slot slot : s.slots) {
            inside &= slot.x >= DraftShare.MARGIN - 1 && slot.x + slot.width <= DraftShare.WIDTH - DraftShare.MARGIN + 1
                    && slot.y >= DraftShare.TOP && slot.y + slot.width * 1.4 <= DraftShare.BOTTOM + 1;
        }
        int lands = 0;
        for (final DraftShare.Basics b : s.basics) {
            lands += b.count;
        }
        int basics = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            basics += e.getKey().getRules().getType().isBasicLand() ? e.getValue() : 0;
        }
        check(inside && s.slots.size() == spells && lands == basics, "imagen con " + spells + " cartas y " + lands
                + " tierras: dentro y sin perder ninguna (" + s.fileName() + ")");
    }
}
