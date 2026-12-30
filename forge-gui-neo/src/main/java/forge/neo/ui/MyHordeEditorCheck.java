package forge.neo.ui;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import forge.deck.Deck;
import forge.neo.NeoSettings;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;
import forge.neo.horde.MyHordes;
import forge.neo.match.NeoFormat;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

/**
 * El recorrido de {@link MyHordeEditor} por dentro de {@link HordeScreen}, a clics:
 * crear, elegir ficha y portada, guardar, volver a abrir, cambiar y borrar. Lo
 * llama {@code myhordecheck}.
 */
public final class MyHordeEditorCheck {

    private final BiConsumer<Boolean, String> check;
    private HordeScreen screen;

    private MyHordeEditorCheck(final BiConsumer<Boolean, String> check) {
        this.check = check;
    }

    public static void run(final BiConsumer<Boolean, String> check) throws Exception {
        final File dir = Files.createTempDirectory("hordas-pantalla").toFile();
        System.setProperty("neo.horde.dir", dir.getPath());
        final CompletableFuture<Void> up = new CompletableFuture<>();
        Platform.setImplicitExit(false);
        Platform.startup(() -> up.complete(null));
        up.get(30, TimeUnit.SECONDS);
        try {
            new MyHordeEditorCheck(check).walk(dir);
        } catch (final Exception e) {
            e.printStackTrace();
            check.accept(false, "el recorrido se ha cortado: " + e);
        } finally {
            // Si no, con una prueba en rojo el proceso no se cierra nunca.
            Platform.exit();
        }
    }

    private void walk(final File dir) throws Exception {
        on(() -> {
            screen = new HordeScreen(150, new HordeScreen.Actions() {
                @Override
                public void start(final Horde horde, final HordeBattle.Level level, final HordeBattle.Size size,
                                  final HordeBattle.Life life, final NeoFormat format, final Deck deck,
                                  final java.util.List<Deck> allies) {
                }

                @Override
                public void back() {
                }
            });
            new Scene(screen, 1600, 900);
            screen.showMore();
            return null;
        });
        MyHordes.delete(Horde.all().get(0));
        on(() -> {
            screen.showMore();
            click("#my-horde-new");
            return null;
        });
        check.accept(on(() -> find("#my-horde-editor") != null && save().isDisabled()), "se abre vacio y no deja guardar");
        on(() -> {
            list().setText("4 Goblin Guide\n4 Goblin Chieftain\n4 Raging Goblin\n1 Siege-Gang Commander\n1 Mold Demon\n10 Mountain\n");
            name().setText("Borg");
            return null;
        });
        check.accept(on(() -> save().isDisabled()), "recien escrito no se puede guardar hasta que lo lea");
        waitFor(() -> !save().isDisabled());
        check.accept(on(() -> !save().isDisabled() && skip().isVisible() && skip().isSelected()),
                "al leerlo si, y ofrece dejar fuera la que no sabe usar");
        check.accept(on(() -> screen.lookupAll(".deck-tile:selected").size() >= 2), "con portada y ficha ya puestas");
        on(() -> {
            click("#my-horde-token-b_2_2_zombie");
            ((Button) find("#my-horde-share-MANY")).fire();
            save().fire();
            return null;
        });
        final Horde saved = MyHordes.list().size() == 1 ? MyHordes.list().get(0) : null;
        check.accept(saved != null && saved.cardCount() == 13 && !saved.getCards().containsKey("Mold Demon")
                && saved.getTokens().containsKey("b_2_2_zombie") && saved.getTokens().size() == 2
                && saved.getShare() == MyHordes.Share.MANY && saved.tokenCount() > saved.cardCount() * 2,
                "guarda las 13 cartas y las dos fichas: " + (saved == null ? null : saved.getCards() + " " + saved.getTokens()));
        check.accept(saved != null && saved.getId().equals(NeoSettings.get("horde.id", ""))
                && on(() -> find("#my-horde-editor") == null && find("#horde-more").lookupAll(".deck-tile-name").toString().contains("Borg")),
                "y se queda elegida en la pantalla");
        final Horde open = saved;
        on(() -> {
            screen.editMine(open);
            return null;
        });
        waitFor(() -> !save().isDisabled());
        on(() -> {
            name().setText("Borg 2");
            save().fire();
            return null;
        });
        final Horde again = MyHordes.list().get(0);
        check.accept(MyHordes.list().size() == 1 && again.getName().equals("Borg 2") && again.getCards().equals(saved.getCards())
                && again.getTokens().equals(saved.getTokens()) && again.getFace().equals(saved.getFace()) && dir.list().length == 1,
                "al cambiarle solo el nombre, lo demas sigue igual y no quedan dos");
        on(() -> {
            screen.editMine(again);
            ((Button) find("#my-horde-delete")).fire();
            return null;
        });
        check.accept(MyHordes.list().size() == 1, "borrar pregunta antes");
        on(() -> {
            final Node dialog = find(".dialog");
            Button last = null;
            for (final Node b : dialog.lookupAll(".button")) {
                last = (Button) b;
            }
            last.fire();
            return null;
        });
        check.accept(MyHordes.list().isEmpty() && NeoSettings.get("horde.id", "").equals(Horde.all().get(0).getId()),
                "y al decir que si se borra y vuelve a la primera");
    }

    /** Con la pantalla ya colocada: lo de dentro de un ScrollPane no se encuentra antes. */
    private Node find(final String id) {
        screen.applyCss();
        screen.layout();
        return screen.lookup(id);
    }

    private Button save() {
        return (Button) find("#my-horde-save");
    }

    private TextArea list() {
        return (TextArea) find("#my-horde-list");
    }

    private TextField name() {
        return (TextField) find("#my-horde-name");
    }

    private CheckBox skip() {
        return (CheckBox) find("#my-horde-skip");
    }

    private void click(final String id) {
        final Node n = find(id);
        n.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 5, 5, 5, 5, MouseButton.PRIMARY, 1, false, false, false, false,
                false, false, false, true, false, true, null));
    }

    private void waitFor(final BooleanSupplier ready) throws Exception {
        for (int i = 0; i < 100 && !on(ready::getAsBoolean); i++) {
            Thread.sleep(100);
        }
    }

    private static <T> T on(final Supplier<T> what) throws Exception {
        final CompletableFuture<T> out = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                out.complete(what.get());
            } catch (final Throwable e) {
                out.completeExceptionally(e);
            }
        });
        return out.get(60, TimeUnit.SECONDS);
    }
}
