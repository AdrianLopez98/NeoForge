package forge.neo.match;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.common.collect.Table;

import forge.game.Game;
import forge.game.GameLogEntryType;
import forge.game.GameType;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityKey;
import forge.game.card.Card;
import forge.card.GamePieceType;
import forge.game.card.TokenCreateTable;
import forge.game.event.GameEventAddLog;
import forge.game.player.Player;
import forge.game.replacement.ReplaceToken;
import forge.game.replacement.ReplacementLayer;
import forge.game.replacement.ReplacementType;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.neo.NeoSettings;
import forge.neo.NeoText;

/**
 * <b>El limite de fichas por jugador</b> (Discord, 23-12-2026: un movil flojo
 * en el que el motor se cae al llegar al millar de fichas). Un ajuste apagado
 * de fabrica; encendido, quien ya tiene N fichas no crea mas, sea quien sea.
 *
 * <p>No se toca el motor: cada jugador lleva en su zona de mando una carta
 * nuestra que no se pinta, con un efecto de reemplazo de los de Forge (el de
 * las cartas que doblan fichas) que RECORTA lo que se va a crear.
 *
 * <p>Tres cosas que no se ven:
 * <ul>
 *   <li><b>La capa es {@code CantHappen}</b> porque es la unica que el motor
 *       aplica sin preguntar. En la normal, con una carta que dobla fichas
 *       delante, el jugador tendria que elegir el orden en cada ficha.
 *   <li><b>Son varios eslabones</b> y no uno: un efecto actua una sola vez por
 *       suceso, y detras de cada carta que dobla hay que volver a recortar.
 *   <li><b>Una carta por jugador</b>, aunque actua solo la del primero que siga
 *       vivo: al perder, sus cartas dejan la partida, y con una sola el limite
 *       se iria con el.
 * </ul>
 */
public final class TokenLimit {

    /** Lo que se ofrece en Ajustes; 0 = sin limite. */
    public static final int[] CHOICES = {0, 50, 100, 200};

    static final String NAME = "Token limit";

    /** Recortes por suceso: uno mas que las cartas que doblan que haya en mesa. */
    private static final int LINKS = 12;

    private TokenLimit() {
    }

    /** El limite elegido, o 0. {@code -Dneo.tokenLimit=N} lo fuerza. */
    public static int chosen() {
        return Math.max(0, Integer.getInteger("neo.tokenLimit",
                NeoSettings.getInt(NeoSettings.TOKEN_LIMIT, 0)));
    }

    /**
     * Si esta partida lo lleva. La Horda no (son sus fichas) ni las salas en
     * red (todos tendrian que aceptar el mismo) ni los puzzles (la solucion
     * puede necesitarlas).
     */
    static boolean allowed(final Game game) {
        if (game.getRules() != null && game.getRules().getGameType() == GameType.Puzzle) {
            return false;
        }
        if (forge.neo.net.NeoLobby.isHostingLobby()) {
            return false;
        }
        for (final Player p : game.getPlayers()) {
            if (forge.neo.horde.HordeFace.isHorde(p.getView())) {
                return false;
            }
        }
        return true;
    }

    /** Lo pone en esta partida si el jugador lo ha pedido. En el hilo del motor. */
    public static void install(final Game game) {
        final int limit = chosen();
        if (game != null && limit > 0 && allowed(game)) {
            install(game, limit);
        }
    }

    static void install(final Game game, final int limit) {
        for (final Player p : game.getPlayers()) {
            final Card card = new Card(game.nextCardId(), null, game);
            card.setOwner(p);
            card.setGamePieceType(GamePieceType.EFFECT);
            card.setName(NAME);
            card.setRenderForUI(false);
            Cap previous = null;
            for (int i = 0; i < LINKS; i++) {
                final Cap cap = new Cap(card, limit, previous);
                card.addReplacementEffect(cap);
                previous = cap;
            }
            p.getZone(ZoneType.Command).add(card);
        }
        System.out.println("[fichas] limite de " + limit + " por jugador");
    }

    /** Cuantas fichas controla ahora mismo. */
    static int count(final Player p) {
        int n = 0;
        for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
            if (c.isToken()) {
                n++;
            }
        }
        return n;
    }

    /** Un eslabon: deja en la tabla solo las fichas que caben. */
    private static final class Cap extends ReplaceToken {

        private final int limit;
        private final Cap previous;
        /** El turno en que ya se conto en el registro: en un combo seria una linea por ficha. */
        private int loggedTurn = -1;

        Cap(final Card host, final int limit, final Cap previous) {
            super(params(), host, true);
            this.limit = limit;
            this.previous = previous;
            setActiveZone(EnumSet.of(ZoneType.Command));
            setLayer(ReplacementLayer.CantHappen);
        }

        private static Map<String, String> params() {
            final Map<String, String> m = new HashMap<>();
            m.put("Event", "CreateToken");
            m.put("ActiveZones", "Command");
            m.put("Layer", "CantHappen");
            return m;
        }

        /** {@code setMode} es de su paquete; el tipo se dice aqui. */
        @Override
        public ReplacementType getMode() {
            return ReplacementType.CreateToken;
        }

        @Override
        public boolean canReplace(final Map<AbilityKey, Object> runParams) {
            if (previous != null && !previous.hasRun()) {
                return false;
            }
            final Game game = getHostCard().getGame();
            if (game.getPlayers().isEmpty()
                    || game.getPlayers().get(0) != getHostCard().getController()) {
                return false;
            }
            return runParams.get(AbilityKey.Token) instanceof TokenCreateTable table
                    && !trim(table, false).isEmpty();
        }

        /**
         * El recorte se hace aqui, que es donde el motor entrega la tabla justo
         * antes de resolver; la habilidad que resuelve despues no cambia nada y
         * es la suya, asi que el suceso sigue como "actualizado".
         */
        @Override
        public void setReplacingObjects(final Map<AbilityKey, Object> runParams, final SpellAbility sa) {
            if (runParams.get(AbilityKey.Token) instanceof TokenCreateTable table) {
                final List<Player> full = trim(table, true);
                final Game game = getHostCard().getGame();
                final int turn = game.getPhaseHandler() == null ? 0 : game.getPhaseHandler().getTurn();
                if (!full.isEmpty() && previous == null && loggedTurn != turn) {
                    loggedTurn = turn;
                    for (final Player p : full) {
                        game.fireEvent(new GameEventAddLog(GameLogEntryType.EFFECT_REPLACED,
                                NeoText.get("tokenLimit.log", p.getName(), limit)));
                    }
                }
            }
            super.setReplacingObjects(runParams, sa);
        }

        @Override
        public SpellAbility ensureAbility() {
            if (getOverridingAbility() == null) {
                setOverridingAbility(AbilityFactory.getAbility(
                        "DB$ ReplaceToken | Type$ Amount | Amount$ Plus.0", getHostCard()));
            }
            return getOverridingAbility();
        }

        /** @return los jugadores que se pasarian; con {@code apply}, ademas lo recorta */
        private List<Player> trim(final TokenCreateTable table, final boolean apply) {
            final List<Player> full = new ArrayList<>();
            final Map<Player, Integer> room = new HashMap<>();
            final List<Table.Cell<Player, Card, Integer>> cells = new ArrayList<>(table.cellSet());
            for (final Table.Cell<Player, Card, Integer> cell : cells) {
                final Player creator = cell.getRowKey();
                final Card token = cell.getColumnKey();
                final int wanted = cell.getValue();
                final Player owner = token.getController() == null ? creator : token.getController();
                final int left = room.computeIfAbsent(owner, p -> Math.max(0, limit - count(p)));
                final int fits = Math.min(Math.max(0, wanted), left);
                room.put(owner, left - fits);
                if (fits >= wanted) {
                    continue;
                }
                if (!full.contains(owner)) {
                    full.add(owner);
                }
                if (apply) {
                    if (fits == 0) {
                        table.remove(creator, token);
                    } else {
                        table.put(creator, token, fits);
                    }
                }
            }
            return full;
        }
    }
}
