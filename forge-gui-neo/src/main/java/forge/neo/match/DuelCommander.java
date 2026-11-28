package forge.neo.match;

import java.util.EnumSet;

import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;

/**
 * <b>Duel Commander</b> (GitHub #5, 24-11-2026: <i>"Duel Commander is
 * optimized for competitive 1v1 play ... life totals (20 vs 40)"</i>).
 *
 * <p>Forge no lo trae como formato: es Commander a uno contra uno con
 * <b>20 vidas</b>. Eso es lo unico que se cambia aqui, poniendo la vida de cada
 * asiento justo despues de sentarlo (como hace Ascenso: {@code forVariants} la
 * pisa, asi que va despues). Lo demas es el Commander de Forge.
 *
 * <p>Lo que NO hace, y se dice en el boton: su lista de prohibidas (no esta en
 * Forge, y una copia nuestra se quedaria vieja) ni quitar el daño de
 * comandante (es una regla del motor; a 20 vidas casi nunca llega a 21).
 *
 * <p>Interruptor en el pie del inicio, solo en Commander con un rival.
 */
public final class DuelCommander {

    private DuelCommander() {
    }

    /** Las vidas de cada jugador. */
    public static final int LIFE = 20;

    /** Si se juega: puesto, Commander y un solo rival. */
    public static boolean applies(final boolean on, final GameType type, final int opponents) {
        return on && type == GameType.Commander && opponents == 1;
    }

    /** Los asientos con 20 vidas, o {@code base} tal cual si no se juega. */
    public static NeoGame.Seating wrap(final NeoFormat format, final NeoGame.Seating base,
                                       final boolean on, final int opponents) {
        if (format == null || !applies(on, format.getGameType(), opponents)) {
            return base;
        }
        return new NeoGame.Seating() {
            @Override
            public EnumSet<GameType> variants() {
                return base == null ? EnumSet.of(format.getGameType()) : base.variants();
            }

            @Override
            public GameType gameType() {
                return base == null ? null : base.gameType();
            }

            @Override
            public RegisteredPlayer human(final Deck deck, final int seats) {
                return life(base == null ? format.register(deck, seats) : base.human(deck, seats));
            }

            @Override
            public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
                return life(base == null ? format.register(deck, seats) : base.opponent(i, deck, seats));
            }

            @Override
            public forge.LobbyPlayer player(final int i, final String aiProfile) {
                return base == null ? null : base.player(i, aiProfile);
            }
        };
    }

    private static RegisteredPlayer life(final RegisteredPlayer rp) {
        if (rp != null) {
            rp.setStartingLife(LIFE);
        }
        return rp;
    }
}
