package forge.neo.rogue;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import forge.gamemodes.rogue.RogueRun;
import forge.gamemodes.rogue.effect.RogueEffect;
import forge.gamemodes.rogue.effect.RogueEffectComposite;

/**
 * Lo que la PANTALLA lee de una run que el hilo de la run puede estar
 * cambiando a la vez (Discord, 21-12-2026: Android se cerraba al perder un
 * duelo de Rogue con el "revivir" del Aether, Continuum Engine, puesto).
 *
 * <p>La logica de la run corre en su propio hilo ({@code rogue-run}) y, al
 * perder, {@code RogueWinLoseController.handleMatchDefeat} gasta el revivir
 * ({@code RogueRun.consumeEffect}, que le quita el efecto a su lista y las
 * cartas que traia a {@code carryCards}). Mientras, la pantalla del mapa se
 * repinta y RECORRE esas mismas listas: dos hilos sobre un {@code ArrayList}
 * sin cerrojo y salta {@code ConcurrentModificationException} (o, con peor
 * suerte, un hueco a null o un indice fuera de rango). Las listas son de Forge
 * ({@code RogueRun}, sin tocar), asi que se arregla aqui: la pantalla nunca
 * recorre la lista viva, se lleva una COPIA, y si algo revienta a mitad de
 * copiar, lo vuelve a intentar. El cambio del otro hilo dura nada y la
 * pantalla se repinta en cuanto la run avisa, asi que lo que se pinte ahora
 * se corrige solo un instante despues.
 *
 * <p>Lo mismo con la descripcion de un efecto: la del Aether pregunta su
 * rango a la run ({@code getRunEffectRank}), que recorre las mismas listas.
 *
 * <p>Lo usan el mapa del escritorio ({@code RogueMapScreen}) y el de Android
 * ({@code RogueMapa.kt}); lo vigila {@code roguecheck} con dos hilos a la vez.
 */
public final class RogueLive {

    private RogueLive() {
    }

    /** Todos los efectos activos de la run, copiados (ver la clase). */
    public static List<RogueEffect> effects(final RogueRun run) {
        return copy(() -> RogueEffectComposite.getAllEffects(run));
    }

    /** Las cartas que la run lleva de un nodo a otro, copiadas (ver la clase). */
    public static List<RogueRun.CarryCard> carryCards(final RogueRun run) {
        return copy(() -> new ArrayList<>(run.getCarryCards()));
    }

    /** La descripcion de un efecto activo, leida con el mismo cuidado. */
    public static String describe(final RogueEffect effect, final RogueRun run) {
        for (int i = 0; i < 10; i++) {
            try {
                return effect.getActiveDescription(run);
            } catch (final RuntimeException e) {
                // El hilo de la run la esta cambiando justo ahora: otra vez.
            }
        }
        return effect.getTooltipText();
    }

    private static <T> List<T> copy(final Supplier<List<T>> read) {
        for (int i = 0; i < 10; i++) {
            try {
                final List<T> out = new ArrayList<>(read.get());
                out.removeIf(Objects::isNull);
                return out;
            } catch (final RuntimeException e) {
                // El hilo de la run la esta cambiando justo ahora: otra vez.
                // (Sin Thread.onSpinWait: Android no lo tiene en la API 26.)
            }
        }
        // Diez veces seguidas no pasa; pero si pasara, mejor una barra sin
        // efectos un momento que la app cerrada.
        return new ArrayList<>();
    }
}
