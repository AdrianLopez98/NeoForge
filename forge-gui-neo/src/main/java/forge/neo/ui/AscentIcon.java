package forge.neo.ui;

import forge.neo.ascent.AscentNode;
import forge.neo.fx.Relief;
import forge.neo.fx.MapNodes;
import javafx.scene.Group;

/**
 * El icono de cada tipo de nodo del mapa de Ascenso.
 *
 * <p>Los dibuja {@link MapNodes#node} con el estandar de la casa ({@link Relief}):
 * hasta el 22-12-2026 eran figuras planas de una tinta, y un nodo se reconocia
 * pero no invitaba a ir. Siguen siendo codigo, sin una imagen en el zip.
 *
 * <p>Principio 3 del las notas de diseño: <i>el estado se ve, no se lee</i>. Que hay en el
 * nodo lo dice la <b>silueta</b>; si puedes ir, el color: el que esta a tu
 * alcance lleva los suyos, el que aun no, apagados, y el que ya pasaste, del
 * color del papel.
 */
public final class AscentIcon {

    private AscentIcon() {
    }

    /** Como esta un nodo para el jugador. */
    public enum State { OPEN, LOCKED, DONE }

    /** El icono de ese tipo de nodo, centrado en el (0,0) y dentro de un cuadrado de {@code size}. */
    public static Group of(final AscentNode.Kind kind, final double size, final State state) {
        return ReliefImages.centred("node:" + kind + state, size, px -> bake(kind.name(), px, state));
    }

    private static Relief.Baked bake(final String kind, final int px, final State state) {
        final Relief.Baked b = MapNodes.of(kind).bake(px, 0);
        switch (state) {
            case DONE: return b.wash(0xFFB9A884, 0.85);
            case LOCKED: return b.wash(0xFFCDBFA2, 0.45);
            default: return b;
        }
    }
}
