package forge.neo.adventure;

/**
 * Las cuentas de {@link WindowFollow}, sin libGDX, para comprobarlas en
 * {@link AdventureMacCheck} sin abrir ventanas.
 *
 * <p>28-12-2026: en Mac, Forge calcula su HUD, sus dialogos y su mundo UNA vez,
 * al arrancar; al redimensionar o cambiar de pantalla se quedaban con las
 * medidas de entonces. Ver {@link WindowFollow}.
 */
final class WindowFit {

    /** Lo que tiene que llevar quieta la ventana antes de reajustar. */
    static final long SETTLE_MS = 500;

    private WindowFit() {
    }

    /** Solo en Mac: en Windows y Linux la Aventura se queda como estaba. */
    static boolean armsHere() {
        return forge.neo.platform.NeoOs.MAC;
    }

    /**
     * Los argumentos del lanzador de Forge con {@code landscape} en Mac. Con
     * {@code width=} y {@code height=} (los pasa NeoForge) {@code GameLauncher}
     * decide la orientacion por ellos, y una ventana alta abria la Aventura en
     * modo vertical de movil (28-12-2026, en un monitor externo: camara 270x480).
     * Con landscape y una ventana alta, GameLauncher intercambia ancho y alto;
     * WindowPlacement le devuelve su tamanyo (o la maximiza) y el vigia
     * ({@link WindowFollow}) reajusta el contenido.
     */
    static String[] withLandscape(final String[] args, final boolean mac) {
        if (!mac) {
            return args;
        }
        for (final String a : args) {
            if ("landscape".equalsIgnoreCase(a)) {
                return args;
            }
        }
        final String[] out = java.util.Arrays.copyOf(args, args.length + 1);
        out[args.length] = "landscape";
        return out;
    }

    /** Cuando reajustar: la ventana lleva SETTLE_MS igual y no es lo ultimo ajustado. */
    static final class Settle {

        private final int[] seen = new int[4];
        private final int[] applied = new int[4];
        private boolean hasSeen;
        private boolean hasApplied;
        private long since;

        /** Lo que Forge ya conoce: hasta que la ventana sea otra cosa, no se toca. */
        void baseline(final int w, final int h, final int pw, final int ph) {
            set(applied, w, h, pw, ph);
            hasApplied = true;
        }

        /**
         * true = reajustar ahora, una vez. {@code now} en milisegundos de un
         * reloj que no va hacia atras ({@code System.nanoTime() / 1_000_000}).
         */
        boolean sample(final int w, final int h, final int pw, final int ph, final long now) {
            if (w <= 0 || h <= 0 || pw <= 0 || ph <= 0) {
                return false;
            }
            if (!hasSeen || !same(seen, w, h, pw, ph)) {
                set(seen, w, h, pw, ph);
                hasSeen = true;
                since = now;
                return false;
            }
            if (now - since < SETTLE_MS || (hasApplied && same(applied, w, h, pw, ph))) {
                return false;
            }
            set(applied, w, h, pw, ph);
            hasApplied = true;
            return true;
        }

        private static boolean same(final int[] a, final int w, final int h, final int pw, final int ph) {
            return a[0] == w && a[1] == h && a[2] == pw && a[3] == ph;
        }

        private static void set(final int[] a, final int w, final int h, final int pw, final int ph) {
            a[0] = w;
            a[1] = h;
            a[2] = pw;
            a[3] = ph;
        }
    }
}
