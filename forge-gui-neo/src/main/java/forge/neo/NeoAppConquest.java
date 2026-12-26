package forge.neo;

import forge.neo.conquest.ConquestDeckContext;
import forge.neo.conquest.ConquestFight;
import forge.neo.conquest.ConquestMapView;
import forge.neo.conquest.ConquestNeoTable;
import forge.neo.conquest.ConquestSession;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.ui.ConfirmDialog;
import forge.neo.ui.ConquestAetherScreen;
import forge.neo.ui.ConquestCardsScreen;
import forge.neo.ui.ConquestHomeScreen;
import forge.neo.ui.ConquestMapScreen;
import forge.neo.ui.ConquestNewScreen;
import forge.neo.ui.ConquestPartyScreen;
import forge.neo.ui.ConquestPlanesScreen;
import forge.neo.ui.ConquestRewards;
import forge.neo.ui.ConquestStatsDialog;
import forge.neo.ui.RogueScreen;
import forge.neo.ui.TableScreen;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;

/**
 * El router de Planar Conquest: que pantalla esta puesta y en que hilo corre cada
 * cosa. Como {@code NeoAppRogue}: los campos del modo viven aqui y no en
 * {@link NeoApp}.
 *
 * <p><b>Todo lo que toca la conquista va por {@link #work}</b>, un hilo propio y
 * uno solo. Los planos de Forge se cargan la primera vez que se piden, sin proteger
 * de dos hilos a la vez, y recorrerlos enteros cuesta cerca de un segundo: en el
 * hilo de la pantalla se notaria y desde dos se romperia. A las pantallas les llega
 * una foto ({@link ConquestMapView}), nunca el modelo.
 */
final class NeoAppConquest {

    private final NeoApp app;
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "conquest");
        t.setDaemon(true);
        return t;
    });

    private volatile boolean running;
    /** El hilo que espera a que acabe una batalla (para soltarlo si el motor revienta). */
    private volatile Thread duelThread;

    NeoAppConquest(final NeoApp app) {
        this.app = app;
    }

    // ------------------------------------------------------------------
    // Entrar
    // ------------------------------------------------------------------

    void showConquest() {
        app.scene.setRoot(new RogueScreen());
        app.applyScale();
        if (Boolean.getBoolean("neo.conquest.autoStart")) {
            act(() -> {
                ConquestSession.testStart("neo mock", System.getProperty("neo.conquest.plane", "Alara"),
                        Integer.getInteger("neo.conquest.won", 0), System.getProperty("neo.conquest.variant"));
                return ConquestSession.map();
            }, map -> {
                showMap(map, null);
                mock();
            });
        } else {
            home();
        }
    }

    /** La lista de conquistas; sin ninguna, directo a empezar una. */
    private void home() {
        act(ConquestSession::saves, saves -> {
            if (saves.isEmpty()) {
                create(true);
                return;
            }
            app.scene.setRoot(new ConquestHomeScreen(saves, new ConquestHomeScreen.Actions() {
                @Override
                public void open(final String name) {
                    act(() -> ConquestSession.open(name) ? ConquestSession.map() : null, map -> {
                        if (map != null) {
                            showMap(map, null);
                        } else {
                            message(NeoText.get("menu.conquest"), NeoText.get("conquest.unreadable"));
                        }
                    });
                }

                @Override
                public void create() {
                    NeoAppConquest.this.create(false);
                }

                @Override
                public void rename(final String name, final String to) {
                    act(() -> java.util.Optional.ofNullable(ConquestSession.rename(name, to)), why -> {
                        if (why.isPresent()) {
                            message(NeoText.get("menu.conquest"), why.get());
                        } else {
                            home();
                        }
                    });
                }

                @Override
                public void delete(final String name) {
                    act(() -> {
                        ConquestSession.delete(name);
                        return Boolean.TRUE;
                    }, x -> home());
                }

                @Override
                public void back() {
                    app.showMainMenu();
                }
            }));
            app.applyScale();
        });
    }

    private void create(final boolean first) {
        load(() -> new Start(ConquestSession.startPlanes(), ConquestSession.freeName(NeoText.get("conquest.new.defaultName"))),
                start -> {
            final ConquestNewScreen screen = new ConquestNewScreen(start.planes(), start.name(), this::load,
                    new ConquestNewScreen.Actions() {
                @Override
                public void create(final String name, final String plane, final forge.item.PaperCard commander,
                                   final forge.item.PaperCard walker, final Consumer<String> failed) {
                    act(() -> java.util.Optional.ofNullable(ConquestSession.create(name, plane, commander, walker)), why -> {
                        if (why.isPresent()) {
                            failed.accept(why.get());
                        } else {
                            backToMap();
                        }
                    });
                }

                @Override
                public void back() {
                    if (first) {
                        app.showMainMenu();
                    } else {
                        home();
                    }
                }
            });
            app.scene.setRoot(screen);
            app.applyScale();
            final int step = Integer.getInteger("neo.conquest.newStep", 0);
            if (step > 0) {
                screen.test(step); // solo capturas
            }
            if (Boolean.getBoolean("neo.conquest.newRandom")) { // solo capturas: "Al azar" a los 8 segundos
                final var later = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(8));
                later.setOnFinished(e -> screen.rollNow());
                later.play();
            }
        });
    }

    private record Start(List<ConquestSession.Plane> planes, String name) {
    }

    /**
     * Solo capturas (SIEMPRE con -Dneo.dataDir y -Dneo.conquest.autoStart):
     * -Dneo.conquest.mock=fight|deck|party|walkers|cards|exile|aether|pull|planes|stats|home|tour
     * abre esa pantalla; =wheel:BOOSTER (o SHARDS, CHAOS...) la rueda, y =region el
     * comandante de una region.
     */
    private void mock() {
        final String what = System.getProperty("neo.conquest.mock", "");
        if (shown() instanceof ConquestMapScreen map) {
            switch (what.contains(":") ? what.substring(0, what.indexOf(':')) : what) {
                case "fight" -> fight(false);
                case "deck" -> editDeck(map.view().lead().card().getName(), this::backToMap);
                case "party", "walkers" -> party();
                case "cards", "exile" -> cards();
                case "aether", "pull" -> aether();
                case "planes" -> planes();
                case "stats" -> stats();
                case "home" -> home();
                case "tour" -> new forge.neo.ui.ConquestTour(app.scene, () -> load(() -> {
                    ConquestSession.testEmblems(20);
                    return Boolean.TRUE;
                }, x -> { })).run();
                case "wheel", "region" -> act(() -> ConquestFight.testWin("region".equals(what) ? "SHARDS"
                        : what.substring(what.indexOf(':') + 1), "region".equals(what)), r -> rewards(r, map));
                default -> { }
            }
        }
    }

    // ------------------------------------------------------------------
    // El mapa
    // ------------------------------------------------------------------

    private void showMap(final ConquestMapView view, final ConquestMapView before) {
        app.scene.setRoot(new ConquestMapScreen(view, before, new ConquestMapScreen.Actions() {
            @Override
            public void go(final ConquestMapView.Place place) {
                act(() -> {
                    final List<ConquestMapView.Place> path = ConquestSession.walkTo(place);
                    return path == null ? null : new Walk(ConquestSession.map(), path);
                }, w -> {
                    if (w != null && shown() instanceof ConquestMapScreen map) {
                        map.walked(w.now(), w.path());
                    }
                });
            }

            @Override
            public void fight() {
                NeoAppConquest.this.fight(false);
            }

            @Override
            public void deck() {
                editDeck(current().lead().card().getName(), NeoAppConquest.this::backToMap);
            }

            @Override
            public void party() {
                NeoAppConquest.this.party();
            }

            @Override
            public void cards() {
                NeoAppConquest.this.cards();
            }

            @Override
            public void aether() {
                NeoAppConquest.this.aether();
            }

            @Override
            public void planes() {
                NeoAppConquest.this.planes();
            }

            @Override
            public void stats() {
                NeoAppConquest.this.stats();
            }

            @Override
            public void back() {
                home();
            }
        }));
        app.applyScale();
    }

    private ConquestMapView current() {
        return ((ConquestMapScreen) shown()).view();
    }

    private void backToMap() {
        act(ConquestSession::map, map -> showMap(map, null));
    }

    private record Walk(ConquestMapView now, List<ConquestMapView.Place> path) {
    }

    private void editDeck(final String commander, final Runnable back) {
        act(() -> new ConquestDeckContext(commander), context -> {
            app.scene.setRoot(new forge.neo.ui.DeckBuilderScreen(
                    forge.neo.deck.DeckEditor.copyOf(context, context.deck()), app.cardWidth, () -> act(() -> {
                        context.done();
                        return Boolean.TRUE;
                    }, x -> back.run())));
            app.applyScale();
        });
    }

    private void party() {
        load(ConquestPartyScreen.Party::read, party -> {
            final ConquestPartyScreen screen = new ConquestPartyScreen(party, this::load, new ConquestPartyScreen.Actions() {
                @Override
                public void deck(final String commander) {
                    editDeck(commander, NeoAppConquest.this::party);
                }

                @Override
                public void back() {
                    backToMap();
                }
            });
            app.scene.setRoot(screen);
            app.applyScale();
            if ("walkers".equals(System.getProperty("neo.conquest.mock"))) {
                screen.testWalkers();
            }
        });
    }

    private void cards() {
        load(() -> ConquestCardsScreen.Cards.read(false), cards -> {
            final ConquestCardsScreen screen = new ConquestCardsScreen(cards, this::load, () -> act(() -> {
                // Al salir, lo nuevo deja de serlo (lo mismo que hace Forge).
                ConquestSession.seen();
                return ConquestSession.map();
            }, map -> showMap(map, null)));
            app.scene.setRoot(screen);
            app.applyScale();
            if ("exile".equals(System.getProperty("neo.conquest.mock"))) {
                screen.testPick(3);
            }
        });
    }

    private void aether() {
        load(() -> new Object[] {ConquestSession.aether(ConquestSession.startFilter()), ConquestSession.map()}, got -> {
            final ConquestMapView map = (ConquestMapView) got[1];
            final ConquestAetherScreen screen = new ConquestAetherScreen((ConquestSession.Aether) got[0], map.plane(),
                    map.emblems(), this::load, this::backToMap);
            app.scene.setRoot(screen);
            app.applyScale();
            if ("pull".equals(System.getProperty("neo.conquest.mock"))) {
                screen.testPull();
            }
        });
    }

    private void planes() {
        load(() -> new Object[] {ConquestSession.planes(), ConquestSession.unlockCost(), ConquestSession.map()}, got -> {
            final ConquestMapView map = (ConquestMapView) got[2];
            @SuppressWarnings("unchecked")
            final List<ConquestSession.Plane> all = (List<ConquestSession.Plane>) got[0];
            app.scene.setRoot(new ConquestPlanesScreen(all, (Integer) got[1], map.shards(), map.emblems(),
                    name -> act(() -> java.util.Optional.ofNullable(ConquestSession.planeswalk(name)), why -> {
                        if (why.isPresent()) {
                            message(NeoText.get("conquest.door.planes"), why.get());
                        } else {
                            backToMap();
                        }
                    }), this::backToMap));
            app.applyScale();
        });
    }

    private void stats() {
        act(() -> {
            final String plane = ConquestSession.map().plane();
            return new Stats(plane, ConquestSession.stats(plane), ConquestSession.stats(null));
        }, s -> {
            if (shown() instanceof RogueScreen rs) {
                rs.consult().setOnBackgroundClick(() -> rs.consult().hide());
                rs.consult().show(new ConquestStatsDialog(s.plane(), s.here(), s.all(), () -> rs.consult().hide()));
            }
        });
    }

    private record Stats(String plane, forge.gamemodes.planarconquest.ConquestData.Stats here,
                         forge.gamemodes.planarconquest.ConquestData.Stats all) {
    }

    // ------------------------------------------------------------------
    // Luchar
    // ------------------------------------------------------------------

    /** @param chaos la batalla del caos que ha tocado en la rueda, en vez de la casilla */
    private void fight(final boolean chaos) {
        act(() -> {
            final ConquestMapView before = ConquestSession.map();
            final ConquestFight battle = chaos ? ConquestFight.chaos() : ConquestFight.here();
            return battle == null ? null : new Fought(before, battle.play(new ConquestNeoTable(this::openTable,
                    this::closeTable, NeoMatchUI.Mode.HUMAN)), ConquestSession.map());
        }, f -> {
            if (f == null) {
                return;
            }
            showMap(f.now(), f.before());
            if (f.result().ending() == ConquestFight.Ending.BROKEN) {
                message(NeoText.get("conquest.broken.title"), NeoText.get("conquest.broken"));
            } else if (f.result().ending() == ConquestFight.Ending.WON && shown() instanceof ConquestMapScreen map) {
                rewards(f.result(), map);
            }
        });
    }

    /** Los premios, encima del mapa. Ya estan dados y guardados: esto solo los ensenya. */
    private void rewards(final ConquestFight.Result result, final ConquestMapScreen map) {
        map.setBusy(true);
        // Un momento para ver en el mapa lo que se ha conquistado, antes de taparlo.
        final javafx.animation.PauseTransition wait =
                new javafx.animation.PauseTransition(javafx.util.Duration.millis(result.firstWin() ? 900 : 200));
        wait.setOnFinished(e -> ConquestRewards.show(map.dialogs(), result, () -> map.setBusy(false), () -> fight(true)));
        wait.play();
        if (System.getProperty("neo.conquest.mock", "").startsWith("wheel")) {
            // -Dneo.conquest.press=N: N veces el boton (girar, seguir...), una cada segundo y medio.
            final javafx.animation.Timeline press = new javafx.animation.Timeline(new javafx.animation.KeyFrame(
                    javafx.util.Duration.millis(1500), e -> ConquestRewards.testPress(map.dialogs())));
            press.setCycleCount(Integer.getInteger("neo.conquest.press", 1));
            press.play();
        }
    }

    private record Fought(ConquestMapView before, ConquestFight.Result result, ConquestMapView now) {
    }

    private TableBinder openTable() {
        duelThread = Thread.currentThread();
        return onFx(() -> {
            app.table = new TableScreen(app.cardWidth, app.sideWidth);
            app.table.getDetailPanel().setTextZoom(NeoSettings.getDouble(NeoSettings.TEXT_ZOOM, 1.15));
            app.showTable();
            final TableBinder binder = new TableBinder(app.table);
            app.binder = binder;
            // "Reiniciar" montaria otra partida por fuera del modo, sin contar.
            app.noRestartFor = binder;
            app.table.setPrompt(NeoText.get("app.preparingDuel"));
            // Si el MOTOR revienta la partida no acaba nunca: se suelta el hilo que
            // espera, y ConquestFight la trata como rota (no cuenta).
            binder.setOnAbandoned(why -> {
                final Thread t = duelThread;
                if (why == TableBinder.Abandon.CRASH && t != null) {
                    t.interrupt();
                }
            });
            return binder;
        });
    }

    private void closeTable() {
        duelThread = null;
        onFx(() -> {
            app.binder = null;
            app.scene.setRoot(new RogueScreen());
            app.applyScale();
            return Boolean.TRUE;
        });
    }

    // ------------------------------------------------------------------
    // Hilos
    // ------------------------------------------------------------------

    /**
     * La pantalla del modo que hay puesta, AUNQUE este debajo de una carta ampliada
     * ({@code CardZoom} envuelve la raiz mientras esta abierta).
     */
    private javafx.scene.Parent shown() {
        final javafx.scene.Parent root = app.scene == null ? null : app.scene.getRoot();
        if (root instanceof javafx.scene.layout.StackPane layer && !(root instanceof RogueScreen)
                && !layer.getChildren().isEmpty() && layer.getChildren().get(0) instanceof RogueScreen inner) {
            return inner;
        }
        return root;
    }

    /** Corre {@code job} en el hilo del modo y luego {@code then} en el de JavaFX. Uno cada vez. */
    private <T> void act(final Callable<T> job, final Consumer<T> then) {
        if (running) {
            return; // un doble clic no lanza dos batallas
        }
        running = true;
        if (shown() instanceof ConquestMapScreen map) {
            map.setBusy(true);
        }
        work.submit(() -> {
            T result = null;
            Throwable failure = null;
            try {
                result = job.call();
            } catch (final Throwable t) {
                failure = t;
                System.err.println("[conquest] ha fallado una accion del modo: " + t);
                t.printStackTrace();
            }
            final T got = result;
            final Throwable failed = failure;
            Platform.runLater(() -> {
                running = false;
                if (shown() instanceof ConquestMapScreen map) {
                    map.setBusy(false);
                }
                if (failed != null) {
                    message(NeoText.get("conquest.broken.title"), String.valueOf(failed));
                    return;
                }
                then.accept(got);
            });
        });
    }

    /**
     * Lo que solo LEE (o cambia algo pequenyo sin salir de la pantalla): en fila, sin
     * el candado de {@link #act}. Con el, elegir deprisa dos veces dejaba la segunda
     * sin contestar.
     */
    private <T> void load(final Callable<T> job, final Consumer<T> then) {
        work.submit(() -> {
            try {
                final T got = job.call();
                Platform.runLater(() -> then.accept(got));
            } catch (final Throwable t) {
                System.err.println("[conquest] no se ha podido leer: " + t);
                t.printStackTrace();
                Platform.runLater(() -> message(NeoText.get("conquest.broken.title"), String.valueOf(t)));
            }
        });
    }

    private static <T> T onFx(final Supplier<T> job) {
        if (Platform.isFxApplicationThread()) {
            return job.get();
        }
        final CompletableFuture<T> f = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                f.complete(job.get());
            } catch (final Throwable t) {
                f.completeExceptionally(t);
            }
        });
        try {
            return f.get();
        } catch (final Exception e) {
            System.err.println("[conquest] " + e);
            return null;
        }
    }

    private void message(final String title, final String text) {
        if (shown() instanceof RogueScreen rs) {
            rs.dialogs().show(new ConfirmDialog(title, text, List.of(NeoText.get("rogue.ok")), 0,
                    i -> rs.dialogs().hide()));
        }
    }
}
