package forge.neo.conquest;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.deck.DeckContext;
import forge.util.storage.IStorage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Montar el mazo de un comandante de Planar Conquest <b>con lo que has
 * conquistado</b>. Como el de la Quest, pero aqui de cada carta tienes o no
 * tienes (se desbloquea, no se cuenta) y el mazo es de una copia por carta.
 *
 * <p><b>El mazo se llama como su comandante y no se puede renombrar ni copiar</b>:
 * el nombre es la clave con la que Forge lo encuentra
 * ({@code ConquestCommander.reloadDeck}). Con otro nombre el comandante se
 * quedaria sin mazo.
 */
public final class ConquestDeckContext implements DeckContext {

    private final ConquestCommander commander;
    private final List<PaperCard> pool = new ArrayList<>();
    private final Map<String, List<PaperCard>> printings = new HashMap<>();

    public ConquestDeckContext(final String commander) {
        this.commander = ConquestSession.commander(commander);
        final Map<String, PaperCard> unique = new HashMap<>();
        for (final PaperCard c : ConquestUtil.getAvailablePool().toFlatList()) {
            unique.putIfAbsent(key(c), c);
            printings.computeIfAbsent(key(c), k -> new ArrayList<>()).add(c);
        }
        pool.addAll(unique.values());
        pool.sort(Comparator.comparing(PaperCard::getName));
        ConquestAcquired.sync();
    }

    private static String key(final PaperCard c) {
        return c.getName().toLowerCase(Locale.ROOT);
    }

    public Deck deck() {
        return commander.getDeck();
    }

    /** El comandante guarda su mazo en memoria: despues de editarlo hay que releerlo, o jugaria con el viejo. */
    public void done() {
        commander.reloadDeck();
    }

    @Override
    public String getLabel() {
        return forge.neo.NeoText.get("menu.conquest");
    }

    @Override
    public DeckFormat deckFormat() {
        return DeckFormat.PlanarConquest;
    }

    @Override
    public IStorage<Deck> storage() {
        return FModel.getConquest().getDecks();
    }

    @Override
    public List<PaperCard> pool() {
        return pool;
    }

    /** De cada impresion tienes una; las basicas, las que quieras. */
    @Override
    public int owned(final PaperCard card) {
        return card.getRules().getType().isBasicLand() ? Integer.MAX_VALUE : printingsOf(card).size();
    }

    @Override
    public List<PaperCard> printingsOf(final PaperCard card) {
        return printings.getOrDefault(key(card), List.of());
    }

    /** El pozo es tu coleccion y la lleva el modo: las listas de prohibidas de un formato aqui no pintan nada. */
    @Override
    public boolean enforcesCardPool() {
        return false;
    }

    /** "Lo ultimo primero", como en la Quest (Discord, 26-12-2026). */
    @Override
    public boolean tracksAcquisition() {
        return true;
    }

    @Override
    public long acquiredAt(final PaperCard card) {
        return ConquestAcquired.at(card);
    }

    @Override
    public String acquisitionTip() {
        return "deck.newest.tip.conquest";
    }

    /** Las basicas salen gratis, de las ediciones de tus planos (como en Forge). */
    @Override
    public List<CardEdition> basicLandEditions() {
        return ConquestUtil.getBasicLandSets(commander.getDeck());
    }

    @Override
    public boolean canRename() {
        return false;
    }

    @Override
    public boolean allowsSideboard() {
        return false;
    }

    @Override
    public boolean savesDeckTags() {
        return true;
    }
}
