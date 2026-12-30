package forge.neo.match;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.common.eventbus.Subscribe;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventShuffle;
import forge.game.event.GameEventSpellResolved;
import forge.game.event.GameEventTurnPhase;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;

/**
 * <b>Las cartas de la mano de un rival que ya has visto</b> (Discord,
 * 30-12-2026: <i>"show hands you know in your opponent's hand, for example
 * after a Thoughtseize"</i>), como en Arena. El motor solo deja mirar mientras
 * dura el efecto (Sen Triplets) y luego se le olvida: aqui se recuerda, y el
 * {@code mayView} de cada interfaz la deja ver. El contador iluminado y la mano
 * con fundas y cartas ya estaban ({@link RevealedHand}).
 *
 * <p><b>Nunca puede ensenyar algo que una persona atenta no supiera</b>, asi que
 * ante la duda se olvida:
 * <ul>
 * <li>se sabe lo que te ensenyan en su mano y lo que vuelve a ella desde un
 *     sitio publico (campo, cementerio, pila, mando);
 * <li>lo que ensenya de su biblioteca y se lleva a la mano, solo si va en el
 *     mismo efecto y sin barajar en medio;
 * <li>si algo sale de su mano sin que se vea que es (Brainstorm, mulligan, un
 *     morfo, presagiar), se olvida la mano ENTERA: podria ser cualquiera. Lo
 *     mismo al exilio, que aun no se sabe si quedara boca abajo.
 * </ul>
 *
 * <p>Una por interfaz y partida. Escucha los eventos en el hilo del motor y se
 * consulta desde el de interfaz. En red, el invitado no tiene partida ni recibe
 * todos los eventos: ahi no hay ({@link #forGame} da null). Sin JavaFX: Android
 * la usa del jar.
 */
public final class KnownHand {

    private final WeakReference<Game> game;
    /** Id de carta -> id de su duenyo. */
    private final Map<Integer, Integer> known = new ConcurrentHashMap<>();
    /** Ensenyadas en una biblioteca y aun ahi; caducan al acabar el efecto. */
    private final Set<Integer> fromLibrary = ConcurrentHashMap.newKeySet();

    private KnownHand(final Game game) {
        this.game = new WeakReference<>(game);
    }

    /** La de esa partida: la que ya habia si es la misma, o una nueva escuchandola. */
    public static KnownHand forGame(final KnownHand current, final Game game) {
        if (game == null) {
            return null;
        }
        if (current != null && current.game.get() == game) {
            return current;
        }
        final KnownHand k = new KnownHand(game);
        game.subscribeToEvents(k);
        return k;
    }

    /** Te acaban de ensenyar estas cartas. */
    public void note(final Iterable<CardView> cards) {
        if (cards == null) {
            return;
        }
        for (final CardView c : cards) {
            if (c == null) {
                continue;
            }
            if (c.getZone() == ZoneType.Hand) {
                remember(c);
            } else if (c.getZone() == ZoneType.Library) {
                fromLibrary.add(c.getId());
            }
        }
    }

    /** Si esa carta esta en una mano y ya la has visto. */
    public boolean knows(final CardView c) {
        return c != null && c.getZone() == ZoneType.Hand && known.containsKey(c.getId());
    }

    private void remember(final CardView c) {
        final PlayerView owner = c.getOwner();
        if (owner != null) {
            known.put(c.getId(), owner.getId());
        }
    }

    @Subscribe
    public void receive(final GameEvent ev) {
        try {
            if (ev instanceof GameEventCardChangeZone move) {
                moved(move);
            } else if (ev instanceof GameEventShuffle || ev instanceof GameEventSpellResolved
                    || ev instanceof GameEventTurnPhase) {
                fromLibrary.clear();
            }
        } catch (final RuntimeException e) {
            // Ante la duda, no se sabe nada. Y nunca para la partida.
            known.clear();
            fromLibrary.clear();
        }
    }

    private void moved(final GameEventCardChangeZone move) {
        final CardView c = move.card();
        if (c == null) {
            return;
        }
        final int id = c.getId();
        final ZoneType from = move.from() == null ? null : move.from().zoneType();
        final ZoneType to = move.to() == null ? null : move.to().zoneType();
        final boolean shownInLibrary = fromLibrary.remove(id);
        if (from == ZoneType.Hand && to != ZoneType.Hand) {
            known.remove(id);
            if (leftUnseen(c, to) && move.from().player() != null) {
                final Integer owner = move.from().player().getId();
                known.values().removeIf(owner::equals);
            }
        }
        if (to == ZoneType.Hand) {
            final boolean seen = from == ZoneType.Library ? shownInLibrary
                    : from == ZoneType.Battlefield || from == ZoneType.Graveyard
                            || from == ZoneType.Stack || from == ZoneType.Command;
            if (seen) {
                remember(c);
            } else if (from != ZoneType.Hand) {
                known.remove(id);
            }
        }
    }

    /** Si ha salido de la mano a donde no se ve cual era. */
    private boolean leftUnseen(final CardView c, final ZoneType to) {
        if (to == ZoneType.Graveyard || to == ZoneType.Command) {
            return false;
        }
        if (to != ZoneType.Stack && to != ZoneType.Battlefield) {
            return true;
        }
        if (c.isFaceDown()) {
            return true;
        }
        final Game g = game.get();
        final Card now = g == null ? null : g.findById(c.getId());
        return now == null || now.isFaceDown();
    }
}
