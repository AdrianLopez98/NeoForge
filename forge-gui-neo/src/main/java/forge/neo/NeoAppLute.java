package forge.neo;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import forge.deck.Deck;
import forge.neo.deck.DeckEditor;
import forge.neo.league.LeagueMatch;
import forge.neo.lute.LuteEvent;
import forge.neo.lute.LuteEvents;
import forge.neo.lute.LuteEvents.Saved;
import forge.neo.lute.LuteSeating;
import forge.neo.lute.LuteSetup;
import forge.neo.lute.LuteText;
import forge.neo.lute.LuteTournament.Match;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.ui.DeckBuilderScreen;
import forge.neo.ui.LeagueShow;
import forge.neo.ui.LuteAnteScreen;
import forge.neo.ui.LuteRoomScreen;
import forge.neo.ui.LuteSetupScreen;
import forge.neo.ui.LuteShow;
import forge.neo.ui.LuteStartScreen;
import forge.neo.ui.LuteTradeScreen;
import forge.neo.ui.TableScreen;
import javafx.application.Platform;

/**
 * L.U.T.E. ({@code forge.neo.lute}) en la ventana: torneos de sellado en los que el mazo
 * cambia de ronda en ronda. El modo y sus reglas son de Zero6288 (PR #32); las pantallas,
 * las de la casa. El flujo es el de {@link NeoAppLeague}: lo lento, en un hilo aparte y
 * uno solo.
 */
final class NeoAppLute {

    private static final int TIMEOUT_SECS = 4 * 3600;

    private final NeoApp app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "neo-lute");
        t.setDaemon(true);
        return t;
    });
    private LuteEvent event;
    private NeoMatchUI.Mode mode = NeoMatchUI.Mode.HUMAN;

    NeoAppLute(final NeoApp app) {
        this.app = app;
    }

    private void root(final javafx.scene.Parent screen) {
        app.scene.setRoot(screen);
        app.applyScale();
    }

    /** {@code job} fuera del hilo de la pantalla, con ella apagada mientras; {@code then}, ya en el. */
    private <T> void work(final Callable<T> job, final Consumer<T> then) {
        final javafx.scene.Parent on = app.scene.getRoot();
        on.setDisable(true);
        app.scene.setCursor(javafx.scene.Cursor.WAIT);
        worker.submit(() -> {
            T got = null;
            try {
                got = job.call();
            } catch (final LuteSetup.NotEnoughCards few) {
                System.err.println("[lute] no dan las expansiones elegidas");
            } catch (final Exception e) {
                System.err.println("[lute] ha fallado: " + e);
                e.printStackTrace();
            }
            final T out = got;
            Platform.runLater(() -> {
                app.scene.setCursor(null);
                on.setDisable(false);
                // Se ha ido a otra parte mientras tanto: no se le saca de ahi.
                if (app.scene.getRoot() == on) {
                    then.accept(out);
                }
            });
        });
    }

    // ------------------------------------------------------------------
    //  Entrar
    // ------------------------------------------------------------------

    void showStart() {
        final LuteEvents mine = LuteEvents.mine();
        work(mine::all, all -> root(new LuteStartScreen(all, new LuteStartScreen.Actions() {
            @Override
            public void open(final Saved s) {
                work(() -> mine.open(s.id()), e -> {
                    if (e == null) {
                        showStart();
                    } else {
                        show(e);
                    }
                });
            }

            @Override
            public void create() {
                showSetup();
            }

            @Override
            public void rename(final Saved s, final String name) {
                mine.rename(s.id(), name);
                showStart();
            }

            @Override
            public void delete(final Saved s) {
                mine.delete(s.id());
                showStart();
            }

            @Override
            public void back() {
                app.showMainMenu();
            }
        })));
    }

    private void showSetup() {
        final LuteSetupScreen[] screen = new LuteSetupScreen[1];
        screen[0] = new LuteSetupScreen(LuteEvents.mine().last(), new LuteSetupScreen.Actions() {
            @Override
            public void start(final LuteSetup setup) {
                work(() -> LuteEvents.mine().create(freeName(setup), setup, System.nanoTime()), e -> {
                    if (e == null) {
                        screen[0].failed();
                        return;
                    }
                    show(e);
                    LuteShow.open(app.scene, NeoText.get(setup.style().shared() ? "lute.open.shared" : "lute.open"),
                            LuteText.sets(e), e.tradeable(), () -> { });
                });
            }

            @Override
            public void back() {
                showStart();
            }
        });
        root(screen[0]);
    }

    /** "Botin 3": el estilo y el primer numero libre. */
    private static String freeName(final LuteSetup setup) {
        final List<String> used = new ArrayList<>();
        LuteEvents.mine().all().forEach(s -> used.add(s.name()));
        for (int i = 1;; i++) {
            final String name = LuteText.style(setup.style()) + " " + i;
            if (!used.contains(name)) {
                return name;
            }
        }
    }

    private LuteRoomScreen show(final LuteEvent e) {
        event = e;
        final LuteRoomScreen screen = new LuteRoomScreen(e, new LuteRoomScreen.Actions() {
            @Override
            public void play() {
                NeoAppLute.this.play();
            }

            @Override
            public void watch(final Match m) {
                NeoAppLute.this.watch(m);
            }

            @Override
            public void simulate(final Match m) {
                work(() -> e.quick(m), n -> after(null, null, n));
            }

            @Override
            public void closeRound() {
                work(e::closeRound, n -> after(null, null, n));
            }

            @Override
            public void toEnd() {
                work(() -> {
                    LuteEvent.News n = null;
                    while (e.step() == LuteEvent.Step.ROUND && e.out()) {
                        n = e.closeRound();
                    }
                    return n;
                }, n -> after(null, null, n));
            }

            @Override
            public void ante() {
                showAnte();
            }

            @Override
            public void next() {
                work(e::next, n -> {
                    if (n != null) {
                        show(n);
                    }
                });
            }

            @Override
            public void editDeck() {
                builder();
            }

            @Override
            public void autoDeck() {
                work(e::autoDeck, ok -> {
                    show(e);
                    if (!Boolean.TRUE.equals(ok)) {
                        LeagueShow.tell(app.scene, NeoText.get("league.decks.auto"), NeoText.get("lute.deck.auto.failed"));
                    }
                });
            }

            @Override
            public void trade() {
                showTrade();
            }

            @Override
            public void rivalDeck(final int id) {
                LeagueShow.deck(app.scene, NeoText.get("league.rival.deck.of", LuteText.name(e, id)),
                        e.session().players().get(id).deck(), app.cardWidth);
            }

            @Override
            public void create() {
                showSetup();
            }

            @Override
            public void back() {
                showStart();
            }
        });
        root(screen);
        return screen;
    }

    /** La sala, con lo que acaba de pasar encima; o a elegir cartas, si toca. */
    private void after(final String title, final String score, final LuteEvent.News news) {
        if (title != null && event.step() == LuteEvent.Step.ANTE) {
            showAnte();
            return;
        }
        show(event);
        LuteShow.news(app.scene, event, title, score, news);
    }

    private void showAnte() {
        root(new LuteAnteScreen(event, new LuteAnteScreen.Actions() {
            @Override
            public void done(final LuteEvent.News news) {
                after(null, null, news);
            }

            @Override
            public void back() {
                show(event);
            }
        }));
    }

    private void showTrade() {
        root(new LuteTradeScreen(event, in -> LuteShow.traded(app.scene, in, () -> {
            if (event.tradesLeft() > 0) {
                showTrade();
            } else {
                show(event);
            }
        }), () -> show(event)));
    }

    /** El editor de siempre, con lo que tienes; ver {@code NeoAppDraft.showDraftDeckBuilder}. */
    private void builder() {
        app.builder = new DeckBuilderScreen(DeckEditor.copyOf(event.editor(), event.deck()), app.cardWidth, () -> {
            app.builder = null;
            show(event);
        });
        root(app.builder);
    }

    // ------------------------------------------------------------------
    //  La mesa
    // ------------------------------------------------------------------

    private interface Played {
        NeoGame.Result play(TableBinder binder) throws Exception;
    }

    private void play() {
        final LuteEvent e = event;
        final Match pairing = e.yours();
        if (pairing == null || !e.ready()) {
            return;
        }
        final int rival = LuteEvent.rivalIn(pairing);
        final String name = LuteText.name(e, rival);
        final Deck mine = new Deck(e.deck());
        final Deck theirs = new Deck(e.session().players().get(rival).deck());
        final boolean three = e.bestOfThree();
        final LuteSeating seats = new LuteSeating(e.session(), rival);
        table(binder -> NeoGame.play(mine, 1, mode, TIMEOUT_SECS, false, binder, e.session().aiProfile(rival),
                NeoSettings.autoPayMana(), NeoFormat.SELLADO, List.of(theirs), three ? 3 : 1, seats, NeoMatchUI.Ending.LUTE),
                e::concede, result -> {
                    // Null: lo ha roto el motor, no tu. Se puede volver a jugar.
                    final LeagueMatch m = result == null ? null : LeagueMatch.of(result, name, three);
                    final LuteEvent.News n = m == null ? null : e.finish(m, seats.played(mine, theirs));
                    if (n == null) {
                        show(e);
                        return;
                    }
                    after(NeoText.get(m.won ? "league.result.won" : m.drawn ? "league.result.drawn" : "league.result.lost"),
                            NeoText.get("league.result.score", name, m.yourGames, m.theirGames), n);
                });
    }

    private void watch(final Match m) {
        final LuteEvent e = event;
        final String first = LuteText.name(e, m.first());
        final String second = LuteText.name(e, m.second());
        final List<Deck> decks = List.of(new Deck(e.session().players().get(m.first()).deck()),
                new Deck(e.session().players().get(m.second()).deck()));
        table(binder -> {
            binder.setWatchEnd(true);
            binder.setStrangers(true);
            return NeoGame.play(decks.get(0), 1, NeoMatchUI.Mode.OBSERVE, TIMEOUT_SECS, false, binder, "", true,
                    NeoFormat.SELLADO, decks, e.bestOfThree() ? 3 : 1, new LuteSeating(e.session(), m.first(), m.second()),
                    NeoMatchUI.Ending.LUTE);
        }, () -> e.quick(m), result -> {
            LuteEvent.News n = null;
            if (result != null && result.completed && result.matchWinner != null) {
                n = e.watched(m, result.gamesWon.getOrDefault(first, 0), result.gamesWon.getOrDefault(second, 0));
            } else if (result != null) {
                // Se ha salido a la mitad: acaba como habria acabado sin mirar.
                n = e.quick(m);
            }
            after(null, null, n);
        });
    }

    /** Una partida en la mesa: ver {@code NeoAppLeague.table}. */
    private void table(final Played what, final Runnable left, final Consumer<NeoGame.Result> then) {
        app.table = new TableScreen(app.cardWidth, app.sideWidth);
        app.table.getDetailPanel().setTextZoom(NeoSettings.getDouble(NeoSettings.TEXT_ZOOM, 1.15));
        app.showTable();
        final TableBinder binder = new TableBinder(app.table);
        app.binder = binder;
        // "Reiniciar" seria repetir gratis un partido que va mal.
        app.noRestartFor = binder;
        app.table.setPrompt(NeoText.get("app.preparingDuel"));
        binder.setOnAbandoned(why -> {
            if (why == TableBinder.Abandon.QUIT) {
                left.run();
            }
        });
        final Thread engine = new Thread(() -> {
            NeoGame.Result result = null;
            try {
                result = what.play(binder);
            } catch (final Exception e) {
                System.err.println("[lute] el partido ha fallado: " + e);
                e.printStackTrace();
            }
            final NeoGame.Result got = result;
            Platform.runLater(() -> {
                if (app.noRestartFor == binder) {
                    app.noRestartFor = null;
                }
                if (app.abandonedBinder == binder) {
                    app.abandonedBinder = null;
                    return;
                }
                app.binder = null;
                then.accept(got);
            });
        }, "Game-neo-lute");
        engine.setDaemon(true);
        engine.start();
    }

    // ------------------------------------------------------------------
    //  Capturas
    // ------------------------------------------------------------------

    private static void soon(final Runnable then) {
        final javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
        wait.setOnFinished(e -> then.run());
        wait.play();
    }

    /**
     * Solo capturas y pruebas: {@code --lute} con
     * {@code -Dneo.lute=start|setup|more|room|round2|ante|trade|open|won|over|editor|play|watch},
     * {@code -Dneo.lute.style=LOOT} y {@code -Dneo.lute.players=8} (y {@code -Dneo.dataDir}: crea
     * un torneo de verdad).
     */
    void showMock() {
        final String what = System.getProperty("neo.lute", "start");
        if ("setup".equals(what) || "more".equals(what)) {
            showSetup();
            if ("more".equals(what)) {
                LuteShow.moreOptions(app.scene);
            }
            return;
        }
        try {
            event = forge.neo.lute.LuteMock.create(what);
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        switch (what) {
            case "start" -> showStart();
            case "ante" -> showAnte();
            case "trade" -> showTrade();
            case "editor" -> builder();
            case "open" -> {
                show(event);
                soon(() -> LuteShow.open(app.scene, NeoText.get("lute.open"), LuteText.sets(event), event.tradeable(), () -> { }));
            }
            case "won" -> {
                show(event);
                soon(() -> LuteShow.news(app.scene, event, NeoText.get("league.result.won"),
                        NeoText.get("league.result.score", LuteText.name(event, 1), 2, 1), forge.neo.lute.LuteMock.last(event)));
            }
            case "play" -> {
                mode = NeoMatchUI.Mode.AUTO_PLAY;
                show(event);
                play();
            }
            case "watch" -> {
                show(event);
                watch(event.others().get(0));
            }
            default -> show(event);
        }
    }
}
