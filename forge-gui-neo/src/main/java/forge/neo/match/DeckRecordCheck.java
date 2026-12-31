package forge.neo.match;

import java.util.List;
import java.util.Locale;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.neo.NeoSettings;
import forge.neo.deck.DeckCollections;
import forge.neo.deck.DeckRecord;

/**
 * <b>El record de cada mazo</b> ({@link DeckRecord}): que se guarda por
 * formato, que sigue al mazo al renombrarlo y se va al borrarlo, y que una
 * partida de verdad, una rendida y un partido al mejor de 3 dan lo que toca.
 */
public final class DeckRecordCheck {

    private DeckRecordCheck() {
    }

    private static final String NAME = "neo-recordcheck";
    private static final NeoFormat F = NeoFormat.ESTANDAR;
    private static int ok;
    private static int bad;

    public static void run() {
        ok = 0;
        bad = 0;
        DeckRecord.clear(F, NAME);
        DeckRecord.clear(F, NAME + " 2");
        saved();
        games();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", ok, bad);
        if (bad > 0) {
            throw new IllegalStateException(bad + " comprobacion(es) del record de los mazos han fallado");
        }
    }

    private static void saved() {
        check(is(NAME, 0, 0), "sin partidas, a cero");
        DeckRecord.add(F, NAME, true);
        DeckRecord.add(F, NAME, true);
        DeckRecord.add(F, NAME, false);
        DeckRecord.add(F, NAME, null);
        check(is(NAME, 2, 1), "dos ganadas, una perdida y un empate que no cuenta");
        check(DeckRecord.of(NeoFormat.COMMANDER, NAME).isEmpty(), "en otro formato no se mezcla");

        final boolean before = NeoSettings.getBool(NeoSettings.SHOW_DECK_RECORDS, true);
        final boolean seen = DeckRecord.shown(F, NAME) != null;
        NeoSettings.setBool(NeoSettings.SHOW_DECK_RECORDS, false);
        final boolean hidden = DeckRecord.shown(F, NAME) == null;
        DeckRecord.add(F, NAME, true);
        final boolean counts = is(NAME, 3, 1);
        NeoSettings.setBool(NeoSettings.SHOW_DECK_RECORDS, before);
        check(seen && hidden && counts, "apagado no se ve, pero sigue contando");
        DeckRecord.clear(F, NAME);
        DeckRecord.add(F, NAME, true);
        DeckRecord.add(F, NAME, true);
        DeckRecord.add(F, NAME, false);

        final Deck mine = new Deck(NAME);
        F.storage().add(mine);
        final String problem = DeckCollections.renameDeck(F, null, mine, NAME + " 2");
        check(problem == null && is(NAME, 0, 0) && is(NAME + " 2", 2, 1), "al renombrar se va con el mazo");
        final Deck renamed = F.storage().get(NAME + " 2");
        check(renamed != null && DeckCollections.duplicateDeck(F, null, true, renamed, NAME) == null
                && is(NAME, 0, 0), "la copia empieza a cero");
        F.storage().delete(NAME);
        check(renamed != null && F.delete(F.storage().get(NAME + " 2")) && is(NAME + " 2", 0, 0),
                "al borrar el mazo se borra su record");
    }

    private static void games() {
        Deck deck = null;
        for (final forge.item.PreconDeck p : forge.gamemodes.quest.QuestController.getPrecons()) {
            final Deck d = p.getDeck();
            if (d != null && d.getMain().countAll() >= 60 && d.has(DeckSection.Sideboard)) {
                deck = d;
                break;
            }
        }
        if (!check(deck != null, "hay un mazo para jugar")) {
            return;
        }
        final NeoGame.Result one = play(deck, 1);
        check(one != null && one.youWon != null
                        && one.youWon == forge.neo.look.NeoPlayers.human().getName().equals(one.matchWinner),
                "una partida entera: gana " + (one == null ? "?" : one.matchWinner + ", youWon=" + one.youWon));

        // Salir a medias, como el menu de pausa (NeoMatchUI.endTheGameForReal).
        NeoGame.onUiForTest = DeckRecordCheck::leaveSoon;
        try {
            final NeoGame.Result gone = play(deck, 1);
            check(gone != null && gone.youConceded && Boolean.FALSE.equals(gone.youWon), "salir a medias es perder");
        } finally {
            NeoGame.onUiForTest = null;
        }

        System.setProperty("neo.bo3.auto", "true");
        try {
            final NeoGame.Result three = play(deck, 3);
            check(three != null && three.games >= 2 && three.youWon != null
                            && three.youWon == forge.neo.look.NeoPlayers.human().getName().equals(three.matchWinner),
                    "al mejor de 3 cuenta el partido: gana "
                            + (three == null ? "?" : three.matchWinner + ", youWon=" + three.youWon));
        } finally {
            System.clearProperty("neo.bo3.auto");
        }
    }

    private static void leaveSoon(final NeoMatchUI ui) {
        final Thread t = new Thread(() -> {
            try {
                for (int i = 0; i < 1200; i++) {
                    Thread.sleep(50);
                    final forge.game.GameView gv = ui.getGameView();
                    if (gv == null || gv.getGame() == null || gv.isMulligan() || gv.getTurn() < 2) {
                        continue;
                    }
                    final forge.game.Game game = gv.getGame();
                    game.getAction().invoke(() -> {
                        QuietConcede.concedeRemaining(ui);
                        game.setGameOver(forge.game.GameEndReason.AllHumansLost);
                    });
                    return;
                }
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "recordcheck-leave");
        t.setDaemon(true);
        t.start();
    }

    private static NeoGame.Result play(final Deck deck, final int bestOf) {
        try {
            return NeoGame.play(deck, 1, NeoMatchUI.Mode.AUTO_PLAY, 300, false, null, null, true, F,
                    List.of(deck), bestOf);
        } catch (final Exception e) {
            System.out.println("  la partida ha reventado: " + e);
            e.printStackTrace();
            return null;
        }
    }

    private static boolean is(final String name, final int won, final int lost) {
        final DeckRecord r = DeckRecord.of(F, name);
        return r.won() == won && r.lost() == lost;
    }

    private static boolean check(final boolean good, final String what) {
        System.out.println("  [" + (good ? "OK " : "MAL") + "] " + what);
        if (good) {
            ok++;
        } else {
            bad++;
        }
        return good;
    }
}
