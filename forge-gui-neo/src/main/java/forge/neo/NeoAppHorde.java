package forge.neo;

import java.util.Collections;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.ui.HordeScreen;
import forge.neo.ui.TableScreen;
import javafx.application.Platform;

/**
 * La Horda: elegir una y jugarla. Un modo suelto, con su casilla, que no
 * comparte estado con los demas (peticion del autor, 19-12-2026: que no pueda
 * romper otro modo). Las reglas viven en {@code forge.neo.horde}.
 */
final class NeoAppHorde {

    private static final int TIMEOUT_SECS = (int) TimeUnit.DAYS.toSeconds(1);

    private final NeoApp app;
    private NeoMatchUI.Mode mode = NeoMatchUI.Mode.HUMAN;

    NeoAppHorde(final NeoApp app) {
        this.app = app;
    }

    void showHorde() {
        final HordeScreen screen = new HordeScreen(app.cardWidth, new HordeScreen.Actions() {
            @Override
            public void start(final Horde horde, final HordeBattle.Level level, final HordeBattle.Size size,
                              final HordeBattle.Life life, final NeoFormat format, final Deck deck,
                              final java.util.List<Deck> allies) {
                play(horde, level, size, life, format, deck, allies);
            }

            @Override
            public void back() {
                app.showMainMenu();
            }
        });
        app.scene.setRoot(screen);
        app.applyScale();
        // -Dneo.horde.more=true: con «Mas hordas» abierto, para las capturas.
        if (Boolean.getBoolean("neo.horde.more")) {
            Platform.runLater(screen::showMore);
        }
        // -Dneo.horde.edit=new | NOMBRE: con el editor de las propias, para las capturas.
        final String edit = System.getProperty("neo.horde.edit");
        if (edit != null) {
            Horde mine = null;
            for (final Horde h : forge.neo.horde.MyHordes.list()) {
                mine = h.getName().equals(edit) ? h : mine;
            }
            final Horde open = mine;
            Platform.runLater(() -> screen.editMine(open));
        }
    }

    /** {@code --horde-live}: una partida que se juega sola, para las capturas. */
    void playMock() {
        // -Dneo.horde.human=true: con el motor esperando a una persona.
        mode = Boolean.getBoolean("neo.horde.human") ? NeoMatchUI.Mode.HUMAN : NeoMatchUI.Mode.AUTO_PLAY;
        mockExits();
        final NeoFormat format = NeoFormat.COMMANDER;
        // -Dneo.horde.allies=N: con N aliados al azar.
        play(Horde.byId(System.getProperty("neo.horde.id", "zombies")), HordeBattle.Level.HARD,
                HordeBattle.Size.SHORT, HordeBattle.Life.FORTY, format, format.decks().get(Integer.getInteger("neo.horde.deck", 0)),
                Collections.nCopies(Integer.getInteger("neo.horde.allies", 0), (Deck) null));
    }

    /** {@code -Dneo.horde.exits=RESTART,MENU}: sale asi de la mesa, una cada 12 s, como el menu de pausa. */
    private void mockExits() {
        final String exits = System.getProperty("neo.horde.exits", "");
        int at = 12;
        for (final String exit : exits.isEmpty() ? new String[0] : exits.split(",")) {
            final javafx.animation.PauseTransition wait =
                    new javafx.animation.PauseTransition(javafx.util.Duration.seconds(at));
            wait.setOnFinished(e -> {
                System.out.println("[horda] sale con " + exit + ", turno " + (app.binder == null ? "-" : "en mesa"));
                app.leaveMatch(NeoMatchUI.Exit.valueOf(exit));
            });
            wait.play();
            at += 12;
        }
    }

    /**
     * @param allies el mazo de cada aliado, o null en los que van "al azar": se
     *               tiran aqui, en cada partida (tambien al reiniciar)
     */
    private void play(final Horde horde, final HordeBattle.Level level, final HordeBattle.Size size,
                      final HordeBattle.Life life, final NeoFormat format, final Deck deck,
                      final java.util.List<Deck> allies) {
        app.table = new TableScreen(app.cardWidth, app.sideWidth);
        app.table.getDetailPanel().setTextZoom(NeoSettings.getDouble(NeoSettings.TEXT_ZOOM, 1.15));
        app.showTable();
        final TableBinder binder = new TableBinder(app.table);
        app.binder = binder;
        // Una partida suelta mas: con el modo desarrollador puesto, sus trampas
        // (Discord, 20-12-2026). No hay premio ni progreso que falsear.
        app.casualBinder = mode == NeoMatchUI.Mode.HUMAN ? binder : null;
        final String name = HordeScreen.name(horde);
        // Su vida es su biblioteca: lo hace la mesa sola (TableBinder.shownLife),
        // reconociendola por su carta de reglas.
        app.table.setPrompt(NeoText.get("app.preparing"));

        final Thread engine = new Thread(() -> {
            NeoMatchUI.Exit exit = NeoMatchUI.Exit.MENU;
            try {
                final Random random = new Random();
                final java.util.List<Deck> rolled = new java.util.ArrayList<>();
                final java.util.List<Deck> seated = new java.util.ArrayList<>(allies);
                seated.add(deck);
                for (final Deck a : allies) {
                    final Deck d = a != null ? a : HordeBattle.randomAlly(format, random, seated);
                    seated.add(d);
                    if (d != null) {
                        rolled.add(d);
                    }
                }
                final HordeBattle battle = new HordeBattle(horde, level, size, life, format, name, random, rolled);
                final NeoGame.Result r = NeoGame.play(deck, battle.seatDecks().size(), mode, TIMEOUT_SECS, false,
                        binder, "Default", NeoSettings.autoPayMana() || Boolean.getBoolean("neo.autoPay"), format,
                        battle.seatDecks(), 1, battle, NeoMatchUI.Ending.NORMAL);
                if (r.exit != null) {
                    exit = r.exit;
                }
            } catch (final Exception e) {
                System.err.println("[neo] la partida contra la Horda ha fallado: " + e);
                e.printStackTrace();
            } finally {
                final NeoMatchUI.Exit decided = exit;
                Platform.runLater(() -> {
                    if (app.casualBinder == binder) {
                        app.casualBinder = null;
                    }
                    // Si ya se salio por las bravas, el jugador esta en otra pantalla.
                    if (app.abandonedBinder == binder) {
                        app.abandonedBinder = null;
                        return;
                    }
                    app.binder = null;
                    if (decided == NeoMatchUI.Exit.RESTART) {
                        play(horde, level, size, life, format, deck, allies);
                    } else {
                        showHorde();
                    }
                });
            }
        }, "Game-neo-horde");
        engine.setDaemon(true);
        engine.start();
    }
}
