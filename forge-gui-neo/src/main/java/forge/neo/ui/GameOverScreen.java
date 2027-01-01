package forge.neo.ui;

import forge.neo.NeoText;
import java.util.function.Consumer;

import forge.gamemodes.match.NextGameDecision;
import forge.neo.match.NeoMatchUI;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Fin de la partida: has ganado o has perdido.
 *
 * <p>No es solo cosmetico. Forge <b>no cierra el match por su cuenta</b>: se
 * queda esperando a que el jugador diga que quiere hacer con
 * {@code IGameController.nextGameDecision}. Sin esta pantalla (o algo que
 * conteste por ella) {@code setOnMatchOver} no dispara nunca y la partida
 * anterior nunca se suelta.
 *
 * <p>Por eso los botones no son adornos: son las respuestas que el motor
 * admite aqui. Cuantos hay lo decide {@link NeoMatchUI.Ending}, o sea de donde
 * venia la partida: una suelta ofrece las dos, y un modo con bucle propio —la
 * aventura, una run de Ascenso— ofrece la unica que dice la verdad.
 */
public class GameOverScreen extends VBox {

    /** Los botones de abajo: ver {@link #addLookButtons}. */
    private final HBox buttons = new HBox(12);

    /**
     * @param won     si ha ganado el jugador local
     * @param winner  nombre del ganador, para cuando gana un tercero
     * @param turns   turnos que ha durado
     * @param ending  a donde se vuelve al acabar. Manda un modo con bucle
     *                propio (la aventura, una run de Ascenso): ahi "otra
     *                partida" y "volver al menu" son botones que mienten
     *                (principio 1 de las notas de diseño), asi que no salen.
     * @param onDecision que contestarle al motor
     */
    /** La linea de debajo del titulo: el marcador va justo detras ({@link #withScore}). */
    private Label subtitle;

    /**
     * El marcador del partido al mejor de 3 ("Marcador: Ana 1 · IA-1 0"), debajo
     * de la linea de la partida. Como el "Won: 1, Lost: 0" de Forge: entre
     * partida y partida hay que saber como va. Sin texto no anyade nada.
     */
    public GameOverScreen withScore(final String score) {
        if (score != null && !score.isBlank() && subtitle != null) {
            final Label l = new Label(score);
            l.getStyleClass().addAll("home-subtitle", "match-score");
            getChildren().add(getChildren().indexOf(subtitle) + 1, l);
        }
        return this;
    }

    /**
     * POR QUE se ha acabado ({@code forge.neo.match.EndReason}): "Parker ha
     * perdido: 21 de dano de comandante de Giada", una linea por jugador, debajo
     * del marcador. Discord, 20-10-2026: ganar sin saber por que, con el rival
     * a 22 vidas. Sin texto no anyade nada.
     */
    public GameOverScreen withReason(final String reason) {
        if (reason != null && !reason.isBlank() && subtitle != null) {
            final Label l = new Label(reason);
            l.getStyleClass().addAll("home-subtitle", "match-reason");
            l.setWrapText(true);
            l.setMaxWidth(640);
            l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
            int at = getChildren().indexOf(subtitle) + 1;
            while (at < getChildren().size() && getChildren().get(at).getStyleClass().contains("match-score")) {
                at++;
            }
            getChildren().add(at, l);
        }
        return this;
    }

    /**
     * Los logros que se acaban de ganar ("Has conseguido un trofeo..."), debajo
     * del motivo: los apunta el motor al acabar y antes solo los leian los
     * premios de Quest y Rogue (Discord, 21-12-2026). Sin avisos no anyade nada.
     */
    public GameOverScreen withNotices(final java.util.List<String> notices) {
        if (notices == null || notices.isEmpty() || subtitle == null) {
            return this;
        }
        final Label l = new Label(String.join("\n", notices));
        l.getStyleClass().addAll("home-subtitle", "match-reason", "match-notice");
        l.setWrapText(true);
        l.setMaxWidth(640);
        l.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        int at = getChildren().indexOf(subtitle) + 1;
        while (at < getChildren().size() && (getChildren().get(at).getStyleClass().contains("match-score")
                || getChildren().get(at).getStyleClass().contains("match-reason"))) {
            at++;
        }
        getChildren().add(at, l);
        return this;
    }

    public GameOverScreen(final boolean won, final String winner, final int turns,
                          final NeoMatchUI.Ending ending,
                          final Consumer<NextGameDecision> onDecision) {
        this(won, winner, turns, ending, true, 0, 0, onDecision);
    }

    /**
     * Igual, pero sabiendo si esto cierra el PARTIDO entero o si es solo una
     * partida de un Bo3 (draft/sellado con banquillo — la auditoría del motor, apartado C5).
     *
     * <p>A mitad de un Bo3 "otra partida" y "volver al menu" mienten: el
     * partido sigue vivo, y esos botones tirarian el resultado a medio hacer.
     * Lo unico que cabe ahi es seguir con el mismo partido o rendirlo.
     *
     * @param matchOver  si esta partida cierra el partido, o queda otra
     * @param gameNumber la partida que se acaba de jugar (1-based), o 0 si
     *                   {@code matchOver} y no aplica (formatos de una sola
     *                   partida, que son la inmensa mayoria)
     * @param totalGames cuantas partidas tiene el partido, o 0 si no aplica
     */
    public GameOverScreen(final boolean won, final String winner, final int turns,
                          final NeoMatchUI.Ending ending, final boolean matchOver,
                          final int gameNumber, final int totalGames,
                          final Consumer<NextGameDecision> onDecision) {
        this(won, winner, turns, ending, matchOver, gameNumber, totalGames, false, onDecision);
    }

    /**
     * @param hotSeat varias personas en el mismo aparato: no hay "has ganado" ni
     *                "has perdido" que valga para todas, asi que se dice quien
     */
    /** El titulo, para {@link #asDraw}. */
    private Label title;

    /**
     * <b>Empate</b> (29-10-2026, un hilo de r/forgeMTG: el motor declara tablas
     * con la pila pasada de 999 objetos, un disparo obligatorio que vuelve sin
     * fin, o todos perdiendo a la vez). Como Forge ({@code ViewWinLose.composeTitle}):
     * su "It's a draw!" ({@code lblItsADraw}) en vez del "Has perdido" de
     * siempre, y sin motivo, que Forge tampoco lo da.
     */
    public GameOverScreen asDraw() {
        final String text = forge.util.Localizer.getInstance().getMessage("lblItsADraw");
        title.setText(title.getText().equals(NeoText.get("replay.titled", NeoText.get("over.lost")))
                ? NeoText.get("replay.titled", text) : text);
        title.getStyleClass().removeAll("victory", "defeat");
        title.getStyleClass().add("draw");
        return this;
    }

    public GameOverScreen(final boolean won, final String winner, final int turns,
                          final NeoMatchUI.Ending ending, final boolean matchOver,
                          final int gameNumber, final int totalGames, final boolean hotSeat,
                          final Consumer<NextGameDecision> onDecision) {
        getStyleClass().addAll("dialog", "game-over");
        setSpacing(14);
        setPadding(new Insets(34, 44, 28, 44));
        setAlignment(Pos.CENTER);
        setMaxWidth(Region.USE_PREF_SIZE);
        setMaxHeight(Region.USE_PREF_SIZE);

        final Label title = this.title = new Label(hotSeat && won && winner != null && !winner.isBlank()
                ? NeoText.get("over.hotseat", winner)
                : won ? NeoText.get("over.won") : NeoText.get("over.lost"));
        title.getStyleClass().addAll("game-over-title", won ? "victory" : "defeat");
        // Como las dos GUIs de Forge ("Replay: ..."): que no parezca que acabas
        // de ganar o perder una partida ahora.
        if (ending == NeoMatchUI.Ending.REPLAY) {
            title.setText(NeoText.get("replay.titled", title.getText()));
        }

        final StringBuilder detail = new StringBuilder();
        if (!matchOver && totalGames > 0) {
            detail.append(NeoText.get("over.gameProgress", gameNumber, totalGames));
        }
        if (winner != null && !winner.isBlank() && !won) {
            if (detail.length() > 0) {
                detail.append("  ·  ");
            }
            detail.append(NeoText.get("over.winner", winner));
        }
        if (turns > 0) {
            if (detail.length() > 0) {
                detail.append("  ·  ");
            }
            detail.append(NeoText.get("over.turns", turns));
        }
        final Label sub = new Label(detail.toString());
        sub.getStyleClass().add("home-subtitle");
        subtitle = sub;

        buttons.setAlignment(Pos.CENTER);

        if (!matchOver) {
            // Queda otra partida del mismo partido: nada de "otra partida"
            // (montaria un partido nuevo) ni "volver al menu" (abandonaria a
            // mitad, sin decirlo). Solo seguir o rendirse.
            final Button concede = new Button(NeoText.get("over.concede"));
            concede.getStyleClass().add("btn-secondary");
            concede.setOnAction(e -> onDecision.accept(NextGameDecision.QUIT));

            final Button next = new Button(NeoText.get("over.continueMatch"));
            next.getStyleClass().addAll("btn-primary", "btn-play");
            next.setOnAction(e -> onDecision.accept(NextGameDecision.CONTINUE));

            buttons.getChildren().addAll(concede, next);
        } else {
            // Un modo con bucle propio no vuelve a ningun menu ni monta otra
            // partida: sigue POR DONDE IBA, y ese es el unico boton que puede
            // haber. En la aventura, al cuartel general; en Ascenso, al premio
            // del nodo y al mapa — salvo que ahi se acabe de perder la run, y
            // entonces lo honesto es lo que de verdad pasa: al menu.
            final boolean single = ending != NeoMatchUI.Ending.NORMAL;
            final Button quit = new Button(ending == NeoMatchUI.Ending.LUTE
                    ? NeoText.get("lute.returnToLUTE") : NeoText.get(labelFor(ending, won)));
            quit.getStyleClass().add(single ? "btn-primary" : "btn-secondary");
            quit.setOnAction(e -> onDecision.accept(NextGameDecision.QUIT));
            buttons.getChildren().add(quit);

            if (!single) {
                final Button again = new Button(NeoText.get("over.again"));
                again.getStyleClass().addAll("btn-primary", "btn-play");
                again.setOnAction(e -> onDecision.accept(NextGameDecision.NEW));
                buttons.getChildren().add(again);
            }
        }

        getChildren().addAll(title, sub, buttons);
    }

    /**
     * "Registro" y "Ver la mesa", a la izquierda del de seguir (principio 12:
     * lo secundario a la izquierda).
     *
     * <p>Discord (Tommy, 10-10-2026): <i>"i don't remember or even don't know
     * what triggered the poison effect once he passed the turn - could exist a
     * button to check the log of the match or see the battlefield instead of
     * just continue"</i>. Las dos cosas se podian (la pastilla de arriba deja
     * mirar la mesa, y en ella esta el registro), pero no se veian. Ninguno
     * contesta al motor: el registro va en la capa de consultar, encima, y al
     * cerrarlo vuelve esto (principio 10).
     *
     * @param onLog  abre el registro, o null
     * @param onPeek aparta este cuadro para ver la mesa, o null
     */
    public void addLookButtons(final Runnable onLog, final Runnable onPeek) {
        int at = 0;
        if (onLog != null) {
            final Button log = new Button(NeoText.get("table.log"));
            log.getStyleClass().add("btn-secondary");
            log.setOnAction(e -> onLog.run());
            buttons.getChildren().add(at++, log);
        }
        if (onPeek != null) {
            final Button peek = new Button(NeoText.get("overlay.peek"));
            peek.getStyleClass().add("btn-secondary");
            peek.setOnAction(e -> onPeek.run());
            buttons.getChildren().add(at, peek);
        }
    }

    /**
     * "Estadisticas", justo detras de "Registro" (Discord, 17-10-2026: <i>"a
     * post game review"</i>). Tampoco contesta al motor: va en la capa de
     * consultar, como el registro. Se llama despues de {@link #addLookButtons}.
     *
     * @param onStats abre las estadisticas, o null para no ponerlo
     */
    public void addStatsButton(final Runnable onStats) {
        if (onStats == null) {
            return;
        }
        final Button stats = new Button(NeoText.get("stats.button"));
        stats.getStyleClass().add("btn-secondary");
        stats.setOnAction(e -> onStats.run());
        // Detras de "Registro" si lo hay; si no, el primero.
        int at = 0;
        for (int i = 0; i < buttons.getChildren().size(); i++) {
            if (buttons.getChildren().get(i) instanceof Button b
                    && NeoText.get("table.log").equals(b.getText())) {
                at = i + 1;
            }
        }
        buttons.getChildren().add(at, stats);
    }

    /**
     * Que pone el boton de salir.
     *
     * <p>Una run de Ascenso perdida no "continua": el modo la borra y te deja
     * en el menu, asi que ahi el boton dice eso mismo. Es el principio 1 otra
     * vez, y en el sitio donde mas duele — la pantalla que cierra la run.
     */
    private static String labelFor(final NeoMatchUI.Ending ending, final boolean won) {
        switch (ending) {
            case QUEST:
                return "over.quest";
            case ASCENT:
                return won ? "over.ascent" : "over.menu";
            case NET:
                return "over.lobby";
            case REPLAY:
                return "over.replay";
            case ROGUE:
                return "over.rogue";
            case LEAGUE:
                return "over.league";
            default:
                return "over.menu";
        }
    }
}
