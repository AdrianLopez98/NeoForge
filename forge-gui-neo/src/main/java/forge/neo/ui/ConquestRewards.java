package forge.neo.ui;

import forge.game.card.CardView;
import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome;
import forge.gamemodes.planarconquest.ConquestReward;
import forge.gamemodes.planarconquest.ConquestRewardStep;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.card.CardNode;
import forge.neo.card.CardText;
import forge.neo.conquest.ConquestFight;
import forge.neo.conquest.ConquestWheel;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javafx.animation.Interpolator;
import javafx.animation.RotateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.util.Duration;

/**
 * Lo que se ensenya al ganar, uno detras de otro: el comandante de la region, la
 * Rueda del Caos, los sobres y, si toca, la batalla del caos.
 *
 * <p><b>Aqui no se da nada</b>: Forge ya lo ha dado y guardado antes de volver al
 * mapa ({@code ConquestController.claimRewards}). Cerrar el juego a mitad de la rueda
 * no pierde el premio.
 */
public final class ConquestRewards {

    private static final String PACK = "M2 0 L10 0 L10 12 L2 12 Z M2 2.4 L10 2.4 M2 9.6 L10 9.6";
    private static final String CHAOS = "M6 0 L7.2 4.2 L11.4 3 L8.4 6 L11.4 9 L7.2 7.8 L6 12 L4.8 7.8 L0.6 9 L3.6 6 L0.6 3 L4.8 4.2 Z";

    private final Overlay overlay;
    private final ConquestFight.Result result;
    private final Runnable done;
    private final Runnable chaos;
    private final Deque<Runnable> queue = new ArrayDeque<>();

    /**
     * @param done  al acabar todo
     * @param chaos si ha tocado la batalla del caos y se acepta (en vez de {@code done})
     */
    private ConquestRewards(final Overlay overlay, final ConquestFight.Result result, final Runnable done, final Runnable chaos) {
        this.overlay = overlay;
        this.result = result;
        this.done = done;
        this.chaos = chaos;
    }

    public static void show(final Overlay overlay, final ConquestFight.Result result, final Runnable done, final Runnable chaos) {
        final ConquestRewards r = new ConquestRewards(overlay, result, done, chaos);
        r.fill();
        r.next();
    }

    private void next() {
        final Runnable step = queue.poll();
        if (step == null) {
            overlay.hide();
            done.run();
        } else {
            step.run();
        }
    }

    private int amount(final ConquestRewardStep.Kind kind) {
        return result.steps().stream().filter(s -> s.kind() == kind).mapToInt(ConquestRewardStep::amount).sum();
    }

    private void fill() {
        for (final ConquestRewardStep s : result.steps()) {
            if (s.kind() == ConquestRewardStep.Kind.REGION_COMMANDER) {
                queue.add(() -> commander(s.cards().get(0).getCard()));
            }
        }
        if (result.wheel() != null) {
            queue.addLast(this::wheel);
        }
        for (final ConquestRewardStep s : result.steps()) {
            if (s.kind() == ConquestRewardStep.Kind.BOOSTER) {
                queue.addLast(() -> booster(s));
            } else if (s.kind() == ConquestRewardStep.Kind.ALL_PLANES_UNLOCKED) {
                queue.addLast(() -> message("conquest.won.all", "conquest.won.all.text"));
            }
        }
        if (result.chaosOwed()) {
            queue.addLast(this::chaosBattle);
        }
    }

    // ------------------------------------------------------------------

    private void commander(final PaperCard card) {
        final CardNode node = new CardNode(UiScale.px(270));
        node.setRotationEnabled(false);
        node.setHoverEnabled(false);
        node.setCard(CardView.getCardForUi(card));
        panel(NeoText.get("conquest.won.region"), new Group(node),
                NeoText.get("conquest.won.region.text", CardText.nameOf(card)));
    }

    private void message(final String title, final String text) {
        panel(NeoText.get(title), null, NeoText.get(text));
    }

    private void panel(final String title, final Node middle, final String text) {
        final Button ok = ConquestPage.button("rogue.ok", "btn-primary", this::next);
        final VBox box = box(title);
        if (middle != null) {
            box.getChildren().add(middle);
        }
        final Label body = ConquestPage.label(text, "cq-body");
        body.setMaxWidth(UiScale.px(420));
        body.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        box.getChildren().addAll(body, ok);
        overlay.setOnBackgroundClick(null);
        overlay.show(box);
    }

    private static VBox box(final String title) {
        final Label t = ConquestPage.label(title, "cq-plane");
        final VBox box = new VBox(16, t);
        box.setAlignment(Pos.CENTER);
        box.setPadding(new Insets(24, 34, 24, 34));
        box.getStyleClass().addAll("dialog", "cq-reward");
        box.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return box;
    }

    // ------------------------------------------------------------------
    // La rueda
    // ------------------------------------------------------------------

    private void wheel() {
        final VBox box = box(NeoText.get(result.firstWin() ? "conquest.won.first" : "conquest.won.again"));
        final double r = UiScale.px(205);
        final Group disc = disc(r);
        final StackPane turning = new StackPane(disc);
        turning.setMinSize(r * 2, r * 2);
        turning.setMaxSize(r * 2, r * 2);
        final Polygon pointer = new Polygon(-r * 0.08, 0, r * 0.08, 0, 0, r * 0.17);
        pointer.getStyleClass().add("cq-pointer");
        StackPane.setAlignment(pointer, Pos.TOP_CENTER);
        final StackPane all = new StackPane(turning, pointer);
        all.setMaxSize(r * 2, r * 2 + r * 0.08);
        all.setMinSize(r * 2, r * 2 + r * 0.08);
        // En arabe la ventana se espeja, y una rueda espejada gira al reves de lo que da.
        all.setNodeOrientation(javafx.geometry.NodeOrientation.LEFT_TO_RIGHT);
        final Label said = ConquestPage.label(NeoText.get("conquest.wheel.hint"), "cq-wheel-said");
        final Button go = new Button(NeoText.get("conquest.wheel.spin"));
        go.getStyleClass().addAll("btn-primary", "btn-play");
        box.getChildren().addAll(all, said, go);

        final double to = ConquestWheel.rotationFor(result.wheel());
        final Runnable landed = () -> {
            turning.setRotate(to);
            said.setText(outcome());
            said.getStyleClass().add("won");
            go.setText(NeoText.get("conquest.wheel.continue"));
            go.setDisable(false);
            go.setOnAction(e -> next());
        };
        go.setOnAction(e -> {
            if (!CardNode.areAnimationsEnabled()) {
                landed.run();
                return;
            }
            try {
                forge.sound.SoundSystem.instance.play(forge.sound.SoundEffectType.RollDie, true);
            } catch (final RuntimeException x) {
                // sin sonido gira igual
            }
            final RotateTransition spin = new RotateTransition(Duration.seconds(3), turning);
            spin.setFromAngle(0);
            spin.setToAngle(360 * 4 + to);
            spin.setInterpolator(Interpolator.SPLINE(0.12, 0.7, 0.2, 1));
            spin.setOnFinished(x -> landed.run());
            // El mismo boton la para ya: no hay que esperar a que acabe (principio 7).
            go.setText(NeoText.get("conquest.wheel.skip"));
            go.setOnAction(x -> {
                spin.stop();
                landed.run();
            });
            spin.play();
        });
        overlay.setOnBackgroundClick(null);
        overlay.show(box);
    }

    /** Que ha tocado, con sus numeros de verdad. */
    private String outcome() {
        return switch (result.wheel()) {
            case BOOSTER -> NeoText.get("conquest.wheel.booster");
            case DOUBLE_BOOSTER -> NeoText.get("conquest.wheel.boosters");
            case SHARDS, DOUBLE_SHARDS -> NeoText.get("conquest.wheel.shards",
                    String.format("%,d", amount(ConquestRewardStep.Kind.SHARDS)));
            // Con todos los planos abiertos los emblemas no sirven: Forge da una batalla del caos.
            case PLANESWALK -> result.chaosOwed() ? NeoText.get("conquest.wheel.chaos")
                    : NeoText.get("conquest.wheel.emblems", amount(ConquestRewardStep.Kind.EMBLEMS));
            case CHAOS -> NeoText.get("conquest.wheel.chaos");
        };
    }

    private static Group disc(final double r) {
        final Group g = new Group();
        for (int i = 0; i < ConquestWheel.SPOTS.size(); i++) {
            final ChaosWheelOutcome o = ConquestWheel.SPOTS.get(i);
            final double centre = ConquestWheel.centre(i);
            // Arc cuenta los grados al reves del reloj y desde la derecha.
            final Arc a = new Arc(0, 0, r, r, 90 - centre - ConquestWheel.DEGREES / 2, ConquestWheel.DEGREES);
            a.setType(ArcType.ROUND);
            a.getStyleClass().addAll("cq-spot", o.name().toLowerCase(java.util.Locale.ROOT));
            g.getChildren().add(a);
        }
        for (int i = 0; i < ConquestWheel.SPOTS.size(); i++) {
            final ChaosWheelOutcome o = ConquestWheel.SPOTS.get(i);
            final double centre = ConquestWheel.centre(i);
            final VBox mark = new VBox(r * 0.05, new Group(icon(o)));
            mark.setAlignment(Pos.CENTER);
            if (o == ChaosWheelOutcome.DOUBLE_BOOSTER || o == ChaosWheelOutcome.DOUBLE_SHARDS) {
                mark.getChildren().add(ConquestPage.label("x2", "cq-spot-x2"));
            }
            final double box = r * 0.42;
            mark.setMinSize(box, box);
            mark.setMaxSize(box, box);
            mark.setPrefSize(box, box);
            final double rad = Math.toRadians(centre);
            mark.setLayoutX(Math.sin(rad) * r * 0.66 - box / 2);
            mark.setLayoutY(-Math.cos(rad) * r * 0.66 - box / 2);
            mark.setRotate(centre);
            g.getChildren().add(mark);
        }
        final Circle rim = new Circle(r);
        rim.getStyleClass().add("cq-rim");
        final Circle hub = new Circle(r * 0.16);
        hub.getStyleClass().add("cq-hub");
        g.getChildren().addAll(rim, hub);
        return g;
    }

    private static Node icon(final ChaosWheelOutcome o) {
        final String path = switch (o) {
            case BOOSTER, DOUBLE_BOOSTER -> PACK;
            case SHARDS, DOUBLE_SHARDS -> ConquestPage.GEM;
            case PLANESWALK -> ConquestPage.EMBLEM;
            case CHAOS -> CHAOS;
        };
        return ConquestPage.icon(path, "cq-spot-icon", 2.6);
    }

    // ------------------------------------------------------------------
    // Sobres y caos
    // ------------------------------------------------------------------

    private void booster(final ConquestRewardStep s) {
        final List<PaperCard> cards = new ArrayList<>();
        s.cards().forEach(c -> cards.add(c.getCard()));
        final Set<PaperCard> repeated = s.cards().stream().filter(ConquestReward::isDuplicate)
                .map(ConquestReward::getCard).collect(Collectors.toSet());
        final int back = s.cards().stream().filter(ConquestReward::isDuplicate).mapToInt(ConquestReward::getReplacementShards).sum();
        final String title = s.total() > 1 ? NeoText.get("conquest.booster.of", result.packName(), s.number(), s.total())
                : NeoText.get("conquest.booster", result.packName());
        final javafx.scene.Scene scene = overlay.getScene();
        overlay.setOnBackgroundClick(null);
        overlay.show(new PackOpening(title, back > 0 ? NeoText.get("conquest.booster.repeated", String.format("%,d", back))
                : NeoText.get("conquest.booster.allNew"), cards, c -> !repeated.contains(c),
                scene.getWidth(), scene.getHeight(), this::next));
    }

    private void chaosBattle() {
        overlay.setOnBackgroundClick(null);
        overlay.show(new ConfirmDialog(NeoText.get("conquest.chaos"),
                NeoText.get("conquest.chaos.text") + "\n\n" + NeoText.get("conquest.format.none.desc"),
                List.of(NeoText.get("conquest.chaos.no"), NeoText.get("conquest.fight")), 1, i -> {
                    if (i != null && i == 1) {
                        overlay.hide();
                        chaos.run();
                    } else {
                        next();
                    }
                }));
    }

    /** Solo capturas: pulsa lo que toque (girar, seguir, romper el sobre, revelar). */
    public static boolean testPress(final Overlay overlay) {
        final Node b = overlay.getContent() == null ? null : overlay.getContent().lookup(".btn-play");
        if (b instanceof Button button) {
            button.fire();
            return true;
        }
        for (final String id : List.of("#opening-seal", "#opening-reveal-all")) {
            if (overlay.getContent() != null && overlay.getContent().lookup(id) instanceof Button b2 && !b2.isDisabled()) {
                b2.fire();
                return true;
            }
        }
        return false;
    }
}
