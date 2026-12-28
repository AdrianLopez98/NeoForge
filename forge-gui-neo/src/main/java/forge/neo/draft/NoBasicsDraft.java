package forge.neo.draft;

import java.util.ArrayList;
import java.util.List;

import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.gamemodes.limited.BoosterDraft;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.limited.DraftPack;
import forge.gamemodes.limited.LimitedPlayer;
import forge.gamemodes.limited.LimitedPlayerAI;
import forge.gamemodes.limited.LimitedPoolType;
import forge.item.PaperCard;

/**
 * <b>Un cubo sin basicas gratis</b> ("desert cube"; Discord, 29-11-2026): el
 * draft del motor con unos rivales que tambien <b>draftean sus tierras</b>.
 *
 * <p>Los de Forge no saben: para su lista de valoraciones una basica es
 * <i>"unpickable"</i> y cuentan con que el constructor les regala las que
 * falten. Se quedaban sin una sola tierra.
 */
final class NoBasicsDraft extends BoosterDraft {

    private NoBasicsDraft() {
        super(LimitedPoolType.Custom);
    }

    /** ⚠️ Lo llama el constructor de arriba: aqui no hay campos nuestros que mirar todavia. */
    @Override
    protected LimitedPlayer createAIPlayer(final int seatingOrder) {
        return new Ai(seatingOrder, this);
    }

    /** Como {@link CommanderCubeDraft#create}: el cubo lo contesta el elegidor de {@code startCube}. */
    static NoBasicsDraft create(final forge.gamemodes.limited.CustomLimited cube) {
        final NoBasicsDraft d = new NoBasicsDraft();
        if (!d.generateProduct()) {
            return null;
        }
        CubeProduct.into(d.product, cube);
        d.initializeBoosters();
        return d;
    }

    /** El rival: elige cartas como el de Forge, y tierras segun va el draft. */
    static final class Ai extends LimitedPlayerAI {

        /** El sobre mas grande que ha visto: los que quedan por abrir son asi. */
        private int packSize;

        Ai(final int seatingOrder, final BoosterDraft draft) {
            super(seatingOrder, draft);
        }

        @Override
        public PaperCard chooseCard() {
            final DraftPack pack = packQueue.peek();
            if (pack == null || pack.isEmpty() || hasArchdemonCurse()) {
                return super.chooseCard();
            }
            packSize = Math.max(packSize, pack.size());
            final List<PaperCard> mine = deck.getOrCreate(DeckSection.Sideboard).toFlatList();
            final int mask = deckCols.getChosenColors().getColor() & 31;

            final List<PaperCard> spells = new ArrayList<>();
            PaperCard land = null;
            int landValue = 0;
            for (final PaperCard c : pack) {
                if (!NoBasicsDeck.isLand(c)) {
                    spells.add(c);
                    continue;
                }
                final int p = NoBasicsDeck.produces(c);
                final int v = mask == 0 ? Integer.bitCount(p)
                        : (p & mask) == 0 ? 0 : 10 * Integer.bitCount(p & mask) + Integer.bitCount(p);
                if (v > landValue) {
                    land = c;
                    landValue = v;
                }
            }

            int lands = 0;
            for (final PaperCard c : mine) {
                if (NoBasicsDeck.isLand(c) && (mask == 0 || (NoBasicsDeck.produces(c) & mask) != 0)) {
                    lands++;
                }
            }
            // Cada carta que sale de un sobre lo deja con una menos: al de
            // delante le quedan tantos picks como cartas, y cada sobre sin
            // abrir son otros tantos.
            final int left = pack.size() + unopenedPacks.size() * packSize;
            final int need = NoBasicsDeck.LANDS - lands;
            final double due = (double) NoBasicsDeck.LANDS * mine.size() / Math.max(1, mine.size() + left);

            PaperCard spell = null;
            boolean playable = false;
            if (!spells.isEmpty()) {
                final ColorSet chosen = deckCols.getChosenColors();
                spell = CardRanker.rankCardsInPack(spells, mine, chosen, deckCols.canChoseMoreColors()).get(0);
                playable = deckCols.canChoseMoreColors()
                        || spell.getRules().getDeckbuildingColors().hasNoColorsExcept(chosen);
            }
            final boolean takeLand = land != null && (spell == null
                    || !playable || need > 0 && (lands < due || need >= left));
            if (takeLand) {
                return land;
            }
            if (spell == null) {
                return pack.get(0);
            }
            if (deckCols.canChoseMoreColors()) {
                deckCols.addColorsOf(spell);
            }
            return spell;
        }

        /** Solo con lo suyo: nada de basicas regaladas. */
        @Override
        public Deck buildDeck(final String landSetCode) {
            return NoBasicsDeck.forRival(deck.getOrCreate(DeckSection.Sideboard).toFlatList());
        }
    }
}
