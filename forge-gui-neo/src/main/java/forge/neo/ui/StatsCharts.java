package forge.neo.ui;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.stats.CardStats;
import forge.neo.stats.TurnOrder;
import forge.neo.stats.TurnSeries;
import forge.neo.stats.GameLog;
import forge.neo.stats.Moments;
import forge.neo.stats.Tally;
import javafx.animation.Animation;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;

/**
 * The charts of the statistics, drawn by hand on a canvas: they follow the size and the text scale of the window, they
 * need no library, and they all answer to the mouse in the same way (see {@link Plot}).
 *
 * <p>Colour means one thing each: blue is quantity, green is won and red is lost, and those two never go alone: there is
 * always a letter, a number or a position that says the same.
 */
public final class StatsCharts {

    static final Color TEXT = Color.web("#E6EBF2");
    static final Color DIM = Color.web("#8D9AAB");
    static final Color LINE = Color.web("#2C3542");
    static final Color PANEL = Color.web("#1B212A");
    static final Color ACCENT = Color.web("#4A9BE0");
    static final Color WON = Color.web("#4FB477");
    static final Color LOST = Color.web("#D9534F");
    static final Color DRAWN = Color.web("#8D9AAB");
    /** You, and up to three opponents; the rest are grey. Checked against the panel for colour blindness. */
    static final List<Color> SEATS = List.of(ACCENT, Color.web("#C97C24"), Color.web("#9C7BE0"), Color.web("#2FA58A"));

    /** Nothing, and from few to many. */
    private static final Color[] BLUES = {Color.web("#232B36"), Color.web("#1E4468"), Color.web("#2B6CA3"),
        Color.web("#4A9BE0"), Color.web("#A5D8FF")};
    /** From losing to winning. The ends differ in lightness too, not only in hue. */
    private static final Color[] RATES = {Color.web("#B8403C"), Color.web("#8C5555"), Color.web("#66717F"),
        Color.web("#5FA37E"), Color.web("#7FE0A6")};

    private StatsCharts() {
    }

    static Color of(final GameLog g) {
        return g.won() ? WON : g.draw() ? DRAWN : LOST;
    }

    /** What all of them share: size, entrance, tooltip and click. */
    abstract static class Plot extends Region {
        private final Canvas canvas = new Canvas();
        private final Label tip = new Label();
        private final DoubleProperty shown = new SimpleDoubleProperty(1);
        double mouseX = -1;
        double mouseY = -1;

        Plot(final double prefHeight) {
            Rtl.keepLtr(this);
            setMinHeight(prefHeight);
            setPrefHeight(prefHeight);
            setMinWidth(0);
            getChildren().addAll(canvas, tip);
            tip.getStyleClass().add("stats-tip");
            tip.setVisible(false);
            tip.setManaged(false);
            tip.setMouseTransparent(true);
            shown.addListener((o, was, is) -> repaint());
            setOnMouseMoved(e -> hover(e.getX(), e.getY()));
            setOnMouseExited(e -> hover(-1, -1));
            setOnMouseClicked(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    click(e.getX(), e.getY());
                }
            });
        }

        /** Draws itself in; at once if the player has animations off. */
        final void animate(final double millis) {
            if (!CardNode.areAnimationsEnabled()) {
                return;
            }
            shown.set(0);
            new Timeline(new KeyFrame(Duration.millis(millis),
                    new KeyValue(shown, 1, Interpolator.EASE_OUT))).play();
        }

        private void hover(final double x, final double y) {
            mouseX = x;
            mouseY = y;
            hovering(x, y);
            final String s = x < 0 ? null : tipAt(x, y);
            tip.setVisible(s != null);
            setViewOrder(0);
            if (s != null) {
                tip.setText(s);
                tip.applyCss();
                tip.autosize();
                final double w = tip.getWidth();
                final double h = tip.getHeight();
                final double left = x + 14 + w > getWidth() ? x - w - 10 : x + 14;
                tip.relocate(Math.max(0, left), Math.max(-h / 2, y - h - 8));
                setViewOrder(-1);
            }
            setCursor(x >= 0 && clickable(x, y) ? Cursor.HAND : Cursor.DEFAULT);
            repaint();
        }

        @Override
        protected void layoutChildren() {
            if (canvas.getWidth() != getWidth() || canvas.getHeight() != getHeight()) {
                canvas.setWidth(getWidth());
                canvas.setHeight(getHeight());
                repaint();
            }
        }

        final void repaint() {
            final double w = canvas.getWidth();
            final double h = canvas.getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            final GraphicsContext g = canvas.getGraphicsContext2D();
            g.clearRect(0, 0, w, h);
            g.setFont(font(11));
            draw(g, w, h, shown.get());
        }

        abstract void draw(GraphicsContext g, double w, double h, double in);

        /** The mouse moved, or left if {@code x} is negative; before the tooltip is asked for. */
        void hovering(final double x, final double y) {
        }

        /** What is under the mouse, or null. */
        String tipAt(final double x, final double y) {
            return null;
        }

        boolean clickable(final double x, final double y) {
            return false;
        }

        void click(final double x, final double y) {
        }
    }

    /** The first of those in the style sheet that this computer has: a canvas does not read the style sheet. */
    private static final String FAMILY = List.of("Segoe UI", "Inter").stream()
            .filter(Font.getFamilies()::contains).findFirst().orElse("System");

    /** As much as {@code .stats} in the style sheet, and a little more for what was smallest. */
    static final double LARGER = 1.18;

    static Font font(final double px) {
        return Font.font(FAMILY, UiScale.px(px * LARGER));
    }

    private static double width(final String s, final Font f) {
        final Text t = new Text(s);
        t.setFont(f);
        return t.getLayoutBounds().getWidth();
    }

    private static void text(final GraphicsContext g, final String s, final double x, final double y, final Color c,
                             final TextAlignment a) {
        g.setFill(c);
        g.setTextAlign(a);
        g.setTextBaseline(VPos.CENTER);
        g.fillText(s, x, y);
    }

    /** As much of {@code s} as fits. */
    private static String clip(final String s, final Font f, final double w) {
        if (width(s, f) <= w) {
            return s;
        }
        String out = s;
        while (out.length() > 1 && width(out + "\u2026", f) > w) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "\u2026";
    }

    // ===============================================================

    /** A square per day, like the one of GitHub: when you played and how much, or how it went. */
    static final class Heatmap extends Plot {
        private final Map<LocalDate, List<GameLog>> days;
        private final LocalDate from;
        private final LocalDate to;
        private final LocalDate monday;
        private final int weeks;
        private final int most;
        private final Consumer<LocalDate> onDay;
        private boolean byRate;

        Heatmap(final Map<LocalDate, List<GameLog>> days, final LocalDate from, final LocalDate to,
                final Consumer<LocalDate> onDay) {
            super(UiScale.px(178));
            this.days = days;
            this.from = from;
            this.to = to;
            this.onDay = onDay;
            this.monday = from.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            this.weeks = (int) (java.time.temporal.ChronoUnit.DAYS.between(monday, to) / 7) + 1;
            // Against a busy day of yours, not the busiest: one marathon would leave all the others looking the same.
            final int[] sizes = days.values().stream().mapToInt(List::size).sorted().toArray();
            this.most = sizes.length == 0 ? 1 : sizes[(int) Math.min(sizes.length - 1, sizes.length * 0.97)];
            widthProperty().addListener((o, was, is) -> {
                final double h = top() + 7 * Math.min(UiScale.px(36), (is.doubleValue() - left()) / weeks);
                setMinHeight(h);
                setPrefHeight(h);
            });
            animate(900);
        }

        void setByRate(final boolean on) {
            byRate = on;
            animate(500);
            repaint();
        }

        private double left() {
            return UiScale.px(42);
        }

        private double top() {
            return UiScale.px(22);
        }

        private double step() {
            return Math.max(1, Math.min((getWidth() - left()) / weeks, (getHeight() - top()) / 7));
        }

        private LocalDate dayAt(final double x, final double y) {
            final double s = step();
            final int col = (int) Math.floor((x - left()) / s);
            final int row = (int) Math.floor((y - top()) / s);
            if (col < 0 || row < 0 || row > 6 || col >= weeks) {
                return null;
            }
            final LocalDate d = monday.plusDays(col * 7L + row);
            return d.isBefore(from) || d.isAfter(to) ? null : d;
        }

        private Color colour(final List<GameLog> games) {
            if (games == null || games.isEmpty()) {
                return BLUES[0];
            }
            if (byRate) {
                final Tally t = tally(games);
                return RATES[(int) Math.min(4, Math.floor(t.rate() * 5))];
            }
            final int level = most <= 4 ? games.size() : (int) Math.ceil(games.size() * 4.0 / most);
            return BLUES[Math.max(1, Math.min(4, level))];
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            final double s = step();
            final double gap = Math.max(2, s * 0.16);
            final double arc = Math.max(3, s * 0.28);
            final LocalDate over = mouseX < 0 ? null : dayAt(mouseX, mouseY);
            int lastMonth = -1;
            double lastLabelEnd = -1;
            for (int c = 0; c < weeks; c++) {
                final double x = left() + c * s;
                for (int r = 0; r < 7; r++) {
                    final LocalDate d = monday.plusDays(c * 7L + r);
                    if (d.isBefore(from) || d.isAfter(to)) {
                        continue;
                    }
                    if (d.getDayOfMonth() <= 7 && d.getMonthValue() != lastMonth) {
                        lastMonth = d.getMonthValue();
                        final String m = d.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
                        if (x > lastLabelEnd) {
                            text(g, m, x, UiScale.px(8), DIM, TextAlignment.LEFT);
                            lastLabelEnd = x + UiScale.px(34);
                        }
                    }
                    // The wave: each column a little later than the one before.
                    final double p = Math.max(0, Math.min(1, in * 1.6 - 0.6 * c / weeks));
                    final double size = (s - gap) * (0.4 + 0.6 * p);
                    final double off = (s - gap - size) / 2;
                    g.setGlobalAlpha(p);
                    g.setFill(colour(days.get(d)));
                    g.fillRoundRect(x + off, top() + r * s + off, size, size, arc, arc);
                    if (d.equals(over)) {
                        g.setStroke(TEXT);
                        g.setLineWidth(1.5);
                        g.strokeRoundRect(x, top() + r * s, s - gap, s - gap, arc, arc);
                    }
                    g.setGlobalAlpha(1);
                }
            }
            for (int r = 0; r < 7; r += 2) {
                text(g, DayOfWeek.of(r + 1).getDisplayName(TextStyle.SHORT, Locale.ENGLISH), 0,
                        top() + r * s + (s - gap) / 2, DIM, TextAlignment.LEFT);
            }
        }

        @Override
        String tipAt(final double x, final double y) {
            final LocalDate d = dayAt(x, y);
            if (d == null) {
                return null;
            }
            final List<GameLog> l = days.get(d);
            final String day = d.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH));
            if (l == null) {
                return day + "\n" + NeoText.get("history.heat.none");
            }
            final Tally t = tally(l);
            return day + "\n" + NeoText.get(l.size() == 1 ? "history.heat.one" : "history.heat.tip", t.games(), t.won())
                    + "\n" + NeoText.get("history.heat.click");
        }

        @Override
        boolean clickable(final double x, final double y) {
            return days.containsKey(dayAt(x, y) == null ? LocalDate.MIN : dayAt(x, y));
        }

        @Override
        void click(final double x, final double y) {
            if (clickable(x, y)) {
                onDay.accept(dayAt(x, y));
            }
        }
    }

    /** What the colours of the heatmap mean. */
    static final class HeatLegend extends Plot {
        private boolean byRate;

        HeatLegend() {
            super(UiScale.px(16));
            setPrefWidth(UiScale.px(260));
            setMinWidth(UiScale.px(260));
        }

        void setByRate(final boolean on) {
            byRate = on;
            repaint();
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            final Color[] c = byRate ? RATES : BLUES;
            final double s = UiScale.px(12);
            final double x0 = (w - 5 * (s + 3)) / 2;
            text(g, NeoText.get(byRate ? "history.heat.lost" : "history.heat.less"), x0 - 6, h / 2, DIM,
                    TextAlignment.RIGHT);
            for (int i = 0; i < 5; i++) {
                g.setFill(c[i]);
                g.fillRoundRect(x0 + i * (s + 3), (h - s) / 2, s, s, 4, 4);
            }
            text(g, NeoText.get(byRate ? "history.heat.won" : "history.heat.more"), x0 + 5 * (s + 3) + 3, h / 2, DIM,
                    TextAlignment.LEFT);
        }
    }

    private static Tally tally(final List<GameLog> games) {
        final Tally t = new Tally();
        games.forEach(t::add);
        return t;
    }

    // ===============================================================

    /** Win rate over the last games, with a mark wherever the deck changed. */
    static final class RateLine extends Plot {
        private final List<Double> values;
        private final int window;
        /** Game number (from 0) and what to say of it. */
        private final Map<Integer, String> marks;

        RateLine(final List<Double> values, final int window, final Map<Integer, String> marks) {
            super(UiScale.px(170));
            this.values = values;
            this.window = window;
            this.marks = marks;
            animate(800);
        }

        private double left() {
            return UiScale.px(42);
        }

        private double x(final int i, final double w) {
            final int n = Math.max(1, values.size() - 1);
            return left() + (w - left() - 10) * i / n;
        }

        private double y(final double v, final double h) {
            return 12 + (h - 12 - UiScale.px(18)) * (1 - v);
        }

        private int near(final double mx) {
            final int n = Math.max(1, values.size() - 1);
            final int i = (int) Math.round((mx - left()) / (getWidth() - left() - 10) * n);
            return Math.max(0, Math.min(values.size() - 1, i));
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            g.setLineWidth(1);
            for (final double v : new double[] {0, 0.5, 1}) {
                g.setStroke(LINE);
                g.setLineDashes(v == 0.5 ? new double[] {4, 5} : null);
                g.strokeLine(left(), y(v, h), w - 4, y(v, h));
                text(g, Math.round(v * 100) + "%", left() - 6, y(v, h), DIM, TextAlignment.RIGHT);
            }
            g.setLineDashes(null);
            if (values.isEmpty()) {
                return;
            }
            for (final int m : marks.keySet()) {
                final int i = m - window + 1;
                if (i >= 0 && i < values.size()) {
                    g.setStroke(DIM);
                    g.setGlobalAlpha(0.6);
                    g.strokeLine(x(i, w), 12, x(i, w), y(0, h));
                    g.setGlobalAlpha(1);
                    g.setFill(TEXT);
                    final double d = UiScale.px(4);
                    g.fillPolygon(new double[] {x(i, w) - d, x(i, w), x(i, w) + d, x(i, w)},
                            new double[] {12, 12 - d, 12, 12 + d}, 4);
                }
            }
            g.save();
            g.beginPath();
            g.rect(0, 0, left() + (w - left()) * in, h);
            g.clip();
            g.beginPath();
            g.moveTo(x(0, w), y(0, h));
            for (int i = 0; i < values.size(); i++) {
                g.lineTo(x(i, w), y(values.get(i), h));
            }
            g.lineTo(x(values.size() - 1, w), y(0, h));
            g.closePath();
            g.setFill(ACCENT.deriveColor(0, 1, 1, 0.13));
            g.fill();
            g.beginPath();
            for (int i = 0; i < values.size(); i++) {
                if (i == 0) {
                    g.moveTo(x(0, w), y(values.get(0), h));
                } else {
                    g.lineTo(x(i, w), y(values.get(i), h));
                }
            }
            g.setStroke(ACCENT);
            g.setLineWidth(2);
            g.stroke();
            g.restore();
            text(g, NeoText.get("history.line.game", window), left(), h - UiScale.px(7), DIM, TextAlignment.LEFT);
            text(g, NeoText.get("history.line.game", window + values.size() - 1), w - 4, h - UiScale.px(7), DIM,
                    TextAlignment.RIGHT);
            if (mouseX >= left()) {
                final int i = near(mouseX);
                g.setStroke(DIM);
                g.setLineWidth(1);
                g.strokeLine(x(i, w), 12, x(i, w), y(0, h));
                dot(g, x(i, w), y(values.get(i), h), ACCENT, 4.5);
            }
        }

        @Override
        String tipAt(final double mx, final double my) {
            if (values.isEmpty() || mx < left()) {
                return null;
            }
            final int i = near(mx);
            final int game = i + window - 1;
            String s = NeoText.get("history.line.tip", Math.round(values.get(i) * 100), i + 1, game + 1);
            for (final Map.Entry<Integer, String> m : marks.entrySet()) {
                final int at = m.getKey() - window + 1;
                if (at >= 0 && Math.abs(x(at, getWidth()) - mx) < 8) {
                    s += "\n" + m.getValue();
                }
            }
            return s;
        }
    }

    static void dot(final GraphicsContext g, final double x, final double y, final Color c, final double r0) {
        final double r = UiScale.px(r0);
        g.setFill(PANEL);
        g.fillOval(x - r - 2, y - r - 2, 2 * r + 4, 2 * r + 4);
        g.setFill(c);
        g.fillOval(x - r, y - r, 2 * r, 2 * r);
    }

    // ===============================================================

    /** One row of {@link Bars}. */
    static final class Bar {
        final String name;
        final double value;
        final String label;
        final String tip;

        Bar(final String name, final double value, final String label, final String tip) {
            this.name = name;
            this.value = value;
            this.label = label;
            this.tip = tip;
        }
    }

    /** Horizontal bars with their name and their number. */
    static final class Bars extends Plot {
        private final List<Bar> bars;
        private final double max;
        private final double names;
        private final IntConsumer onClick;

        Bars(final List<Bar> bars, final double max, final double namesWidth, final IntConsumer onClick) {
            super(Math.max(1, bars.size()) * UiScale.px(26));
            this.bars = bars;
            this.names = UiScale.px(namesWidth * LARGER);
            this.onClick = onClick;
            this.max = max > 0 ? max : Math.max(1, bars.stream().mapToDouble(b -> b.value).max().orElse(1));
            animate(700);
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            final double row = UiScale.px(26);
            final double thick = UiScale.px(11);
            double numbers = UiScale.px(30);
            for (final Bar b : bars) {
                numbers = Math.max(numbers, width(b.label, font(11)) + UiScale.px(14));
            }
            final int over = mouseY < 0 ? -1 : (int) (mouseY / row);
            for (int i = 0; i < bars.size(); i++) {
                final Bar b = bars.get(i);
                final double y = i * row + row / 2;
                text(g, clip(b.name, font(12), names - 8), 0, y, i == over ? TEXT : DIM, TextAlignment.LEFT);
                final double room = Math.max(10, w - names - numbers);
                g.setFill(BLUES[0]);
                g.fillRoundRect(names, y - thick / 2, room, thick, 6, 6);
                if (b.value > 0) {
                    g.setFill(i == over ? ACCENT.brighter() : ACCENT);
                    g.fillRoundRect(names, y - thick / 2, Math.max(4, room * b.value / max * in), thick, 6, 6);
                }
                text(g, b.label, w, y, TEXT, TextAlignment.RIGHT);
            }
        }

        private int at(final double y) {
            final int i = (int) (y / UiScale.px(26));
            return i >= 0 && i < bars.size() ? i : -1;
        }

        @Override
        String tipAt(final double x, final double y) {
            return at(y) < 0 ? null : bars.get(at(y)).tip;
        }

        @Override
        boolean clickable(final double x, final double y) {
            return onClick != null && at(y) >= 0;
        }

        @Override
        void click(final double x, final double y) {
            if (clickable(x, y)) {
                onClick.accept(at(y));
            }
        }
    }

    /** A win rate and how sure it is: the mark is the rate, the pale band where the truth probably is. */
    static final class RateBar extends Plot {
        private final Tally t;

        RateBar(final Tally t, final double width) {
            super(UiScale.px(16));
            this.t = t;
            setPrefWidth(UiScale.px(width));
            setMinWidth(UiScale.px(width));
            setMaxWidth(UiScale.px(width));
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            final double th = UiScale.px(6);
            g.setFill(BLUES[0]);
            g.fillRoundRect(0, h / 2 - th / 2, w, th, th, th);
            if (t.games() == 0) {
                return;
            }
            final double[] i = t.interval();
            g.setGlobalAlpha(t.enough() ? 1 : 0.45);
            g.setFill(ACCENT.deriveColor(0, 1, 1, 0.4));
            g.fillRoundRect(i[0] * w, h / 2 - th / 2, (i[1] - i[0]) * w, th, th, th);
            g.setStroke(DIM);
            g.setLineWidth(1);
            g.strokeLine(w / 2, h / 2 - th, w / 2, h / 2 + th);
            dot(g, Math.max(5, Math.min(w - 5, t.rate() * w)), h / 2, ACCENT, 4);
            g.setGlobalAlpha(1);
        }

        @Override
        String tipAt(final double x, final double y) {
            final double[] i = t.interval();
            return NeoText.get("history.rate.tip", t.won(), t.games(), Math.round(i[0] * 100), Math.round(i[1] * 100));
        }
    }

    // ===============================================================

    /** Every card a dot: how often it came, and how the games went when it did. */
    static final class Scatter extends Plot {
        private final List<CardStats> cards;
        private final double base;
        private final Consumer<CardStats> onCard;
        private final int most;

        /** @param base win rate of all those games: the line above which a card does better than the rest */
        Scatter(final List<CardStats> cards, final double base, final Consumer<CardStats> onCard) {
            super(UiScale.px(330));
            this.cards = new ArrayList<>(cards);
            // The ones with enough games on top.
            this.cards.sort(java.util.Comparator.comparingInt(c -> c.seen.games()));
            this.base = base;
            this.onCard = onCard;
            this.most = Math.max(2, cards.stream().mapToInt(c -> c.seen.games()).max().orElse(2));
            animate(700);
        }

        private double left() {
            return UiScale.px(46);
        }

        private double x(final CardStats c, final double w) {
            // Logarithmic: most cards are seen a few times and a handful, a lot.
            return left() + 14 + (w - left() - 28) * Math.log(Math.max(1, c.seen.games())) / Math.log(most);
        }

        private double y(final double v, final double h) {
            return 14 + (h - 14 - UiScale.px(24)) * (1 - v);
        }

        /** Cards with the same numbers would hide each other: a small shift, always the same for each. */
        private double shiftX(final CardStats c) {
            return ((c.name.hashCode() & 0xff) / 255.0 - 0.5) * UiScale.px(12);
        }

        private double shiftY(final CardStats c) {
            return ((c.name.hashCode() >> 8 & 0xff) / 255.0 - 0.5) * UiScale.px(8);
        }

        private CardStats at(final double mx, final double my) {
            CardStats best = null;
            double near = UiScale.px(14);
            for (final CardStats c : cards) {
                final double d = Math.hypot(x(c, getWidth()) + shiftX(c) - mx,
                        y(c.seen.rate(), getHeight()) + shiftY(c) - my);
                if (d <= near) {
                    near = d;
                    best = c;
                }
            }
            return best;
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            for (int p = 0; p <= 100; p += 25) {
                g.setStroke(LINE);
                g.setLineWidth(1);
                g.strokeLine(left(), y(p / 100.0, h), w - 4, y(p / 100.0, h));
                text(g, p + "%", left() - 6, y(p / 100.0, h), DIM, TextAlignment.RIGHT);
            }
            g.setStroke(ACCENT);
            g.setLineDashes(5, 5);
            g.strokeLine(left(), y(base, h), w - 4, y(base, h));
            g.setLineDashes(null);
            text(g, NeoText.get("history.scatter.base", Math.round(base * 100)), left() + 6,
                    y(base, h) - UiScale.px(9), ACCENT, TextAlignment.LEFT);
            text(g, NeoText.get("history.scatter.few"), left() + 6, h - UiScale.px(8), DIM, TextAlignment.LEFT);
            text(g, NeoText.get("history.scatter.many", most), w - 4, h - UiScale.px(8), DIM, TextAlignment.RIGHT);
            final CardStats over = mouseX < 0 ? null : at(mouseX, mouseY);
            for (final CardStats c : cards) {
                final double cx = x(c, w) + shiftX(c);
                final double cy = y(base + (c.seen.rate() - base) * in, h) + shiftY(c);
                if (c.seen.enough()) {
                    dot(g, cx, cy, ACCENT, 4.5);
                } else {
                    // Too few games to judge: hollow and dim.
                    final double r = UiScale.px(3.5);
                    g.setStroke(DIM);
                    g.setGlobalAlpha(0.7);
                    g.setLineWidth(1.3);
                    g.strokeOval(cx - r, cy - r, 2 * r, 2 * r);
                    g.setGlobalAlpha(1);
                }
            }
            if (over != null) {
                final double cx = x(over, w) + shiftX(over);
                final double cy = y(over.seen.rate(), h) + shiftY(over);
                dot(g, cx, cy, TEXT, 6);
            }
        }

        @Override
        String tipAt(final double x, final double y) {
            final CardStats c = at(x, y);
            return c == null ? null : c.name + "\n" + NeoText.get(
                    c.seen.enough() ? "history.scatter.tip" : "history.scatter.tipFew",
                    c.seen.percent(), c.seen.margin(), c.seen.games());
        }

        @Override
        boolean clickable(final double x, final double y) {
            return at(x, y) != null;
        }

        @Override
        void click(final double x, final double y) {
            final CardStats c = at(x, y);
            if (c != null) {
                onCard.accept(c);
            }
        }
    }

    // ===============================================================

    /**
     * Everybody, turn by turn, and the moments that decided the game. How things stand (life, cards in hand...) is a line;
     * what is added up in each round (damage), bars.
     */
    static final class TurnChart extends Plot {
        private final GameLog game;
        private TurnSeries series;
        private final int turns;
        private int top = 20;
        private int highlighted = -1;
        private final TurnOrder order;
        private final int rounds;
        /** Half the width of the dot of a key moment. */
        private static final double DOT = 4.5;
        private List<Moments.Moment> moments = List.of();
        private Function<Moments.Moment, String> tell = m -> "";
        private Consumer<Moments.Moment> hovered = m -> { };
        /** The one under the mouse in the list, and the one under the mouse here. */
        private Moments.Moment lit;
        private Moments.Moment under;

        TurnChart(final GameLog game) {
            super(UiScale.px(280));
            this.game = game;
            this.order = TurnOrder.of(game);
            this.turns = Math.max(1, order.turns());
            this.rounds = TurnSeries.rounds(order);
            show(TurnSeries.Metric.LIFE);
        }

        void show(final TurnSeries.Metric metric) {
            series = new TurnSeries(game, metric, order);
            top = Math.max(metric == TurnSeries.Metric.LIFE ? 20 : 5, series.most());
            animate(metric == TurnSeries.Metric.LIFE ? 1100 : 600);
            repaint();
        }

        /** A turn under the mouse somewhere else on the page. */
        void highlight(final int turn) {
            highlighted = turn;
            repaint();
        }

        /** The key moment under the mouse in the list next to it, or null. */
        void highlight(final Moments.Moment m) {
            lit = m;
            highlight(m == null ? -1 : m.event().t);
        }

        /** A dot for each; {@code onHover} is told which one is under the mouse, or null when none is any more. */
        void setMoments(final List<Moments.Moment> shown, final Function<Moments.Moment, String> words,
                final Consumer<Moments.Moment> onHover) {
            moments = List.copyOf(shown);
            tell = words;
            hovered = onHover;
            repaint();
        }

        /** Whose line it is on: the biggest hit, on that of who took it. */
        private int seatOf(final Moments.Moment m) {
            return m.what() == Moments.What.HIT && m.event().q != null ? m.event().q : m.event().p;
        }

        /** The centre of each dot, in the order of the moments. Those that would cover each other are stacked. */
        private List<double[]> dots(final double w, final double h) {
            final double apart = UiScale.px(2 * DOT + 3);
            final double highest = UiScale.px(DOT) + 3;
            final List<double[]> out = new ArrayList<>();
            for (final Moments.Moment m : moments) {
                final int s = seatOf(m);
                final boolean known = s >= 0 && s < game.seats.size();
                final int round = order.round(m.event().t);
                final double px = !bars() ? x(m.event().t, w) : known ? barX(s, round, w) + barWidth(w) / 2 : roundX(round, w);
                final double start = y(!known ? 0 : bars() ? series.inRound(s, round) : series.at(s, m.event().t), h);
                double py = start;
                double step = -apart / 2;
                while (covered(out, px, py, apart)) {
                    py += step;
                    if (py < highest) {
                        py = start;
                        step = apart / 2;
                    }
                }
                out.add(new double[] {px, py});
            }
            return out;
        }

        private static boolean covered(final List<double[]> dots, final double x, final double y, final double apart) {
            return dots.stream().anyMatch(d -> Math.hypot(d[0] - x, d[1] - y) < apart - 0.5);
        }

        private Moments.Moment momentAt(final double x, final double y) {
            final List<double[]> at = dots(getWidth(), getHeight());
            Moments.Moment best = null;
            double near = UiScale.px(DOT + 4);
            for (int i = 0; i < at.size(); i++) {
                final double d = Math.hypot(at.get(i)[0] - x, at.get(i)[1] - y);
                if (d <= near) {
                    near = d;
                    best = moments.get(i);
                }
            }
            return best;
        }

        @Override
        void hovering(final double x, final double y) {
            final Moments.Moment now = x < 0 ? null : momentAt(x, y);
            if (now != under) {
                under = now;
                hovered.accept(now);
            }
        }

        private double left() {
            return UiScale.px(40);
        }

        private double right() {
            return UiScale.px(150);
        }

        private double x(final double turn, final double w) {
            return left() + (w - left() - right()) * turn / turns;
        }

        private double y(final double life, final double h) {
            return 12 + (h - 12 - UiScale.px(24)) * (1 - Math.max(0, life) / top);
        }

        private boolean bars() {
            return series.metric.perRound();
        }

        private double roundWidth(final double w) {
            return (w - left() - right()) / rounds;
        }

        /** Where a round starts; they have the same width whatever happened in them. */
        private double roundX(final int round, final double w) {
            return left() + (Math.max(1, round) - 1) * roundWidth(w);
        }

        private double barWidth(final double w) {
            return Math.min(UiScale.px(12), roundWidth(w) * 0.8 / game.seats.size());
        }

        /** You first, and the rest in the order of the table. */
        private double barX(final int seat, final int round, final double w) {
            final int place = seat == game.me ? 0 : seat < game.me ? seat + 1 : seat;
            return roundX(round, w) + (roundWidth(w) - barWidth(w) * game.seats.size()) / 2 + place * barWidth(w);
        }

        private int roundAt(final double px, final double w) {
            return Math.max(1, Math.min(rounds, 1 + (int) ((px - left()) / roundWidth(w))));
        }

        /** Of five lines at most, or so: 1, 2, 5, 10, 20... */
        private int step() {
            int n = 1;
            for (int i = 0; top / n > 6; i++) {
                n = i % 3 == 1 ? n / 2 * 5 : n * 2;
            }
            return n;
        }

        private Color colour(final int seat) {
            if (seat == game.me) {
                return SEATS.get(0);
            }
            final int n = seat < game.me ? seat + 1 : seat;
            return n < SEATS.size() ? SEATS.get(n) : DIM;
        }

        @Override
        void draw(final GraphicsContext g, final double w, final double h, final double in) {
            for (int v = 0, each = step(); v <= top; v += each) {
                g.setStroke(LINE);
                g.setLineWidth(1);
                g.strokeLine(left(), y(v, h), w - right(), y(v, h));
                text(g, String.valueOf(v), left() - 6, y(v, h), DIM, TextAlignment.RIGHT);
            }
            if (bars()) {
                drawBars(g, w, h, in);
            } else {
                drawLines(g, w, h, in);
            }
        }

        private void drawBars(final GraphicsContext g, final double w, final double h, final double in) {
            final int over = under != null ? order.round(under.event().t)
                    : mouseX >= left() && mouseX <= w - right() ? roundAt(mouseX, w)
                    : highlighted >= 0 ? order.round(highlighted) : -1;
            if (over >= 0) {
                g.setFill(LINE);
                g.fillRect(roundX(over, w), 12, roundWidth(w), y(0, h) - 12);
            }
            double free = 0;
            for (int r = 1; r <= rounds; r++) {
                final double middle = roundX(r, w) + roundWidth(w) / 2;
                if (middle >= free) {
                    text(g, "T" + r, middle, h - UiScale.px(8), DIM, TextAlignment.CENTER);
                    free = middle + UiScale.px(42);
                }
                for (int s = 0; s < game.seats.size(); s++) {
                    final double tall = (y(0, h) - y(series.inRound(s, r), h)) * in;
                    if (tall > 0) {
                        g.setFill(colour(s));
                        g.fillRect(barX(s, r, w), y(0, h) - tall, Math.max(1, barWidth(w) - 1), tall);
                    }
                }
            }
            drawMoments(g, w, h);
            names(g, w, h);
        }

        private void drawLines(final GraphicsContext g, final double w, final double h, final double in) {
            // In your own turns, as everywhere else; the line does move with the turn of each player.
            final List<Integer> mine = new ArrayList<>();
            for (int t = 1; t <= order.turns(); t++) {
                if (order.owner(t) == game.me) {
                    mine.add(t);
                }
            }
            // Your turns get closer together as the others fall: a label only where it fits.
            double free = 0;
            for (int i = 0; i < mine.size(); i++) {
                final double at = x(mine.get(i), w);
                if (at >= free) {
                    text(g, "T" + (i + 1), at, h - UiScale.px(8), DIM, TextAlignment.CENTER);
                    free = at + UiScale.px(42);
                }
            }
            final int over = under != null ? under.event().t : mouseX >= left() && mouseX <= w - right()
                    ? (int) Math.round((mouseX - left()) / (w - left() - right()) * turns) : highlighted;
            if (over >= 0) {
                g.setStroke(DIM);
                g.setLineWidth(1);
                g.strokeLine(x(over, w), 12, x(over, w), y(0, h));
            }
            g.save();
            g.beginPath();
            g.rect(0, 0, left() + (w - left() - right()) * in + 6, h);
            g.clip();
            // Yours last: on top of the rest.
            final List<Integer> seats = new ArrayList<>();
            for (int i = 0; i < game.seats.size(); i++) {
                if (i != game.me) {
                    seats.add(i);
                }
            }
            if (game.mySeat() != null) {
                seats.add(game.me);
            }
            for (final int s : seats) {
                final List<int[]> l = series.steps(s);
                if (l.isEmpty()) {
                    continue;
                }
                g.beginPath();
                g.moveTo(x(l.get(0)[0], w), y(l.get(0)[1], h));
                double before = y(l.get(0)[1], h);
                for (final int[] p : l) {
                    g.lineTo(x(p[0], w), before);
                    before = y(p[1], h);
                    g.lineTo(x(p[0], w), before);
                }
                g.lineTo(x(series.last(s), w), before);
                g.setStroke(colour(s));
                g.setLineWidth(s == game.me ? 3 : 2);
                g.stroke();
                if (over >= 0 && over <= series.last(s)) {
                    dot(g, x(over, w), y(series.at(s, over), h), colour(s), 4);
                }
            }
            drawMoments(g, w, h);
            g.restore();
            names(g, w, h);
        }

        private void drawMoments(final GraphicsContext g, final double w, final double h) {
            final List<double[]> at = dots(w, h);
            for (int i = 0; i < at.size(); i++) {
                moment(g, moments.get(i), at.get(i), false);
            }
            for (int i = 0; i < at.size(); i++) {
                if (moments.get(i) == lit || moments.get(i) == under) {
                    moment(g, moments.get(i), at.get(i), true);
                }
            }
        }

        /** Ringed in white, so that it is not taken for a part of the line. */
        private void moment(final GraphicsContext g, final Moments.Moment m, final double[] at, final boolean big) {
            final double r = UiScale.px(big ? DOT + 2.5 : DOT);
            g.setFill(TEXT);
            g.fillOval(at[0] - r, at[1] - r, 2 * r, 2 * r);
            final double in = r - UiScale.px(1.5);
            g.setFill(colour(seatOf(m)));
            g.fillOval(at[0] - in, at[1] - in, 2 * in, 2 * in);
        }

        /** Each line says who it is at its end; pushed apart when they would step on each other. */
        private void names(final GraphicsContext g, final double w, final double h) {
            final List<double[]> at = new ArrayList<>();
            final double room = UiScale.px(18);
            for (int i = 0; i < game.seats.size(); i++) {
                // Bars have no end to write it at: all of them at the top, you first.
                final int s = !bars() || game.mySeat() == null ? i : i == 0 ? game.me : i <= game.me ? i - 1 : i;
                if (bars()) {
                    at.add(new double[] {UiScale.px(12) + i * room, s});
                } else if (!series.steps(s).isEmpty()) {
                    at.add(new double[] {y(series.at(s, turns), h), s});
                }
            }
            at.sort(java.util.Comparator.comparingDouble(a -> a[0]));
            for (int i = at.size() - 2; i >= 0; i--) {
                at.get(i)[0] = Math.min(at.get(i)[0], at.get(i + 1)[0] - room);
            }
            for (final double[] a : at) {
                final int s = (int) a[1];
                final double x = w - right() + 8;
                g.setFill(colour(s));
                g.fillRoundRect(x, a[0] - 2, UiScale.px(10), 4, 3, 3);
                final String name = s == game.me ? NeoText.get("history.you") : game.label(s);
                text(g, clip(name, font(11), right() - UiScale.px(26)), x + UiScale.px(15), a[0], TEXT,
                        TextAlignment.LEFT);
            }
        }

        @Override
        String tipAt(final double x, final double y) {
            if (under != null) {
                return NeoText.get("history.turn", order.round(under.event().t)) + "\n" + tell.apply(under);
            }
            if (x < left() || x > getWidth() - right()) {
                return null;
            }
            final int t = (int) Math.round((x - left()) / (getWidth() - left() - right()) * turns);
            final int r = bars() ? roundAt(x, getWidth()) : order.round(t);
            final StringBuilder sb = new StringBuilder(NeoText.get("history.turn", r));
            for (int s = 0; s < game.seats.size(); s++) {
                if (bars() || !series.steps(s).isEmpty() && t <= series.last(s)) {
                    sb.append('\n').append(s == game.me ? NeoText.get("history.you") : game.label(s))
                            .append(": ").append(bars() ? series.inRound(s, r) : series.at(s, t));
                }
            }
            return sb.toString();
        }
    }

    /** A number that counts up to its value. */
    static void countUp(final Label label, final double to, final java.util.function.DoubleFunction<String> text) {
        label.setText(text.apply(to));
        if (!CardNode.areAnimationsEnabled() || to == 0) {
            return;
        }
        final DoubleProperty v = new SimpleDoubleProperty();
        v.addListener((o, was, is) -> label.setText(text.apply(is.doubleValue())));
        final Timeline t = new Timeline(new KeyFrame(Duration.millis(800), new KeyValue(v, to, Interpolator.EASE_OUT)));
        t.setOnFinished(e -> label.setText(text.apply(to)));
        if (t.getStatus() != Animation.Status.RUNNING) {
            t.play();
        }
    }
}
