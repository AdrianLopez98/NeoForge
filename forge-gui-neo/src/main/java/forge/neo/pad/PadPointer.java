package forge.neo.pad;

/**
 * El mando hecho raton: de la lectura de un instante al movimiento del puntero y
 * los clics. Clase pura y compartida con Android por el jar; {@code run.cmd
 * padcheck}.
 *
 * <p><b>Por que un puntero y no saltar de carta en carta</b> (Ana, 23-12-2026):
 * asi vale para TODAS las pantallas sin tocar ninguna. Quien la usa no sabe que
 * hay un mando; ve el raton de siempre.
 */
public final class PadPointer {

    /** Lo que se le pide a la plataforma. */
    public interface Output {
        /** Mueve el puntero, en las unidades de {@code height}. */
        void move(double dx, double dy);

        /** El boton principal, apretado o soltado: mantenerlo arrastra. */
        void press(boolean down);

        /** Giro de rueda, en muescas; positivo baja. */
        void scroll(int notches);

        void action(PadAction action);

        /** {@link #HOLD} apretado o soltado. No es una accion: cuenta mientras dura. */
        default void hold(final boolean down) {
        }
    }

    /** Pararse en la proxima prioridad ({@code forge.neo.match.HoldPriority}). */
    public static final int HOLD = PadState.SELECT;

    /** Por debajo de esto la palanca esta quieta: todas bailan un poco. */
    static final double DEAD = 0.18;
    /** Altos de pantalla por segundo con la palanca a fondo, a velocidad 1. */
    static final double SPEED = 0.75;
    private static final double FAST = 2.0;
    private static final double SLOW = 0.35;
    /** Muescas de rueda por segundo a fondo. */
    private static final double WHEEL = 14;
    private static final double TRIGGER = 0.4;
    /** Un parentesis largo entre lecturas (un tiron) no puede ser un salto. */
    static final double MAX_DT = 0.05;

    private final Output out;
    private int before;
    private boolean armed;
    private boolean pressed;
    private boolean holding;
    private double wheel;

    public PadPointer(final Output out) {
        this.out = out;
    }

    /**
     * Olvida lo pulsado y suelta el clic si estaba apretado. Al perder el foco,
     * al desconectarse el mando o al apagarlo. Tras esto no se hace caso a ningun
     * boton hasta que se suelten TODOS: el que se pulso en otra ventana no puede
     * acabar siendo un clic en esta.
     */
    public void reset() {
        if (pressed) {
            pressed = false;
            out.press(false);
        }
        if (holding) {
            holding = false;
            out.hold(false);
        }
        armed = false;
        wheel = 0;
    }

    /**
     * @param seconds desde la lectura anterior
     * @param height  alto de la ventana, en la unidad en que se quiere el movimiento
     * @param speed   el ajuste de velocidad (1 = normal)
     */
    public void update(final PadState s, final double seconds, final double height, final double speed) {
        if (!armed) {
            if (s.buttons != 0) {
                return;
            }
            armed = true;
            before = 0;
        }
        final double dt = Math.max(0, Math.min(seconds, MAX_DT));

        final double magnitude = Math.hypot(s.leftX, s.leftY);
        double dx = 0;
        double dy = 0;
        if (magnitude > DEAD) {
            // Al cuadrado: cerca del centro va fino, que es donde se apunta.
            final double k = Math.min(1, (magnitude - DEAD) / (1 - DEAD));
            final double v = k * k * SPEED;
            dx = s.leftX / magnitude * v;
            dy = s.leftY / magnitude * v;
        }
        // La cruceta, el pulso fino: siempre despacio.
        final double nudge = SPEED * 0.16;
        dx += (s.has(PadState.RIGHT) ? nudge : 0) - (s.has(PadState.LEFT) ? nudge : 0);
        dy += (s.has(PadState.DOWN) ? nudge : 0) - (s.has(PadState.UP) ? nudge : 0);
        if (dx != 0 || dy != 0) {
            double k = height * speed * dt;
            if (s.r2 > TRIGGER) {
                k *= FAST;
            } else if (s.l2 > TRIGGER) {
                k *= SLOW;
            }
            out.move(dx * k, dy * k);
        }

        final double turn = Math.abs(s.rightY) > DEAD
                ? Math.signum(s.rightY) * (Math.abs(s.rightY) - DEAD) / (1 - DEAD) : 0;
        if (turn == 0) {
            wheel = 0;
        } else {
            wheel += turn * WHEEL * dt;
            final int notches = (int) wheel;
            if (notches != 0) {
                wheel -= notches;
                out.scroll(notches);
            }
        }

        final int down = s.buttons & ~before;
        final int up = before & ~s.buttons;
        before = s.buttons;
        if (holding != s.has(HOLD)) {
            holding = !holding;
            out.hold(holding);
        }
        // Antes el movimiento que el clic: se pulsa donde se ve el puntero.
        if ((down & PadState.SOUTH) != 0) {
            pressed = true;
            out.press(true);
        } else if ((up & PadState.SOUTH) != 0 && pressed) {
            pressed = false;
            out.press(false);
        }
        if (pressed) {
            // Con algo cogido, los demas botones no hacen nada.
            return;
        }
        for (final PadAction a : PadAction.values()) {
            if ((down & a.button()) != 0) {
                out.action(a);
            }
        }
    }
}
