package forge.neo.match;

import java.util.List;

import forge.deck.Deck;
import forge.game.player.RegisteredPlayer;

/** {@code run.cmd tinylifecheck}: Tiny Leaders a 20 vidas, y nadie mas. Ver {@link TinyLife}. */
public final class TinyLifeCheck {

    private static int bad;

    private TinyLifeCheck() {
    }

    public static void run() {
        bad = 0;
        final Deck deck = forge.neo.deck.GeneratedDecks.commanderDeck(true, forge.game.GameType.TinyLeaders);
        final NeoFormat tiny = NeoFormat.TINY_LEADERS;

        check("apagado: no toca nada", TinyLife.wrap(tiny, null, false) == null);
        check("y sigue en las 25 de Forge", life(tiny.register(deck, 2)) == 25);
        boolean others = true;
        for (final NeoFormat f : NeoFormat.values()) {
            others &= f == tiny || TinyLife.wrap(f, null, true) == null;
        }
        check("encendido: ningun otro formato se entera", others);

        for (int seats = 2; seats <= 4; seats++) {
            final NeoGame.Seating s = TinyLife.wrap(tiny, null, true);
            check(seats + " jugadores: tu con 20 y tu comandante",
                    life(s.human(deck, seats)) == 20 && !s.human(deck, seats).getCommanders().isEmpty());
            check(seats + " jugadores: el rival con 20", life(s.opponent(0, deck, seats)) == 20);
        }
        check("al mirar, tu mazo sigue abajo", TinyLife.wrap(tiny, null, true).plain());

        final NeoGame.Seating teams = TinyLife.wrap(tiny, NeoTeams.seating(tiny, new int[] {0, 0, 1, 1}), true);
        check("con equipos: 20 y cada uno en el suyo", life(teams.opponent(1, deck, 4)) == 20
                && teams.human(deck, 4).getTeamNumber() == 0 && teams.opponent(1, deck, 4).getTeamNumber() == 1);
        final NeoGame.Seating arch = TinyLife.wrap(tiny,
                Archenemy.wrap(tiny, null, true, Archenemy.Who.ME), true);
        check("con Archenemy: 40 el archienemigo y 20 los demas",
                life(arch.human(deck, 4)) == 40 && life(arch.opponent(0, deck, 4)) == 20);
        check("con Planechase: 20", life(TinyLife.wrap(tiny,
                Planechase.wrap(tiny, null, true, false), true).human(deck, 2)) == 20);

        // Y en una partida de verdad, con las vidas que ha puesto el motor.
        check("la partida, encendido: 20 y 20", played(deck, true).equals(List.of(20, 20)));
        check("la partida, apagado: 25 y 25", played(deck, false).equals(List.of(25, 25)));

        System.out.println(bad == 0 ? "[OK] Tiny Leaders a 20: todo bien" : "[MAL] " + bad + " fallos");
        if (bad > 0) {
            throw new IllegalStateException(bad + " comprobacion(es) de Tiny Leaders han fallado");
        }
    }

    private static List<Integer> played(final Deck deck, final boolean on) {
        final java.util.concurrent.atomic.AtomicReference<NeoMatchUI> table =
                new java.util.concurrent.atomic.AtomicReference<>();
        NeoGame.onUiForTest = table::set;
        try {
            NeoGame.play(deck, 1, NeoMatchUI.Mode.AUTO_PLAY, 30, false, null, null, true,
                    NeoFormat.TINY_LEADERS, List.of(deck), 1, TinyLife.wrap(NeoFormat.TINY_LEADERS, null, on));
        } finally {
            NeoGame.onUiForTest = null;
        }
        final List<Integer> out = new java.util.ArrayList<>();
        for (final forge.game.player.Player p : table.get().getGameView().getGame().getRegisteredPlayers()) {
            out.add(p.getStartingLife());
        }
        System.out.println("  vidas de salida: " + out);
        return out;
    }

    private static int life(final RegisteredPlayer rp) {
        return rp.getStartingLife();
    }

    private static void check(final String what, final boolean ok) {
        System.out.println((ok ? "  [OK] " : "  [MAL] ") + what);
        if (!ok) {
            bad++;
        }
    }
}
