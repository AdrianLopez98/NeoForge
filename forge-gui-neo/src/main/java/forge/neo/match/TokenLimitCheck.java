package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.HostedMatch;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;

/**
 * {@code run.cmd tokenlimitcheck}: el limite de fichas ({@link TokenLimit}).
 *
 * <p>Crea fichas con el motor de verdad, en una partida de tres, y las cuenta:
 * que el tope se respete sin pasarse ni quedarse corto, tambien con cartas que
 * doblan fichas; que no se caiga nada de lo que da por hecho que la ficha ha
 * salido; que apagado no cambie nada, y que siga valiendo si pierde el primero.
 */
public final class TokenLimitCheck {

    private static final int LIMIT = 10;

    private static int passed;
    private static int failed;

    private TokenLimitCheck() {
    }

    public static void run() {
        passed = 0;
        failed = 0;
        play(LIMIT);
        play(0);
        playHorde();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) del limite de fichas han fallado");
        }
    }

    /** Con el ajuste puesto, pero contra la Horda: no se le aplica a nadie. */
    private static void playHorde() {
        play(LIMIT, true);
    }

    private static void play(final int limit) {
        play(limit, false);
    }

    private static void play(final int limit, final boolean horde) {
        System.out.println(horde ? "\n  Contra la Horda, con el limite puesto:" : limit == 0 ? "\n  Apagado:" : "\n  Con el limite en " + limit + ":");
        System.setProperty("neo.tokenLimit", String.valueOf(limit));
        final CountDownLatch done = new CountDownLatch(1);
        final NeoMatchUI gui = new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false);
        final HostedMatch match = new HostedMatch();
        // El gancho de TODAS las partidas: asi se prueba tambien que lo pone el.
        match.setStartGameHook(SafeAi.hook(match, () -> {
            try {
                if (horde) {
                    make(put("Llanowar Elves", match.getGame().getPlayers().get(0)), soldiers(25));
                    is("en la Horda no hay limite", TokenLimit.count(match.getGame().getPlayers().get(0)), 25);
                } else if (limit == 0) {
                    off(match.getGame());
                } else {
                    on(match.getGame());
                }
            } catch (final RuntimeException e) {
                e.printStackTrace();
                check("la prueba llega al final: " + e, false);
            } finally {
                done.countDown();
            }
        }));
        final List<RegisteredPlayer> players = new ArrayList<>();
        final RegisteredPlayer human = new RegisteredPlayer(new Deck())
                .setPlayer(forge.neo.look.NeoPlayers.human());
        human.setStartingHand(0);
        players.add(human);
        if (horde) {
            players.add(new HordeBattle(Horde.byId("goblins"), HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT,
                    HordeBattle.Life.FORTY, NeoFormat.COMMANDER, "Horda", new java.util.Random(1)).hordeSeat());
        }
        for (int i = 0; i < (horde ? 0 : 2); i++) {
            final RegisteredPlayer ai = new RegisteredPlayer(new Deck())
                    .setPlayer(forge.neo.look.NeoPlayers.ai(i, null));
            ai.setStartingHand(0);
            players.add(ai);
        }
        final GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        try {
            match.startMatch(rules, null, players, human, gui);
            check("la partida arranca y acaba la prueba", done.await(60, TimeUnit.SECONDS));
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            System.clearProperty("neo.tokenLimit");
            gui.shutdown();
        }
    }

    private static void off(final Game game) {
        final Player me = game.getPlayers().get(0);
        final Card host = put("Llanowar Elves", me);
        make(host, soldiers(25));
        is("sin limite salen las 25", TokenLimit.count(me), 25);
        check("y no hay ninguna carta nuestra en el mando", me.getCardsIn(ZoneType.Command).isEmpty());
    }

    private static void on(final Game game) {
        final Player me = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        final Player third = game.getPlayers().get(2);
        final Card mine = put("Llanowar Elves", me);
        final Card his = put("Llanowar Elves", ai);

        make(mine, soldiers(4));
        is("por debajo del limite no cambia nada", TokenLimit.count(me), 4);
        make(mine, soldiers(50));
        is("50 de golpe se quedan en las que caben", TokenLimit.count(me), LIMIT);
        make(mine, soldiers(3));
        is("en el limite no entra ninguna mas", TokenLimit.count(me), LIMIT);
        is("y el rival no se entera", TokenLimit.count(ai), 0);
        make(his, soldiers(50));
        is("el rival tiene el suyo", TokenLimit.count(ai), LIMIT);

        // En el limite, lo que da por hecho que la ficha ha salido.
        final String[][] all = {
            {"copiar una criatura", "DB$ CopyPermanent | Defined$ Self | NumCopies$ 2"},
            {"investigar", "DB$ Investigate"},
            {"incubar", "DB$ Incubate | Amount$ 2"},
            {"amasar sin ejercito", "DB$ Amass | Type$ Zombie | Num$ 2"},
            {"aguantar", "DB$ Endure | Num$ 2"},
            {"fichas atacando y con contador", "DB$ Token | TokenScript$ w_1_1_soldier | TokenAmount$ 2"
                    + " | TokenTapped$ True | WithCountersType$ P1P1 | RememberTokens$ True | AtEOT$ Sacrifice"},
        };
        for (final String[] one : all) {
            for (final Card host : List.of(mine, his)) {
                try {
                    make(host, one[1]);
                    is(one[0] + (host == mine ? " (tu)" : " (IA)") + ", en el limite",
                            TokenLimit.count(host.getController()), LIMIT);
                } catch (final RuntimeException e) {
                    e.printStackTrace();
                    check(one[0] + ", en el limite, no se cae: " + e, false);
                }
            }
        }

        // Las que doblan: de sobra, justas, y varias a la vez.
        clear(game, me);
        clear(game, ai);
        put("Doubling Season", me);
        make(mine, soldiers(2));
        is("con una carta que dobla, 2 son 4", TokenLimit.count(me), 4);
        make(mine, soldiers(4));
        is("y 4 mas, que serian 8, se quedan en el limite", TokenLimit.count(me), LIMIT);
        make(mine, soldiers(1));
        is("en el limite tampoco se cuela doblando", TokenLimit.count(me), LIMIT);
        for (int i = 0; i < 4; i++) {
            put("Doubling Season", ai);
        }
        make(his, soldiers(3));
        is("con cuatro que doblan, 3 (48) se quedan en el limite", TokenLimit.count(ai), LIMIT);

        clear(game, me);
        make(mine, "DB$ Token | TokenScript$ w_1_1_soldier,c_a_treasure_sac | TokenAmount$ 4");
        is("dos clases de ficha a la vez, contadas juntas", TokenLimit.count(me), LIMIT);

        // Fichas para otro: cuenta quien las va a controlar.
        make(mine, "DB$ Token | TokenScript$ w_1_1_soldier | TokenAmount$ 30 | TokenOwner$ Player.Other");
        is("fichas que creas para otros: el tercero, a su limite", TokenLimit.count(third), LIMIT);

        check("la carta del limite no se ve", me.getView().getCards(ZoneType.Command) == null
                || me.getView().getCards(ZoneType.Command).isEmpty());

        // Pierde el primero, que es la carta que actuaba.
        clear(game, ai);
        me.setLife(0, null);
        game.getAction().checkStateEffects(true);
        check("el primero ha perdido", !game.getPlayers().contains(me));
        make(his, soldiers(9));
        is("y el limite sigue valiendo para los demas", TokenLimit.count(ai), LIMIT);
    }

    private static String soldiers(final int n) {
        return "DB$ Token | TokenScript$ w_1_1_soldier | TokenAmount$ " + n;
    }

    private static void make(final Card host, final String script) {
        final SpellAbility sa = AbilityFactory.getAbility(script, host);
        sa.setActivatingPlayer(host.getController());
        AbilityUtils.resolve(sa);
    }

    private static Card put(final String name, final Player p) {
        final PaperCard paper = FModel.getMagicDb().getCommonCards().getCard(name);
        final Card c = Card.fromPaperCard(paper, p);
        p.getZone(ZoneType.Battlefield).add(c);
        return c;
    }

    private static void clear(final Game game, final Player p) {
        for (final Card c : new ArrayList<>(p.getCardsIn(ZoneType.Battlefield))) {
            if (c.isToken()) {
                p.getZone(ZoneType.Battlefield).remove(c);
            }
        }
        is("mesa limpia", TokenLimit.count(p), 0);
    }

    private static void is(final String what, final int got, final int want) {
        check(what + " (" + got + ")", got == want);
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
