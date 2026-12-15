package forge.neo.match;

import java.io.PrintStream;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * <b>Corta el bucle de "ataque invalido" de las simulaciones de la IA.</b>
 *
 * <p>Reportado el 10-12-2026: la partida se quedaba en "IA pensando" para
 * siempre en el combate. Mesa: una Enduring Innocence que ha vuelto como
 * encantamiento ("no es una criatura") y algo que obliga a las criaturas de la
 * IA a atacar (Angler Turtle). Reproducido aqui, con un volcado de hilos:
 *
 * <pre>
 *   AiController.declareAttackers            &lt;-- la IA de la COPIA
 *   PhaseHandler.declareAttackersTurnBasedAction   (do { ... } while (!valido))
 *   PhaseHandler.devDeclareAttackers
 *   FlatMonteCarloPicker.rolloutAttack       &lt;-- la simulacion Monte Carlo
 *   AiController.refineAttackWithFlatMonteCarlo
 *   SafeAi$Guarded.declareAttackers          &lt;-- la IA de verdad
 * </pre>
 *
 * <p>En la partida de verdad todo cuadra (el ataque legal es solo la otra
 * criatura). Pero en la <b>copia</b> que simula la IA, Enduring Innocence
 * cuenta como criatura al montar las restricciones de ataque y deja de
 * contarlo despues: el motor la saca del combate, el ataque sale invalido, la
 * IA de la copia vuelve a proponer el "ataque legal" — que la incluye — y el
 * {@code do/while} de {@code PhaseHandler} no acaba nunca (unas 120 vueltas
 * por segundo). El tiempo limite de la IA no lo corta: ese bucle no lo mira.
 *
 * <p>El fallo es de Forge y no se toca (regla de oro). Lo unico que se ve
 * desde fuera es la linea que la IA escribe en cada vuelta,
 * {@code "AI Attack declaration invalid, defaulting to: ..."}, en
 * {@code System.err}. Asi que esto envuelve {@code System.err}: si el mismo
 * hilo escribe esa MISMA linea mas de {@link #LIMIT} veces seguidas, lanza una
 * excepcion desde el propio {@code println}. Sube por la copia hasta
 * {@code FlatMonteCarloPicker}, que la recoge como un fallo de simulacion y se
 * queda con la decision normal de la IA. Si alguna vez saltara fuera de una
 * simulacion, la recoge {@code SafeAi.Guarded} como cualquier otro fallo.
 *
 * <p>Una vez saltado, se queda "disparado" en ese hilo hasta que
 * {@code SafeAi} lo recoge al terminar la decision: el resto de simulaciones
 * de esa misma decision caen a la primera, sin dar otras 20 vueltas cada una.
 * Y {@code SafeAi} apaga la busqueda Monte Carlo del ataque a esa IA el resto
 * de la partida, porque la mesa sigue igual y cada turno volveria a pasar.
 *
 * <p>Si Forge cambia el texto de esa linea, esto deja de saltar en silencio:
 * por eso lo vigila {@code run.cmd attackloopcheck}, con tope de tiempo.
 */
public final class AttackLoopBreaker extends PrintStream {

    /** Lo que escribe {@code AiController.declareAttackers} en cada vuelta. */
    static final String SIGNATURE = "AI Attack declaration invalid";

    /**
     * Cuantas lineas iguales seguidas se aguantan. Un ataque que se arregla
     * solo repite una o dos; el bucle, cien por segundo.
     */
    static final int LIMIT = Integer.getInteger("neo.ai.attackLoop", 20);

    private static final ThreadLocal<Run> RUN = ThreadLocal.withInitial(Run::new);

    /** Cuantas veces se ha cortado. Lo mira el comprobador. */
    private static final AtomicInteger BROKEN = new AtomicInteger();

    private static final class Run {
        String last;
        int count;
        boolean tripped;
    }

    /** La excepcion que corta el bucle. */
    public static final class AttackLoop extends RuntimeException {
        private static final long serialVersionUID = 1L;

        AttackLoop(final String line) {
            super("the AI kept declaring the same illegal attack (" + line + ")");
        }
    }

    private AttackLoopBreaker(final PrintStream inner) {
        super(inner, true);
    }

    /**
     * Se pone por encima de {@code System.err} si no lo esta ya. Tiene que ser
     * la de FUERA: si otro envoltorio (el registro) se pusiera encima, a esta
     * solo le llegarian bytes, nunca el {@code println} con la linea entera.
     * Por eso se mira en cada partida.
     */
    static synchronized void install() {
        if (!(System.err instanceof AttackLoopBreaker)) {
            System.setErr(new AttackLoopBreaker(System.err));
        }
    }

    public static int broken() {
        return BROKEN.get();
    }

    /**
     * Lo que se ha visto en este hilo desde la ultima vez, y lo olvida.
     *
     * @return la linea del bucle si se ha cortado alguno; null si no
     */
    static String takeTripped() {
        final Run r = RUN.get();
        final String line = r.tripped ? r.last : null;
        r.tripped = false;
        r.count = 0;
        r.last = null;
        return line;
    }

    @Override
    public void println(final String x) {
        check(x);
        super.println(x);
    }

    private static void check(final String x) {
        final Run r = RUN.get();
        if (x == null || !x.startsWith(SIGNATURE)) {
            // Otra linea: ya no son seguidas. Lo disparado se queda.
            r.count = 0;
            return;
        }
        if (x.equals(r.last)) {
            r.count++;
        } else {
            r.last = x;
            r.count = 1;
        }
        if (r.tripped || r.count > LIMIT) {
            if (!r.tripped) {
                BROKEN.incrementAndGet();
            }
            r.tripped = true;
            r.last = x;
            throw new AttackLoop(x);
        }
    }
}
