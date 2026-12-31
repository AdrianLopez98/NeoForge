package forge.neo;

import java.util.List;
import java.util.function.Consumer;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.deck.DeckEditor;
import forge.neo.look.AiProfiles;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.neo.match.TableBinder;
import forge.neo.series.SetSeries;
import forge.neo.ui.DeckBuilderScreen;
import forge.neo.ui.SeriesPickScreen;
import forge.neo.ui.SeriesScreen;
import forge.neo.ui.SeriesSetupScreen;
import javafx.application.Platform;

/**
 * La serie de expansiones ({@link SetSeries}): de una pantalla a otra y la partida
 * de cada ronda. Se entra desde Sellado, que es de donde sale: es un sellado que
 * no se tira al acabar.
 */
final class NeoAppSeries {

    private final NeoApp app;
    private NeoMatchUI.Mode mode = NeoMatchUI.Mode.HUMAN;

    NeoAppSeries(final NeoApp app) {
        this.app = app;
    }

    /** Montar una nueva. */
    void showSetup() {
        app.scene.setRoot(new SeriesSetupScreen(new SeriesSetupScreen.Actions() {
            @Override
            public void start(final CardEdition first, final int rounds, final int packs, final SetSeries.Rival rival,
                              final boolean bestOfThree, final boolean commander) {
                final SetSeries s = SetSeries.create(first, rounds, packs, rival, bestOfThree, commander);
                if (s != null) {
                    show(s);
                }
            }

            @Override
            public void back() {
                app.draft.showSealedSetup();
            }
        }));
        app.applyScale();
    }

    /**
     * Solo capturas: {@code --series} con {@code -Dneo.series=setup|open|new|leader|play|rival|prize|auto}
     * (y {@code -Dneo.dataDir}: crea una serie de verdad); con {@code -Dneo.series.commander=true}, en Commander.
     */
    void showMock() {
        final String what = System.getProperty("neo.series", "setup");
        if ("setup".equals(what)) {
            showSetup();
            return;
        }
        final SetSeries s = SetSeries.create(forge.model.FModel.getMagicDb().getEditions().get("ISD"), 10, 12,
                SetSeries.Rival.NORMAL, true, Boolean.getBoolean("neo.series.commander"));
        for (int r = 0; r < 4; r++) {
            s.open();
            while (s.step() == SetSeries.Step.LEADER) {
                s.takeLeader(null);
            }
            s.record(r % 2 == 0);
            if (s.step() == SetSeries.Step.PRIZE) {
                s.takePrize(s.prizes().get(r));
            }
            s.next();
        }
        if ("open".equals(what)) {
            show(s);
            return;
        }
        final List<PaperCard> got = s.open();
        if ("new".equals(what)) {
            show(s).showNew(NeoText.get("series.got", got.size(), s.edition().getName()), got);
            return;
        }
        if ("leader".equals(what)) {
            show(s);
            Platform.runLater(() -> ((javafx.scene.control.Button) app.scene.lookup("#series-go")).fire());
            return;
        }
        while (s.step() == SetSeries.Step.LEADER) {
            s.takeLeader(null);
        }
        s.autoBuild();
        if ("play".equals(what)) {
            show(s);
            return;
        }
        if ("rival".equals(what)) {
            show(s);
            Platform.runLater(() -> ((javafx.scene.control.Button) app.scene.lookup("#series-rival")).fire());
            return;
        }
        if ("auto".equals(what)) {
            // Una ronda entera que se juega sola, para ver que vuelve y se apunta.
            mode = NeoMatchUI.Mode.AUTO_PLAY;
            play(s);
            return;
        }
        s.record("prize".equals(what));
        show(s);
        if ("prize".equals(what)) {
            Platform.runLater(() -> ((javafx.scene.control.Button) app.scene.lookup("#series-go")).fire());
        }
    }

    SeriesScreen show(final SetSeries s) {
        final SeriesScreen[] screen = new SeriesScreen[1];
        screen[0] = new SeriesScreen(s, new SeriesScreen.Actions() {
            @Override
            public void open() {
                // Fuera del hilo de la interfaz: son hasta 90 sobres y el mazo del rival.
                screen[0].setDisable(true);
                work(s::open, cards -> show(s).showNew(NeoText.get("series.got", cards.size(), s.edition().getName()), cards));
            }

            @Override
            public void leader() {
                final List<PaperCard> all = s.leaders();
                app.scene.setRoot(new SeriesPickScreen(NeoText.get("series.leader.title"),
                        NeoText.get(s.leadersLeft() > 1 ? "series.leader.noteTwo" : "series.leader.note"), all,
                        NeoText.get("series.leader.take"), NeoText.get("series.leader.random"), card -> {
                            final PaperCard got = s.takeLeader(card);
                            if (s.leadersLeft() > 0 && card != null) {
                                leader();
                                return;
                            }
                            final SeriesScreen screen = show(s);
                            if (card == null && got != null) {
                                screen.showNew(NeoText.get("series.leader.got"), List.of(got));
                            }
                        }, () -> show(s)));
                app.applyScale();
            }

            @Override
            public void editDeck() {
                NeoAppSeries.this.editDeck(s);
            }

            @Override
            public void play() {
                NeoAppSeries.this.play(s);
            }

            @Override
            public void prize() {
                app.scene.setRoot(new SeriesPickScreen(NeoText.get("series.prize.title", s.edition().getName()),
                        NeoText.get("series.prize.note"), s.prizes(), NeoText.get("series.prize.take"), null, card -> {
                            s.takePrize(card);
                            show(s);
                        }, () -> show(s)));
                app.applyScale();
            }

            @Override
            public void ban() {
                app.scene.setRoot(new SeriesPickScreen(NeoText.get("series.ban.title"),
                        NeoText.get("series.ban.note", SetSeries.BAN_AFTER), s.rivalCards(), NeoText.get("series.ban.take"),
                        NeoText.get("series.ban.skip"), card -> {
                            s.ban(card);
                            show(s);
                        }, () -> show(s)));
                app.applyScale();
            }

            @Override
            public void next() {
                s.next();
                show(s);
            }

            @Override
            public void deleted() {
                app.draft.showSealed();
            }

            @Override
            public void back() {
                app.draft.showSealed();
            }
        });
        app.scene.setRoot(screen[0]);
        app.applyScale();
        return screen[0];
    }

    private void work(final java.util.function.Supplier<List<PaperCard>> what, final Consumer<List<PaperCard>> then) {
        final Thread t = new Thread(() -> {
            List<PaperCard> got = List.of();
            try {
                got = what.get();
            } catch (final RuntimeException e) {
                System.err.println("[serie] no se han podido abrir los sobres: " + e);
                e.printStackTrace();
            }
            final List<PaperCard> cards = got;
            Platform.runLater(() -> then.accept(cards));
        }, "neo-series");
        t.setDaemon(true);
        t.start();
    }

    /** El editor de siempre, con lo que has abierto; ver {@code NeoAppDraft.showDraftDeckBuilder}. */
    private void editDeck(final SetSeries s) {
        app.builder = new DeckBuilderScreen(DeckEditor.copyOf(s.editor(), s.deck()), app.cardWidth, () -> {
            app.builder = null;
            show(s);
        });
        app.scene.setRoot(app.builder);
        app.applyScale();
    }

    private void play(final SetSeries s) {
        final Deck mine = s.deckToPlay();
        final List<Deck> rivals = List.of(s.rivalDeck());
        app.lastFormat = NeoFormat.SELLADO;
        app.lastOpponentDecks = rivals;
        app.showTable();
        final TableBinder binder = new TableBinder(app.table);
        app.binder = binder;
        final boolean autoMana = NeoSettings.autoPayMana();
        app.table.setPrompt(NeoText.get("app.preparing"));
        final Thread engine = new Thread(() -> {
            boolean won = false;
            boolean played = false;
            forge.neo.stats.StatsMode.playing(forge.neo.stats.StatsMode.SERIES);
            try {
                final NeoGame.Result r = NeoGame.play(mine, 1, mode, 3600, false, binder,
                        AiProfiles.orDefault(NeoSettings.get(NeoSettings.AI_PROFILE, null)), autoMana,
                        NeoFormat.SELLADO, rivals, s.games(), s.seating());
                played = true;
                won = r.matchWinner != null && r.matchWinner.equals(forge.player.GamePlayerUtil.getGuiPlayer().getName());
            } catch (final Exception e) {
                System.err.println("[neo] la partida de la serie ha fallado: " + e);
                e.printStackTrace();
            } finally {
                forge.neo.stats.StatsMode.playing(null);
            }
            // Si la partida ha reventado no cuenta: la ronda se puede volver a jugar.
            final List<PaperCard> pity = played ? s.record(won) : List.of();
            Platform.runLater(() -> {
                app.binder = null;
                final SeriesScreen screen = show(s);
                if (!pity.isEmpty()) {
                    screen.showNew(NeoText.get("series.pity", SetSeries.PITY, s.edition().getName()), pity);
                }
            });
        }, "Game-neo-series");
        engine.setDaemon(true);
        engine.start();
    }
}
