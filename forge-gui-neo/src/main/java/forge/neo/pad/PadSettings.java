package forge.neo.pad;

import forge.neo.NeoSettings;

/**
 * Con que se juega y a que velocidad va el puntero. Aparte de {@code PadMouse}
 * porque Android usa los mismos ajustes y alli no hay JavaFX.
 *
 * <p>Teclado y raton (en Android, el dedo) de fabrica: tener un mando enchufado
 * no es querer jugar con el (Ana, 23-12-2026).
 */
public final class PadSettings {

    private static final String MODE = "controls";
    private static final String SPEED = "padSpeed";

    private PadSettings() {
    }

    public static boolean enabled() {
        return "pad".equals(NeoSettings.get(MODE, "keyboard"));
    }

    public static void setEnabled(final boolean on) {
        NeoSettings.set(MODE, on ? "pad" : "keyboard");
        NeoSettings.save();
    }

    /** 1 es lo normal. */
    public static double speed() {
        return Math.max(0.3, Math.min(3, NeoSettings.getDouble(SPEED, 1)));
    }

    public static void setSpeed(final double speed) {
        NeoSettings.setDouble(SPEED, speed);
        NeoSettings.save();
    }
}
