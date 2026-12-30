package forge.neo.match;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.game.Game;
import forge.game.ability.AbilityKey;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.spellability.StackItemView;
import forge.game.trigger.WrappedAbility;
import forge.neo.NeoText;

/**
 * <b>De cuanto es cada disparo de la pila</b> (Discord, 30-12-2026, Hurska
 * Sweet-Tooth con tres atacantes con vinculo vital: <i>"there is no way to tell
 * which is the +14/+14 buff and which is the +3/+3"</i>).
 *
 * <p>El motor lo pega al final del texto ({@code [Player: Alice, Gained Amount:
 * 14]}), y {@link StackGroups#withoutCause} lo quita para poder juntar los
 * iguales: los tres salian como un "×3" y ninguno decia su cantidad. Pero no se
 * puede separar siempre por ella: seis "ganas vida, pon un contador" son iguales
 * ganes lo que ganes. Asi que solo cuenta si la habilidad la <b>usa</b>
 * ({@code TriggerCount$LifeAmount}, {@code DamageAmount}, {@code Amount}...), en
 * ella o en lo que ella llama.
 *
 * <p>Solo lee lo que ya esta escrito en la habilidad, no calcula nada: nada de
 * {@code AbilityUtils}. Se llama desde fuera del hilo del motor, como
 * {@link StackX}; si la pila cambia entonces, lo dira el siguiente refresco. El
 * invitado de una partida en red no tiene la partida y no lo ve.
 */
public final class StackAmounts {

    private static final Pattern COUNT = Pattern.compile("TriggerCount\\$([A-Za-z]+)");
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern X = Pattern.compile("(?<![\\p{L}\\p{N}])X(?![\\p{L}\\p{N}])");

    private StackAmounts() {
    }

    /** Id del objeto de la pila -> su cantidad. Sin los que no usan ninguna. */
    public static Map<Integer, Integer> of(final Game game) {
        if (game == null) {
            return Collections.emptyMap();
        }
        final Map<Integer, Integer> out = new HashMap<>();
        // Cien disparos de la misma carta se miran una vez.
        final Map<String, String> known = new HashMap<>();
        try {
            for (final SpellAbilityStackInstance si : game.getStack()) {
                final Integer n = amount(si.getSpellAbility(), known);
                if (n != null) {
                    out.put(si.getId(), n);
                }
            }
        } catch (final RuntimeException e) {
            // La pila cambiando mientras se lee: lo dira el siguiente refresco.
        }
        return out;
    }

    /** La de uno solo, o null: el rotulo de una fila, sin mirar la pila entera por cada una. */
    public static Integer of(final Game game, final StackItemView item) {
        if (game == null || item == null) {
            return null;
        }
        try {
            for (final SpellAbilityStackInstance si : game.getStack()) {
                if (si.getId() == item.getId()) {
                    return amount(si.getSpellAbility(), new HashMap<>());
                }
            }
        } catch (final RuntimeException e) {
            // La pila cambiando mientras se lee: lo dira el siguiente refresco.
        }
        return null;
    }

    /** "X = 14" si el texto habla de X; si no ("that much"), "Cantidad: 14". */
    public static String label(final String text, final int amount) {
        return text != null && X.matcher(text).find() ? "X = " + amount : NeoText.get("stack.amount", amount);
    }

    private static Integer amount(final SpellAbility top, final Map<String, String> known) {
        if (top == null || !top.isTrigger() || top.getTrigger() == null) {
            return null;
        }
        final SpellAbility sa = top instanceof WrappedAbility ? ((WrappedAbility) top).getWrappedAbility() : top;
        final String id = (sa.getHostCard() == null ? "" : sa.getHostCard().getName()) + "|" + sa.getMapParams();
        String key = known.get(id);
        if (key == null) {
            key = search(sa, sa.getMapParams(), new HashSet<>());
            known.put(id, key == null ? "" : key);
        }
        if (key == null || key.isEmpty()) {
            return null;
        }
        final AbilityKey k = AbilityKey.fromString(key);
        if (k == null) {
            return null;
        }
        Object n = sa.getTriggeringObject(k);
        // El segundo paso de "puedes pagar. Cuando lo hagas...": la cantidad es
        // la del disparo que lo creo (Spawner>TriggerCount$LifeAmount).
        final SpellAbility spawner = top.getTrigger().getSpawningAbility();
        if (n == null && spawner != null) {
            n = spawner.getRootAbility().getTriggeringObject(k);
        }
        return n instanceof Integer ? (Integer) n : null;
    }

    private static String search(final SpellAbility sa, final Map<String, String> params, final Set<String> seen) {
        for (final Map.Entry<String, String> e : params.entrySet()) {
            // Las descripciones son prosa: sus palabras no son nombres de nada.
            if (e.getKey().endsWith("Description")) {
                continue;
            }
            final String found = searchText(sa, e.getValue(), seen);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static String searchText(final SpellAbility sa, final String text, final Set<String> seen) {
        if (text == null) {
            return null;
        }
        final Matcher count = COUNT.matcher(text);
        if (count.find()) {
            return count.group(1);
        }
        final Matcher name = NAME.matcher(text);
        while (name.find()) {
            final String svar = name.group();
            if (!seen.add(svar) || !sa.hasSVar(svar)) {
                continue;
            }
            // Un SVar es otra linea "Clave$ valor | Clave$ valor": tambien sin su prosa.
            for (final String piece : sa.getSVar(svar).split("\\|")) {
                if (piece.trim().matches("(?s)\\w*Description\\$.*")) {
                    continue;
                }
                final String found = searchText(sa, piece, seen);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
