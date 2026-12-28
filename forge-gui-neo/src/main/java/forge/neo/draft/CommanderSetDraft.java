package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;

import forge.card.CardEdition;
import forge.card.DraftOptions;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.IBoosterDraft;
import forge.gamemodes.limited.LimitedPlayer;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;
import forge.item.SealedTemplate;
import forge.item.generation.IUnOpenedProduct;
import forge.item.generation.UnOpenedProduct;
import forge.model.CardBlock;
import forge.model.FModel;

/**
 * <b>Un Commander Draft con los sobres que sean</b>: una expansion, una mezcla o
 * todas las cartas (Discord, 27-12-2026: <i>"playing commander draft would be
 * cool"</i>; <i>"I just like commander, 1v1 or 4 player"</i>). Hermana de
 * {@link CommanderCubeDraft}, que explica por donde se enciende el modo.
 *
 * <p>Las reglas son las de los productos que Wizards hizo para esto, y casi
 * todas las trae Forge: mazos de 60 ({@code DeckFormat.CommanderDraft}), dos
 * cartas por pick ({@code DoublePick.ALWAYS}) y los comandantes de un solo color
 * con companero ({@link CommanderDraft#PARTNERS_TAG}). Lo que cambia es lo que
 * una expansion normal no da:
 *
 * <ul>
 * <li>primero, un <b>sobre de comandantes</b> por cabeza ({@link CommanderPacks});</li>
 * <li>y los sobres que hagan falta para juntar las cartas de un mazo de 60, no
 *     tres ({@link CommanderPacks#codes}).</li>
 * </ul>
 *
 * <p>Siempre ocho en la mesa: las que se recomiendan para cuatro son drafts
 * rapidos de tres sobres, y a cuatro no saldrian ni dos partidas de cuatro.
 */
final class CommanderSetDraft extends BoosterDraft {

    /**
     * Todo lo que se ha abierto en la mesa: la huella del codigo ({@link DraftSeed}).
     * Tu primer sobre son solo seis comandantes, y podria coincidir sin que
     * coincidieran los de la expansion.
     */
    private final List<PaperCard> opened = new ArrayList<>();

    List<PaperCard> opened() {
        return opened;
    }

    private CommanderSetDraft(final LimitedPoolType type) {
        super(type);
        isCommanderDraft = true;
    }

    /** Lo llama el constructor de {@code BoosterDraft}: no puede depender de nada de esta clase. */
    @Override
    protected LimitedPlayer createAIPlayer(final int seatingOrder) {
        return new CommanderSeat(seatingOrder, this);
    }

    /** Los mismos pasos que {@code createDraft(tipo, bloque, sobres)}: un codigo por sobre. */
    static CommanderSetDraft of(final CardBlock block, final String[] codes) {
        final List<CardEdition> sets = new ArrayList<>();
        final List<IUnOpenedProduct> packs = new ArrayList<>();
        for (final String code : codes) {
            sets.add(FModel.getMagicDb().getEditions().get(code));
            packs.add(block.getBooster(code));
        }
        return open(LimitedPoolType.Block, sets, packs, block.getLandSet());
    }

    /** De todas las cartas, como {@code setupFull}. */
    static CommanderSetDraft all() {
        final List<IUnOpenedProduct> packs = new ArrayList<>();
        for (int i = 0; i < CommanderPacks.ALL_CARDS; i++) {
            packs.add(new UnOpenedProduct(SealedTemplate.genericDraftBooster));
        }
        return open(LimitedPoolType.Full, new ArrayList<>(), packs,
                CardEdition.Predicates.getRandomSetWithAllBasicLands(FModel.getMagicDb().getEditions()));
    }

    private static CommanderSetDraft open(final LimitedPoolType type, final List<CardEdition> sets,
                                          final List<IUnOpenedProduct> packs, final CardEdition lands) {
        final CommanderSetDraft d = new CommanderSetDraft(type);
        d.setDoublePick(DraftOptions.DoublePick.ALWAYS);
        packs.add(0, CommanderPacks.deal(CommanderPacks.of(sets), d.getPodSize()));
        for (final IUnOpenedProduct p : packs) {
            d.product.add(() -> {
                final List<PaperCard> cards = p.get();
                d.opened.addAll(cards);
                return cards;
            });
        }
        IBoosterDraft.LAND_SET_CODE[0] = lands;
        IBoosterDraft.CUSTOM_RANKINGS_FILE[0] = null;
        d.initializeBoosters();
        return d;
    }
}
