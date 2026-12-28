package forge.neo.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.tuple.Pair;

import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.CustomLimited;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;
import forge.item.generation.BoosterGenerator;
import forge.item.generation.IUnOpenedProduct;
import forge.util.MyRandom;

/**
 * Los sobres de un cubo, sacados de sus cartas <b>por orden de nombre</b>.
 *
 * <p>El de Forge ({@code UnOpenedProduct}) elige "la carta numero 217" de un
 * {@code ConcurrentHashMap}, y el {@code hashCode} de una {@code PaperCard} lleva la
 * expansion y el numero: cual es la 217 dependia de <b>que arte prefiere cada
 * jugador</b> (las cartas de un cubo sin expansion escrita salen con el suyo). O sea
 * que un codigo compartido ({@link DraftSeed}) daba otros sobres. Aqui se eligen
 * las mismas cartas con las mismas probabilidades y con su arte: solo cambia el
 * orden en que se cuentan. Los sobres de una expansion no tienen el problema:
 * salen de la lista de la expansion.
 */
final class CubeProduct implements IUnOpenedProduct {

    private static final Comparator<PaperCard> ORDER = Comparator.comparing(PaperCard::getName)
            .thenComparing(PaperCard::getEdition)
            .thenComparing(PaperCard::getCollectorNumber)
            .thenComparing(PaperCard::getArtIndex);

    private final List<Pair<String, Integer>> slots;
    private final Map<String, List<PaperCard>> sheets = new LinkedHashMap<>();
    /** Lo que sale de un sobre no vuelve a salir: cada carta del cubo, una vez. */
    private final boolean limited;

    CubeProduct(final CustomLimited cube) {
        slots = cube.getSealedProductTemplate().getSlots();
        limited = cube.isSingleton();
        final List<PaperCard> all = cube.getCardPool().toFlatList();
        for (final Pair<String, Integer> slot : slots) {
            // Quien entra en cada hueco (rareza, tipo...) lo sigue diciendo el motor.
            final List<PaperCard> sheet = new ArrayList<>(
                    BoosterGenerator.makeSheet(slot.getLeft(), all).toFlatList());
            sheet.sort(ORDER);
            sheets.put(slot.getLeft(), sheet);
        }
    }

    @Override
    public List<PaperCard> get() {
        final List<PaperCard> pack = new ArrayList<>();
        for (final Pair<String, Integer> slot : slots) {
            final List<PaperCard> sheet = sheets.get(slot.getLeft());
            if (sheet.isEmpty() && limited) {
                throw new IllegalStateException("el cubo se ha quedado sin cartas para " + slot.getLeft());
            }
            final List<PaperCard> found = random(sheet, slot.getRight());
            if (limited) {
                found.forEach(sheet::remove);
            }
            pack.addAll(found);
        }
        return pack;
    }

    /**
     * Lo de {@code PrintSheet.random}: sin repetir, y las que salen mas de una vez en la
     * hoja, mas probables. Sin repetir <b>nombre</b>: Brothers Yamazaki va dos veces en el
     * Legendary Cube, y son una impresion o dos segun el arte de cada uno.
     */
    private static List<PaperCard> random(final List<PaperCard> sheet, final int wanted) {
        final List<PaperCard> out = new ArrayList<>();
        final Map<String, PaperCard> unique = new LinkedHashMap<>();
        for (final PaperCard c : sheet) {
            unique.putIfAbsent(c.getName(), c);
        }
        if (unique.isEmpty()) {
            return out;
        }
        int number = wanted;
        while (number >= unique.size()) {
            out.addAll(unique.values());
            number -= unique.size();
        }
        final Set<String> taken = new HashSet<>();
        for (int i = 0; i < number; i++) {
            int at = MyRandom.getRandom().nextInt(sheet.size());
            while (!taken.add(sheet.get(at).getName())) {
                at = (at + 1) % sheet.size();
            }
            out.add(sheet.get(at));
        }
        return out;
    }

    /** Cambia los sobres que ha montado el motor por estos. */
    static void into(final List<IUnOpenedProduct> product, final CustomLimited cube) {
        final CubeProduct mine = new CubeProduct(cube);
        product.replaceAll(p -> mine);
    }

    /** El draft de un cubo normal: {@code BoosterDraft.createDraft(Custom)} con estos sobres. */
    static final class Draft extends BoosterDraft {

        private Draft() {
            super(LimitedPoolType.Custom);
        }

        /** El cubo lo contesta el elegidor de {@code NeoDraft.startCube}, como a los demas. */
        static Draft create(final CustomLimited cube) {
            final Draft d = new Draft();
            if (!d.generateProduct()) {
                return null;
            }
            into(d.product, cube);
            d.initializeBoosters();
            return d;
        }
    }
}
