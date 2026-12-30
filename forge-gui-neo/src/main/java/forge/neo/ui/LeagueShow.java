package forge.neo.ui;

import java.util.List;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.neo.NeoText;
import forge.neo.league.League;
import forge.neo.league.LeagueMatch;
import forge.neo.league.LeagueMission;
import forge.neo.league.LeagueRival;
import javafx.scene.Scene;

/** Lo que se ensenya por encima de la pantalla de la Liga que haya puesta. */
public final class LeagueShow {

    private LeagueShow() {
    }

    /** Lo que se puede hacer con tus mazos. */
    public interface DeckActions extends LeagueDialogs.Decks {
    }

    private static Overlay on(final Scene scene) {
        return scene.getRoot() instanceof LeaguePage ? ((LeaguePage) scene.getRoot()).dialogs() : null;
    }

    private static Runnable close(final Overlay o) {
        o.setOnBackgroundClick(o::hide);
        return o::hide;
    }

    public static void tell(final Scene scene, final String title, final String text) {
        if (scene.getRoot() instanceof LeaguePage) {
            ((LeaguePage) scene.getRoot()).tell(title, text);
        }
    }

    public static void rival(final Scene scene, final League l, final LeagueRival r, final Runnable deck) {
        final Overlay o = on(scene);
        if (o != null) {
            o.show(LeagueDialogs.rival(l, r, deck, close(o)));
        }
    }

    public static void deck(final Scene scene, final String title, final Deck d, final double cardWidth) {
        final Overlay o = on(scene);
        if (o != null && d != null) {
            o.show(LeagueDialogs.deck(title, d, cardWidth, scene.getHeight() * 0.66, close(o)));
        }
    }

    public static void decks(final Scene scene, final League l, final DeckActions actions) {
        final Overlay o = on(scene);
        if (o != null) {
            o.show(LeagueDialogs.decks(l, actions, close(o)));
        }
    }

    public static void missions(final Scene scene, final List<LeagueMission> done) {
        final Overlay o = on(scene);
        if (o != null) {
            o.show(LeagueDialogs.missionsDone(done, close(o)));
        }
    }

    public static void result(final Scene scene, final LeagueMatch m, final String rival, final League.Payout p) {
        final Overlay o = on(scene);
        if (o != null) {
            final String key = m.won ? "league.result.won" : m.drawn ? "league.result.drawn" : "league.result.lost";
            o.show(LeagueDialogs.result(NeoText.get(key), NeoText.get("league.result.score", rival, m.yourGames, m.theirGames),
                    p, close(o)));
        }
    }

    public static void opened(final Scene scene, final League.Opened got, final CardEdition e, final Runnable then) {
        if (scene.getRoot() instanceof LeaguePacksScreen) {
            ((LeaguePacksScreen) scene.getRoot()).showOpened(got, e, then);
        }
    }

    /** Solo capturas. */
    public static void pick(final LeagueCraftScreen screen, final String card) {
        if ("break".equals(card)) {
            screen.breakForTest();
            return;
        }
        screen.pickForTest(card);
    }
}
