package forge.neo.draft;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.GameType;
import forge.game.player.RegisteredPlayer;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>Commander Draft, como lo tiene Forge</b> (Discord, 12-11-2026: «it follows
 * the pick 2 format, but I get to deck building and it seems to only be for
 * standard 40-card decks»; Ana: «monta el commander draft como lo tenga
 * Forge tal cual»).
 *
 * <p>El draft ya lo hacia el motor: los sobres de Commander Legends y compania
 * activan solos el modo Commander de {@code BoosterDraft} (se escogen dos
 * cartas por pick y los rivales, {@code CommanderLimitedPlayerAI}, montan un
 * mazo de Commander con {@code CommanderDraftDeckBuilder}). Lo que faltaba era
 * lo de la GUI vieja, y esto es eso mismo:
 *
 * <ul>
 * <li>La marca {@link #TAG} en tu mazo al guardar el draft
 *     ({@code CEditorDraftingProcess}).</li>
 * <li>El editor con zona de mando, el formato {@code DeckFormat.CommanderDraft}
 *     (60 cartas contando el comandante) y como candidatos tu pool mas los
 *     comandantes gratis ({@code CEditorCommanderDraftLimited}). Ver
 *     {@link DraftDeckContext}.</li>
 * <li>La partida como {@code GameType.CommanderDraft} con las reglas de
 *     Commander ({@code CSubmenuDraft.startGame}): {@link #seating}.</li>
 * </ul>
 */
public final class CommanderDraft {

    private CommanderDraft() {
    }

    /** La marca que pone Forge en el mazo humano de un Commander Draft. */
    public static final String TAG = "CommanderDraft";

    /**
     * Nuestra, de antes de la 1.0.59: el comandante gratis de la expansion.
     * Ya no se escribe (lo deduce Forge del pool, ver {@link #freeCommanders});
     * se sigue leyendo por los drafts guardados.
     */
    public static final String FREE_TAG = "CommanderDraftFree:";

    public static boolean is(final Deck deck) {
        return deck != null && deck.getTags().contains(TAG);
    }

    /**
     * Los comandantes de UN color hacen pareja aunque no lleven Partner escrito.
     * Es la regla de los drafts de Commander Masters (Discord, 28-12-2026:
     * <i>"mono colored commanders have partners to let you have 2 color
     * identity"</i>) y Forge la trae, pero la deduce de que haya cartas de esa
     * expansion en el mazo ({@code DraftImpliedPartnership=SingleIdentity}). La
     * llevan los mazos de {@link CommanderSetDraft} y del sellado de Commander.
     */
    public static final String PARTNERS_TAG = "CommanderDraftPartners";

    /** Si esa expansion ya se draftea como Commander en Forge (Commander Legends, Baldur's Gate...). */
    public static boolean isNative(final CardEdition edition) {
        return edition != null && edition.getDraftType() == CardEdition.DraftType.Commander;
    }

    /** Si esos dos hacen pareja con la regla de {@link #PARTNERS_TAG}. Lo contesta el motor. */
    static boolean monoPartners(final PaperCard a, final PaperCard b) {
        return a != b && !a.getName().equals(b.getName()) && a.getRules().canBePartnerCommanders(b.getRules(), true);
    }

    /** Si en ese mazo pueden ir los dos en la zona de mando. */
    static boolean canPartner(final Deck deck, final PaperCard a, final PaperCard b) {
        return a.getRules().canBePartnerCommanders(b.getRules()) || pairsMono(deck) && monoPartners(a, b);
    }

    /** Si ese mazo juega con la regla: por la marca, o porque se draftearon sobres de Commander Masters. */
    private static boolean pairsMono(final Deck deck) {
        return deck != null && impliedPartner() != null && (deck.getTags().contains(PARTNERS_TAG)
                || forge.deck.DeckFormat.hasImpliedPartnership(deck.getAllCardsInASinglePool(false, false).toFlatList()));
    }

    private static PaperCard impliedPartner;

    /** Una carta cualquiera de una expansion con esa regla: es lo que busca {@code DeckFormat}. */
    private static synchronized PaperCard impliedPartner() {
        if (impliedPartner == null) {
            for (final CardEdition e : FModel.getMagicDb().getEditions()) {
                if (isNative(e) && e.getDraftOptions().impliesMonocoloredPartnership()) {
                    for (final PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards(e)) {
                        // Incolora: la banda tambien se mira contra la identidad.
                        if (!c.getRules().getType().isBasicLand() && c.getRules().getColorIdentity().isColorless()
                                && !c.getRules().getType().isConspiracy()) {
                            impliedPartner = c;
                            return c;
                        }
                    }
                }
            }
        }
        return impliedPartner;
    }

    /**
     * Los comandantes que se pueden elegir sin haberlos draftado.
     *
     * <p>⚠️ DESDE FORGE #12919 (18-11-2026) los decide el motor A PARTIR DEL
     * POOL ({@code DeckFormat.getFreeCommanders}): el de cada expansion de
     * Commander Draft de la que vengan las cartas (The Prismatic Piper en
     * Commander Legends...).  Antes habia ademas dos "de siempre" para
     * cualquier draft (The Prismatic Piper y Faceless One,
     * {@code CommanderDraftUtil.FREE_COMMANDER_FALLBACKS}); Forge los quito a
     * proposito (<i>"Free commanders ... now apply only in drafts of the sets
     * that grant them"</i>) y aqui se hace lo mismo que su editor.
     */
    public static List<PaperCard> freeCommanders(final Deck deck) {
        final List<String> names = new ArrayList<>();
        if (deck != null) {
            for (final String tag : deck.getTags()) {
                if (tag.startsWith(FREE_TAG)) {
                    names.add(tag.substring(FREE_TAG.length()));
                }
            }
        }
        if (deck != null) {
            for (final String free : forge.deck.DeckFormat.getFreeCommanders(
                    deck.getAllCardsInASinglePool(false, false).toFlatList())) {
                if (!names.contains(free)) {
                    names.add(free);
                }
            }
        }
        final List<PaperCard> out = new ArrayList<>();
        for (final String name : names) {
            final PaperCard card = FModel.getMagicDb().getCommonCards().getCard(name);
            if (card != null) {
                out.add(card);
            }
        }
        return out;
    }

    /**
     * Si el mazo es legal para jugarlo. El pool sin usar vive en la banda (como
     * en todo el limitado de Forge), y la banda de {@code DeckFormat.CommanderDraft}
     * es de 0 a 15 cartas y de la identidad del comandante: contarla daria por
     * ilegal cualquier draft. Se mira sin ella, que es lo que se juega.
     *
     * <p>Si {@link #pairsMono}, a la copia que se mira se le deja en la banda
     * una carta de Commander Masters: asi es {@code DeckFormat} quien da por
     * buena la pareja de un color cada uno, con su regla y no con una nuestra.
     */
    public static String problem(final Deck deck) {
        final Deck played = new Deck(deck, deck.getName());
        played.getOrCreate(DeckSection.Sideboard).clear();
        if (pairsMono(deck)) {
            played.getOrCreate(DeckSection.Sideboard).add(impliedPartner(), 1);
        }
        return GameType.CommanderDraft.getDeckFormat().getDeckConformanceProblem(played);
    }

    /** Los asientos de la partida: Commander, como {@code CSubmenuDraft} ({@code forCommander}). */
    public static forge.neo.match.NeoGame.Seating seating() {
        return new forge.neo.match.NeoGame.Seating() {
            @Override
            public EnumSet<GameType> variants() {
                return EnumSet.of(GameType.Commander);
            }

            @Override
            public GameType gameType() {
                return GameType.CommanderDraft;
            }

            @Override
            public RegisteredPlayer human(final Deck deck, final int seats) {
                return seat(deck);
            }

            @Override
            public RegisteredPlayer opponent(final int i, final Deck deck, final int seats) {
                return seat(deck);
            }
        };
    }

    /** Con sus conspiraciones en la zona de mando, como {@code LimitedMatch.register}. */
    private static RegisteredPlayer seat(final Deck deck) {
        final RegisteredPlayer out = RegisteredPlayer.forCommander(deck);
        out.assignConspiracies();
        return out;
    }
}
