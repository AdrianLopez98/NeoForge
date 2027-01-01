package forge.neo.deck;

import java.util.List;
import java.util.Locale;

import forge.deck.Deck;
import forge.game.GameType;

/**
 * Comprueba los mazos de internet sin ventana.
 *
 * <p><b>Es la unica prueba del proyecto que necesita linea</b>, y por eso lo
 * primero que hace es decir si la hay: sin conexion no falla, avisa y se salta
 * la parte que descarga. En el pueblo tiene que poder ejecutarse igual.
 *
 * <p>Lo que se comprueba no se ve en una captura: que las listas de categorias
 * se leen, que el descargador sin ventana de {@link
 * forge.neo.platform.NeoDownloads} pulsa su boton y termina, que los mazos
 * llegan de verdad y que se pueden volver a leer del disco sin red.
 *
 * <p>Se ejecuta con {@code run.cmd netcheck}.
 */
public final class NetCheck {

    private NetCheck() {
    }

    /**
     * La categoria con la que se prueba.
     *
     * <p>Se elige a mano y pequenya a proposito: bajar "EDHREC Average Decks"
     * son cientos de mazos y esto es una comprobacion, no una descarga.
     */
    private static final String SAMPLE = "Commander Quickie";

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;

        listsAreRead();
        formatsWithoutListsSayNo();
        everyFormatSurvivesItsNames();
        unsupportedDeckUrlIsRejected();
        oneDownloadedDeckIsDeleted();
        archidektCustomCardsAreRead();
        linkedArtFindsItsPrinting();
        final String mine = System.getProperty("neo.deck.url");
        if (mine != null) {
            importForReal(mine);
        }
        final boolean online = hasLine();
        if (online) {
            downloadBringsDecks();
            cachedReadsWithoutNetwork();
            deckUrlProvidersAreRouted();
            deckUrlFailuresAreExplained();
        } else {
            System.out.println("  - sin conexion: la parte de descarga se salta");
            cachedReadsWithoutNetwork();
        }

        System.out.println();
        System.out.printf(Locale.ROOT, "  %d comprobaciones OK, %d fallos%n", passed, failed);
        if (failed > 0) {
            System.out.println("  *** HAY FALLOS ***");
        }
    }

    // ---------------------------------------------------------------

    /** Las listas de categorias que trae Forge se leen enteras. */
    private static void listsAreRead() {
        final List<NetDecks.Category> commander = NetDecks.categories(GameType.Commander);
        check("categorias de Commander leidas", commander.size() > 10,
                commander.size() + " categorias");

        final List<NetDecks.Category> constructed = NetDecks.categories(GameType.Constructed);
        check("categorias de construido leidas", constructed.size() > 10,
                constructed.size() + " categorias");

        boolean named = false;
        for (final NetDecks.Category c : commander) {
            if (!c.getName().isBlank()) {
                named = true;
                break;
            }
        }
        check("las categorias tienen nombre", named, "");
    }

    /** Un formato que Forge no cubre no ofrece la pantalla, en vez de fallar. */
    /**
     * Cada formato con lista se puede contar y leer sin lanzar, con TODAS sus
     * categorias. En la 1.0.43 "Meme or Dream?" (el ? no vale en una ruta de
     * Windows) tumbaba la pantalla de mazos de 10 formatos (Discord, 03-11-2026).
     */
    private static void everyFormatSurvivesItsNames() {
        for (final GameType t : new GameType[] {GameType.Constructed, GameType.Commander, GameType.Brawl,
                GameType.Oathbreaker, GameType.TinyLeaders}) {
            String error = "";
            try {
                for (final NetDecks.Category c : NetDecks.categories(t)) {
                    c.getDownloaded();
                }
                NetDecks.cached(t);
            } catch (final RuntimeException e) {
                error = e.toString();
            }
            check(t + ": contar y leer sus categorias no lanza", error.isEmpty(), error);
        }
    }

    private static void formatsWithoutListsSayNo() {
        check("el draft no ofrece mazos de internet",
                !NetDecks.isSupported(GameType.Draft), "");
        check("Commander si los ofrece",
                NetDecks.isSupported(GameType.Commander), "");
        check("un formato sin lista devuelve lista vacia",
                NetDecks.categories(GameType.Draft).isEmpty(), "");
    }

    /** Bajar una categoria trae mazos de verdad. */
    private static void downloadBringsDecks() {
        final NetDecks.Category sample = find(SAMPLE);
        if (sample == null) {
            check("la categoria de prueba existe", false, SAMPLE + " no esta en la lista");
            return;
        }
        System.out.println("  bajando \"" + sample.getName() + "\"...");
        final long started = System.currentTimeMillis();
        final int count = NetDecks.download(sample);
        final long seconds = (System.currentTimeMillis() - started) / 1000;
        check("la descarga termina y trae mazos", count > 0,
                count + " mazos en " + seconds + " s");
        check("los ficheros estan en el disco", sample.getDownloaded() > 0,
                sample.getDownloaded() + " ficheros .dck");
    }

    /**
     * Lo bajado se vuelve a leer del disco sin tocar la red.
     *
     * <p>Es lo que sostiene la pestanya "De internet" de la pantalla de mazos:
     * si esto necesitara conexion, esa pestanya no existiria sin linea.
     */
    private static void cachedReadsWithoutNetwork() {
        final List<Deck> cached = NetDecks.cached(GameType.Commander);
        if (cached.isEmpty()) {
            System.out.println("  - no hay nada bajado todavia: nada que releer");
            return;
        }
        check("los mazos bajados se releen del disco", !cached.isEmpty(),
                cached.size() + " mazos");
        boolean playable = false;
        for (final Deck d : cached) {
            if (d.getMain() != null && d.getMain().countAll() > 0) {
                playable = true;
                break;
            }
        }
        check("los mazos bajados tienen cartas", playable, "");
    }

    /**
     * "Pega la URL y ya" (la auditoría del motor, apartado B7). Un sitio que no sabemos leer se
     * rechaza SIN tocar la red — {@code DeckUrlLoader.getProvider} mira el
     * host antes de abrir ninguna conexión — así que esto vale sin
     * conexión, a diferencia de los otros dos.
     */
    private static void unsupportedDeckUrlIsRejected() {
        try {
            forge.deck.DeckUrlLoader.load("https://example.com/not-a-deck-site");
            check("una URL de un sitio no soportado se rechaza", false,
                    "no lanzó excepción");
        } catch (final java.io.IOException e) {
            check("una URL de un sitio no soportado se rechaza",
                    e.getMessage() != null && !e.getMessage().isBlank(), e.getMessage());
        }
    }

    /**
     * Los cuatro proveedores se reconocen por el host, y de ahí para
     * adelante SÍ llegan a la red — aunque el mazo no exista.
     *
     * <p>No hace falta un mazo de verdad para esto: un 404 de Moxfield es
     * tan buena prueba de "el enrutado funciona" como un mazo real, y no se
     * rompe el día que alguien borre el que se hubiera usado de ejemplo.
     */
    /**
     * El "HTTP 404" de Forge se explica (DeckUrlFailure), sin red: el mensaje
     * es el de Forge con su numero. Informes del 29-09-2026 (Moxfield privado,
     * TappedOut detras de Cloudflare).
     */
    private static void deckUrlFailuresAreExplained() {
        check("404 -> no encontrado", DeckUrlFailure.classify("Moxfield request failed with HTTP 404.")
                == DeckUrlFailure.Kind.NOT_FOUND, "");
        check("403 -> bloqueado", DeckUrlFailure.classify("La solicitud a TappedOut falló con HTTP 403.")
                == DeckUrlFailure.Kind.BLOCKED, "");
        check("429 -> demasiadas", DeckUrlFailure.classify("HTTP 429") == DeckUrlFailure.Kind.TOO_MANY, "");
        check("sin numero -> tal cual", DeckUrlFailure.classify("Card not found: Sol Rnig")
                == DeckUrlFailure.Kind.OTHER, "");
        check("web del enlace", "TappedOut".equals(
                DeckUrlFailure.site("https://tappedout.net/mtg-decks/x/")), "");
    }

    private static void deckUrlProvidersAreRouted() {
        final String[] hosts = {
            "https://moxfield.com/decks/neocheck-not-a-real-deck-id",
            "https://archidekt.com/decks/1/neocheck-not-a-real-deck",
            "https://tappedout.net/mtg-decks/neocheck-not-a-real-deck/",
            "https://www.mtggoldfish.com/deck/neocheck-not-a-real-deck",
        };
        for (final String url : hosts) {
            final String host = url.replaceFirst("^https://(www\\.)?", "").replaceFirst("/.*", "");
            try {
                forge.deck.DeckUrlLoader.load(url);
                // Un mazo de mentira que SI se leyera seria mas raro que un
                // fallo: da igual, cuenta como "el proveedor respondio".
                check(host + ": el proveedor responde", true, "");
            } catch (final java.io.IOException e) {
                // Cualquier IOException aqui viene DESPUES de reconocer el
                // proveedor (si no, seria "sitio no soportado", que ya se
                // prueba aparte). Que el mensaje no diga eso confirma que
                // el enrutado por host funciono.
                final String msg = e.getMessage() == null ? "" : e.getMessage();
                check(host + ": se reconoce y llega a la red",
                        !msg.contains("Moxfield, Archidekt, TappedOut, MTGGoldfish"), msg);
            }
        }
    }

    // ---------------------------------------------------------------

    /**
     * Las cartas personalizadas de Archidekt (Discord, 24-12-2026), con un mazo
     * inventado y sin red: entran por su nombre, cada una a su sitio, y las que
     * no son de Magic se cuentan.
     */
    private static void archidektCustomCardsAreRead() {
        final java.util.Map<String, Object> root = java.util.Map.of(
                "categories", List.of(
                        java.util.Map.of("name", "Maybeboard", "includedInDeck", false),
                        java.util.Map.of("name", "Sideboard", "includedInDeck", false),
                        java.util.Map.of("name", "Ramp", "includedInDeck", true)),
                "customCards", List.of(
                        custom("Atraxa, Praetors' Voice", 1, "Commander"),
                        custom("sol  ring", 1, "Ramp"),
                        custom("Gaea\u2019s Cradle", 1, "Ramp"),
                        custom("Basilisk Gate (Serpentguard Gate)", 1, "Ramp"),
                        custom("My Cool Ring (Arcane Signet)", 1, "Ramp"),
                        custom("Fire // Ice", 1, "Ramp"),
                        custom("Delver of Secrets", 1, "Ramp"),
                        custom("Forest", 7, "Ramp"),
                        custom("Lightning Bolt", 2, "Sideboard"),
                        custom("Counterspell", 1, "Maybeboard"),
                        custom("Neocheck the Invented", 1, "Ramp"),
                        custom("Island", 0, "Ramp")));
        final List<forge.deck.ArchidektCustomCards.Entry> read = forge.deck.ArchidektCustomCards.read(root);
        check("personalizadas: las del maybeboard y las de cero no entran", read.size() == 10, read.size() + "");
        final forge.deck.NeoDeckUrlLoader.Loaded got = forge.deck.NeoDeckUrlLoader.addCustom(new Deck("x"), read, "");
        final Deck deck = got.deck();
        check("personalizadas: el comandante, a la zona de mando",
                deck.getCommanders().size() == 1, deck.getCommanders() + "");
        check("personalizadas: el principal, por su nombre de verdad",
                deck.getMain().countAll() == 13
                        && List.of("Sol Ring", "Gaea's Cradle", "Basilisk Gate", "Arcane Signet", "Delver of Secrets", "Forest")
                                .stream().allMatch(n -> deck.getMain().countByName(n) > 0),
                deck.getMain().countAll() + ": " + deck.getMain());
        check("personalizadas: el banquillo, al banquillo",
                deck.has(forge.deck.DeckSection.Sideboard)
                        && deck.get(forge.deck.DeckSection.Sideboard).countAll() == 2, "");
        check("personalizadas: la inventada se dice",
                got.unknown().equals(List.of("1 Neocheck the Invented")), got.unknown() + "");
        check("un mazo sin personalizadas no cambia nada",
                forge.deck.ArchidektCustomCards.read(java.util.Map.of("cards", List.of())).isEmpty(), "");
    }

    /**
     * En que impresion cae cada dibujo ({@link LinkedArt.Printings}), sin red y
     * con imagenes de mentira: una propia es de la IMPRESION, asi que no puede
     * caer en una que uses en otro mazo ni donde pusiste una a mano.
     */
    private static void linkedArtFindsItsPrinting() {
        final String base = "https://storage.googleapis.com/topdekt-user/images/uploads/";
        final String a = base + "neocheck-a.png";
        final String b = base + "neocheck-b.png";
        final String deckUrl = "https://archidekt.com/decks/0/neocheck";
        check("dibujos: solo se piden al almacen de Archidekt",
                LinkedArt.isTrusted(a) && !LinkedArt.isTrusted("http" + a.substring(5))
                        && !LinkedArt.isTrusted("https://storage.googleapis.com/otro/x.png")
                        && !LinkedArt.isTrusted("https://storage.googleapis.com.example.com/topdekt-user/x.png")
                        && !LinkedArt.isTrusted("https://storage.googleapis.com@example.com/topdekt-user/x.png")
                        && !LinkedArt.isTrusted("https://192.168.1.1/topdekt-user/x.png")
                        && !LinkedArt.isTrusted("nada de nada"), "");
        final forge.item.PaperCard forest = forge.deck.ArchidektCustomCards.realCard("Forest");
        final java.util.Set<String> both = java.util.Set.of(a, b);
        final forge.util.storage.IStorage<Deck> decks = forge.neo.match.NeoFormat.COMMANDER.storage();
        final Deck other = new Deck("neocheck otro mazo");
        other.getMain().add(forest, 1);
        final List<String> touched = new java.util.ArrayList<>();
        try {
            decks.add(other);
            LinkedArt.Printings p = new LinkedArt.Printings(deckUrl, both, new Deck("x"));
            final forge.item.PaperCard one = p.choose(forest, a, null);
            final forge.item.PaperCard two = p.choose(forest, b, null);
            check("dibujos: no en la impresion de otro mazo tuyo",
                    !one.getImageKey(false).equals(forest.getImageKey(false)), one.getImageKey(false));
            check("dibujos: dos dibujos de la misma carta, dos impresiones",
                    !one.getImageKey(false).equals(two.getImageKey(false)), two.getImageKey(false));
            check("dibujos: el mismo dibujo dos veces, la misma",
                    p.choose(forest, a, null) == one && p.arts().size() == 2, p.arts().size() + "");
            check("dibujos: sin dibujo o de otro sitio, la carta de siempre",
                    p.choose(forest, null, null) == forest
                            && p.choose(forest, "https://example.com/x.png", null) == forest, "");

            final Deck deck = new Deck("x");
            deck.getMain().add(one, 1);
            check("dibujos: solo faltan los de cartas que estan en el mazo",
                    LinkedArt.pending(p.arts(), deck).size() == 1 && LinkedArt.pending(p.arts(), null).size() == 2, "");
            final byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 0};
            touched.add(one.getImageKey(false));
            forge.neo.card.OwnImage.install(one.getImageKey(false), new java.io.ByteArrayInputStream(png), ".png");
            forge.neo.card.OwnImage.link(one.getImageKey(false), a, deckUrl);
            check("dibujos: el que ya esta puesto no se vuelve a pedir",
                    LinkedArt.pending(p.arts(), deck).isEmpty(), "");

            p = new LinkedArt.Printings(deckUrl, both, new Deck("x"));
            check("dibujos: al actualizar cae en la misma impresion",
                    p.choose(forest, a, null).getImageKey(false).equals(one.getImageKey(false)), "");
            p = new LinkedArt.Printings(deckUrl, java.util.Set.of(b), new Deck("x"));
            final forge.item.PaperCard changed = p.choose(forest, b, null);
            check("dibujos: si cambia el dibujo, se cambia en la suya",
                    changed.getImageKey(false).equals(one.getImageKey(false))
                            && LinkedArt.pending(p.arts(), null).size() == 1, changed.getImageKey(false));

            forge.neo.card.OwnImage.install(one.getImageKey(false), new java.io.ByteArrayInputStream(png), ".png");
            check("dibujos: una puesta a mano despues no se pisa",
                    LinkedArt.pending(p.arts(), null).isEmpty(), "");
            p = new LinkedArt.Printings(deckUrl, both, new Deck("x"));
            check("dibujos: ni se elige su impresion",
                    !p.choose(forest, a, null).getImageKey(false).equals(one.getImageKey(false)), "");
        } catch (final java.io.IOException e) {
            check("dibujos: se pueden escribir", false, e.toString());
        } finally {
            decks.delete(other.getName());
            touched.forEach(forge.neo.card.OwnImage::restore);
        }
    }

    /** {@code -Dneo.deck.url=...}: importa ESE mazo de verdad, con sus dibujos. */
    private static void importForReal(final String url) {
        try {
            final forge.deck.NeoDeckUrlLoader.Loaded got = forge.deck.NeoDeckUrlLoader.loadAll(url);
            System.out.println("  " + got.deck().getName() + ": " + got.deck().getMain().countAll() + " en el principal, mando "
                    + got.deck().getCommanders() + ", sin reconocer " + got.unknown().size());
            final List<LinkedArt.Art> pending = LinkedArt.pending(got.art(), got.deck());
            pending.forEach(x -> System.out.println("    " + x.key()));
            final long t0 = System.currentTimeMillis();
            final int done = LinkedArt.download(pending, (key, image, ext) ->
                    forge.neo.card.OwnImage.install(key, new java.io.ByteArrayInputStream(image), ext) != null);
            check("los dibujos de " + url, done == pending.size(),
                    done + " de " + pending.size() + " en " + (System.currentTimeMillis() - t0) / 1000 + " s");
            check("y la segunda vez no pide ninguno", LinkedArt.pending(
                    forge.deck.NeoDeckUrlLoader.loadAll(url).art(), got.deck()).isEmpty(), "");
        } catch (final java.io.IOException e) {
            check("importar " + url, false, e.toString());
        }
    }

    private static java.util.Map<String, Object> custom(final String name, final int quantity, final String category) {
        return java.util.Map.of("quantity", quantity, "categories", List.of(category),
                "card", java.util.Map.of("frontName", name));
    }

    /**
     * Borrar UN mazo bajado (Discord, 04-11-2026), sin red: se deja un .dck en
     * la carpeta de una categoria, se lee, se borra, y no vuelve ni del disco
     * ni de la categoria que el motor guarda en memoria.
     */
    private static void oneDownloadedDeckIsDeleted() {
        NetDecks.Category cat = null;
        for (final NetDecks.Category c : NetDecks.categories(GameType.Commander)) {
            if (!c.getName().equalsIgnoreCase(SAMPLE) && c.getName().matches("[A-Za-z0-9 ]+")) {
                cat = c;
                break;
            }
        }
        if (cat == null) {
            check("borrar un mazo bajado", false, "no hay categorias");
            return;
        }
        final java.io.File dir = new java.io.File(forge.localinstance.properties.ForgeConstants.DECK_NET_DIR + cat.getName());
        final boolean existed = dir.isDirectory();
        dir.mkdirs();
        final String name = "NeoNetCheck para borrar";
        final java.io.File file = new java.io.File(dir, "neonetcheck-borrar.dck");
        final Deck fake = new Deck(name);
        fake.getMain().add(forge.model.FModel.getMagicDb().getCommonCards().getCard("Sol Ring"), 1);
        forge.deck.io.DeckSerializer.writeDeck(fake, file);
        cat.refresh();
        try {
            final Deck shown = NetDecks.cached(GameType.Commander).stream()
                    .filter(d -> name.equals(d.getName())).findFirst().orElse(null);
            check("un mazo dejado en la carpeta sale entre los bajados", shown != null, cat.getName());
            if (shown == null) {
                return;
            }
            final boolean deleted = NetDecks.delete(GameType.Commander, shown);
            final boolean gone = NetDecks.cached(GameType.Commander).stream().noneMatch(d -> name.equals(d.getName()));
            check("se borra del disco y no vuelve a salir", deleted && !file.exists() && gone,
                    "borrado=" + deleted + ", fichero=" + file.exists() + ", sigue=" + !gone);
            if (!existed) {
                // La coleccion entera, con una subcarpeta como la de EDHREC y algo que no es un mazo.
                final java.io.File sub = new java.io.File(dir, "average");
                sub.mkdirs();
                forge.deck.io.DeckSerializer.writeDeck(fake, file);
                forge.deck.io.DeckSerializer.writeDeck(fake, new java.io.File(sub, "otro.dck"));
                final java.io.File note = new java.io.File(dir, "nota.txt");
                forge.util.FileUtil.writeFile(note, "mia");
                cat.refresh();
                final int had = NetDecks.cached(GameType.Commander).size();
                final boolean all = NetDecks.deleteAll(cat);
                final int left = NetDecks.cached(GameType.Commander).size();
                check("borrar la coleccion entera: ni en el disco ni en la lista, y lo que no es un mazo se queda",
                        had > left && all && !sub.exists() && !file.exists() && note.exists(),
                        "antes " + had + ", despues " + left);
                note.delete();
                check("una coleccion sin nombre o de fuera no borra nada",
                        !NetDecks.deleteAll(new NetDecks.Category("", GameType.Commander, ""))
                                && !NetDecks.deleteAll(new NetDecks.Category("../commander", GameType.Commander, "")), "");
            }
        } finally {
            file.delete();
            if (!existed) {
                dir.delete();
            }
            cat.refresh();
        }
    }

    private static NetDecks.Category find(final String name) {
        for (final NetDecks.Category c : NetDecks.categories(GameType.Commander)) {
            if (c.getName().equalsIgnoreCase(name)) {
                return c;
            }
        }
        return null;
    }

    /** Si hay linea. Cinco segundos y a lo que toque. */
    private static boolean hasLine() {
        try {
            final java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                    new java.net.URL("https://raw.githubusercontent.com").openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestMethod("HEAD");
            conn.connect();
            conn.disconnect();
            return true;
        } catch (final Exception e) {
            return false;
        }
    }

    private static void check(final String what, final boolean ok, final String detail) {
        if (ok) {
            passed++;
            System.out.println("  OK   " + what + (detail.isEmpty() ? "" : "  (" + detail + ")"));
        } else {
            failed++;
            System.out.println("  FALLA " + what + (detail.isEmpty() ? "" : "  (" + detail + ")"));
        }
    }
}
