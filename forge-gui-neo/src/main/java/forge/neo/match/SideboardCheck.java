package forge.neo.match;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.ability.AbilityKey;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.HostedMatch;
import forge.model.FModel;

/**
 * {@code run.cmd sideboardcheck}: tu banquillo en la partida ({@link OwnSideboard}).
 *
 * <p>En una partida de verdad: que se cuente el tuyo, que del rival no se sepa
 * nada, y que el numero baje cuando un deseo se lleva una carta.
 */
public final class SideboardCheck {

    private static int bad;
    private static int good;

    private SideboardCheck() {
    }

    public static boolean run() {
        System.out.println("=== Tu banquillo en la partida ===");
        final CountDownLatch done = new CountDownLatch(1);
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            try {
                inGame(match.getGame());
            } catch (final RuntimeException e) {
                e.printStackTrace();
                check("la prueba llega al final: " + e, false);
            } finally {
                done.countDown();
            }
        }));
        final RegisteredPlayer human = seat("Burning Wish", "Giant Growth", "Giant Growth", "Lightning Bolt")
                .setPlayer(forge.neo.look.NeoPlayers.human());
        final RegisteredPlayer ai = seat("Doom Blade", "Naturalize").setPlayer(forge.neo.look.NeoPlayers.ai(0, null));
        final RegisteredPlayer none = seat().setPlayer(forge.neo.look.NeoPlayers.ai(1, null));
        final GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        try {
            match.startMatch(rules, null, List.of(human, ai, none), human, gui);
            check("la partida arranca y acaba la prueba", done.await(60, TimeUnit.SECONDS));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            gui.shutdown();
        }
        System.out.println(bad == 0 ? "\n  TODO BIEN (" + good + ")" : "\n  HAY FALLOS: " + bad + " de " + (good + bad));
        return bad == 0;
    }

    private static void inGame(final Game game) {
        final Player me = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        final Player bare = game.getPlayers().get(2);
        is("el tuyo se ve entero", seenBy(me, me), 4);
        is("del rival no se sabe nada, aunque lleve", seenBy(rival, me), 0);
        check("(y el rival si lleva)", rival.getCardsIn(ZoneType.Sideboard).size() == 2);
        is("un mazo sin banquillo da cero", seenBy(bare, bare), 0);
        final Card wished = me.getCardsIn(ZoneType.Sideboard).get(0);
        game.getAction().moveTo(ZoneType.Hand, wished, null, AbilityKey.newMap());
        is("un deseo se lleva una y el numero baja", seenBy(me, me), 3);
        boolean gone = true;
        for (final CardView c : me.getView().getCards(ZoneType.Sideboard)) {
            gone &= c.getId() != wished.getId();
        }
        check("y esa carta ya no sale al abrirlo", gone);
        is("sin nadie a quien preguntar no se cuenta", OwnSideboard.count(me.getView(), null), 0);
        is("ni sin jugador", OwnSideboard.count(null, c -> true), 0);
    }

    private static int seenBy(final Player owner, final Player viewer) {
        return OwnSideboard.count(owner.getView(), c -> c.canBeShownTo(viewer.getView()));
    }

    private static RegisteredPlayer seat(final String... side) {
        final Deck deck = new Deck("prueba");
        deck.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Forest"), 40);
        if (side.length > 0) {
            final CardPool pool = deck.getOrCreate(DeckSection.Sideboard);
            for (final String name : side) {
                pool.add(FModel.getMagicDb().getCommonCards().getCard(name));
            }
        }
        return new RegisteredPlayer(deck);
    }

    private static void is(final String what, final int got, final int want) {
        check(what + ": " + got + (got == want ? "" : " (deberia ser " + want + ")"), got == want);
    }

    private static void check(final String what, final boolean ok) {
        if (ok) {
            good++;
        } else {
            bad++;
        }
        System.out.println((ok ? "  [ok]  " : "  [MAL] ") + what);
    }
}
