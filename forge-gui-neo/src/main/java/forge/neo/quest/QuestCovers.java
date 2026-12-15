package forge.neo.quest;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;

import forge.deck.Deck;
import forge.gamemodes.quest.QuestController;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

/**
 * <b>La portada de los mazos de la Quest, que Forge no guarda</b> (Discord,
 * 09-12-2026: <i>"after setting a card as deck cover, when I continue the save
 * later, the deck cover gets changed with a random card among the highest mana
 * cost cards"</i>).
 *
 * <p>La portada vive en las cartas clave del mazo ({@code KeyCards}, ver
 * {@link forge.neo.deck.DeckCover}). En un {@code .dck} se guardan; pero los
 * mazos de la Quest van dentro del {@code .dat}, y el conversor de Forge
 * ({@code QuestDataIO.DeckToXml}) solo escribe el nombre y las secciones. Al
 * volver a abrir la Quest el mazo llega sin claves y {@code DeckCover} cae en la
 * de mayor coste. El fichero de Forge no se toca (regla de oro): las claves se
 * apuntan al lado, en {@code <quest>/<nombre>.neo-portadas}, como el Coliseo o
 * la vida baja.
 *
 * <p>Se escribe en cada {@link NeoQuest#save}, que es por donde pasan TODOS los
 * guardados de un mazo (el almacen de {@link QuestDeckContext}, PC y Android), y
 * se vuelve a poner al cargar ({@link NeoQuest#load}). Si se borra, solo se
 * pierden las portadas.
 */
public final class QuestCovers {

    private QuestCovers() {
    }

    /** Separa las cartas clave de un mazo: ninguna carta lo lleva en el nombre. */
    private static final String SEP = "|";

    /** Lo que se le pone al nombre de la Quest; va en {@code NeoQuest.SIDE_FILES}, que lo mueve al renombrarla. */
    static final String SUFFIX = ".neo-portadas";

    private static File fileOf(final String questName) {
        return new File(ForgeConstants.QUEST_SAVE_DIR, questName + SUFFIX);
    }

    /** Apunta las cartas clave de cada mazo de la Quest cargada. */
    public static synchronized void sync() {
        try {
            if (!NeoQuest.isActive()) {
                return;
            }
            final QuestController q = FModel.getQuest();
            if (q.getMyDecks() == null) {
                return;
            }
            final Properties out = new Properties();
            for (final Deck d : q.getMyDecks()) {
                final List<String> keys = d == null ? null : d.getKeyCards();
                if (keys != null && !keys.isEmpty() && d.getName() != null) {
                    out.setProperty(d.getName(), String.join(SEP, keys));
                }
            }
            final File f = fileOf(q.getName());
            if (out.isEmpty()) {
                Files.deleteIfExists(f.toPath());
                return;
            }
            try (Writer w = new OutputStreamWriter(Files.newOutputStream(f.toPath()), StandardCharsets.UTF_8)) {
                out.store(w, "NeoForge: deck covers of this Quest (Forge's .dat does not keep them)");
            }
        } catch (final IOException | RuntimeException e) {
            // Es un adorno: no puede tumbar el guardado de la Quest.
            System.out.println("[quest] no se han podido apuntar las portadas: " + e);
        }
    }

    /**
     * Devuelve las cartas clave a los mazos de la Quest recien cargada. Solo a
     * los que llegan sin ninguna: si algun dia Forge las guarda, mandan las suyas.
     *
     * @return cuantos mazos han recuperado su portada
     */
    public static synchronized int restore() {
        try {
            final QuestController q = FModel.getQuest();
            if (q == null || q.getMyDecks() == null || q.getName() == null) {
                return 0;
            }
            final File f = fileOf(q.getName());
            if (!f.isFile()) {
                return 0;
            }
            final Properties in = new Properties();
            try (Reader r = new InputStreamReader(Files.newInputStream(f.toPath()), StandardCharsets.UTF_8)) {
                in.load(r);
            }
            int n = 0;
            for (final String name : in.stringPropertyNames()) {
                final Deck d = q.getMyDecks().get(name);
                if (d == null || !d.getKeyCards().isEmpty()) {
                    continue;
                }
                for (final String card : in.getProperty(name, "").split(java.util.regex.Pattern.quote(SEP))) {
                    if (!card.isBlank()) {
                        d.addKeyCard(card);
                    }
                }
                n++;
            }
            return n;
        } catch (final IOException | RuntimeException e) {
            System.out.println("[quest] no se han podido leer las portadas: " + e);
            return 0;
        }
    }

    /** Al borrar una Quest, o al empezar otra con su nombre. */
    static synchronized void deleteSaved(final String questName) {
        if (questName == null || questName.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(fileOf(questName).toPath());
        } catch (final IOException | RuntimeException e) {
            System.out.println("[quest] no se ha podido borrar las portadas: " + e);
        }
    }
}
