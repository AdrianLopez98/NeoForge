package forge.neo.quest;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import forge.deck.Deck;
import forge.gamemodes.quest.QuestController;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

/**
 * <b>Lo que un mazo de la Quest lleva en sus etiquetas</b>: su funda
 * ({@code NeoLook}), el arte de sus fichas ({@code TokenArt}), los deseos de arte
 * ({@code ArtWishes}) y de que enlace vino ({@code DeckSource}).
 *
 * <p>En un {@code .dck} las guarda Forge; pero los mazos de la Quest van dentro
 * del {@code .dat}, y su conversor solo escribe el nombre y las secciones: al
 * volver a abrirla se habian perdido, sin decir nada (23-12-2026). Es el mismo
 * hueco que la portada, y se tapa igual: ver {@link QuestCovers}. Van al lado,
 * en {@code <quest>/<nombre>.neo-etiquetas}, se escriben en cada
 * {@link NeoQuest#save} y se devuelven en {@link NeoQuest#load}.
 */
public final class QuestDeckTags {

    private QuestDeckTags() {
    }

    /** Las nuestras, y solo estas: un mazo traido de otro modo puede llevar otras que aqui no pintan nada. */
    private static final String[] KEPT = {"neo-sleeve=", "neo-token=", "neo-art:", "neo-source:"};

    /** Va en {@code NeoQuest.SIDE_FILES}, que lo mueve al renombrar la Quest. */
    static final String SUFFIX = ".neo-etiquetas";

    private static File fileOf(final String questName) {
        return new File(ForgeConstants.QUEST_SAVE_DIR, questName + SUFFIX);
    }

    private static boolean kept(final String tag) {
        for (final String start : KEPT) {
            if (tag != null && tag.regionMatches(true, 0, start, 0, start.length())) {
                return true;
            }
        }
        return false;
    }

    /** Apunta las etiquetas de cada mazo de la Quest cargada. */
    public static synchronized void sync() {
        try {
            if (!NeoQuest.isActive() || FModel.getQuest().getMyDecks() == null) {
                return;
            }
            final QuestController q = FModel.getQuest();
            final Properties out = new Properties();
            for (final Deck d : q.getMyDecks()) {
                if (d == null || d.getName() == null) {
                    continue;
                }
                final List<String> tags = new ArrayList<>();
                for (final String tag : d.getTags()) {
                    if (kept(tag)) {
                        tags.add(tag);
                    }
                }
                if (!tags.isEmpty()) {
                    out.setProperty(d.getName(), String.join("\n", tags));
                }
            }
            final File f = fileOf(q.getName());
            if (out.isEmpty()) {
                Files.deleteIfExists(f.toPath());
                return;
            }
            try (Writer w = new OutputStreamWriter(Files.newOutputStream(f.toPath()), StandardCharsets.UTF_8)) {
                out.store(w, "NeoForge: sleeves and token art of this Quest's decks (Forge's .dat does not keep them)");
            }
        } catch (final IOException | RuntimeException e) {
            // Es un adorno: no puede tumbar el guardado de la Quest.
            System.out.println("[quest] no se han podido apuntar las etiquetas de los mazos: " + e);
        }
    }

    /** Se las devuelve a los mazos de la Quest recien cargada. */
    public static synchronized void restore() {
        try {
            final QuestController q = FModel.getQuest();
            if (q == null || q.getMyDecks() == null || q.getName() == null) {
                return;
            }
            final File f = fileOf(q.getName());
            if (!f.isFile()) {
                return;
            }
            final Properties in = new Properties();
            try (Reader r = new InputStreamReader(Files.newInputStream(f.toPath()), StandardCharsets.UTF_8)) {
                in.load(r);
            }
            for (final String name : in.stringPropertyNames()) {
                final Deck d = q.getMyDecks().get(name);
                // Si algun dia Forge las guarda, mandan las suyas.
                if (d == null || d.getTags().stream().anyMatch(QuestDeckTags::kept)) {
                    continue;
                }
                for (final String tag : in.getProperty(name, "").split("\n")) {
                    if (kept(tag)) {
                        d.getTags().add(tag);
                    }
                }
            }
        } catch (final IOException | RuntimeException e) {
            System.out.println("[quest] no se han podido leer las etiquetas de los mazos: " + e);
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
            System.out.println("[quest] no se han podido borrar las etiquetas de los mazos: " + e);
        }
    }
}
