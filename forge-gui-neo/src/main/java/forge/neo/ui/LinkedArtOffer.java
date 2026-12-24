package forge.neo.ui;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import forge.deck.Deck;
import forge.neo.NeoText;
import forge.neo.card.CardImages;
import forge.neo.deck.LinkedArt;

/**
 * La pregunta de los dibujos propios de un mazo de Archidekt, y su bajada en
 * segundo plano ({@link LinkedArt}). Se pregunta porque baja megas y cambia
 * como se ven cartas tuyas: el mazo de otro puede traer cualquier cosa.
 *
 * <p>El mazo entra SIEMPRE, se diga lo que se diga y sin esperar a los dibujos.
 */
final class LinkedArtOffer {

    private LinkedArtOffer() {
    }

    /**
     * Pregunta si hay alguno por poner, y luego sigue con {@code next}. Sin
     * ninguno, {@code next} directamente: actualizar un mazo que no ha cambiado
     * de dibujos no pregunta nada.
     */
    static void then(final Overlay overlay, final List<LinkedArt.Art> art, final Deck deck, final Runnable next) {
        final List<LinkedArt.Art> pending = LinkedArt.pending(art, deck);
        if (pending.isEmpty()) {
            next.run();
            return;
        }
        overlay.setOnBackgroundClick(null);
        overlay.show(new ConfirmDialog(NeoText.get("deck.art.title"),
                NeoText.get("deck.art.ask", pending.size(), LinkedArt.megabytes(pending)),
                List.of(NeoText.get("deck.art.yes"), NeoText.get("deck.art.no")), 0,
                choice -> {
                    overlay.hide();
                    next.run();
                    if (choice == 0) {
                        start(pending);
                    }
                }));
    }

    private static void start(final List<LinkedArt.Art> arts) {
        final Thread t = new Thread(() -> {
            final int done = LinkedArt.download(arts, LinkedArtOffer::install);
            javafx.application.Platform.runLater(() ->
                    Toast.show(NeoText.get("deck.art.done", done, arts.size())));
        }, "neo-deck-art");
        t.setDaemon(true);
        t.start();
    }

    /** Por el mismo camino que la imagen que eliges tu: recorte, tamanyo y recarga. */
    static boolean install(final String key, final byte[] image, final String extension) throws java.io.IOException {
        final File tmp = File.createTempFile("neo-art", extension);
        try {
            Files.write(tmp.toPath(), image);
            return CardImages.useOwnImage(key, tmp) != null;
        } finally {
            Files.deleteIfExists(tmp.toPath());
        }
    }
}
