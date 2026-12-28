package forge.neo.draft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import forge.card.CardEdition;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.gamemodes.limited.CommanderDraftUtil;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.deck.DeckEditor;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;

/**
 * {@code run.cmd cmdsetscheck}: draftear y abrir sellados de Commander con
 * cualquier expansion ({@link CommanderSetDraft}, {@link CommanderPacks}), sin
 * ventana.
 *
 * <ol>
 * <li>LEA, DOM, KHM, BLB, una mezcla y todas las cartas: el sobre de comandantes,
 *     dos cartas por pick, los siete rivales con mazo legal, el tuyo con "Montar
 *     solo" y cartas de sobra de tu identidad.</li>
 * <li>La pareja de un color cada uno: en el editor, releida del disco y jugada.</li>
 * <li>El sellado, de una expansion y de un cubo.</li>
 * <li>Lo que no cambia: sin pedirlo, ni marca ni sobre; y Commander Legends igual.</li>
 * <li>Una temporada: el segundo draft tambien es de Commander.</li>
 * <li>Partidas: uno contra uno, hasta el final, y de cuatro ({@code -Dneo.cmdsets.podSecs=900}
 *     para dejarla acabar).</li>
 * </ol>
 *
 * <p>{@code -Dneo.cmdsets.stats=N}: en vez de comprobar, abre N drafts y N
 * sellados de cada y escribe cuantas cartas le quedan a cada rival de su
 * identidad. De ahi salen los numeros de {@link CommanderPacks}.
 */
public final class CommanderSetsCheck {

    private CommanderSetsCheck() {
    }

    private static final String NAME = "neo-cmdsetscheck";
    private static final String[] SETS = {"LEA", "DOM", "KHM", "BLB"};
    /** Los hechizos de un mazo de 60 con 24 tierras: por debajo, se rellena con tierras. */
    private static final int SPELLS = 35;

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        final int stats = Integer.getInteger("neo.cmdsets.stats", 0);
        if (stats > 0) {
            stats(stats);
            return;
        }
        for (final String set : SETS) {
            draft("set:" + set);
        }
        draft("mix:DOM,DOM,M19");
        draft(DraftSeason.SPEC_ALL);
        unchanged();
        season();
        final Deck[] pair = monoPair();
        sealed();
        games(pair);
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del draft de Commander han fallado");
        }
    }

    // ------------------------------------------------------------------
    //  El draft
    // ------------------------------------------------------------------

    /** Lo juega como lo haria una persona: dos comandantes que casen, y lo mejor de su identidad. */
    private static NeoDraft play(final NeoDraft d) {
        List<PaperCard> cmds = new ArrayList<>();
        while (!d.isDone()) {
            final List<PaperCard> pack = d.currentCards();
            final List<PaperCard> all = new ArrayList<>(d.picked());
            PaperCard take = null;
            if (d.round() == 1) {
                all.addAll(pack);
                cmds = CommanderAutoBuild.best(all);
                for (final PaperCard c : cmds) {
                    if (pack.contains(c) && !d.picked().contains(c)) {
                        take = c;
                    }
                }
            } else {
                cmds = CommanderAutoBuild.best(all);
            }
            if (take == null) {
                final ColorSet mine = CommanderDraftUtil.getCommanderColorIdentity(cmds);
                take = forge.gamemodes.limited.CardRanker.rankCardsInPack(pack, d.picked(), mine, false).get(0);
            }
            d.pick(take);
        }
        return d;
    }

    private static void draft(final String product) {
        final String spec = DraftSeason.commander(product);
        final long t0 = System.currentTimeMillis();
        final NeoDraft d = DraftSeason.startDraft(spec);
        check(d != null, spec + ": se abre (" + (System.currentTimeMillis() - t0) + " ms)");
        if (d == null) {
            return;
        }
        final List<PaperCard> first = d.currentCards();
        check(first.size() == CommanderPacks.SIZE && first.stream().allMatch(c -> c.getRules().canBeCommander()),
                product + ": primero, un sobre de comandantes " + first);
        final Set<String> names = new HashSet<>();
        int own = 0;
        final List<PaperCard> table = ((CommanderSetDraft) engine(d)).opened().subList(0, 8 * CommanderPacks.SIZE);
        for (final PaperCard c : table) {
            names.add(c.getName());
            own += product.contains(c.getEdition()) ? 1 : 0;
        }
        check(names.size() == table.size(), product + ": sin repetir ninguno en la mesa (" + own + " de los "
                + table.size() + " son de esa expansion)");
        final int before = d.picked().size();
        d.pick(first.get(0));
        check(d.picked().size() == before + 1 && d.currentCards().size() == CommanderPacks.SIZE - 1,
                product + ": se cogen dos del mismo sobre");
        // El codigo repite el draft: lo compara carta a carta draftseedcheck.
        final DraftSeed.Parsed p = DraftSeed.parse(d.code());
        check(p.ok() && p.recipe.isCommander() && p.recipe.spec.equals(spec),
                "su codigo dice que es de Commander: " + d.code());
        play(d);
        final DeckGroup group = d.toGroup(NAME);
        check(group.getAiDecks().size() == 7 && CommanderDraft.is(group.getHumanDeck()),
                product + ": acaba con siete rivales y tu mazo marcado (" + (d.packs() - 1) + " sobres, "
                        + d.picked().size() + " cartas tuyas)");
        rivals(product, group);
        final Deck mine = CommanderAutoBuild.build(d.picked(), null, null);
        check(mine != null && CommanderDraft.problem(tagged(mine)) == null && inIdentity(mine) >= SPELLS,
                product + ": «Montar solo» sale legal (" + (mine == null ? null : mine.getCommanders() + ", "
                        + inIdentity(mine) + " cartas de su identidad"
                        + ", " + CommanderDraft.problem(tagged(mine))) + ")");
    }

    private static void rivals(final String what, final DeckGroup group) {
        int least = Integer.MAX_VALUE;
        String bad = "";
        for (final Deck ai : group.getAiDecks()) {
            final String problem = CommanderDraft.problem(ai);
            if (problem != null) {
                bad += " " + ai.getCommanders() + ": " + problem.replace('\n', ' ');
            }
            least = Math.min(least, inIdentity(ai));
        }
        check(bad.isEmpty(), what + ": los siete rivales llevan mazo legal y comandante (el que menos tiene, "
                + least + " cartas de su identidad)" + bad);
    }

    private static Deck tagged(final Deck deck) {
        deck.getTags().add(CommanderDraft.PARTNERS_TAG);
        return deck;
    }

    /** Hechizos de su identidad en todo el pool: los del mazo y los que se quedan fuera. */
    private static int inIdentity(final Deck deck) {
        final ColorSet identity = CommanderDraftUtil.getCommanderColorIdentity(deck.getCommanders());
        final List<PaperCard> all = new ArrayList<>(deck.getMain().toFlatList());
        all.addAll(deck.getOrCreate(DeckSection.Sideboard).toFlatList());
        int n = 0;
        for (final PaperCard c : all) {
            if (!c.getRules().getType().isLand() && !c.getRules().getType().isConspiracy()
                    && c.getRules().getColorIdentity().hasNoColorsExcept(identity)) {
                n++;
            }
        }
        return n;
    }

    private static forge.gamemodes.limited.IBoosterDraft engine(final NeoDraft d) {
        return d.engineForTest();
    }

    private static CardEdition edition(final String code) {
        return FModel.getMagicDb().getEditions().get(code);
    }

    // ------------------------------------------------------------------
    //  Lo que no cambia
    // ------------------------------------------------------------------

    private static void unchanged() {
        final NeoDraft plain = NeoDraft.start(edition("DOM"));
        check(!(engine(plain) instanceof CommanderSetDraft) && plain.packs() == 3
                        && !plain.code().contains("-O.") && plain.currentCards().size() > CommanderPacks.SIZE,
                "sin pedirlo, Dominaria se draftea como siempre: " + plain.code());
        check("set:CMR".equals(DraftSeason.commander("set:CMR")),
                "Commander Legends ya es de Commander: pedirlo no cambia nada");
        final PackMix mix = PackMix.of(edition("CMR"), 2);
        mix.add(edition("DOM"));
        check(DraftSeason.commander(DraftSeason.specOf(mix)).startsWith("cmd:"), "mezclada con otra, si");
        final String cube = DraftSeason.specOfCube("Legendary Cube", new CubeOptions(true, 0, false));
        check(cube.equals(DraftSeason.commander(cube)), "un cubo lo lleva en sus opciones");
        final DeckGroup sealed = NeoSealed.create(NAME, PackMix.of(edition("DOM"), 6));
        check(!CommanderDraft.is(sealed.getHumanDeck()) && sealed.getAiDecks().size() == 7
                        && sealed.getAiDecks().get(0).getMain().countAll() == 40,
                "y un sellado sin pedirlo, tambien como siempre");
        DraftRun.Kind.SEALED.storage().delete(NAME);
    }

    /** El segundo draft de la temporada sale de lo apuntado: tambien es de Commander. */
    private static void season() {
        final String made = forge.neo.NeoSettings.get("seasons.made", null);
        final String spec = DraftSeason.commander("set:DOM");
        final NeoDraft first = play(DraftSeason.startDraft(spec));
        first.save(NAME);
        final DraftSeason season = DraftSeason.Pending.newSeason(spec, first.productName(), 2).attach(NAME, first);
        final DraftRun run = DraftRun.of(NAME);
        for (int i = 0; i < 7; i++) {
            run.record(true);
        }
        final NeoDraft second = season.startNext();
        check(second != null && engine(second) instanceof CommanderSetDraft,
                "temporada: el segundo draft tambien es de Commander (" + first.productName() + ")");
        season.delete();
        DraftRun.Kind.DRAFT.storage().delete(NAME);
        forge.neo.NeoSettings.set("seasons.made", made);
        forge.neo.NeoSettings.save();
    }

    // ------------------------------------------------------------------
    //  La pareja de un color cada uno
    // ------------------------------------------------------------------

    /** Dos mazos con dos comandantes de un color: {WG, UR}. */
    private static Deck[] monoPair() {
        final Deck[] out = new Deck[2];
        final byte[][] colours = {{forge.card.MagicColor.WHITE, forge.card.MagicColor.GREEN},
            {forge.card.MagicColor.BLUE, forge.card.MagicColor.RED}};
        for (int i = 0; i < 2; i++) {
            final PaperCard a = cheap(colours[i][0]);
            final PaperCard b = cheap(colours[i][1]);
            final Deck pool = new Deck(NAME);
            pool.getOrCreate(DeckSection.Sideboard).add(NeoSealed.openBoosters(edition("DOM"), 8));
            pool.getOrCreate(DeckSection.Sideboard).add(a);
            pool.getOrCreate(DeckSection.Sideboard).add(b);
            pool.getTags().add(CommanderDraft.TAG);
            pool.getTags().add(CommanderDraft.PARTNERS_TAG);
            final DeckGroup group = new DeckGroup(NAME);
            group.setHumanDeck(pool);
            DraftRun.Kind.DRAFT.storage().add(group);
            final DraftDeckContext ctx = new DraftDeckContext(DraftRun.of(NAME));
            final DeckEditor editor = new DeckEditor(ctx, new Deck(pool, NAME));
            check(editor.setCommander(a) && editor.setCommander(b) && editor.commanders().size() == 2,
                    "el editor deja poner a los dos: " + editor.commanders());
            editor.autoBuildFromPool();
            final String problem = ctx.conformanceProblem(editor.getDeck());
            check(editor.commanders().size() == 2 && editor.getDeck().getMain().countAll() == 58 && problem == null,
                    "«Montar solo» los respeta: 58 cartas y los dos (" + problem + ")");
            editor.save();
            // Releido del fichero, que es donde se podria perder la marca.
            final java.io.File file = new java.io.File(forge.localinstance.properties.ForgeConstants.DECK_DRAFT_DIR,
                    NAME + "/human.dck");
            final Deck read = forge.deck.io.DeckSerializer.fromFile(file);
            check(read != null && CommanderDraft.is(read) && CommanderDraft.problem(read) == null
                            && read.getCommanders().size() == 2,
                    "y releido del disco sigue valiendo " + (read == null ? file : read.getTags()));
            out[i] = new Deck(editor.getDeck(), NAME);
            if (i == 1) {
                final Deck bare = new Deck(editor.getDeck(), NAME);
                bare.getTags().remove(CommanderDraft.PARTNERS_TAG);
                check(CommanderDraft.problem(bare) != null, "sin la regla, Forge no los da por buenos ("
                        + CommanderDraft.problem(bare) + ")");
            }
            DraftRun.Kind.DRAFT.storage().delete(NAME);
        }
        // Commander Masters trae la regla en su fichero de edicion.
        final Deck masters = new Deck(NAME);
        masters.getOrCreate(DeckSection.Sideboard).add(NeoSealed.openBoosters(edition("CMM"), 1));
        check(CommanderDraft.canPartner(masters, cheap(forge.card.MagicColor.WHITE), cheap(forge.card.MagicColor.RED))
                        && !CommanderDraft.canPartner(new Deck(NAME), cheap(forge.card.MagicColor.WHITE),
                                cheap(forge.card.MagicColor.RED)),
                "en Commander Masters valen sin marca, y en un mazo cualquiera no");
        return out;
    }

    /** Una criatura legendaria barata de ese color y de ninguno mas: la IA la lanza pronto. */
    private static PaperCard cheap(final byte colour) {
        for (int cmc = 2; cmc < 5; cmc++) {
            for (final PaperCard c : CommanderPacks.anywhere()) {
                if (c.getRules().getColorIdentity().getColor() == colour && !c.getRules().canBePartnerCommander()
                        && c.getRules().getType().isCreature() && c.getRules().getManaCost().getCMC() == cmc) {
                    return c;
                }
            }
        }
        throw new IllegalStateException("no hay comandantes de ese color");
    }

    // ------------------------------------------------------------------
    //  El sellado
    // ------------------------------------------------------------------

    private static void sealed() {
        for (final String set : SETS) {
            sealed(set, NeoSealed.create(NAME, PackMix.of(edition(set), NeoSealed.COMMANDER_BOOSTERS), true));
        }
        for (final forge.gamemodes.limited.CustomLimited c : NeoDraft.cubes()) {
            if ("Legendary Cube".equals(c.getName())) {
                sealed(c.getName(), NeoSealed.createCube(NAME, c, NeoSealed.COMMANDER_BOOSTERS, true));
            }
        }
    }

    private static void sealed(final String what, final DeckGroup group) {
        final String label = "sellado de " + what;
        check(group != null && group.getAiDecks().size() == 7 && CommanderDraft.is(group.getHumanDeck()),
                label + ": siete rivales y tu mazo marcado");
        rivals(label, group);
        final DraftRun run = DraftRun.of(NAME, DraftRun.Kind.SEALED);
        final DraftDeckContext ctx = new DraftDeckContext(run);
        final DeckEditor editor = new DeckEditor(ctx, new Deck(group.getHumanDeck(), NAME));
        editor.autoBuildFromPool();
        final String problem = ctx.conformanceProblem(editor.getDeck());
        check(!editor.commanders().isEmpty() && problem == null, label + ": «Montar solo» sale legal "
                + editor.commanders() + " (" + problem + ")");
        editor.save();
        check(DraftRun.of(NAME, DraftRun.Kind.SEALED).canPlayPods(), label + ": tambien a partidas de cuatro");
        DraftRun.Kind.SEALED.storage().delete(NAME);
    }

    // ------------------------------------------------------------------
    //  Las partidas
    // ------------------------------------------------------------------

    private static void games(final Deck[] pair) {
        // Los dos comandantes de cada mazo, con su impuesto cada uno. La IA no
        // siempre llega a lanzar los dos: hasta cuatro partidas.
        final Set<String> zone = ConcurrentHashMap.newKeySet();
        final Set<String> cast = ConcurrentHashMap.newKeySet();
        boolean ended = true;
        final List<String> theirs = List.of(pair[1].getCommanders().get(0).getName(),
                pair[1].getCommanders().get(1).getName());
        for (int g = 0; g < 4 && !cast.containsAll(theirs); g++) {
            ended &= game(List.of(pair[0], pair[1]), zone, cast);
        }
        check(ended && zone.size() == 4, "con pareja: los dos de cada mazo salen en la zona de mando " + zone);
        check(cast.containsAll(theirs), "la IA lanza los dos suyos, y cada uno lleva su cuenta " + cast);

        final NeoDraft d = play(DraftSeason.startDraft(DraftSeason.commander("set:BLB")));
        final List<Deck> decks = new ArrayList<>();
        decks.add(tagged(CommanderAutoBuild.build(d.picked(), null, null)));
        decks.addAll(d.toGroup(NAME).getAiDecks());
        check(game(decks.subList(0, 2), new HashSet<>(), new HashSet<>()), "BLB: uno contra uno, hasta el final");
        final int secs = Integer.getInteger("neo.cmdsets.podSecs", 120);
        check(game(decks.subList(0, 4), new HashSet<>(), new HashSet<>(), secs, 12), "BLB: y de cuatro");
    }

    /** Una partida entera. Apunta los comandantes que se ven en la zona de mando y los que se lanzan. */
    private static boolean game(final List<Deck> decks, final Set<String> zone, final Set<String> cast) {
        return game(decks, zone, cast, 240, Integer.MAX_VALUE);
    }

    /** @param enough con esos turnos vale aunque se acabe el tiempo: una de cuatro pasa de cinco minutos */
    private static boolean game(final List<Deck> decks, final Set<String> zone, final Set<String> cast,
                                final int secs, final int enough) {
        final boolean[] over = {false};
        NeoGame.setOnUiForTest(ui -> {
            final Thread spy = new Thread(() -> {
                while (!over[0]) {
                    final forge.game.GameView gv = ui.getGameView();
                    if (gv != null && gv.getPlayers() != null) {
                        for (final PlayerView p : gv.getPlayers()) {
                            final List<CardView> cmds = p.getCommanders();
                            for (final CardView c : cmds == null ? Collections.<CardView>emptyList() : cmds) {
                                zone.add(c.getName());
                                if (p.getCommanderCast(c) > 0) {
                                    cast.add(c.getName());
                                }
                            }
                        }
                    }
                    try {
                        Thread.sleep(20);
                    } catch (final InterruptedException e) {
                        return;
                    }
                }
            }, "neo-cmdsetscheck-spy");
            spy.setDaemon(true);
            spy.start();
        });
        try {
            final NeoGame.Result r = NeoGame.play(decks.get(0), decks.size() - 1, NeoMatchUI.Mode.AUTO_PLAY, secs,
                    false, null, null, true, NeoFormat.DRAFT, decks.subList(1, decks.size()), 1,
                    CommanderDraft.seating());
            System.out.println("       " + (r == null ? "sin resultado" : r.turns + " turnos" + (r.completed ? "" : ", sin acabar")));
            return r != null && r.turns > 0 && (r.completed || r.turns >= enough);
        } finally {
            over[0] = true;
            NeoGame.setOnUiForTest(null);
        }
    }

    // ------------------------------------------------------------------
    //  Los numeros
    // ------------------------------------------------------------------

    private static void stats(final int reps) {
        final List<String> products = new ArrayList<>();
        for (final String s : System.getProperty("neo.cmdsets.what", String.join(",", SETS)).split(",")) {
            products.add("set:" + s);
        }
        products.add("mix:DOM,DOM,M19");
        products.add(DraftSeason.SPEC_ALL);
        for (final String product : products) {
            final List<Deck> decks = new ArrayList<>();
            int packs = 0;
            for (int i = 0; i < reps; i++) {
                final NeoDraft d = play(DraftSeason.startDraft(DraftSeason.commander(product)));
                packs = d.packs() - 1;
                decks.addAll(d.toGroup(NAME).getAiDecks());
            }
            line("draft " + product + " (" + packs + " sobres)", decks);
        }
        for (final String set : SETS) {
            for (final int n : new int[] {4, 6, 8}) {
                final List<Deck> decks = new ArrayList<>();
                for (int i = 0; i < reps; i++) {
                    decks.addAll(NeoSealed.create(NAME, PackMix.of(edition(set), n), true).getAiDecks());
                }
                line("sellado " + set + " (" + n + " sobres)", decks);
            }
        }
        DraftRun.Kind.SEALED.storage().delete(NAME);
    }

    private static void line(final String what, final List<Deck> decks) {
        final List<Integer> spells = new ArrayList<>();
        final List<Integer> lands = new ArrayList<>();
        int illegal = 0;
        for (final Deck d : decks) {
            spells.add(inIdentity(d));
            int n = 0;
            for (final PaperCard c : d.getMain().toFlatList()) {
                n += c.getRules().getType().isLand() ? 1 : 0;
            }
            lands.add(n);
            illegal += CommanderDraft.problem(d) == null ? 0 : 1;
        }
        Collections.sort(spells);
        Collections.sort(lands);
        final int n = decks.size();
        System.out.printf(Locale.ROOT, "  %-34s %3d mazos, %d ilegales; de su identidad %d/%d/%d; tierras %d/%d/%d%n",
                what, n, illegal, spells.get(0), spells.get(n / 2), spells.get(n - 1),
                lands.get(0), lands.get(n / 2), lands.get(n - 1));
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("  OK   " + what);
        } else {
            failed++;
            System.out.println("  MAL  " + what);
        }
    }
}
