package forge.neo.platform;

import java.util.List;

import forge.neo.NeoApp;

import javafx.geometry.Rectangle2D;

/** En que monitor se abre (WindowSpot), sin monitores: solo la cuenta. */
public final class WindowSpotCheck {

    private static int good;
    private static int bad;

    private WindowSpotCheck() {
    }

    public static void run() {
        final Rectangle2D main = new Rectangle2D(0, 0, 1920, 1080);
        final Rectangle2D left = new Rectangle2D(-2560, -200, 2560, 1440);
        final Rectangle2D right = new Rectangle2D(1920, 0, 1920, 1080);
        final List<Rectangle2D> two = List.of(main, left);
        check("sin nada guardado, el principal", WindowSpot.pick(two, "") == -1);
        check("guardado el de la izquierda, ese", WindowSpot.pick(two, WindowSpot.write(left)) == 1);
        check("guardado el principal, el principal", WindowSpot.pick(two, WindowSpot.write(main)) == 0);
        check("el guardado ya no esta: el principal", WindowSpot.pick(two, WindowSpot.write(right)) == -1);
        check("con otra resolucion en el mismo sitio, ese", WindowSpot.pick(
                List.of(main, new Rectangle2D(-1920, 0, 1920, 1080)), WindowSpot.write(left)) == 1);
        check("un ajuste estropeado no rompe nada", WindowSpot.pick(two, "a,b,c,d") == -1
                && WindowSpot.pick(two, "1,2") == -1);
        // Medir la ventana en vez del monitor: solo en los muy anchos (NeoApp.partOfWideScreen).
        for (final double[] m : new double[][] {{1366, 728}, {1920, 1080}, {1920, 1032}, {1920, 1160}, {2560, 1392},
                {3840, 2112}, {1280, 752}, {1728, 1079}, {1080, 1872}}) {
            check(String.format("monitor normal de %.0fx%.0f: se mide el monitor, este como este la ventana", m[0], m[1]),
                    !NeoApp.partOfWideScreen(m[0] / 2, m[1], m[0], m[1])
                            && !NeoApp.partOfWideScreen(m[0], m[1] - 31, m[0], m[1])
                            && !NeoApp.partOfWideScreen(900, 600, m[0], m[1]));
        }
        for (final double[] m : new double[][] {{5120, 1392}, {3440, 1392}, {2560, 1032}, {3840, 1032}}) {
            check(String.format("muy ancho de %.0fx%.0f: maximizada, el monitor; en un trozo, la ventana", m[0], m[1]),
                    !NeoApp.partOfWideScreen(m[0], m[1] - 31, m[0], m[1])
                            && NeoApp.partOfWideScreen(m[0] / 3, m[1] - 31, m[0], m[1])
                            && NeoApp.partOfWideScreen(m[0] / 2, m[1] - 31, m[0], m[1]));
        }
        System.out.printf("%d bien, %d mal%n", good, bad);
        System.exit(bad == 0 ? 0 : 1);
    }

    private static void check(final String what, final boolean ok) {
        System.out.println((ok ? "  [ok]  " : "  [MAL] ") + what);
        if (ok) {
            good++;
        } else {
            bad++;
        }
    }
}
