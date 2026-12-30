package forge.neo.card;

import java.util.List;
import java.util.Map;

import forge.StaticData;
import forge.card.CardRules;
import forge.game.card.CardFaceView;
import forge.game.card.CardView;
import forge.item.PaperToken;

/**
 * "Which dungeon do you want to venture into?": el motor pregunta con NOMBRES
 * ({@code VentureEffect} → {@code chooseSingleCardFace} → {@link CardFaceView}),
 * y elegir entre "Lost Mine of Phandelver" y "Tomb of Annihilation" sin ver
 * sus salas es a ciegas. Discord, 05-11-2026: <i>"include the cards of the
 * dungeons themselves rather than the title so that we can actually see what's
 * in them"</i>.
 *
 * <p>Las mazmorras son fichas ({@code res/tokenscripts}): de un nombre se saca
 * su ficha y de ahi una carta para pintar ({@link CardView#getCardForUi}), la
 * misma que usan las pantallas fuera de partida. Clase pura, la usan las DOS
 * interfaces: el escritorio en {@code NeoMatchUI.getChoices} y Android en
 * {@code AndroidMatchUI.opcionDe}.
 */
public final class DungeonFaces {

    /** Mas de estas son una lista de nombres ("nombra una carta"), no unas cartas que mirar. */
    private static final int MAX = 40;

    private DungeonFaces() {
    }

    /**
     * Si estos nombres se ensenyan como cartas: mazmorras, o las de un libro de
     * hechizos (Discord, 30-12-2026, Saint Elenda: <i>"there's no preview of
     * what the cards are as you draft them"</i>). Todas o ninguna, y pocas: con
     * los 34.000 nombres no se mira ni el primero.
     */
    public static boolean drawable(final List<?> options) {
        if (options == null || options.isEmpty() || options.size() > MAX
                || !(options.get(0) instanceof CardFaceView)) {
            return false;
        }
        for (final Object o : options) {
            if (cardOf(o) == null) {
                return false;
            }
        }
        return true;
    }

    /** La carta de ese nombre, sea una mazmorra o una carta normal; null si no la hay. */
    public static CardView cardOf(final Object option) {
        final CardView dungeon = viewOf(option);
        if (dungeon != null || !(option instanceof CardFaceView face)) {
            return dungeon;
        }
        try {
            forge.item.PaperCard pc = StaticData.instance().getCommonCards().getUniqueByName(face.getName());
            // Una edicion con OTRO nombre impreso (Smuggler's Copter como "The
            // Strahl") no se reconoceria: la de siempre, si la hay.
            if (pc != null && pc.hasFlavorName()) {
                for (final forge.item.PaperCard other : StaticData.instance().getCommonCards().getAllCards(pc)) {
                    if (!other.hasFlavorName()) {
                        pc = other;
                        break;
                    }
                }
            }
            return pc == null ? null : CardView.getCardForUi(pc);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /**
     * La carta de una mazmorra para pintarla, o null si no es una mazmorra o
     * algo falla (y entonces se ensenya el nombre, como siempre).
     */
    public static CardView viewOf(final Object option) {
        if (!(option instanceof CardFaceView face)) {
            return null;
        }
        try {
            final String script = scriptOf(face.getName());
            if (script == null) {
                return null;
            }
            final PaperToken token = StaticData.instance().getAllTokens().getToken(script);
            return token == null ? null : CardView.getCardForUi(token);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** El nombre del guion de la ficha de esa mazmorra, o null. */
    static String scriptOf(final String name) {
        if (name == null || StaticData.instance() == null) {
            return null;
        }
        for (final Map.Entry<String, CardRules> e : StaticData.instance().getAllTokens().getRules().entrySet()) {
            final CardRules rules = e.getValue();
            if (rules != null && rules.getType().isDungeon() && name.equals(rules.getMainPart().getName())) {
                return e.getKey();
            }
        }
        return null;
    }
}
