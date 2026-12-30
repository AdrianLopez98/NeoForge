package forge.neo.horde;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import forge.card.CardRules;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.item.PaperToken;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.neo.card.CardTokens;
import forge.neo.deck.DeckImporter;

/**
 * Las hordas que se hace el jugador (Discord y Ana, 29-12-2026): una lista de
 * cartas, las fichas que elija, un nombre y una portada.
 *
 * <p>Un fichero de texto por horda en {@code <datos>/neo/hordes}, como los del
 * juego ({@link Horde}) mas {@code name:} y {@code share:}. Aqui nada puede fallar
 * ruidoso: un fichero roto se queda fuera, y una carta que ya no existe (Forge la
 * renombro, o era del creador y la borraste) se cae de la lista.
 *
 * <p><b>Van aparte de {@link Horde#everything}</b>: de ahi salen los sorteos de
 * Ascenso, y con las tuyas dentro una semilla compartida no daria lo mismo.
 *
 * <p><b>El nombre va DENTRO del identificador</b> ({@link #idOf}): la carta de
 * reglas se pinta con solo la clave de su imagen, tambien en la mesa de un invitado
 * o en una repeticion, donde esa horda no existe.
 *
 * <p>Sin JavaFX y sin API de Java que Android no tenga en la 26.
 */
public final class MyHordes {

    /** Lo que empieza el identificador de una tuya. */
    static final String PREFIX = "my-";
    /** Largo del nombre: el fichero se llama como el identificador, y Windows corta en 260. */
    public static final int NAME = 30;
    /** Cartas de verdad como poco: la Horda revela hasta dar con una, y con dos se vaciaria sola. */
    public static final int MIN_CARDS = 10;
    /** De una misma carta, como mucho: "999999 Bad Moon" no puede llenar la memoria. */
    private static final int MAX_COPIES = 99;
    /** Clases de ficha a la vez. */
    public static final int MAX_TOKENS = 6;

    /** Que parte de la biblioteca son fichas. La original de los Zombis es un 60 %. */
    public enum Share {
        FEW(35), SOME(55), MANY(70);

        public final int percent;

        Share(final int percent) {
            this.percent = percent;
        }
    }

    /** Lo que se ha entendido de una lista escrita o pegada. */
    public static final class Reading {
        /** Las que valen, en su orden. */
        public final Map<String, Integer> cards = new LinkedHashMap<>();
        /** Las que la Horda jugaria mal o para nada: ver {@link HordeTribe#useless}. */
        public final Map<String, Integer> useless = new LinkedHashMap<>();
        /** Lo que no se ha encontrado, tal cual estaba escrito. */
        public final List<String> unknown = new ArrayList<>();
        /** Cuantas tierras traia: se quitan siempre, no las juega. */
        public int lands;

        /** Las que entran: con las que juega mal, o sin ellas. */
        public Map<String, Integer> kept(final boolean withUseless) {
            final Map<String, Integer> out = new LinkedHashMap<>(cards);
            if (withUseless) {
                out.putAll(useless);
            }
            return out;
        }
    }

    private static List<Horde> mine;

    private MyHordes() {
    }

    public static File dir() {
        // Solo pruebas: las de un comprobador no van a la carpeta del jugador.
        final String test = System.getProperty("neo.horde.dir");
        return test != null ? new File(test) : new File(ForgeConstants.USER_DIR, "neo" + File.separator + "hordes");
    }

    // ------------------------------------------------------------------
    //  El nombre y el identificador
    // ------------------------------------------------------------------

    /** El que se propone al partir de un mazo: sin las coletillas de los de fabrica («[AFC] [2021]»). */
    public static String nameFrom(final String deckName) {
        return cleanName(deckName == null ? "" : deckName.replaceAll("(\\s*\\[[^\\]]*\\])+\\s*$", ""));
    }

    /** El nombre como se guarda: sin lo que rompe un guion de carta, y sin pasarse de largo. */
    public static String cleanName(final String name) {
        String s = name == null ? "" : name.replaceAll("[\\p{Cntrl}|$\\\\]", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > NAME) {
            s = s.substring(0, Character.isHighSurrogate(s.charAt(NAME - 1)) ? NAME - 1 : NAME).trim();
        }
        return s;
    }

    /** Solo {@code [a-z0-9-]}: viaja en claves de imagen, en ajustes y en el chat de la sala. */
    static String idOf(final String name) {
        final StringBuilder out = new StringBuilder(PREFIX);
        for (final byte b : name.getBytes(StandardCharsets.UTF_8)) {
            out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        return out.toString();
    }

    /** Si ese identificador es de una horda hecha por alguien (tuya o del anfitrion). */
    public static boolean isId(final String id) {
        return nameOf(id) != null;
    }

    /** El nombre que lleva dentro, o null si no es de estas. */
    static String nameOf(final String id) {
        if (id == null || !id.startsWith(PREFIX) || id.length() == PREFIX.length() || (id.length() - PREFIX.length()) % 2 != 0) {
            return null;
        }
        final String hex = id.substring(PREFIX.length());
        final byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            final int hi = Character.digit(hex.charAt(2 * i), 16);
            final int lo = Character.digit(hex.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            out[i] = (byte) (hi * 16 + lo);
        }
        final String name = cleanName(new String(out, StandardCharsets.UTF_8));
        return name.isEmpty() ? null : name;
    }

    // ------------------------------------------------------------------
    //  El disco
    // ------------------------------------------------------------------

    /** Las tuyas, por nombre. Con el catalogo de cartas ya cargado. */
    public static synchronized List<Horde> list() {
        if (mine == null) {
            final List<Horde> out = new ArrayList<>();
            final File[] files = dir().listFiles();
            if (files != null) {
                for (final File f : files) {
                    if (!f.getName().endsWith(".txt")) {
                        continue;
                    }
                    try {
                        final Horde h = read(f);
                        if (h != null) {
                            out.add(h);
                        }
                    } catch (final IOException | RuntimeException e) {
                        System.err.println("[horda] fuera " + f.getName() + ": " + e);
                    }
                }
            }
            Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            mine = Collections.unmodifiableList(out);
        }
        return mine;
    }

    /** Solo las que se pueden jugar en red: sin cartas del creador, que tus amigos no tienen. */
    public static List<Horde> online() {
        final List<Horde> out = new ArrayList<>();
        for (final Horde h : list()) {
            boolean ok = true;
            for (final String name : h.getCards().keySet()) {
                final PaperCard c = card(name);
                ok &= c != null && !c.getRules().isCustom();
            }
            if (ok) {
                out.add(h);
            }
        }
        return out;
    }

    private static Horde read(final File f) throws IOException {
        String name = null;
        String face = null;
        Share share = Share.SOME;
        final Map<String, Integer> tokens = new LinkedHashMap<>();
        final Map<String, Integer> cards = new LinkedHashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                final int colon = line.indexOf(':');
                if (line.isEmpty() || line.startsWith("#") || colon < 0) {
                    continue;
                }
                final String key = line.substring(0, colon).trim();
                final String value = line.substring(colon + 1).trim();
                if ("name".equals(key)) {
                    name = cleanName(value);
                } else if ("face".equals(key)) {
                    face = value;
                } else if ("share".equals(key)) {
                    share = shareOf(value);
                } else if ("token".equals(key) || "card".equals(key)) {
                    final int space = value.indexOf(' ');
                    final int n = space < 0 ? 0 : amount(value.substring(0, space));
                    final String what = value.substring(space + 1).trim();
                    final boolean token = "token".equals(key);
                    if (n > 0 && (token ? isToken(what) : card(what) != null)) {
                        (token ? tokens : cards).merge(what, n, Integer::sum);
                    }
                }
            }
        }
        if (name == null || name.isEmpty() || cards.isEmpty()) {
            System.err.println("[horda] fuera " + f.getName() + ": sin nombre o sin cartas");
            return null;
        }
        return Horde.custom(idOf(name), name, face != null && cards.containsKey(face) ? face : bestFace(cards.keySet()),
                share, tokens, cards);
    }

    private static Share shareOf(final String name) {
        for (final Share s : Share.values()) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return Share.SOME;
    }

    private static int amount(final String text) {
        try {
            return Math.min(9999, Integer.parseInt(text.trim()));
        } catch (final NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Por que no se puede guardar todavia: la clave del texto, o null si se puede.
     *
     * @param before la que se esta cambiando, o null si es nueva
     */
    public static String problem(final String name, final int cards, final Horde before) {
        if (cards < MIN_CARDS) {
            return "horde.my.few";
        }
        final String clean = cleanName(name);
        if (clean.isEmpty()) {
            return "horde.my.noName";
        }
        for (final Horde h : list()) {
            if (h.getName().equalsIgnoreCase(clean) && (before == null || !before.getId().equals(h.getId()))) {
                return "horde.my.taken";
            }
        }
        return null;
    }

    /**
     * La guarda y la devuelve. Con {@link #problem} ya mirado.
     *
     * @param tokens los guiones de las fichas elegidas; vacio, sin fichas
     * @param face   la carta de portada, o null para la mas vistosa
     * @param before la que se esta cambiando, o null si es nueva
     */
    public static synchronized Horde save(final String name, final Map<String, Integer> cards, final Collection<String> tokens,
                                          final Share share, final String face, final Horde before) throws IOException {
        final String clean = cleanName(name);
        final Horde h = Horde.custom(idOf(clean), clean, face != null && cards.containsKey(face) ? face : bestFace(cards.keySet()),
                share, tokenCounts(total(cards), tokens, share), cards);
        final StringBuilder out = new StringBuilder("# Horda hecha con Neo Forge.\n");
        out.append("name: ").append(clean).append('\n');
        out.append("face: ").append(h.getFace()).append('\n');
        out.append("share: ").append(share.name()).append('\n');
        for (final Map.Entry<String, Integer> e : h.getTokens().entrySet()) {
            out.append("token: ").append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        for (final Map.Entry<String, Integer> e : h.getCards().entrySet()) {
            out.append("card: ").append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        Files.createDirectories(dir().toPath());
        final File file = fileOf(h);
        // Primero a un lado y luego a su sitio: si se corta a medias, la de antes sigue.
        final File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        if (before != null && !before.getId().equals(h.getId())) {
            fileOf(before).delete();
        }
        mine = null;
        return h;
    }

    public static synchronized boolean delete(final Horde h) {
        final boolean ok = !fileOf(h).exists() || fileOf(h).delete();
        mine = null;
        return ok;
    }

    private static File fileOf(final Horde h) {
        return new File(dir(), h.getId() + ".txt");
    }

    // ------------------------------------------------------------------
    //  La lista de cartas
    // ------------------------------------------------------------------

    /**
     * Entiende una lista escrita a mano o pegada de donde sea, con el mismo lector
     * que importar un mazo. Tarda con una lista larga: fuera del hilo de interfaz.
     */
    public static Reading reading(final String text) {
        final Reading out = new Reading();
        if (text == null || text.trim().isEmpty()) {
            return out;
        }
        final DeckImporter.Result r = DeckImporter.importCommander(text, "horda");
        for (final String line : r.problems) {
            out.unknown.add(line.trim());
        }
        if (r.deck != null) {
            for (final Map.Entry<DeckSection, CardPool> section : r.deck) {
                for (final Map.Entry<PaperCard, Integer> e : section.getValue()) {
                    final CardRules rules = e.getKey().getRules();
                    if (rules.getType().isLand()) {
                        out.lands += e.getValue();
                        continue;
                    }
                    final String name = e.getKey().getName();
                    // La base de cartas es la que manda al montar la biblioteca: si ahi no esta, no vale.
                    if (card(name) == null) {
                        out.unknown.add(name);
                        continue;
                    }
                    (HordeTribe.useless(rules) ? out.useless : out.cards).merge(name, e.getValue(),
                            (a, b) -> Math.min(MAX_COPIES, a + b));
                }
            }
        }
        for (final Map<String, Integer> m : Arrays.asList(out.cards, out.useless)) {
            for (final Map.Entry<String, Integer> e : m.entrySet()) {
                e.setValue(Math.min(MAX_COPIES, e.getValue()));
            }
        }
        return out;
    }

    /** Un mazo como lista para escribir, sin sus tierras: con el, partir de uno tuyo. */
    public static String textOf(final Deck deck) {
        final Map<String, Integer> cards = new LinkedHashMap<>();
        for (final DeckSection section : new DeckSection[] {DeckSection.Commander, DeckSection.Main}) {
            if (!deck.has(section)) {
                continue;
            }
            for (final Map.Entry<PaperCard, Integer> e : deck.get(section)) {
                if (!e.getKey().getRules().getType().isLand()) {
                    cards.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                }
            }
        }
        return textOf(cards);
    }

    /** "2 Bad Moon", una por linea. */
    public static String textOf(final Map<String, Integer> cards) {
        final StringBuilder out = new StringBuilder();
        for (final Map.Entry<String, Integer> e : cards.entrySet()) {
            out.append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        return out.toString();
    }

    public static int total(final Map<String, Integer> cards) {
        int n = 0;
        for (final int v : cards.values()) {
            n += v;
        }
        return n;
    }

    /** La carta con ese nombre, o null. */
    public static PaperCard card(final String name) {
        return FModel.getMagicDb().getCommonCards().getCard(name);
    }

    /** La de portada si no eliges: la criatura mas cara, que suele ser la mas vistosa. */
    public static String bestFace(final Collection<String> names) {
        String best = null;
        int cost = -1;
        for (final String name : names) {
            final PaperCard c = card(name);
            if (c == null) {
                continue;
            }
            final int now = (c.getRules().getType().isCreature() ? 100 : 0) + c.getRules().getManaCost().getCMC();
            if (now > cost) {
                cost = now;
                best = name;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------
    //  Las fichas
    // ------------------------------------------------------------------

    /** Cuantas de cada una, a partes iguales, para que sean esa parte de la biblioteca. */
    static Map<String, Integer> tokenCounts(final int cards, final Collection<String> tokens, final Share share) {
        final Map<String, Integer> out = new LinkedHashMap<>();
        if (tokens.isEmpty()) {
            return out;
        }
        final int all = Math.max(tokens.size(), Math.round(cards * share.percent / (float) (100 - share.percent)));
        int i = 0;
        for (final String t : tokens) {
            // Las que sobran al repartir, a las primeras.
            out.put(t, all / tokens.size() + (i++ < all % tokens.size() ? 1 : 0));
        }
        return out;
    }

    /** Cuantas fichas saldrian con esas cartas: para decirlo en la pantalla. */
    public static int tokenTotal(final int cards, final Collection<String> tokens, final Share share) {
        return total(tokenCounts(cards, tokens, share));
    }

    /** La ficha de ese guion, o null si no existe o no es una criatura. */
    public static PaperToken token(final String script) {
        try {
            final PaperToken t = FModel.getMagicDb().getAllTokens().getToken(script);
            return t != null && t.getRules().getType().isCreature() ? t : null;
        } catch (final RuntimeException e) {
            return null;
        }
    }

    private static boolean isToken(final String script) {
        return token(script) != null;
    }

    /**
     * Las fichas entre las que elegir: primero las que crean tus cartas, luego las de
     * los tipos de criatura que mas salen en tu lista, y detras las de las demas
     * hordas del juego. No todas las de Magic: son miles, y con estas basta.
     */
    public static List<String> suggestions(final Collection<String> cards) {
        final Set<String> out = new LinkedHashSet<>();
        final Map<String, Integer> types = new HashMap<>();
        for (final String name : cards) {
            final PaperCard c = card(name);
            if (c == null) {
                continue;
            }
            for (final String script : CardTokens.scriptsOf(c)) {
                final PaperToken t = token(script);
                if (t != null && t.getRules().getIntPower() > 0 && t.getRules().getIntToughness() > 0) {
                    out.add(script);
                }
            }
            if (c.getRules().getType().isCreature()) {
                for (final String type : c.getRules().getType().getCreatureTypes()) {
                    types.merge(type, 1, Integer::sum);
                }
            }
        }
        final Map<String, Integer> known = new LinkedHashMap<>();
        for (final Horde h : Horde.everything()) {
            for (final String script : h.getTokens().keySet()) {
                final PaperToken t = token(script);
                if (t == null || known.containsKey(script)) {
                    continue;
                }
                int score = 0;
                for (final String type : t.getRules().getType().getCreatureTypes()) {
                    score = Math.max(score, types.getOrDefault(type, 0));
                }
                known.put(script, score);
            }
        }
        final List<String> rest = new ArrayList<>(known.keySet());
        Collections.sort(rest, (a, b) -> known.get(b) - known.get(a));
        out.addAll(rest);
        return new ArrayList<>(out);
    }
}
