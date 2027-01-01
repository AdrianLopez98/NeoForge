package forge.neo.ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

import forge.neo.NeoText;
import forge.neo.ascent.AscentPool;
import forge.neo.lute.LuteColorPlan;
import forge.neo.lute.LuteSeries;
import forge.neo.lute.LuteSetup;
import forge.neo.lute.LuteText;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Crear un torneo. Arriba se elige un estilo, que ya trae todo puesto; lo que se toca
 * casi siempre (jugadores, formato, expansiones) esta a la vista y el resto, plegado.
 */
public class LuteSetupScreen extends LeaguePage {

    public interface Actions {
        void start(LuteSetup setup);

        void back();
    }

    private static final int[] PACKS = {3, 4, 5, 6, 8, 10, 12};

    private LuteSetup setup;
    private final HBox styles = new HBox(12);
    private final VBox options = panel();
    private final VBox more = panel();
    private final SetPoolPicker picker;
    private final Label some = label("", "cq-dim");
    private final Label problem = label("", "cq-warn");
    private final Button go;
    private boolean open;

    public LuteSetupScreen(final LuteSetup start, final Actions actions) {
        super(-1, NeoText.get("lute.setup.title"), NeoText.get("lute.setup.subtitle"));
        setup = start;
        picker = new SetPoolPicker(p -> {
            setup.pool(p);
            state();
        }, this::describe);
        picker.preset(setup.pool());
        final VBox sets = panel(heading("lute.setup.sets"), label(NeoText.get("lute.setup.sets.note"), "cq-dim"), picker, some);
        HBox.setHgrow(sets, Priority.ALWAYS);
        options.setMinWidth(UiScale.px(430));
        options.setPrefWidth(UiScale.px(470));
        options.setSpacing(16);
        more.setSpacing(16);

        final VBox content = new VBox(16, styles, new HBox(16, options, sets), more);
        content.setMaxWidth(UiScale.px(1240));
        content.setPadding(new Insets(20));
        final VBox centre = new VBox(content);
        centre.setAlignment(Pos.TOP_CENTER);
        final ScrollPane scroll = new ScrollPane(centre);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);

        go = main(NeoText.get("lute.setup.create"), () -> {
            picker.flush();
            setup.pool(picker.pool());
            if (!setup.candidates().isEmpty()) {
                problem.setText(NeoText.get("lute.setup.working"));
                actions.start(setup);
            }
        });
        footer(actions::back, go, ConquestPage.button("lute.code.copy", "btn-secondary", this::copy),
                ConquestPage.button("lute.code.paste", "btn-secondary", this::paste), problem);
        paint();
    }

    /** El torneo no ha salido: se dice donde se estaba mirando. */
    public void failed() {
        problem.setText("");
        tell(NeoText.get("lute.setup.title"), NeoText.get("lute.setup.failed"));
    }

    void openMoreForTest() {
        open = true;
        paint();
    }

    private void paint() {
        styles.getChildren().clear();
        for (final LuteSetup.Style s : LuteSetup.Style.values()) {
            styles.getChildren().add(style(s));
        }
        options.getChildren().setAll(
                numbers("lute.setup.players", LuteSetup.PLAYERS, setup.players(), setup::players));
        if (!setup.formats().isEmpty()) {
            options.getChildren().add(option("lute.setup.format", setup.formats(), LuteText::format, setup.format(),
                    setup::format));
        }
        options.getChildren().add(label(LuteText.formatNote(setup), "cq-dim"));
        options.getChildren().add(option("series.games", List.of(false, true),
                b -> NeoText.get(b ? "series.games.3" : "series.games.1"), setup.bestOfThree(), setup::bestOfThree));
        if (setup.style() != LuteSetup.Style.ROYALE) {
            options.getChildren().addAll(option("lute.setup.run", Arrays.asList(LuteSeries.Mode.values()), LuteText::run,
                    setup.progression(), setup::progression), label(LuteText.runNote(setup.progression()), "cq-dim"));
        }

        final Button fold = ConquestPage.button(open ? "lute.setup.less" : "lute.setup.more", "btn-secondary", () -> {
            open = !open;
            paint();
        });
        more.getChildren().setAll(fold);
        if (open) {
            more.getChildren().add(advanced());
        }
        picker.refresh();
        state();
    }

    private Node advanced() {
        final List<Node> all = new ArrayList<>();
        all.add(numbers(setup.style().shared() ? "lute.setup.packs.shared" : "lute.setup.packs", PACKS, setup.packs(),
                setup::packs));
        final boolean royale = setup.style() == LuteSetup.Style.ROYALE;
        if (royale) {
            all.add(colours());
        } else {
            all.add(option("lute.setup.prize", Arrays.asList(LuteSetup.Prize.values()),
                    p -> NeoText.get("lute.prize." + p.name()), setup.prize(), setup::prize));
        }
        if (setup.prize() == LuteSetup.Prize.ANTE) {
            all.add(option("lute.setup.chooser", Arrays.asList(LuteSetup.Chooser.values()),
                    c -> NeoText.get("lute.chooser." + c.name()), setup.chooser(), setup::chooser));
        }
        if (setup.canRecover()) {
            all.add(onOff(setup.style().shared() ? "lute.setup.recovery.shared" : "lute.setup.recovery", setup.recovery(),
                    setup::recovery));
        }
        all.add(onOff("lute.setup.trading", setup.trading(), setup::trading));
        all.add(option("lute.setup.rivals", Arrays.asList(LuteSetup.Rivals.values()),
                r -> NeoText.get("lute.rivals." + r.name()), setup.rivals(), setup::rivals));
        final FlowPane box = new FlowPane(36, 18);
        box.getChildren().addAll(all);
        return box;
    }

    private Node style(final LuteSetup.Style s) {
        final Label name = label(LuteText.style(s), "lg-save-name");
        final Label text = label(LuteText.styleNote(s), "lg-text");
        text.setMinHeight(USE_PREF_SIZE);
        final VBox box = new VBox(6, name, text);
        box.getStyleClass().addAll("lg-panel", "lt-style");
        box.setPadding(new Insets(14));
        box.setPrefWidth(10);
        HBox.setHgrow(box, Priority.ALWAYS);
        ConquestPage.mark(box, s == setup.style());
        box.setOnMouseClicked(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                setup.style(s);
                paint();
            }
        });
        return box;
    }

    private <T> Region option(final String key, final List<T> what, final Function<T, String> text, final T now,
            final Consumer<T> pick) {
        return titled(key, ConquestPage.choice(what.stream().map(text).toList(), what.indexOf(now), i -> {
            pick.accept(what.get(i));
            paint();
        }));
    }

    private Region numbers(final String key, final int[] what, final int now, final Consumer<Integer> pick) {
        return option(key, Arrays.stream(what).boxed().toList(), String::valueOf, now, pick);
    }

    private Region onOff(final String key, final boolean now, final Consumer<Boolean> pick) {
        return option(key, List.of(true, false), b -> NeoText.get(b ? "common.yes" : "common.no"), now, pick);
    }

    private static Region titled(final String key, final Node what) {
        return new VBox(8, heading(key), what);
    }

    /** Las diez parejas, con sus dos simbolos. */
    private Region colours() {
        final FlowPane row = new FlowPane(6, 6);
        row.setPrefWrapLength(UiScale.px(560));
        final Button any = new Button(NeoText.get("lute.setup.colours.any"));
        row.getChildren().add(colour(any, LuteSetup.ANY_COLOURS));
        for (final int mask : LuteColorPlan.PAIRS) {
            final HBox pips = new HBox(3);
            for (int i = 0; i < 5; i++) {
                if ((mask & 1 << i) != 0) {
                    pips.getChildren().add(ManaIcons.view(String.valueOf("WUBRG".charAt(i)), UiScale.px(18)));
                }
            }
            final Button b = new Button();
            b.setGraphic(pips);
            row.getChildren().add(colour(b, mask));
        }
        return titled("lute.setup.colours", row);
    }

    private Button colour(final Button b, final int mask) {
        b.getStyleClass().add("cq-choice");
        b.setMinWidth(USE_PREF_SIZE);
        ConquestPage.mark(b, mask == setup.colours());
        b.setOnAction(e -> {
            setup.colours(mask);
            paint();
        });
        return b;
    }

    private String[] describe(final AscentPool p) {
        setup.pool(p);
        final int n = setup.candidates().size();
        return n == 0 ? new String[] {NeoText.get("lute.setup.sets.none"), "problem"}
                : new String[] {NeoText.get("lute.setup.sets.count", n), null};
    }

    private void state() {
        final int n = setup.candidates().size();
        final boolean none = n == 0;
        // Con muchas marcadas no entran todas en un torneo, y hay que decirlo antes de empezar.
        some.setText(n > setup.used() ? NeoText.get("lute.setup.sets.some", setup.used()) : "");
        problem.setText(none ? NeoText.get("lute.setup.sets.none") : "");
        go.setDisable(none);
    }

    private void copy() {
        picker.flush();
        setup.pool(picker.pool());
        final ClipboardContent c = new ClipboardContent();
        c.putString(setup.code());
        Clipboard.getSystemClipboard().setContent(c);
        tell(NeoText.get("lute.code.copy"), NeoText.get("lute.code.copied"));
    }

    private void paste() {
        final String had = Clipboard.getSystemClipboard().getString();
        dialogs().setOnBackgroundClick(dialogs()::hide);
        dialogs().show(TextDialog.line(NeoText.get("lute.code.paste"), NeoText.get("lute.code.hint"),
                LuteSetup.parse(had) == null ? "" : had.trim(), text -> {
                    dialogs().hide();
                    final LuteSetup s = LuteSetup.parse(text);
                    if (s == null) {
                        tell(NeoText.get("lute.code.paste"), NeoText.get("lute.code.bad"));
                        return;
                    }
                    setup = s;
                    open = true;
                    picker.preset(s.pool());
                    paint();
                }, dialogs()::hide));
    }
}
