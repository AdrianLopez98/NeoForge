package forge.neo.match;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.neo.NeoText;

/**
 * Lo que dice {@code ReplayPlayer} (Forge #12255) en el idioma de la interfaz.
 *
 * <p>La reproduccion pone sus propios textos en los dos botones y en el aviso,
 * en ingles y escritos en el codigo ("Pause", "Speed 2x", "Replaying Speed
 * 1x."). Se traducen al llegar; lo que no se reconozca se ensenya tal cual, que
 * es mejor que un boton en blanco si Forge los cambia.
 *
 * <p>Clase pura: la vigila {@code replaycheck}.
 */
public final class ReplayText {

    private static final Pattern SPEED = Pattern.compile("Speed (\\d+)x");
    /** Mirando a dos IAs (InputPlaybackControl): el mismo boton, dicho de otra manera. */
    private static final Pattern WATCH_SPEED = Pattern.compile("(1/3|\\d+)x speed");
    /** El aviso de ese mando, escrito en ingles dentro de Forge. */
    private static final Pattern WATCH_TURN = Pattern.compile("Turn \\d+ \\(.*\\)");
    private static final Pattern PLAYING = Pattern.compile("Replaying Speed (\\d+)x\\.?");
    private static final Pattern PAUSED = Pattern.compile("Replay paused\\. Speed (\\d+)x\\.?");

    private ReplayText() {
    }

    /** Si estos botones son la pausa y la velocidad de mirar a dos IAs. */
    public static boolean isWatchButtons(final String okLabel) {
        return "Pause".equals(okLabel) || "Resume".equals(okLabel);
    }

    /** Si el aviso es el de cada turno de mirar a dos IAs: se cambia por el nuestro. */
    public static boolean isWatchTurn(final String message) {
        return message != null && WATCH_TURN.matcher(message.trim()).matches();
    }

    /** Un boton: Pause, Resume, Close, Step, "Speed Nx" o "Nx speed". */
    public static String label(final String label) {
        if (label == null) {
            return null;
        }
        final String l = label.trim();
        switch (l) {
            case "Pause":
                return NeoText.get("replay.pause");
            case "Resume":
                return NeoText.get("replay.resume");
            case "Close":
                return NeoText.get("replay.close");
            case "Step":
                return NeoText.get("macro.step");
            default:
                Matcher m = SPEED.matcher(l);
                if (!m.matches()) {
                    m = WATCH_SPEED.matcher(l);
                }
                return m.matches() ? NeoText.get("replay.speed", m.group(1)) : label;
        }
    }

    /** El aviso: reproduciendo, en pausa o terminada. */
    public static String prompt(final String message) {
        if (message == null) {
            return "";
        }
        final String m = message.trim();
        if (m.equals("Replay finished.")) {
            return NeoText.get("replay.finished");
        }
        Matcher x = PLAYING.matcher(m);
        if (x.matches()) {
            return NeoText.get("replay.playing", x.group(1));
        }
        x = PAUSED.matcher(m);
        if (x.matches()) {
            return NeoText.get("replay.paused", x.group(1));
        }
        return message;
    }
}
