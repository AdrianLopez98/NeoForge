package forge.neo.adventure;

import forge.adventure.util.Current;
import forge.deck.Deck;
import forge.neo.deck.DeckEditor;
import forge.neo.ui.DeckBuilderScreen;
import javafx.application.Platform;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * editar un mazo del Adventure abre el deck builder de NeoForge.
 *
 * <p>{@code -Dneo.adventure.editor=false} lo apaga y se usa el suyo.
 */
public final class NeoDeckBridge {

    private NeoDeckBridge() {
    }

    private static final boolean ON =
            !"false".equalsIgnoreCase(System.getProperty("neo.adventure.editor"))
                    && NeoDuelBridge.enabled();

    public static boolean enabled() {
        return ON;
    }

    /** El ultimo contexto abierto, para la autoprueba. */
    static volatile AdventureDeckContext lastContext;

    /** Lo llama DeckEditScene.enter() desde el hilo de libGDX. */
    public static void open(final Runnable backToAdventure) {
        // Lo que acabas de ganar tiene que contar ya como "lo ultimo", no
        // dentro de tres segundos.
        AcquiredLedger.syncNow();
        final AdventureDeckContext context = new AdventureDeckContext(Current.player());
        lastContext = context;
        final Deck deck = context.currentDeck();
        NeoDuelBridge.log("abriendo nuestro editor con el mazo " + (deck == null ? "?" : deck.getName())
                + " y " + context.pool().size() + " cartas distintas en la coleccion");
        NeoWindow.takeOver();
        // Devolver la ventana una sola vez. 28-12-2026: con GdxWait el hilo de
        // JavaFX sigue atendiendo clics mientras espera; dos "Salir" seguidos
        // (uno durante el guardado) devolvian la ventana dos veces y el
        // Adventure volvia una escena de mas.
        final AtomicBoolean gone = new AtomicBoolean();
        final Runnable giveBack = () -> {
            if (gone.compareAndSet(false, true)) {
                NeoWindow.giveBack(backToAdventure);
            }
        };
        Platform.runLater(() -> {
            try {
                final DeckEditor editor = DeckEditor.copyOf(context, deck);
                final DeckBuilderScreen screen = new DeckBuilderScreen(editor, NeoWindow.cardWidth(), giveBack);
                NeoWindow.show(screen, "NeoForge · Adventure · " + deck.getName());
                // Las teclas del duelo no valen aqui.
                NeoWindow.scene().setOnKeyPressed(null);
                NeoWindow.scene().setOnKeyReleased(null);
            } catch (final Throwable e) {
                NeoDuelBridge.log("no se pudo abrir nuestro editor: " + e);
                e.printStackTrace();
                giveBack.run();
            }
        });
    }
}
