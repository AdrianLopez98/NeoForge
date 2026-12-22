package forge.neo.match;

import java.util.List;

import forge.game.ability.ApiType;
import forge.game.replacement.ReplacementEffect;
import forge.game.replacement.ReplacementEffectView;
import forge.game.spellability.SpellAbility;

/**
 * <b>El orden de lo que pasa al entrar una tierra, sin preguntar de mas</b>
 * (Discord, 22-12-2026, con un mazo de puertas: <i>"Is there a setting to allow
 * decisions like this to just always go with the auto choices? Getting it
 * whenever I play a card is a little tedious"</i>).
 *
 * <p>Una tierra que "entra girada" y "al entrar, elige un color" (Thriving
 * Grove, Citadel Gate) son dos efectos de reemplazo, y el motor pregunta cual va
 * antes aunque <b>no cambie nada</b>. Y con algo que las hace entrar enderezadas
 * (Spelunking, Gond Gate) el orden si importa, pero "usar siempre este orden"
 * solo valia para esa misma tierra: el motor lo guarda por el texto, que lleva
 * el nombre y el numero de la carta, y en Commander cada tierra es otra.
 *
 * <p>Solo se mete cuando TODO lo que hay que ordenar es "girar", "enderezar" o
 * "elegir algo" al entrar. Cualquier otra cosa (copiar, contadores, danyo...)
 * sigue yendo al motor tal cual.
 *
 * <p>Uno por asiento y partida; solo desde el hilo de la partida.
 */
final class EntryOrder {

    /** Que hace el efecto, a estos ojos. */
    private enum Kind { TAP, UNTAP, CHOOSE, OTHER }

    /** Lo que el jugador ha marcado como "siempre": que manda al final. Null si no lo ha dicho. */
    private volatile Kind last;

    /** Lo ultimo contestado en el dialogo, en este mismo hilo. Ver {@link #answered}. */
    private static final ThreadLocal<List<?>> ANSWER = new ThreadLocal<>();

    /**
     * Lo llama la mesa (PC y Android) al contestar un orden con "usar siempre":
     * el motor recibe solo el primero, y la casilla no se la dice a nadie.
     */
    static void answered(final List<?> ordered, final boolean remember) {
        if (remember && ordered != null && !ordered.isEmpty()
                && ordered.get(0) instanceof ReplacementEffectView) {
            ANSWER.set(List.copyOf(ordered));
        } else {
            ANSWER.remove();
        }
    }

    /** El que va primero, o null si hay que preguntar (o no es cosa nuestra). */
    ReplacementEffect decide(final List<ReplacementEffect> options) {
        ReplacementEffect tap = null;
        ReplacementEffect untap = null;
        ReplacementEffect choose = null;
        for (final ReplacementEffect re : options) {
            switch (kindOf(re)) {
            case TAP -> tap = tap == null ? re : tap;
            case UNTAP -> untap = untap == null ? re : untap;
            case CHOOSE -> choose = choose == null ? re : choose;
            default -> {
                return null;
            }
            }
        }
        // Elegir un color no depende de si entra girada, ni al reves.
        if (choose != null) {
            return choose;
        }
        // Todos hacen lo mismo: da igual cual.
        if (tap == null || untap == null) {
            return tap == null ? untap : tap;
        }
        // Lo ultimo que se aplica es lo que queda.
        final Kind keep = last;
        return keep == null ? null : keep == Kind.UNTAP ? tap : untap;
    }

    /** Se va a preguntar: lo que hubiera de otra pregunta ya no vale. */
    void asking() {
        ANSWER.remove();
    }

    /** Tras preguntar al jugador: si marco "siempre", se guarda para las demas tierras. */
    void learn(final List<ReplacementEffect> options) {
        final List<?> ordered = ANSWER.get();
        ANSWER.remove();
        if (ordered == null) {
            return;
        }
        for (final ReplacementEffect re : options) {
            if (kindOf(re) == Kind.OTHER) {
                return;
            }
        }
        for (int i = ordered.size() - 1; i >= 0; i--) {
            for (final ReplacementEffect re : options) {
                if (ordered.get(i) instanceof ReplacementEffectView v && v.getId() == re.getId()) {
                    last = kindOf(re);
                    return;
                }
            }
        }
    }

    /** "Olvidar los ordenes guardados". */
    void forget() {
        last = null;
    }

    private static Kind kindOf(final ReplacementEffect re) {
        if (re.hasParam("Optional") || re.hasParam("OptionalDecider")) {
            return Kind.OTHER;
        }
        final SpellAbility sa = re.ensureAbility();
        if (sa == null || sa.getApi() == null || sa.getSubAbility() != null
                || sa.hasParam("UnlessCost") || sa.hasParam("Optional")
                || sa.hasParam("OptionalDecider") || !sa.hasParam("ETB")) {
            // "Al entrar, elige" no lleva ETB$: es del propio motor.
            return sa != null && sa.getSubAbility() == null && isChoice(sa.getApi())
                    && !sa.hasParam("Optional") && !sa.hasParam("OptionalDecider")
                    ? Kind.CHOOSE : Kind.OTHER;
        }
        if (sa.getApi() == ApiType.Tap) {
            return Kind.TAP;
        }
        if (sa.getApi() == ApiType.Untap) {
            return Kind.UNTAP;
        }
        return isChoice(sa.getApi()) ? Kind.CHOOSE : Kind.OTHER;
    }

    private static boolean isChoice(final ApiType api) {
        return api == ApiType.ChooseColor || api == ApiType.ChooseType || api == ApiType.NameCard;
    }
}
