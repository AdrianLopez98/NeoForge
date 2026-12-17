package forge.neo.ascent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BiConsumer;

import forge.card.MagicColor;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.MyRandom;

/**
 * <b>Los mazos de salida por tema</b> ({@link AscentDeckTheme}). Va dentro de
 * {@code run.cmd ascentcheck}, que le pasa donde apuntar.
 *
 * <p>Lo que se vigila es lo que no se ve jugando una run: que el indice no
 * gaste azar compartido, que los filtros baratos no se dejen cartas, que
 * NINGUN tema de la lista de un mazo roto, y que el codigo lleve el tema.
 */
final class AscentThemeCheck {

    private AscentThemeCheck() {
    }

    /** Los que se pidieron por su nombre (Discord, 16-12-2026). */
    private static final List<String> ASKED = List.of("Dragon", "Sliver", "Vampire", "kw:Mutate", "kw:Evolve");

    static void run(final BiConsumer<Boolean, String> check) {
        index(check);
        final List<AscentDeckTheme.Option> all = AscentDeckTheme.options(AscentPool.ALL, AscentSeedDeck.NO_COLOURS);
        final Set<String> ids = new HashSet<>();
        final Set<String> hashes = new HashSet<>();
        final Set<String> labels = new HashSet<>();
        for (final AscentDeckTheme.Option o : all) {
            ids.add(o.id);
            hashes.add(AscentDeckTheme.hash(o.id));
            labels.add(o.kind + o.label);
        }
        check.accept(ids.containsAll(ASKED), "los temas pedidos estan en la lista: " + ASKED);
        check.accept(hashes.size() == all.size(), "cada tema tiene su huella (" + all.size() + " temas)");
        check.accept(labels.size() == all.size(), "no hay dos temas que se llamen igual en la lista");
        final AscentDeckTheme.Option phoenix =
                new AscentDeckTheme.Option("Phoenix", AscentDeckTheme.Kind.TRIBE, "Fénix", 1);
        check.accept(phoenix.matches("fenix") && phoenix.matches(" FÉN ") && phoenix.matches("phoe")
                && !phoenix.matches("dragon"), "un tema se busca en tu idioma, sin tildes, o en ingles");
        decks(check, all);
        oldCards(check);
        codes(check);
        rewards(check);
    }

    private static void index(final BiConsumer<Boolean, String> check) {
        final int[] draws = {0};
        final Random before = MyRandom.getRandom();
        MyRandom.setRandom(new Random(1) {
            @Override
            protected int next(final int bits) {
                draws[0]++;
                return super.next(bits);
            }
        });
        try {
            AscentDeckTheme.build();
        } finally {
            MyRandom.setRandom(before);
        }
        check.accept(draws[0] == 0, "leer los temas no gasta azar compartido (" + draws[0] + " tiradas)");
        int lost = 0;
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            final String text = c.getRules().getOracleText();
            final String lower = text == null ? "" : text.toLowerCase(Locale.ROOT);
            for (final Map.Entry<String, List<String>> e : AscentDeckTheme.HINTS.entrySet()) {
                if (CommanderTheme.gives(e.getKey(), lower) && e.getValue().stream().noneMatch(lower::contains)) {
                    lost++;
                }
            }
        }
        check.accept(lost == 0, "los filtros de los estilos no se dejan ninguna carta (" + lost + ")");
    }

    /** Los pedidos dos veces, y uno de cada diez de los demas. */
    private static void decks(final BiConsumer<Boolean, String> check, final List<AscentDeckTheme.Option> all) {
        final List<String> some = new ArrayList<>(ASKED);
        some.addAll(ASKED);
        for (int i = 0; i < all.size(); i += 10) {
            some.add(all.get(i).id);
        }
        final StringBuilder bad = new StringBuilder();
        for (int i = 0; i < some.size(); i++) {
            final String why = problem(some.get(i), AscentPool.ALL, AscentSeedDeck.NO_COLOURS, i);
            if (why != null) {
                bad.append("\n      ").append(some.get(i)).append(": ").append(why);
            }
        }
        check.accept(bad.length() == 0, some.size() + " mazos de tema: 30 cartas, sin raras, "
                + AscentDeckTheme.THEMED + " del tema, con sus tierras y dos colores que se usan" + bad);
        final String mono = problem("Goblin", AscentPool.ALL, MagicColor.RED, 5);
        check.accept(mono == null, "y de un color pedido (trasgos rojos)" + (mono == null ? "" : ": " + mono));
        check.accept(!AscentDeckTheme.fits("Sliver", AscentPool.set("LEA"), AscentSeedDeck.NO_COLOURS),
                "un tema sin cartas en las expansiones elegidas no se ofrece (slivers en Alpha)");
    }

    /** Que le pasa a un mazo de ese tema, o null si esta bien. */
    private static String problem(final String id, final AscentPool pool, final byte colours, final long seed) {
        final Random before = MyRandom.getRandom();
        final Deck deck;
        MyRandom.setRandom(new Random(seed));
        try {
            deck = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, null, null, "prueba", 0, colours, pool, id);
        } finally {
            MyRandom.setRandom(before);
        }
        final Set<String> names = AscentDeckTheme.names(id);
        int themed = 0;
        int lands = 0;
        int used = 0;
        final int[] spells = new int[MagicColor.WUBRG.length];
        final int[] basics = new int[MagicColor.WUBRG.length];
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard c = e.getKey();
            final int n = e.getValue();
            // Las tierras son las del generador, como en un mazo sin tema. Y se
            // juzga la carta, no tu arte favorito (ver AscentCheck.salidaSinRaras).
            if (AscentBattle.rareCard(c) && !c.getRules().getType().isLand()) {
                return "lleva una rara, " + c;
            }
            if (!pool.allows(c)) {
                return c + " no es de las expansiones";
            }
            if (n > 4 && !c.getRules().getType().isBasicLand()) {
                return n + " copias de " + c;
            }
            final int id2 = c.getRules().getColorIdentity().getColor();
            final boolean land = c.getRules().getType().isLand();
            lands += land ? n : 0;
            themed += !land && names.contains(c.getName()) ? n : 0;
            for (int i = 0; i < spells.length; i++) {
                if ((id2 & MagicColor.WUBRG[i]) != 0) {
                    if (land) {
                        basics[i] += n;
                    } else {
                        spells[i] += n;
                    }
                }
            }
        }
        for (int i = 0; i < spells.length; i++) {
            if (spells[i] > 0) {
                used++;
                if (basics[i] < 3) {
                    return spells[i] + " cartas de " + MagicColor.WUBRG[i] + " y " + basics[i] + " tierras: " + deck.getMain();
                }
            }
        }
        if (deck.getMain().countAll() != AscentSeedDeck.STANDARD_SIZE) {
            return deck.getMain().countAll() + " cartas";
        }
        if (lands < 11 || lands > 14) {
            return lands + " tierras";
        }
        if (used > AscentSeedDeck.MAX_COLOURS) {
            return used + " colores";
        }
        return themed < AscentDeckTheme.THEMED ? "solo " + themed + " del tema" : null;
    }

    private static void oldCards(final BiConsumer<Boolean, String> check) {
        final AscentPool old = AscentPool.range("LEA", "4ED");
        final List<AscentDeckTheme.Option> some = AscentDeckTheme.options(old, AscentSeedDeck.NO_COLOURS);
        final StringBuilder bad = new StringBuilder();
        for (int i = 0; i < some.size(); i++) {
            final String why = problem(some.get(i).id, old, AscentSeedDeck.NO_COLOURS, i);
            if (why != null) {
                bad.append("\n      ").append(some.get(i).id).append(": ").append(why);
            }
        }
        check.accept(!some.isEmpty() && bad.length() == 0, "hasta Fourth Edition, los " + some.size()
                + " temas que se ofrecen dan mazos enteros de esas cartas" + bad);
    }

    private static void codes(final BiConsumer<Boolean, String> check) {
        final AscentSeed.Recipe base = AscentSeed.fresh(AscentRun.Mode.STANDARD, 2, MagicColor.GREEN, null,
                AscentPool.ALL);
        final AscentSeed.Recipe r = base.withTheme("kw:Umbra armor").withWards(true);
        final AscentSeed.Parsed back = AscentSeed.parse(r.code().toLowerCase(Locale.ROOT).replace("v1.", "V1."));
        check.accept(back.ok() && "kw:Umbra armor".equals(AscentDeckTheme.of(back.recipe))
                && back.recipe.colours == MagicColor.GREEN && back.recipe.seed == r.seed && back.recipe.wards
                && back.recipe.code().equals(r.code()), "el codigo lleva el tema y vuelve igual: " + r.code());
        check.accept(!base.hasTheme() && !AscentSeed.parse(base.code()).recipe.hasTheme()
                && !base.code().contains("T."), "sin tema, el codigo no lo lleva");
        check.accept(!r.withDraft(true).hasTheme(), "con draft no hay tema");
        check.accept(!r.withDeck(MagicColor.RED, null).hasTheme(), "con mi mazo en vez del del codigo, tampoco");
        check.accept(!AscentSeed.fresh(AscentRun.Mode.COMMANDER, 0, AscentSeedDeck.NO_COLOURS, null, AscentPool.ALL)
                .withTheme("Dragon").hasTheme(), "en Commander no hay tema: lo pone el comandante");
        boolean refused = false;
        try {
            AscentRun.begin(AscentSeed.parse(base.withTheme("NoExiste").code()).recipe);
        } catch (final IllegalStateException e) {
            refused = true;
        }
        check.accept(refused, "un codigo con un tema que no existe no empieza una run cualquiera");
    }

    /** Que los premios siguen al tema, mas arriba que abajo, y que sin tema no cambia nada. */
    private static void rewards(final BiConsumer<Boolean, String> check) {
        final AscentRun run = AscentRun.beginThemed(AscentSeed.fresh(AscentRun.Mode.STANDARD, 0,
                AscentSeedDeck.NO_COLOURS, null, AscentPool.ALL).withTheme("Vampire"));
        check.accept("Vampire".equals(run.getTheme()) && !run.isFromCode()
                && "Vampire".equals(AscentRun.current().getTheme()), "la run guarda su tema y cuenta para la Ascension");
        final double low = share(run, "Vampire", 0.0);
        final double high = share(run, "Vampire", 1.0);
        check.accept(low > 0.2 && high > low + 0.1 && high < 0.85, String.format(Locale.ROOT,
                "los premios siguen al tema: %.0f%% de vampiros abajo y %.0f%% arriba", low * 100, high * 100));
        run.discard();
        final AscentRun plain = AscentRun.begin(AscentSeed.fresh(AscentRun.Mode.STANDARD, 0,
                (byte) (MagicColor.BLACK | MagicColor.RED), null, AscentPool.ALL));
        final double none = share(plain, "Vampire", 1.0);
        check.accept(plain.getTheme() == null && none < 0.15, String.format(Locale.ROOT,
                "y sin tema salen los de siempre: %.0f%%", none * 100));
        plain.discard();
    }

    private static double share(final AscentRun run, final String theme, final double climb) {
        final Set<String> names = AscentDeckTheme.names(theme);
        final Random rnd = new Random(11);
        int hits = 0;
        int total = 0;
        for (int i = 0; i < 20; i++) {
            for (final PaperCard c : AscentRewards.offer(run, climb, rnd, 3)) {
                total++;
                hits += names.contains(c.getName()) ? 1 : 0;
            }
        }
        return total == 0 ? 0 : (double) hits / total;
    }
}
