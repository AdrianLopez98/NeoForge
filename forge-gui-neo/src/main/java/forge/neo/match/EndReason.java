package forge.neo.match;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.GameLossReason;
import forge.game.player.Player;
import forge.game.player.PlayerOutcome;
import forge.neo.NeoText;
import forge.util.CardTranslation;

/**
 * POR QUE se ha acabado la partida: una frase por jugador que ha perdido (y la
 * del que gana por un efecto), para el cuadro del final.
 *
 * <p>Discord, 20-10-2026: <i>"sometimes I lose or win without knowing why ...
 * won this match even though the opponent had enough life left"</i>. Era el
 * dano de comandante: su Giada llevaba 21 a ese rival. El motor aplica esa
 * derrota (y la de veneno, la de biblioteca vacia, la de un efecto) sin
 * escribir nada en el registro, y el cuadro del final solo decia quien ganaba.
 * El motor SI lo sabe ({@code Player.getOutcome()}); se cuenta.
 *
 * <p>Java puro, sin JavaFX: Android lo usa por el jar. Solo con la partida en
 * este proceso (un invitado en red no tiene {@code Game}): sin ella, nada.
 */
public final class EndReason {

    private EndReason() {
    }

    /**
     * Las frases, ya en el idioma del juego; vacia si no se sabe nada. Los que
     * han caido van en el orden en que cayeron, con su turno y lo que les
     * remato si se sabe ({@link Eliminations}, 06-12-2026).
     */
    public static List<String> lines(final Game game) {
        if (game == null) {
            return Collections.emptyList();
        }
        final Eliminations seen = Eliminations.of(game);
        final List<Player> players = new ArrayList<>();
        try {
            players.addAll(game.getRegisteredPlayers());
            if (seen != null) {
                players.sort(java.util.Comparator.comparingInt(p -> {
                    final Eliminations.Out o = seen.of(p);
                    return o == null ? Integer.MAX_VALUE : o.order;
                }));
            }
        } catch (final RuntimeException e) {
            // Sin orden: el de los asientos.
        }
        final List<String> out = new ArrayList<>();
        try {
            for (final Player p : players) {
                final String line = line(p, seen == null ? null : seen.of(p));
                if (line != null) {
                    out.add(line);
                }
            }
        } catch (final RuntimeException e) {
            // Una partida a medio cerrar: lo leido, se ensenya.
        }
        return out;
    }

    /** Las frases juntas, una por linea, o null si no hay ninguna. */
    public static String text(final Game game) {
        final List<String> all = lines(game);
        return all.isEmpty() ? null : String.join("\n", all);
    }

    /**
     * La frase de un jugador; con {@code seen} (lo apuntado al caer) lleva el
     * turno delante y, si se sabe, lo que le remato detras. La usa tambien
     * {@link Eliminations} para la linea del registro.
     */
    static String line(final Player p, final Eliminations.Out seen) {
        final String base = baseLine(p);
        if (base == null || seen == null || p.getOutcome() == null || p.getOutcome().lossState == null) {
            return base;
        }
        final String withCause = seen.cause == null ? base : NeoText.get("over.reason.withCause", base, seen.cause);
        return NeoText.get("over.reason.turn", seen.turn, withCause);
    }

    private static String baseLine(final Player p) {
        final PlayerOutcome o = p.getOutcome();
        if (o == null) {
            return null;
        }
        final String who = p.getName();
        if (o.lossState == null) {
            // Ganar porque todos han perdido se entiende solo; ganar por una
            // carta ("you win the game"), no.
            return o.altWinSourceName == null ? null
                    : NeoText.get("over.reason.altWin", who, cardName(o.altWinSourceName));
        }
        final GameLossReason r = o.lossState;
        switch (r) {
            case LifeReachedZero:
                return NeoText.get("over.reason.life", who);
            case CommanderDamage: {
                final String from = commanderThatKilled(p);
                return from == null ? NeoText.get("over.reason.commander", who)
                        : NeoText.get("over.reason.commanderFrom", who, from);
            }
            case Poisoned:
                return NeoText.get("over.reason.poison", who, poisonToLose(p));
            case Milled:
                return NeoText.get("over.reason.milled", who);
            case SpellEffect:
                return NeoText.get("over.reason.effect", who, cardName(o.loseConditionSpell));
            case OpponentWon:
                return NeoText.get("over.reason.opponentWon", who, cardName(o.loseConditionSpell));
            case Conceded:
                return NeoText.get("over.reason.conceded", who);
            default:
                return null;
        }
    }

    /** El comandante que llego a 21 contra este jugador (el que mas, si hay varios). */
    private static String commanderThatKilled(final Player p) {
        Card best = null;
        int most = 0;
        for (final Map.Entry<Card, Integer> e : p.getCommanderDamage()) {
            if (e.getValue() != null && e.getValue() >= 21 && e.getValue() > most) {
                most = e.getValue();
                best = e.getKey();
            }
        }
        return best == null ? null : cardName(best.getName());
    }

    private static int poisonToLose(final Player p) {
        try {
            return p.getGame().getRules().getPoisonCountersToLose();
        } catch (final RuntimeException e) {
            return 10;
        }
    }

    static String cardName(final String name) {
        if (name == null || name.isEmpty()) {
            return "?";
        }
        try {
            return CardTranslation.getTranslatedName(name);
        } catch (final RuntimeException e) {
            return name;
        }
    }
}
