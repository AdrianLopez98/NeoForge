package forge.neo.series;

import java.util.ArrayList;
import java.util.List;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.draft.CommanderDraft;
import forge.neo.draft.LimitedAutoBuild;
import forge.neo.match.NeoGame;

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
            leadersEverywhere();
            mine.add(commander());
            mine.add(bigCommander());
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
        final SetSeries s = SetSeries.create(SetSeries.chronology().get(0), 3, 12, SetSeries.Rival.NORMAL, true, false);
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
        final SetSeries s = SetSeries.create(dom, 4, 6, SetSeries.Rival.HARD, false, false);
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
        final SetSeries s = SetSeries.create(FModel.getMagicDb().getEditions().get("RAV"), 10, 36, SetSeries.Rival.NORMAL, false, false);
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
        final List<PaperCard> all = LimitedAutoBuild.poolOf(s.deck());
        final forge.deck.CardPool raw = LimitedAutoBuild.build(all, null);
        long t0 = System.currentTimeMillis();
        final forge.deck.CardPool button = s.editor().autoBuild(all);
        t0 = System.currentTimeMillis() - t0;
        final int lands = button == null ? 0 : button.countAll(c -> c.getRules().getType().isLand());
        check(lands >= 15 && lands <= 20 && t0 < 6000, "el boton del editor, con todas: " + lands + " tierras, " + t0
                + " ms (al montador de Forge a pelo le salen " + (raw == null ? null : raw.countAll(c -> c.getRules().getType().isLand())) + ")");
        check(worst < 6000 && mine < 6000 && editor < 2000, s.collectionSize() + " cartas: abrir y montar el rival, "
                + worst + " ms; montar el tuyo, " + mine + " ms; el editor, " + editor + " ms");
        return s;
    }

    /**
     * En Commander, la primera ronda de cada expansion con lo de fabrica (12
     * sobres): hay entre quien elegir y los dos salen con un mazo legal.
     */
    private static void leadersEverywhere() {
        final List<String> bad = new ArrayList<>();
        final List<String> thin = new ArrayList<>();
        int fewest = Integer.MAX_VALUE;
        final int packs = Integer.getInteger("neo.series.packs", SetSeries.DEFAULT_PACKS);
        final List<CardEdition> all = SetSeries.chronology();
        for (final CardEdition e : all) {
            final SetSeries s = SetSeries.create(e, 1, packs, SetSeries.Rival.NORMAL, false, true);
            try {
                s.open();
                fewest = Math.min(fewest, s.leaders().size());
                takeLeaders(s, true);
                final String mine = s.autoBuild() ? s.deckProblem() : "no se monta";
                final String theirs = CommanderDraft.problem(s.rivalDeck());
                if (mine != null || theirs != null || s.step() != SetSeries.Step.PLAY) {
                    bad.add(e.getCode() + ": " + mine + " / " + theirs);
                }
                for (final Deck d : List.of(s.deck(), s.rivalDeck())) {
                    final int lands = lands(d);
                    if (lands > 27) {
                        thin.add(e.getCode() + ":" + lands);
                    }
                }
            } finally {
                s.delete();
            }
        }
        check(fewest >= 6, "Commander: empezando por cualquiera hay entre quien elegir (como poco, " + fewest + ")");
        check(bad.isEmpty(), "Commander: con " + packs + " sobres de cualquiera los dos llevan mazo legal"
                + (bad.isEmpty() ? "" : ", y no con " + bad));
        check(thin.size() <= all.size() / 10, "Commander: mazos cortos de cartas, con mas de 27 tierras: "
                + thin.size() + " de " + all.size() * 2 + " " + thin);
    }

    private static int lands(final Deck d) {
        return d.getMain().countAll(c -> c.getRules().getType().isLand());
    }

    /** Se queda con los que tocan: a dedo, los que mejor van con lo suyo; o al azar. */
    private static void takeLeaders(final SetSeries s, final boolean pick) {
        while (s.step() == SetSeries.Step.LEADER) {
            final List<PaperCard> all = new ArrayList<>(forge.neo.draft.LimitedAutoBuild.poolOf(s.deck()));
            final List<PaperCard> choice = s.leaders();
            all.addAll(choice);
            PaperCard take = null;
            for (final PaperCard c : forge.neo.draft.CommanderAutoBuild.best(all)) {
                take = pick && choice.contains(c) ? c : take;
            }
            s.takeLeader(take);
        }
    }

    /** Una serie de Commander entera, releida del disco, y con una partida de verdad. */
    private static SetSeries commander() {
        final SetSeries s = SetSeries.create(FModel.getMagicDb().getEditions().get("LEA"), 3, 12, SetSeries.Rival.NORMAL, true, true);
        for (int r = 0; r < 3; r++) {
            final int had = s.collectionSize();
            final int got = s.open().size();
            check(s.step() == SetSeries.Step.LEADER && s.leadersLeft() == (r == 0 ? 2 : 1),
                    "Commander, ronda " + (r + 1) + ": tocan " + s.leadersLeft() + " comandantes, de " + s.leaders().size());
            final int leaders = s.leadersLeft();
            final PaperCard first = s.leaders().get(0);
            check(s.takeLeader(first) == first && s.leaders().stream().noneMatch(c -> c.getName().equals(first.getName())),
                    "te llevas a " + first + ", y ya no se ofrece");
            SetSeries.forgetStorage();
            check(SetSeries.byId(s.id()).leadersLeft() == leaders - 1, "si se cierra a medias, faltan " + (leaders - 1));
            takeLeaders(s, r == 0);
            check(s.takeLeader(null) == null && s.collectionSize() == had + got + leaders, "ni uno mas");
            check(s.autoBuild() && s.deckProblem() == null && s.collectionSize() == had + got + leaders,
                    "montar solo no pierde ni inventa cartas: " + s.deck().getCommanders() + " y " + s.deckSize() + " cartas");
            check(CommanderDraft.problem(s.rivalDeck()) == null && !s.rivalDeck().getCommanders().isEmpty(),
                    "el rival lleva a " + s.rivalDeck().getCommanders() + " y " + lands(s.rivalDeck()) + " tierras");
            SetSeries.forgetStorage();
            final SetSeries again = SetSeries.byId(s.id());
            check(again.isCommander() && again.deckProblem() == null
                    && again.deck().getCommanders().equals(s.deck().getCommanders())
                    && !again.rivalDeck().getCommanders().isEmpty(), "releida del disco esta igual");
            if (r == 0) {
                game(s);
            }
            if (r < 2) {
                s.record(true);
                s.takePrize(s.prizes().get(0));
                s.next();
            } else {
                final PaperCard gone = s.rivalDeck().getCommanders().get(0);
                s.record(false);
                check(s.rivalCards().contains(gone), "su comandante tambien se le puede quitar");
            }
        }
        return s;
    }

    /** Se juega sola: 40 vidas, el comandante en su zona y alguien gana. */
    private static void game(final SetSeries s) {
        final NeoGame.Result r = NeoGame.play(s.deckToPlay(), 1, forge.neo.match.NeoMatchUI.Mode.AUTO_PLAY, 240, false, null,
                "Default", true, forge.neo.match.NeoFormat.SELLADO, List.of(s.rivalDeck()), 1, s.seating());
        check(r != null && r.matchWinner != null, "la partida de la ronda se juega hasta el final: gana "
                + (r == null ? null : r.matchWinner));
    }

    /** Diez rondas de caja entera en Commander, y el boton del editor con todas las cartas. */
    private static SetSeries bigCommander() {
        final SetSeries s = SetSeries.create(FModel.getMagicDb().getEditions().get("DOM"), 10, 36, SetSeries.Rival.NORMAL, false, true);
        long worst = 0;
        long mine = 0;
        String bad = "";
        for (int r = 0; r < 10; r++) {
            long t = System.currentTimeMillis();
            s.open();
            worst = Math.max(worst, System.currentTimeMillis() - t);
            takeLeaders(s, false);
            t = System.currentTimeMillis();
            s.autoBuild();
            mine = Math.max(mine, System.currentTimeMillis() - t);
            for (final Deck d : List.of(s.deck(), s.rivalDeck())) {
                final String problem = CommanderDraft.problem(d);
                if (problem != null || lands(d) < 20 || lands(d) > 28) {
                    bad += " " + s.edition().getCode() + " " + d.getCommanders() + " " + lands(d) + " tierras " + problem;
                }
            }
            s.record(false);
            s.ban(null);
            s.next();
        }
        check(bad.isEmpty(), "Commander, diez cajas: todos los mazos valen" + bad);
        final List<PaperCard> all = new ArrayList<>(forge.neo.draft.LimitedAutoBuild.poolOf(s.deck()));
        all.addAll(s.deck().getCommanders());
        final long t = System.currentTimeMillis();
        final Deck built = s.editor().autoBuildDeck(all, List.of());
        final long editor = System.currentTimeMillis() - t;
        check(built != null && lands(built) >= 20, "el boton del editor, con " + all.size() + " cartas: "
                + (built == null ? "nada" : built.getCommanders() + ", " + lands(built) + " tierras"));
        check(worst < 6000 && mine < 6000 && editor < 6000, "abrir y montar el rival, " + worst + " ms; montar el tuyo, "
                + mine + " ms; el boton del editor, " + editor + " ms");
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
