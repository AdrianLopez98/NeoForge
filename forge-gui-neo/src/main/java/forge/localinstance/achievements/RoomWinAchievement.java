package forge.localinstance.achievements;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import forge.game.player.Player;
import forge.game.player.PlayerOutcome;
import forge.interfaces.IGameController;
import forge.player.PlayerControllerHuman;

/**
 * <b>Ganar con una habitacion tambien da su logro</b> (Discord, 31-12-2026: <i>"end
 * screen said I won with Central Elevator/Promising Stairs, but I did not get the
 * achievement"</i>). Con las DOS puertas abiertas la carta se llama "Central
 * Elevator/Promising Stairs", y Forge busca el logro por el nombre exacto: "Promising
 * Stairs". Aqui se busca por cada mitad, y solo si el nombre entero no tiene logro (si
 * lo tiene, ya lo ha apuntado Forge).
 *
 * <p>Vive en este paquete, y no en {@code forge.neo}, porque {@code save()} es protegido.
 * Es un fichero nuevo: no pisa ninguno de Forge.
 */
public final class RoomWinAchievement {

    private RoomWinAchievement() {
    }

    /** Un jugador, una vez: el final de partida puede avisar mas de una. */
    private static final Set<Player> DONE = Collections.newSetFromMap(new WeakHashMap<>());

    /** Al acabar la partida, ANTES de ensenyar los logros ganados. Nunca lanza. */
    public static void award(final Iterable<IGameController> controllers) {
        try {
            for (final IGameController c : controllers) {
                if (c instanceof PlayerControllerHuman human && !human.hasCheated()) {
                    award(human.getPlayer());
                }
            }
        } catch (final RuntimeException e) {
            System.err.println("[neo] logro de habitacion: " + e);
        }
    }

    private static void award(final Player player) {
        final PlayerOutcome outcome = player == null ? null : player.getOutcome();
        if (outcome == null || !outcome.hasWon()) {
            return;
        }
        final Achievement achievement = forWin(outcome.altWinSourceName);
        if (achievement == null) {
            return;
        }
        synchronized (DONE) {
            if (!DONE.add(player)) {
                return;
            }
        }
        achievement.update(player);
        AltWinAchievements.instance.save();
    }

    /** El logro de una de las mitades de ese nombre; null si no lleva dos o si el entero ya tiene el suyo. */
    static Achievement forWin(final String source) {
        if (source == null || !source.contains("/") || AltWinAchievements.instance.achievements.get(source) != null) {
            return null;
        }
        for (final String half : source.split("\\s*/+\\s*")) {
            final Achievement a = AltWinAchievements.instance.achievements.get(half);
            if (a != null) {
                return a;
            }
        }
        return null;
    }
}
