package forge.neo.conquest;

import forge.gamemodes.planarconquest.ConquestData;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.deck.AcquiredBook;
import java.io.File;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * <b>Cuando desbloqueaste cada carta de la conquista</b>, para "lo ultimo primero"
 * en el editor de mazos (Discord, 26-12-2026). Lo mismo que {@code QuestAcquired}:
 * Forge solo sabe si una carta es "nueva" desde que miraste la coleccion.
 *
 * <p>Se cuenta al abrir la conquista (lo que hay, sin hora) y cada vez que se lee
 * el mapa, que es a donde se vuelve tras una batalla, la ruleta o el Eter. El
 * fichero va DENTRO de la carpeta de la conquista: se renombra y se borra con ella.
 * Lo exiliado sigue contando como desbloqueado: recuperarlo no lo hace nuevo.
 */
final class ConquestAcquired {

    private static final String FILE = "neo-adquiridas.txt";
    private static final AcquiredBook book = new AcquiredBook();
    /** De que carpeta es lo que hay en {@link #book}; null obliga a releer. */
    private static File owner;

    private ConquestAcquired() {
    }

    static synchronized void sync() {
        try {
            final ConquestData data = FModel.getConquest().getModel();
            if (data == null) {
                return;
            }
            boolean rebase = false;
            if (!data.getDirectory().equals(owner)) {
                owner = data.getDirectory();
                book.read(new File(owner, FILE));
                rebase = book.isEmpty();
            }
            final Map<String, Integer> counts = new HashMap<>();
            for (final PaperCard c : data.getUnlockedCards()) {
                counts.merge(key(c), 1, Integer::sum);
            }
            book.update(counts, rebase, System.currentTimeMillis());
            book.write();
        } catch (final RuntimeException e) {
            // Es un orden, un adorno: no puede tumbar el modo.
            System.out.println("[conquest] registro de cartas conseguidas: " + e);
        }
    }

    /** Cuando entro esa carta (milisegundos), o 0 si no se sabe. */
    static long at(final PaperCard card) {
        return book.stampOf(key(card));
    }

    /** Se abre otra, o se borra una: lo de memoria ya no vale. */
    static synchronized void forget() {
        owner = null;
        book.read(null);
    }

    private static String key(final PaperCard card) {
        return card.getName().toLowerCase(Locale.ROOT);
    }
}
