package forge.neo.horde;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.google.common.eventbus.Subscribe;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.GameRules;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventBlockersDeclared;
import forge.game.event.GameEventTurnPhase;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import forge.neo.match.NeoFormat;
import forge.neo.match.SafeAi;
import forge.player.GamePlayerUtil;

/**
 * Una partida contra la Horda sin interfaz, dos IA de verdad, apuntando si se
 * cumplen las reglas. Lo usan {@link HordeCheck} (reglas) y la medida de
 * dificultad ({@code -Dneo.horde.measure=N}).
 *
 * <p>Todo lo que mira se lee en el hilo de la partida: los avisos del motor
 * llegan ahi, uno a uno y con la partida parada en ese punto.
 */
final class HordeSim {

    final HordeBattle battle;
    final Game game;
    final Player horde;
    /** Tu sitio: el que lleva el primer turno. */
    final Player survivor;
    /** Tu y tus aliados, en el orden en que juegan. */
    final List<Player> survivors;

    /** Lo que no ha cumplido las reglas, con el turno. */
    final List<String> broken = new ArrayList<>();
    /** Los turnos de los supervivientes (de todos) antes del primero de la Horda. -1 si no llego a jugar. */
    int turnsBeforeHorde = -1;
    /** Si el superviviente jugo el primer turno. */
    boolean survivorFirst;
    int hordeTurns;
    int attacksSeen;
    int lostSpells;
    boolean finished;
    /** Como estaba la mesa, si no acabo a tiempo. */
    String stuck;

    private int survivorTurns;
    /** La biblioteca de la Horda al empezar su turno; 0 fuera de el. */
    private int libraryAtUpkeep;
    /** Si ha salido alguna carta: el tamanyo no vale, que Chaos Warp le devuelve una. */
    private boolean leftLibrary;
    /** Cuantas cartas han salido de su biblioteca en toda la partida. */
    int revealed;
    /** Las que NO eran fichas en su primer turno: una por cada vez que revela. */
    int firstTurnSpells;
    /** Lo mismo, turno a turno de la Horda: con aliados, una por superviviente EN PIE. */
    final List<Integer> spellsByHordeTurn = new java.util.concurrent.CopyOnWriteArrayList<>();
    private boolean anyTurn;
    private Consumer<HordeSim> atMain;

    HordeSim(final HordeBattle battle, final Deck yours, final NeoFormat format) {
        this.battle = battle;
        final int seats = battle.survivors() + 1;
        final List<RegisteredPlayer> seated = new ArrayList<>();
        final RegisteredPlayer me = battle.human(yours, seats);
        me.setPlayer(GamePlayerUtil.createAiPlayer("Survivor", 0, 0));
        seated.add(me);
        // Los aliados, y la Horda la ultima: como los sienta NeoGame.
        final List<Deck> rivals = battle.seatDecks();
        for (int i = 0; i < rivals.size(); i++) {
            final RegisteredPlayer p = battle.opponent(i, rivals.get(i), seats);
            final forge.LobbyPlayer who = battle.player(i, null);
            p.setPlayer(who != null ? who : GamePlayerUtil.createAiPlayer("Ally " + (i + 1), i + 1, 0));
            seated.add(p);
        }
        final GameRules rules = new GameRules(format.getGameType());
        rules.setGamesPerMatch(1);
        rules.setAppliedVariants(battle.variants());
        rules.setWarnAboutAICards(false);
        game = new Match(rules, seated, "Horde").createGame();
        survivor = game.getPlayers().get(0);
        horde = game.getPlayers().get(game.getPlayers().size() - 1);
        survivors = new ArrayList<>(game.getPlayers().subList(0, game.getPlayers().size() - 1));
        game.subscribeToEvents(this);
    }

    /** Que hacer en cada fase principal 1 (la de cualquiera), en el hilo de la partida. */
    HordeSim atMain(final Consumer<HordeSim> what) {
        atMain = what;
        return this;
    }

    /** Juega hasta el final o hasta {@code seconds}; si no acaba, {@link #finished} es false. */
    HordeSim play(final int seconds) {
        final Throwable[] crash = new Throwable[1];
        final Thread t = new Thread(() -> {
            try {
                game.getMatch().startGame(game, () -> SafeAi.protect(game));
            } catch (final Throwable e) {
                crash[0] = e;
            }
        }, "Game-horde-sim");
        t.setDaemon(true);
        t.start();
        try {
            t.join(seconds * 1000L);
            finished = !t.isAlive() && crash[0] == null;
            if (t.isAlive()) {
                game.setGameOver(GameEndReason.Draw);
                t.join(5000L);
            }
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!finished) {
            stuck = "turno " + turn() + ", " + creatures() + " criaturas suyas, "
                    + survivor.getCardsIn(ZoneType.Battlefield).size() + " permanentes tuyos, pila "
                    + game.getStack().size() + ", biblioteca " + library() + stackSources();
        }
        if (crash[0] != null) {
            broken.add("la partida ha reventado: " + crash[0]);
            crash[0].printStackTrace();
        }
        return this;
    }

    int turn() {
        return game.getPhaseHandler().getTurn();
    }

    int library() {
        return horde.getCardsIn(ZoneType.Library).size();
    }

    int creatures() {
        return horde.getCreaturesInPlay().size();
    }

    /** Si han ganado los supervivientes: con aliados se gana en equipo, aunque tu hayas caido. */
    boolean survivorWon() {
        return finished && horde.hasLost();
    }

    @Subscribe
    public void onPhase(final GameEventTurnPhase e) {
        // "mine" es de cualquier superviviente: lo que no es turno de la Horda.
        final boolean mine = e.playerTurn() != null && e.playerTurn().getId() != horde.getId();
        if (e.phase() == PhaseType.UPKEEP) {
            if (!anyTurn) {
                anyTurn = true;
                survivorFirst = mine;
            }
            if (libraryAtUpkeep > 0 && !leftLibrary) {
                broken.add("turno " + turn() + ": la Horda no ha revelado nada, sigue con " + library() + " cartas "
                        + horde.getCardsIn(ZoneType.Library, 3) + ", mesa " + horde.getCardsIn(ZoneType.Battlefield)
                        + ", la tuya " + survivor.getCardsIn(ZoneType.Battlefield));
                if (Boolean.getBoolean("neo.horde.trace")) {
                    final List<forge.game.GameLogEntry> log = game.getGameLog().getLogEntries(null);
                    for (int i = Math.min(140, log.size()) - 1; i >= 0; i--) {
                        System.out.println("  [registro] " + log.get(i));
                    }
                }
            }
            libraryAtUpkeep = mine ? 0 : library();
            leftLibrary = false;
            if (mine) {
                survivorTurns++;
            } else {
                hordeTurns++;
                if (Boolean.getBoolean("neo.horde.trace")) {
                    System.out.println("  [traza] turno " + turn() + " biblioteca " + horde.getCardsIn(ZoneType.Library, 3)
                            + " de " + library() + " mesa " + horde.getCardsIn(ZoneType.Battlefield) + " mano "
                            + horde.getCardsIn(ZoneType.Hand) + " vida tuya " + survivor.getLife());
                }
                if (turnsBeforeHorde < 0) {
                    turnsBeforeHorde = survivorTurns;
                }
            }
        }
        if (e.phase() == PhaseType.DRAW && !mine) {
            broken.add("turno " + turn() + ": la Horda tiene paso de robar");
        }
        // Al pasar a combate, la Horda no puede guardarse nada: ni cartas-ficha en
        // ningun sitio, ni lo revelado en el exilio.
        if (e.phase() == PhaseType.COMBAT_BEGIN && !mine) {
            for (final ZoneType z : Arrays.asList(ZoneType.Exile, ZoneType.Graveyard)) {
                for (final Card c : horde.getCardsIn(z)) {
                    if (c.getName().startsWith(HordeCards.TOKEN_PREFIX)) {
                        broken.add("turno " + turn() + ": una carta-ficha en " + z + ": " + c);
                    }
                }
            }
        }
        if (e.phase() == PhaseType.MAIN1 && atMain != null) {
            atMain.accept(this);
        }
    }

    @Subscribe
    public void onMove(final forge.game.event.GameEventCardChangeZone e) {
        if (e.from() != null && e.from().zoneType() == ZoneType.Library && e.from().player() != null
                && e.from().player().getId() == horde.getId()) {
            leftLibrary = true;
            revealed++;
            if (hordeTurns >= 1 && game.getPhaseHandler().isPlayerTurn(horde) && e.card() != null
                    && !e.card().getName().startsWith(HordeCards.TOKEN_PREFIX)) {
                if (hordeTurns == 1) {
                    firstTurnSpells++;
                }
                while (spellsByHordeTurn.size() < hordeTurns) {
                    spellsByHordeTurn.add(0);
                }
                spellsByHordeTurn.set(hordeTurns - 1, spellsByHordeTurn.get(hordeTurns - 1) + 1);
            }
        }
    }

    @Subscribe
    public void onAttack(final GameEventAttackersDeclared e) {
        if (e.player() == null || e.player().getId() != horde.getId()) {
            return;
        }
        attacksSeen += e.attackersMap().size();
        for (final Card c : horde.getCreaturesInPlay()) {
            if (c.isAttacking() || c.isTapped()) {
                continue;
            }
            for (final Player s : survivors) {
                if (!s.hasLost() && forge.game.combat.CombatUtil.canAttack(c, s)
                        // Con un impuesto (Ghostly Prison) no esta obligada a pagar: 508.1d.
                        && forge.game.combat.CombatUtil.getAttackCost(game, c, s) == null) {
                    broken.add("turno " + turn() + ": " + c + " podia atacar y no ataca");
                    break;
                }
            }
        }
    }

    @Subscribe
    public void onBlock(final GameEventBlockersDeclared e) {
        if (e.defendingPlayer() == null || e.defendingPlayer().getId() != horde.getId()) {
            return;
        }
        for (final Card c : horde.getCreaturesInPlay()) {
            if (game.getCombat() != null && game.getCombat().isBlocking(c)) {
                broken.add("turno " + turn() + ": la Horda bloquea con " + c);
            }
        }
    }

    /**
     * De donde sale lo que hay en la pila, por si se queda atascada: los cinco
     * origenes que mas se repiten. Solo para el aviso de "sin acabar".
     */
    private String stackSources() {
        if (game.getStack().size() < 20) {
            return "";
        }
        final java.util.Map<String, Integer> count = new java.util.HashMap<>();
        try {
            for (final forge.game.spellability.SpellAbilityStackInstance si : game.getStack()) {
                final String who = si.getSourceCard() == null ? "?" : si.getSourceCard().getName()
                        + " (" + (si.getActivatingPlayer() == null ? "?" : si.getActivatingPlayer().getName()) + ")";
                count.merge(who, 1, Integer::sum);
            }
        } catch (final RuntimeException e) {
            return " [pila ilegible: " + e + "]";
        }
        final StringBuilder out = new StringBuilder(" [pila:");
        count.entrySet().stream().sorted(java.util.Map.Entry.<String, Integer>comparingByValue().reversed()).limit(5)
                .forEach(e -> out.append(' ').append(e.getValue()).append("x ").append(e.getKey()).append(';'));
        return out.append(']').toString();
    }
}
