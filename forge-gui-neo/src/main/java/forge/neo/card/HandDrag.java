package forge.neo.card;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * El orden que el jugador le da a su mano <b>arrastrando las cartas</b>.
 *
 * <p>Hasta la 1.0.81 lo guardaba el motor ({@code IGameController.reorderHand}).
 * Forge lo quito el 26-12-2026 (#13503) y lo lleva cada interfaz, asi que lo
 * lleva la nuestra. Mientras no se arrastra nada, la mano sale tal cual la manda
 * el motor. Despues manda el orden del jugador, y lo que se roba va al final.
 *
 * <p>Por jugador (dos personas en el mismo ordenador comparten mesa) y solo
 * dura una partida: los ids de carta empiezan de cero en la siguiente. Clase
 * pura, sin JavaFX. La lleva {@code TableBinder}; la prueba {@code handdragcheck}.
 */
public final class HandDrag {

    /** La ultima mano que se ha pintado de cada jugador, por id. */
    private final Map<Integer, List<Integer>> shown = new HashMap<>();
    /** Quien ha movido algo en esta partida. */
    private final Map<Integer, List<Integer>> dragged = new HashMap<>();

    /** Partida nueva: los ids viejos ya no dicen nada. */
    public synchronized void clear() {
        shown.clear();
        dragged.clear();
    }

    /** La mano en el orden del jugador. La lista que llega no se toca. */
    public synchronized <T> List<T> apply(final int player, final List<T> cards, final ToIntFunction<T> id) {
        final List<T> out = new ArrayList<>(cards);
        final List<Integer> order = dragged.get(player);
        if (order != null) {
            // Estable: las nuevas quedan al final y en el orden del motor.
            out.sort(Comparator.comparingInt((T c) -> {
                final int i = order.indexOf(id.applyAsInt(c));
                return i < 0 ? Integer.MAX_VALUE : i;
            }));
        }
        final List<Integer> now = new ArrayList<>();
        for (final T c : out) {
            now.add(id.applyAsInt(c));
        }
        shown.put(player, now);
        if (order != null) {
            dragged.put(player, now);
        }
        return out;
    }

    /** Deja la carta en el sitio {@code index} (las que quedan a su izquierda). False si ya no esta. */
    public synchronized boolean move(final int player, final int card, final int index) {
        final List<Integer> order = new ArrayList<>(shown.getOrDefault(player, List.of()));
        if (!order.remove(Integer.valueOf(card))) {
            return false;
        }
        order.add(Math.max(0, Math.min(index, order.size())), card);
        dragged.put(player, order);
        shown.put(player, order);
        return true;
    }
}
