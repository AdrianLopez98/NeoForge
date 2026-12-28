package forge.neo.ui;

import java.util.List;

import forge.deck.Deck;
import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.league.LeagueMission;
import forge.neo.league.LeagueRival;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Los cuadros de la Liga: la ficha de un rival, tus mazos, un mazo suelto y como ha ido un partido. */
final class LeagueDialogs {

    private LeagueDialogs() {
    }

    private static VBox box(final String title, final double width) {
        final Label t = new Label(title);
        t.getStyleClass().add("dialog-title");
        t.setWrapText(true);
        final VBox box = new VBox(12, t);
        box.getStyleClass().add("dialog");
        box.setPadding(new Insets(20, 24, 18, 24));
        box.setMaxWidth(UiScale.px(width));
        box.setMaxHeight(Region.USE_PREF_SIZE);
        return box;
    }

    private static HBox buttons(final Button... all) {
        final HBox row = new HBox(10, all);
        row.setAlignment(Pos.CENTER_RIGHT);
        row.setPadding(new Insets(6, 0, 0, 0));
        return row;
    }

    private static Button button(final String key, final String style, final Runnable action) {
        return ConquestPage.button(key, style, action);
    }

    /** Quien es: su estilo, su comandante, como os ha ido y por donde ha pasado. */
    static Region rival(final League l, final LeagueRival r, final Runnable deck, final Runnable close) {
        final VBox box = box(r.name(), 560);
        final int d = l.season().divisionOf(r.id);
        final VBox lines = new VBox(5,
                ConquestPage.label(NeoText.get("league.header", LeaguePage.division(d)) + "   ·   "
                        + NeoText.get("league.position.other", l.season().positionOf(r.id, forge.neo.league.LeagueSeason.DAYS)), "lg-text"),
                ConquestPage.label(LeaguePage.style(r) + ". " + NeoText.get("league.style." + r.style().name() + ".desc"), "cq-dim"));
        if (!r.commander().isEmpty()) {
            lines.getChildren().add(ConquestPage.label(NeoText.get("league.rival.commander",
                    forge.util.CardTranslation.getTranslatedName(r.commander())), "lg-text"));
        }
        lines.getChildren().add(ConquestPage.label(r.beatYou() + r.lostToYou() == 0 ? NeoText.get("league.past.none")
                : NeoText.get("league.past", r.lostToYou(), r.beatYou()), "lg-text"));
        if (r.titles() > 0) {
            lines.getChildren().add(ConquestPage.label(NeoText.get("league.rival.titles", r.titles()), "lg-prize"));
        }
        HBox.setHgrow(lines, Priority.ALWAYS);
        final HBox top = new HBox(18, LeaguePage.face(l, r.id, 110), lines, LeaguePage.emblem(d, 64));
        top.setAlignment(Pos.CENTER_LEFT);
        box.getChildren().add(top);
        if (!r.career().isEmpty()) {
            box.getChildren().addAll(LeaguePage.heading("league.rival.career"), LeagueHomeScreen.career(r.career()));
        }
        box.getChildren().add(buttons(button("league.rival.deck", "btn-secondary", deck),
                button("common.close", "btn-primary", close)));
        return box;
    }

    /** Un mazo, solo para mirarlo. */
    static Region deck(final String title, final Deck deck, final double cardWidth, final double height, final Runnable close) {
        final VBox box = box(title, 1240);
        final java.util.List<forge.item.PaperCard> cards = new java.util.ArrayList<>(deck.getCommanders());
        cards.addAll(deck.getMain().toFlatList());
        final AscentDeckView view = new AscentDeckView(cards, cardWidth * 0.8, null);
        view.setPrefHeight(height);
        VBox.setVgrow(view, Priority.ALWAYS);
        box.setMaxHeight(Double.MAX_VALUE);
        box.getChildren().addAll(view, buttons(button("common.close", "btn-primary", close)));
        CardZoom.install(box);
        return box;
    }

    interface Decks {
        void use(Deck d);

        void edit(Deck d);

        void create();

        void auto();

        void delete(Deck d);
    }

    /** Tus mazos de esta liga: con cual juegas, y hacer otro. */
    static Region decks(final League l, final Decks actions, final Runnable close) {
        final VBox box = box(NeoText.get("league.decks"), 680);
        final Deck now = l.deck();
        final VBox rows = new VBox(8);
        int count = 0;
        for (final Deck d : l.decks()) {
            count++;
            final boolean active = now != null && now.getName().equals(d.getName());
            final Label name = ConquestPage.label(d.getName(), "lg-name");
            final Label sub = ConquestPage.label(NeoText.get("league.decks.count", d.getMain().countAll()
                    + d.getCommanders().size()) + (active ? "   ·   " + NeoText.get("league.decks.active") : ""),
                    active ? "cq-new" : "cq-dim");
            final VBox text = new VBox(1, name, sub);
            HBox.setHgrow(text, Priority.ALWAYS);
            final HBox row = new HBox(8, text);
            if (!active) {
                row.getChildren().addAll(button("questPick.delete.yes", "cq-choice", () -> actions.delete(d)),
                        button("league.decks.use", "cq-choice", () -> actions.use(d)));
            }
            row.getChildren().add(button("draft.editDeck", "cq-choice", () -> actions.edit(d)));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("lg-match");
            row.setPadding(new Insets(9, 12, 9, 14));
            rows.getChildren().add(row);
        }
        if (count == 0) {
            rows.getChildren().add(ConquestPage.label(NeoText.get("league.decks.none"), "cq-dim"));
        }
        final ScrollPane scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setPrefHeight(UiScale.px(Math.min(420, 70 + count * 66)));
        box.setPrefWidth(UiScale.px(680));
        final Button auto = button("league.decks.auto", count == 0 ? "btn-primary" : "btn-secondary", actions::auto);
        auto.setId("league-auto");
        box.getChildren().addAll(scroll, buttons(auto, button("league.decks.new", "btn-secondary", actions::create),
                button("common.close", "btn-secondary", close)));
        return box;
    }

    /** Como ha ido el partido y lo que te llevas. */
    static Region result(final String title, final String score, final League.Payout p, final Runnable close) {
        final VBox box = box(title, 560);
        box.setPrefWidth(UiScale.px(500));
        box.getChildren().add(ConquestPage.label(score, "cq-dim"));
        if (p != null) {
            box.getChildren().add(ConquestPage.label(LeaguePage.payout(p), "lg-payout"));
            missions(box, p.missions());
        }
        box.getChildren().add(buttons(button("over.rogue", "btn-primary", close)));
        return box;
    }

    static Region missionsDone(final List<LeagueMission> done, final Runnable close) {
        final VBox box = box(NeoText.get("league.missions.done.title"), 560);
        box.setPrefWidth(UiScale.px(500));
        missions(box, done);
        box.getChildren().add(buttons(button("over.rogue", "btn-primary", close)));
        return box;
    }

    static void missions(final VBox box, final List<LeagueMission> done) {
        for (final LeagueMission m : done) {
            final Label what = ConquestPage.label(LeaguePage.mission(m), "lg-text");
            HBox.setHgrow(what, Priority.ALWAYS);
            what.setMaxWidth(Double.MAX_VALUE);
            final Label prize = ConquestPage.label(LeaguePage.prize(m), "lg-prize");
            prize.setMinWidth(Region.USE_PREF_SIZE);
            final HBox row = new HBox(12, ConquestPage.label("✓", "cq-new"), what, prize);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("lg-match");
            row.setPadding(new Insets(9, 12, 9, 12));
            box.getChildren().add(row);
        }
    }
}
