package forge.neo.deck;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import forge.card.CardDb;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.match.NeoFormat;

/**
 * <b>El arte de todo el mazo de golpe</b> ({@link DeckArtSwap}): que no se
 * pierde ni aparece una carta, que cambia lo que dice, que vuelve tal cual y
 * que no toca nada fuera del mazo.
 */
public final class DeckArtSwapCheck {

    private DeckArtSwapCheck() {
    }

    private static final String NAME = "neo-deckartcheck";
    private static int ok;
    private static int bad;

    public static void run() {
        ok = 0;
        bad = 0;
        where();
        swaps();
        everyPrecon();
        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", ok, bad);
        if (bad > 0) {
            throw new IllegalStateException(bad + " comprobacion(es) del arte de todo el mazo han fallado");
        }
    }

    /** Donde se ofrece. */
    private static void where() {
        for (final NeoFormat f : NeoFormat.values()) {
            final boolean free = !f.isLimited() && !f.poolInSideboard() && !f.allowsMissing();
            check(new DeckEditor(f, new Deck(NAME)).canSwapAllArt() == free,
                    f + ": " + (free ? "se ofrece" : "no se ofrece"));
        }
        final List<PaperCard> pool = List.of(card("Lightning Bolt", "M10"));
        // La Quest, la Conquest y el draft lo miran sus propios comprobadores.
        final Deck own = new Deck(NAME);
        own.getMain().add(pool.get(0), 1);
        final DeckEditor e = new DeckEditor(
                new forge.neo.draft.AscentPoolContext(pool, NAME, d -> { }), own);
        check(!e.canSwapAllArt() && e.swapAllArt(e.artSwap(), List.of("M11")) == 0
                && own.getMain().count(pool.get(0)) == 1, "con las cartas que te han salido, no");
    }

    private static void swaps() {
        final Deck deck = new Deck(NAME);
        final PaperCard boltM10 = card("Lightning Bolt", "M10");
        final PaperCard plainsA = card("Plains", "M10");
        final PaperCard plainsB = card("Plains", "ISD");
        final PaperCard solRing = card("Sol Ring", "C13").getFoiled();
        final PaperCard onlyThere = card("Snapcaster Mage", "ISD");
        deck.getMain().add(boltM10, 4);
        deck.getMain().add(plainsA, 15);
        deck.getMain().add(plainsB, 15);
        deck.getMain().add(solRing, 1);
        deck.getMain().add(onlyThere, 2);
        deck.getOrCreate(DeckSection.Commander).add(card("Atraxa, Praetors' Voice", "C16"), 1);
        deck.getOrCreate(DeckSection.Sideboard).add(boltM10, 2);
        final Map<String, Integer> before = exact(deck);
        final Map<String, Integer> names = names(deck);
        final DeckEditor editor = new DeckEditor(NeoFormat.COMMANDER, deck);
        final DeckArtSwap swap = editor.artSwap();

        check(swap.total() == 40, "cuenta las 40 cartas: " + swap.total());
        check(swap.count(List.of()) == 0 && !editor.canUndoArtSwap(), "sin marcar nada, nada que cambiar ni deshacer");
        final int said = swap.count(List.of("2XM", "M11", "C21"));
        final String favourite = favourite(boltM10);
        final int changed = editor.swapAllArt(swap, List.of("2XM", "M11", "C21"));
        check(changed == said && changed > 0, "cambia las que dice: " + said + " y " + changed);
        check(names(deck).equals(names), "las mismas cartas, copia a copia y en su sitio");
        check(in(deck, DeckSection.Main, "Lightning Bolt", "M11") == 4
                && in(deck, DeckSection.Sideboard, "Lightning Bolt", "M11") == 2,
                "el Rayo, en las dos: el de la expansion normal antes que el de la reedicion; y el del banquillo");
        check(in(deck, DeckSection.Main, "Plains", "M11") == 30, "las 30 llanuras, juntas");
        check(foil(deck, "Sol Ring", "C21"), "la foil sigue foil");
        check(in(deck, DeckSection.Commander, "Atraxa, Praetors' Voice", "2XM") == 1, "el comandante tambien");
        check(deck.getMain().count(onlyThere) == 2, "la que no esta en ninguna se queda como estaba");
        check(favourite(boltM10).equals(favourite), "no cambia el arte preferido de la carta");
        check(editor.artSwap().count(List.of("2XM", "M11", "C21")) == 0, "otra vez con las mismas no cambia nada");
        check(editor.isDirty(), "y queda por guardar");

        check(editor.undoArtSwap() == changed && exact(deck).equals(before) && !editor.canUndoArtSwap(),
                "volver lo deja exacto, con 15 llanuras de cada");

        // Dos seguidos y vuelta atras, uno a uno.
        editor.swapAllArt(editor.artSwap(), List.of("M11"));
        final Map<String, Integer> one = exact(deck);
        editor.swapAllArt(editor.artSwap(), List.of("2XM"));
        editor.undoArtSwap();
        check(exact(deck).equals(one), "con dos cambios, vuelve al primero");
        // Si entretanto se quitan copias, no reaparecen.
        for (final Map.Entry<PaperCard, Integer> e : new java.util.ArrayList<>(entries(deck, DeckSection.Main))) {
            if (e.getKey().getName().equals("Plains")) {
                deck.getMain().remove(e.getKey(), 20);
            }
        }
        final Map<String, Integer> fewer = names(deck);
        editor.undoArtSwap();
        check(names(deck).equals(fewer), "si has quitado llanuras, volver no las trae ni pierde otras");

        final List<String> between = swap.withBetween(List.of("RTR", "ISD"));
        final boolean covers = between.contains("ISD") && between.stream().allMatch(c -> {
            final java.util.Date d = FModel.getMagicDb().getEditions().get(c).getDate();
            return !d.before(FModel.getMagicDb().getEditions().get("ISD").getDate())
                    && !d.after(FModel.getMagicDb().getEditions().get("RTR").getDate());
        });
        check(covers && between.size() > 2, "de Innistrad a Return to Ravnica: " + between);

        // Guardado y vuelto a leer.
        editor.swapAllArt(editor.artSwap(), List.of("M11"));
        final Map<String, Integer> saved = exact(deck);
        final Deck read = forge.deck.io.DeckSerializer.fromSections(
                forge.util.FileSection.parseSections(List.of(
                        String.join("\n", forge.deck.io.DeckSerializer.serializeDeck(deck)).split("\\R"))));
        check(read != null && exact(read).equals(saved), "guardado y leido, los mismos artes"
                + (read == null || exact(read).equals(saved) ? "" : ": " + saved + " / " + exact(read)));
    }

    /** Mazos de verdad: ida y vuelta con las expansiones que mas cambian. */
    private static void everyPrecon() {
        int decks = 0;
        int wrong = 0;
        long worst = 0;
        for (final Deck original : FModel.getDecks().getCommanderPrecons()) {
            if (decks == 40) {
                break;
            }
            decks++;
            final Deck deck = new Deck(original, NAME);
            final Map<String, Integer> before = exact(deck);
            final Map<String, Integer> names = names(deck);
            final DeckEditor editor = new DeckEditor(NeoFormat.COMMANDER, deck);
            final long t = System.nanoTime();
            final DeckArtSwap swap = editor.artSwap();
            final List<String> all = new java.util.ArrayList<>();
            swap.editions().forEach(ed -> all.add(ed.getCode()));
            final List<String> some = all.subList(all.size() / 2, all.size() / 2 + Math.min(12, all.size() / 2));
            final int n = swap.count(some);
            worst = Math.max(worst, (System.nanoTime() - t) / 1_000_000);
            final boolean good = editor.swapAllArt(swap, some) == n && names(deck).equals(names)
                    && (n == 0 || editor.undoArtSwap() == n) && exact(deck).equals(before);
            if (!good) {
                wrong++;
                System.out.println("        " + original.getName() + " no vuelve igual");
            }
        }
        check(decks > 10 && wrong == 0, decks + " preconstruidos: ida y vuelta sin perder nada");
        System.out.println("  abrir la ventana, el peor: " + worst + " ms");
    }

    // ---------------------------------------------------------------

    private static PaperCard card(final String name, final String set) {
        final CardDb db = FModel.getMagicDb().getCommonCards();
        final PaperCard c = db.getCard(name, set);
        if (c == null || !c.getEdition().equals(set)) {
            throw new IllegalStateException("no esta " + name + " en " + set);
        }
        return c;
    }

    private static List<Map.Entry<PaperCard, Integer>> entries(final Deck deck, final DeckSection section) {
        final List<Map.Entry<PaperCard, Integer>> out = new java.util.ArrayList<>();
        if (deck.has(section)) {
            for (final Map.Entry<PaperCard, Integer> e : deck.get(section)) {
                out.add(Map.entry(e.getKey(), e.getValue()));
            }
        }
        return out;
    }

    private static Map<String, Integer> exact(final Deck deck) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final Map.Entry<DeckSection, forge.deck.CardPool> s : deck) {
            for (final Map.Entry<PaperCard, Integer> e : s.getValue()) {
                final PaperCard c = e.getKey();
                out.merge(s.getKey() + "|" + c.getName() + "|" + c.getEdition() + "|" + c.getArtIndex()
                        + "|" + c.getCollectorNumber() + "|" + c.isFoil(), e.getValue(), Integer::sum);
            }
        }
        return out;
    }

    private static Map<String, Integer> names(final Deck deck) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final Map.Entry<DeckSection, forge.deck.CardPool> s : deck) {
            for (final Map.Entry<PaperCard, Integer> e : s.getValue()) {
                out.merge(s.getKey() + "|" + e.getKey().getName() + "|" + e.getKey().isFoil(),
                        e.getValue(), Integer::sum);
            }
        }
        return out;
    }

    private static int in(final Deck deck, final DeckSection section, final String name, final String set) {
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : entries(deck, section)) {
            if (e.getKey().getName().equals(name) && e.getKey().getEdition().equals(set)) {
                n += e.getValue();
            }
        }
        return n;
    }

    private static boolean foil(final Deck deck, final String name, final String set) {
        return entries(deck, DeckSection.Main).stream().anyMatch(e -> e.getKey().getName().equals(name)
                && e.getKey().getEdition().equals(set) && e.getKey().isFoil());
    }

    private static String favourite(final PaperCard card) {
        return String.valueOf(forge.gui.card.CardPreferences.getPrefs(card).getPreferredArt());
    }

    private static boolean check(final boolean good, final String what) {
        System.out.println("  " + (good ? "[ok]  " : "[MAL] ") + what);
        if (good) {
            ok++;
        } else {
            bad++;
        }
        return good;
    }
}
