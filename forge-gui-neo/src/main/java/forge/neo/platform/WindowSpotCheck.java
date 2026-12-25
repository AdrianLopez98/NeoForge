package forge.neo.platform;

import java.util.List;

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
