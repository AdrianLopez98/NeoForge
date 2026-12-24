package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.google.common.eventbus.Subscribe;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.card.CounterEnumType;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.item.IPaperCard;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.SafeAi;

/**
 * {@code run.cmd patiencecheck}: la reliquia <i>Patient Shell</i>.
 *
 * <p>Una partida de verdad con Ghalta (8 manas, 5 genericos) y solo bosques: sin
 * la reliquia la IA la lanza en su turno 8 (medido) y con ella, en el 5. Se mira que la
 * carga suba una por turno propio, que la IA la lance ANTES gracias a ella, que
 * entonces se vacie, y lo que ensenya la insignia. Y a que mazos se ofrece.
 */
public final class PatientShellCheck {

    private static final String BIG = "Ghalta, Stampede Tyrant";

    private static int passed;
    private static int failed;

    private Game game;
    private int ownTurns;
    private int castOnTurn = -1;
    private int chargesBefore = -1;
    private boolean climbs = true;
    private int badge;
    private final CountDownLatch done = new CountDownLatch(1);

    private PatientShellCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        AscentRelics.install();
        offered();
        new PatientShellCheck().play();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de Patient Shell han fallado");
        }
    }

    private static void offered() {
        final AscentRelic shell = AscentRelics.byId(AscentRelics.PATIENT_SHELL);
        check("la reliquia esta en el catalogo", shell != null);
        check("a un comandante caro se le ofrece",
                AscentRelics.fitsCommander(shell, AscentRun.Mode.COMMANDER, deck(BIG)));
        check("a uno barato no",
                !AscentRelics.fitsCommander(shell, AscentRun.Mode.COMMANDER, deck("Isamaru, Hound of Konda")));
        check("en Estandar no sale nunca",
                !AscentRelics.fitsCommander(shell, AscentRun.Mode.STANDARD, deck(BIG)));
        check("las demas no miran el comandante",
                AscentRelics.fitsCommander(AscentRelics.byId("copper_ring"), AscentRun.Mode.STANDARD, null));
    }

    private void play() {
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            game = match.getGame();
            game.subscribeToEvents(this);
        }));
        final List<IPaperCard> relic = Collections.singletonList(
                AscentRelics.cardOf(AscentRelics.byId(AscentRelics.PATIENT_SHELL)));
        final RegisteredPlayer human = RegisteredPlayer.forCommander(deck(BIG))
                .setPlayer(forge.neo.look.NeoPlayers.human());
        final RegisteredPlayer ai = RegisteredPlayer.forCommander(deck(BIG))
                .setPlayer(forge.neo.look.NeoPlayers.ai(0, null));
        ai.addExtraCardsInCommandZone(relic);
        final List<RegisteredPlayer> players = new ArrayList<>(List.of(human, ai));
        final GameRules rules = new GameRules(GameType.Commander);
        rules.setAppliedVariants(java.util.EnumSet.of(GameType.Commander));
        rules.setGamesPerMatch(1);
        try {
            match.startMatch(rules, null, players, human, gui);
            check("la IA lanza su comandante", done.await(90, TimeUnit.SECONDS));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            gui.shutdown();
        }
        check("la carga sube una por turno propio", climbs && chargesBefore > 0);
        check("lo lanza en su turno " + castOnTurn + " y no en el 8, que es lo que tarda sin reliquia", castOnTurn > 0 && castOnTurn <= 6);
        check("la insignia ensenyaba la rebaja (" + badge + ")", badge < 0 && badge == -Math.min(5, chargesBefore));
    }

    @Subscribe
    public void turn(final GameEventTurnBegan ev) {
        final Player ai = ai();
        if (ai == null || done.getCount() == 0) {
            return;
        }
        if (castOnTurn > 0) {
            // Lanzado el turno anterior: la concha se ha vaciado y, con el
            // comandante en la mesa, el paso final no la ha vuelto a cargar.
            check("al lanzarlo se vacia (" + charges(ai) + ")", charges(ai) == 0);
            check("y queda el impuesto normal", CommanderDiscount.extraCost(ai.getView(),
                    ai.getCommanders().get(0).getView()) == 2);
            done.countDown();
            return;
        }
        if (!ai.getView().equals(ev.turnOwner())) {
            return;
        }
        // El motor no avisa del PRIMER turno de la partida: si empieza la IA,
        // este aviso es ya el de su segundo turno, con una carga puesta.
        ownTurns = (ev.turnNumber() + 1) / 2;
        // Al empezar su turno N lleva N-1 pasos finales.
        climbs &= charges(ai) == ownTurns - 1;
        chargesBefore = charges(ai);
        badge = CommanderDiscount.extraCost(ai.getView(), ai.getCommanders().get(0).getView());
    }

    @Subscribe
    public void cast(final GameEventSpellAbilityCast ev) {
        final Player ai = ai();
        if (ai != null && castOnTurn < 0 && ev.sa() != null && ev.sa().getHostCard() != null
                && ev.sa().getHostCard().getId() == ai.getCommanders().get(0).getId()) {
            castOnTurn = ownTurns;
        }
    }

    private Player ai() {
        for (final Player p : game.getPlayers()) {
            if (p.getController().isAI()) {
                return p;
            }
        }
        return null;
    }

    private static int charges(final Player p) {
        return p.getCounters(CounterEnumType.CHARGE);
    }

    private static Deck deck(final String commander) {
        final Deck d = new Deck("Patient " + commander);
        final PaperCard cmd = FModel.getMagicDb().getCommonCards().getCard(commander);
        d.getOrCreate(DeckSection.Commander).add(cmd);
        d.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Forest"), 99);
        return d;
    }

    private static void check(final String what, final boolean ok) {
        System.out.println("  [" + (ok ? "OK " : "MAL") + "] " + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
