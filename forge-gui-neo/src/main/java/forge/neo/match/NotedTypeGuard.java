package forge.neo.match;

import java.lang.reflect.Field;

import forge.game.ability.ApiType;
import forge.game.ability.effects.ChooseTypeEffect;
import forge.game.spellability.SpellAbility;

/**
 * "Apunta el tipo de criatura mas repetido de su biblioteca" cuando no hay
 * ninguno nuevo que apuntar: Banescale Serpent y Favored Enemy.
 *
 * <p>El motor ({@link ChooseTypeEffect}) quita de la lista los tipos ya
 * apuntados y, si se queda vacia, lanza <i>"ability resulted in no types to
 * choose from"</i>. Pasa con un rival sin criaturas en la biblioteca y con dos
 * rivales que comparten el mas repetido (dos mazos de Humanos). Ocurre dentro
 * de un reemplazo, al entrar la carta: nadie coge la excepcion y se lleva el
 * hilo de la partida.
 *
 * <p>No se toca Forge: {@link ApiType} guarda una instancia de cada efecto y
 * aqui se cambia la de este por una igual que, SOLO en ese caso, no apunta nada
 * y sigue. El motor lanza antes de haber cambiado nada, asi que no queda nada a
 * medias. Si algun dia lo arreglan rio arriba, deja de saltar. Visto el
 * 29-12-2026 mirando un aviso de Discord; {@code run.cmd notedtypecheck}.
 */
public final class NotedTypeGuard extends ChooseTypeEffect {

    private static boolean done;

    private NotedTypeGuard() {
    }

    /** Una vez basta: el efecto es el mismo para todas las partidas. */
    static synchronized void install() {
        if (done) {
            return;
        }
        done = true;
        try {
            final Field f = ApiType.class.getDeclaredField("instanceEffect");
            f.setAccessible(true);
            f.set(ApiType.ChooseType, new NotedTypeGuard());
        } catch (final ReflectiveOperationException | RuntimeException e) {
            System.err.println("[noted] sin blindaje de los tipos apuntados: " + e);
        }
    }

    @Override
    public void resolve(final SpellAbility sa) {
        try {
            super.resolve(sa);
        } catch (final RuntimeException e) {
            if (!sa.hasParam("Note") || !sa.hasParam("MostPrevalentInDefinedZone")
                    || e.getMessage() == null || !e.getMessage().contains("no types to choose from")) {
                throw e;
            }
        }
    }
}
