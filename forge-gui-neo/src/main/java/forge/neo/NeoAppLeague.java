package forge.neo;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.ascent.AscentPool;
import forge.neo.deck.DeckEditor;
import forge.neo.league.League;
import forge.neo.league.LeagueDeckContext;
import forge.neo.league.LeagueMatch;
import forge.neo.league.LeagueMission;
import forge.neo.league.LeagueRival;
import forge.neo.league.LeagueSeason.Fixture;
import forge.neo.league.LeagueSeating;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.ui.DeckBuilderScreen;
import forge.neo.ui.LeagueCraftScreen;
import forge.neo.ui.LeagueHomeScreen;
import forge.neo.ui.LeaguePacksScreen;
import forge.neo.ui.LeagueSeasonScreen;
import forge.neo.ui.LeagueSetupScreen;
import forge.neo.ui.LeagueShow;
import forge.neo.ui.LeagueStartScreen;
import forge.neo.ui.TableScreen;
import javafx.application.Platform;

/**
 * La Liga ({@code forge.neo.league}) en la ventana: de que pantalla se pasa a cual, y
 * los dos partidos que se juegan en la mesa, el tuyo y el de otros que se mira.
 *
 * <p>Montar mazos y abrir sobres va en su propio hilo ({@link #work}): uno solo, asi
 * que nunca hay dos cosas tocando la misma liga a la vez.
 */
final class NeoAppLeague {

    private static final int TIMEOUT_SECS = 4 * 3600;

    private final NeoApp app;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        final Thread t = new Thread(r, "neo-league");
        t.setDaemon(true);
        return t;
    });
    private League league;
    /** La ultima expansion que se abrio: lo normal es seguir con ella. */
    private CardEdition lastSet;
    private NeoMatchUI.Mode mode = NeoMatchUI.Mode.HUMAN;

    NeoAppLeague(final NeoApp app) {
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
            } catch (final Exception e) {
                System.err.println("[liga] ha fallado: " + e);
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
        root(new LeagueStartScreen(League.all(), l -> {
            if (l == null) {
                showStart();
            } else {
                show(l);
            }
        }, () -> showSetup(false), app::showMainMenu));
    }

    private void showSetup(final boolean commander) {
        root(new LeagueSetupScreen(new LeagueSetupScreen.Actions() {
            @Override
            public void start(final AscentPool pool, final boolean bestOfThree, final PaperCard cmd) {
                work(() -> League.create(pool, bestOfThree, cmd), l -> {
                    if (l == null) {
                        LeagueShow.tell(app.scene, NeoText.get("league.setup.title"), NeoText.get("league.setup.failed"));
                    } else {
                        show(l);
                    }
                });
            }

            @Override
            public void back() {
                showStart();
            }
        }, commander));
    }

    private LeagueHomeScreen show(final League l) {
        league = l;
        final LeagueHomeScreen screen = new LeagueHomeScreen(l, new LeagueHomeScreen.Actions() {
            @Override
            public void play() {
                NeoAppLeague.this.play();
            }

            @Override
            public void watch(final Fixture f) {
                NeoAppLeague.this.watch(f);
            }

            @Override
            public void simulate(final Fixture f) {
                l.simulate(f);
                show(l);
            }

            @Override
            public void closeDay() {
                work(l::closeDay, done -> {
                    if (l.step() == League.Step.SEASON_OVER) {
                        showSeasonEnd();
                    } else {
                        show(l);
                    }
                    celebrate(done);
                });
            }

            @Override
            public void seasonEnd() {
                showSeasonEnd();
            }

            @Override
            public void editDeck() {
                showDecks();
            }

            @Override
            public void packs() {
                showPacks();
            }

            @Override
            public void craft() {
                showCraft();
            }

            @Override
            public void rival(final LeagueRival r) {
                LeagueShow.rival(app.scene, l, r, () -> work(() -> l.deckOf(r),
                        d -> LeagueShow.deck(app.scene, NeoText.get("league.rival.deck.of", r.name()), d, app.cardWidth)));
            }

            @Override
            public void swap(final LeagueMission m) {
                l.swap(m);
                show(l);
            }

            @Override
            public void back() {
                showStart();
            }
        });
        root(screen);
        return screen;
    }

    /** Las misiones que se acaban de cumplir, si las hay. */
    private void celebrate(final List<LeagueMission> done) {
        if (done != null && !done.isEmpty()) {
            LeagueShow.missions(app.scene, done);
        }
    }

    private void showSeasonEnd() {
        final LeagueSeasonScreen[] screen = new LeagueSeasonScreen[1];
        screen[0] = new LeagueSeasonScreen(league, () -> screen[0].askRotation(league, out -> {
            // Sus sobres, ya elegidos: es lo que se va a mirar.
            final CardEdition fresh = league.nextSet();
            lastSet = fresh == null ? lastSet : fresh;
            league.nextSeason(out);
            if (lastSet != null && league.retired().contains(lastSet.getCode())) {
                lastSet = null;
            }
            show(league);
        }), () -> show(league));
        root(screen[0]);
    }

    // ------------------------------------------------------------------
    //  Las cartas
    // ------------------------------------------------------------------

    private LeaguePacksScreen showPacks() {
        final LeaguePacksScreen screen = new LeaguePacksScreen(league, lastSet, new LeaguePacksScreen.Actions() {
            @Override
            public void open(final CardEdition e, final int howMany) {
                lastSet = e;
                work(() -> league.open(e, howMany), got -> {
                    if (got != null && !got.cards().isEmpty()) {
                        LeagueShow.opened(app.scene, got, e, () -> {
                            showPacks();
                            celebrate(got.missions());
                        });
                    }
                });
            }

            @Override
            public void buy(final int howMany) {
                league.buyPacks(howMany);
                showPacks();
            }

            @Override
            public void craft() {
                showCraft();
            }

            @Override
            public void back() {
                show(league);
            }
        });
        root(screen);
        return screen;
    }

    private LeagueCraftScreen showCraft() {
        final LeagueCraftScreen screen = new LeagueCraftScreen(league, () -> show(league), this::celebrate);
        root(screen);
        return screen;
    }

    private void showDecks() {
        LeagueShow.decks(app.scene, league, new LeagueShow.DeckActions() {
            @Override
            public void use(final Deck d) {
                league.setDeck(d.getName());
                show(league);
            }

            @Override
            public void edit(final Deck d) {
                builder(DeckEditor.copyOf(new LeagueDeckContext(league), d));
            }

            @Override
            public void create() {
                builder(DeckEditor.createNew(new LeagueDeckContext(league), freeName()));
            }

            @Override
            public void auto() {
                work(league::autoDeck, ok -> {
                    show(league);
                    if (!Boolean.TRUE.equals(ok)) {
                        LeagueShow.tell(app.scene, NeoText.get("league.decks.auto"), NeoText.get("league.decks.auto.failed"));
                    }
                });
            }

            @Override
            public void delete(final Deck d) {
                league.decks().delete(d.getName());
                show(league);
                showDecks();
            }
        });
    }

    private String freeName() {
        final String base = NeoText.get("deck.myDeck");
        String name = base;
        for (int i = 2; league.decks().contains(name); i++) {
            name = base + " " + i;
        }
        return name;
    }

    private void builder(final DeckEditor editor) {
        app.builder = new DeckBuilderScreen(editor, app.cardWidth, () -> {
            app.builder = null;
            // Lo que se acaba de guardar es con lo que se quiere jugar.
            if (league.decks().contains(editor.getName())) {
                league.setDeck(editor.getName());
            }
            show(league);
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
        final LeagueRival r = league.opponent();
        if (r == null) {
            return;
        }
        final Deck mine = league.deck();
        final boolean three = league.bestOfThree(league.myMatch());
        work(() -> league.deckOf(r), theirs -> {
            if (theirs == null || mine == null) {
                return;
            }
            table(binder -> NeoGame.play(mine, 1, mode, TIMEOUT_SECS, false, binder, league.aiProfileOf(r),
                    NeoSettings.autoPayMana(), league.format(), List.of(theirs), three ? 3 : 1,
                    new LeagueSeating(league, r), NeoMatchUI.Ending.LEAGUE),
                    () -> league.finish(LeagueMatch.lost(0, three), mine), result -> {
                        // Null: lo ha roto el motor, no tu. Se puede volver a jugar.
                        final LeagueMatch m = result == null ? null : LeagueMatch.of(result, r.name(), three);
                        final League.Payout p = m == null ? null : league.finish(m, mine);
                        show(league);
                        if (p != null) {
                            LeagueShow.result(app.scene, m, r.name(), p);
                        }
                    });
        });
    }

    private void watch(final Fixture f) {
        final LeagueRival home = league.rival(f.home());
        final LeagueRival away = league.rival(f.away());
        work(() -> List.of(league.deckOf(home), league.deckOf(away)), decks -> {
            if (decks == null) {
                return;
            }
            table(binder -> {
                binder.setWatchEnd(true);
                binder.setStrangers(true);
                return NeoGame.play(decks.get(0), 1, NeoMatchUI.Mode.OBSERVE, TIMEOUT_SECS, false, binder, "", true,
                        league.format(), decks, league.bestOfThree(f) ? 3 : 1, new LeagueSeating(league, home, away),
                        NeoMatchUI.Ending.LEAGUE);
            }, () -> league.simulate(f), result -> {
                List<LeagueMission> done = List.of();
                if (result != null && result.completed && result.matchWinner != null) {
                    done = league.watched(f, result.gamesWon.getOrDefault(home.name(), 0),
                            result.gamesWon.getOrDefault(away.name(), 0));
                } else if (result != null) {
                    // Se ha salido a la mitad: acaba como habria acabado sin mirar, y
                    // asi no se puede volver a sortear hasta que gane el que conviene.
                    league.simulate(f);
                }
                show(league);
                celebrate(done);
            });
        });
    }

    /**
     * Una partida en la mesa. {@code then} recibe el resultado, o null si la ha roto el
     * motor; {@code left}, si se sale y el motor no cierra a tiempo (entonces no hay
     * resultado, y el jugador ya esta en el menu).
     */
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
                System.err.println("[liga] el partido ha fallado: " + e);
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
        }, "Game-neo-league");
        engine.setDaemon(true);
        engine.start();
    }

    // ------------------------------------------------------------------
    //  Capturas
    // ------------------------------------------------------------------

    /** Con la ventana ya a su tamano: un dialogo mide la escena al abrirse. */
    private static void soon(final Runnable then) {
        final javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(3));
        wait.setOnFinished(e -> then.run());
        wait.play();
    }

    /**
     * Solo capturas y pruebas: {@code --league} con
     * {@code -Dneo.league=start|setup|commander|home|dayover|packs|open|craft|decks|rival|end|play|watch}
     * (y {@code -Dneo.dataDir}: crea una liga de verdad).
     */
    void showMock() {
        final String what = System.getProperty("neo.league", "start");
        switch (what) {
            case "setup":
            case "commander":
                showSetup("commander".equals(what));
                return;
            default:
                break;
        }
        league = forge.neo.league.LeagueMock.create(what);
        lastSet = league.boosterSets().get(0);
        switch (what) {
            case "start":
                showStart();
                break;
            case "packs":
                showPacks();
                if (System.getProperty("neo.league.find") != null) {
                    soon(() -> ((javafx.scene.control.TextField) app.scene.getRoot().lookup("#league-find"))
                            .setText(System.getProperty("neo.league.find")));
                }
                break;
            case "peek":
                showPacks();
                soon(() -> ((LeaguePacksScreen) app.scene.getRoot()).peek());
                break;
            case "open":
                final League.Opened got = league.open(lastSet, 1);
                showPacks();
                Platform.runLater(() -> LeagueShow.opened(app.scene, got, lastSet, this::showPacks));
                break;
            case "craft":
                LeagueShow.pick(showCraft(), System.getProperty("neo.league.card", "Lightning Bolt"));
                break;
            case "decks":
                show(league);
                Platform.runLater(this::showDecks);
                break;
            case "editor":
                builder(DeckEditor.copyOf(new LeagueDeckContext(league), league.deck()));
                break;
            case "rival":
                show(league);
                Platform.runLater(() -> LeagueShow.rival(app.scene, league,
                        league.opponent() == null ? league.rival(1) : league.opponent(), () -> { }));
                break;
            case "end":
                showSeasonEnd();
                break;
            case "newset":
                showSeasonEnd();
                soon(() -> ((LeagueSeasonScreen) app.scene.getRoot()).pickNewSet(league));
                break;
            case "newset-rotation":
                league.setNextSet(league.newSets().get(2));
                showSeasonEnd();
                soon(() -> ((LeagueSeasonScreen) app.scene.getRoot()).askRotation(league, out -> { }));
                break;
            case "newset-chosen":
                league.setNextSet(league.newSets().get(2));
                showSeasonEnd();
                break;
            case "play":
                mode = NeoMatchUI.Mode.AUTO_PLAY;
                show(league);
                play();
                break;
            case "watch":
                show(league);
                for (final Fixture f : league.season().day(league.division(), league.day())) {
                    if (!f.has(0)) {
                        watch(f);
                        break;
                    }
                }
                break;
            default:
                show(league);
                break;
        }
    }
}
