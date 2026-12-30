package forge.neo.ui;

import java.util.List;

import forge.card.CardEdition;
import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.league.LeagueSeason;
import forge.neo.league.LeagueSeason.Fixture;
import forge.neo.league.LeagueText;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * El final de la temporada: en que puesto, si subes o bajas, lo que te llevas y como
 * ha quedado tu liga. Si cambias de liga, tu emblema se va hacia abajo (subes) o
 * hacia arriba (bajas) y entra el nuevo: dos segundos, una vez, y se acabo.
 */
public class LeagueSeasonScreen extends LeaguePage {

    private Animation entrance;
    private final VBox newSet = panel();

    public LeagueSeasonScreen(final League l, final Runnable onNext, final Runnable onBack) {
        super(-1, NeoText.get("league.seasonEnd.title", l.lastEnd().season()), null);
        final League.SeasonEnd end = l.lastEnd();
        money(l);
        final boolean up = end.newDivision() > end.division();
        final boolean down = end.newDivision() < end.division();
        final boolean champion = end.division() == LeagueSeason.DIVISIONS - 1 && end.position() == 1;

        final Node old = emblem(end.division(), 190);
        final StackPane stage = new StackPane(old);
        final double high = UiScale.px(220);
        stage.setMinHeight(high);
        stage.setPrefHeight(high);

        final Label place = label(NeoText.get("league.seasonEnd.place", end.position(), division(end.division())), "cq-dim");
        final String key = champion ? "champion" : up ? "up" : down ? "down" : "stay";
        final Label what = label(NeoText.get("league.seasonEnd." + key, division(end.newDivision())), "lg-verdict", key);
        place.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        what.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        final Label got = label(payout(end.prize()), "lg-payout");
        final VBox prize = panel(heading("league.seasonEnd.prize"), got);
        prize.setAlignment(Pos.CENTER);
        prize.setMaxWidth(UiScale.px(560));

        final VBox table = panel(heading("league.seasonEnd.table"));
        final List<LeagueSeason.Row> rows = l.season().table(end.division());
        for (int i = 0; i < rows.size(); i++) {
            table.getChildren().add(row(l, rows.get(i), i + 1, end.division()));
        }
        table.setMaxWidth(UiScale.px(560));
        table.setSpacing(4);

        final VBox ties = panel(heading("league.playoffs"));
        for (int round = LeagueSeason.ROUNDS - 1; round >= LeagueSeason.DAYS; round--) {
            for (final Fixture f : l.season().day(end.division(), round)) {
                ties.getChildren().add(tie(l, f));
            }
        }
        ties.setMaxWidth(UiScale.px(560));
        ties.setSpacing(8);

        final VBox content = new VBox(14, stage, what, place, prize);
        if (!l.newSets().isEmpty()) {
            paintNewSet(l);
            newSet.setMaxWidth(UiScale.px(560));
            content.getChildren().add(newSet);
        }
        content.getChildren().addAll(ties, table);
        content.setAlignment(Pos.TOP_CENTER);
        content.setPadding(new Insets(16, 20, 20, 20));
        final ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);
        footer(onBack, main(NeoText.get("league.next"), onNext));

        if (up || down) {
            final Node fresh = emblem(end.newDivision(), 190);
            stage.getChildren().add(fresh);
            move(old, fresh, up, what);
        } else {
            final ScaleTransition in = new ScaleTransition(Duration.millis(500), old);
            in.setFromX(0.86);
            in.setFromY(0.86);
            in.setToX(1);
            in.setToY(1);
            entrance = in;
        }
        sceneProperty().addListener((o, was, is) -> {
            if (is != null) {
                entrance.play();
            } else {
                entrance.stop();
            }
        });
    }

    /** Sumar una expansion para la proxima temporada, si se quiere ({@link League#newSets}). */
    private void paintNewSet(final League l) {
        final CardEdition e = l.nextSet();
        final Label note = label(NeoText.get("league.newSet.note"), "lg-text");
        final HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        if (e != null) {
            final Label name = label(NeoText.get("league.newSet.chosen", e.getName()), "lg-name");
            name.setWrapText(true);
            name.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(name, javafx.scene.layout.Priority.ALWAYS);
            row.getChildren().addAll(name, ConquestPage.button("league.newSet.none", "btn-secondary", () -> {
                l.setNextSet(null);
                paintNewSet(l);
            }));
        }
        row.getChildren().add(ConquestPage.button(e == null ? "league.newSet.pick" : "league.newSet.change",
                "btn-secondary", () -> pickNewSet(l)));
        newSet.getChildren().setAll(heading("league.newSet"), note, row);
    }

    /**
     * Al empezar la temporada, si hay mas de una expansion: cuales se retiran, con unas ya marcadas
     * ({@link League#rotation}). Si no hay nada que retirar, se empieza sin preguntar.
     */
    public void askRotation(final League l, final java.util.function.Consumer<java.util.Set<String>> onNext) {
        final java.util.List<forge.neo.deck.SetRotation.Option> options = l.rotation();
        if (options.isEmpty()) {
            onNext.accept(java.util.Set.of());
            return;
        }
        dialogs().setOnBackgroundClick(dialogs()::hide);
        final java.util.Set<String> marked = l.suggestedRotation();
        dialogs().show(new SetRotationDialog(
                NeoText.get("rotation.league", forge.neo.deck.SetRotation.markedNote(marked)), options, marked,
                l::rotationProblem, l::rotationLoss, null, null, heightProperty(), out -> {
                    dialogs().hide();
                    onNext.accept(out);
                }, () -> {
                    dialogs().hide();
                    onNext.accept(java.util.Set.of());
                }));
    }

    /** Publico para la captura. */
    public void pickNewSet(final League l) {
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(new LeagueSetDialog(l.newSets(), l.nextSet(), heightProperty(), e -> {
            l.setNextSet(e);
            dialogs().hide();
            paintNewSet(l);
        }, dialogs()::hide));
    }

    private void move(final Node old, final Node fresh, final boolean up, final Node verdict) {
        final double far = UiScale.px(150) * (up ? 1 : -1);
        fresh.setOpacity(0);
        fresh.setTranslateY(-far);
        verdict.setOpacity(0);
        final TranslateTransition out = new TranslateTransition(Duration.millis(520), old);
        out.setToY(far);
        out.setInterpolator(Interpolator.EASE_IN);
        final FadeTransition gone = new FadeTransition(Duration.millis(520), old);
        gone.setToValue(0);
        final TranslateTransition in = new TranslateTransition(Duration.millis(620), fresh);
        in.setToY(0);
        in.setInterpolator(Interpolator.SPLINE(0.16, 0.84, 0.3, 1));
        final FadeTransition seen = new FadeTransition(Duration.millis(380), fresh);
        seen.setToValue(1);
        final FadeTransition said = new FadeTransition(Duration.millis(320), verdict);
        said.setToValue(1);
        entrance = new SequentialTransition(new PauseTransition(Duration.millis(700)), new ParallelTransition(out, gone),
                new ParallelTransition(in, seen), said);
    }

    /** Una eliminatoria: que se jugaban, quien ha pasado y como quedo. */
    private static Region tie(final League l, final Fixture f) {
        final Label score = label(f.homeGames() + " - " + f.awayGames(), "lg-small-score");
        score.setMinWidth(UiScale.px(46));
        score.setAlignment(Pos.CENTER);
        final HBox who = new HBox(8, side(l, f, f.home(), false), score, side(l, f, f.away(), true));
        who.setAlignment(Pos.CENTER);
        final VBox box = new VBox(5, label(LeagueText.stake(f), "lg-stake"), who);
        box.getStyleClass().add("lg-match");
        box.setPadding(new Insets(7, 12, 7, 12));
        return box;
    }

    private static HBox side(final League l, final Fixture f, final int id, final boolean right) {
        final Label name = label(l.nameOf(id), "lg-name");
        name.setWrapText(false);
        if (f.through() != id) {
            name.getStyleClass().add("beaten");
        }
        final HBox box = right ? new HBox(8, name, face(l, id, 26)) : new HBox(8, face(l, id, 26), name);
        box.setAlignment(right ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        box.setPrefWidth(10);
        HBox.setHgrow(box, javafx.scene.layout.Priority.ALWAYS);
        return box;
    }

    private static Region row(final League l, final LeagueSeason.Row r, final int position, final int division) {
        final Region zone = new Region();
        zone.setMinSize(4, UiScale.px(28));
        zone.getStyleClass().add(zone(l.season().zoneOf(division, position, r.id)));
        final Label n = label(String.valueOf(position), "lg-place");
        n.setMinWidth(UiScale.px(26));
        n.setAlignment(Pos.CENTER);
        final Label name = label(l.nameOf(r.id), "lg-name");
        name.setWrapText(false);
        HBox.setHgrow(name, javafx.scene.layout.Priority.ALWAYS);
        name.setMaxWidth(Double.MAX_VALUE);
        final Label points = label(String.valueOf(r.points()), "lg-points");
        points.setMinWidth(USE_PREF_SIZE);
        final HBox row = new HBox(10, zone, n, face(l, r.id, 28), name, points);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("lg-row");
        if (r.id == LeagueSeason.YOU) {
            row.getStyleClass().add("you");
        }
        row.setPadding(new Insets(3, 14, 3, 0));
        return row;
    }
}
