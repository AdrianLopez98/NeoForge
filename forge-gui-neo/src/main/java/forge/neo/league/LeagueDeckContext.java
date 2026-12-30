package forge.neo.league;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.deck.DeckContext;
import forge.neo.deck.DeckEditor;
import forge.util.storage.IStorage;

/**
 * El editor de siempre, con lo que tienes en la Liga de catalogo. Como en la Quest:
 * no llevas mas copias de las que has conseguido, ni un arte que no te haya tocado.
 */
public final class LeagueDeckContext implements DeckContext {

    private final League league;
    private final List<PaperCard> pool = new ArrayList<>();
    private final Map<String, Integer> owned = new HashMap<>();
    private final Map<String, List<PaperCard>> printings = new HashMap<>();

    public LeagueDeckContext(final League league) {
        this.league = league;
        final Map<String, PaperCard> unique = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : league.cards()) {
            // Las de una expansion retirada siguen siendo tuyas, pero no se juegan: fuera del catalogo.
            if (league.isOut(e.getKey())) {
                continue;
            }
            final String k = key(e.getKey());
            owned.merge(k, e.getValue(), Integer::sum);
            unique.putIfAbsent(k, e.getKey());
            printings.computeIfAbsent(k, x -> new ArrayList<>()).add(e.getKey());
        }
        pool.addAll(unique.values());
        pool.sort(Comparator.comparing(PaperCard::getName));
    }

    static String key(final PaperCard c) {
        return c == null ? "" : c.getName().toLowerCase(Locale.ROOT);
    }

    @Override
    public String getLabel() {
        return NeoText.get("menu.league");
    }

    @Override
    public DeckFormat deckFormat() {
        return league.format().getGameType().getDeckFormat();
    }

    @Override
    public IStorage<Deck> storage() {
        return league.decks();
    }

    @Override
    public List<PaperCard> pool() {
        return pool;
    }

    @Override
    public int owned(final PaperCard card) {
        return DeckEditor.isFreeBasic(card) ? Integer.MAX_VALUE : owned.getOrDefault(key(card), 0);
    }

    @Override
    public List<PaperCard> printingsOf(final PaperCard card) {
        return printings.getOrDefault(key(card), List.of());
    }

    /** Las reglas del formato y, ademas, que las cartas las tengas. */
    @Override
    public String conformanceProblem(final Deck deck) {
        final String base = deckFormat().getDeckConformanceProblem(deck);
        if (base != null) {
            return base;
        }
        final Map<String, Integer> used = new HashMap<>();
        for (final Map.Entry<DeckSection, CardPool> s : deck) {
            for (final Map.Entry<PaperCard, Integer> e : s.getValue()) {
                if (league.isOut(e.getKey())) {
                    return NeoText.get("rotation.card", forge.util.CardTranslation.getTranslatedName(e.getKey().getName()));
                }
                final int n = used.merge(key(e.getKey()), e.getValue(), Integer::sum);
                if (n > owned(e.getKey())) {
                    return NeoText.get("league.deck.missing", forge.util.CardTranslation.getTranslatedName(e.getKey().getName()));
                }
            }
        }
        return null;
    }

    /** El pozo es tu coleccion, que ya sale de las expansiones que elegiste. */
    @Override
    public boolean enforcesCardPool() {
        return false;
    }

    /** Un banquillo solo sirve al mejor de tres, y en Commander no se cambia nada entre partidas. */
    @Override
    public boolean allowsSideboard() {
        return league.bestOfThree() && !league.isCommander();
    }

    /** Las basicas salen gratis, de tus expansiones. */
    @Override
    public List<CardEdition> basicLandEditions() {
        final List<CardEdition> out = new ArrayList<>();
        for (final CardEdition e : league.boosterSets()) {
            if (e.hasBasicLands()) {
                out.add(e);
            }
        }
        if (out.isEmpty()) {
            out.add(forge.model.FModel.getMagicDb().getEditions().get("FDN"));
        }
        return out;
    }

    @Override
    public boolean tracksAcquisition() {
        return true;
    }

    @Override
    public long acquiredAt(final PaperCard card) {
        return league.acquiredAt(card);
    }

    @Override
    public String acquisitionTip() {
        return "deck.newest.tip.league";
    }
}
