package forge.neo.match;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import forge.game.GameView;
import forge.game.spellability.StackItemView;
import forge.player.AutoYieldStore;
import forge.util.Localizer;

/**
 * <b>"Si a todo" para el "puedes" de DENTRO de un disparo</b> (Discord,
 * 09-12-2026: <i>"an 'always yes' option to the attack triggers from the tokens
 * that the Mole Man, Moloid Master creates"</i>).
 *
 * <p>Forge ya recuerda "siempre si" para los disparos opcionales
 * ({@code OptionalDecider}: "Usar la habilidad disparada de X?"), y la mesa lo
 * ofrece. Pero muchos disparos no son opcionales: lo opcional es su EFECTO
 * ({@code Optional$ True}: el Moloid, "you may mill a card"). Eso lo pregunta
 * {@code confirmAction} con un {@code InputConfirm} si/no cualquiera, y el
 * almacen de Forge ({@code AutoYieldStore}) no lo ve nunca: cada ficha, cada
 * ataque, otra vez.
 *
 * <p>Lo que se recuerda es <b>la habilidad + la pregunta exacta</b>: la
 * habilidad sin la carta ({@link AutoYieldStore#abilitySuffix}, como el modo
 * "por habilidad" de Forge), para que valga para TODAS las fichas iguales; y el
 * texto exacto, para que otra pregunta distinta de la misma habilidad no se
 * conteste sola. Solo para disparos TUYOS que estan encima del stack (se
 * resuelven ahi: {@code MagicStack.resolveStack} no los quita hasta acabar), y
 * solo si los botones son el Si / No de siempre.
 *
 * <p>Dura <b>la partida</b>: se olvida en {@code openView} y con "Olvidar lo
 * que tengo recordado" del menu del stack. Pura y sin JavaFX, en el jar.
 */
public final class EffectAutoYes {

    private final Set<String> keys = ConcurrentHashMap.newKeySet();

    /**
     * La llave de esta pregunta, o null si no es de las que se pueden
     * recordar: el disparo de arriba tiene que ser tuyo y no opcional (esos los
     * lleva Forge), y los botones el Si / No de fabrica.
     */
    public static String keyOf(final StackItemView top, final boolean mine, final String prompt,
                               final String okLabel, final String cancelLabel) {
        if (top == null || !mine || !top.isTrigger() || top.isOptionalTrigger()
                || prompt == null || prompt.isBlank()) {
            return null;
        }
        final String key = top.getKey();
        if (key == null || key.isEmpty()) {
            return null;
        }
        final Localizer loc = Localizer.getInstance();
        if (!loc.getMessage("lblYes").equals(okLabel) || !loc.getMessage("lblNo").equals(cancelLabel)) {
            return null;
        }
        // "Usar la habilidad disparada de X?" es de los opcionales: ese camino es de Forge.
        final String ask = loc.getMessage("lblUseTriggeredAbilityOf").trim();
        if (!ask.isEmpty() && prompt.contains(ask)) {
            return null;
        }
        return AutoYieldStore.abilitySuffix(key) + "\n" + prompt;
    }

    /** Cuantos del stack son esta misma habilidad (la de arriba incluida). */
    public static int sameOnStack(final GameView gv, final StackItemView top) {
        if (top == null || top.getKey() == null) {
            return 0;
        }
        final String suffix = AutoYieldStore.abilitySuffix(top.getKey());
        int n = 0;
        if (gv != null && gv.getStack() != null) {
            for (final StackItemView si : gv.getStack()) {
                if (si != null && si.getKey() != null && suffix.equals(AutoYieldStore.abilitySuffix(si.getKey()))) {
                    n++;
                }
            }
        }
        return Math.max(1, n);
    }

    public void remember(final String key) {
        if (key != null) {
            keys.add(key);
        }
    }

    public boolean has(final String key) {
        return key != null && keys.contains(key);
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    public void clear() {
        keys.clear();
    }
}
