package forge.neo;

import java.util.Collections;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import forge.deck.Deck;
import forge.game.zone.ZoneType;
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
        app.scene.setRoot(new HordeScreen(app.cardWidth, new HordeScreen.Actions() {
            @Override
            public void start(final Horde horde, final HordeBattle.Level level, final HordeBattle.Size size,
                              final HordeBattle.Life life, final NeoFormat format, final Deck deck) {
                play(horde, level, size, life, format, deck);
            }

            @Override
            public void back() {
                app.showMainMenu();
            }
        }));
        app.applyScale();
    }

    /** {@code --horde-live}: una partida que se juega sola, para las capturas. */
    void playMock() {
        // -Dneo.horde.human=true: con el motor esperando a una persona.
        mode = Boolean.getBoolean("neo.horde.human") ? NeoMatchUI.Mode.HUMAN : NeoMatchUI.Mode.AUTO_PLAY;
        mockExits();
        final NeoFormat format = NeoFormat.COMMANDER;
        play(Horde.byId(System.getProperty("neo.horde.id", "zombies")), HordeBattle.Level.HARD,
                HordeBattle.Size.SHORT, HordeBattle.Life.FORTY, format, format.decks().get(Integer.getInteger("neo.horde.deck", 0)));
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

    private void play(final Horde horde, final HordeBattle.Level level, final HordeBattle.Size size,
                      final HordeBattle.Life life, final NeoFormat format, final Deck deck) {
        app.table = new TableScreen(app.cardWidth, app.sideWidth);
        app.table.getDetailPanel().setTextZoom(NeoSettings.getDouble(NeoSettings.TEXT_ZOOM, 1.15));
        app.showTable();
        final TableBinder binder = new TableBinder(app.table);
        app.binder = binder;
        // Una partida suelta mas: con el modo desarrollador puesto, sus trampas
        // (Discord, 20-12-2026). No hay premio ni progreso que falsear.
        app.casualBinder = mode == NeoMatchUI.Mode.HUMAN ? binder : null;
        // Su vida es su biblioteca: el numero grande cuenta las cartas que le
        // quedan. La vida del motor no baja cuando revela, y diria otra cosa.
        binder.setRivalLife(p -> p.getZoneSize(ZoneType.Library));
        app.table.setPrompt(NeoText.get("app.preparing"));
        final String name = HordeScreen.name(horde);

        final Thread engine = new Thread(() -> {
            NeoMatchUI.Exit exit = NeoMatchUI.Exit.MENU;
            try {
                final HordeBattle battle = new HordeBattle(horde, level, size, life, format, name, new Random());
                final NeoGame.Result r = NeoGame.play(deck, 1, mode, TIMEOUT_SECS, false, binder,
                        "Default", NeoSettings.autoPayMana() || Boolean.getBoolean("neo.autoPay"), format,
                        Collections.singletonList(battle.getDeck()), 1, battle, NeoMatchUI.Ending.NORMAL);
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
                        play(horde, level, size, life, format, deck);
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
