package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.card.CardNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

/**
 * Solo pruebas ({@code -Dneo.conquest.mock=tour}): recorre Planar Conquest pulsando sus
 * botones como un jugador, tambien los de volver y los de confirmar. Las capturas ensenyan
 * que una pantalla se ve; esto, que se puede entrar, hacer algo y salir.
 *
 * <p>Cada paso se repite hasta que sale (lo que cambia la conquista corre en otro hilo) o
 * pasan ocho segundos, y entonces lo dice y para.
 */
public final class ConquestTour {

    private record Step(String name, BooleanSupplier what) {
    }

    private final Scene scene;
    private final Runnable emblems;
    private final Deque<Step> steps = new ArrayDeque<>();
    private int tries;
    private int done;

    /** @param emblems regala emblemas para poder viajar */
    public ConquestTour(final Scene scene, final Runnable emblems) {
        this.scene = scene;
        this.emblems = emblems;
    }

    public void run() {
        // Los comandantes: cambiar de planeswalker, el mazo y la vuelta
        press("conquest.door.party");
        on(ConquestPartyScreen.class);
        press("conquest.party.walkers");
        card(0);
        press("conquest.party.commanders");
        press("conquest.party.edit");
        on(DeckBuilderScreen.class);
        step("cerrar el editor", () -> button("common.back") || button("deck.close") || button("deck.done"));
        on(ConquestPartyScreen.class);
        press("common.back");
        on(ConquestMapScreen.class);
        // La coleccion: lo que no se puede exiliar, lo que si, y recuperarlo
        press("conquest.door.cards");
        on(ConquestCardsScreen.class);
        step("todas las cartas elegidas", () -> clickCards(99));
        press("conquest.cards.out");
        press("rogue.ok");
        press("conquest.cards.clear");
        step("buscar", () -> type("zz ninguna"));
        step("no sale nada", () -> all(CardNode.class).isEmpty());
        step("quitar la busqueda", () -> type(""));
        press("conquest.cards.exiled");
        press("conquest.cards.mine");
        press("common.back");
        on(ConquestMapScreen.class);
        // El Eter: sacar una, exiliarla y recuperarla
        press("conquest.door.aether");
        on(ConquestAetherScreen.class);
        press("conquest.aether.rarity.rare");
        press("conquest.aether.rarity.common");
        press("conquest.aether.pull");
        step("ha salido una carta", () -> !all(CardNode.class).isEmpty());
        press("common.back");
        on(ConquestMapScreen.class);
        press("conquest.door.cards");
        on(ConquestCardsScreen.class);
        card(0); // la nueva va delante
        press("conquest.cards.out");
        press("common.accept");
        press("conquest.cards.exiled");
        card(0);
        press("conquest.cards.back");
        press("common.accept");
        step("ya no esta exiliada", () -> all(CardNode.class).isEmpty());
        press("common.back");
        on(ConquestMapScreen.class);
        // Estadisticas
        press("conquest.door.stats");
        press("common.close");
        // Viajar: abrir un plano y volver
        step("emblemas de regalo", () -> {
            emblems.run();
            return true;
        });
        press("conquest.door.planes");
        on(ConquestPlanesScreen.class);
        tile(1);
        press("conquest.planes.unlock");
        press("conquest.planes.unlock.yes");
        on(ConquestMapScreen.class);
        press("conquest.door.planes");
        on(ConquestPlanesScreen.class);
        tile(1); // el 0 es siempre el plano en el que estas
        press("conquest.planes.go");
        on(ConquestMapScreen.class);
        // La lista: renombrar, volver a entrar y borrar
        press("common.back");
        on(ConquestHomeScreen.class);
        press("questPick.rename");
        step("escribir el nombre", () -> type("neo tour"));
        press("common.accept");
        step("renombrada", () -> all(javafx.scene.control.Label.class).stream().anyMatch(l -> "neo tour".equals(l.getText())));
        press("questPick.play");
        on(ConquestMapScreen.class);
        press("common.back");
        on(ConquestHomeScreen.class);
        press("conquest.new");
        on(ConquestNewScreen.class);
        tile(2);
        press("conquest.new.random");
        press("conquest.new.next");
        card(3);
        press("conquest.new.random");
        press("conquest.new.next");
        press("conquest.new.random");
        press("conquest.new.random");
        press("conquest.new.start");
        on(ConquestMapScreen.class);
        press("common.back");
        on(ConquestHomeScreen.class);
        press("questPick.delete");
        press("questPick.delete.yes");
        press("questPick.delete");
        press("questPick.delete.yes");
        // Sin ninguna, directo a empezar; y de ahi, al menu
        on(ConquestNewScreen.class);
        press("common.back");
        step("el menu", () -> !(scene.getRoot() instanceof RogueScreen));

        final Timeline clock = new Timeline();
        clock.getKeyFrames().add(new KeyFrame(Duration.millis(250), e -> tick(clock)));
        clock.setCycleCount(Animation.INDEFINITE);
        clock.play();
    }

    private void tick(final Timeline clock) {
        final Step s = steps.peek();
        if (s == null) {
            System.out.println("[tour] COMPLETO: " + done + " pasos");
            clock.stop();
            return;
        }
        boolean ok;
        try {
            ok = s.what().getAsBoolean();
        } catch (final RuntimeException e) {
            e.printStackTrace();
            ok = false;
        }
        if (ok) {
            System.out.println("[tour] ok: " + s.name());
            steps.poll();
            tries = 0;
            done++;
        } else if (++tries > 32) {
            System.out.println("[tour] FALLO en: " + s.name() + " (pantalla: "
                    + scene.getRoot().getClass().getSimpleName() + ")");
            clock.stop();
        }
    }

    // ------------------------------------------------------------------

    private void step(final String name, final BooleanSupplier what) {
        steps.add(new Step(name, what));
    }

    private void on(final Class<?> screen) {
        step("en " + screen.getSimpleName(), () -> screen.isInstance(scene.getRoot()));
    }

    private void press(final String key) {
        step(key, () -> button(key));
    }

    private void card(final int index) {
        step("carta " + index, () -> clickOne(all(CardNode.class), index));
    }

    private void tile(final int index) {
        step("plano " + index, () -> {
            final List<Node> tiles = new ArrayList<>(scene.getRoot().lookupAll(".cq-planet"));
            return clickOne(tiles, index);
        });
    }

    private boolean clickCards(final int max) {
        final List<CardNode> cards = all(CardNode.class);
        cards.stream().limit(max).forEach(ConquestTour::click);
        return !cards.isEmpty();
    }

    private static boolean clickOne(final List<? extends Node> nodes, final int index) {
        if (nodes.size() <= index) {
            return false;
        }
        click(nodes.get(index));
        return true;
    }

    private static void click(final Node n) {
        n.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, true, false, true, null));
    }

    private boolean type(final String text) {
        final List<TextField> fields = all(TextField.class);
        if (fields.isEmpty()) {
            return false;
        }
        fields.get(fields.size() - 1).setText(text);
        return true;
    }

    /** Pulsa el boton que se ve con ese texto; lo de una capa de encima, primero. */
    private boolean button(final String key) {
        final String text = NeoText.get(key);
        final int hole = text.indexOf('{');
        final List<Button> all = all(Button.class);
        for (int i = all.size() - 1; i >= 0; i--) {
            final Button b = all.get(i);
            final String t = b.getText() == null ? "" : b.getText();
            if (!b.isDisabled() && (hole < 0 ? t.equals(text) : t.startsWith(text.substring(0, hole)))) {
                b.fire();
                return true;
            }
        }
        return false;
    }

    private <T extends Node> List<T> all(final Class<T> type) {
        final List<T> out = new ArrayList<>();
        collect(scene.getRoot(), type, out);
        return out;
    }

    private static <T extends Node> void collect(final Node n, final Class<T> type, final List<T> out) {
        if (!n.isVisible()) {
            return;
        }
        if (type.isInstance(n)) {
            out.add(type.cast(n));
        }
        if (n instanceof Parent p) {
            p.getChildrenUnmodifiable().forEach(c -> collect(c, type, out));
        }
    }
}
