package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.HostedMatch;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.deck.DeckEditor;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.SafeAi;

/**
 * LAS CONSPIRACIONES DE UN DRAFT, a la zona de mando (Discord, 24-12-2026:
 * <i>"Is there a way to add a conspiracy to command zone in a draft?"</i>).
 *
 * <p>Se comprueba el camino entero sin pantalla: que en el editor vayan a su
 * montanyo sin contar entre las 40, que ni se pierdan ni se dupliquen, y que en
 * una partida DE VERDAD empiecen en la zona de mando, las tuyas y las del rival.
 */
public final class ConspiracyCheck {

    private static final String NAME = "neo-conspiracycheck";

    private static int passed;
    private static int failed;

    private ConspiracyCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        try {
            editor(DraftRun.Kind.DRAFT);
            editor(DraftRun.Kind.SEALED);
            game();
        } finally {
            FModel.getDecks().getDraft().delete(NAME);
            FModel.getDecks().getSealed().delete(NAME);
        }
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de las conspiraciones han fallado");
        }
    }

    private static void editor(final DraftRun.Kind kind) {
        System.out.println("  " + kind);
        final Deck pool = new Deck(NAME);
        final PaperCard power = card("Power Play");
        final PaperCard shore = card("Hold the Perimeter");
        pool.getOrCreate(DeckSection.Sideboard).add(power, 2);
        pool.getOrCreate(DeckSection.Sideboard).add(shore, 1);
        final PaperCard realm = card("Sovereign's Realm");
        pool.getOrCreate(DeckSection.Sideboard).add(realm, 1);
        pool.getOrCreate(DeckSection.Sideboard).add(card("Advantageous Proclamation"), 1);
        for (final String n : new String[] {"Grizzly Bears", "Giant Growth", "Llanowar Elves", "Hill Giant",
                "Lightning Bolt", "Shock", "Elvish Mystic", "Craw Wurm", "Gray Ogre", "Raging Goblin"}) {
            pool.getOrCreate(DeckSection.Sideboard).add(card(n), 4);
        }
        final DeckGroup group = new DeckGroup(NAME);
        group.setHumanDeck(pool);
        kind.storage().add(group);

        final DraftRun run = DraftRun.of(NAME, kind);
        final DraftDeckContext context = new DraftDeckContext(run);
        final DeckEditor ed = DeckEditor.copyOf(context, run.getDeck());
        final int all = everything(ed.getDeck());

        check("la conspiracion sale en el catalogo del draft", ed.find("Power Play", false, null, 50, false).cards.size() == 1);
        check("se puede meter", ed.add(power, 1) == 1);
        check("va a la zona de mando y no a la biblioteca",
                ed.extraCount(DeckSection.Conspiracy) == 1 && ed.getDeck().getMain().count(power) == 0);
        check("no cuenta entre las cartas del mazo", ed.mainCount() == 0);
        check("sale del pozo", ed.getDeck().get(DeckSection.Sideboard).count(power) == 1
                && everything(ed.getDeck()) == all);
        check("cabe la segunda", ed.roomFor(power) == 1 && ed.add(power, 1) == 1);
        check("y ninguna mas", ed.roomFor(power) == 0 && ed.add(power, 1) == 0);
        check("la lista del mazo la ensenya", ed.extraCards(DeckSection.Conspiracy).size() == 1);
        ed.remove(power, 1);
        check("quitarla la devuelve al pozo", ed.getDeck().get(DeckSection.Sideboard).count(power) == 1
                && ed.extraCount(DeckSection.Conspiracy) == 1 && everything(ed.getDeck()) == all);
        check("abrirlo otra vez no pierde ninguna",
                new DraftDeckContext(run).owned(power) == 2 && context.owned(shore) == 1);

        final int built = ed.autoBuildFromPool();
        check("montar solo las mete todas (" + built + " cartas)", ed.extraCount(DeckSection.Conspiracy) == 4);
        check("menos Sovereign's Realm, que prohibe las basicas", ed.getDeck().get(DeckSection.Sideboard).count(realm) == 1);
        check("sin contarlas entre las 40", ed.mainCount() == 40);
        check("y el mazo es legal: " + ed.problem(), ed.isPlayable());
        final int spells = everything(ed.getDeck());
        check("vaciar el mazo las devuelve todas", ed.clearToPool() > 0 && ed.extraCount(DeckSection.Conspiracy) == 0
                && everything(ed.getDeck()) == all && spells == all);

        final DeckEditor commander = DeckEditor.copyOf(NeoFormat.COMMANDER, new Deck("x"));
        commander.addAnyway(power, 1);
        check("fuera de limitado no cambia nada", commander.extraCount(DeckSection.Conspiracy) == 0);
    }

    /** Las del mazo entero menos las basicas gratis: no puede cambiar nunca. */
    private static int everything(final Deck deck) {
        return LimitedAutoBuild.poolOf(deck).size();
    }

    private static void game() {
        final CountDownLatch done = new CountDownLatch(1);
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            try {
                final Player me = match.getGame().getPlayers().get(0);
                final Player ai = match.getGame().getPlayers().get(1);
                check("empiezas con las tuyas en la zona de mando: " + names(me),
                        names(me).contains("Power Play") && names(me).contains("Brago's Favor"));
                check("la de agenda oculta esta boca abajo y con su carta elegida",
                        me.getCardsIn(ZoneType.Command).anyMatch(c -> c.isFaceDown()));
                check("y el rival con la suya: " + names(ai), names(ai).contains("Hold the Perimeter"));
                check("no estan en la biblioteca", me.getCardsIn(ZoneType.Library).size()
                        + me.getCardsIn(ZoneType.Hand).size() == 40);
            } catch (final RuntimeException e) {
                e.printStackTrace();
                check("la prueba llega al final: " + e, false);
            } finally {
                done.countDown();
            }
        }));
        final List<RegisteredPlayer> players = new ArrayList<>();
        final RegisteredPlayer human = NeoFormat.DRAFT.register(deck("Power Play", "Brago's Favor"), 2)
                .setPlayer(forge.neo.look.NeoPlayers.human());
        players.add(human);
        players.add(NeoFormat.DRAFT.register(deck("Hold the Perimeter"), 2)
                .setPlayer(forge.neo.look.NeoPlayers.ai(0, null)));
        final GameRules rules = new GameRules(GameType.Draft);
        rules.setGamesPerMatch(1);
        try {
            match.startMatch(rules, null, players, human, gui);
            check("la partida arranca", done.await(60, TimeUnit.SECONDS));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            gui.shutdown();
        }
    }

    private static Deck deck(final String... conspiracies) {
        final Deck out = new Deck("Draft");
        out.getMain().add(card("Forest"), 20);
        out.getMain().add(card("Grizzly Bears"), 20);
        for (final String n : conspiracies) {
            out.getOrCreate(DeckSection.Conspiracy).add(card(n), 1);
        }
        return out;
    }

    private static List<String> names(final Player p) {
        final List<String> out = new ArrayList<>();
        for (final Card c : p.getCardsIn(ZoneType.Command)) {
            out.add(c.getPaperCard() == null ? c.getName() : c.getPaperCard().getName());
        }
        return out;
    }

    private static PaperCard card(final String name) {
        final PaperCard c = FModel.getMagicDb().getCommonCards().getCard(name);
        return c != null ? c : FModel.getMagicDb().getVariantCards().getCard(name);
    }

    private static void check(final String what, final boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  [ok ] " : "  [MAL] ") + what);
    }
}
