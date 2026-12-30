package forge.neo.match;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.StackItemView;
import forge.game.zone.ZoneType;
import forge.model.FModel;

/**
 * <b>De cuanto es cada disparo de la pila</b> — {@code run.cmd stackamountcheck}.
 * Ver {@link StackAmounts}. Partidas de verdad, sin ventana.
 */
public final class StackAmountCheck {

    private StackAmountCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;

        // Discord: 14, 3 y 3 de vida con Hurska en mesa.
        final Table hurska = new Table("Hurska Sweet-Tooth");
        hurska.gain(3, 3, 14);
        check(hurska.amounts().equals(List.of(14, 3, 3)), "Hurska: cada disparo dice lo suyo " + hurska.amounts());
        check(hurska.rows() == 2, "y el de 14 no se junta con los dos de 3 (" + hurska.rows() + " filas)");
        check(StackGroups.runs(hurska.view.getStack()).size() == 1, "sin la cantidad se juntaban los tres: era el fallo");
        final StackItemView top = hurska.view.getStack().iterator().next();
        check("X = 14".equals(StackAmounts.label(top.getText(), 14)), "su texto habla de X: \"X = 14\"");
        check(!StackAmounts.label("You gain that much life.", 3).contains("X ="), "\"that much\" no dice X");

        // Un contador, ganes lo que ganes: seis iguales siguen siendo una fila.
        final Table pridemate = new Table("Ajani's Pridemate");
        pridemate.gain(3, 3, 14);
        check(pridemate.size() == 3 && pridemate.amounts().equals(java.util.Arrays.asList(null, null, null))
                && pridemate.rows() == 1, "Ajani's Pridemate no usa la cantidad: siguen en una fila");

        // Y el segundo paso ("cuando lo hagas"), que la hereda del primero.
        hurska.payTop();
        final List<Integer> after = hurska.amounts();
        check(after.equals(List.of(14, 14, 3, 3)),
                "pagado el coste, el \"cuando lo hagas\" tambien dice 14 " + after);

        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de la cantidad de los disparos han fallado");
        }
    }

    private static final class Table {
        final Game game;
        final Player me;
        final GameView view;

        Table(final String card) {
            final List<RegisteredPlayer> players = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                players.add(new RegisteredPlayer(new Deck()).setPlayer(new forge.ai.LobbyPlayerAi("p" + i, null)));
            }
            game = new Match(new GameRules(GameType.Constructed), players, "prueba").createGame();
            me = game.getPlayers().get(0);
            for (int i = 0; i < 6; i++) {
                add("Forest", ZoneType.Battlefield);
                add("Forest", ZoneType.Library);
            }
            add(card, ZoneType.Battlefield);
            game.setAge(forge.game.GameStage.Play);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, me);
            game.getTriggerHandler().resetActiveTriggers();
            game.getAction().checkStateEffects(true);
            view = game.getView();
        }

        private void add(final String name, final ZoneType zone) {
            final Card c = Card.fromPaperCard(FModel.getMagicDb().getCommonCards().getCard(name), me);
            me.getZone(zone).add(c);
            c.setSickness(false);
        }

        void gain(final int... lives) {
            for (final int n : lives) {
                me.gainLife(n, null, null);
                game.getTriggerHandler().runWaitingTriggers();
                game.getStack().addAllTriggeredAbilitiesToStack();
            }
        }

        /** Lo que hace el de arriba al pagar su coste: crear el "cuando lo hagas". */
        void payTop() {
            final forge.game.spellability.SpellAbility sa = game.getStack().peekAbility();
            forge.game.ability.AbilityUtils.resolve(((forge.game.trigger.WrappedAbility) sa).getWrappedAbility());
            game.getAction().checkStateEffects(true);
            game.getTriggerHandler().runWaitingTriggers();
            game.getStack().addAllTriggeredAbilitiesToStack();
        }

        int size() {
            return game.getStack().size();
        }

        List<Integer> amounts() {
            final Map<Integer, Integer> all = StackAmounts.of(game);
            final List<Integer> out = new ArrayList<>();
            for (final StackItemView item : view.getStack()) {
                final Integer one = StackAmounts.of(game, item);
                if (!java.util.Objects.equals(one, all.get(item.getId()))) {
                    throw new IllegalStateException("de una en una y todas juntas no dicen lo mismo");
                }
                out.add(one);
            }
            return out;
        }

        int rows() {
            return StackGroups.runs(view.getStack(), StackAmounts.of(game)).size();
        }
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  OK   " : "  [MAL] ") + what);
    }
}
