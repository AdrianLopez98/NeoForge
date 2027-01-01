package forge.neo.lute;

import java.util.EnumSet;
import java.util.List;

import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.player.GamePlayerUtil;

/**
 * Quien se sienta en un partido del torneo: las reglas de un Sellado y los rivales con
 * su nombre, su cara y su manera de jugar. Uno si juegas tu, los dos si los miras.
 */
public final class LuteSeating implements NeoGame.Seating {

    private final LutePracticeSession session;
    private final int[] rivals;
    private volatile RegisteredPlayer human;
    private volatile RegisteredPlayer rival;

    public LuteSeating(final LutePracticeSession session, final int... rivals) {
        this.session = session;
        this.rivals = rivals;
    }

    /**
     * La cara de ese rival: la misma siempre, dentro de un torneo, y sin repetirse. Cuantas hay
     * se le pregunta a la plataforma: {@code NeoLook} las cuenta con ImageIO, que en Android no esta.
     */
    public static int face(final LutePracticeSession session, final int id) {
        // La ultima de la hoja es una interrogacion.
        final int faces = Math.max(2, forge.gui.GuiBase.getInterface().getAvatarCount()) - 1;
        return Math.floorMod(session.playerName(1).hashCode() + id, faces);
    }

    @Override
    public EnumSet<GameType> variants() {
        return EnumSet.of(NeoFormat.SELLADO.getGameType());
    }

    @Override
    public boolean plain() {
        return true;
    }

    /** Juegan con lo que les ha tocado: avisar de lo que la IA lleva mal no ayuda a nadie. */
    @Override
    public boolean warnsAboutAICards() {
        return false;
    }

    @Override
    public RegisteredPlayer human(final Deck deck, final int seats) {
        human = NeoFormat.SELLADO.register(deck, seats);
        return human;
    }

    @Override
    public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
        rival = NeoFormat.SELLADO.register(deck, seats);
        return rival;
    }

    @Override
    public LobbyPlayer player(final int i, final String aiProfile) {
        final int id = rivals[Math.min(i, rivals.length - 1)];
        return GamePlayerUtil.createAiPlayer(session.playerName(id), face(session, id), session.aiProfile(id));
    }

    /** Con lo que acabaste jugando, banquillo incluido: de ahi sale el botin. */
    public List<Deck> played(final Deck mine, final Deck theirs) {
        return List.of(human == null ? mine : new Deck(human.getDeck()), rival == null ? theirs : new Deck(rival.getDeck()));
    }
}
