package forge.neo.deck;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import forge.deck.CardArchetypeLDAGenerator;
import forge.deck.CardRelationMatrixGenerator;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckgenUtil;
import forge.deck.io.CardThemedLDAIO;
import forge.deck.io.CardThemedMatrixIO;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;

/**
 * Que {@link FastDeckGen} deja las tablas del generador IGUAL que las dejaria
 * Forge: mismos formatos, mismas claves y mismos tamanyos que leyendolas con
 * {@code CardThemedMatrixIO}/{@code CardThemedLDAIO} a su manera; la
 * preferencia repuesta; y un mazo por sinergia de Commander y uno por
 * arquetipo generados de verdad. Sin red.
 */
public final class FastDeckGenCheck {

    private FastDeckGenCheck() {
    }

    private static int bad;

    public static void run() {
        bad = 0;
        check("DECKGEN_CARDBASED repuesta a true",
                FModel.getPreferences().getPrefBoolean(FPref.DECKGEN_CARDBASED));
        final Map<String, HashMap<String, List<Map.Entry<PaperCard, Integer>>>> loaded = new HashMap<>();
        for (final DeckFormat f : new DeckFormat[] {DeckFormat.Commander, DeckFormat.Oathbreaker}) {
            final String name = f.toString();
            final Map<String, List<Map.Entry<PaperCard, Integer>>> ours = CardRelationMatrixGenerator.cardPools.get(name);
            final long t0 = System.currentTimeMillis();
            final HashMap<String, List<Map.Entry<PaperCard, Integer>>> theirs = CardThemedMatrixIO.loadMatrix(name);
            final long ms = System.currentTimeMillis() - t0;
            loaded.put(name, theirs);
            check("matriz " + name + ": " + size(ours) + " cartas (Forge: " + size(theirs) + ", leida a su manera en " + ms + " ms)",
                    ours != null && theirs != null && ours.keySet().equals(theirs.keySet()) && sameLists(ours, theirs));
        }
        // Lo repetido, una sola vez en memoria (FastDeckGen.share).
        final java.util.Set<Object> numbers = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        final java.util.Set<Object> values = new java.util.HashSet<>();
        final java.util.Set<PaperCard> cards = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        int foreign = 0;
        for (final List<Map.Entry<PaperCard, Integer>> list
                : CardRelationMatrixGenerator.cardPools.get(DeckFormat.Commander.toString()).values()) {
            for (final Map.Entry<PaperCard, Integer> e : list) {
                numbers.add(e.getValue());
                values.add(e.getValue());
                if (cards.add(e.getKey()) && e.getKey() != FModel.getMagicDb().getCommonCards().getCard(
                        e.getKey().getName(), e.getKey().getEdition(), e.getKey().getArtIndex())) {
                    foreign++;
                }
            }
        }
        check("los numeros, un objeto cada uno: " + numbers.size(), numbers.size() == values.size());
        check("de " + cards.size() + " cartas, " + foreign + " no son las del catalogo", foreign < cards.size() / 10);
        sameDecks(loaded);
        for (final String f : CardArchetypeLDAGenerator.ldaPools.keySet()) {
            final Map<String, ?> ours = CardArchetypeLDAGenerator.ldaPools.get(f);
            final Map<String, ?> theirs = CardThemedLDAIO.loadLDA(f);
            final List<?> raw = CardThemedLDAIO.loadRawLDA(f);
            check("LDA " + f + ": " + size(ours) + " (Forge: " + size(theirs) + "), arquetipos " + size(CardArchetypeLDAGenerator.ldaArchetypes.get(f))
                            + " (Forge, podados: " + (raw == null ? -1 : CardArchetypeLDAGenerator.pruneArchetypes((List) raw).size()) + ")",
                    ours != null && theirs != null && ours.keySet().equals(theirs.keySet())
                            && raw != null && CardArchetypeLDAGenerator.ldaArchetypes.get(f).size()
                            == CardArchetypeLDAGenerator.pruneArchetypes((List) raw).size());
        }
        check("7 formatos LDA cargados", CardArchetypeLDAGenerator.ldaPools.size() == 7);
        final PaperCard cmd = FModel.getMagicDb().getCommonCards().getCard("Atraxa, Praetors' Voice");
        final Deck d = DeckgenUtil.generateRandomCommanderDeck(cmd, DeckFormat.Commander, true, true);
        check("mazo de Commander por sinergia (Atraxa): " + (d == null ? 0 : d.getMain().countAll()) + " cartas",
                d != null && d.getMain().countAll() >= 90);
        final Deck a = DeckgenUtil.buildLDACArchetypeDeck(FModel.getFormats().getModern(), true);
        check("mazo de Modern por arquetipo: " + (a == null ? 0 : a.getMain().countAll()) + " cartas",
                a != null && a.getMain().countAll() >= 60);
        System.out.println(bad == 0 ? "  TODO BIEN" : "  " + bad + " FALLO(S)");
        if (bad > 0) {
            throw new IllegalStateException(bad + " comprobaciones del generador de mazos han fallado");
        }
    }

    /**
     * El mismo comandante, con la misma semilla, da el MISMO mazo con nuestra
     * tabla y con la que lee Forge: cartas, ediciones, cantidades y orden
     * (Ana, 24-12-2026: "que siempre salga el mismo resultado").
     *
     * <p>Con su PROPIA tabla dos veces seguidas, Forge no repite unos pocos de
     * Oathbreaker (7 de 109): esos no se pueden comparar y se cuentan aparte.
     */
    private static void sameDecks(final Map<String, HashMap<String, List<Map.Entry<PaperCard, Integer>>>> loaded) {
        for (final DeckFormat f : new DeckFormat[] {DeckFormat.Commander, DeckFormat.Oathbreaker}) {
            final String name = f.toString();
            final HashMap<String, List<Map.Entry<PaperCard, Integer>>> ours = CardRelationMatrixGenerator.cardPools.get(name);
            final HashMap<String, List<Map.Entry<PaperCard, Integer>>> theirs = loaded.get(name);
            final List<String> names = new java.util.ArrayList<>(new java.util.TreeSet<>(ours.keySet()));
            final int step = Math.max(1, names.size() / DECKS);
            int made = 0;
            int unstable = 0;
            final java.util.Set<String> different = new java.util.TreeSet<>();
            final java.util.Set<String> all = new java.util.HashSet<>();
            for (int i = 0; i < names.size(); i += step) {
                final PaperCard cmd = FModel.getMagicDb().getCommonCards().getCard(names.get(i));
                if (cmd == null || !f.isLegalCommander(cmd.getRules())) {
                    continue;
                }
                final int bracket = 1 + i % 5;
                final String a = deck(cmd, f, i, bracket);
                CardRelationMatrixGenerator.cardPools.put(name, theirs);
                final String b = deck(cmd, f, i, bracket);
                final String again = a.equals(b) ? b : deck(cmd, f, i, bracket);
                CardRelationMatrixGenerator.cardPools.put(name, ours);
                if (!again.equals(b)) {
                    unstable++;
                    continue;
                }
                made++;
                all.add(a);
                if (!a.equals(b)) {
                    different.add(names.get(i));
                }
            }
            check(made + " mazos de " + name + " con nuestra tabla y con la de Forge, identicos carta por carta "
                    + different + (unstable == 0 ? "" : " (y " + unstable + " que Forge no repite ni con la suya)"),
                    unstable < made / 5 && made > 20 && different.isEmpty() && all.size() == made);
        }
    }

    private static final int DECKS = Integer.getInteger("neo.deckgen.decks", 60);

    private static String deck(final PaperCard cmd, final DeckFormat f, final long seed, final int bracket) {
        final java.util.Random before = forge.util.MyRandom.getRandom();
        forge.util.MyRandom.setRandom(new java.util.Random(seed));
        try {
            final Deck d = DeckgenUtil.generateRandomCommanderDeck(cmd, f, true, true, bracket);
            final StringBuilder sb = new StringBuilder();
            for (final Map.Entry<forge.deck.DeckSection, forge.deck.CardPool> s : d) {
                sb.append(s.getKey()).append('\n');
                for (final Map.Entry<PaperCard, Integer> e : s.getValue()) {
                    sb.append(e.getValue()).append(' ').append(e.getKey().getName()).append('|').append(e.getKey().getEdition())
                            .append('|').append(e.getKey().getCollectorNumber()).append('\n');
                }
            }
            return sb.toString();
        } catch (final RuntimeException e) {
            return cmd.getName() + " no se puede: " + e;
        } finally {
            forge.util.MyRandom.setRandom(before);
        }
    }

    private static boolean sameLists(final Map<String, List<Map.Entry<PaperCard, Integer>>> a,
                                     final Map<String, List<Map.Entry<PaperCard, Integer>>> b) {
        for (final Map.Entry<String, List<Map.Entry<PaperCard, Integer>>> e : a.entrySet()) {
            final List<Map.Entry<PaperCard, Integer>> other = b.get(e.getKey());
            if (other == null || other.size() != e.getValue().size()) {
                return false;
            }
            // Cada pareja, en su sitio: el orden tambien decide que mazo sale.
            for (int i = 0; i < other.size(); i++) {
                final Map.Entry<PaperCard, Integer> x = e.getValue().get(i);
                final Map.Entry<PaperCard, Integer> y = other.get(i);
                final PaperCard c = x.getKey();
                final PaperCard d = y.getKey();
                if (!x.getValue().equals(y.getValue()) || !c.equals(d) || c.hashCode() != d.hashCode()
                        || c.compareTo(d) != 0 || c.getRules() != d.getRules() || c.getRarity() != d.getRarity()
                        || !java.util.Objects.equals(c.getDisplayName(), d.getDisplayName())
                        || !java.util.Objects.equals(c.getSortableName(), d.getSortableName())) {
                    System.out.println("        distinta: " + e.getKey() + " " + i + " " + c + " / " + d);
                    return false;
                }
            }
        }
        return true;
    }

    private static int size(final Object o) {
        return o instanceof Map ? ((Map<?, ?>) o).size() : o instanceof List ? ((List<?>) o).size() : -1;
    }

    private static void check(final String what, final boolean ok) {
        System.out.println("  [" + (ok ? "OK " : "MAL") + "] " + what);
        if (!ok) {
            bad++;
        }
    }
}
