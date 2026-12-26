package forge.neo.net;

import forge.deck.Deck;
import forge.gamemodes.match.GameLobby;
import forge.gamemodes.match.LobbySlot;
import forge.gamemodes.match.LobbySlotType;
import forge.gamemodes.net.event.UpdateLobbyPlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * El mazo de quien se levanta y vuelve a sentarse.
 *
 * <p>Al acabar una partida, el que juega desde el navegador sale de la sala y
 * vuelve a entrar (la pagina de Forge monta mesa nueva cada vez), y su asiento
 * se queda sin mazo: tenia que elegirlo otra vez en cada revancha. Aqui la sala
 * es la misma, asi que se le devuelve. Vale tambien para quien se cae y vuelve.
 *
 * <p>Solo a quien esta sin mazo, y solo en el mismo formato: al cambiar de modo
 * se olvida todo. En draft y sellado no se toca nada, que el mazo es del evento.
 */
public final class SeatMemory {
    private final Map<String, Deck> decks = new HashMap<>();
    private Object format;
    private int wave;

    /**
     * <b>Anfitrion</b>, en cada cambio de la sala. Mira ahora y otra vez un
     * momento despues: al volver, la pagina manda "sin mazo", y el motor no
     * avisa de un cambio que es solo de mazo ({@code LobbySlot.apply}). Si ese
     * mensaje llega el ultimo, el asiento se quedaba vacio sin que nadie mirara
     * (26-12-2026; salia una vez de cada varias).
     *
     * @param restored que hacer si se ha devuelto un mazo en esa segunda mirada:
     *                 ahi ya no hay aviso en marcha que lo reparta
     */
    public void update(final GameLobby lobby, final Runnable restored) {
        look(lobby);
        final int mine;
        synchronized (this) {
            mine = ++wave;
        }
        for (final long ms : new long[] {700L, 3000L}) {
            CompletableFuture.delayedExecutor(ms, TimeUnit.MILLISECONDS).execute(() -> {
                if (latest(mine) && look(lobby)) {
                    restored.run();
                }
            });
        }
    }

    private synchronized boolean latest(final int mine) {
        return mine == wave;
    }

    /** @return si ha devuelto algun mazo */
    synchronized boolean look(final GameLobby lobby) {
        if (lobby == null) {
            return false;
        }
        boolean given = false;
        final Object now = NeoLobby.formatOf(lobby);
        if (now != format) {
            decks.clear();
            format = now;
        }
        if (NeoNetEvent.isLimited(lobby)) {
            decks.clear();
            return false;
        }
        for (int i = 0; i < lobby.getNumberOfSlots(); i++) {
            final LobbySlot s = lobby.getSlot(i);
            if (s == null || s.getType() != LobbySlotType.REMOTE || s.getName() == null) {
                continue;
            }
            if (s.getDeck() != null) {
                decks.put(s.getName(), s.getDeck());
            } else if (decks.containsKey(s.getName())) {
                lobby.applyToSlot(i, UpdateLobbyPlayerEvent.deckUpdate(decks.get(s.getName())));
                given = true;
            }
        }
        return given;
    }
}
