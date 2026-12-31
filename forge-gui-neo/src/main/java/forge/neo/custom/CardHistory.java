package forge.neo.custom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * <b>Deshacer en el creador de cartas</b>: por donde ha ido pasando la carta que se esta haciendo.
 *
 * <p>Guarda copias enteras: una carta son unas lineas de texto. Escribir un nombre es un solo
 * paso, no uno por letra; dos clics seguidos son dos, que es justo lo que se quiere deshacer.
 * Pasar a escribirla a mano tambien se deshace: la copia de antes aun lleva sus botones.
 *
 * <p>La foto no entra: es un fichero aparte. Su encuadre, si.
 */
public final class CardHistory {

    private static final int MOST = 100;
    /** Lo que se escribe o se arrastra: los cambios seguidos cuentan como uno. */
    private static final Set<String> IN_ONE_GO = Set.of("name", "subtypes", "pt", "crop", "advanced");
    private static final long PAUSE_MS = 1000;

    private final Deque<CustomCard> before = new ArrayDeque<>();
    private CustomCard now = new CustomCard();
    private String lastField = "";
    private long lastTime;

    /** Se abre otra carta: no hay nada que deshacer. */
    public void start(final CustomCard card) {
        before.clear();
        now = card.copy();
        lastField = "";
    }

    /** La carta ha cambiado. Si en realidad esta igual, no cuenta. */
    public void changed(final CustomCard card) {
        changed(card, System.currentTimeMillis());
    }

    void changed(final CustomCard card, final long time) {
        final String field = difference(now, card);
        if (field.isEmpty()) {
            return;
        }
        if (!(IN_ONE_GO.contains(field) && field.equals(lastField) && time - lastTime < PAUSE_MS)) {
            before.push(now);
            if (before.size() > MOST) {
                before.removeLast();
            }
        }
        lastField = field;
        lastTime = time;
        now = card.copy();
    }

    public boolean canUndo() {
        return !before.isEmpty();
    }

    /** La carta como estaba, o null si no hay mas atras. */
    public CustomCard undo() {
        if (before.isEmpty()) {
            return null;
        }
        now = before.pop();
        lastField = "";
        return now.copy();
    }

    /** Que ha cambiado: "" si nada, y "?" si es mas de una cosa. */
    private static String difference(final CustomCard a, final CustomCard b) {
        if (a.toFile().equals(b.toFile())) {
            return "";
        }
        if (a.advanced != null && b.advanced != null) {
            return !CardFrame.encode(a).equals(CardFrame.encode(b)) ? "frame"
                    : a.advanced.equals(b.advanced) ? "crop" : "advanced";
        }
        if (a.advanced != null || b.advanced != null) {
            return "?";
        }
        final List<String> x = a.settings();
        final List<String> y = b.settings();
        final Set<String> keys = new java.util.TreeSet<>();
        addMissing(x, y, keys);
        addMissing(y, x, keys);
        return keys.size() == 1 ? keys.iterator().next() : "?";
    }

    private static void addMissing(final List<String> from, final List<String> in, final Set<String> keys) {
        final List<String> left = new ArrayList<>(in);
        for (final String s : from) {
            if (!left.remove(s)) {
                keys.add(s.substring(0, s.indexOf('=')));
            }
        }
    }
}
