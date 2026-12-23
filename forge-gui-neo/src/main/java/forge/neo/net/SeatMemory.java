package forge.neo.net;

import forge.deck.Deck;
import forge.gamemodes.match.GameLobby;
import forge.gamemodes.match.LobbySlot;
import forge.gamemodes.match.LobbySlotType;
import forge.gamemodes.net.event.UpdateLobbyPlayerEvent;

import java.util.HashMap;
import java.util.Map;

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

    /** <b>Anfitrion</b>, en cada cambio de la sala. */
    public synchronized void look(final GameLobby lobby) {
        if (lobby == null) {
            return;
        }
        final Object now = NeoLobby.formatOf(lobby);
        if (now != format) {
            decks.clear();
            format = now;
        }
        if (NeoNetEvent.isLimited(lobby)) {
            decks.clear();
            return;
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
            }
        }
    }
}
