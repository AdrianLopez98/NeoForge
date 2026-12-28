package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import forge.ai.ComputerUtilMana;
import forge.ai.PlayerControllerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;

/**
 * Las fuentes de mana que el planificador del motor no sabe ver.
 *
 * <p>Comprueba tres cosas distintas, y las tres hacen falta:
 *
 * <ol>
 *   <li><b>Que el hueco del motor sigue cerrado.</b> Hasta el 10-10-2026,
 *       con Bosque + Pradera Hierbasol y un coste de dos colores,
 *       {@code getManaSourcesToPayCost} devolvia {@code null} (el boton "Auto"
 *       no se encendia) y {@code canPayManaCost} decia {@code false}. Esa
 *       comprobacion se puso en rojo el dia que Card-Forge lo arreglo (#12179),
 *       que es para lo que estaba, y desde entonces mira lo contrario: que el
 *       motor pague con ella. Con Bosque + Llanura, la misma mesa por lo demas,
 *       el control. Nuestro apanyo (FilterSources y el interruptor de Ajustes)
 *       ya no salta, porque solo actua cuando el Auto no se enciende; se queda
 *       de red por si el motor vuelve atras.
 *   <li><b>Que lo reconocemos.</b> {@code FilterSources} encuentra la Pradera
 *       y <b>no</b> el Bosque ni la Llanura: el criterio tiene que ser
 *       estrecho, o nos pondriamos a adivinar donde el motor si acierta.
 *</ol>
 *
 * <p><b>Lo que este comprobador NO prueba, y por que.</b> El bucle entero del
 * apanyo — activar la fuente, que el motor pida su {@code {1}}, pagarlo y
 * completar el coste — no se puede comprobar sin ventana: en modo automatico
 * cada fase dura milisegundos, asi que no hay hueco en el que lanzar un
 * hechizo sea legal, y el pago no llega a empezar nunca. Se intento sondeando
 * cada 120 ms y lanzando el hechizo a mano con
 * {@code playChosenSpellAbility}, y no se caza. Eso se prueba <b>jugando</b>,
 * con {@code run.cmd ui --live --filter-land} y el interruptor de Ajustes
 * encendido (o {@code -Dneo.blindMana=true}).
 *
 * <p>Por eso el interruptor viene <b>apagado</b>: lo que si esta demostrado es
 * el hueco del motor y que lo reconocemos bien, no que el apanyo lo resuelva.
 *
 * <p>Se ejecuta con {@code run.cmd filtercheck}.
 */
public final class FilterCheck {

    private FilterCheck() {
    }

    private static int passed;
    private static int failed;

    private static final String PRAIRIE = "Sungrass Prairie|Set:TDC";
    private static final String FOREST = "Forest|Set:M21";
    private static final String PLAINS = "Plains|Set:M21";

    /** Cuesta verde y blanco: hacen falta los dos colores a la vez. */
    private static final String SPELL = "Watchwolf|Set:RAV";
    private static final String SPELL_NAME = "Watchwolf";

    private static final String WASTES = "Wastes";
    private static final String PRISM = "Prophetic Prism|Set:CMR";
    /** {2}{U}: con tierras incoloras, solo se paga filtrando. */
    private static final String BLUE = "Divination";
    private static final String BLUE_NAME = "Divination";

    public static void run() {
        passed = 0;
        failed = 0;

        final Probe filter = probe("filtro", FOREST + ";" + PRAIRIE, SPELL, SPELL_NAME, false);
        final Probe control = probe("control", FOREST + ";" + PLAINS, SPELL, SPELL_NAME, false);
        // FilterCast (01-11-2026, Discord: un Tron de pauper con Prophetic
        // Prism): tres Wastes y el Prisma pagan Divination ({2}{U}); con dos
        // no llega. El motor no la ilumina; FilterCast si, y solo la primera.
        final Probe prism = probe("prisma", WASTES + ";" + WASTES + ";" + WASTES + ";" + PRISM,
                BLUE, BLUE_NAME, false);
        final Probe short2 = probe("prisma-corto", WASTES + ";" + WASTES + ";" + PRISM,
                BLUE, BLUE_NAME, false);

        check(filter.seen, "la posicion del filtro arranco");
        check(control.seen, "la posicion de control arranco");
        // Card-Forge lo arreglo el 10-10-2026 (#12179, "AI: pay for a mana
        // ability with a mana cost that is activated on its own"): hasta
        // entonces esto comprobaba lo contrario, que el hueco seguia ahi, y se
        // puso en rojo justo ese dia. Ahora vigila que no vuelva.
        check(filter.autoAvailable,
                "el motor YA enciende el Auto con la tierra de filtro"
                + " (Card-Forge lo arreglo el 10-10-2026; si vuelve a fallar, el apanyo de Ajustes sigue ahi)");
        check(filter.canPay, "y cree que si puede pagar con ella");
        check(control.autoAvailable, "y en cambio SI lo enciende con dos tierras normales");
        check(control.canPay, "y cree que si puede pagar");

        check(filter.blind.contains("Sungrass Prairie"),
                "FilterSources encuentra la Pradera Hierbasol");
        check(filter.blind.size() == 1,
                "y no senyala nada mas de esa mesa (encontro: " + filter.blind + ")");
        check(control.blind.isEmpty(),
                "y no senyala una tierra normal (encontro: " + control.blind + ")");

        check(prism.seen && short2.seen, "las dos mesas del Prisma arrancaron");
        // Card-Forge lo arreglo el 15-11-2026 (#12894, "AI mana payment: use
        // abilities that fix color (e.g. Chromatic Star)"): desde entonces el
        // motor ya la paga y la ilumina el solo, y FilterCast no tiene nada que
        // anyadir. Lo que se vigila es que SE VEA jugable, la ponga quien la ponga.
        check(prism.canPay || prism.filtered.contains(BLUE_NAME),
                "Divination se ve jugable con tres Wastes y Prophetic Prism (el motor la paga: "
                + prism.canPay + "; FilterCast: " + prism.filtered + ")");
        check(!short2.filtered.contains(BLUE_NAME) && !short2.canPay,
                "y no con dos Wastes, que no llegan (FilterCast: " + short2.filtered
                + "; el motor la paga: " + short2.canPay + ")");

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(
                    failed + " comprobacion(es) de fuentes ciegas han fallado");
        }
    }

    /** Lo que se saca de una posicion. */
    private static final class Probe {
        private boolean seen;
        private boolean autoAvailable;
        private boolean canPay;
        private boolean castTheSpell;
        private final List<String> blind = new ArrayList<>();
        private final List<String> filtered = new ArrayList<>();
        private String spellName;
    }

    /** El motor avisa en su propio hilo, y mientras no se le conteste no sigue. */
    public static final class Listener {
        private final NeoMatchUI ui;
        private final AtomicBoolean done;
        private final Probe out;

        private Listener(final NeoMatchUI ui, final AtomicBoolean done, final Probe out) {
            this.ui = ui;
            this.done = done;
            this.out = out;
        }

        @com.google.common.eventbus.Subscribe
        public void onPhase(final forge.game.event.GameEventTurnPhase e) {
            final Player me = human(ui);
            if (!done.get() && e.phase() == forge.game.phase.PhaseType.MAIN1 && me != null
                    && ui.getGameView().getGame().getPhaseHandler().isPlayerTurn(me)) {
                inspect(ui, done, out);
            }
        }
    }

    private static Probe probe(final String title, final String battlefield, final String spell,
                               final String spellName, final boolean withFix) {
        final Probe out = new Probe();
        out.spellName = spellName;
        final AtomicBoolean done = new AtomicBoolean(false);
        final AtomicBoolean alive = new AtomicBoolean(true);
        final NeoMatchUI[] gui = new NeoMatchUI[1];

        NeoMatchUI.setBlindSourceFallback(withFix);

        // Se pregunta desde el hilo de la partida, al entrar en tu primera principal.
        // Hasta el 27-12-2026 lo hacia este sondeo desde fuera, con la partida
        // corriendo: en un ordenador cargado llegaba con las tierras a medias.
        final boolean[] listening = new boolean[1];
        final Thread poller = new Thread(() -> {
            while (alive.get()) {
                try {
                    if (!listening[0] && human(gui[0]) != null) {
                        gui[0].getGameView().getGame().subscribeToEvents(new Listener(gui[0], done, out));
                        listening[0] = true;
                    }
                    watchForCast(gui[0], out);

                    Thread.sleep(listening[0] ? 120L : 5L);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (final RuntimeException e) {
                    // Todavia no hay partida, o el motor esta a medias: se reintenta.
                }
            }
        }, "filtercheck-" + title);
        poller.setDaemon(true);
        // Lo que ilumina FilterCast lo mira SafeActions en el hilo del motor,
        // al empezar cada prioridad: se lee de ahi, no desde este sondeo.
        FilterCast.resetForTest();

        final TutorialLesson lesson = position(battlefield, spell);
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 30, null, withFix, ui -> {
                    gui[0] = ui;
                    poller.start();
                });
        alive.set(false);
        out.filtered.addAll(FilterCast.seen());
        NeoMatchUI.setBlindSourceFallback(false);
        return out;
    }

    private static TutorialLesson position(final String battlefield, final String spell) {
        return new TutorialLesson("filtro", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + battlefield,
                "humanhand=" + spell,
                "humanlibrary=" + FOREST + ";" + FOREST + ";" + FOREST,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=",
                "ailibrary=" + PLAINS + ";" + PLAINS + ";" + PLAINS,
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
    }

    /** Ha llegado el hechizo a la mesa: es lo que prueba que el pago se completo. */
    private static void watchForCast(final NeoMatchUI ui, final Probe out) {
        final Player me = human(ui);
        if (me == null) {
            return;
        }
        for (final Card c : me.getCardsIn(ZoneType.Battlefield).threadSafeIterable()) {
            if (SPELL_NAME.equals(c.getName())) {
                out.castTheSpell = true;
            }
        }
    }

    private static Player human(final NeoMatchUI ui) {
        if (ui == null || ui.getGameView() == null) {
            return null;
        }
        final Game game = ui.getGameView().getGame();
        if (game == null) {
            return null;
        }
        for (final Player p : game.getPlayers()) {
            if (!p.isAI()) {
                return p;
            }
        }
        return null;
    }

    private static void inspect(final NeoMatchUI ui, final AtomicBoolean done, final Probe out) {
        final Player me = human(ui);
        if (me == null || me.getCardsIn(ZoneType.Battlefield).isEmpty()
                || me.getCardsIn(ZoneType.Hand).isEmpty()) {
            return;
        }
        final Game game = ui.getGameView().getGame();
        Card spell = null;
        for (final Card c : me.getCardsIn(ZoneType.Hand)) {
            if (out.spellName.equals(c.getName())) {
                spell = c;
            }
        }
        if (spell == null || spell.getFirstSpellAbility() == null) {
            return;
        }
        final SpellAbility sa = spell.getFirstSpellAbility();
        sa.setActivatingPlayer(me);

        // Exactamente lo que hace InputPayMana para decidir si enciende "Auto".
        final ManaCostBeingPaid cost = new ManaCostBeingPaid(spell.getManaCost());
        final Object[] sources = new Object[1];
        final boolean[] can = new boolean[1];
        me.runWithController(() -> {
            sources[0] = ComputerUtilMana.getManaSourcesToPayCost(cost, sa, me, false);
            can[0] = ComputerUtilMana.canPayManaCost(sa, me, 0, false);
        }, new PlayerControllerAi(game, me, me.getOriginalLobbyPlayer()));

        out.autoAvailable = sources[0] != null;
        out.canPay = can[0];
        for (final Card c : FilterSources.of(game, me)) {
            out.blind.add(c.getName());
        }
        out.seen = true;
        done.set(true);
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
