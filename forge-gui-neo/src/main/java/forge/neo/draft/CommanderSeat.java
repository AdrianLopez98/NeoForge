package forge.neo.draft;

import java.util.List;
import java.util.function.Predicate;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.limited.CommanderDeckColors;
import forge.gamemodes.limited.CommanderDraftDeckBuilder;
import forge.gamemodes.limited.CommanderLimitedPlayerAI;
import forge.gamemodes.limited.DraftPack;
import forge.item.PaperCard;

/**
 * Un rival de {@link CommanderSetDraft}: el de Forge, que ademas <b>busca pareja
 * si su comandante es de un solo color</b> ({@link CommanderDraft#PARTNERS_TAG}).
 *
 * <p>El de Forge solo empareja a los que llevan Partner escrito mientras
 * draftea, y fija sus colores al coger comandante: con uno mono se pasaba el
 * draft entero cogiendo un color y no juntaba ni treinta cartas que jugar. La
 * pareja la suele ver en el mismo sobre de comandantes; si no, cambia de
 * comandante por uno de dos o tres colores que incluya el suyo.
 *
 * <p>Y su mazo se repasa ({@link CommanderAutoBuild#fit}): el constructor de
 * Forge rellena lo que le falte con cartas de cualquier color.
 */
final class CommanderSeat extends CommanderLimitedPlayerAI {

    /** La pareja del suyo, o el que lo sustituye ({@link #replaced}). */
    private PaperCard second;
    private boolean replaced;

    CommanderSeat(final int seatingOrder, final BoosterDraft draft) {
        super(seatingOrder, draft);
    }

    @Override
    public PaperCard chooseCard() {
        final DraftPack pack = packQueue.peek();
        final PaperCard first = getCommander();
        // Con Partner (o parecido) de verdad, la pareja la busca Forge.
        if (pack != null && first != null && second == null && !first.getRules().canBePartnerCommander()
                && first.getRules().getColorIdentity().countColors() == 1) {
            second = best(pack, c -> CommanderDraft.monoPartners(first, c)
                    && c.getRules().getColorIdentity().countColors() == 1
                    && !c.getRules().getColorIdentity().equals(first.getRules().getColorIdentity()));
            if (second == null) {
                second = best(pack, c -> c.getRules().canBeCommander() && !c.getRules().canBeBackground()
                        && c.getRules().getColorIdentity().countColors() > 1
                        && c.getRules().getColorIdentity().countColors() <= CommanderPacks.MAX_COLOURS
                        && first.getRules().getColorIdentity().hasNoColorsExcept(c.getRules().getColorIdentity()));
                replaced = second != null;
            }
            if (second != null) {
                ((CommanderDeckColors) deckCols).addColorIdentityOfPartner(second);
                return second;
            }
        }
        return super.chooseCard();
    }

    private static PaperCard best(final DraftPack pack, final Predicate<PaperCard> which) {
        PaperCard best = null;
        for (final PaperCard c : pack) {
            if (which.test(c) && (best == null || CardRanker.getRawScore(c) > CardRanker.getRawScore(best))) {
                best = c;
            }
        }
        return best;
    }

    @Override
    public Deck buildDeck(final String landSetCode) {
        final Deck built;
        if (second == null) {
            built = super.buildDeck(landSetCode);
        } else {
            final List<PaperCard> drafted = deck.getOrCreate(DeckSection.Sideboard).toFlatList();
            drafted.remove(second);
            if (!replaced) {
                drafted.remove(getCommander());
            }
            built = new CommanderDraftDeckBuilder(drafted, deckCols, replaced ? second : getCommander(),
                    replaced ? null : second).buildDeck(landSetCode);
        }
        return CommanderAutoBuild.fit(built, landSetCode);
    }
}
