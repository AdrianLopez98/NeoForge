package forge.neo.quest;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

/**
 * <b>Rivales clasicos de Forge</b> en una Quest de Commander (Discord,
 * 28-11-2026: <i>"I've just found the random generation in Forge charming. I
 * love seeing bad cards getting played. And I love not knowing what to
 * expect"</i>).
 *
 * <p>De fabrica los rivales de una Quest de Commander los monta
 * {@link NeoCommanderDuels} con mazos de verdad. Con esta marca,
 * {@code NeoQuest.generateDuels} devuelve los de Forge tal cual: mazos al azar
 * del color del comandante, en todos los niveles. Marcado al crear la Quest y
 * atado a ella, como {@link QuestRivalSets}; se guarda al lado de la partida
 * ({@code <nombre>.neo-rivales-clasicos}).
 */
public final class QuestClassicRivals {

    private QuestClassicRivals() {
    }

    static final String SUFFIX = ".neo-rivales-clasicos";

    private static File fileOf(final String questName) {
        return new File(ForgeConstants.QUEST_SAVE_DIR, questName + SUFFIX);
    }

    /** La marca, al crear la Quest. */
    public static synchronized void set(final String questName, final boolean on) {
        if (questName == null || questName.isBlank()) {
            return;
        }
        final File f = fileOf(questName);
        try {
            if (on) {
                // Files.write y no writeString: Android por debajo de la API 33.
                Files.write(f.toPath(), "on\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } else {
                Files.deleteIfExists(f.toPath());
            }
        } catch (final IOException | RuntimeException e) {
            System.err.println("[quest] no se ha podido guardar lo de los rivales clasicos: " + e);
        }
    }

    static synchronized void deleteSaved(final String questName) {
        set(questName, false);
    }

    /** Si la Quest cargada lo tiene marcado. */
    public static boolean isOn() {
        try {
            final String name = FModel.getQuest() == null ? null : FModel.getQuest().getName();
            return name != null && !name.isBlank() && fileOf(name).isFile();
        } catch (final RuntimeException e) {
            return false;
        }
    }
}
