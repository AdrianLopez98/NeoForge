package forge.neo.ascent;

import java.util.List;
import java.util.Random;

import forge.deck.Deck;
import forge.neo.NeoText;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;

/**
 * La Horda dentro de Ascenso: el evento en el que apuestas unas vidas y te
 * plantas ante una horda pequenya (Discord, justincasen1, 27-12-2026: <i>"you
 * could do an random event against a horde deck. Smaller horde deck"</i>).
 *
 * <p>Es la unica opcion de un evento que se juega en la mesa, y por eso guarda
 * la regla de todos ellos: <b>un evento nunca mata</b>. Se empieza con
 * {@link #LIFE} vidas, no con las de la run, y las que queden no se apuntan. Lo
 * que se juega es la apuesta: {@link AscentEvent} la cobra al aceptar, asi que
 * cerrar el juego o irse de la mesa es perderla, y {@link #settle} la devuelve
 * con el premio si ganas.
 *
 * <p>Que horda, sus cartas y el premio salen de la semilla del nodo, como todo
 * en el modo. Sin JavaFX: Android monta la partida con {@link #battle}.
 */
public final class AscentHorde {

    /** Las vidas de la run que te juegas. */
    public static final int STAKE = 6;
    /** Los creditos que da ganar, ademas de la reliquia rara. */
    public static final int CREDITS = 100;
    /** Con cuantas vidas empiezas esa partida, en los dos modos. */
    public static final int LIFE = 40;

    private AscentHorde() {
    }

    /**
     * Desde que acto sale (Ana, 27-12-2026): el mazo del primero no esta para
     * hordas. Y son flojas a proposito, tambien pedido por el.
     */
    static final int FIRST_ACT = 2;
    /** Cuantos turnos tienes antes de que llegue: los del nivel facil de la Horda. */
    private static final int SETUP_TURNS = 6;

    /**
     * Cuantas cartas trae. Eran 20 y 25 cuando se le podia pegar antes de que
     * llegara; desde que no (29-12-2026, {@link HordeBattle#raid}), con 20 en el
     * acto 2 la IA ganaba 4 de 14 en Estandar. Con 15 gana 20 de 32.
     */
    private static int cards(final AscentRun run) {
        // -Dneo.ascent.hordeCards=0: se rinde en su primer turno (para ver la victoria).
        return Integer.getInteger("neo.ascent.hordeCards", run.getAct() <= FIRST_ACT ? 15 : 20);
    }

    /** La horda de ese nodo, siempre la misma, con tu mazo de la run enfrente y tus reliquias. */
    public static HordeBattle battle(final AscentRun run, final AscentNode node) {
        final Random rnd = rng(run, node);
        final List<Horde> all = Horde.everything();
        final Horde horde = all.get(rnd.nextInt(all.size()));
        return HordeBattle.raid(horde, Integer.getInteger("neo.ascent.hordeTurns", SETUP_TURNS), cards(run), LIFE, format(run),
                NeoText.get("horde.name." + horde.getId()), rnd, AscentBattle.relicCards(run));
    }

    public static NeoFormat format(final AscentRun run) {
        return run.getMode() == AscentRun.Mode.COMMANDER ? NeoFormat.COMMANDER : NeoFormat.ESTANDAR;
    }

    /**
     * Juega la partida en el escritorio.
     *
     * @return si ganaste
     */
    public static boolean fight(final AscentRun run, final AscentNode node, final NeoMatchUI.Mode mode,
                                final int timeoutSecs, final TableBinder binder) {
        return fight(run, battle(run, node), mode, timeoutSecs, binder);
    }

    /** Con una horda ya montada: para la prueba, que necesita una que se gane seguro. */
    public static boolean fight(final AscentRun run, final HordeBattle battle, final NeoMatchUI.Mode mode,
                                final int timeoutSecs, final TableBinder binder) {
        final Deck yours = AscentDecks.load(run);
        if (yours == null) {
            throw new IllegalStateException("la run no tiene mazo guardado: " + run.getDeckName());
        }
        System.out.println("[ascenso] evento: " + battle.getHorde() + ", " + battle.getDeck().getMain().countAll()
                + " cartas, " + SETUP_TURNS + " turnos");
        final boolean autoMana = mode != NeoMatchUI.Mode.HUMAN
                || forge.neo.NeoSettings.autoPayMana() || Boolean.getBoolean("neo.autoPay");
        return AscentBattle.won(NeoGame.play(yours, 1, mode, timeoutSecs, false, binder, "Default", autoMana,
                format(run), battle.seatDecks(), 1, battle,
                // ROGUE y no ASCENT: un solo boton, "Continuar". El de Ascenso, al
                // perder, dice "Volver al menu", y aqui la run sigue.
                NeoMatchUI.Ending.ROGUE));
    }

    /**
     * La partida ha acabado. Si la ganaste, la apuesta vuelve y te llevas una
     * reliquia rara y {@link #CREDITS} creditos; si no quedan raras, el doble.
     *
     * @return lo que ha pasado, para la pantalla del evento
     */
    public static AscentEvent.Outcome settle(final AscentRun run, final AscentNode node, final boolean won) {
        if (!won) {
            return new AscentEvent.Outcome("ascent.event.res.hordeLost", AscentEvent.Extra.NONE, STAKE);
        }
        run.heal(STAKE);
        final AscentRelic relic = AscentRewards.relic(run, AscentRelic.Rarity.RARE, rng(run, node), true);
        if (relic == null || !run.addRelic(relic)) {
            run.addCredits(2 * CREDITS);
            return new AscentEvent.Outcome("ascent.event.res.hordeWonCredits", AscentEvent.Extra.NONE, 2 * CREDITS);
        }
        run.addCredits(CREDITS);
        return new AscentEvent.Outcome("ascent.event.res.hordeWon", AscentEvent.Extra.NONE,
                relic.getCardName(), CREDITS);
    }

    /** La partida no ha llegado a jugarse por un fallo nuestro: la apuesta vuelve. */
    public static void refund(final AscentRun run) {
        run.heal(STAKE);
    }

    /** Otro azar que el del evento: si no, la horda dependeria de lo que ya haya tirado el. */
    private static Random rng(final AscentRun run, final AscentNode node) {
        return new Random(AscentEvent.rng(run, node).nextLong() ^ 0x4F1BBCDCBFA53E0BL);
    }
}
