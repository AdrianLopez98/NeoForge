package forge.neo.ui;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import forge.neo.match.ImpactMotion;

/**
 * <b>La carta que espera a su golpe.</b> El motor mata la criatura al resolver
 * el hechizo, y el hechizo de los destellos ({@link ImpactLayer}) aun tiene que
 * volar hasta ella: sin esto, el efecto llegaba a un hueco vacio (Ana,
 * 18-10-2026: <i>"la criatura muere y desaparece antes de que llegue el
 * efecto"</i>). Mientras dura la espera, el fantasma de la carta que se va
 * ({@code BattlefieldPane.startGhost}) se queda entero, y luego se va como
 * siempre.
 *
 * <p>Solo en el hilo de interfaz. Unas pocas entradas que caducan solas.
 */
final class GhostHold {

    private GhostHold() {
    }

    /** Lo que se espera: el viaje mas largo (0,36 s) y que se vea el impacto. */
    static final long WAIT_MS = 800;

    private static final Map<Integer, Long> UNTIL = new HashMap<>();

    /** Esa carta acaba de ser objetivo de algo que va hacia ella. */
    static void hold(final int cardId) {
        final long now = System.nanoTime();
        for (final Iterator<Long> it = UNTIL.values().iterator(); it.hasNext();) {
            if (it.next() < now) {
                it.remove();
            }
        }
        UNTIL.put(cardId, now + WAIT_MS * 1_000_000L);
    }

    /** Como se va cada carta que se acaba de ir: el fantasma no sabe adonde. */
    private static final Map<Integer, ImpactMotion.Exit> EXITS = new HashMap<>();
    private static final Map<Integer, Long> EXIT_UNTIL = new HashMap<>();
    private static final long EXIT_NS = 3_000_000_000L;

    /** Esa carta se va de la mesa, y de esta manera. */
    static void leaving(final int cardId, final ImpactMotion.Exit exit) {
        final long now = System.nanoTime();
        EXIT_UNTIL.values().removeIf(t -> t < now);
        EXITS.keySet().retainAll(EXIT_UNTIL.keySet());
        EXITS.put(cardId, exit);
        EXIT_UNTIL.put(cardId, now + EXIT_NS);
    }

    /** Como se va, o null si no se sabe (entonces, encoge y se apaga como siempre). */
    static ImpactMotion.Exit exitOf(final int cardId) {
        final Long until = EXIT_UNTIL.get(cardId);
        return until == null || until < System.nanoTime() ? null : EXITS.get(cardId);
    }

    /** Ya se ha ido: si vuelve a la mesa y se va otra vez, sera de otra manera. */
    static void left(final int cardId) {
        EXITS.remove(cardId);
        EXIT_UNTIL.remove(cardId);
    }

    /** Hasta cuando esperan TODAS, o null. */
    private static Long allUntil;

    /**
     * Una limpieza de mesa con su efecto (Wrath of God, Cyclonic Rift): las que se
     * lleva esperan a que caiga. Sin esto, la mesa se vaciaba antes del golpe.
     */
    static void holdAll(final long ms) {
        allUntil = System.nanoTime() + ms * 1_000_000L;
    }

    /** Cuanto le queda de espera a esa carta, en ms; 0 si ninguna. */
    static long remainingMs(final int cardId) {
        final long now = System.nanoTime();
        final Long until = UNTIL.get(cardId);
        final long own = until == null ? 0 : (until - now) / 1_000_000L;
        final long all = allUntil == null ? 0 : (allUntil - now) / 1_000_000L;
        return Math.max(0, Math.max(own, all));
    }
}
