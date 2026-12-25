package forge.neo.match;

import java.lang.reflect.Field;

import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.trigger.WrappedAbility;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputSelectTargets;
import forge.interfaces.IGameController;
import forge.neo.NeoText;
import forge.player.AutoYieldStore;
import forge.player.PlayerControllerHuman;

/**
 * <b>"Puedes" no obliga</b> (Reddit, 25-12-2026, con Aura Shards: <i>"the app
 * will sometimes force you when you can choose"</i>). Un disparo que dice
 * "puedes" pide el objetivo al ponerse en la pila y sin dejar cancelar, que es
 * lo que mandan las reglas; el si o el no se pregunta despues, al resolverse
 * (CR 603.5). Nada lo decia, y parece que obliga. Aqui va la linea que falta.
 *
 * <p>Solo si de verdad se va a preguntar, y a TI: ni en "un rival puede", ni si
 * ya tienes puesto "siempre si" o "siempre no" para ese disparo.
 *
 * <p>La habilidad que pide objetivo es privada de {@code InputSelectTargets}: se
 * lee por reflexion y, si un dia cambia de nombre, sencillamente no sale la linea
 * ({@code maytargetcheck} si se pone en rojo). El invitado en red no tiene el
 * motor: ahi nada cambia. Sin JavaFX: lo usa Android por el jar.
 */
public final class MayTarget {

    private MayTarget() {
    }

    private static final Field ABILITY = abilityField();

    private static Field abilityField() {
        try {
            final Field f = InputSelectTargets.class.getDeclaredField("sa");
            f.setAccessible(true);
            return f;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** "Podras decir que no", o {@code null} si lo que se pregunta no es eso. */
    public static String line(final IGameController controller) {
        try {
            return controller instanceof PlayerControllerHuman human
                    && canSayNoLater(human, human.getInputQueue().getInput())
                    ? NeoText.get("may.hint") : null;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** La habilidad que esta pidiendo objetivo, o {@code null}. */
    static SpellAbility asking(final Input input) throws ReflectiveOperationException {
        return ABILITY == null || !(input instanceof InputSelectTargets) ? null : (SpellAbility) ABILITY.get(input);
    }

    private static boolean canSayNoLater(final PlayerControllerHuman human, final Input input)
            throws ReflectiveOperationException {
        final SpellAbility asked = asking(input);
        final SpellAbility sa = asked == null ? null : asked.getRootAbility();
        if (sa == null || !sa.isOptionalTrigger()) {
            return false;
        }
        final Trigger trigger = sa.getTrigger();
        if (trigger == null) {
            return false;
        }
        final boolean mine = sa instanceof WrappedAbility wrapped
                ? human.getPlayer().equals(wrapped.getDecider())
                : "You".equals(trigger.getParam("OptionalDecider"));
        return mine && human.getTriggerDecision(sa.yieldKey()) == AutoYieldStore.TriggerDecision.ASK;
    }
}
