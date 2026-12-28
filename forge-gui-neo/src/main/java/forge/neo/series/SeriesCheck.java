package forge.neo.series;

import java.util.ArrayList;
import java.util.List;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.draft.LimitedAutoBuild;

/**
 * <b>La serie expansion a expansion, sin ventana</b> ({@link SetSeries}): una
 * entera de tres rondas desde la primera de Magic, ganando y perdiendo, con lo
 * que se guarda releido del disco; y una larga con cajas enteras, para que el
 * rival siga montando su mazo en un momento cuando ya tiene miles de cartas.
 *
 * <p>{@code run.cmd seriescheck}
 */
public final class SeriesCheck {

    /** La que hacia reventar al montador de Forge, a ratos: unas cuantas veces mas. */
    private static final int EXTRA_ANTIQUITIES = 30;

    private static int passed;
    private static int failed;

    private SeriesCheck() {
    }

    private static void check(final boolean ok, final String what) {
        System.out.println("  " + (ok ? "[OK ] " : "[MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }

    public static void run() {
        final String index = NeoSettings.get("series", null);
        final String made = NeoSettings.get("series.made", null);
        final List<SetSeries> mine = new ArrayList<>();
        try {
            order();
            mine.add(whole());
            mine.add(losing());
            mine.add(big());
        } finally {
            for (final SetSeries s : mine) {
                if (s != null) {
                    s.delete();
                }
            }
            NeoSettings.set("series.made", made);
            NeoSettings.save();
        }
        check(java.util.Objects.equals(index, NeoSettings.get("series", null)), "no deja nada suyo guardado");
        System.out.printf(java.util.Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            System.out.println("  FALLO");
        }
    }

    private static void order() {
        final List<CardEdition> all = SetSeries.chronology();
        boolean sorted = true;
        final List<String> empty = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            sorted &= i == 0 || !all.get(i).getDate().before(all.get(i - 1).getDate());
        }
        check(sorted && all.size() > 80, all.size() + " expansiones en el orden en que salieron, de "
                + all.get(0).getName() + " a " + all.get(all.size() - 1).getName());
        for (final CardEdition e : all) {
            if (forge.neo.draft.NeoSealed.openBoosters(e, 1).size() < 5) {
                empty.add(e.getCode());
            }
        }
        check(empty.isEmpty(), "de todas se abre un sobre" + (empty.isEmpty() ? "" : " " + empty));
        // Empezar por cualquiera, con lo minimo (6 sobres): siempre sale mazo.
        final List<String> bad = new ArrayList<>();
        for (int i = 0; i < all.size() + EXTRA_ANTIQUITIES; i++) {
            final CardEdition e = i < all.size() ? all.get(i) : FModel.getMagicDb().getEditions().get("ATQ");
            final List<PaperCard> pool = new ArrayList<>(forge.neo.draft.NeoSealed.openBoosters(e, 6));
            pool.removeIf(forge.neo.deck.DeckEditor::isFreeBasic);
            final forge.deck.CardPool main = LimitedAutoBuild.build(pool, null);
            if (main == null || main.countAll() != 40 || main.countAll(c -> c.getRules().getType().isLand()) < 12) {
                bad.add(e.getCode() + ":" + (main == null ? "nada" : main.countAll()));
            }
        }
        check(bad.isEmpty(), "con seis sobres de cualquiera sale un mazo" + (bad.isEmpty() ? "" : ", y no con " + bad));
    }

    /** Tres rondas ganadas: la coleccion crece, el premio llega y todo sigue ahi al releerlo. */
    private static SetSeries whole() {
        final SetSeries s = SetSeries.create(SetSeries.chronology().get(0), 3, 12, SetSeries.Rival.NORMAL, true);
        check(s != null && s.total() == 3 && s.step() == SetSeries.Step.OPEN, "una serie de tres: " + s);
        int had = 0;
        for (int r = 0; r < 3; r++) {
            final List<PaperCard> got = s.open();
            check(!got.isEmpty() && s.collectionSize() == had + got.size(),
                    "ronda " + (r + 1) + " (" + s.edition().getName() + "): " + got.size() + " cartas, y ya son " + s.collectionSize());
            check(s.open().isEmpty(), "los sobres de una ronda se abren una vez");
            check(s.deckProblem() != null || r > 0, "sin montar mazo no se juega");
            check(s.autoBuild() && s.deckProblem() == null, "montar solo: " + s.deck().getMain().countAll() + " cartas");
            check(s.collectionSize() == had + got.size(), "montar el mazo no pierde ni inventa cartas");
            legal(s, "el rival");
            check(s.record(true).isEmpty() && s.step() == SetSeries.Step.PRIZE, "ganada: toca elegir carta");
            final List<PaperCard> prizes = s.prizes();
            final int before = s.collectionSize();
            s.takePrize(prizes.get(0));
            check(s.collectionSize() == before + 1 && s.prize(r).equals(prizes.get(0).getName()),
                    "de premio, " + s.prize(r) + " (de " + prizes.size() + " a elegir)");
            had = s.collectionSize();
            SetSeries.forgetStorage();
            final SetSeries again = SetSeries.byId(s.id());
            check(again != null && again.collectionSize() == had && again.wins() == r + 1
                    && again.rivalDeck().getMain().countAll() >= 40 && again.rivalCards().size() > 40,
                    "releida del disco esta igual");
            s.next();
        }
        check(s.step() == SetSeries.Step.OVER && s.wins() == 3 && s.losses() == 0, "se acaba: " + s);
        return s;
    }

    /** Tres derrotas seguidas: sobres de consuelo, y se le quita una carta al rival. */
    private static SetSeries losing() {
        final CardEdition dom = FModel.getMagicDb().getEditions().get("DOM");
        final SetSeries s = SetSeries.create(dom, 4, 6, SetSeries.Rival.HARD, false);
        for (int r = 0; r < 3; r++) {
            s.open();
            final int before = s.collectionSize();
            final List<PaperCard> pity = s.record(false);
            check(!pity.isEmpty() && s.collectionSize() == before + pity.size(), "perdida: " + pity.size() + " cartas de consuelo");
            if (r < 2) {
                check(s.step() == SetSeries.Step.NEXT, "y a la siguiente");
                s.next();
            }
        }
        check(s.step() == SetSeries.Step.BAN, "a la tercera seguida, le quitas una carta al rival");
        final PaperCard gone = s.rivalCards().get(0);
        s.ban(gone);
        check(s.rivalCards().stream().noneMatch(c -> c.getName().equals(gone.getName())) && s.bans().contains(gone.getName()),
                "el rival se queda sin " + gone.getName());
        legal(s, "y su mazo sigue valiendo");
        s.next();
        s.open();
        check(s.rivalCards().stream().noneMatch(c -> c.getName().equals(gone.getName())), "ni la vuelve a sacar de un sobre");
        s.record(false);
        check(s.step() == SetSeries.Step.OVER, "la cuenta de derrotas empieza otra vez, y era la ultima ronda");
        return s;
    }

    /** Diez rondas de caja entera: el rival no puede tardar en montar su mazo. */
    private static SetSeries big() {
        final SetSeries s = SetSeries.create(FModel.getMagicDb().getEditions().get("RAV"), 10, 36, SetSeries.Rival.NORMAL, false);
        long worst = 0;
        long mine = 0;
        long editor = 0;
        for (int r = 0; r < 10; r++) {
            long t = System.currentTimeMillis();
            s.open();
            worst = Math.max(worst, System.currentTimeMillis() - t);
            t = System.currentTimeMillis();
            s.autoBuild();
            mine = Math.max(mine, System.currentTimeMillis() - t);
            t = System.currentTimeMillis();
            s.editor().pool();
            editor = Math.max(editor, System.currentTimeMillis() - t);
            legal(s, "ronda " + (r + 1));
            s.record(false);
            s.ban(null);
            s.next();
        }
        check(worst < 6000 && mine < 6000 && editor < 2000, s.collectionSize() + " cartas: abrir y montar el rival, "
                + worst + " ms; montar el tuyo, " + mine + " ms; el editor, " + editor + " ms");
        return s;
    }

    private static void legal(final SetSeries s, final String who) {
        final Deck d = s.rivalDeck();
        final int lands = d.getMain().countAll(c -> c.getRules().getType().isLand());
        final int free = LimitedAutoBuild.poolOf(d).size();
        check(d.getMain().countAll() >= 40 && lands >= 12 && lands <= 20 && free >= 20,
                who + ": " + d.getMain().countAll() + " cartas, " + lands + " tierras");
    }
}
