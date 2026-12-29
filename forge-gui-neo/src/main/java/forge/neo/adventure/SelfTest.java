package forge.neo.adventure;

import com.badlogic.gdx.Gdx;
import forge.deck.Deck;
import forge.deck.DeckgenUtil;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.model.FModel;
import forge.neo.deck.DeckContext;
import forge.player.GamePlayerUtil;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * PRUEBA sin manos: con -Dneo.adventure.selftest=true, en cuanto el Adventure
 * termina de cargar se lanza un duelo DESDE SU HILO, igual que haria su
 * DuelScene, y se juega solo en nuestra mesa. Comprueba lo arriesgado: las
 * dos librerias graficas a la vez, el cambio de GuiBase y la vuelta.
 */
final class SelfTest {

    private SelfTest() {
    }

    static void arm() {
        final String mode = System.getProperty("neo.adventure.selftest", "false");
        if ("false".equals(mode)) {
            return;
        }
        final Thread t = new Thread(() -> {
            long t0 = System.currentTimeMillis();
            while (true) {
                try {
                    if (Gdx.app != null && FModel.getMagicDb() != null && FModel.getPreferences() != null
) {
                        break;
                    }
                } catch (final Throwable e) {
                    if (System.currentTimeMillis() - t0 > 60000) {
                        NeoDuelBridge.log("autoprueba: el Adventure no termina de cargar: " + e);
                        return;
                    }
                }
                try {
                    Thread.sleep(500);
                } catch (final InterruptedException e) {
                    return;
                }
            }
            NeoDuelBridge.log("autoprueba: motor del Adventure cargado");
            try {
                Thread.sleep(5000);
            } catch (final InterruptedException e) {
                return;
            }
            NeoDuelBridge.log("autoprueba (" + mode + "): lanzando desde el hilo de libGDX");
            Gdx.app.postRunnable("editor".equals(mode) ? SelfTest::editor
                    : "starter".equals(mode) ? SelfTest::starter
                    : "questlog".equals(mode) ? SelfTest::questLog
                    : "anteduel".equals(mode) ? SelfTest::anteDuel
                    : "paddialog".equals(mode) ? SelfTest::padDialog
                    : "padpointer".equals(mode) ? () -> new PadPointerTest().step()
                    : "resize".equals(mode) ? SelfTest::resize
                    : "closeduel".equals(mode) ? SelfTest::closeDuel
                    : "cmdq".equals(mode) ? SelfTest::cmdq
                    : "duels".equals(mode) ? () -> duels(1) : SelfTest::duel);
        }, "neo-adventure-selftest");
        t.setDaemon(true);
        t.start();
    }

    /**
     * El editor: se abre con el mazo elegido del jugador, se captura, se guarda
     * un mazo de 20 Bosques (sin tener ninguno: tienen que salir copias "no
     * vendibles", como en su editor) y se vuelve.
     */
    /**
     * {@code -Dneo.adventure.selftest=questlog}: construye el libro de misiones
     * (la tecla Q) y dice si ha podido. En espanyol reventaba al leer su diseno
     * (ver UiFileClash); lo que se comprueba es que carga el diseno y no las
     * misiones traducidas.
     */
    private static void questLog() {
        try {
            forge.adventure.scene.QuestLogScene.instance(null);
            NeoDuelBridge.log("autoprueba questlog: libro de misiones OK (idioma "
                    + forge.adventure.util.Config.instance().getLang() + ")");
        } catch (final Throwable e) {
            NeoDuelBridge.log("autoprueba questlog: FALLA: " + e);
        }
    }

    /**
     * {@code -Dneo.adventure.selftest=paddialog}: el dialogo de salir de la
     * portada, con un mando de mentira que entra por donde entra el de verdad
     * (todos los oyentes de {@code Controllers}). Ver {@link PadDialogs}.
     */
    private static void padDialog() {
        try {
            final forge.adventure.scene.StartScene scene = forge.adventure.scene.StartScene.instance();
            if (forge.Forge.getCurrentScene() != scene) {
                NeoDuelBridge.log("autoprueba paddialog: esperando a la portada");
                Thread.sleep(500);
                Gdx.app.postRunnable(SelfTest::padDialog);
                return;
            }
            // La ventana de la prueba puede no tener el foco, y sin el Forge no oye el mando.
            forge.sound.SoundSystem.instance.setWindowFocus(true);
            scene.Exit();
            NeoDuelBridge.log("autoprueba paddialog: al abrir, " + chosen(scene));
            final com.badlogic.gdx.controllers.ControllerMapping m =
                    new com.badlogic.gdx.controllers.ControllerMapping(0, 1, 2, 3, 0, 1, 2, 3, 4, 6,
                            9, 21, 10, 22, 7, 8, 11, 12, 13, 14) { };
            final int[] keys = {m.buttonDpadDown, m.buttonDpadRight, m.buttonDpadLeft, m.buttonDpadRight};
            final String[] names = {"abajo", "derecha", "izquierda", "derecha"};
            for (int i = 0; i < keys.length; i++) {
                fakePress(m, keys[i]);
                NeoDuelBridge.log("autoprueba paddialog: " + names[i] + " -> " + chosen(scene));
            }
            final String last = chosen(scene);
            fakePress(m, m.buttonA);
            final boolean closed = scene.dialogs.isEmpty();
            NeoDuelBridge.log("autoprueba paddialog: A sobre " + last + " -> dialogo "
                    + (closed ? "cerrado" : "abierto"));
            NeoDuelBridge.log("autoprueba paddialog: " + (closed ? "OK" : "FALLA"));
        } catch (final Throwable e) {
            NeoDuelBridge.log("autoprueba paddialog: FALLA: " + e);
        }
    }

    /**
     * {@code -Dneo.adventure.selftest=padpointer}: la palanca en los menus de Forge
     * ({@link MenuPointer}), de punta a punta y con SUS oyentes puestos. Lo que hay
     * que ver es que la A hace UNA cosa: con la palanca, lo de debajo del puntero;
     * con la cruceta, lo marcado. Un paso cada medio segundo, que el puntero va por
     * fotogramas.
     */
    private static final class PadPointerTest {
        private final float[] axes = new float[6];
        private final com.badlogic.gdx.controllers.ControllerMapping m =
                new com.badlogic.gdx.controllers.ControllerMapping(0, 1, 2, 3, 0, 1, 2, 3, 4, 6,
                        9, 21, 10, 22, 7, 8, 11, 12, 13, 14) { };
        private final com.badlogic.gdx.controllers.Controller c = (com.badlogic.gdx.controllers.Controller)
                java.lang.reflect.Proxy.newProxyInstance(SelfTest.class.getClassLoader(),
                        new Class<?>[] {com.badlogic.gdx.controllers.Controller.class}, (o, method, a) ->
                                "getMapping".equals(method.getName()) ? m
                                : "getAxis".equals(method.getName()) ? (Object) axes[(int) a[0]]
                                : "getAxisCount".equals(method.getName()) ? (Object) 6
                                : method.getReturnType() == boolean.class ? (Object) Boolean.FALSE
                                : method.getReturnType() == int.class ? (Object) 0
                                : method.getReturnType() == float.class ? (Object) 0f : null);
        private int at;
        private boolean good = true;
        private int x0;

        private void step() {
            try {
                forge.sound.SoundSystem.instance.setWindowFocus(true);
                if (run()) {
                    new Thread(() -> {
                        try {
                            Thread.sleep(500);
                        } catch (final InterruptedException e) {
                            return;
                        }
                        Gdx.app.postRunnable(this::step);
                    }, "neo-pad-test").start();
                } else {
                    NeoDuelBridge.log("autoprueba padpointer: " + (good ? "OK" : "FALLA"));
                }
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba padpointer: FALLA: " + e);
            }
        }

        private void see(final boolean ok, final String what) {
            good &= ok;
            NeoDuelBridge.log("autoprueba padpointer: " + (ok ? "si  " : "NO  ") + what);
        }

        private boolean run() {
            final forge.adventure.scene.Scene now = forge.Forge.getCurrentScene();
            final forge.adventure.scene.StartScene start = forge.adventure.scene.StartScene.instance();
            if (at == 0 && now != start) {
                return true;
            }
            switch (at++) {
                case 0:
                    forge.neo.pad.PadSettings.setEnabled(true);
                    // A veces Forge abre un aviso suyo al arrancar, y taparia el menu.
                    while (!start.dialogs.isEmpty()) {
                        start.removeDialog();
                    }
                    return true;
                case 1:
                    press(m.buttonDpadDown);
                    see(start.getSelected() != null, "la cruceta marca: " + chosen(start));
                    over(start.getUI().findActor("Settings"));
                    x0 = Gdx.input.getX();
                    push(0.6f);
                    return true;
                case 2:
                    push(0);
                    see(Gdx.input.getX() > x0 + 3, "la palanca mueve el puntero: " + x0 + " -> " + Gdx.input.getX());
                    see(start.getSelected() == null, "y apaga lo marcado");
                    over(start.getUI().findActor("Settings"));
                    press(m.buttonA);
                    return true;
                case 3:
                    see(now instanceof forge.adventure.scene.SettingsScene,
                            "A con la palanca: clic en Configuracion -> " + now.getClass().getSimpleName());
                    press(m.buttonB);
                    return true;
                case 4:
                    see(now == start, "B: vuelve UNA pantalla -> " + now.getClass().getSimpleName());
                    // El puntero sobre Configuracion y la cruceta en otro sitio.
                    over(start.getUI().findActor("Settings"));
                    start.Exit();
                    press(m.buttonDpadDown);
                    press(m.buttonDpadRight);
                    see("[Abortar]".equals(chosen(start)) || start.getSelected() != null,
                            "en el dialogo la cruceta marca " + chosen(start));
                    press(m.buttonA);
                    return true;
                case 5:
                    see(start.dialogs.isEmpty() && now == start, "A con la cruceta: solo lo marcado -> "
                            + now.getClass().getSimpleName() + ", dialogos " + start.dialogs.size);
                    start.Exit();
                    push(0.6f);
                    return true;
                case 6:
                    push(0);
                    final var buttons = start.dialogs.peek().getButtonTable().getChildren();
                    over(buttons.get(buttons.size - 1));
                    press(m.buttonA);
                    return true;
                case 7:
                    see(start.dialogs.isEmpty(), "A con la palanca sobre Abortar: cierra el dialogo");
                    forge.adventure.world.WorldSave.generateNewWorld("Prueba mando", true, 0, 0,
                            forge.card.ColorSet.fromNames("R".toCharArray()),
                            forge.adventure.util.Config.instance().getConfigData().difficulties[1],
                            forge.adventure.util.AdventureModes.Standard, 0, null, 1234);
                    forge.Forge.switchScene(forge.adventure.scene.GameScene.instance());
                    return true;
                case 8:
                    x0 = Gdx.input.getX();
                    push(0.6f);
                    return true;
                case 9:
                    see(now instanceof forge.adventure.scene.HudScene && Gdx.input.getX() == x0,
                            "en el mapa la palanca no mueve el puntero: " + x0 + " -> " + Gdx.input.getX());
                    // Andando, sale un dialogo: la palanca sigue inclinada.
                    ((forge.adventure.scene.HudScene) now).showImageLoadFailureDialog("Prueba", "Prueba");
                    return true;
                case 10:
                    see(MenuPointer.marked(), "Forge enciende la opcion del dialogo del mapa: la A es para ella");
                    push(0.6f);
                    see(MenuPointer.menu() && Gdx.input.getX() == x0, "dialogo andando: la palanca inclinada no cuenta");
                    push(0);
                    push(0.6f);
                    return true;
                case 11:
                    push(0);
                    see(!MenuPointer.marked(), "la palanca apaga lo encendido tambien en el mapa");
                    see(Gdx.input.getX() > x0 + 3, "suelta y vuelta a mover, si: " + x0 + " -> " + Gdx.input.getX());
                    press(m.buttonDpadDown);
                    press(m.buttonA);
                    return true;
                default:
                    see(!MenuPointer.menu(), "la cruceta y A cierran el dialogo del mapa");
                    return false;
            }
        }

        private void push(final float x) {
            axes[0] = x;
            for (final com.badlogic.gdx.controllers.ControllerListener l : listeners()) {
                if (l.axisMoved(c, 0, x)) {
                    break;
                }
            }
        }

        private void press(final int button) {
            for (final com.badlogic.gdx.controllers.ControllerListener l : listeners()) {
                if (l.buttonDown(c, button)) {
                    break;
                }
            }
            for (final com.badlogic.gdx.controllers.ControllerListener l : listeners()) {
                if (l.buttonUp(c, button)) {
                    break;
                }
            }
        }

        private static com.badlogic.gdx.utils.Array<com.badlogic.gdx.controllers.ControllerListener> listeners() {
            return new com.badlogic.gdx.utils.Array<>(com.badlogic.gdx.controllers.Controllers.getListeners());
        }

        private static void over(final com.badlogic.gdx.scenes.scene2d.Actor a) {
            final com.badlogic.gdx.math.Vector2 v = a.getStage().stageToScreenCoordinates(
                    a.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(a.getWidth() / 2, a.getHeight() / 2)));
            Gdx.input.setCursorPosition((int) v.x, (int) v.y);
        }
    }

    private static String chosen(final forge.adventure.scene.UIScene scene) {
        final forge.adventure.scene.UIScene.Selectable<?> s = scene.getSelected();
        return s == null ? "nada elegido"
                : s.actor instanceof com.github.tommyettinger.textra.TextraButton b ? "[" + b.getText() + "]"
                : s.actor.getClass().getSimpleName();
    }

    private static void fakePress(final com.badlogic.gdx.controllers.ControllerMapping m, final int button) {
        final com.badlogic.gdx.controllers.Controller c = (com.badlogic.gdx.controllers.Controller)
                java.lang.reflect.Proxy.newProxyInstance(SelfTest.class.getClassLoader(),
                        new Class<?>[] {com.badlogic.gdx.controllers.Controller.class}, (o, method, a) ->
                                "getMapping".equals(method.getName()) ? m
                                : method.getReturnType() == boolean.class ? (Object) Boolean.FALSE
                                : method.getReturnType() == int.class ? (Object) 0
                                : method.getReturnType() == float.class ? (Object) 0f : null);
        for (final com.badlogic.gdx.controllers.ControllerListener l
                : new com.badlogic.gdx.utils.Array<>(com.badlogic.gdx.controllers.Controllers.getListeners())) {
            l.buttonDown(c, button);
        }
        for (final com.badlogic.gdx.controllers.ControllerListener l
                : new com.badlogic.gdx.utils.Array<>(com.badlogic.gdx.controllers.Controllers.getListeners())) {
            l.buttonUp(c, button);
        }
    }

    private static void editor() {
        final forge.deck.CardPool some = new forge.deck.CardPool();
        for (final String n : new String[] {"Lightning Bolt", "Llanowar Elves", "Counterspell",
                "Arcane Signet", "Swamp", "Serra Angel"}) {
            final forge.item.PaperCard c = FModel.getMagicDb().getCommonCards().getCard(n);
            if (c != null) {
                some.add(c, 2);
            }
        }
        forge.adventure.util.Current.player().addCards(some);
        NeoDeckBridge.open(() -> NeoDuelBridge.log("autoprueba editor: VUELTA AL ADVENTURE, mazo = "
                + forge.adventure.util.Current.player().getSelectedDeck().getName() + " con "
                + forge.adventure.util.Current.player().getSelectedDeck().getMain().countAll()
                + " cartas; Bosques en la coleccion = "
                + forge.adventure.util.Current.player().getCards().countAll()
                + "; GuiBase = " + forge.gui.GuiBase.getInterface().getClass().getSimpleName()));
        final Thread t = new Thread(() -> {
            try {
                Thread.sleep(Long.getLong("neo.adventure.snapshotMs", 8000));
                final String file = System.getProperty("neo.adventure.snapshot");
                // -Dneo.adventure.snapshotSize=1600x900: la ventana de la prueba
                // sale del tamano de la del Adventure, que sin partida es diminuta.
                final String size = System.getProperty("neo.adventure.snapshotSize");
                if (file != null && size != null) {
                    final String[] wh = size.split("x");
                    javafx.application.Platform.runLater(() -> NeoWindow.resizeForTest(
                            Double.parseDouble(wh[0]), Double.parseDouble(wh[1])));
                    Thread.sleep(3000);
                }
                if (file != null) {
                    javafx.application.Platform.runLater(() -> {
                        try {
                            forge.neo.Snapshots.writePng(NeoWindow.scene().snapshot(null), new java.io.File(file));
                            NeoDuelBridge.log("autoprueba editor: captura en " + file);
                        } catch (final Exception e) {
                            NeoDuelBridge.log("no se pudo capturar: " + e);
                        }
                    });
                    Thread.sleep(2000);
                }
                final Deck deck = new Deck("Mazo de prueba NeoForge");
                deck.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Forest"), 20);
                // Autovender y guardar DESDE EL HILO DE JAVAFX, como el jugador
                // (menu del catalogo, boton de guardar), y cronometrado.
                // 28-12-2026: la prueba guardaba desde su propio hilo y no veia
                // la espera de 10 s del hilo de JavaFX en Mac (ver GdxWait).
                autoSellFromFx();
                final long saveMs = timedOnFx(() -> NeoDeckBridge.lastContext.storage().add(deck));
                NeoDuelBridge.log("autoprueba editor: " + (saveMs >= 0 && saveMs < 2000 ? "[ok]" : "[MAL]")
                        + " guardar desde JavaFX: " + saveMs + " ms");
                // FIN despues de la linea de la vuelta: se espera a que corra
                // (en el hilo de libGDX), con tope, y el finally lo escribe
                // pase lo que pase.
                final CountDownLatch back = new CountDownLatch(1);
                NeoWindow.giveBack(() -> {
                    NeoDuelBridge.log("autoprueba editor: "
                            + "mazo = " + forge.adventure.util.Current.player().getSelectedDeck().getName()
                            + " (" + forge.adventure.util.Current.player().getSelectedDeck().getMain().countAll()
                            + " cartas), cartas en la coleccion = "
                            + forge.adventure.util.Current.player().getCards().countAll()
                            + ", GuiBase = " + forge.gui.GuiBase.getInterface().getClass().getSimpleName());
                    back.countDown();
                });
                if (!back.await(30, TimeUnit.SECONDS)) {
                    NeoDuelBridge.log("autoprueba editor: [MAL] la vuelta al Adventure no llega en 30 s");
                }
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba editor ha fallado: " + e);
                e.printStackTrace();
            } finally {
                NeoDuelBridge.log("autoprueba editor: FIN");
            }
        }, "neo-adventure-selftest-editor");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Una copia de Lightning Bolt a autovender con la primera opcion del menu
     * del catalogo ("una a autovender"), ejecutada en el hilo de JavaFX. Bien
     * si tarda menos de 2 s y autovender tiene una mas. Las cuentas se leen en
     * el hilo de libGDX y por nombre: markSpare reparte entre las impresiones
     * que tengas, no tiene por que ser la de getCard.
     */
    private static void autoSellFromFx() throws InterruptedException {
        final forge.item.PaperCard bolt = FModel.getMagicDb().getCommonCards().getCard("Lightning Bolt");
        if (bolt == null) {
            NeoDuelBridge.log("autoprueba editor: [MAL] autovender desde JavaFX: no hay Lightning Bolt");
            return;
        }
        final int before = autoSellCount(bolt.getName());
        final List<DeckContext.Action> actions = onFx(() -> NeoDeckBridge.lastContext.catalogueActions(bolt, 0));
        final DeckContext.Action one = actions == null || actions.isEmpty() ? null : actions.get(0);
        if (one == null || !one.enabled()
                || !forge.neo.NeoText.get("adventure.autosell.one").equals(one.label())) {
            NeoDuelBridge.log("autoprueba editor: [MAL] autovender desde JavaFX: sin la opcion "
                    + "'una a autovender' activa (" + (one == null ? "ninguna" : one.label() + ", "
                    + one.enabled()) + ")");
            return;
        }
        final long ms = timedOnFx(() -> one.run().run());
        final int after = autoSellCount(bolt.getName());
        final boolean ok = ms >= 0 && ms < 2000 && after == before + 1;
        NeoDuelBridge.log("autoprueba editor: " + (ok ? "[ok] autovender desde JavaFX: " + ms + " ms"
                : "[MAL] autovender desde JavaFX: " + ms + " ms (autovender " + before + "->" + after + ")"));
    }

    /** Copias de esa carta (todas las impresiones) en autovender, leidas en el hilo de libGDX. */
    private static int autoSellCount(final String name) throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(1);
        final int[] n = {-1};
        Gdx.app.postRunnable(() -> {
            try {
                int c = 0;
                for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e
                        : forge.adventure.util.Current.player().getAutoSellCards()) {
                    if (e.getKey().getName().equalsIgnoreCase(name)) {
                        c += e.getValue();
                    }
                }
                n[0] = c;
            } finally {
                done.countDown();
            }
        });
        done.await(30, TimeUnit.SECONDS);
        return n[0];
    }

    /** Lo que devuelve {@code get} en el hilo de JavaFX; null si falla o no vuelve en 30 s. */
    private static <T> T onFx(final Supplier<T> get) throws InterruptedException {
        final CountDownLatch done = new CountDownLatch(1);
        final List<T> out = new ArrayList<>();
        javafx.application.Platform.runLater(() -> {
            try {
                out.add(get.get());
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba editor: fallo en el hilo de JavaFX: " + e);
                e.printStackTrace();
            } finally {
                done.countDown();
            }
        });
        return done.await(30, TimeUnit.SECONDS) && !out.isEmpty() ? out.get(0) : null;
    }

    /** Ms que tarda {@code r} en el hilo de JavaFX; -1 si falla o no vuelve en 30 s. */
    private static long timedOnFx(final Runnable r) throws InterruptedException {
        final Long ms = onFx(() -> {
            final long t0 = System.nanoTime();
            r.run();
            return (System.nanoTime() - t0) / 1_000_000;
        });
        return ms == null ? -1 : ms;
    }

    /**
     * {@code -Dneo.adventure.selftest=duels} (+ {@code neo.adventure.duels=N}, 5
     * de fabrica): N duelos seguidos, con la VRAM de JavaFX apuntada al empezar
     * cada uno (la pone NeoDuelBridge) y al volver. Es la prueba de la pantalla
     * en blanco del 23-09-2026, que salia "cada 3-5 duelos". En Mac, ademas, que
     * el Adventure no dibuje durante el duelo y vuelva a dibujar despues (el
     * cierre en {@code glClear} del 28-12-2026, ver RenderGuard): se espera
     * hasta 5 s a que se reanude antes del siguiente.
     */
    private static void duels(final int n) {
        final int total = Integer.getInteger("neo.adventure.duels", 5);
        final long skipped0 = RenderGuard.skipped;
        duel(() -> {
            NeoDuelBridge.log("autoprueba duels: " + n + " de " + total + " terminado | "
                    + forge.neo.platform.PrismGuard.vram() + " | reparaciones "
                    + forge.neo.platform.PrismGuard.repairs());
            final long skippedInDuel = RenderGuard.skipped - skipped0;
            final long resumes0 = RenderGuard.resumes;
            new Thread(() -> {
                try {
                    logDrawing(skippedInDuel, resumes0);
                    if (n < total) {
                        Thread.sleep(3000);
                        Gdx.app.postRunnable(() -> duels(n + 1));
                    } else {
                        NeoDuelBridge.log("autoprueba duels: FIN");
                    }
                } catch (final InterruptedException e) {
                    return;
                }
            }, "neo-adventure-selftest-duels").start();
        });
    }

    /** Fuera del hilo de libGDX: espera hasta 5 s a que el Adventure vuelva a dibujar. */
    private static void logDrawing(final long skippedInDuel, final long resumes0) throws InterruptedException {
        if (!forge.neo.platform.NeoOs.MAC) {
            NeoDuelBridge.log("autoprueba duels: dibujo en pausa: solo Mac");
            return;
        }
        final long end = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < end
                && (RenderGuard.isPaused() || RenderGuard.resumes == resumes0)) {
            Thread.sleep(100);
        }
        final long resumed = RenderGuard.resumes - resumes0;
        final boolean ok = skippedInDuel > 0 && resumed > 0 && !RenderGuard.isPaused();
        NeoDuelBridge.log("autoprueba duels: dibujo " + (ok ? "[ok]" : "[MAL]") + " pausado durante el duelo ("
                + skippedInDuel + " fotogramas saltados), "
                + (RenderGuard.isPaused() ? "SIGUE PAUSADO" : "reanudado") + " (reanudaciones: " + resumed
                + ", con su primer fotograma dibujado)" + (RenderGuard.installed() ? "" : "; RenderGuard SIN INSTALAR"));
    }

    private static void duel() {
        duel(null);
    }

    /**
     * {@code -Dneo.adventure.selftest=closeduel} (solo Mac): cerrar la Aventura
     * desde nuestra mesa, en mitad de un duelo. Sale del 29-12-2026: con la X de
     * la mesa (o Cmd+Q) la Aventura no se cerraba hasta volver al mapa, porque
     * {@code Forge.exit} espera a la animacion de su {@code ClosingScreen}, que
     * solo avanza dibujando, y durante el duelo el dibujo esta en pausa
     * ({@link RenderGuard}). Ver {@link RenderGuard#resumeForExit}.
     *
     * <p>Empieza un duelo como {@code duel} pero SIN jugar solo (quita
     * {@code neo.adventure.auto}): espera al jugador y no acaba por su cuenta.
     * La bandera vuelve a como estaba en cuanto sale la mesa (si no sale, no se
     * repone): el modo de la mesa
     * ({@code NeoMatchUI.Mode}) se lee en la misma tarea de JavaFX que la
     * ensenya ({@code NeoDuelBridge}), asi que ya esta leido. Solo se vuelve a
     * leer al acabar una partida (seguir un Bo3), y aqui no acaba ninguna.
     * Con la mesa a la vista y el dibujo en pausa, pide el cierre de nuestra
     * ventana como lo pide macOS con la X o Cmd+Q (un
     * {@code WINDOW_CLOSE_REQUEST} en el hilo de JavaFX).
     *
     * <p>La pantalla de transicion "VS" de Forge sigue puesta durante nuestro
     * duelo: la quita {@link NeoWindow} antes de {@code Forge.exit}, asi que
     * esta prueba cubre tambien eso.
     *
     * <p><b>Se pasa si el proceso se acaba bien</b>, y lo mira quien la lanza:
     * en el registro, ademas de "cierre pedido desde la mesa" (en cualquier
     * orden), el
     * "cierre pedido desde nuestra ventana" de {@link RenderGuard#resumeForExit}
     * (la tarea de cierre llego al hilo de libGDX) y el
     * "[neo] ventanas cerradas antes de salir" de {@code MacQuit}; ningun
     * [MAL]; y ningun {@code hs_err_pid*.log} ni informe de cierre de macOS
     * (~/Library/Logs/DiagnosticReports) nuevos, porque un cierre nativo
     * tambien acaba el proceso. Si a los 15 s sigue vivo: "[MAL] la Aventura
     * sigue abierta". Con el arreglo apagado
     * ({@code -Dneo.adventure.closeResume=false}) eso es lo que tiene que salir.
     * Tras un [MAL] y el FIN el proceso SIGUE VIVO (la mesa espera al jugador):
     * quien la lanza tiene que matarlo.
     */
    private static void closeDuel() {
        if (!forge.neo.platform.NeoOs.MAC) {
            NeoDuelBridge.log("autoprueba closeduel: solo en Mac; FIN");
            return;
        }
        final String auto = System.getProperty("neo.adventure.auto");
        System.clearProperty("neo.adventure.auto");
        duel(() -> NeoDuelBridge.log(
                "autoprueba closeduel: [MAL] el duelo ha terminado (sin auto deberia esperar al jugador)"));
        final Thread t = new Thread(() -> closeFromTable(auto), "neo-adventure-selftest-closeduel");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Fuera de los hilos de libGDX y JavaFX: la parte de closeduel que espera.
     * {@code auto}: lo que valia {@code neo.adventure.auto} (null si no estaba).
     */
    private static void closeFromTable(final String auto) {
        try {
            final boolean table = waitForFx(() -> {
                final javafx.stage.Stage s = NeoWindow.stage();
                return s != null && s.isShowing() && NeoWindow.scene() != null
                        && NeoWindow.scene().getRoot() instanceof forge.neo.ui.TableScreen;
            }, 120000);
            if (table && auto != null) {
                System.setProperty("neo.adventure.auto", auto);
            }
            if (!table || !RenderGuard.isPaused()) {
                NeoDuelBridge.log("autoprueba closeduel: [MAL] la mesa no sale con el dibujo en pausa (pausa "
                        + RenderGuard.isPaused() + ", RenderGuard " + (RenderGuard.installed() ? "puesto" : "SIN INSTALAR")
                        + ")");
                NeoDuelBridge.log("autoprueba closeduel: FIN");
                return;
            }
            // Que el motor llegue a esperar al jugador (la mano inicial).
            Thread.sleep(3000);
            if (!RenderGuard.isPaused()) {
                NeoDuelBridge.log("autoprueba closeduel: [MAL] el dibujo ya no estaba en pausa al pedir el cierre");
                NeoDuelBridge.log("autoprueba closeduel: FIN");
                return;
            }
            javafx.application.Platform.runLater(() -> {
                final javafx.stage.Stage s = NeoWindow.stage();
                s.fireEvent(new javafx.stage.WindowEvent(s, javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST));
            });
            NeoDuelBridge.log("autoprueba closeduel: cierre pedido desde la mesa");
            Thread.sleep(15000);
            NeoDuelBridge.log("autoprueba closeduel: [MAL] la Aventura sigue abierta 15 s despues de pedir el cierre");
        } catch (final Throwable e) {
            NeoDuelBridge.log("autoprueba closeduel: [MAL] la prueba se ha parado: " + e);
            e.printStackTrace();
        }
        NeoDuelBridge.log("autoprueba closeduel: FIN");
    }

    /** Hasta {@code ms}: mira {@code cond} en el hilo de JavaFX cada 250 ms. */
    private static boolean waitForFx(final java.util.function.BooleanSupplier cond, final long ms)
            throws InterruptedException {
        final long end = System.currentTimeMillis() + ms;
        while (true) {
            final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            final boolean[] ok = new boolean[1];
            javafx.application.Platform.runLater(() -> {
                try {
                    ok[0] = cond.getAsBoolean();
                } catch (final RuntimeException e) {
                    ok[0] = false;
                } finally {
                    done.countDown();
                }
            });
            final long left = Math.max(1, end - System.currentTimeMillis());
            if (done.await(left, java.util.concurrent.TimeUnit.MILLISECONDS) && ok[0]) {
                return true;
            }
            if (System.currentTimeMillis() >= end) {
                return false;
            }
            Thread.sleep(250);
        }
    }

    /**
     * {@code -Dneo.adventure.selftest=cmdq}, solo en Mac: el Cmd+Q del mapa
     * ({@link MacQuitMenu}, 29-12-2026). Crea un mundo, espera a que el mapa este
     * de verdad (ver {@link #mapReady()}; 120 s de tope) y 3 s mas (sin
     * ninguna ventana de JavaFX a la vista) y pulsa el "Salir" DE VERDAD del menu
     * de JavaFX: busca el menu de la aplicacion de Glass y llama al
     * {@code action()} de su "Salir", en el hilo de JavaFX, como hace macOS al
     * pulsar Cmd+Q. Si no hay menu, {@code [MAL]} (Cmd+Q no haria nada; es lo
     * que pasaba con un mapa recien abierto). Bien es que el proceso se cierre
     * solo ("ventanas cerradas antes de salir"); si a los 15 s sigue vivo,
     * {@code [MAL]}. Control negativo: con {@code -Dneo.adventure.cmdq=false} no
     * se arma nada (ni menu ni envoltorio) y tiene que dar {@code [MAL]}.
     */
    private static void cmdq() {
        if (!forge.neo.platform.NeoOs.MAC) {
            NeoDuelBridge.log("autoprueba cmdq: solo en Mac; FIN");
            return;
        }
        final Thread t = new Thread(() -> {
            try {
                // Que el Adventure haya terminado de arrancar (con un perfil nuevo tarda).
                for (int i = 0; i < 120 && (forge.Forge.getCurrentScene() == null || !forge.Forge.safeToClose); i++) {
                    Thread.sleep(1000);
                }
                if (forge.Forge.getCurrentScene() == null || !forge.Forge.safeToClose) {
                    NeoDuelBridge.log("autoprueba cmdq: [MAL] el Adventure no ha terminado de arrancar en 120 s");
                    NeoDuelBridge.log("autoprueba cmdq: FIN");
                    return;
                }
                // En el Mac de verdad (29-12-2026) generar el mundo tardo mas de los 5 s
                // fijos que se esperaban: el "Salir" se pulso con Forge aun en StartScene y
                // el "en el mapa" salio despues. Ahora se espera a que el runnable acabe y
                // a que el mapa este de verdad (ver mapReady), con 120 s de tope.
                final long deadline = System.currentTimeMillis() + 120_000L;
                final java.util.concurrent.CompletableFuture<Boolean> switched =
                        new java.util.concurrent.CompletableFuture<>();
                Gdx.app.postRunnable(() -> {
                    try {
                        forge.adventure.world.WorldSave.generateNewWorld("Prueba Cmd+Q", true, 0, 0,
                                forge.card.ColorSet.fromNames("R".toCharArray()),
                                forge.adventure.util.Config.instance().getConfigData().difficulties[1],
                                forge.adventure.util.AdventureModes.Standard, 0, null, 1234);
                        switched.complete(forge.Forge.switchScene(forge.adventure.scene.GameScene.instance()));
                    } catch (final Throwable e) {
                        switched.completeExceptionally(e);
                    }
                });
                if (!switched.get(120, java.util.concurrent.TimeUnit.SECONDS)) {
                    NeoDuelBridge.log("autoprueba cmdq: [MAL] Forge no ha querido cambiar al mapa");
                    NeoDuelBridge.log("autoprueba cmdq: FIN");
                    return;
                }
                String ready = askGdx(SelfTest::mapReady);
                while (ready != null && System.currentTimeMillis() < deadline) {
                    Thread.sleep(1000);
                    ready = askGdx(SelfTest::mapReady);
                }
                if (ready != null) {
                    NeoDuelBridge.log("autoprueba cmdq: [MAL] el mapa no esta listo en 120 s (" + ready + ")");
                    NeoDuelBridge.log("autoprueba cmdq: FIN");
                    return;
                }
                NeoDuelBridge.log("autoprueba cmdq: en el mapa");
                // Un rato en el mapa, como un jugador, antes de pulsar.
                Thread.sleep(3000);
                ready = askGdx(SelfTest::mapReady);
                final String scene = askGdx(SelfTest::sceneName);
                NeoDuelBridge.log("autoprueba cmdq: escena antes de pulsar: " + scene);
                if (ready != null) {
                    NeoDuelBridge.log("autoprueba cmdq: [MAL] se ha salido del mapa antes de pulsar (" + ready + ")");
                    NeoDuelBridge.log("autoprueba cmdq: FIN");
                    return;
                }
                final java.util.concurrent.CompletableFuture<Boolean> pressed =
                        new java.util.concurrent.CompletableFuture<>();
                javafx.application.Platform.runLater(() -> {
                    try {
                        int showing = 0;
                        for (final javafx.stage.Window w : javafx.stage.Window.getWindows()) {
                            showing += w.isShowing() ? 1 : 0;
                        }
                        NeoDuelBridge.log("autoprueba cmdq: ventanas de JavaFX a la vista: " + showing
                                + "; escena " + sceneName());
                        final String title = MacQuitMenu.quitItemTitleForTest();
                        if (title == null) {
                            NeoDuelBridge.log("autoprueba cmdq: [MAL] no hay menu de JavaFX (Cmd+Q no haria nada)");
                            NeoDuelBridge.log("autoprueba cmdq: FIN");
                            pressed.complete(false);
                            return;
                        }
                        NeoDuelBridge.log("autoprueba cmdq: pulsando '" + title + "' del menu de JavaFX");
                        final String at = sceneName();
                        MacQuitMenu.pressQuitForTest();
                        NeoDuelBridge.log("autoprueba cmdq: Cmd+Q pulsado en " + at);
                        pressed.complete(true);
                    } catch (final Throwable e) {
                        pressed.completeExceptionally(e);
                    }
                });
                if (!pressed.get(15, java.util.concurrent.TimeUnit.SECONDS)) {
                    return;
                }
                Thread.sleep(15000);
                NeoDuelBridge.log("autoprueba cmdq: [MAL] la Aventura sigue abierta 15 s despues de Cmd+Q");
                NeoDuelBridge.log("autoprueba cmdq: FIN");
            } catch (final InterruptedException e) {
                // el proceso se esta cerrando
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba cmdq: [MAL] " + e);
                NeoDuelBridge.log("autoprueba cmdq: FIN");
            }
        }, "neo-adventure-selftest-cmdq");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Para la autoprueba cmdq, en el hilo de libGDX: {@code null} si el mapa del
     * mundo esta de verdad a la vista (escena GameScene, sin pantalla de
     * transicion, con el jugador puesto en el WorldStage y Forge dispuesto a
     * cerrarse); si no, lo que falta, para el log.
     */
    private static String mapReady() {
        if (!(forge.Forge.getCurrentScene() instanceof forge.adventure.scene.GameScene)) {
            return "escena " + sceneName();
        }
        if (forge.Forge.getTransitionScreen() != null) {
            return "pantalla de transicion";
        }
        if (forge.adventure.stage.WorldStage.getInstance().getPlayerSprite() == null) {
            return "sin jugador en el mapa";
        }
        if (!forge.Forge.safeToClose) {
            return "Forge no esta listo para cerrar";
        }
        return null;
    }

    private static String sceneName() {
        final forge.adventure.scene.Scene now = forge.Forge.getCurrentScene();
        return now == null ? "null" : now.getClass().getSimpleName();
    }

    /** Ejecuta {@code what} en el hilo de libGDX y espera su respuesta (15 s de tope). */
    private static String askGdx(final java.util.function.Supplier<String> what) throws Exception {
        final java.util.concurrent.CompletableFuture<String> out = new java.util.concurrent.CompletableFuture<>();
        Gdx.app.postRunnable(() -> {
            try {
                out.complete(what.get());
            } catch (final Throwable e) {
                out.completeExceptionally(e);
            }
        });
        return out.get(15, java.util.concurrent.TimeUnit.SECONDS);
    }

    /**
     * {@code -Dneo.adventure.selftest=anteduel}: un duelo de VERDAD, por
     * {@code DuelScene} (como al chocar con un enemigo en el mapa), con el ante
     * encendido. Las otras autopruebas llaman a {@link NeoDuelBridge} directo y
     * se saltan justo ese camino. Sale de la pantalla negra reportada en los
     * eventos de la Aventura jugando con ante (29-09-2026): con ante,
     * {@code DuelScene.GameEnd} ensenya "carta ganada/perdida" antes de volver.
     * Con {@code -Dneo.adventure.auto=true} la mesa juega sola. Apunta cada 3 s
     * en que escena y pantalla esta el Adventure y que ventanas tiene encima.
     */
    private static void anteDuel() {
        new Thread(() -> {
            try {
                Gdx.app.postRunnable(() -> {
                    final forge.adventure.data.DifficultyData diff =
                            forge.adventure.util.Config.instance().getConfigData().difficulties[1];
                    forge.adventure.world.WorldSave.generateNewWorld("Prueba ante", true, 0, 0,
                            forge.card.ColorSet.fromNames("R".toCharArray()), diff,
                            forge.adventure.util.AdventureModes.Standard, 0, null, 1234);
                    final boolean ante = !"false".equals(System.getProperty("neo.adventure.ante"));
                    FModel.getPreferences().setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_ANTE, ante);
                    NeoDuelBridge.log("autoprueba anteduel: mundo nuevo, ante " + (ante ? "encendido" : "apagado"));
                });
                Thread.sleep(15000);
                // Que el Adventure haya terminado de arrancar: con un perfil
                // nuevo tarda, y si el duelo empezaba antes, su arranque ponia
                // la portada ENCIMA y dejaba el duelo en la pila de escenas.
                for (int i = 0; i < 120 && forge.Forge.getCurrentScene() == null; i++) {
                    Thread.sleep(1000);
                }
                Gdx.app.postRunnable(() -> {
                    try {
                        // -Dneo.adventure.enemy=Sliver Queen: un JEFE, que al ganarte
                        // ensenya su frase (el caso de la pantalla negra).
                        final String who = System.getProperty("neo.adventure.enemy", "Goblin");
                        final forge.adventure.data.EnemyData data = new forge.adventure.data.EnemyData(
                                forge.adventure.data.WorldData.getEnemy(who));
                        // Al mejor de N, como los eventos (-Dneo.adventure.games=3).
                        data.gamesPerMatch = Integer.getInteger("neo.adventure.games", data.gamesPerMatch);
                        final forge.adventure.character.EnemySprite enemy = new forge.adventure.character.EnemySprite(data);
                        // -Dneo.adventure.event=scene: el evento ENTERO, por su
                        // pantalla (EventScene.startRound), que es quien apunta
                        // el resultado de la ronda al volver.
                        if ("scene".equals(System.getProperty("neo.adventure.event"))) {
                            final forge.adventure.data.AdventureEventData ev = testEvent();
                            // Sus rondas las lleva el motor de torneos de Forge (#13472, 24-12-2026).
                            ev.eventStatus = forge.adventure.util.AdventureEventController.EventStatus.Ready;
                            ev.startEvent();
                            testEvent = ev;
                            final forge.adventure.scene.EventScene es = forge.adventure.scene.EventScene.instance(
                                    forge.adventure.scene.GameScene.instance(), ev, null);
                            forge.Forge.switchScene(es);
                            es.startRound();
                            NeoDuelBridge.log("autoprueba anteduel: entrando por EventScene.startRound");
                            return;
                        }
                        final forge.adventure.scene.DuelScene ds = forge.adventure.scene.DuelScene.instance();
                        // -Dneo.adventure.event=true: como un duelo de EVENTO
                        // (draft, sellado), que es otro camino de DuelScene: su
                        // GameType, su mazo registrado y su rival. El rival
                        // lleva solo llanuras, para que la mesa sola GANE y se
                        // vea que cuenta como victoria (Discord, 12-10-2026).
                        ds.initDuels(forge.adventure.stage.WorldStage.getInstance().getPlayerSprite(), enemy,
                                false, Boolean.getBoolean("neo.adventure.event") ? testEvent() : null);
                        forge.Forge.switchScene(ds);
                        NeoDuelBridge.log("autoprueba anteduel: entrando por DuelScene contra " + who);
                    } catch (final Throwable e) {
                        NeoDuelBridge.log("autoprueba anteduel: no se pudo entrar: " + e);
                        e.printStackTrace();
                    }
                });
                final long end = System.currentTimeMillis() + Long.getLong("neo.adventure.snapshotMs", 240000);
                // -Dneo.adventure.closeAt=N: a los N segundos de duelo, la X de nuestra ventana. El proceso
                // tiene que acabar; si sale "SIGUE ABIERTA", ha vuelto el fallo de sh4ka (29-12-2026).
                final long closeAt = System.currentTimeMillis() + Long.getLong("neo.adventure.closeAt", 0L) * 1000L;
                boolean closed = Long.getLong("neo.adventure.closeAt") == null;
                while (System.currentTimeMillis() < end) {
                    Thread.sleep(3000);
                    if (!closed && System.currentTimeMillis() > closeAt) {
                        closed = true;
                        NeoDuelBridge.log("autoprueba anteduel: pulso la X");
                        NeoWindow.closeForTest();
                        Thread.sleep(12000);
                        NeoDuelBridge.log("autoprueba anteduel: SIGUE ABIERTA 12 s despues de la X");
                    }
                    Gdx.app.postRunnable(() -> {
                        final StringBuilder o = new StringBuilder();
                        for (final forge.toolbox.FOverlay ov : forge.toolbox.FOverlay.getOverlays()) {
                            o.append(ov.getClass().getSimpleName()).append(ov.isVisible() ? "(visible) " : "(oculta) ");
                        }
                        // Pulsa OK en el aviso de fin de duelo (jefe, ante), como
                        // haria el jugador, para ver si despues se vuelve al mapa.
                        final forge.toolbox.FOverlay top = forge.toolbox.FOverlay.getTopOverlay();
                        if (top instanceof forge.toolbox.FOptionPane pane && top.isVisible()) {
                            if (Boolean.getBoolean("neo.adventure.realClick")) {
                                // Como un raton de verdad: por el InputProcessor que
                                // tenga libGDX AHORA. setResult se salta justo eso, y
                                // por eso no vio el OK muerto de "Card Gained"
                                // (Reddit, 30-09-2026).
                                realClickOk(pane);
                            } else {
                                NeoDuelBridge.log("autoprueba anteduel: pulso OK en el aviso");
                                pane.setResult(0);
                            }
                        }
                        final forge.adventure.data.AdventureEventData ev = testEvent;
                        if (ev != null) {
                            NeoDuelBridge.log("autoprueba anteduel: evento ganadas=" + ev.matchesWon
                                    + " perdidas=" + ev.matchesLost + " estado=" + ev.eventStatus);
                        }
                        NeoDuelBridge.log("autoprueba anteduel: escena="
                                + (forge.Forge.getCurrentScene() == null ? "null"
                                : forge.Forge.getCurrentScene().getClass().getSimpleName())
                                + " pantalla=" + (forge.Forge.getCurrentScreen() == null ? "null"
                                : forge.Forge.getCurrentScreen().getClass().getSimpleName())
                                + " encima=[" + o.toString().trim() + "]"
                                + " GuiBase=" + forge.gui.GuiBase.getInterface().getClass().getSimpleName());
                    });
                }
                NeoDuelBridge.log("autoprueba anteduel: FIN");
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba anteduel ha fallado: " + e);
                e.printStackTrace();
            }
        }, "neo-adventure-selftest-ante").start();
    }

    /** El evento en curso de {@code -Dneo.adventure.event=scene}, para decir como va. */
    private static volatile forge.adventure.data.AdventureEventData testEvent;

    /** El evento de {@code -Dneo.adventure.event}: un rival de solo llanuras, al mejor de N. */
    private static forge.adventure.data.AdventureEventData testEvent() {
        final forge.adventure.data.AdventureEventData ev = new forge.adventure.data.AdventureEventData(1234L,
                forge.adventure.util.AdventureEventController.EventFormat.Draft);
        ev.eventRules = new forge.adventure.data.AdventureEventData.AdventureEventRules(
                forge.adventure.util.AdventureEventController.EventFormat.Draft, 1f);
        ev.eventRules.gamesPerMatch = Integer.getInteger("neo.adventure.games", ev.eventRules.gamesPerMatch);
        ev.style = forge.adventure.util.AdventureEventController.EventStyle.Bracket;
        ev.generateParticipants(1);
        final Deck plains = new Deck("Solo llanuras");
        plains.getMain().add(FModel.getMagicDb().getCommonCards().getCard("Plains"), 40);
        ev.participants[0].setDeck(plains);
        ev.nextOpponent = ev.participants[0];
        ev.registeredDeck = (Deck) forge.adventure.util.Current.player().getSelectedDeck().copyTo("Prueba de evento");
        NeoDuelBridge.log("autoprueba anteduel: duelo de EVENTO (" + ev.eventRules.gameType
                + ", al mejor de " + ev.eventRules.gamesPerMatch + ", el rival solo con llanuras)");
        return ev;
    }

    /** Pulsa el primer boton del aviso con un toque de verdad (touchDown + touchUp). */
    private static void realClickOk(final forge.toolbox.FOptionPane pane) {
        final forge.toolbox.FButton ok = firstButton(pane);
        final com.badlogic.gdx.InputProcessor ip = Gdx.input.getInputProcessor();
        final boolean forgeHasIt = ip == forge.Forge.getInputProcessor();
        if (ok == null) {
            NeoDuelBridge.log("autoprueba anteduel: el aviso no tiene boton");
            return;
        }
        final int x = Math.round(ok.screenPos.x + ok.screenPos.width / 2);
        final int y = Math.round(ok.screenPos.y + ok.screenPos.height / 2);
        NeoDuelBridge.log("autoprueba anteduel: clic de verdad en '" + ok.getText() + "' (" + x + "," + y
                + "); los clics los tiene " + (ip == null ? "nadie" : ip.getClass().getName())
                + (forgeHasIt ? " = Forge" : " (NO Forge)"));
        if (ip != null) {
            ip.touchDown(x, y, 0, com.badlogic.gdx.Input.Buttons.LEFT);
            ip.touchUp(x, y, 0, com.badlogic.gdx.Input.Buttons.LEFT);
        }
    }

    private static forge.toolbox.FButton firstButton(final forge.toolbox.FContainer c) {
        for (final forge.toolbox.FDisplayObject o : c.getChildren()) {
            if (o instanceof forge.toolbox.FButton b && b.isVisible()) {
                return b;
            }
            if (o instanceof forge.toolbox.FContainer inner) {
                final forge.toolbox.FButton b = firstButton(inner);
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }

    /**
     * {@code -Dneo.adventure.selftest=resize} (solo Mac): que despues de
     * redimensionar la ventana de la Aventura el dialogo del HUD se vea y se
     * pueda pulsar. Sale de la cueva del 28-12-2026 (ver {@link WindowFollow}):
     * el aviso "Circle of Flame" existia pero no se veia ni se podia pulsar,
     * porque el HUD se pintaba en 2560x1317 sobre una ventana de 1280x1317.
     *
     * <p>Empieza una partida NUEVA con el "Start" de Forge
     * ({@code NewGameScene.start}) y espera al primer dialogo del mapa (el de la
     * entrada, "Darkness and silence surrounds you...", con tres opciones). Por
     * cada tamanyo cambia la ventana, espera a que {@link WindowFollow} se
     * reajuste y mira: donde se pintan el HUD y el mapa, que el dialogo cabe en
     * la ventana y que lo que hay bajo el centro de la primera opcion es esa
     * opcion (el centro donde lo pone la ventana, ver {@link #windowCenter}).
     * Al final, un clic de verdad por el InputProcessor de libGDX en ese mismo
     * punto tiene que pasar al dialogo siguiente. La pantalla o el gestor de
     * ventanas pueden recortar el tamanyo pedido: se comprueba con el de verdad
     * y se apuntan los dos; si la ventana se queda como estaba, ese tamanyo se
     * salta ("[--]").
     *
     * <p><b>Cuidado:</b> crea y autoguarda una partida, y pisaria la del
     * jugador. Solo con un {@code -Duser.home} de usar y tirar o en CI
     * (mac/probar.sh solo la lanza con {@code CI=true}).
     */
    private static void resize() {
        // NeoOs.MAC y no WindowFit.armsHere: con el vigia apagado (para ver
        // que la prueba falla sin el) la prueba tiene que correr igual.
        if (!forge.neo.platform.NeoOs.MAC) {
            NeoDuelBridge.log("autoprueba resize: solo en Mac; FIN");
            return;
        }
        final Thread t = new Thread(new ResizeTest()::run, "neo-adventure-selftest-resize");
        t.setDaemon(true);
        t.start();
    }

    private static final class ResizeTest {
        private static final int[][] SIZES = {{1400, 800}, {900, 1100}, {1000, 1000}};
        private int good;
        private int bad;

        private void run() {
            try {
                steps();
            } catch (final Throwable e) {
                see(false, "la prueba se ha parado: " + e);
                e.printStackTrace();
            } finally {
                NeoDuelBridge.log("autoprueba resize: " + good + " bien, " + bad + " mal");
                NeoDuelBridge.log("autoprueba resize: FIN");
            }
        }

        private void see(final boolean ok, final String what) {
            if (ok) {
                good++;
            } else {
                bad++;
            }
            NeoDuelBridge.log("autoprueba resize: " + (ok ? "[ok] " : "[MAL] ") + what);
        }

        private void steps() throws InterruptedException {
            // Con un perfil nuevo la portada tarda en salir, y si se cambia de
            // escena antes, el arranque de Forge pone la portada encima.
            if (!waitFor(() -> forge.Forge.getCurrentScene() != null, 120000)) {
                see(false, "la Aventura no llega a su portada");
                return;
            }
            onGdx(() -> forge.Forge.switchScene(forge.adventure.scene.NewGameScene.instance()));
            Thread.sleep(3000);
            onGdx(() -> forge.adventure.scene.NewGameScene.instance().start());
            NeoDuelBridge.log("autoprueba resize: partida nueva, esperando al primer dialogo");
            // Las opciones salen cuando el texto termina de escribirse. Antes,
            // Forge genera el mundo dentro de su TransitionScreen, en el propio
            // Forge.render: el hilo de libGDX no atiende hasta que acaba, y en
            // las maquinas de GitHub eso va lento (ver waitFor).
            if (!waitFor(() -> forge.adventure.stage.MapStage.instance != null
                    && forge.adventure.stage.MapStage.instance.isDialogOnlyInput()
                    && firstOption(forge.adventure.stage.MapStage.instance.getDialog()) != null, 120000)) {
                see(false, "no sale el dialogo de la entrada con sus opciones");
                return;
            }
            for (final int[] size : SIZES) {
                resizeTo(size[0], size[1]);
            }
            click();
        }

        private void resizeTo(final int w, final int h) throws InterruptedException {
            final int before = WindowFollow.fits;
            final String[] old = new String[1];
            onGdx(() -> {
                old[0] = Gdx.graphics.getWidth() + "x" + Gdx.graphics.getHeight();
                final com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics g =
                        (com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics) Gdx.graphics;
                // En Mac la Aventura abre maximizada: sin restaurar, no cambia.
                g.getWindow().restoreWindow();
                g.setWindowedMode(w, h);
            });
            // Reajustada y al tamanyo de AHORA: al restaurar puede pasar por
            // otro tamanyo y reajustarse a ese primero. Dos veces, por si la
            // ventana aun se movia (la animacion de restaurar de macOS).
            final boolean fitted = waitFor(() -> WindowFollow.fits > before && followed(), 5000);
            Thread.sleep(750);
            final boolean still = fitted && waitFor(ResizeTest::followed, 5000);
            final String[] real = new String[1];
            final List<String> problems = new ArrayList<>();
            // Lo que se ve, tambien sin reajustar: "no se reajusta" solo, sin
            // decir si el dialogo se ve o se pulsa, no ayuda a saber que paso.
            onGdx(() -> {
                real[0] = Gdx.graphics.getWidth() + "x" + Gdx.graphics.getHeight();
                problems.addAll(problems());
            });
            // La pantalla o el gestor de ventanas la han dejado como estaba: no
            // hay nada que reajustar, ni bien ni mal.
            if (real[0].equals(old[0])) {
                NeoDuelBridge.log("autoprueba resize: [--] " + w + "x" + h + ": la ventana se queda en "
                        + real[0] + ", se salta");
                return;
            }
            final String name = w + "x" + h + " (ventana " + real[0] + ")";
            if (!still) {
                see(false, name + ": no se reajusta");
            }
            for (final String p : problems) {
                see(false, name + ": " + p);
            }
            if (still && problems.isEmpty()) {
                see(true, name);
            }
        }

        /** En el hilo de libGDX: si lo ultimo reajustado es el tamanyo de la ventana. */
        private static boolean followed() {
            return forge.Forge.getScreenWidth() == Gdx.graphics.getWidth()
                    && forge.Forge.getScreenHeight() == Gdx.graphics.getHeight();
        }

        /** En el hilo de libGDX. */
        private static List<String> problems() {
            final List<String> out = new ArrayList<>();
            final int w = Gdx.graphics.getWidth();
            final int h = Gdx.graphics.getHeight();
            final forge.adventure.stage.GameHUD hud = forge.adventure.stage.GameHUD.instance;
            final com.badlogic.gdx.utils.viewport.Viewport hv = hud.getViewport();
            if (hv.getScreenWidth() != w || hv.getScreenHeight() != h) {
                out.add("el HUD se pinta en " + hv.getScreenWidth() + "x" + hv.getScreenHeight());
            }
            final forge.adventure.stage.MapStage map = forge.adventure.stage.MapStage.instance;
            final com.badlogic.gdx.utils.viewport.Viewport mv = map.getViewport();
            if (mv.getScreenWidth() != w || mv.getScreenHeight() != h) {
                out.add("el mapa se pinta en " + mv.getScreenWidth() + "x" + mv.getScreenHeight());
            }
            final com.badlogic.gdx.scenes.scene2d.ui.Dialog d = map.getDialog();
            if (d.getStage() == null) {
                out.add("el dialogo no esta en pantalla");
                return out;
            }
            // En la pantalla la y va hacia abajo: las esquinas, en cualquier orden.
            final com.badlogic.gdx.math.Vector2 a = d.localToScreenCoordinates(new com.badlogic.gdx.math.Vector2(0, 0));
            final com.badlogic.gdx.math.Vector2 b = d.localToScreenCoordinates(
                    new com.badlogic.gdx.math.Vector2(d.getWidth(), d.getHeight()));
            final float x0 = Math.min(a.x, b.x);
            final float x1 = Math.max(a.x, b.x);
            final float y0 = Math.min(a.y, b.y);
            final float y1 = Math.max(a.y, b.y);
            if (x0 < -1 || y0 < -1 || x1 > w + 1 || y1 > h + 1) {
                out.add("el dialogo se sale de la ventana: de (" + Math.round(x0) + "," + Math.round(y0)
                        + ") a (" + Math.round(x1) + "," + Math.round(y1) + ")");
            }
            final com.github.tommyettinger.textra.TextraButton o = firstOption(d);
            if (o == null) {
                out.add("el dialogo no tiene opciones a la vista");
                return out;
            }
            final com.badlogic.gdx.math.Vector2 c = windowCenter(hud, o);
            final com.badlogic.gdx.math.Vector2 s = hud.screenToStageCoordinates(new com.badlogic.gdx.math.Vector2(c));
            final com.badlogic.gdx.scenes.scene2d.Actor hit = hud.hit(s.x, s.y, true);
            if (hit == null || !hit.isDescendantOf(o)) {
                out.add("el clic en (" + Math.round(c.x) + "," + Math.round(c.y) + ") no cae en '" + o.getText()
                        + "' sino en " + (hit == null ? "nada" : hit.getClass().getSimpleName()));
            }
            return out;
        }

        private void click() throws InterruptedException {
            final String[] before = new String[1];
            final String[] what = new String[1];
            onGdx(() -> {
                final com.badlogic.gdx.scenes.scene2d.ui.Dialog d = forge.adventure.stage.MapStage.instance.getDialog();
                before[0] = text(d);
                final com.github.tommyettinger.textra.TextraButton o = firstOption(d);
                final com.badlogic.gdx.InputProcessor ip = Gdx.input.getInputProcessor();
                if (o == null || ip == null) {
                    return;
                }
                final com.badlogic.gdx.math.Vector2 c = windowCenter(forge.adventure.stage.GameHUD.instance, o);
                final int x = Math.round(c.x);
                final int y = Math.round(c.y);
                what[0] = "'" + o.getText() + "' (" + x + "," + y + ")";
                ip.touchDown(x, y, 0, com.badlogic.gdx.Input.Buttons.LEFT);
                ip.touchUp(x, y, 0, com.badlogic.gdx.Input.Buttons.LEFT);
            });
            if (what[0] == null) {
                see(false, "el clic de verdad: el dialogo de la entrada de la cueva de Forge no tiene opcion"
                        + " o no hay quien reciba los clics");
                return;
            }
            Thread.sleep(2000);
            final String[] after = new String[1];
            onGdx(() -> after[0] = text(forge.adventure.stage.MapStage.instance.getDialog()));
            see(!java.util.Objects.equals(before[0], after[0]), "el clic de verdad en " + what[0]
                    + " pasa del dialogo de la entrada de la cueva de Forge al siguiente: '"
                    + shorten(before[0]) + "' -> '" + shorten(after[0]) + "'");
        }

        private static String text(final com.badlogic.gdx.scenes.scene2d.ui.Dialog d) {
            final com.github.tommyettinger.textra.TypingLabel l = typingLabel(d.getContentTable());
            return l == null ? null : l.getOriginalText().toString();
        }

        private static String shorten(final String s) {
            return s == null ? "sin texto" : s.length() > 40 ? s.substring(0, 40) + "..." : s;
        }
    }

    /**
     * Corre {@code r} en el hilo de libGDX y espera a que acabe (10 s como
     * mucho). Lo que lance alli, se lanza aqui.
     */
    private static void onGdx(final Runnable r) throws InterruptedException {
        if (!onGdx(r, 10000)) {
            throw new IllegalStateException("el hilo de libGDX no responde en 10 s");
        }
    }

    /**
     * Como {@link #onGdx(Runnable)}, pero esperando {@code ms} y diciendo si
     * acabo: false si el hilo de libGDX sigue ocupado (r se correra igual
     * cuando quede libre). Lo que lance {@code r}, se lanza aqui.
     */
    private static boolean onGdx(final Runnable r, final long ms) throws InterruptedException {
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final Throwable[] error = new Throwable[1];
        Gdx.app.postRunnable(() -> {
            try {
                r.run();
            } catch (final Throwable e) {
                error[0] = e;
            } finally {
                done.countDown();
            }
        });
        if (!done.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            return false;
        }
        if (error[0] != null) {
            throw new IllegalStateException(error[0]);
        }
        return true;
    }

    /**
     * Hasta {@code ms}: mira {@code cond} en el hilo de libGDX cada 250 ms.
     *
     * <p>Un hilo de libGDX ocupado es "aun no", no un fallo (29-12-2026,
     * revision): {@code NewGameScene.start} genera el mundo dentro del
     * {@code Forge.render} y lo tiene parado mas de los 10 s de
     * {@link #onGdx(Runnable)}, y la prueba se paraba con un "[MAL] la prueba
     * se ha parado" que no era de la ventana. Se espera lo que quede del plazo.
     */
    private static boolean waitFor(final java.util.function.BooleanSupplier cond, final long ms)
            throws InterruptedException {
        final long end = System.currentTimeMillis() + ms;
        while (true) {
            final boolean[] ok = new boolean[1];
            final long left = Math.max(1, end - System.currentTimeMillis());
            if (onGdx(() -> ok[0] = cond.getAsBoolean(), left) && ok[0]) {
                return true;
            }
            if (System.currentTimeMillis() >= end) {
                return false;
            }
            Thread.sleep(250);
        }
    }

    /** La primera opcion a la vista y que se pueda pulsar de un dialogo del mapa. */
    private static com.github.tommyettinger.textra.TextraButton firstOption(
            final com.badlogic.gdx.scenes.scene2d.ui.Dialog d) {
        if (d == null) {
            return null;
        }
        for (final com.badlogic.gdx.scenes.scene2d.Actor a : d.getButtonTable().getChildren()) {
            if (a instanceof com.github.tommyettinger.textra.TextraButton b && b.isVisible() && !b.isDisabled()) {
                return b;
            }
        }
        return null;
    }

    /** El texto que se escribe solo de un dialogo, aunque vaya dentro de un scroll. */
    private static com.github.tommyettinger.textra.TypingLabel typingLabel(
            final com.badlogic.gdx.scenes.scene2d.Actor a) {
        if (a instanceof com.github.tommyettinger.textra.TypingLabel l) {
            return l;
        }
        if (a instanceof com.badlogic.gdx.scenes.scene2d.Group g) {
            for (final com.badlogic.gdx.scenes.scene2d.Actor child : g.getChildren()) {
                final com.github.tommyettinger.textra.TypingLabel l = typingLabel(child);
                if (l != null) {
                    return l;
                }
            }
        }
        return null;
    }

    /**
     * Donde tiene que verse en la ventana el centro de un actor del HUD, en
     * coordenadas de pantalla (las de los clics: en puntos, y la y hacia
     * abajo). Sale de la VENTANA, no del viewport del HUD.
     *
     * <p>Por que (29-12-2026, revision: con el vigia apagado el clic pasaba
     * igual): antes salia de {@code localToScreenCoordinates}, que usa ese
     * mismo viewport, y {@code hud.hit} y el clic de verdad vuelven a pasar
     * por el. Ida y vuelta por el mismo viewport siempre cuadran, aunque se
     * pinte en 2560x1317 sobre una ventana de 1280x1317.
     *
     * <p>El viewport de {@code GameHUD} es un
     * {@code ScalingViewport(Scaling.stretch, Scene.getUIWidth(), Scene.getUIHeight())}:
     * estirado, su mundo (el lienzo de Forge) llena la ventana entera, sin
     * bandas. Asi que un punto (sx, sy) del lienzo se ve en sx / ancho del
     * lienzo del ancho de la ventana, y lo mismo en alto, con la y dada la
     * vuelta. {@code Gdx.graphics.getWidth()} va en puntos, como los clics
     * (Forge no cambia el HdpiMode, Logical) y como el tamanyo al que
     * reajusta {@link WindowFollow}.
     */
    private static com.badlogic.gdx.math.Vector2 windowCenter(final com.badlogic.gdx.scenes.scene2d.Stage hud,
            final com.badlogic.gdx.scenes.scene2d.Actor a) {
        final com.badlogic.gdx.math.Vector2 s =
                a.localToStageCoordinates(new com.badlogic.gdx.math.Vector2(a.getWidth() / 2, a.getHeight() / 2));
        final com.badlogic.gdx.utils.viewport.Viewport v = hud.getViewport();
        final float w = Gdx.graphics.getWidth();
        final float h = Gdx.graphics.getHeight();
        return new com.badlogic.gdx.math.Vector2(s.x / v.getWorldWidth() * w, h - s.y / v.getWorldHeight() * h);
    }

    private static void duel(final Runnable after) {
        final EnumSet<GameType> variants = EnumSet.of(GameType.Adventure);
        final Deck mine = DeckgenUtil.getRandomColorDeck(false);
        final Deck theirs = DeckgenUtil.getRandomColorDeck(true);
        final RegisteredPlayer human = RegisteredPlayer.forVariants(2, variants, mine, null, false, null, null);
        human.setPlayer(GamePlayerUtil.getGuiPlayer());
        human.setStartingLife(20);
        final RegisteredPlayer ai = RegisteredPlayer.forVariants(2, variants, theirs, null, false, null, null);
        ai.setPlayer(GamePlayerUtil.createAiPlayer("Goblin de prueba"));
        ai.setStartingLife(20);
        final List<RegisteredPlayer> players = new ArrayList<>();
        players.add(ai);
        players.add(human);
        final GameRules rules = new GameRules(GameType.Adventure);
        rules.setGamesPerMatch(1);
        rules.setManaBurn(false);
        rules.setWarnAboutAICards(false);
        final HostedMatch hosted = new HostedMatch();
        NeoDuelBridge.play(hosted, rules, variants, players, human, "Goblin de prueba",
                () -> {
                    // Lo que sostiene el bloque NEOFORGE-2 de DuelScene: al volver,
                    // el juego ya es null (endCurrentGame) pero el match sigue y
                    // sabe quien gano. Si esto dejara de ser cierto, el duelo de la
                    // Aventura volveria a contar como derrota siempre.
                    NeoDuelBridge.log("autoprueba: getGame() = " + hosted.getGame()
                            + " / getMatch() = " + hosted.getMatch()
                            + " / ganador = " + (hosted.getMatch() == null ? "?"
                            : hosted.getMatch().getWinner())
                            + " / gana el humano = " + (hosted.getMatch() != null
                            && human == hosted.getMatch().getWinner()));
                    NeoDuelBridge.log("autoprueba: VUELTA AL ADVENTURE en el hilo "
                            + Thread.currentThread().getName() + ", GuiBase = "
                            + forge.gui.GuiBase.getInterface().getClass().getSimpleName());
                    if (after != null) {
                        after.run();
                    }
                });
    }


    /**
     * El mazo de salida (StarterDeck), sin manos. Primero, por cada color:
     * cuantos comandantes de la lista ofrece y un mazo generado para uno de
     * ellos. Despues crea un mundo nuevo en Commander negro como el boton de
     * "nueva partida", captura la eleccion ({@code snapshot}), elige el primero
     * y dice con que mazo se queda. No guarda partida.
     */
    private static void starter() {
        new Thread(() -> {
            for (final String l : new String[] {"W", "U", "B", "R", "G"}) {
                final forge.card.ColorSet color = forge.card.ColorSet.fromNames(l.toCharArray());
                final List<forge.item.PaperCard> pool = StarterDeck.pool(color);
                final forge.item.PaperCard cmd = pool.get(0);
                final Deck d = StarterDeck.generate(cmd, color);
                NeoDuelBridge.log("autoprueba starter " + l + ": " + pool.size() + " comandantes; "
                        + cmd.getName() + " -> " + (d == null ? "SIN MAZO" : d.getMain().countAll() + " cartas, "
                        + d.getMain().toFlatList().stream().filter(c -> c.getRules().getType().isLand()).count()
                        + " tierras"));
                NeoDuelBridge.log("autoprueba starter " + l + ": otros tres "
                        + StarterDeck.reroll(color, StarterDeck.options(color)) + "; buscar todos "
                        + StarterDeck.search(color, "", false).size() + ", 'vampire' "
                        + StarterDeck.search(color, "vampire", false).size() + ", de cualquier color "
                        + StarterDeck.search(color, "", true).size());
            }
            // Uno multicolor, del buscador con "todos los colores".
            final List<forge.item.PaperCard> multi = StarterDeck.search(
                    forge.card.ColorSet.fromNames("B".toCharArray()), "esper", true);
            if (!multi.isEmpty()) {
                final forge.item.PaperCard m = multi.get(0);
                final Deck d = StarterDeck.generate(m, m.getRules().getColorIdentity());
                NeoDuelBridge.log("autoprueba starter multicolor: " + multi.size() + " 'esper'; " + m.getName()
                        + " -> " + (d == null ? "SIN MAZO" : d.getMain().countAll() + " cartas"));
            }
            Gdx.app.postRunnable(() -> {
                final forge.adventure.data.DifficultyData diff =
                        forge.adventure.util.Config.instance().getConfigData().difficulties[1];
                forge.adventure.world.WorldSave.generateNewWorld("Prueba", true, 0, 0,
                        forge.card.ColorSet.fromNames("B".toCharArray()), diff,
                        forge.adventure.util.AdventureModes.Commander, 0, null, 1234);
                NeoDuelBridge.log("autoprueba starter: mundo nuevo con "
                        + forge.adventure.util.Current.player().getSelectedDeck()
                                .get(forge.deck.DeckSection.Commander).get(0).getName());
            });
            try {
                Thread.sleep(Long.getLong("neo.adventure.snapshotMs", 8000));
                final String size = System.getProperty("neo.adventure.snapshotSize");
                if (size != null) {
                    final String[] wh = size.split("x");
                    javafx.application.Platform.runLater(() -> NeoWindow.resizeForTest(
                            Double.parseDouble(wh[0]), Double.parseDouble(wh[1])));
                    Thread.sleep(3000);
                }
                final String file = System.getProperty("neo.adventure.snapshot");
                javafx.application.Platform.runLater(() -> {
                    try {
                        if (file != null) {
                            forge.neo.Snapshots.writePng(NeoWindow.scene().snapshot(null), new java.io.File(file));
                        }
                        final javafx.scene.Parent root = NeoWindow.scene().getRoot();
                        NeoDuelBridge.log("autoprueba starter: en pantalla " + root.getClass().getSimpleName());
                        if (root instanceof CommanderPickScreen) {
                            ((CommanderPickScreen) root).openSearchForTest();
                        }
                    } catch (final Exception e) {
                        NeoDuelBridge.log("autoprueba starter: " + e);
                    }
                });
                // El buscador de "elegir el mio": su captura, y se elige el
                // primero de la lista (alfabetico: no suele ser de EDHREC).
                Thread.sleep(2500);
                javafx.application.Platform.runLater(() -> {
                    try {
                        if (file != null) {
                            forge.neo.Snapshots.writePng(NeoWindow.scene().snapshot(null),
                                    new java.io.File(file.replace(".png", "-buscar.png")));
                        }
                        final javafx.scene.Parent root = NeoWindow.scene().getRoot();
                        if (root instanceof CommanderPickScreen) {
                            ((CommanderPickScreen) root).pickSearchForTest(0);
                        }
                    } catch (final Exception e) {
                        NeoDuelBridge.log("autoprueba starter: " + e);
                    }
                });
                Thread.sleep(20000);
                final forge.adventure.player.AdventurePlayer p = forge.adventure.util.Current.player();
                final Deck d = p.getSelectedDeck();
                NeoDuelBridge.log("autoprueba starter FINAL: " + d.getName() + " / comandante "
                        + d.get(forge.deck.DeckSection.Commander).get(0).getName()
                        + " / " + d.getMain().countAll() + " cartas / coleccion "
                        + p.getCards().countAll() + " / identidad " + p.getColorIdentity());
            } catch (final Throwable e) {
                NeoDuelBridge.log("autoprueba starter ha fallado: " + e);
                e.printStackTrace();
            }
        }, "neo-adventure-selftest-starter").start();
    }
}
