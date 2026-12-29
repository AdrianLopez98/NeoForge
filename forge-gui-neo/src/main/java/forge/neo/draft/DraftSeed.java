package forge.neo.draft;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.Supplier;

import forge.card.CardEdition;
import forge.gamemodes.limited.CustomLimited;
import forge.item.PaperCard;
import forge.model.CardBlock;
import forge.model.FModel;
import forge.neo.ascent.AscentSeed;
import forge.util.MyRandom;

/**
 * <b>El codigo de un draft</b>: los mismos sobres para quien lo pegue, como la
 * semilla de Ascenso ({@link AscentSeed}). Pedido en Discord el 27-12-2026:
 * <i>"si te sale a ti un draft chulo, poder compartirlo y que lo haga un amigo a
 * ver si lo hace mejor que tu"</i>.
 *
 * <pre>
 *   DRF-S.DOM-H.1K3J9QX-V1.0.84-G6D4-557P           una expansion
 *   DRF-M.DOM.DOM.M19-...                            una mezcla (+ B. si es un bloque)
 *   DRF-ALL-...                                      todas las cartas
 *   DRF-S.DOM-O.1-...                                lo mismo, como Commander Draft
 *   DRF-C.8F3K2A-O.0p4-...                           un cubo de Forge y sus opciones
 *   DRF-Q.modovintage-...                            un cubo de CubeCobra, por su id
 * </pre>
 *
 * <p><b>Que se repite.</b> Los sobres de toda la mesa, que el motor abre de golpe
 * al empezar, y lo que eligen los rivales: el azar del motor ({@link MyRandom},
 * uno por hilo) se siembra para abrir, para cada pick y para montar los mazos de
 * los rivales, y se devuelve el que habia ({@link #with}). Si coges otra carta,
 * los sobres que te pasan cambian — como en una mesa — pero los que abres tu son
 * los mismos. Las partidas de despues no se repiten.
 *
 * <p><b>Cuando no saldria lo mismo, se dice y no se empieza.</b> Con otra version
 * cambian las cartas. Y un cubo se llama igual aunque su lista haya cambiado: por
 * eso el codigo lleva una <b>huella</b> ({@code H.}) de las cartas del cubo y de
 * tu primer sobre, que se compara nada mas abrir ({@link #start}).
 *
 * <p>Cada trozo de la receta lleva prefijo: los dos ultimos grupos de cuatro son
 * la semilla, y un codigo de expansion ("KHM", "2X2", "MH3") se confundiria con
 * medio. Prueba: {@code run.cmd draftseedcheck}.
 */
public final class DraftSeed {

    private static final String HEAD = "DRF";
    private static final long MASK = (1L << 40) - 1;

    /** El paso de montar los mazos de los rivales: lejos de cualquier numero de pick. */
    static final int DECKS = 1_000_000;

    /** De que es el draft, como lo escribe {@link DraftSeason} ("set:DOM", "cube:0:..."); null si no se sabe. */
    public final String spec;
    public final long seed;
    public final String version;
    /** La huella, o null en un codigo que no la trae. */
    final String print;
    /** Por que esa receta no se puede jugar aqui, ya escrito como clave; null si se puede. */
    private final String missing;
    private final Object missingArg;

    private DraftSeed(final String spec, final long seed, final String version, final String print,
                      final String missing, final Object missingArg) {
        this.spec = spec;
        this.seed = seed & MASK;
        this.version = version;
        this.print = print;
        this.missing = missing;
        this.missingArg = missingArg;
    }

    /** Lo que cabe en las ocho letras del codigo. */
    static long clip(final long seed) {
        return seed & MASK;
    }

    /** Una semilla nueva, al azar de verdad. */
    static long fresh() {
        return new SecureRandom().nextLong() & MASK;
    }

    // ------------------------------------------------------------------
    //  El azar
    // ------------------------------------------------------------------

    /**
     * Corre eso con el azar de ese paso de la semilla, y deja el que habia: es
     * por hilo y <b>lo heredan los hilos que nazcan</b>, asi que uno sembrado y
     * olvidado aqui acabaria barajando una partida.
     */
    static <T> T with(final long seed, final int step, final Supplier<T> body) {
        final Random before = MyRandom.getRandom();
        MyRandom.setRandom(new Random(AscentSeed.fnv64("NeoForge draft " + seed + "/" + step)));
        try {
            return body.get();
        } finally {
            MyRandom.setRandom(before);
        }
    }

    // ------------------------------------------------------------------
    //  Escribir
    // ------------------------------------------------------------------

    /** El codigo de un draft que se acaba de abrir, o null si no se sabe de que es. */
    static String encode(final String full, final long seed, final List<PaperCard> firstPack) {
        final String spec = DraftSeason.product(full);
        final List<String> parts = new ArrayList<>();
        parts.add(HEAD);
        if (spec == null) {
            return null;
        } else if (DraftSeason.SPEC_ALL.equals(spec)) {
            parts.add("ALL");
        } else if (spec.startsWith("set:")) {
            parts.add("S." + token(spec.substring(4)));
        } else if (spec.startsWith("mix:")) {
            final String[] body = spec.substring(4).split(";", 2);
            parts.add("M." + token(body[0].replace(',', '.')));
            if (body.length > 1) {
                parts.add("B." + AscentSeed.commanderHash(DraftSeason.decode(body[1])));
            }
        } else if (spec.startsWith("cube:")) {
            final String[] body = spec.substring(5).split(":", 2);
            final String name = DraftSeason.decode(body[1]);
            final String id = CubeCobra.idOf(name);
            parts.add(id != null ? "Q." + token(id) : "C." + AscentSeed.commanderHash(name));
            if (!"0".equals(body[0])) {
                parts.add("O." + body[0]);
            }
        } else {
            return null;
        }
        if (DraftSeason.isCommander(full)) {
            parts.add("O.1");
        }
        parts.add("H." + printOf(spec, firstPack));
        parts.add("V" + AscentSeed.currentVersion());
        final String text = AscentSeed.seedText(seed);
        parts.add(text.substring(0, 4));
        parts.add(text.substring(4));
        return String.join("-", parts);
    }

    /** El guion separa los trozos del codigo: dentro de uno va otra cosa. */
    private static String token(final String s) {
        return s.replace('-', '~');
    }

    /**
     * La huella: los nombres de tu primer sobre y, en un cubo, los de todas sus
     * cartas (dos listas casi iguales pueden dar el mismo primer sobre). Solo
     * nombres: la impresion depende del arte que prefiera cada uno.
     */
    static String printOf(final String spec, final List<PaperCard> firstPack) {
        final List<String> names = new ArrayList<>();
        for (final PaperCard c : firstPack) {
            names.add(c.getName());
        }
        java.util.Collections.sort(names);
        if (spec.startsWith("cube:")) {
            final CustomLimited cube = cube(DraftSeason.decode(spec.substring(5).split(":", 2)[1]));
            if (cube != null && cube.getCardPool() != null) {
                final java.util.Map<String, Integer> all = new java.util.TreeMap<>();
                for (final java.util.Map.Entry<PaperCard, Integer> e : cube.getCardPool()) {
                    all.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                }
                all.forEach((card, copies) -> names.add(card + "x" + copies));
            }
        }
        return AscentSeed.commanderHash(String.join("|", names));
    }

    private static CustomLimited cube(final String name) {
        for (final CustomLimited c : NeoDraft.cubes()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    //  Leer
    // ------------------------------------------------------------------

    /** Lo que sale de leer un codigo: la receta, o por que no vale. */
    public static final class Parsed {
        public final DraftSeed recipe;
        /** Clave de texto si no vale; null si vale. */
        public final String error;

        private Parsed(final DraftSeed recipe, final String error) {
            this.recipe = recipe;
            this.error = error;
        }

        public boolean ok() {
            return recipe != null;
        }
    }

    /**
     * Lee un codigo, con lo que pasa al copiar: espacios, minusculas y las letras
     * que se confunden en la semilla. Uno de Ascenso se dice por su nombre: los
     * dos se comparten en el mismo canal.
     */
    public static Parsed parse(final String raw) {
        if (raw == null || raw.isBlank()) {
            return new Parsed(null, "ascent.seed.err.empty");
        }
        final String text = raw.trim().replaceAll("\\s+", "");
        final String[] tokens = text.split("-");
        final String head = tokens[0].toUpperCase(Locale.ROOT);
        if ("STD".equals(head) || "CMD".equals(head)) {
            return new Parsed(null, "draft.seed.err.ascent");
        }
        if (!HEAD.equals(head)) {
            return new Parsed(null, "draft.seed.err.bad");
        }
        String kind = null;
        String what = null;
        String block = null;
        String flags = "0";
        String print = null;
        String version = null;
        final StringBuilder seedText = new StringBuilder();
        for (int i = 1; i < tokens.length; i++) {
            final String t = tokens[i];
            final String up = t.toUpperCase(Locale.ROOT);
            if (t.isEmpty()) {
                continue;
            } else if ("ALL".equals(up)) {
                kind = "ALL";
            } else if (up.length() > 2 && up.charAt(1) == '.' && "SMCQ".indexOf(up.charAt(0)) >= 0) {
                kind = up.substring(0, 1);
                what = t.substring(2).replace('~', '-');
            } else if (up.startsWith("B.")) {
                block = up.substring(2);
            } else if (up.startsWith("O.")) {
                flags = t.substring(2).toLowerCase(Locale.ROOT);
            } else if (up.startsWith("H.")) {
                print = up.substring(2);
            } else if (up.startsWith("V") && up.contains(".")) {
                version = t.substring(1);
            } else if (up.length() == 4 || up.length() == 8) {
                seedText.append(up);
            } else {
                return new Parsed(null, "draft.seed.err.bad");
            }
        }
        final Long seed = AscentSeed.seedOf(seedText.toString());
        if (seed == null) {
            return new Parsed(null, seedText.length() < 8 ? "ascent.seed.err.noSeed" : "draft.seed.err.bad");
        }
        if (kind == null || version == null) {
            return new Parsed(null, "draft.seed.err.bad");
        }
        return new Parsed(resolve(kind, what, block, flags, seed, version, print), null);
    }

    /** Busca aqui lo que dice el codigo: la expansion, el bloque o el cubo. */
    private static DraftSeed resolve(final String kind, final String what, final String block, final String flags,
                                     final long seed, final String version, final String print) {
        String spec = null;
        String missing = null;
        Object arg = null;
        switch (kind) {
            case "ALL":
                spec = DraftSeason.SPEC_ALL;
                break;
            case "S":
            case "M":
                final List<String> codes = new ArrayList<>();
                for (final String c : "S".equals(kind) ? List.of(what) : Arrays.asList(what.split("\\."))) {
                    final CardEdition ed = edition(c);
                    if (ed == null) {
                        missing = "draft.seed.err.set";
                        arg = c;
                        break;
                    }
                    codes.add(ed.getCode());
                }
                if (missing == null) {
                    spec = "S".equals(kind) ? "set:" + codes.get(0)
                            : "mix:" + String.join(",", codes) + blockOf(block);
                }
                break;
            default:
                for (final CustomLimited c : NeoDraft.cubes()) {
                    if ("Q".equals(kind) ? what.equalsIgnoreCase(CubeCobra.idOf(c.getName()))
                            : what.equalsIgnoreCase(AscentSeed.commanderHash(c.getName()))) {
                        spec = DraftSeason.specOfCube(c.getName(), CubeOptions.fromFlags(flags));
                        break;
                    }
                }
                if (spec == null) {
                    missing = "Q".equals(kind) ? "draft.seed.err.cobra" : "draft.seed.err.cube";
                    arg = what;
                }
                break;
        }
        // En un cubo la opcion ya va dentro (specOfCube).
        if (spec != null && CubeOptions.fromFlags(flags).commander) {
            spec = DraftSeason.commander(spec);
        }
        return new DraftSeed(spec, seed, version, print, missing, arg);
    }

    private static CardEdition edition(final String code) {
        final CardEdition exact = FModel.getMagicDb().getEditions().get(code);
        if (exact != null) {
            return exact;
        }
        for (final CardEdition e : FModel.getMagicDb().getEditions()) {
            if (e.getCode().equalsIgnoreCase(code)) {
                return e;
            }
        }
        return null;
    }

    private static String blockOf(final String hash) {
        if (hash != null) {
            for (final CardBlock b : PackMix.blocks()) {
                if (hash.equals(AscentSeed.commanderHash(b.getName()))) {
                    return ";" + DraftSeason.encode(b.getName());
                }
            }
        }
        return "";
    }

    // ------------------------------------------------------------------
    //  Jugarlo
    // ------------------------------------------------------------------

    /**
     * Por que no se puede empezar, antes de abrir nada: {clave, argumentos...}.
     * Null si se puede. La version primero: con otra, lo demas da igual.
     */
    public Object[] problem() {
        if (!AscentSeed.currentVersion().equals(version)) {
            return new Object[] {"draft.seed.err.version", version, AscentSeed.currentVersion()};
        }
        return missing == null ? null
                : missingArg == null ? new Object[] {missing} : new Object[] {missing, missingArg};
    }

    /** De que es: "Dominaria (DOM)", el nombre del cubo... Vacio si es de todas las cartas o no se sabe. */
    public String productName() {
        return spec == null ? "" : DraftSeason.nameOf(spec);
    }

    public boolean isAllCards() {
        return DraftSeason.SPEC_ALL.equals(DraftSeason.product(spec));
    }

    /** Si se draftea como Commander sin ser un cubo ({@link CommanderSetDraft}). */
    public boolean isCommander() {
        return DraftSeason.isCommander(spec);
    }

    /** Los sobres que se abriran, ademas del de comandantes ({@link #isCommander}). */
    public int commanderBoosters() {
        final String product = DraftSeason.product(spec);
        return product.startsWith("mix:") ? NeoDraft.commanderBoosters(DraftSeason.mixOf(product))
                : NeoDraft.commanderBoosters(product.startsWith("set:") ? edition(product.substring(4)) : null);
    }

    /** Las opciones del cubo, o null si no es un cubo. */
    public CubeOptions cubeOptions() {
        return spec != null && spec.startsWith("cube:")
                ? CubeOptions.fromFlags(spec.substring(5).split(":", 2)[0]) : null;
    }

    /** El draft abierto, o por que no ({clave, argumentos...}). */
    public static final class Started {
        public final NeoDraft draft;
        public final Object[] problem;

        private Started(final NeoDraft draft, final Object[] problem) {
            this.draft = draft;
            this.problem = problem;
        }
    }

    /**
     * Abre los sobres de este codigo. Si los primeros no son los de quien lo
     * compartio (otra lista del mismo cubo, cartas propias en la base de datos),
     * no se empieza: seria jugar otro draft creyendo que es el suyo.
     */
    public Started start() {
        final Object[] problem = problem();
        if (problem != null) {
            return new Started(null, problem);
        }
        final NeoDraft draft = DraftSeason.startDraft(spec, seed);
        if (draft == null) {
            return new Started(null, new Object[] {"draft.seed.err.open"});
        }
        if (print != null && !print.equals(printOf(spec, draft.printCards()))) {
            return new Started(null, new Object[] {cubeOptions() != null
                    ? "draft.seed.err.otherCube" : "draft.seed.err.otherCards"});
        }
        return new Started(draft, null);
    }
}
