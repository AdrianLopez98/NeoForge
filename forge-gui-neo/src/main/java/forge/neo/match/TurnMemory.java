package forge.neo.match;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.Table;
import com.google.common.eventbus.Subscribe;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterType;
import forge.game.event.GameEventSpellResolved;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.neo.NeoSettings;

/**
 * <b>Que un turno con cientos de disparos no llene la memoria</b> (Discord,
 * 24-12-2026: Entreat the Angels con X=30, tres cartas que doblan fichas,
 * Bishop of Wings y Archangel of Thune; el movil se cerro con 507 de 512 MB).
 *
 * <p>{@link LkiPruner} suelta lo que el motor no suelta, pero una vez por turno
 * y con la pila vacia, y aqui todo pasa dentro de una sola pila: 240 disparos
 * que ponen un contador a cada una de 245 criaturas. Dos cosas crecian:
 *
 * <ul>
 *   <li><b>Los contadores del turno.</b> Para las cartas que preguntan "cuantos
 *       contadores has puesto este turno" el motor guarda una COPIA de la carta
 *       por cada vez que recibe uno: 59.000. Aqui se juntan las de la misma
 *       carta, la primera copia con la SUMA. No cambia ninguna respuesta: lo
 *       que se junta coincide en todo lo que se pregunta (que carta es, quien la
 *       controla, que tipos tiene); no se conserva su fuerza de cada momento,
 *       que ninguna carta consulta. Se queda la primera, y no la ultima, para
 *       que el historial de deshacer no retenga copias que ya no estan.
 *   <li><b>La cadena de fotos de los reemplazos.</b> Doubling Season guarda la
 *       mesa de la ultima vez que actuo; en esa foto hay una copia suya con SU
 *       foto anterior, y asi hasta la primera. Se corta como en
 *       {@link LkiPruner#releaseReplacements}, cada {@link #COPIES} copias.
 * </ul>
 *
 * <p>Va en el bus de la partida: en el hilo del motor, con el efecto recien
 * resuelto y antes de que empiece otro, o sea sin ningun reemplazo a medias (el
 * motor vuelve a escribir la foto justo antes de aplicar cada uno). Una partida
 * normal apenas llega a los topes.
 */
public final class TurnMemory {

    private static final boolean OFF = Boolean.getBoolean("neo.turnMemory.off");

    /** Por debajo de esto no se toca nada. */
    static final int LONG_LIST = 64;
    /** Cada cuantas copias de carta (permanentes x resoluciones) se corta la cadena: unos 30 MB. */
    static final int COPIES = 500;

    private final Game game;
    private final Field field;
    private int copies;

    private TurnMemory(final Game game, final Field field) {
        this.game = game;
        this.field = field;
    }

    /**
     * El ajuste "Poder deshacer": al empezar cada partida y al cambiarlo. El
     * motor lo lee en cada prioridad, y apagado suelta el historial. Encendido
     * respeta el modo que hubiera en Forge; solo quita el "Off".
     */
    public static void applyUndo() {
        final forge.localinstance.properties.ForgePreferences prefs = forge.model.FModel.getPreferences();
        final boolean off = ForgeConstants.UNDO_MODE_OFF.equals(prefs.getPref(FPref.UI_UNDO_MODE));
        final boolean want = NeoSettings.getBool(NeoSettings.UNDO_HISTORY, true);
        if (want == off) {
            prefs.setPref(FPref.UI_UNDO_MODE, want ? ForgeConstants.UNDO_MODE_FREE : ForgeConstants.UNDO_MODE_OFF);
        }
    }

    /** En cada partida (lo llama {@link SafeAi#hook}). */
    static void install(final Game game) {
        applyUndo();
        if (OFF || game == null) {
            return;
        }
        game.subscribeToEvents(new TurnMemory(game, countersField()));
    }

    /** La lista de contadores del motor, o null si Forge la cambia de sitio (lo dice turnmemorycheck). */
    static Field countersField() {
        try {
            final Field f = Game.class.getDeclaredField("countersAddedThisTurn");
            f.setAccessible(true);
            return f;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            System.out.println("[memoria] el motor ya no guarda los contadores ahi: " + e);
            return null;
        }
    }

    @Subscribe
    public void onResolved(final GameEventSpellResolved event) {
        try {
            copies += game.getCardsIn(ZoneType.Battlefield).size();
            if (copies >= COPIES) {
                copies = 0;
                LkiPruner.releaseReplacements(game);
            }
            if (field != null) {
                compact(game, field);
            }
        } catch (final ReflectiveOperationException | RuntimeException e) {
            // Es un ahorro: si algo no cuadra, la partida sigue igual.
        }
    }

    /** @return cuantas copias se han soltado */
    @SuppressWarnings("unchecked")
    static int compact(final Game game, final Field field) throws ReflectiveOperationException {
        final Table<CounterType, Player, List<Pair<Card, Integer>>> table =
                (Table<CounterType, Player, List<Pair<Card, Integer>>>) field.get(game);
        int released = 0;
        for (final List<Pair<Card, Integer>> list : table.values()) {
            if (list.size() < LONG_LIST) {
                continue;
            }
            final Map<Key, Pair<Card, Integer>> merged = new LinkedHashMap<>();
            for (final Pair<Card, Integer> p : list) {
                merged.merge(Key.of(p.getKey()), p,
                        (first, next) -> Pair.of(first.getKey(), first.getValue() + next.getValue()));
            }
            final int saved = list.size() - merged.size();
            if (saved > 0) {
                final List<Pair<Card, Integer>> kept = new ArrayList<>(merged.values());
                list.clear();
                list.addAll(kept);
                released += saved;
            }
        }
        return released;
    }

    /** Lo que distingue a una copia de otra para las cartas que preguntan. */
    private record Key(int id, long timestamp, Player controller, String type, boolean token) {
        static Key of(final Card c) {
            return new Key(c.getId(), c.getGameTimestamp(), c.getController(),
                    String.valueOf(c.getType()), c.isToken());
        }
    }
}
