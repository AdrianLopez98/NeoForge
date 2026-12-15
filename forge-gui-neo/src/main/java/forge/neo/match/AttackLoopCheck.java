package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;

/**
 * <b>La IA atascada en "IA pensando" en su combate</b>
 * ({@code run.cmd attackloopcheck}). Ver {@link AttackLoopBreaker}.
 *
 * <p>La mesa del reporte (10-12-2026): la IA con Enduring Innocence y Grizzly
 * Bears, y el jugador con Angler Turtle ("las criaturas de tus rivales atacan
 * cada combate si pueden") y Murder en la pila contra Enduring Innocence, que
 * vuelve como encantamiento. Sin el corte, la simulacion del ataque de la IA
 * da vueltas para siempre en su segundo turno.
 *
 * <p>La IA tiene dos cartas en la biblioteca: la partida acaba sola cuando la
 * IA intenta robar la tercera (turno 7). Si acaba, no se ha colgado. Si se
 * cuelga, se agota el tiempo y sale en rojo — que es lo que pasaria si Forge
 * cambiara el texto de la linea que vigila el corte, o lo quitara.
 *
 * <p>Contraprueba: con {@code -Dneo.ai.guard=false} no hay corte, y esto tiene
 * que salir en rojo.
 */
public final class AttackLoopCheck {

    private AttackLoopCheck() {
    }

    private static final int TIMEOUT = Integer.getInteger("neo.attackloop.timeout", 90);

    public static void run() {
        System.out.println("  Mesa: Enduring Innocence vuelve como encantamiento, Angler Turtle obliga a atacar.");
        final TutorialLesson lesson = new TutorialLesson("attackloop", Arrays.asList(
                "turn=2", "activeplayer=ai", "activephase=MAIN1",
                "humanlife=40", "ailife=40",
                "humanbattlefield=Angler Turtle;Island",
                "humanputonstack=Murder->101",
                "humanhand=",
                "humanlibrary=Island;Island;Island;Island;Island;Island;Island;Island",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=Enduring Innocence|Id:101;Grizzly Bears;Forest",
                "aihand=",
                "ailibrary=Forest;Forest",
                "aigraveyard=", "aiexile=", "aicommand="), List.of());

        final long t0 = System.nanoTime();
        final NeoGame.Result r = NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, TIMEOUT, null, false, null);
        final long secs = (System.nanoTime() - t0) / 1_000_000_000L;

        System.out.printf(Locale.ROOT, "  terminada: %s · turnos: %d · %d s · cortes del bucle: %d%n",
                r.completed, r.turns, secs, AttackLoopBreaker.broken());
        final boolean ok = r.completed;
        if (ok && AttackLoopBreaker.broken() == 0) {
            // Ha acabado sin hacer falta cortar: o Forge lo ha arreglado, o la
            // IA no ha llegado a simular ese ataque esta vez. Las dos valen.
            System.out.println("  (no ha hecho falta cortar nada)");
        }
        System.out.println(ok
                ? "  [ok]   la partida ha acabado: la IA no se queda dando vueltas en su combate"
                : "  [MAL]  la partida no ha acabado en " + TIMEOUT + " s: la IA se ha quedado pensando");
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", ok ? 1 : 0, ok ? 0 : 1);
        if (!ok) {
            throw new IllegalStateException("la IA se queda dando vueltas al declarar atacantes");
        }
    }
}
