package forge.neo.match;

/**
 * <b>Las caras del dado planar</b>, dibujadas: lo comparten el escritorio
 * ({@code forge.neo.ui.DiceRoll}) y NeoForge Android ({@code Dados.kt}), por el
 * jar. Clase pura, sin JavaFX y sin API que Android no tenga en la 26.
 *
 * <p>Discord, 03-12-2026: el dado planar salia como un d6 con numeros (1 caos,
 * 6 viaje, y del 2 al 5 cuando no pasa nada), asi que un "3" no decia nada y
 * parecia que el dado fallaba. El de verdad tiene <b>cuatro caras en blanco</b>,
 * una de <b>caos</b> y una de <b>viaje</b>, y eso es lo que se pinta.
 *
 * <p>Los simbolos son rutas SVG sobre una caja de 100 x 100, solo con lineas
 * rectas (M, L, Z) para que las lean igual {@code SVGPath} y el
 * {@code PathParser} de Compose, y todas con el mismo sentido de giro salvo los
 * agujeros, que van al reves (relleno {@code NON_ZERO}). Los saca un script de
 * Python a partir de arcos y espirales; no se retocan a mano.
 *
 * <p>Los dos estan calcados de las fotos del dado de verdad que mandaron
 * por Discord: el de caos (Forge lo trae como {@code {CHAOS}}, pero a 40 px)
 * y el del planeswalker. El 03-12-2026 el de viaje era un portal, por no
 * meter el simbolo de Wizards; Ana: <i>"si ya tenemos los simbolos de mana
 * en algunos lados, mete el de Planeswalker"</i>.
 */
public final class PlanarDieArt {

    private PlanarDieArt() {
    }

    /** Lo que ha salido, en minusculas: lo mismo que va detras de {@code dice.planar.}. */
    public static final String CHAOS = "chaos";
    public static final String PLANESWALK = "planeswalk";
    public static final String BLANK = "blank";

    /** El simbolo de caos, en una caja de 100 x 100. */
    public static final String CHAOS_PATH = "M41.1 8.2 L38.9 8.8 L36.7 9.5 L34.6 10.2 L32.5 11.1 L30.4 12.1 L28.4 13.2 L26.5 14.4 L24.6 15.7 "
            + "L22.8 17.1 L21.1 18.6 L19.5 20.2 L17.9 21.9 L16.4 23.6 L15.1 25.4 L13.8 27.3 L12.6 29.3 L11.5 "
            + "31.3 L10.6 33.4 L9.7 35.5 L9 37.6 L8.4 39.8 L7.9 42.1 L7.5 44.3 L7.2 46.6 L7 48.9 L7 51.2 L7.1 "
            + "53.5 L7.3 55.8 L7.7 58.1 L8.1 60.3 L8.7 62.6 L9.4 64.8 L10.2 66.9 L11.1 69 L12.1 71.1 L13.3 73.1 "
            + "L14.5 75.1 L15.9 77 L17.3 78.8 L18.9 80.5 L20.5 82.2 L22.3 83.7 L24.1 85.2 L26 86.6 L27.9 87.9 "
            + "L30 89 L32.1 90.1 L34.2 91.1 L36.4 91.9 L39.5 92.7 L42.5 92.2 L44 91.9 L45.5 91.4 L46.9 90.9 "
            + "L48.2 90.2 L49.4 89.3 L50.5 88.3 L51.5 87.2 L52.4 85.9 L53.1 84.6 L53.6 83.2 L54 81.7 L54.3 80.2 "
            + "L54.4 78.7 L54.4 77.2 L54.8 75.8 L55 74.4 L55.3 72.9 L55.4 71.3 L55.5 69.8 L55.6 68.2 L55.6 66.5 "
            + "L55.5 64.8 L55.4 63.1 L55.2 61.3 L54.9 59.5 L54.6 57.6 L54.3 55.7 L53.9 53.7 L53.5 51.7 L49 52.6 "
            + "L49.4 54.6 L49.6 56.4 L49.8 58.3 L50 60 L50.1 61.7 L50.2 63.4 L50.2 64.9 L50.1 66.5 L50 67.9 "
            + "L49.9 69.3 L49.7 70.6 L49.4 71.9 L49.2 73.1 L48.8 74.3 L48.5 75.3 L47.7 76.2 L46.8 77 L46.1 77.6 "
            + "L45.3 78.2 L44.6 78.8 L43.9 79.3 L43.3 79.8 L42.7 80.3 L42.2 80.9 L41.6 81.5 L41.1 82.1 L40.5 "
            + "82.8 L39.8 83.5 L39.1 84.2 L39.8 84.5 L38.8 84.2 L36.9 83.7 L35.1 83 L33.3 82.3 L31.6 81.5 L29.8 "
            + "80.5 L28.2 79.5 L26.6 78.4 L25 77.2 L23.5 75.9 L22.1 74.5 L20.7 73 L19.5 71.5 L18.3 69.9 L17.2 "
            + "68.2 L16.2 66.5 L15.2 64.7 L14.4 62.9 L13.7 61 L13 59 L12.5 57.1 L12.1 55.1 L11.8 53.1 L11.6 51 "
            + "L11.5 49 L11.5 46.9 L11.6 44.8 L11.9 42.8 L12.2 40.7 L12.7 38.7 L13.3 36.7 L14 34.7 L14.8 32.8 "
            + "L15.7 30.9 L16.7 29.1 L17.8 27.3 L19 25.5 L20.3 23.9 L21.6 22.3 L23.1 20.7 L24.7 19.3 L26.3 17.9 "
            + "L28 16.7 L29.8 15.5 L31.6 14.4 L33.5 13.4 L35.5 12.5 L37.5 11.8 L39.6 11.1 L41.7 10.6 Z M48 47.3 "
            + "L46.3 47.3 L44.6 47.4 L42.8 47.5 L41.1 47.5 L39.4 47.5 L37.6 47.6 L35.9 47.5 L34.2 47.5 L32.4 "
            + "47.5 L30.7 47.4 L28.9 47.4 L27.7 47.5 L27.4 46.9 L26.9 46.1 L26.5 45.3 L26.3 44.5 L26.4 43.6 "
            + "L26.7 42.7 L27.3 41.6 L28.3 40.5 L27.8 40 L26.6 40.9 L25.6 41.9 L24.8 43 L24.3 44.3 L24.2 45.6 "
            + "L24.4 47 L24.9 48.5 L26.4 50.1 L28.6 50.6 L30.4 50.9 L32.1 51.1 L33.9 51.4 L35.6 51.6 L37.4 51.8 "
            + "L39.1 52 L40.9 52.2 L42.7 52.3 L44.4 52.5 L46.2 52.6 L48 52.7 Z M29 47.2 L26.2 47.3 L24.6 50.1 "
            + "L24 52.1 L23.7 53.9 L23.9 55.6 L24.5 57 L25.5 58 L26 57.7 L25.5 56.5 L25.4 55.4 L25.6 54.2 L26.2 "
            + "52.9 L27.1 51.4 L27.9 50.3 L28.6 50.8 Z M58.9 91.8 L61.1 91.2 L63.3 90.5 L65.4 89.8 L67.5 88.9 "
            + "L69.6 87.9 L71.6 86.8 L73.5 85.6 L75.4 84.3 L77.2 82.9 L78.9 81.4 L80.5 79.8 L82.1 78.1 L83.6 "
            + "76.4 L84.9 74.6 L86.2 72.7 L87.4 70.7 L88.5 68.7 L89.4 66.6 L90.3 64.5 L91 62.4 L91.6 60.2 L92.1 "
            + "57.9 L92.5 55.7 L92.8 53.4 L93 51.1 L93 48.8 L92.9 46.5 L92.7 44.2 L92.3 41.9 L91.9 39.7 L91.3 "
            + "37.4 L90.6 35.2 L89.8 33.1 L88.9 31 L87.9 28.9 L86.7 26.9 L85.5 24.9 L84.1 23 L82.7 21.2 L81.1 "
            + "19.5 L79.5 17.8 L77.7 16.3 L75.9 14.8 L74 13.4 L72.1 12.1 L70 11 L67.9 9.9 L65.8 8.9 L63.6 8.1 "
            + "L60.5 7.3 L57.5 7.8 L56 8.1 L54.5 8.6 L53.1 9.1 L51.8 9.8 L50.6 10.7 L49.5 11.7 L48.5 12.8 L47.6 "
            + "14.1 L46.9 15.4 L46.4 16.8 L46 18.3 L45.7 19.8 L45.6 21.3 L45.6 22.8 L45.2 24.2 L45 25.6 L44.7 "
            + "27.1 L44.6 28.7 L44.5 30.2 L44.4 31.8 L44.4 33.5 L44.5 35.2 L44.6 36.9 L44.8 38.7 L45.1 40.5 "
            + "L45.4 42.4 L45.7 44.3 L46.1 46.3 L46.5 48.3 L51 47.4 L50.6 45.4 L50.4 43.6 L50.2 41.7 L50 40 "
            + "L49.9 38.3 L49.8 36.6 L49.8 35.1 L49.9 33.5 L50 32.1 L50.1 30.7 L50.3 29.4 L50.6 28.1 L50.8 26.9 "
            + "L51.2 25.7 L51.5 24.7 L52.3 23.8 L53.2 23 L53.9 22.4 L54.7 21.8 L55.4 21.2 L56.1 20.7 L56.7 20.2 "
            + "L57.3 19.7 L57.8 19.1 L58.4 18.5 L58.9 17.9 L59.5 17.2 L60.2 16.5 L60.9 15.8 L60.2 15.5 L61.2 "
            + "15.8 L63.1 16.3 L64.9 17 L66.7 17.7 L68.4 18.5 L70.2 19.5 L71.8 20.5 L73.4 21.6 L75 22.8 L76.5 "
            + "24.1 L77.9 25.5 L79.3 27 L80.5 28.5 L81.7 30.1 L82.8 31.8 L83.8 33.5 L84.8 35.3 L85.6 37.1 L86.3 "
            + "39 L87 41 L87.5 42.9 L87.9 44.9 L88.2 46.9 L88.4 49 L88.5 51 L88.5 53.1 L88.4 55.2 L88.1 57.2 "
            + "L87.8 59.3 L87.3 61.3 L86.7 63.3 L86 65.3 L85.2 67.2 L84.3 69.1 L83.3 70.9 L82.2 72.7 L81 74.5 "
            + "L79.7 76.1 L78.4 77.7 L76.9 79.3 L75.3 80.7 L73.7 82.1 L72 83.3 L70.2 84.5 L68.4 85.6 L66.5 86.6 "
            + "L64.5 87.5 L62.5 88.2 L60.4 88.9 L58.3 89.4 Z M52 52.7 L53.7 52.7 L55.4 52.6 L57.2 52.5 L58.9 "
            + "52.5 L60.6 52.5 L62.4 52.4 L64.1 52.5 L65.8 52.5 L67.6 52.5 L69.3 52.6 L71.1 52.6 L72.3 52.5 "
            + "L72.6 53.1 L73.1 53.9 L73.5 54.7 L73.7 55.5 L73.6 56.4 L73.3 57.3 L72.7 58.4 L71.7 59.5 L72.2 60 "
            + "L73.4 59.1 L74.4 58.1 L75.2 57 L75.7 55.7 L75.8 54.4 L75.6 53 L75.1 51.5 L73.6 49.9 L71.4 49.4 "
            + "L69.6 49.1 L67.9 48.9 L66.1 48.6 L64.4 48.4 L62.6 48.2 L60.9 48 L59.1 47.8 L57.3 47.7 L55.6 47.5 "
            + "L53.8 47.4 L52 47.3 Z M71 52.8 L73.8 52.7 L75.4 49.9 L76 47.9 L76.3 46.1 L76.1 44.4 L75.5 43 "
            + "L74.5 42 L74 42.3 L74.5 43.5 L74.6 44.6 L74.4 45.8 L73.8 47.1 L72.9 48.6 L72.1 49.7 L71.4 49.2 Z "
            + "M53.5 49.2 L53.2 48.4 L52.8 47.8 L52.2 47.2 L51.6 46.8 L50.8 46.5 L50 46.4 L49.2 46.5 L48.4 46.8 "
            + "L47.8 47.2 L47.2 47.8 L46.8 48.4 L46.5 49.2 L46.4 50 L46.5 50.8 L46.8 51.6 L47.2 52.2 L47.8 52.8 "
            + "L48.4 53.2 L49.2 53.5 L50 53.6 L50.8 53.5 L51.6 53.2 L52.2 52.8 L52.8 52.2 L53.2 51.6 L53.5 50.8 "
            + "L53.6 50 Z";

    /** El de viaje: el simbolo del planeswalker, en una caja de 100 x 100. */
    public static final String PLANESWALK_PATH = "M51.7 94.7 L52.1 91.5 L52.6 88.5 L53.2 85.6 L53.8 82.8 L54.4 80.1 L55.2 77.4 L56 74.9 L56.8 72.5 "
            + "L57.7 70.1 L58.7 67.9 L59.7 65.7 L60.7 63.7 L61.9 61.7 L63.1 59.9 L64.3 58.1 L65.6 56.4 L67 54.9 "
            + "L68.4 53.4 L69.9 52 L71.5 50.7 L73.1 49.5 L74.7 48.5 L76.4 47.8 L76.1 45.6 L75.8 43.2 L75.5 40.8 "
            + "L75.2 38.4 L74.9 35.9 L74.7 33.4 L74.4 30.9 L74.1 28.3 L73.9 25.6 L73.6 22.9 L73.3 25.5 L73 28 "
            + "L72.7 30.5 L72.4 33 L72.1 35.4 L71.8 37.8 L71.5 40.2 L71.2 42.5 L70.9 44.8 L70.6 47.1 L69.6 47.4 "
            + "L68.7 47.5 L67.7 47.4 L66.8 47.1 L65.9 46.6 L64.9 46 L64.6 43.6 L64.2 40.9 L63.9 38 L63.5 34.9 "
            + "L63.2 31.5 L62.8 27.8 L62.5 23.9 L62.2 19.7 L61.8 15.3 L61.5 10.7 L61.2 15.2 L60.9 19.5 L60.5 "
            + "23.6 L60.2 27.4 L59.8 31 L59.5 34.4 L59.2 37.5 L58.8 40.4 L58.5 43 L58.1 45.4 L57.4 45.7 L56.6 "
            + "45.8 L55.9 45.9 L55.1 45.7 L54.3 45.4 L53.6 45 L53.2 42.5 L52.9 39.7 L52.5 36.4 L52.1 32.7 L51.8 "
            + "28.5 L51.4 24 L51.1 19.1 L50.7 13.7 L50.4 8 L50 1.8 L49.6 8 L49.3 13.7 L48.9 19.1 L48.6 24 L48.2 "
            + "28.5 L47.9 32.7 L47.5 36.4 L47.1 39.7 L46.8 42.5 L46.4 45 L45.7 45.4 L44.9 45.7 L44.1 45.9 L43.4 "
            + "45.8 L42.6 45.7 L41.9 45.4 L41.5 43 L41.2 40.4 L40.8 37.5 L40.5 34.4 L40.2 31 L39.8 27.4 L39.5 "
            + "23.6 L39.1 19.5 L38.8 15.2 L38.5 10.7 L38.2 15.3 L37.8 19.7 L37.5 23.9 L37.2 27.8 L36.8 31.5 "
            + "L36.5 34.9 L36.1 38 L35.8 40.9 L35.4 43.6 L35.1 46 L34.1 46.6 L33.2 47.1 L32.3 47.4 L31.3 47.5 "
            + "L30.4 47.4 L29.4 47.1 L29.1 44.8 L28.8 42.5 L28.5 40.2 L28.2 37.8 L27.9 35.4 L27.6 33 L27.3 30.5 "
            + "L27 28 L26.7 25.5 L26.4 22.9 L26.1 25.6 L25.9 28.3 L25.6 30.9 L25.3 33.4 L25.1 35.9 L24.8 38.4 "
            + "L24.5 40.8 L24.2 43.2 L23.9 45.6 L23.6 47.8 L25.7 50.6 L27.4 51.6 L29 52.6 L30.6 53.8 L32.2 55.1 "
            + "L33.7 56.4 L35.1 57.9 L36.5 59.4 L37.8 61.1 L39.1 62.9 L40.3 64.7 L41.5 66.7 L42.6 68.7 L43.6 "
            + "70.9 L44.6 73.1 L45.6 75.5 L46.5 77.9 L47.3 80.5 L48.1 83.1 L48.9 85.9 L49.6 88.7 L50.2 91.7 "
            + "L50.8 94.7 L51.3 97.9 Z";

    /**
     * La cara a partir del resultado del motor ({@code PlanarDice.name()}):
     * {@link #CHAOS}, {@link #PLANESWALK} o {@link #BLANK}.
     */
    public static String face(final String engineName) {
        if (engineName == null) {
            return BLANK;
        }
        final String n = engineName.trim().toLowerCase(java.util.Locale.ROOT);
        if (n.equals(CHAOS) || n.equals(PLANESWALK)) {
            return n;
        }
        return BLANK;
    }

    /** La ruta de esa cara, o {@code null} si es una de las cuatro en blanco. */
    public static String path(final String face) {
        if (CHAOS.equals(face)) {
            return CHAOS_PATH;
        }
        if (PLANESWALK.equals(face)) {
            return PLANESWALK_PATH;
        }
        return null;
    }

    /**
     * Una cara al azar mientras el dado rueda, con las mismas probabilidades que
     * el dado de verdad: 4 de 6 en blanco.
     *
     * @param roll un numero cualquiera de 0 a 5
     */
    public static String tumbling(final int roll) {
        switch (Math.abs(roll) % 6) {
            case 0:
                return CHAOS;
            case 5:
                return PLANESWALK;
            default:
                return BLANK;
        }
    }
}
