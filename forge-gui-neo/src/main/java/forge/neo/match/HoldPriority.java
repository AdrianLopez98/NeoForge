package forge.neo.match;

import java.util.function.Consumer;

import forge.game.GameType;
import forge.gamemodes.match.YieldController;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputLockUI;
import forge.interfaces.IGameController;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.neo.NeoSettings;
import forge.player.PlayerControllerHuman;

/**
 * "Pasar todo hasta que mantenga un boton" ({@link NeoSettings#HOLD_PRIORITY},
 * apagado de fabrica). Discord, 28-12-2026 (Lombriz), como el Duel Transer de
 * Yu-Gi-Oh!: <i>"a setting that disables all priority until you hold A, which
 * stops the game on your next priority instance"</i>.
 *
 * <p>La prioridad se pasa sola AUNQUE puedas responder, y sin mirar las paradas
 * del rail; se para siempre en tu primera fase principal y donde te toque
 * mientras mantienes el boton (la tecla de {@code NeoShortcuts}, View/Share en
 * el mando, el boton de la mesa en el movil).
 *
 * <p>No es otro mecanismo de pase: es un veredicto mas de
 * {@code SafeActions.Guarded}, al lado de "no saltarse mis fases principales" y
 * de "pasar tras lanzar". Solo contesta a la PRIORIDAD. Atacantes, bloqueos,
 * objetivos y elecciones los pide el motor por otro lado y no lo miran nunca:
 * por eso no se hace con los pases del {@code YieldController} ("Fin de turno"),
 * que si se saltan declarar atacantes.
 *
 * <p>Clase pura, compartida con Android. {@code run.cmd holdprioritycheck}.
 */
public final class HoldPriority {

    private HoldPriority() {
    }

    /** Lo que se hace con UNA prioridad. */
    enum Verdict {
        /** Lo de siempre: el ajuste no tiene nada que decir. */
        NONE,
        STOP,
        PASS
    }

    /**
     * Con combate de por medio, lo que se espera antes de pasar para que de
     * tiempo a pulsar. En lo demas son las pausas que Forge ya hace al pasar
     * solo ({@code FControlGamePlayback}), pero escuchando.
     */
    static final long COMBAT_MS = 800;

    private static volatile boolean held;
    private static volatile Consumer<Boolean> listener;

    /**
     * Si el pase automatico de Forge no cuenta. En el PC si: apagado (Ajustes o
     * "Control total") es "la paso yo", y manda. En Android esa preferencia es
     * el reves de "Pararse cuando pasa algo importante" y no quiere decir eso.
     */
    public static volatile boolean ignoresAutoPass;

    /** Solo pruebas: las suyas son posiciones preparadas, que son "puzles". */
    static volatile boolean inPuzzles;

    public static boolean on() {
        return NeoSettings.getBool(NeoSettings.HOLD_PRIORITY, false);
    }

    /**
     * El boton, apretado o soltado. Quien lo aprieta tiene que soltarlo tambien
     * al perder la ventana: si no, la partida se pararia en todas partes.
     */
    public static void hold(final boolean down) {
        final boolean now = down && on();
        if (now == held) {
            return;
        }
        held = now;
        final Consumer<Boolean> l = listener;
        if (l != null) {
            l.accept(now);
        }
    }

    public static boolean held() {
        return held;
    }

    /** Quien lo ensenya en la mesa. Uno: no puede guardarse ninguna pantalla. */
    public static void setListener(final Consumer<Boolean> l) {
        listener = l;
    }

    /** Si vale en el asiento de {@code gc}: el ajuste, y que no sea de los de {@link #apart}. */
    static boolean active(final PlayerControllerHuman gc) {
        final YieldController y = gc.getYieldController();
        return on() && (ignoresAutoPass || y.getBoolPref(FPref.YIELD_AUTO_PASS_NO_ACTIONS)) && !apart(gc);
    }

    /**
     * Si esta puesto y ahora mismo el motor no te pregunta nada: cuando Android
     * ofrece su boton, en el hueco que deja el de pasar.
     */
    public static boolean waiting(final IGameController controller) {
        if (!on() || !(controller instanceof PlayerControllerHuman gc)) {
            return false;
        }
        final Input in = gc.getInputQueue().getInput();
        return (in == null || in instanceof InputLockUI) && active(gc) && !gc.getGame().isGameOver();
    }

    private static boolean apart(final PlayerControllerHuman gc) {
        return gc.isMacroActive() || gc.isRemoteClient()
                || gc.getGui() instanceof forge.gamemodes.net.server.RemoteClientGuiGame
                || HotSeatGui.unwrap(gc.getGui()) != null
                || gc.getGame().getRules().getGameType() == GameType.Puzzle && !inPuzzles;
    }

    /**
     * La regla, sin partida.
     *
     * @param active   el ajuste, y donde se aplica: no repitiendo una macro, ni
     *                 en el asiento de un invitado en red (seria el ajuste del
     *                 anfitrion), ni con varias personas en el mismo aparato, ni
     *                 en el tutorial y los puzles
     * @param held     el boton mantenido
     * @param yielding "Fin de turno" o "Resolverlo todo" puestos
     * @param keep     ya estabas parado y lo que has hecho no ha ido a la pila
     *                 (girar una tierra, cancelar un pago, deshacer)
     * @param myMain   tu fase principal, con la pila vacia
     */
    static Verdict decide(final boolean active, final boolean held, final boolean yielding,
                          final boolean keep, final boolean myMain) {
        if (!active) {
            return Verdict.NONE;
        }
        if (held) {
            return Verdict.STOP;
        }
        if (yielding) {
            return Verdict.NONE;
        }
        return keep || myMain ? Verdict.STOP : Verdict.PASS;
    }
}
