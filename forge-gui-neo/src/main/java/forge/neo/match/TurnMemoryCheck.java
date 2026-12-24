package forge.neo.match;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.Table;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.ability.AbilityFactory;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CounterEnumType;
import forge.game.card.CounterType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.replacement.ReplacementEffect;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.HostedMatch;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.neo.NeoSettings;

/**
 * {@code run.cmd turnmemorycheck}: {@link TurnMemory} suelta lo que tiene que
 * soltar y el motor contesta LO MISMO que antes de soltarlo. Al final, la jugada
 * que cerro el juego en un movil, con 45 fichas y por la pila de verdad.
 */
public final class TurnMemoryCheck {

    private static final int ANGELS = 45;

    private static int passed;
    private static int failed;

    private TurnMemoryCheck() {
    }

    public static boolean run() {
        System.out.println("La memoria dentro de un turno (TurnMemory):");
        passed = 0;
        failed = 0;
        check("el motor sigue guardando los contadores donde miramos", TurnMemory.countersField() != null);

        final boolean undo = NeoSettings.getBool(NeoSettings.UNDO_HISTORY, true);
        NeoSettings.setBool(NeoSettings.UNDO_HISTORY, false);
        TurnMemory.applyUndo();
        check("deshacer apagado: el motor lo sabe", ForgeConstants.UNDO_MODE_OFF.equals(
                FModel.getPreferences().getPref(FPref.UI_UNDO_MODE)));
        NeoSettings.setBool(NeoSettings.UNDO_HISTORY, true);
        TurnMemory.applyUndo();
        check("y encendido, vuelve", ForgeConstants.UNDO_MODE_FREE.equals(
                FModel.getPreferences().getPref(FPref.UI_UNDO_MODE)));
        NeoSettings.setBool(NeoSettings.UNDO_HISTORY, undo);

        // La partida arranca con "La IA prueba varias jugadas" apagado: asi se ve
        // si Forge vuelve a encenderlo despues de nuestro gancho.
        final boolean lookahead = NeoSettings.getBool(NeoSettings.AI_LOOKAHEAD, true);
        NeoSettings.setBool(NeoSettings.AI_LOOKAHEAD, false);
        check("Forge trae encendido lo de probar jugadas",
                FModel.getPreferences().getPrefBoolean(FPref.MATCH_AI_FLAT_MONTE_CARLO));
        final CountDownLatch ready = new CountDownLatch(1);
        final HostedMatch match = new HostedMatch();
        match.setStartGameHook(SafeAi.hook(match, () -> {
            try {
                lookahead(match.getGame());
                answers(match.getGame());
                chain(match.getGame());
                angels(match.getGame());
            } catch (final ReflectiveOperationException | RuntimeException e) {
                e.printStackTrace(System.out);
                check("sin reventar: " + e, false);
            } finally {
                ready.countDown();
            }
        }));
        final List<RegisteredPlayer> players = new ArrayList<>();
        final RegisteredPlayer human = new RegisteredPlayer(new Deck()).setPlayer(forge.neo.look.NeoPlayers.human());
        human.setStartingHand(0);
        players.add(human);
        final RegisteredPlayer ai = new RegisteredPlayer(new Deck()).setPlayer(forge.neo.look.NeoPlayers.ai(0, null));
        ai.setStartingHand(0);
        players.add(ai);
        final GameRules rules = new GameRules(GameType.Constructed);
        rules.setGamesPerMatch(1);
        try {
            final Thread t = new Thread(() -> match.startMatch(rules, null, players, human,
                    new NeoMatchUI(NeoMatchUI.Mode.AUTO_PLAY, false)), "turnmemorycheck");
            t.setDaemon(true);
            t.start();
            check("la partida arranca", ready.await(40, TimeUnit.SECONDS));
            stack(match.getGame());
            check("ya empezada, la IA sigue sin probar jugadas", !match.getGame().getAIFlatMonteCarlo());
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            NeoSettings.setBool(NeoSettings.AI_LOOKAHEAD, lookahead);
        }
        System.out.println(failed == 0 ? passed + " comprobaciones, todo bien." : failed + " MAL de " + (passed + failed));
        return failed == 0;
    }

    /** El ajuste "La IA prueba varias jugadas" (AiLookahead): solo apaga, no enciende. */
    private static void lookahead(final Game game) {
        final boolean before = NeoSettings.getBool(NeoSettings.AI_LOOKAHEAD, true);
        final boolean engine = game.AI_FLAT_MONTE_CARLO;
        check("la partida ha arrancado con el ajuste apagado", !before && !engine);
        try {
            game.AI_FLAT_MONTE_CARLO = true;
            NeoSettings.setBool(NeoSettings.AI_LOOKAHEAD, false);
            AiLookahead.install(game);
            check("apagado, el motor lo sabe en esa partida", !game.getAIFlatMonteCarlo());
            NeoSettings.setBool(NeoSettings.AI_LOOKAHEAD, true);
            AiLookahead.install(game);
            check("encendido no lo fuerza: manda la preferencia de Forge", !game.getAIFlatMonteCarlo());
        } finally {
            NeoSettings.setBool(NeoSettings.AI_LOOKAHEAD, before);
            game.AI_FLAT_MONTE_CARLO = engine;
        }
    }

    /** Lo que preguntan las cartas, antes y despues de juntar. */
    private static void answers(final Game game) throws ReflectiveOperationException {
        final Player me = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        final Card host = put("Bishop of Wings", me);
        final List<Card> mine = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            mine.add(put("Grizzly Bears", me));
        }
        final Card his = put("Grizzly Bears", ai);
        final Card rock = put("Sol Ring", me);
        final CounterType p1 = CounterEnumType.P1P1;
        for (int round = 0; round < 10; round++) {
            for (final Card c : mine) {
                game.addCounterAddedThisTurn(me, p1, c, 1 + round % 2);
            }
            game.addCounterAddedThisTurn(me, p1, his, 3);
            game.addCounterAddedThisTurn(ai, p1, mine.get(0), 1);
            game.addCounterAddedThisTurn(me, CounterEnumType.CHARGE, rock, 2);
        }
        // Cambia de dueno a mitad de turno: sus contadores de antes siguen siendo de cuando era mia.
        final Card stolen = mine.get(5);
        stolen.addTempController(ai, game.getNextTimestamp());
        for (int i = 0; i < 4; i++) {
            game.addCounterAddedThisTurn(me, p1, stolen, 1);
        }
        final String[][] asks = {{"You", "Creature.YouCtrl"}, {"You", "Creature"}, {"You", "Creature.OppCtrl"},
                {"Player", "Permanent.YouCtrl"}, {"Player", "Card.Self"}, {"Opponent", "Creature"}, {"You", "Artifact"}};
        final List<Integer> before = ask(game, host, me, asks, mine, stolen, p1);
        final int copies = copies(game);
        final int released = TurnMemory.compact(game, TurnMemory.countersField());
        check("suelta copias (" + copies + " -> " + copies(game) + ")", released > 150 && copies(game) == copies - released);
        final List<Integer> after = ask(game, host, me, asks, mine, stolen, p1);
        check("y el motor contesta lo mismo a todo " + after, before.equals(after) && before.get(0) > 0
                && before.get(2) > 0);
        check("la segunda vez no hay nada que juntar", TurnMemory.compact(game, TurnMemory.countersField()) == 0);
        game.clearCountersThisTurn();
        for (int i = 0; i < TurnMemory.LONG_LIST - 1; i++) {
            game.addCounterAddedThisTurn(me, p1, host, 1);
        }
        check("una lista corta no se toca", TurnMemory.compact(game, TurnMemory.countersField()) == 0
                && copies(game) == TurnMemory.LONG_LIST - 1);
        game.clearCountersThisTurn();
        clear(game);
    }

    private static List<Integer> ask(final Game game, final Card host, final Player me, final String[][] asks,
            final List<Card> cards, final Card stolen, final CounterType p1) {
        final List<Integer> out = new ArrayList<>();
        for (final String[] a : asks) {
            out.add(game.getCounterAddedThisTurn(p1, a[0], a[1], host, me, null));
            out.add(game.getCounterAddedThisTurn(null, a[0], a[1], host, me, null));
        }
        out.add(game.getCounterAddedThisTurn(p1, cards.get(0)));
        out.add(game.getCounterAddedThisTurn(null, cards.get(7)));
        out.add(game.getCounterAddedThisTurn(null, stolen));
        return out;
    }

    /** Las fotos encadenadas de un reemplazo. */
    private static void chain(final Game game) {
        final Player me = game.getPlayers().get(0);
        final Card season = put("Doubling Season", me);
        final Card bear = put("Grizzly Bears", me);
        game.getAction().checkStaticAbilities();
        for (int i = 0; i < 12; i++) {
            game.copyLastState();
            resolve(bear, "DB$ PutCounterAll | ValidCards$ Creature.YouCtrl | CounterType$ P1P1 | CounterNum$ 1");
        }
        check("sin cortar, la cadena crece (" + depth(season) + ")", depth(season) >= 8);
        check("Doubling Season ha doblado los 12 (" + bear.getCounters(CounterEnumType.P1P1) + ")",
                bear.getCounters(CounterEnumType.P1P1) == 24);
        LkiPruner.releaseReplacements(game);
        check("y al cortarla se queda en las cartas de ahora (" + depth(season) + ")", depth(season) <= 1);
        game.copyLastState();
        resolve(bear, "DB$ PutCounterAll | ValidCards$ Creature.YouCtrl | CounterType$ P1P1 | CounterNum$ 1");
        check("despues sigue doblando", bear.getCounters(CounterEnumType.P1P1) == 26);
        game.clearCountersThisTurn();
        clear(game);
    }

    private static void angels(final Game game) {
        final Player me = game.getPlayers().get(0);
        me.setLife(40, null);
        for (final String n : new String[] {"Bishop of Wings", "Archangel of Thune", "Doubling Season"}) {
            put(n, me);
        }
        for (final Player p : game.getPlayers()) {
            for (int i = 0; i < 60; i++) {
                p.getZone(ZoneType.Library).add(card("Plains", p));
            }
        }
        game.getAction().checkStaticAbilities();
        game.getTriggerHandler().resetActiveTriggers();
        resolve(me.getCardsIn(ZoneType.Battlefield).get(0),
                "DB$ Token | TokenScript$ w_4_4_angel_flying | TokenAmount$ " + ANGELS / 2);
    }

    /** La jugada entera, por la pila. */
    private static void stack(final Game game) throws InterruptedException {
        final Player me = game.getPlayers().get(0);
        final int angels = ANGELS / 2 * 2;
        final int life = 40 + 4 * angels;
        int mostCopies = 0;
        int deepest = 0;
        for (int i = 0; i < 400 && me.getLife() < life && !game.isGameOver(); i++) {
            Thread.sleep(100);
            try {
                mostCopies = Math.max(mostCopies, copies(game));
                for (final Card c : me.getCardsIn(ZoneType.Battlefield)) {
                    if (c.getName().equals("Doubling Season")) {
                        deepest = Math.max(deepest, depth(c));
                    }
                }
            } catch (final ReflectiveOperationException | RuntimeException e) {
                // Se mira desde fuera del hilo del motor: la siguiente vuelta.
            }
        }
        Thread.sleep(500);
        check("los " + angels + " angeles dan sus vidas (" + me.getLife() + " de " + life + ")", me.getLife() == life);
        final int power = me.getCardsIn(ZoneType.Battlefield).stream()
                .filter(c -> c.getName().equals("Bishop of Wings")).findFirst().map(Card::getNetPower).orElse(-1);
        check("y cada vez, dos contadores (fuerza " + power + ")", power == 1 + 2 * angels);
        check("copias de los contadores, como mucho " + mostCopies, mostCopies > 0 && mostCopies < 4 * (angels + 3));
        check("fotos encadenadas, como mucho " + deepest, deepest < 25);
    }

    /** Cuantas fotos cuelgan una de otra desde esta carta. */
    private static int depth(final Card c) {
        // Cortada, la copia apunta a la carta viva y esta a su copia: es un circulo, no una cadena.
        final Set<Card> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Card now = c;
        int n = 0;
        while (now != null && seen.add(now)) {
            Card next = null;
            for (final ReplacementEffect re : now.getReplacementEffects()) {
                final SpellAbility sa = re.getOverridingAbility();
                final CardCollectionView photo = sa == null ? null : sa.getLastStateBattlefield();
                if (photo != null && !photo.isEmpty()) {
                    final Card inside = photo.get(now);
                    if (inside != null && !seen.contains(inside)) {
                        next = inside;
                    }
                }
            }
            if (next != null) {
                n++;
            }
            now = next;
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    private static int copies(final Game game) throws ReflectiveOperationException {
        final Field f = TurnMemory.countersField();
        int n = 0;
        for (final List<Pair<Card, Integer>> l
                : ((Table<CounterType, Player, List<Pair<Card, Integer>>>) f.get(game)).values()) {
            n += l.size();
        }
        return n;
    }

    private static void resolve(final Card host, final String script) {
        final SpellAbility sa = AbilityFactory.getAbility(script, host);
        sa.setActivatingPlayer(host.getController());
        AbilityUtils.resolve(sa);
    }

    private static Card card(final String name, final Player p) {
        return Card.fromPaperCard(FModel.getMagicDb().getCommonCards().getCard(name), p);
    }

    private static Card put(final String name, final Player p) {
        final Card c = card(name, p);
        p.getZone(ZoneType.Battlefield).add(c);
        return c;
    }

    private static void clear(final Game game) {
        for (final Player p : game.getPlayers()) {
            for (final Card c : new ArrayList<>(p.getCardsIn(ZoneType.Battlefield))) {
                p.getZone(ZoneType.Battlefield).remove(c);
            }
        }
    }

    private static void check(final String what, final boolean ok) {
        System.out.println("  [" + (ok ? "OK " : "MAL") + "] " + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
