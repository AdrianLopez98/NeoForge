package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import forge.game.player.actions.ModeChoiceAction;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityView;
import forge.player.PlayerControllerHuman;
import forge.util.Localizer;

/**
 * <b>Los modos de un hechizo, en UNA ventana</b> (itch.io, 28-11-2026, Will of
 * the Temur: <i>"Choose one. If you control a commander ... you may choose
 * both"</i>).
 *
 * <p>Forge pregunta los modos de uno en uno ({@code chooseModeForAbility}):
 * el primero, y luego "otro o ninguno" con los que quedan. Se puede elegir
 * los dos, pero parece que no, y la segunda ventana sale distinta de la
 * primera. Aqui se pregunta una sola vez, marcando de {@code min} a
 * {@code num}, y se devuelven en el orden impreso (el que da el motor).
 *
 * <p>Solo cuando es el caso sencillo: sin repetir modos (Escalate, los de
 * "puedes elegir el mismo modo"), sin Pawprint (cada modo cuesta distinto) y
 * sin macro grabando o repitiendo. Lo demas sigue por Forge, tal cual.
 */
public final class ModesAtOnce {

    private ModesAtOnce() {
    }

    /** Los modos elegidos, o {@code null} si lo pregunta Forge como siempre. */
    public static List<AbilitySub> ask(final PlayerControllerHuman pc, final SpellAbility sa,
                                       final List<AbilitySub> possible, final int min, final int num,
                                       final boolean allowRepeat) {
        if (allowRepeat || num <= 1 || possible == null || possible.size() <= 1
                || sa == null || sa.hasParam("Pawprint") || pc.isMacroActive()
                || (min == num && num == possible.size())) {
            return null;
        }
        final boolean frozen = pc.getGame().getTracker().isFrozen();
        if (frozen) {
            // Como Forge: las vistas de los modos no se actualizan con el
            // rastreador congelado.
            pc.getGame().getTracker().unfreeze();
        }
        final Map<SpellAbilityView, AbilitySub> byView = SpellAbilityView.getMap(possible);
        if (frozen) {
            pc.getGame().getTracker().freeze();
        }
        final String title = Localizer.getInstance().getMessage("lblPlayerActivatedCardChooseMode",
                sa.getActivatingPlayer().toString(), sa.getHostCard().getTranslatedName());
        final List<SpellAbilityView> views = new ArrayList<>(byView.keySet());
        final int hi = Math.min(num, views.size());
        final List<SpellAbilityView> picked = pc.getGui().getChoices(title, Math.min(min, hi), hi, views);
        final List<AbilitySub> chosen = new ArrayList<>();
        for (final AbilitySub sub : possible) {
            for (final SpellAbilityView v : picked == null ? List.<SpellAbilityView>of() : picked) {
                if (byView.get(v) == sub) {
                    chosen.add(sub);
                    break;
                }
            }
        }
        final List<String> described = new ArrayList<>();
        for (final AbilitySub sub : chosen) {
            described.add(sub.toUnsuppressedString());
        }
        pc.macros().addRememberedAction(new ModeChoiceAction(described));
        return chosen;
    }
}
