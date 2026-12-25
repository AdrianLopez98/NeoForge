package forge.neo.conquest;

import forge.LobbyPlayer;
import forge.deck.Deck;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.PreparedMatch;
import forge.gamemodes.planarconquest.ConquestBattle;
import forge.gamemodes.planarconquest.ConquestChaosBattle;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestController;
import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome;
import forge.gamemodes.planarconquest.ConquestLocation;
import forge.gamemodes.planarconquest.ConquestRewardStep;
import forge.item.PaperCard;
import forge.model.FModel;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Una batalla de Planar Conquest, de montarla a cobrarla. Sin JavaFX: la mesa la
 * pone cada interfaz ({@link Table}).
 *
 * <p>Los asientos los monta Forge entero ({@code ConquestController.prepareBattle}):
 * las 10 vidas de mas en Commander, el avatar de Vanguard, el planeswalker, los
 * planos. Aqui solo se juegan y se cierran, y ahi estan los dos fallos que esto
 * evita:
 *
 * <ul>
 *   <li><b>Quien ha ganado se pregunta con el jugador que se ha SENTADO.</b>
 *       Nuestra partida pone al humano con su nombre de Personalizar, y el
 *       controlador compara con el que monto el, por nombre: ganabas y contaba
 *       como derrota. Por eso no se usa su {@code recordOutcome}.</li>
 *   <li><b>La batalla siempre se cierra</b>, tambien si el motor revienta. Si se
 *       quedara abierta, todas las siguientes se negarian a empezar sin decir
 *       nada.</li>
 * </ul>
 */
public final class ConquestFight {

    /** Donde se juega. Devuelve la partida acabada, o null si no ha llegado a acabar. */
    public interface Table {
        GameView play(Seats seats);
    }

    /** Lo que necesita la mesa. */
    public record Seats(Deck deck, Deck opponentDeck, EnumSet<GameType> variants, RegisteredPlayer human,
                        RegisteredPlayer opponent, LobbyPlayer opponentPlayer, PaperCard face, int gamesPerMatch, boolean chaos) {
    }

    /** Como ha acabado: BROKEN es que la partida ha fallado y no cuenta. */
    public enum Ending { WON, LOST, BROKEN }

    /**
     * @param steps     lo ganado, en el orden en que se ensenya. YA esta aplicado y guardado
     * @param firstWin  si la casilla se ha conquistado ahora
     * @param chaosOwed si la ruleta ha caido en una batalla del caos
     */
    public record Result(Ending ending, String event, ChaosWheelOutcome wheel, List<ConquestRewardStep> steps,
                         boolean firstWin, boolean chaosOwed, String packName) {
    }

    /** Solo pruebas: donde se para la ruleta. */
    static volatile ChaosWheelOutcome nextWheel;

    private final ConquestBattle battle;

    private ConquestFight(final ConquestBattle battle) {
        this.battle = battle;
    }

    /** La de la casilla donde se esta, o null si el mazo no vale para jugar. */
    public static ConquestFight here() {
        final ConquestCommander lead = ConquestSession.model().getSelectedCommander();
        if (lead.getDeckProblem() != null) {
            return null;
        }
        final ConquestLocation loc = ConquestSession.model().getCurrentLocation();
        return new ConquestFight(ConquestSession.playable(loc).createBattle(loc, 0));
    }

    /** Una del caos: un rival de la Quest al azar, al mejor de tres. Lee sus duelos del disco. */
    public static ConquestFight chaos() {
        return new ConquestFight(new ConquestChaosBattle());
    }

    public boolean isChaos() {
        return battle instanceof ConquestChaosBattle;
    }

    public String eventName() {
        return battle.getEventName();
    }

    public String opponentName() {
        return ConquestSession.opponentName(battle.getOpponentName(), battle.getEventName());
    }

    /** La carta que le hace de cara en la mesa. En el caos, la mejor de su mazo. */
    private PaperCard face() {
        return isChaos() ? forge.neo.quest.DuelFace.bestCardOf(battle.getOpponentDeck())
                : ConquestSession.face(ConquestSession.playable(battle.getLocation()));
    }

    /** El mundo del que sale el rival del caos (y sus sobres), o null. */
    public String worldName() {
        // El "(*)" es una marca de Forge en sus ficheros de mundos, no parte del nombre.
        return battle instanceof ConquestChaosBattle c ? c.getWorldName().replace("(*)", "").trim() : null;
    }

    /** La juega entera, la apunta y cobra. Se queda esperando hasta que acaba. */
    public Result play(final Table table) {
        final ConquestController controller = FModel.getConquest();
        final PreparedMatch match;
        try {
            match = controller.prepareBattle(battle, null);
        } catch (final RuntimeException e) {
            System.err.println("[conquest] la batalla no se puede montar: " + e);
            e.printStackTrace();
            controller.cancelBattle();
            return broken();
        }
        if (match == null) {
            System.err.println("[conquest] ya habia una batalla abierta: " + controller.getActiveBattle());
            return broken();
        }
        GameView game = null;
        try {
            game = table.play(seats(match));
        } catch (final RuntimeException e) {
            System.err.println("[conquest] la batalla ha fallado: " + e);
            e.printStackTrace();
        }
        if (game == null) {
            controller.cancelBattle();
            return broken();
        }
        final ConquestBattle.Outcome outcome =
                battle.recordOutcome(ConquestSession.model(), game, match.human().getPlayer());
        // Dejar a medias un partido del caos lo apunta como perdido el propio finish().
        controller.finishBattle();
        if (outcome != ConquestBattle.Outcome.WON) {
            return new Result(Ending.LOST, battle.getEventName(), null, List.of(), false, false, null);
        }
        return claim(nextWheel != null ? nextWheel : ChaosWheelOutcome.random());
    }

    /** Solo capturas: gana la casilla de ahora sin jugarla (o la region entera) y cobra. */
    public static Result testWin(final String wheel, final boolean wholeRegion) {
        final forge.gamemodes.planarconquest.ConquestData d = ConquestSession.model();
        final ConquestLocation at = d.getCurrentLocation();
        final forge.gamemodes.planarconquest.ConquestPlane p = d.getCurrentPlane();
        Result last = null;
        for (int i = 0; i < p.getRowsPerRegion() * p.getCols(); i++) {
            final ConquestLocation loc = wholeRegion ? new ConquestLocation(p, 0, i / p.getCols(), i % p.getCols()) : at;
            final ConquestFight f = new ConquestFight(ConquestSession.playable(loc).createBattle(loc, 0));
            if (!wholeRegion || !d.getCurrentPlaneData().hasConquered(loc)) {
                d.addWin(f.battle);
                last = f.claim(ChaosWheelOutcome.valueOf(wheel));
            }
            if (!wholeRegion) {
                break;
            }
        }
        return last;
    }

    private Result claim(final ChaosWheelOutcome wheel) {
        final List<ConquestRewardStep> steps = FModel.getConquest().claimRewards(battle, wheel);
        return new Result(Ending.WON, battle.getEventName(), isChaos() ? null : wheel, steps,
                has(steps, ConquestRewardStep.Kind.CONQUER_EMBLEMS), has(steps, ConquestRewardStep.Kind.CHAOS_BATTLE),
                isChaos() ? worldName() : ConquestSession.title(ConquestSession.model().getCurrentPlane()));
    }

    private Result broken() {
        return new Result(Ending.BROKEN, battle.getEventName(), null, List.of(), false, false, null);
    }

    private static boolean has(final List<ConquestRewardStep> steps, final ConquestRewardStep.Kind kind) {
        return steps.stream().anyMatch(s -> s.kind() == kind);
    }

    private Seats seats(final PreparedMatch m) {
        RegisteredPlayer opponent = null;
        for (final RegisteredPlayer p : m.players()) {
            if (p != m.human()) {
                opponent = p;
            }
        }
        opponent.getPlayer().setName(opponentName());
        return new Seats(ConquestSession.model().getSelectedCommander().getDeck(), battle.getOpponentDeck(),
                copy(m.variants()), m.human(), opponent, opponent.getPlayer(), face(), m.rules().getGamesPerMatch(), isChaos());
    }

    /** {@code EnumSet.copyOf} revienta con un conjunto vacio, y casi la mitad de los eventos no lleva variante. */
    private static EnumSet<GameType> copy(final Set<GameType> variants) {
        final EnumSet<GameType> out = EnumSet.noneOf(GameType.class);
        out.addAll((Collection<GameType>) variants);
        return out;
    }
}
