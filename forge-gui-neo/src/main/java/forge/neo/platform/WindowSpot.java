package forge.neo.platform;

import java.util.List;
import java.util.Locale;

import forge.neo.NeoSettings;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * EN QUE MONITOR SE JUGO LA ULTIMA VEZ.
 *
 * <p>Discord (supporters), 25-12-2026: con dos monitores, el juego se abria
 * siempre en el principal y habia que arrastrarlo al otro cada vez. Se guarda el
 * monitor (no la posicion: la ventana se abre maximizada, como siempre) cuando
 * la ventana se queda quieta en el, y se abre ahi.
 *
 * <p>⚠️ Ante la duda, el principal: si ese monitor ya no esta (portatil sin
 * acoplar, televisor apagado), una ventana abierta en su sitio no se veria en
 * ninguna parte. Con un monitor solo no hace nada.
 */
public final class WindowSpot {

    /** "x,y,ancho,alto" del monitor, en unidades logicas de JavaFX. */
    private static final String KEY = "window.screen";

    private WindowSpot() {
    }

    /** El monitor en el que hay que abrir. */
    public static Screen screen() {
        // Con -Dneo.win la pantalla es de mentira: ni se lee ni se guarda.
        if (System.getProperty("neo.win") != null || Screen.getScreens().size() < 2) {
            return Screen.getPrimary();
        }
        final List<Screen> screens = Screen.getScreens();
        final int i = pick(screens.stream().map(Screen::getBounds).toList(), NeoSettings.get(KEY, ""));
        return i < 0 ? Screen.getPrimary() : screens.get(i);
    }

    /** La ventana se ha quedado en ese monitor. */
    public static void remember(final Screen screen) {
        if (screen == null || System.getProperty("neo.win") != null || Screen.getScreens().size() < 2) {
            return;
        }
        final String now = write(screen.getBounds());
        if (!now.equals(NeoSettings.get(KEY, ""))) {
            NeoSettings.set(KEY, now);
        }
    }

    /**
     * Una ventana que se abre por primera vez, en el monitor recordado. En el
     * principal no se toca nada: es donde sale sola.
     */
    public static void place(final Stage stage) {
        final Screen s = screen();
        if (!s.equals(Screen.getPrimary())) {
            stage.setX(s.getVisualBounds().getMinX());
            stage.setY(s.getVisualBounds().getMinY());
        }
    }

    static String write(final Rectangle2D b) {
        return String.format(Locale.ROOT, "%.0f,%.0f,%.0f,%.0f",
                b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight());
    }

    /**
     * Cual de estos monitores es el guardado, o -1. El mismo sitio y tamanyo; y
     * si han cambiado la resolucion, el que este ahora donde estaba su centro.
     */
    static int pick(final List<Rectangle2D> screens, final String saved) {
        final double[] v = new double[4];
        try {
            final String[] parts = saved.split(",");
            if (parts.length != 4) {
                return -1;
            }
            for (int i = 0; i < 4; i++) {
                v[i] = Double.parseDouble(parts[i]);
            }
        } catch (final RuntimeException e) {
            return -1;
        }
        for (int i = 0; i < screens.size(); i++) {
            if (write(screens.get(i)).equals(saved)) {
                return i;
            }
        }
        for (int i = 0; i < screens.size(); i++) {
            if (screens.get(i).contains(v[0] + v[2] / 2, v[1] + v[3] / 2)) {
                return i;
            }
        }
        return -1;
    }
}
