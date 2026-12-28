package forge.neo.league;

import java.util.EnumSet;

import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoGame;
import forge.player.GamePlayerUtil;

/**
 * Los asientos de un partido de la Liga: cada rival se sienta con SU nombre, SU cara
 * y la IA de su estilo, y no con los de Personalizar. Contra ti hay uno; mirando a
 * otros dos, los dos, y el primero va abajo.
 */
public final class LeagueSeating implements NeoGame.Seating {

    private final League league;
    private final LeagueRival[] rivals;

    public LeagueSeating(final League league, final LeagueRival... rivals) {
        this.league = league;
        this.rivals = rivals;
    }

    @Override
    public EnumSet<GameType> variants() {
        return EnumSet.of(league.format().getGameType());
    }

    @Override
    public boolean plain() {
        return true;
    }

    /** Sus mazos los monta la propia liga: avisar de lo que la IA juega mal no ayuda a nadie. */
    @Override
    public boolean warnsAboutAICards() {
        return false;
    }

    @Override
    public RegisteredPlayer human(final Deck deck, final int seats) {
        return league.format().register(deck, seats);
    }

    @Override
    public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
        return league.format().register(deck, seats);
    }

    @Override
    public LobbyPlayer player(final int i, final String aiProfile) {
        final LeagueRival r = rivals[Math.min(i, rivals.length - 1)];
        return GamePlayerUtil.createAiPlayer(r.name(), r.face(), league.aiProfileOf(r));
    }
}
