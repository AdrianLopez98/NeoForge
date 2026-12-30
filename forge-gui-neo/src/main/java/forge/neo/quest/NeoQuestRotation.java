package forge.neo.quest;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.game.QuestSets;
import forge.gamemodes.quest.QuestController;
import forge.gamemodes.quest.QuestEventDifficulty;
import forge.gamemodes.quest.data.GameFormatQuest;
import forge.item.InventoryItem;
import forge.item.InventoryItemFromSet;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.neo.ascent.AscentPool;
import forge.neo.deck.SetRotation;

/**
 * RETIRAR EXPANSIONES DE UNA QUEST (Discord, 30-12-2026, RecycledDoom), y volver a meterlas. Solo en las que se
 * crearon con unas expansiones elegidas: en una con todo Magic no hay rotacion que valga.
 *
 * <p>Retirada, la expansion sale del formato de la Quest ({@link QuestSets}): la tienda, los premios y los rivales
 * dejan de usarla solos, que es donde Forge lo mira. Tus cartas no se tocan; lo que no se puede es jugarlas, y eso
 * se comprueba en {@link NeoQuest#problemWith}, donde se miran todos los mazos. Que estan retiradas (y no sin
 * desbloquear) se apunta al lado de la partida, {@code <nombre>.neo-rotacion}.
 *
 * <p>En un mundo con sus propias expansiones mandan las del mundo, y la rotacion espera a que vuelvas.
 *
 * <p>El juego lo propone cuando los rivales suben de nivel ({@link #due}), una vez por subida. Sin JavaFX.
 */
public final class NeoQuestRotation {

    private NeoQuestRotation() {
    }

    static final String SUFFIX = ".neo-rotacion";

    /** Lo de la Quest cargada, para no leer el fichero en cada carta. */
    private static String cachedName;
    private static long cachedTime;
    private static Set<String> cachedRetired = Set.of();
    private static String cachedTier = "";

    private static File file(final String name) {
        return new File(ForgeConstants.QUEST_SAVE_DIR, name + SUFFIX);
    }

    static void deleteSaved(final String name) {
        try {
            Files.deleteIfExists(file(name).toPath());
        } catch (final IOException | RuntimeException e) {
            System.err.println("[rotacion] no se ha podido borrar: " + e);
        }
    }

    private static synchronized void read() {
        final String name = NeoQuest.isActive() ? FModel.getQuest().getName() : null;
        final File f = name == null ? null : file(name);
        final long time = f == null || !f.isFile() ? 0 : f.lastModified() + f.length();
        if (name != null && name.equals(cachedName) && time == cachedTime) {
            return;
        }
        cachedName = name;
        cachedTime = time;
        cachedTier = "";
        final Set<String> out = new TreeSet<>();
        if (time != 0) {
            try {
                for (final String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                    if (line.startsWith("tier=")) {
                        cachedTier = line.substring(5).trim();
                    } else if (!line.isBlank()) {
                        out.add(line.trim());
                    }
                }
            } catch (final IOException | RuntimeException e) {
                System.err.println("[rotacion] no se ha podido leer: " + e);
            }
        }
        cachedRetired = out;
    }

    private static synchronized void write(final Set<String> retired, final String tier) {
        final StringBuilder s = new StringBuilder("tier=").append(tier).append('\n');
        retired.forEach(c -> s.append(c).append('\n'));
        try {
            Files.write(file(FModel.getQuest().getName()).toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
        } catch (final IOException | RuntimeException e) {
            System.err.println("[rotacion] no se ha podido guardar: " + e);
        }
        cachedName = null;
    }

    private static GameFormatQuest format() {
        return NeoQuest.isActive() ? FModel.getQuest().getMainFormat() : null;
    }

    /** Las retiradas, por codigo. */
    public static Set<String> retired() {
        read();
        return cachedRetired;
    }

    /** Las retiradas, para volver a meterlas. */
    public static List<CardEdition> retiredSets() {
        final List<CardEdition> out = new ArrayList<>();
        for (final String c : retired()) {
            final CardEdition e = FModel.getMagicDb().getEditions().get(c);
            if (e != null) {
                out.add(e);
            }
        }
        return out;
    }

    /** Si aqui y ahora mandan las expansiones de la Quest (y no las del mundo en que estas). */
    private static boolean inForce() {
        return NeoQuest.isActive() && FModel.getQuest().getWorldFormat() == null && NeoQuest.chosenSets() != null;
    }

    /** Si hay algo que retirar o que devolver. */
    public static boolean available() {
        return inForce() && (!retired().isEmpty() || options().size() > 1);
    }

    /** Las que se juegan ahora, la que mas cartas tuyas tiene primero. */
    public static List<SetRotation.Option> options() {
        final List<CardEdition> sets = new ArrayList<>();
        if (inForce()) {
            for (final String c : format().getAllowedSetCodes()) {
                final CardEdition e = FModel.getMagicDb().getEditions().get(c);
                if (e != null) {
                    sets.add(e);
                }
            }
        }
        return sets.isEmpty() ? List.of() : SetRotation.options(sets, NeoQuest.collection());
    }

    public static Set<String> suggested() {
        return SetRotation.suggest(options(), r -> problem(r) == null);
    }

    private static Set<String> left(final Set<String> retire) {
        final Set<String> out = new TreeSet<>(format().getAllowedSetCodes());
        out.removeAll(retire);
        return out;
    }

    /** Por que no se pueden retirar esas: la clave del texto, o null. */
    public static String problem(final Set<String> retire) {
        if (retire.isEmpty()) {
            return null;
        }
        final Set<String> left = left(retire);
        if (left.isEmpty()) {
            return "rotation.problem.none";
        }
        final AscentPool pool = AscentPool.sets(left);
        if (!NeoQuest.hasPacks(pool)) {
            return "league.problem.noPacks";
        }
        if (NeoQuest.modalidad() != NeoQuest.Modalidad.COMMANDER) {
            return null;
        }
        final Set<String> all = new TreeSet<>(retired());
        all.addAll(retire);
        for (final Map.Entry<PaperCard, Integer> e : NeoQuest.collection()) {
            if (e.getKey().getRules().canBeCommander() && !SetRotation.isOut(e.getKey(), left, all)) {
                return null;
            }
        }
        return "rotation.problem.commander";
    }

    /** Cuantas cartas del mazo con el que juegas se quedarian fuera. */
    public static int lost(final Set<String> retire) {
        final Set<String> all = new TreeSet<>(retired());
        all.addAll(retire);
        return SetRotation.lost(NeoQuest.currentDeck(), left(retire), all);
    }

    /** Las de una lista de golpe: mirar el fichero una vez por carta seria tirar tiempo. */
    public static java.util.function.Predicate<PaperCard> out() {
        final Set<String> gone = retired();
        if (gone.isEmpty() || !inForce()) {
            return c -> false;
        }
        final Set<String> active = Set.copyOf(format().getAllowedSetCodes());
        return c -> SetRotation.isOut(c, active, gone);
    }

    public static boolean isOut(final PaperCard card) {
        return !retired().isEmpty() && inForce()
                && SetRotation.isOut(card, format().getAllowedSetCodes(), retired());
    }

    /** La primera carta del mazo que no se puede jugar por esto, o null. */
    static PaperCard firstOut(final Deck deck) {
        if (deck != null && !retired().isEmpty()) {
            final java.util.function.Predicate<PaperCard> gone = out();
            for (final Map.Entry<PaperCard, Integer> e : deck.getAllCardsInASinglePool()) {
                if (gone.test(e.getKey())) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    /** Retira esas. Falso si no se puede ({@link #problem}). */
    public static synchronized boolean retire(final Set<String> codes) {
        if (!inForce() || codes.isEmpty() || problem(codes) != null) {
            return false;
        }
        final Set<String> out = new TreeSet<>(retired());
        for (final String c : codes) {
            if (QuestSets.remove(format(), c)) {
                out.add(c);
            }
        }
        write(out, NeoQuest.tier().name());
        clearShop();
        NeoQuest.save();
        return true;
    }

    /** La vuelve a meter, sin gastar nada. */
    public static synchronized boolean restore(final String code) {
        final Set<String> out = new TreeSet<>(retired());
        if (!inForce() || !out.remove(code)) {
            return false;
        }
        QuestSets.add(format(), code);
        write(out, cachedTier.isEmpty() ? NeoQuest.tier().name() : cachedTier);
        NeoQuest.save();
        return true;
    }

    /** Fuera de la tienda lo que ya estaba a la venta de una retirada. Lo demas se queda: no es otra tienda gratis. */
    private static void clearShop() {
        final QuestController q = FModel.getQuest();
        final List<InventoryItem> gone = new ArrayList<>();
        final Map<InventoryItem, Integer> count = new java.util.HashMap<>();
        for (final Map.Entry<InventoryItem, Integer> e : q.getAssets().getShopList()) {
            final InventoryItem i = e.getKey();
            if (i instanceof PaperCard ? isOut((PaperCard) i)
                    : i instanceof InventoryItemFromSet && retired().contains(((InventoryItemFromSet) i).getEdition())) {
                gone.add(i);
                count.put(i, e.getValue());
            }
        }
        gone.forEach(i -> q.getAssets().getShopList().remove(i, count.get(i)));
    }

    /**
     * Si toca proponerlo: los rivales acaban de subir de nivel y hay algo que retirar. La primera vez que se mira
     * una Quest solo se apunta por donde va, para no preguntar por subidas de hace meses.
     */
    public static boolean due() {
        if (!inForce()) {
            return false;
        }
        read();
        final QuestEventDifficulty now = NeoQuest.tier();
        if (cachedTier.isEmpty()) {
            write(cachedRetired, now.name());
            return false;
        }
        boolean up;
        try {
            up = now.compareTo(QuestEventDifficulty.valueOf(cachedTier)) > 0;
        } catch (final IllegalArgumentException e) {
            up = false;
        }
        return up && options().size() > 1;
    }

    /** Ya se ha preguntado por esta subida, se haya dicho lo que se haya dicho. */
    public static void asked() {
        if (NeoQuest.isActive()) {
            read();
            write(cachedRetired, NeoQuest.tier().name());
        }
    }
}
