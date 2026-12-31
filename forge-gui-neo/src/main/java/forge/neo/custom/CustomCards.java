package forge.neo.custom;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.apache.commons.lang3.StringUtils;

import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.card.ICardFace;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;

/**
 * <b>Las cartas creadas por el jugador</b>: su carpeta, y su sitio en el motor.
 *
 * <p>Viven en {@code <datos de Forge>/neo/cards}, una por fichero. Es carpeta del
 * jugador: ninguna actualizacion la toca. No se usa la {@code custom/cards} de Forge
 * porque alli una sola carta mal escrita hace que no cargue NINGUNA, sin decir nada,
 * y una que se llame como una de verdad la sustituye en todas partes.
 *
 * <p><b>Donde se registran: en la base de "variantes"</b> (la de planos y esquemas) y
 * no en la comun. Un mazo busca en las dos, asi que se juega igual; pero ningun sorteo
 * de Forge —mazos al azar, sobres, efectos que sacan una carta cualquiera— mira esa,
 * asi que la carta solo esta donde el jugador la pone. Era justo lo que pidio Ana
 * (28-12-2026), y sin tener que filtrar treinta sitios.
 *
 * <p>Java puro, en el jar: lo comparte Android ({@code EngineBoot}).
 */
public final class CustomCards {

    /** La edicion que Forge reserva para las cartas del jugador. */
    public static final String EDITION = "USER";
    public static final int MAX_NAME = 40;

    private CustomCards() {
    }

    /** Un fichero de la carpeta y como esta. */
    public static final class Entry {
        public final File file;
        public final CustomCard card;
        /** Lo que tiene mal: si hay algun error, la carta no se carga. */
        public final List<CardDoctor.Problem> problems;
        PaperCard paper;

        Entry(final File file, final CustomCard card, final List<CardDoctor.Problem> problems) {
            this.file = file;
            this.card = card;
            this.problems = problems;
        }

        /** La carta para el motor, o null si no se pudo cargar. */
        public PaperCard paper() {
            return paper;
        }

        public String name() {
            return card.cardName().isEmpty() ? file.getName() : card.cardName();
        }
    }

    private static final Map<String, Entry> ENTRIES = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    /** Ficheros que no se han cargado y de los que aun no se ha avisado. */
    private static final List<String> PENDING = new ArrayList<>();
    private static Set<String> realNames;

    public static File dir() {
        // Solo pruebas: las de un comprobador no van a la carpeta del jugador.
        final String test = System.getProperty("neo.custom.dir");
        if (test != null) {
            return new File(test);
        }
        return new File(ForgeConstants.USER_DIR, "neo" + File.separator + "cards");
    }

    /**
     * Al arrancar, con el motor ya cargado y ANTES de que nadie lea un mazo. Cada carta
     * por su cuenta: una rota se queda fuera, se avisa y las demas siguen. Nunca tumba
     * el arranque.
     */
    public static synchronized void atStartup() {
        try {
            final long t0 = System.currentTimeMillis();
            ENTRIES.clear();
            PENDING.clear();
            final File[] files = dir().listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".txt"));
            if (files == null || files.length == 0) {
                return;
            }
            Arrays.sort(files);
            for (final File f : files) {
                load(f);
            }
            System.out.println("        custom cards: " + ENTRIES.size() + ", with problems: " + PENDING.size()
                    + " (" + (System.currentTimeMillis() - t0) + " ms)");
        } catch (final RuntimeException e) {
            System.err.println("[neo] could not load the custom cards: " + e);
        }
    }

    private static void load(final File f) {
        CustomCard card = new CustomCard();
        final List<CardDoctor.Problem> problems = new ArrayList<>();
        try {
            card = CustomCard.parse(read(f));
            problems.addAll(CardDoctor.check(card));
            final CardDoctor.Problem name = nameProblem(card.cardName(), null);
            if (name != null) {
                // Una actualizacion puede traer una carta con ese nombre. La tuya se
                // carga igual (los mazos la piden con su edicion y sale la tuya), pero
                // se avisa para que la renombres.
                problems.add(name.key.equals("nameReal") ? new CardDoctor.Problem(false, "nameNowReal", card.cardName())
                        : name);
            }
        } catch (final IOException | RuntimeException e) {
            problems.add(new CardDoctor.Problem(true, "file", String.valueOf(e.getMessage())));
        }
        final Entry e = new Entry(f, card, problems);
        if (CardDoctor.canSave(problems)) {
            e.paper = register(card);
        }
        if (!CardDoctor.canSave(problems) || problems.stream().anyMatch(p -> p.key.equals("nameNowReal"))) {
            PENDING.add(e.name());
        }
        ENTRIES.put(ENTRIES.containsKey(e.name()) ? f.getName() : e.name(), e);
    }

    /** Todas, por orden alfabetico, tambien las que no se pudieron cargar. */
    public static synchronized List<Entry> all() {
        return new ArrayList<>(ENTRIES.values());
    }

    public static synchronized Entry byName(final String name) {
        return name == null ? null : ENTRIES.get(name);
    }

    /**
     * Las que pueden salir solas en sobres y en mazos de rivales: todas menos las que ahora
     * comparten nombre con una de verdad. La Quest y la Liga guardan nombre y expansion, y al
     * reabrirlas el motor encuentra antes la de verdad: la tuya desaparecia de la coleccion.
     */
    public static synchronized List<PaperCard> forPacks() {
        final List<PaperCard> out = new ArrayList<>();
        for (final Entry e : ENTRIES.values()) {
            if (e.paper != null && e.problems.stream().noneMatch(p -> p.key.equals("nameNowReal"))) {
                out.add(e.paper);
            }
        }
        return out;
    }

    /** Las que se pueden jugar, para el catalogo del editor de mazos. */
    public static synchronized List<PaperCard> cards() {
        final List<PaperCard> out = new ArrayList<>();
        for (final Entry e : ENTRIES.values()) {
            if (e.paper != null) {
                out.add(e.paper);
            }
        }
        return out;
    }

    public static synchronized boolean isMine(final PaperCard card) {
        if (card == null || !EDITION.equals(card.getEdition())) {
            return false;
        }
        final Entry e = ENTRIES.get(card.getName());
        return e != null && e.paper != null && e.paper.getRules() == card.getRules();
    }

    /** Los nombres de las que no se han podido cargar, para avisar UNA vez. */
    public static synchronized List<String> takePending() {
        final List<String> out = new ArrayList<>(PENDING);
        PENDING.clear();
        return out;
    }

    // ------------------------------------------------------------- el nombre

    /**
     * Que tiene de malo este nombre, o null si vale.
     *
     * @param editing el nombre que tenia la carta que se esta editando, o null
     */
    public static synchronized CardDoctor.Problem nameProblem(final String name, final String editing) {
        final String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return new CardDoctor.Problem(true, "nameEmpty");
        }
        if (n.length() > MAX_NAME) {
            return new CardDoctor.Problem(true, "nameLong", MAX_NAME);
        }
        // Los mazos se guardan en una linea "2 Nombre|USER": una barra, un + o un #
        // la romperian. "A-" delante es como marca Forge las rebalanceadas de Arena.
        if (!n.matches("[\\p{L}\\p{M}\\p{N} ',.!?&:\\-]+") || !n.matches(".*[\\p{L}\\p{N}].*") || n.startsWith("A-")) {
            return new CardDoctor.Problem(true, "nameChars");
        }
        if (realNames().contains(plain(n))) {
            return new CardDoctor.Problem(true, "nameReal", n);
        }
        for (final String other : ENTRIES.keySet()) {
            if (plain(other).equals(plain(n)) && (editing == null || !other.equalsIgnoreCase(editing))) {
                return new CardDoctor.Problem(true, "nameMine", n);
            }
        }
        return null;
    }

    /** Sin acentos, mayusculas ni signos: "Loto Negro" y "loto-negro" son el mismo nombre. */
    static String plain(final String s) {
        return StringUtils.stripAccents(s).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** Los de todas las cartas de Magic: cada cara, en ingles y en el idioma del jugador. */
    private static Set<String> realNames() {
        if (realNames == null) {
            final Set<String> out = new HashSet<>();
            final StaticData data = StaticData.instance();
            for (final CardDb db : List.of(data.getCommonCards(), data.getVariantCards())) {
                for (final ICardFace face : db.getAllFaces()) {
                    if (ENTRIES.containsKey(face.getName())) {
                        continue;
                    }
                    out.add(plain(face.getName()));
                    if (face.getFlavorName() != null) {
                        out.add(plain(face.getFlavorName()));
                    }
                    final String mine = forge.util.CardTranslation.getTranslatedName(face.getName());
                    if (mine != null) {
                        out.add(plain(mine));
                    }
                }
            }
            // Las reliquias de Ascenso se pintan por su nombre (CardNode).
            forge.neo.ascent.AscentRelics.allCardNames().forEach(n -> out.add(plain(n)));
            out.remove("");
            realNames = out;
        }
        return realNames;
    }

    // ------------------------------------------------------------- guardar

    /**
     * Guarda la carta y la deja lista para jugar sin reiniciar.
     *
     * @param before la que se estaba editando, o null si es nueva
     * @return lo que tiene de malo; si hay algun error NO se ha guardado nada
     */
    public static synchronized List<CardDoctor.Problem> save(final CustomCard card, final Entry before)
            throws IOException {
        final List<CardDoctor.Problem> problems = new ArrayList<>(CardDoctor.check(card));
        final String oldName = before == null ? null : before.name();
        final CardDoctor.Problem name = nameProblem(card.cardName(), oldName);
        if (name != null) {
            problems.add(0, name);
        }
        if (!CardDoctor.canSave(problems)) {
            return problems;
        }
        Files.createDirectories(dir().toPath());
        final File file = before != null ? before.file : freeFile(card.cardName());
        // Primero a un lado y luego a su sitio: si se corta a medias, la de antes sigue.
        final File tmp = new File(file.getPath() + ".tmp");
        Files.write(tmp.toPath(), card.toFile().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        final Entry e = new Entry(file, CustomCard.parse(card.toFile()), problems);
        e.paper = register(card);
        if (oldName != null) {
            ENTRIES.remove(oldName);
            ENTRIES.values().removeIf(x -> x.file.equals(file));
        }
        ENTRIES.put(e.name(), e);
        if (before != null && before.paper != null && before.paper != e.paper) {
            renameInDecks(before.paper, e.paper);
        }
        changed();
        return problems;
    }

    public static synchronized boolean delete(final Entry e) {
        if (e.file.exists() && !e.file.delete()) {
            return false;
        }
        pictureFile(e).delete();
        frameFile(e).delete();
        faceFile(e).delete();
        ENTRIES.values().removeIf(x -> x.file.equals(e.file));
        changed();
        return true;
    }

    private static File freeFile(final String name) {
        final String slug = StringUtils.stripAccents(name).toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        final String base = slug.isEmpty() ? "card" : slug;
        File f = new File(dir(), base + ".txt");
        for (int i = 2; f.exists(); i++) {
            f = new File(dir(), base + "_" + i + ".txt");
        }
        return f;
    }

    /** Lo que hay que rehacer cuando cambian las cartas (el catalogo del editor). */
    private static Runnable onChange = () -> { };

    public static void setOnChange(final Runnable r) {
        onChange = r == null ? () -> { } : r;
    }

    private static void changed() {
        onChange.run();
    }

    /**
     * Mete la carta en el motor, o cambia la que ya estaba. El motor no sabe QUITAR una
     * carta, asi que al editarla se le cambian las reglas al mismo objeto
     * ({@code putCard}): los mazos ya abiertos ven la nueva.
     */
    private static PaperCard register(final CustomCard card) {
        final CardRules rules = CardRules.fromScript(card.script());
        rules.setCustom();
        final CardDb db = StaticData.instance().getVariantCards();
        final String name = rules.getName();
        for (final PaperCard old : db.getAllCards(name)) {
            if (EDITION.equals(old.getEdition())) {
                db.getEditor().putCard(rules);
                return old;
            }
        }
        db.loadCard(name, EDITION, rules);
        final PaperCard paper = new PaperCard(rules, EDITION, CardRarity.Rare);
        db.addCard(paper);
        return paper;
    }

    /** Sin {@code Files.readString}: en Android no existe hasta la 13. */
    private static String read(final File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------- la imagen

    private static File beside(final Entry e, final String ending) {
        final String n = e.file.getName();
        return new File(e.file.getParentFile(), n.substring(0, n.length() - ".txt".length()) + ending);
    }

    /** La foto que puso el jugador, al lado del fichero de la carta. */
    public static File pictureFile(final Entry e) {
        return beside(e, ".art.png");
    }

    /** El marco que cargo el jugador ({@link CardFrame#OWN}), ya al tamanyo de la carta. */
    public static File frameFile(final Entry e) {
        return beside(e, ".frame.png");
    }

    /** La cara de la carta ya dibujada, que es lo que se ve jugando. */
    public static File faceFile(final Entry e) {
        return beside(e, ".png");
    }

    /** La carta de una clave de imagen ({@code c:Nombre|USER|1}), o null si no es de estas. */
    public static Entry byImageKey(final String key) {
        if (key == null || !key.startsWith(forge.ImageKeys.CARD_PREFIX) || !key.contains("|" + EDITION)) {
            return null;
        }
        // La clave lleva el nombre sin acentos (PaperCard.getImageKey).
        final String name = key.substring(forge.ImageKeys.CARD_PREFIX.length(), key.indexOf('|'));
        synchronized (CustomCards.class) {
            for (final Entry e : ENTRIES.values()) {
                if (e.paper != null && StringUtils.stripAccents(e.name()).equalsIgnoreCase(name)) {
                    return e;
                }
            }
        }
        return null;
    }

    /**
     * El guion de una carta de Magic, para partir de ella. En la aplicacion van todos
     * dentro de un zip; en desarrollo, sueltos.
     *
     * @return null si no se encuentra
     */
    public static String realScript(final PaperCard card) {
        final String path = card == null ? null : card.getRules().getPath();
        if (path == null) {
            return null;
        }
        try {
            final File loose = new File(path);
            if (loose.isFile()) {
                return read(loose);
            }
            final File zip = new File(ForgeConstants.CARD_DATA_DIR, "cardsfolder.zip");
            if (!zip.isFile()) {
                return null;
            }
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(zip)) {
                final java.util.zip.ZipEntry in = z.getEntry(path);
                if (in == null) {
                    return null;
                }
                final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                final byte[] part = new byte[8192];
                try (java.io.InputStream from = z.getInputStream(in)) {
                    for (int n = from.read(part); n >= 0; n = from.read(part)) {
                        out.write(part, 0, n);
                    }
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (final IOException e) {
            return null;
        }
    }

    // ------------------------------------------------------------- mazos

    /** Si ese mazo lleva alguna carta creada. */
    public static boolean inDeck(final forge.deck.Deck deck) {
        if (deck == null || ENTRIES.isEmpty()) {
            return false;
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.getAllCardsInASinglePool(true, true)) {
            if (isMine(e.getKey())) {
                return true;
            }
        }
        return false;
    }

    /** El mismo mazo sin ellas (una copia; el mismo si no lleva ninguna). */
    public static forge.deck.Deck without(final forge.deck.Deck deck) {
        if (!inDeck(deck)) {
            return deck;
        }
        final forge.deck.Deck out = new forge.deck.Deck(deck, deck.getName());
        for (final Map.Entry<forge.deck.DeckSection, forge.deck.CardPool> s : out) {
            s.getValue().removeIf(CustomCards::isMine);
        }
        return out;
    }

    /** Todos los almacenes de mazos tuyos, colecciones incluidas. */
    private static List<forge.util.storage.IStorage<forge.deck.Deck>> storages() {
        final Set<forge.util.storage.IStorage<forge.deck.Deck>> out =
                Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (final forge.neo.match.NeoFormat f : List.of(forge.neo.match.NeoFormat.COMMANDER,
                forge.neo.match.NeoFormat.ESTANDAR, forge.neo.match.NeoFormat.BRAWL,
                forge.neo.match.NeoFormat.OATHBREAKER, forge.neo.match.NeoFormat.TINY_LEADERS)) {
            out.add(f.storage());
            for (final String c : forge.neo.deck.DeckCollections.list(f)) {
                final forge.util.storage.IStorage<forge.deck.Deck> s = forge.neo.deck.DeckCollections.storage(f, c);
                if (s != null) {
                    out.add(s);
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static boolean has(final forge.deck.Deck deck, final PaperCard card) {
        for (final Map.Entry<forge.deck.DeckSection, forge.deck.CardPool> s : deck) {
            if (s.getValue().contains(card)) {
                return true;
            }
        }
        return false;
    }

    /** Los mazos tuyos que llevan esa carta (sus nombres). */
    public static List<String> decksWith(final PaperCard card) {
        final List<String> out = new ArrayList<>();
        if (card != null) {
            for (final forge.util.storage.IStorage<forge.deck.Deck> s : storages()) {
                for (final forge.deck.Deck d : s) {
                    if (has(d, card)) {
                        out.add(d.getName());
                    }
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    /**
     * Le has cambiado el nombre: los mazos guardan la carta por su nombre, asi que se
     * cambia en todos los que la llevan.
     */
    private static void renameInDecks(final PaperCard old, final PaperCard now) {
        for (final forge.util.storage.IStorage<forge.deck.Deck> s : storages()) {
            for (final forge.deck.Deck d : listOf(s)) {
                if (!has(d, old)) {
                    continue;
                }
                for (final Map.Entry<forge.deck.DeckSection, forge.deck.CardPool> sec : d) {
                    final int n = sec.getValue().count(old);
                    if (n > 0) {
                        sec.getValue().remove(old, n);
                        sec.getValue().add(now, n);
                    }
                }
                s.add(d);
            }
        }
    }

    private static List<forge.deck.Deck> listOf(final forge.util.storage.IStorage<forge.deck.Deck> s) {
        final List<forge.deck.Deck> out = new ArrayList<>();
        s.forEach(out::add);
        return out;
    }
}
