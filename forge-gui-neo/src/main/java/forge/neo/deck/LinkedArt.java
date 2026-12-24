package forge.neo.deck;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.StaticData;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.card.OwnImage;
import forge.neo.match.NeoFormat;

/**
 * <b>Los dibujos propios que trae un mazo de Archidekt</b> (Discord,
 * 24-12-2026: <i>"I have some custom artwork for real, already existing cards
 * saved in one of my Archidekt decks"</i>). La carta la mete
 * {@code ArchidektCustomCards}; aqui se decide en QUE impresion va su dibujo y
 * se baja.
 *
 * <p><b>La imagen propia es de la impresion, no del mazo</b>
 * ({@link OwnImage}): puesta en el Sol Ring de siempre, saldria en todos tus
 * mazos. Por eso {@link Printings} busca una impresion que no uses en ningun
 * otro. De paso, siete bosques con siete dibujos son siete impresiones, y no
 * uno pisando a otro. Al actualizar desde el enlace cae en las mismas, porque
 * la marca de la imagen guarda de donde vino.
 *
 * <p><b>Nunca se pisa una imagen que has puesto tu a mano.</b>
 *
 * <p>Red: una vez, de una en una, con tope de imagenes y de tamanyo, y solo del
 * almacen de Archidekt - la direccion viene dentro de un mazo que ha escrito
 * cualquiera. Tres fallos seguidos y se deja. Java puro: Android la usa por el
 * jar y cada uno instala la imagen con lo suyo ({@link Installer}).
 */
public final class LinkedArt {

    /** Un dibujo: a que cara de que impresion va, de donde sale y con que mazo vino. */
    public record Art(PaperCard card, boolean back, String imageUrl, String deckUrl) {
        public String key() {
            return card.getImageKey(back);
        }
    }

    /** Guarda la imagen de esa clave con la forma de una carta. false si no ha podido. */
    @FunctionalInterface
    public interface Installer {
        boolean install(String imageKey, byte[] image, String extension) throws IOException;
    }

    private static final int MAX_IMAGES = 200;
    private static final int MAX_BYTES = 6 * 1024 * 1024;
    private static final int TIMEOUT_MS = 12_000;
    private static final int GIVE_UP_AFTER = 3;

    private LinkedArt() {
    }

    // ---------------------------------------------------------------
    // Que hay que bajar
    // ---------------------------------------------------------------

    /**
     * Los que faltan por poner de verdad: ni los que ya estan (del mismo
     * enlace), ni donde el jugador puso una imagen a mano, ni los de una carta
     * que al final no esta en el mazo con esa impresion (la Quest la cambia por
     * una que tengas).
     */
    public static List<Art> pending(final List<Art> all, final Deck deck) {
        final List<Art> out = new ArrayList<>();
        for (final Art art : all) {
            final String key = art.key();
            final String linked = OwnImage.linkedImage(key);
            if (art.imageUrl().equals(linked) || (linked == null && OwnImage.isOwn(key))) {
                continue;
            }
            if (deck != null && !has(deck, art.card())) {
                continue;
            }
            out.add(art);
        }
        return out.size() > MAX_IMAGES ? List.copyOf(out.subList(0, MAX_IMAGES)) : List.copyOf(out);
    }

    private static boolean has(final Deck deck, final PaperCard card) {
        for (final Map.Entry<DeckSection, CardPool> section : deck) {
            for (final Map.Entry<PaperCard, Integer> e : section.getValue()) {
                if (samePrinting(e.getKey(), card)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean samePrinting(final PaperCard a, final PaperCard b) {
        return a.getName().equals(b.getName()) && a.getImageKey(false).equals(b.getImageKey(false));
    }

    /** Lo que van a pesar, para decirlo antes: rondan los 0,7 MB cada uno. */
    public static int megabytes(final List<Art> arts) {
        return Math.max(1, (int) Math.ceil(arts.size() * 0.7));
    }

    /** Si esa direccion es del almacen de imagenes de Archidekt. Cualquier otra no se pide. */
    public static boolean isTrusted(final String url) {
        try {
            final URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && "storage.googleapis.com".equals(uri.getHost())
                    && uri.getPort() == -1 && uri.getUserInfo() == null
                    && uri.getPath() != null && uri.getPath().startsWith("/topdekt-user/")
                    && !uri.getPath().contains("..");
        } catch (final RuntimeException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------
    // Bajarlos
    // ---------------------------------------------------------------

    /** Los baja y los pone. Fuera del hilo de interfaz. Devuelve cuantos se han puesto. */
    public static int download(final List<Art> arts, final Installer installer) {
        int done = 0;
        int failedInARow = 0;
        for (final Art art : arts) {
            try {
                final byte[] image = fetch(art.imageUrl());
                final String ext = extension(image);
                // Se mira otra vez: mientras tanto has podido poner una tuya.
                final boolean byHand = OwnImage.isOwn(art.key()) && OwnImage.linkedImage(art.key()) == null;
                if (ext != null && !byHand && installer.install(art.key(), image, ext)) {
                    OwnImage.link(art.key(), art.imageUrl(), art.deckUrl());
                    done++;
                }
                failedInARow = 0;
            } catch (final IOException | RuntimeException e) {
                System.out.println("[neo] el dibujo de " + art.card().getName() + " no ha bajado: " + e);
                if (++failedInARow >= GIVE_UP_AFTER) {
                    break;
                }
            }
        }
        return done;
    }

    private static byte[] fetch(final String url) throws IOException {
        if (!isTrusted(url)) {
            throw new IOException("direccion que no es de Archidekt");
        }
        final HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            try (InputStream in = c.getInputStream()) {
                // A mano y no readNBytes: Android no lo tiene hasta el 13.
                final java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                final byte[] chunk = new byte[16 * 1024];
                int n;
                while ((n = in.read(chunk)) > 0) {
                    out.write(chunk, 0, n);
                    if (out.size() > MAX_BYTES) {
                        throw new IOException("pesa demasiado");
                    }
                }
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }

    /** Por lo que ES y no por como se llama: PNG o JPEG, que es lo que Forge sabe leer. */
    static String extension(final byte[] b) {
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return ".png";
        }
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 ? ".jpg" : null;
    }

    // ---------------------------------------------------------------
    // En que impresion va cada uno
    // ---------------------------------------------------------------

    /** Reparte impresiones durante UNA importacion. */
    public static final class Printings {
        private final String deckUrl;
        /** Los dibujos que trae el mazo ahora: el sitio de uno que sigue no se le quita. */
        private final Set<String> current;
        /** nombre + dibujo -> impresion: dos lineas iguales son la misma carta. */
        private final Map<String, PaperCard> given = new HashMap<>();
        private final Set<String> taken = new HashSet<>();
        private final List<Art> arts = new ArrayList<>();
        /**
         * Lo que hay puesto en cada impresion: "" nada, {@link #BY_HAND} una
         * tuya, o el enlace de la que vino con un mazo. Se apunta porque un
         * bosque tiene cientos de impresiones y un mazo, muchos bosques.
         */
        private final Map<String, String> state = new HashMap<>();
        private static final String BY_HAND = "\n";
        /** Las impresiones que usan TUS otros mazos; se miran solo si hace falta. */
        private Set<String> elsewhere;

        /** @param incoming el mazo que se importa, con sus cartas normales ya dentro */
        public Printings(final String deckUrl, final Set<String> current, final Deck incoming) {
            this.deckUrl = deckUrl == null ? "" : deckUrl.trim();
            this.current = current;
            collect(incoming, taken);
        }

        public List<Art> arts() {
            return List.copyOf(arts);
        }

        /**
         * La impresion de {@code real} para ese dibujo, y lo apunta para bajar.
         * Sin dibujo, o sin ninguna libre, la de siempre y sin el.
         */
        public PaperCard choose(final PaperCard real, final String front, final String back) {
            final String url = front != null && isTrusted(front) ? front : null;
            if (url == null) {
                return real;
            }
            final String id = real.getName() + '\n' + url;
            final PaperCard before = given.get(id);
            if (before != null) {
                return before;
            }
            final PaperCard card = pick(real, url);
            if (card == null) {
                return real;
            }
            given.put(id, card);
            taken.add(card.getImageKey(false));
            arts.add(new Art(card, false, url, deckUrl));
            if (back != null && isTrusted(back) && card.hasBackFace()) {
                arts.add(new Art(card, true, back, deckUrl));
            }
            return card;
        }

        private PaperCard pick(final PaperCard real, final String url) {
            final Map<String, PaperCard> all = new LinkedHashMap<>();
            all.put(real.getImageKey(false), real);
            final List<PaperCard> others = new ArrayList<>(
                    StaticData.instance().getCommonCards().getAllCards(real.getName()));
            for (final PaperCard c : others) {
                if (c.getName().equals(real.getName()) && !c.isFoil()) {
                    all.putIfAbsent(c.getImageKey(false), c);
                }
            }
            PaperCard mine = null;
            PaperCard free = null;
            for (final PaperCard c : all.values()) {
                final String key = c.getImageKey(false);
                if (taken.contains(key)) {
                    continue;
                }
                final String linked = state.computeIfAbsent(key, Printings::stateOf);
                if (url.equals(linked)) {
                    return c;
                }
                if (linked.equals(BY_HAND)) {
                    continue;
                }
                if (!linked.isEmpty()) {
                    // De este mismo mazo, con un dibujo que ya no trae: se cambia.
                    if (mine == null && deckUrl.equals(OwnImage.linkedDeck(key)) && !current.contains(linked)) {
                        mine = c;
                    }
                } else if (free == null && !elsewhere().contains(key)) {
                    free = c;
                }
            }
            return mine != null ? mine : free;
        }

        private static String stateOf(final String key) {
            if (!OwnImage.isOwn(key)) {
                return OwnImage.shownPath(key) == null ? BY_HAND : "";
            }
            final String linked = OwnImage.linkedImage(key);
            return linked == null ? BY_HAND : linked;
        }

        private Set<String> elsewhere() {
            if (elsewhere == null) {
                elsewhere = new HashSet<>();
                for (final NeoFormat format : NeoFormat.values()) {
                    try {
                        for (final Deck deck : format.storage()) {
                            // Este mismo mazo, de la vez anterior: esas son suyas.
                            if (!deckUrl.equals(DeckSource.of(deck))) {
                                collect(deck, elsewhere);
                            }
                        }
                    } catch (final RuntimeException e) {
                        System.out.println("[neo] no se han podido mirar los mazos de " + format + ": " + e);
                    }
                }
            }
            return elsewhere;
        }

        private static void collect(final Deck deck, final Set<String> into) {
            for (final Map.Entry<DeckSection, CardPool> section : deck) {
                for (final Map.Entry<PaperCard, Integer> e : section.getValue()) {
                    into.add(e.getKey().getImageKey(false));
                }
            }
        }
    }
}
