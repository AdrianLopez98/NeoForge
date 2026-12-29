package forge.neo.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.gamemodes.limited.CardRanker;
import forge.gamemodes.limited.CommanderDeckColors;
import forge.gamemodes.limited.CommanderDraftDeckBuilder;
import forge.gamemodes.limited.CommanderDraftUtil;
import forge.item.PaperCard;

/**
 * Montar el mazo de un pool de {@link CommanderSetDraft} o de un sellado de
 * Commander: "Montar solo" y los rivales del sellado.
 *
 * <p>El mazo lo hace el constructor de Forge ({@code CommanderDraftDeckBuilder}),
 * que no sabe elegir comandante sin reventar (ver {@link DraftDeckContext}): se
 * le da elegido, o los dos si son de un solo color ({@link CommanderDraft#monoPartners}).
 */
public final class CommanderAutoBuild {

    private CommanderAutoBuild() {
    }

    /**
     * @param drafted  todo lo que has abierto, los comandantes incluidos
     * @param chosen   los que ya ha elegido el jugador, o vacio
     * @return null si en el pool no hay ningun comandante o Forge no sabe montarlo
     */
    public static Deck build(final List<PaperCard> drafted, final List<PaperCard> chosen, final String landCode) {
        final List<PaperCard> cmds = chosen == null || chosen.isEmpty() ? best(drafted) : chosen;
        if (cmds.isEmpty()) {
            return null;
        }
        final List<PaperCard> rest = new ArrayList<>(drafted);
        for (final PaperCard c : cmds) {
            rest.remove(c);
        }
        try {
            final Deck built = new CommanderDraftDeckBuilder(rest, new CommanderDeckColors(), cmds.get(0),
                    cmds.size() > 1 ? cmds.get(1) : null) {
                @Override
                public void selectPartner() {
                    // Los que se le han dado: uno solo, si es lo que se queria.
                }
            }.buildDeck(landCode);
            return built.has(DeckSection.Commander) ? fit(built, landCode) : null;
        } catch (final RuntimeException e) {
            System.err.println("[neo] montar el mazo de Commander ha fallado: " + e);
            return null;
        }
    }

    /**
     * El comandante, o la pareja de un color cada uno, que mejor encaja con el
     * pool: la cuenta de Forge ({@code scoreCommanderFit}), la mitad de la nota
     * de cada carta que cabe en su identidad mas el doble de la suya.
     * <b>De dos o tres colores si los hay</b>: con uno no salen cartas para 60 y
     * con cuatro no sale la mana.
     */
    public static List<PaperCard> best(final List<PaperCard> drafted) {
        final List<PaperCard> able = new ArrayList<>();
        for (final PaperCard c : drafted) {
            if (c.getRules().canBeCommander() && !c.getRules().canBeBackground()
                    && !c.getRules().getColorIdentity().isColorless() && !able.contains(c)) {
                able.add(c);
            }
        }
        able.sort(Comparator.comparing(PaperCard::getName));
        List<PaperCard> best = new ArrayList<>();
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < able.size(); i++) {
            for (int j = i; j < able.size(); j++) {
                final PaperCard a = able.get(i);
                final PaperCard b = able.get(j);
                if (i != j && !CommanderDraft.monoPartners(a, b)) {
                    continue;
                }
                final List<PaperCard> pair = new ArrayList<>();
                pair.add(a);
                if (i != j) {
                    pair.add(b);
                }
                final double score = score(pair, drafted);
                if (score > bestScore) {
                    bestScore = score;
                    best = pair;
                }
            }
        }
        return best;
    }

    private static double score(final List<PaperCard> cmds, final List<PaperCard> drafted) {
        final ColorSet identity = CommanderDraftUtil.getCommanderColorIdentity(cmds);
        double score = 0;
        for (final PaperCard c : drafted) {
            if (!cmds.contains(c) && c.getRules().getColorIdentity().hasNoColorsExcept(identity)) {
                score += Math.max(0, CardRanker.getRawScore(c)) / 2.0;
            }
        }
        for (final PaperCard c : cmds) {
            score += Math.max(0, CardRanker.getRawScore(c)) * 2.0 / cmds.size();
        }
        final int colours = identity.countColors();
        return colours == 2 || colours == 3 ? score : score - 100_000;
    }

    /**
     * Cambia lo que no cabe en la identidad del comandante por lo que si cabe del
     * pool, y si no queda, por basicas. El constructor de Forge
     * ({@code fixCommanderDeckSize}) rellena los huecos con cartas al azar de
     * cualquier color: en Kaldheim, un rival de cada siete salia con un mazo que
     * su propio {@code DeckFormat} da por ilegal.
     */
    static Deck fit(final Deck deck, final String landCode) {
        final List<PaperCard> cmds = deck == null ? new ArrayList<>() : deck.getCommanders();
        if (cmds.isEmpty()) {
            return deck;
        }
        final Predicate<PaperCard> fits = DeckFormat.CommanderDraft.isLegalCardForCommanderPredicate(cmds);
        final List<PaperCard> wrong = new ArrayList<>();
        for (final PaperCard c : deck.getMain().toFlatList()) {
            if (!fits.test(c)) {
                wrong.add(c);
            }
        }
        if (wrong.isEmpty()) {
            return deck;
        }
        final CardPool side = deck.getOrCreate(DeckSection.Sideboard);
        final List<PaperCard> spare = new ArrayList<>();
        for (final PaperCard c : side.toFlatList()) {
            if (fits.test(c) && !c.getRules().getType().isLand() && !c.getRules().getType().isConspiracy()) {
                spare.add(c);
            }
        }
        spare.sort(Comparator.comparingDouble((PaperCard c) -> -CardRanker.getRawScore(c))
                .thenComparing(PaperCard::getName));
        int basics = 0;
        for (final PaperCard c : wrong) {
            deck.getMain().remove(c, 1);
            side.add(c, 1);
            if (spare.isEmpty()) {
                basics++;
            } else {
                final PaperCard in = spare.remove(0);
                side.remove(in, 1);
                deck.getMain().add(in, 1);
            }
        }
        if (basics > 0) {
            NeoDraft.addBasics(deck.getMain(), CommanderDraftUtil.getCommanderColorIdentity(cmds), basics, landCode);
        }
        return deck;
    }
}
