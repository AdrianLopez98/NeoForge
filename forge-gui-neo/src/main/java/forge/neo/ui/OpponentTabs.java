package forge.neo.ui;

import forge.neo.NeoText;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

/**
 * Pestanyas para elegir que rival se ve en la mesa de arriba.
 *
 * <p>Commander se juega hasta a cuatro. Partir la pantalla en cuatro mesas
 * dejaria las cartas ilegibles, asi que se muestra una sola mesa rival cada vez
 * y se cambia con estas pestanyas. Cada pestanya lleva la informacion que
 * necesitas para decidir a quien mirar sin cambiar: su vida, y si es su turno.
 *
 * <p>Con un solo rival la barra se oculta: no hay nada que elegir.
 */
public class OpponentTabs extends HBox {

    private static final javafx.css.PseudoClass SELECTED =
            javafx.css.PseudoClass.getPseudoClass("selected");
    private static final javafx.css.PseudoClass ACTIVE =
            javafx.css.PseudoClass.getPseudoClass("active");
    private static final javafx.css.PseudoClass ALLY =
            javafx.css.PseudoClass.getPseudoClass("ally");

    private final List<PlayerView> players = new ArrayList<>();
    private Consumer<PlayerView> onSelect;

    private static final javafx.css.PseudoClass REVEALED =
            javafx.css.PseudoClass.getPseudoClass("revealed");
    private static final javafx.css.PseudoClass PLAYABLE =
            javafx.css.PseudoClass.getPseudoClass("playable");
    private static final javafx.css.PseudoClass PICKABLE =
            javafx.css.PseudoClass.getPseudoClass("pickable");
    /** El aviso de la mano a la vista, para juntarlo con el de elegir. */
    private static final String HAND_TIP = "neo.handTip";

    /**
     * Que rival tiene AHORA algo que el motor deja elegir (Discord, 08-10-2026,
     * Atraxa: <i>"I can't select the opponents permanents"</i>). A cuatro solo
     * se ve la mesa de uno, y proliferar ofrece los permanentes con contadores
     * de TODOS: el de la pestanya abierta salia marcado y los de los otros dos
     * no existian para el jugador. Lo pone {@code TableScreen}; la marca es el
     * mismo azul de "elige esto" de las cartas.
     */
    private java.util.function.Predicate<PlayerView> pickable;

    /**
     * Cuantas cartas de la mano de cada rival se ven y cuantas se lanzan
     * (Discord, 07-10-2026): con cuatro jugadores solo se ve la barra de UN
     * rival, asi que la pestanya de los otros tiene que decirlo. La pone
     * {@code TableBinder}; sin ella no se marca nada.
     */
    private java.util.function.Function<PlayerView, int[]> handReveal;

    public void setHandReveal(final java.util.function.Function<PlayerView, int[]> f) {
        this.handReveal = f;
    }

    /**
     * El color de equipo de cada rival ({@code NeoTeams.teamSlot}), para el
     * punto de su pestanya: el mismo que la franja de su barra. -1 o sin
     * ponerlo, no hay punto. La pone {@code TableBinder}.
     */
    private java.util.function.ToIntFunction<PlayerView> teamOf;

    public void setTeamOf(final java.util.function.ToIntFunction<PlayerView> f) {
        this.teamOf = f;
    }

    public OpponentTabs() {
        getStyleClass().add("opponent-tabs");
        setSpacing(4);
        setAlignment(Pos.CENTER_LEFT);
        setPadding(new Insets(4, 12, 0, 12));
        setVisible(false);
        setManaged(false);
    }

    public void setPickable(final java.util.function.Predicate<PlayerView> test) {
        this.pickable = test;
        refreshPickable();
    }

    /**
     * Vuelve a marcar sin rehacer las pestanyas: la eleccion empieza y acaba
     * sin que cambie nada de lo que dicen (vida, cartas), asi que no pasa por
     * {@link #setOpponents}. Lo llama {@code TableScreen.setSelectable}.
     */
    public void refreshPickable() {
        final List<javafx.scene.Node> tabs = getChildren();
        for (int i = 0; i < tabs.size() && i < players.size(); i++) {
            if (tabs.get(i) instanceof Label tab) {
                markPickable(tab, players.get(i));
            }
        }
    }

    private void markPickable(final Label tab, final PlayerView p) {
        boolean on;
        try {
            on = pickable != null && pickable.test(p);
        } catch (final RuntimeException e) {
            on = false;
        }
        tab.pseudoClassStateChanged(PICKABLE, on);
        // El grafico lo comparten el punto de equipo (fijo, ver setOpponents)
        // y el de "se puede elegir" (va y viene): se recompone con los dos.
        final javafx.scene.Node team = (javafx.scene.Node) tab.getProperties().get(TEAM_DOT);
        final boolean hadPick = tab.getProperties().get(PICK_DOT) != null;
        if (on != hadPick || tab.getGraphic() == null && team != null) {
            javafx.scene.shape.Circle pick = null;
            if (on) {
                pick = new javafx.scene.shape.Circle(4);
                pick.getStyleClass().add("opponent-tab-pick");
                tab.getProperties().put(PICK_DOT, pick);
            } else {
                tab.getProperties().remove(PICK_DOT);
            }
            if (team != null && pick != null) {
                final HBox both = new HBox(4, team, pick);
                both.setAlignment(Pos.CENTER);
                tab.setGraphic(both);
            } else {
                tab.setGraphic(team != null ? team : pick);
            }
        }
        final Object hand = tab.getProperties().get(HAND_TIP);
        final String tip = on
                ? NeoText.get("tabs.pickable") + (hand == null ? "" : "\n" + hand)
                : hand == null ? null : hand.toString();
        if (tip == null) {
            tab.setTooltip(null);
        } else if (tab.getTooltip() == null || !tip.equals(tab.getTooltip().getText())) {
            tab.setTooltip(new javafx.scene.control.Tooltip(tip));
        }
    }

    public void setOnSelect(final Consumer<PlayerView> handler) {
        this.onSelect = handler;
    }

    /**
     * @param opponents todos los rivales
     * @param selected  el que se esta viendo
     * @param activeTurn quien tiene el turno, para marcarlo
     * @param me         el jugador de abajo: la pestanya de quien va en su
     *                   equipo dice "aliado" (ver NeoTeams)
     */
    public void setOpponents(final List<PlayerView> opponents, final PlayerView selected,
                             final PlayerView activeTurn, final PlayerView me) {
        players.clear();
        players.addAll(opponents);
        getChildren().clear();

        // Con un rival no hay nada que elegir.
        final boolean show = opponents.size() > 1;
        setVisible(show);
        setManaged(show);
        if (!show) {
            return;
        }

        for (final PlayerView p : opponents) {
            final boolean ally = forge.neo.match.NeoTeams.isAlly(me, p);
            final Label tab = new Label(NeoText.get(ally ? "tabs.ally" : "tabs.opponent",
                    forge.neo.match.PlayerName.of(p), p.getLife(),
                    p.getZoneSize(ZoneType.Battlefield)));
            tab.getStyleClass().add("opponent-tab");
            tab.pseudoClassStateChanged(ALLY, ally);
            final int team = teamOf == null ? -1 : teamOf.applyAsInt(p);
            if (team >= 0) {
                final javafx.scene.shape.Circle dot = new javafx.scene.shape.Circle(UiScale.px(4.5));
                dot.getStyleClass().add("team-dot");
                dot.pseudoClassStateChanged(PlayerBar.TEAM_COLORS[team % PlayerBar.TEAM_COLORS.length], true);
                tab.getProperties().put(TEAM_DOT, dot);
                tab.setGraphicTextGap(7);
            }
            tab.pseudoClassStateChanged(SELECTED, p.equals(selected));
            // Two-Headed Giant: el turno es del equipo, se encienden las dos.
            tab.pseudoClassStateChanged(ACTIVE, activeTurn != null && p.sharesTeamWith(activeTurn));
            final int[] seen = handReveal == null ? null : handReveal.apply(p);
            if (seen != null && (seen[0] > 0 || seen[1] > 0)) {
                tab.pseudoClassStateChanged(REVEALED, seen[1] == 0);
                tab.pseudoClassStateChanged(PLAYABLE, seen[1] > 0);
                tab.setText(tab.getText() + "  ◉");
                tab.getProperties().put(HAND_TIP, seen[1] > 0
                        ? NeoText.get("bar.hand.castable", seen[1])
                        : NeoText.get("bar.hand.revealed", seen[0]));
            }
            markPickable(tab, p);
            tab.getProperties().put(PLAYER_KEY, p);
            tab.setOnMouseClicked(e -> {
                if (onSelect != null) {
                    onSelect.accept(p);
                }
            });
            getChildren().add(tab);
        }
    }

    private static final String PLAYER_KEY = "neo.tab.player";
    private static final String TEAM_DOT = "neo.tab.teamDot";
    private static final String PICK_DOT = "neo.tab.pickDot";

    /**
     * La pestanya de ese jugador, o null. Para los efectos (golpes, destellos)
     * sobre un rival cuya mesa no se esta viendo: apuntan a su pestanya.
     */
    public javafx.scene.Node tabOf(final PlayerView p) {
        if (p == null || !isVisible()) {
            return null;
        }
        for (final javafx.scene.Node n : getChildren()) {
            if (p.equals(n.getProperties().get(PLAYER_KEY))) {
                return n;
            }
        }
        return null;
    }

    /** El texto de cada pestanya, en orden. Solo para pruebas. */
    public List<String> tabTexts() {
        final List<String> out = new ArrayList<>();
        for (final javafx.scene.Node n : getChildren()) {
            if (n instanceof Label l) {
                out.add(l.getText());
            }
        }
        return out;
    }

    /** Alto que ocupa, 0 si esta oculta. */
    public double barHeight() {
        return isVisible() ? prefHeight(-1) : 0;
    }
}
