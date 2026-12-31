package forge.neo.match;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import forge.StaticData;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.card.CardView;
import forge.game.card.CardView.CardStateView;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import forge.item.PaperCard;
import forge.neo.NeoSettings;
import forge.util.ImageUtil;

/**
 * <b>Lo que te queda por ver de tu mazo</b>, SIN el orden (Discord, 30-12-2026:
 * <i>"I don't want to see the order of cards though. Just what's left based on
 * known cards"</i>). Nacio en el menu Dev y sale de ahi el 31-12-2026 (Discord:
 * <i>"definitely would be useful for modes other than just ones against
 * ai"</i>): un boton en el menu de la partida, en TODOS los modos y tambien en
 * red, si se enciende en Ajustes. En la mesa no, por decision del autor: no quita
 * sitio para esto; ni en la biblioteca, que clicarla es para jugar de ella.
 *
 * <p>"Buscar en la biblioteca" ({@code tutorForCard}) no vale para esto: ensenya
 * las cartas en su orden de verdad. Aqui van por tipo y por nombre, y pintadas
 * con cartas NUEVAS hechas de la de papel: ni el sitio ni el numero de cada
 * una dicen nada de la biblioteca.
 *
 * <p>Las tuyas que no puedes ver en otra zona (exiliadas boca abajo) van en la
 * lista mezcladas con las demas: si faltaran, se sabria cuales son.
 *
 * <p>Se lee de las vistas ({@code PlayerView}), no del motor: por eso vale para
 * el invitado de una partida en red, que no tiene motor. Se ensenya en el visor
 * de zonas (consultar) y no en un dialogo: abierto con una pregunta del motor
 * pendiente, la borraria (principio 10). Sin JavaFX: la usa Android por el jar.
 */
public final class RemainingCards {

    private RemainingCards() {
    }

    /**
     * Si sale el boton: encendido en Ajustes y jugando tu. En un puzzle no: el
     * mazo puede ser parte del enigma, y ahi nadie lo ha montado.
     *
     * @param me el jugador local tal y como esta AHORA (en red, el del
     *           {@code GameView}: la copia de {@code openView} no se mueve)
     */
    public static boolean available(final GameView game, final PlayerView me) {
        return game != null && available(game.getGameType(), me);
    }

    static boolean available(final GameType type, final PlayerView me) {
        return NeoSettings.deckLeft() && me != null && type != GameType.Puzzle;
    }

    /** Las cartas de ese jugador que aun no ha visto, por tipo y nombre. */
    public static List<CardView> of(final PlayerView me) {
        final List<CardView> out = new ArrayList<>();
        if (me == null) {
            return out;
        }
        final Iterable<CardView> library = me.getCards(ZoneType.Library);
        if (library != null) {
            for (final CardView c : library) {
                add(out, c.getCurrentState());
            }
        }
        final Iterable<CardView> exile = me.getCards(ZoneType.Exile);
        if (exile != null) {
            for (final CardView c : exile) {
                if (c.isFaceDown() && !c.canFaceDownBeShownTo(me)) {
                    add(out, c.getAlternateState());
                }
            }
        }
        out.sort(Comparator.comparingInt(RemainingCards::group)
                .thenComparing(c -> c.getCurrentState().getName(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private static void add(final List<CardView> out, final CardStateView state) {
        if (state == null) {
            return;
        }
        PaperCard paper = ImageUtil.getPaperCardFromImageKey(state.getImageKey());
        if (paper == null && state.getName() != null) {
            paper = StaticData.instance().getCommonCards().getCard(state.getName());
        }
        if (paper != null) {
            out.add(CardView.getCardForUi(paper));
        }
    }

    /** Criaturas, planeswalkers, conjuros, artefactos, encantamientos y, al final, las tierras. */
    private static int group(final CardView c) {
        final forge.card.CardTypeView t = c.getCurrentState().getType();
        if (t.isLand()) {
            return 9;
        }
        if (t.isCreature()) {
            return 0;
        }
        if (t.isPlaneswalker()) {
            return 1;
        }
        if (t.isInstant()) {
            return 2;
        }
        if (t.isSorcery()) {
            return 3;
        }
        if (t.isArtifact()) {
            return 4;
        }
        return t.isEnchantment() ? 5 : 6;
    }
}
