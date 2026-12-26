package forge.neo.match;

import java.util.EnumSet;

import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;

/**
 * <b>Tiny Leaders a 20 vidas</b> (Discord, 26-12-2026: <i>"is there some way to
 * change Tiny Leader starting life to 20, adhering to Tiny Leader Reborn?"</i>).
 * Una casilla en las variantes, que solo se ve en Tiny Leaders y viene apagada.
 *
 * <p>Las 25 las pone Forge en {@code RegisteredPlayer.forVariants}, sumando 5 a
 * la vida que hubiera. Aqui se quitan esas 5 <b>despues</b> (forVariants pisa la
 * vida), en vez de escribir un 20: asi el archienemigo se queda en sus 40.
 *
 * <p>Solo la partida suelta del menu, jugada o mirada. En red los asientos los
 * monta la sala de Forge y se queda en 25.
 *
 * <p>Sin JavaFX: Android, que sienta a mano, llama a {@link #seat}.
 * {@code run.cmd tinylifecheck}.
 */
public final class TinyLife {

    /** Lo que Forge le suma a Tiny Leaders. */
    private static final int EXTRA = 5;

    private TinyLife() {
    }

    public static boolean appliesTo(final NeoFormat format) {
        return format == NeoFormat.TINY_LEADERS;
    }

    /** El asiento ya montado, sin las 5 vidas de mas si esta puesta la casilla. */
    public static RegisteredPlayer seat(final RegisteredPlayer rp, final NeoFormat format, final boolean on) {
        if (on && appliesTo(format)) {
            rp.setStartingLife(rp.getStartingLife() - EXTRA);
        }
        return rp;
    }

    /** Por fuera de todos los demas (Archenemy vuelve a montar el asiento). Sin nada que hacer, {@code base}. */
    public static NeoGame.Seating wrap(final NeoFormat format, final NeoGame.Seating base, final boolean on) {
        if (!on || !appliesTo(format)) {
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
            public boolean warnsAboutAICards() {
                return base == null || base.warnsAboutAICards();
            }

            @Override
            public boolean plain() {
                return base == null || base.plain();
            }

            @Override
            public RegisteredPlayer human(final Deck deck, final int seats) {
                return seat(base == null ? format.register(deck, seats) : base.human(deck, seats), format, true);
            }

            @Override
            public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
                return seat(base == null ? format.register(deck, seats) : base.opponent(i, deck, seats),
                        format, true);
            }

            @Override
            public forge.LobbyPlayer player(final int i, final String aiProfile) {
                return base == null ? null : base.player(i, aiProfile);
            }
        };
    }
}
