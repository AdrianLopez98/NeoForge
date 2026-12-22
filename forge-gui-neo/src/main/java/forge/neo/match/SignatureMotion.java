package forge.neo.match;

/**
 * <b>La coreografia de la firma de un comandante</b>, en numeros: donde esta
 * cada uno de sus dibujos ({@link SignatureSprite}) en cada instante de la
 * entrada. La pintan las dos interfaces igual porque la cuenta es esta, y vive
 * en el jar por eso. Ninguna guarda estado por fotograma: todo sale del
 * instante y de unos parametros sorteados una vez con semilla fija.
 *
 * <p>Cada dibujo se pinta trasladado a {@code X,Y} (donde cae su base),
 * girado {@code ROT} grados en el sentido del reloj (0 = punta hacia arriba)
 * y escalado {@code LEN/UNIT} a lo largo y {@code LEN/UNIT*FLIP} a lo ancho.
 */
public interface SignatureMotion {

    int X = 0;
    int Y = 1;
    int ROT = 2;
    int LEN = 3;
    int FLIP = 4;
    int ALPHA = 5;
    int STRIDE = 6;

    /** Cuantos dibujos lleva. */
    int count();

    /** Que dibujo es el {@code i}. */
    SignatureSprite sprite(int i);

    /** Si se pinta grande (de la imagen grande): el ala, los tajos. */
    boolean big(int i);

    /** Si va por delante de la carta grande (los demas, por detras). */
    boolean inFront(int i);

    /**
     * El instante {@code t} (segundos desde que empieza la entrada).
     *
     * @param duration lo que dura la entrada entera
     * @param cardX centro de la carta grande ahora
     * @param cardY centro de la carta grande ahora
     * @param cardW ancho de la carta grande ahora (ya escalada)
     * @param cardH alto de la carta grande ahora (ya escalada)
     * @param landAt cuando se posa en su sitio
     * @param slotX centro de su sitio en la mesa (NaN si no se sabe)
     * @param slotY centro de su sitio en la mesa
     * @param slotH alto de su sitio en la mesa
     * @param out {@link #count()} * {@link #STRIDE} numeros
     */
    void frame(double t, double duration, double cardX, double cardY, double cardW, double cardH, double landAt,
            double slotX, double slotY, double slotH, double[] out);

    // ------------------------------------------------------------------
    // Lo que comparten las coreografias.

    static void put(final double[] out, final int i, final double x, final double y, final double rot,
            final double len, final double flip, final double alpha) {
        final int o = i * STRIDE;
        out[o + X] = x;
        out[o + Y] = y;
        out[o + ROT] = rot;
        out[o + LEN] = len;
        out[o + FLIP] = flip;
        out[o + ALPHA] = alpha;
    }

    /** Pone un dibujo de largo {@code len} con su CENTRO en (cx, cy): la forma gira por su base. */
    static void putCentered(final double[] out, final int i, final double cx, final double cy, final double rot,
            final double len, final double flip, final double alpha) {
        final double rad = Math.toRadians(rot);
        put(out, i, cx - Math.sin(rad) * len / 2, cy + Math.cos(rad) * len / 2, rot, len, flip, alpha);
    }

    /**
     * UN TAJO: su resplandor (dibujo {@code i}) y su filo (el siguiente). Barre
     * girando unos grados, como un brazo que pega, y al irse el filo se afina
     * antes de que se apague el resplandor.
     *
     * @param u lo que hace que empezo
     * @param hold cuanto se queda entero antes de apagarse
     */
    static void slash(final double[] out, final int i, final double midX, final double midY, final double angle,
            final double len, final double u, final double hold) {
        final double gone = (u - hold) / 0.26;
        if (u <= 0 || gone >= 1) {
            hide(out, i);
            hide(out, i + 1);
            return;
        }
        final double g = easeOutCubic(clamp01(u / 0.08));
        final double rot = angle - 20 * (1 - easeOutCubic(clamp01(u / 0.13)));
        final double left = 1 - clamp01(gone);
        final double rad = Math.toRadians(rot);
        // Se va un poco hacia donde corta.
        final double push = len * 0.05 * easeOutCubic(clamp01(u / 0.3));
        final double bx = midX - Math.sin(rad) * len / 2 + Math.cos(rad) * push;
        final double by = midY + Math.cos(rad) * len / 2 + Math.sin(rad) * push;
        put(out, i, bx, by, rot, len * g, 0.75 + 0.35 * left, 0.95 * left);
        put(out, i + 1, bx, by, rot, len * g, 1.25 * (0.25 + 0.75 * left), Math.min(1, 1.6 * left));
    }

    /** UN RAYO: cae entero, parpadea una vez (del otro lado, que parece otro) y se apaga. */
    static void strike(final double[] out, final int i, final double midX, final double midY, final double angle,
            final double len, final double u) {
        if (u <= 0 || u >= 0.36) {
            hide(out, i);
            hide(out, i + 1);
            return;
        }
        final double on = u < 0.05 ? 1 : u < 0.08 ? 0.25 : clamp01(1 - (u - 0.13) / 0.23);
        final double side = u < 0.065 ? 1 : -1;
        final double rad = Math.toRadians(angle);
        final double bx = midX - Math.sin(rad) * len / 2;
        final double by = midY + Math.cos(rad) * len / 2;
        put(out, i, bx, by, angle, len, 1.15 * side, 0.9 * on);
        put(out, i + 1, bx, by, angle, len, side, on);
    }

    static void hide(final double[] out, final int i) {
        put(out, i, 0, 0, 0, 0, 1, 0);
    }

    static double clamp01(final double v) {
        return v < 0 ? 0 : v > 1 ? 1 : v;
    }

    static double easeOutCubic(final double p) {
        final double q = 1 - p;
        return 1 - q * q * q;
    }
}
