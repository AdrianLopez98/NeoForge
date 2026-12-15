package forge.neo.match;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.google.common.eventbus.Subscribe;

import forge.game.Game;
import forge.game.GameLogEntryType;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.event.GameEventPlayerPoisoned;
import forge.game.event.GameEventTurnPhase;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.neo.NeoText;

/**
 * <b>Cuando y con que cae cada jugador</b> (Discord, 06-12-2026: <i>"record
 * how and why each player lost, including the source of lethal damage or the
 * effect responsible ... a brief end-of-game summary"</i>).
 *
 * <p>{@link EndReason} ya decia POR QUE (vida a 0, veneno, comandante...),
 * leyendolo de {@code Player.getOutcome()}. Lo que el motor NO guarda es
 * <b>con que</b>: {@code loseConditionMet(LifeReachedZero, null)} no lleva
 * carta, y perder tampoco dispara ningun evento ni escribe nada en el
 * registro — en una mesa de cuatro, alguien desaparecia sin una linea.
 *
 * <p>Asi que se escucha la partida (en el hilo del motor, como
 * {@link GameStats}, que es quien lo engancha) y se apunta el <b>ultimo
 * golpe</b> a la vida y al veneno de cada jugador:
 * <ul>
 * <li>Dano: los {@code GameEventPlayerDamaged} llegan ANTES del
 * {@code LivesChanged} que bajan la vida (el dano se acumula y luego se
 * procesa), asi que se juntan en una tanda y la tanda es la causa. En combate,
 * varias criaturas: la que mas pego, "y N mas".</li>
 * <li>Perdida de vida sin dano (drenar, pagar...) y veneno sin infectar: el
 * evento no trae carta, asi que se mira lo que esta resolviendo la pila (el
 * mismo truco de {@code GameStats}). Si no resuelve nada, no se nombra
 * ninguna carta: mejor nada que una equivocada.</li>
 * <li>Two-Headed Giant: la vida es del equipo y el companyero cae con el, sin
 * dano propio; la tanda va por equipo.</li>
 * <li>Una carta boca abajo no se nombra (en mitad de una partida a varios
 * solo se revelan las del que pierde).</li>
 * </ul>
 *
 * <p>Al ver un jugador con resultado nuevo se guarda el turno y la causa ya
 * en TEXTO (lo lee la interfaz despues, desde otro hilo) y se escribe una
 * linea {@code INFORMATION} en el registro de Forge (la que ensenyan los paneles del registro, PC y Android; {@code GAME_OUTCOME} no sale en ninguno). Java puro: Android lo
 * usa por el jar sin tocar nada (lo engancha {@code GameStats.attach}).
 */
public final class Eliminations {

    private static final Map<Game, Eliminations> BY_GAME = Collections.synchronizedMap(new WeakHashMap<>());

    /** Lo que se sabe de un jugador que ha caido. */
    public static final class Out {
        public final int turn;
        /** "7 combat damage from Craterhoof Behemoth (Paige)", o null. */
        public final String cause;
        public final int order;

        Out(final int turn, final String cause, final int order) {
            this.turn = turn;
            this.cause = cause;
            this.order = order;
        }
    }

    private static final class Hit {
        final String source;
        int amount;

        Hit(final String source, final int amount) {
            this.source = source;
            this.amount = amount;
        }
    }

    /** Una tanda de dano a una "bolsa de vida" (un jugador, o su equipo en 2HG). */
    private static final class Batch {
        final Map<String, Hit> hits = new LinkedHashMap<>();
        boolean combat;
        final Set<Integer> consumed = new HashSet<>();
    }

    static void attach(final Game game) {
        if (game == null) {
            return;
        }
        synchronized (BY_GAME) {
            if (BY_GAME.containsKey(game)) {
                return;
            }
            final Eliminations e = new Eliminations(game);
            BY_GAME.put(game, e);
            game.subscribeToEvents(e);
        }
    }

    /** Las de esa partida, o null (invitado en red, repeticion). */
    public static Eliminations of(final Game game) {
        return game == null ? null : BY_GAME.get(game);
    }

    private final WeakReference<Game> game;
    private final Map<String, Batch> batches = new HashMap<>();
    private final Map<Integer, String> lifeCause = new HashMap<>();
    private final Map<Integer, String> poisonCause = new HashMap<>();
    private final Map<Integer, Out> out = new HashMap<>();

    private Eliminations(final Game game) {
        this.game = new WeakReference<>(game);
    }

    /** Lo apuntado de ese jugador, o null si no ha caido (o no se vio). */
    public synchronized Out of(final Player p) {
        return p == null ? null : out.get(p.getId());
    }

    @Subscribe
    public void receive(final GameEvent ev) {
        try {
            if (ev instanceof GameEventPlayerDamaged d) {
                onDamaged(d);
            } else if (ev instanceof GameEventPlayerLivesChanged l) {
                onLife(l);
            } else if (ev instanceof GameEventPlayerPoisoned p) {
                onPoisoned(p);
            } else if (ev instanceof GameEventTurnPhase) {
                // Una tanda que no llego a bajar la vida (prevenida, "no puedes
                // perder vida") no puede explicar lo que pase en otra fase.
                synchronized (this) {
                    batches.clear();
                }
            }
            checkOutcomes();
        } catch (final RuntimeException e) {
            // Es un apunte: nunca puede tumbar la partida.
        }
    }

    private synchronized void onDamaged(final GameEventPlayerDamaged d) {
        if (d.amount() <= 0 || d.target() == null) {
            return;
        }
        final String src = sourceName(d.source());
        if (d.infect()) {
            poisonCause.put(d.target().getId(), NeoText.get("over.cause.infect", d.amount(), src));
            return;
        }
        final String pool = pool(d.target());
        Batch b = batches.get(pool);
        if (b == null || !b.consumed.isEmpty()) {
            b = new Batch();
            batches.put(pool, b);
        }
        b.combat |= d.combat();
        // Por carta, no por nombre: nueve osos son "y 8 mas", no "y 1 mas".
        final String key = d.source() == null ? src : "c" + d.source().getId();
        b.hits.computeIfAbsent(key, k -> new Hit(src, 0)).amount += d.amount();
    }

    private synchronized void onLife(final GameEventPlayerLivesChanged l) {
        if (l.player() == null || l.newLives() >= l.oldLives()) {
            return;
        }
        final int id = l.player().getId();
        final Batch b = batches.get(pool(l.player()));
        if (b != null && !b.hits.isEmpty() && !b.consumed.contains(id)) {
            b.consumed.add(id);
            lifeCause.put(id, batchText(b));
            return;
        }
        final String by = resolvingSource();
        if (by != null) {
            lifeCause.put(id, NeoText.get("over.cause.lifeLoss", l.oldLives() - l.newLives(), by));
        } else if (b != null && !b.hits.isEmpty() && sharedLife()) {
            // La misma tanda, otra vez: en 2HG el dano de cada uno del equipo
            // se procesa aparte y la vida compartida baja dos veces por cabeza.
            lifeCause.put(id, batchText(b));
        } else {
            lifeCause.remove(id);
        }
    }

    private synchronized void onPoisoned(final GameEventPlayerPoisoned p) {
        if (p.receiver() == null || p.amount() <= 0) {
            return;
        }
        // El dano con infectar ya apunto su carta; esto es para el resto
        // (proliferar, "pon un contador de veneno"), si hay algo resolviendo.
        final String by = resolvingSource();
        if (by != null) {
            poisonCause.put(p.receiver().getId(), NeoText.get("over.cause.poison", by));
        }
    }

    private void checkOutcomes() {
        final Game g = game.get();
        if (g == null) {
            return;
        }
        final List<String> lines = new ArrayList<>();
        synchronized (this) {
            for (final Player p : g.getRegisteredPlayers()) {
                if (out.containsKey(p.getId()) || p.getOutcome() == null || p.getOutcome().lossState == null) {
                    continue;
                }
                final Out o = new Out(g.getPhaseHandler().getTurn(), causeFor(g, p), out.size());
                out.put(p.getId(), o);
                final String line = EndReason.line(p, o);
                if (line != null) {
                    lines.add(line);
                }
            }
        }
        for (final String line : lines) {
            g.getGameLog().add(GameLogEntryType.INFORMATION, line);
        }
    }

    private String causeFor(final Game g, final Player p) {
        final Map<Integer, String> causes;
        switch (p.getOutcome().lossState) {
            case LifeReachedZero:
                causes = lifeCause;
                break;
            case Poisoned:
                causes = poisonCause;
                break;
            default:
                return null;
        }
        final String own = causes.get(p.getId());
        if (own != null || !g.getRules().hasSharedTeamTurns()) {
            return own;
        }
        // 2HG: el companyero cae con el equipo, sin golpe propio.
        for (final Player mate : g.getRegisteredPlayers()) {
            if (mate != p && mate.getTeam() == p.getTeam() && causes.get(mate.getId()) != null) {
                return causes.get(mate.getId());
            }
        }
        return null;
    }

    private boolean sharedLife() {
        final Game g = game.get();
        return g != null && g.getRules().hasSharedTeamTurns();
    }

    /** La vida es del equipo en 2HG: la tanda tambien. */
    private String pool(final PlayerView pv) {
        final Game g = game.get();
        if (g != null && g.getRules().hasSharedTeamTurns()) {
            final Player p = g.getPlayer(pv);
            if (p != null && p.getTeam() >= 0) {
                return "t" + p.getTeam();
            }
        }
        return "p" + pv.getId();
    }

    private static String batchText(final Batch b) {
        Hit top = null;
        int total = 0;
        for (final Hit h : b.hits.values()) {
            total += h.amount;
            if (top == null || h.amount > top.amount) {
                top = h;
            }
        }
        final int others = b.hits.size() - 1;
        final String from = others > 0 ? NeoText.get("over.cause.more", top.source, others) : top.source;
        return NeoText.get(b.combat ? "over.cause.combat" : "over.cause.damage", total, from);
    }

    /** La carta que esta resolviendo ahora, con su duenyo, o null. */
    private String resolvingSource() {
        final Game g = game.get();
        if (g == null || !g.getStack().isResolving()) {
            return null;
        }
        final SpellAbility sa = g.getStack().peekAbility();
        if (sa == null || sa.getHostCard() == null) {
            return null;
        }
        final Card host = sa.getHostCard();
        return sourceName(CardView.get(host));
    }

    /** "Craterhoof Behemoth (Paige)"; una carta boca abajo, sin nombre. */
    private static String sourceName(final CardView c) {
        if (c == null) {
            return "?";
        }
        final String name = c.isFaceDown() || c.getCurrentState() == null
                ? NeoText.get("over.cause.faceDown")
                : EndReason.cardName(c.getCurrentState().getName());
        final PlayerView by = c.getController();
        return by == null ? name : NeoText.get("over.cause.source", name, by.getName());
    }
}
