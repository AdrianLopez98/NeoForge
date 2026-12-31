package forge.neo.card;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Los nombres de las imagenes de Scryfall, los de antes y los de despues del
 * <b>1 de enero de 2027</b>.
 *
 * <p>Scryfall lo anuncio el 14-10-2026 (blog "New WebP images + JPEG
 * deprecations"; nos llego por Discord el 18-12-2026): las imagenes pasan a
 * WebP, y de los JPEG solo queda uno, el de la carta entera de siempre
 * ({@code normal}, que en la API se llama ya {@code jpeg} y es el MISMO
 * fichero). {@code art_crop}, {@code large}, {@code border_crop} y
 * {@code small} en JPEG desaparecen:
 *
 * <pre>
 *   antes (JPEG)   ahora              direccion de la CDN
 *   normal         jpeg  (JPEG)       /normal/...jpg   (no cambia)
 *   art_crop       art   (WebP)       /art_crop/...jpg -> /art/...webp
 *   large          display (WebP)     /large/...jpg    -> /display/...webp
 *   --             grid  (WebP)       la carta entera en WebP: la que pedira
 *                                     Forge cuando entre su cambio (#12983)
 * </pre>
 *
 * <p>Lo que se pide es siempre lo NUEVO ({@link #modern}) y, si Scryfall
 * contesta 404, lo de antes ({@link #legacy}): hasta el dia 1 hay cartas
 * que puede que aun no tengan su WebP hecho, y despues lo de antes ya no
 * existe. La carta entera se pide en {@code jpeg} y no en {@code grid}: es la
 * misma foto, sin pasar a WebP, y la puede leer cualquiera que comparta la
 * cache (la Aventura, un Forge instalado).
 *
 * <p>Lo que ya esta bajado no se toca ni se vuelve a pedir: se busca por el
 * mismo nombre de siempre. Que un WebP se guarde como JPEG es cosa de
 * {@link ImageSave}; que se pueda leer uno que ya este en disco, de
 * {@link WebpImages}.
 *
 * <p><b>Sin JavaFX ni {@code javax.imageio}</b>: Android la usa desde el jar.
 * La prueba {@code run.cmd imagecheck}.
 */
public final class ScryfallVersions {

    private ScryfallVersions() {
    }

    /** Version de la API: de -> a. El primero es lo de antes; el segundo, lo nuevo. */
    private static final String[][] API = {
            {"normal", "jpeg"},
            {"art_crop", "art"},
            {"large", "display"},
    };

    /** Carpeta de la CDN y extension: lo de antes -> lo nuevo. */
    private static final String[][] CDN = {
            {"/art_crop/", ".jpg", "/art/", ".webp"},
            {"/large/", ".jpg", "/display/", ".webp"},
    };

    private static final String CDN_HOST = "cards.scryfall.io";

    /**
     * La misma imagen con el nombre nuevo. Lo que no es de Scryfall, o ya es
     * nuevo, se devuelve tal cual.
     */
    public static String modern(final String url) {
        if (url == null) {
            return null;
        }
        String out = url;
        // grid (WebP) es la carta entera: se pide su JPEG, que sigue vivo.
        out = swapParam(out, "grid", "jpeg");
        for (final String[] v : API) {
            out = swapParam(out, v[0], v[1]);
        }
        out = swapCdn(out, "/grid/", ".webp", "/normal/", ".jpg");
        // Desde el #12983 de Forge (28-12-2026) CdnUuidCache.cdnUrl acaba SIEMPRE en
        // .webp, tambien si se le pide "normal": esa direccion no existe (404), y no
        // bajaba ni una carta en bloque (Reddit, 30-12-2026, calidad maxima).
        out = swapCdn(out, "/normal/", ".webp", "/normal/", ".jpg");
        for (final String[] c : CDN) {
            out = swapCdn(out, c[0], c[1], c[2], c[3]);
        }
        return out;
    }

    /** La misma imagen con el nombre de antes del 1-1-2027, o tal cual si no lo tiene. */
    public static String legacy(final String url) {
        if (url == null) {
            return null;
        }
        String out = url;
        for (final String[] v : API) {
            out = swapParam(out, v[1], v[0]);
        }
        for (final String[] c : CDN) {
            out = swapCdn(out, c[2], c[3], c[0], c[1]);
        }
        return out;
    }

    /**
     * La direccion de {@code image_uris} con el nombre nuevo y, si la ficha
     * aun no lo trae, el de antes ({@code jpeg} y {@code normal}...).
     *
     * @param modernKey el nombre nuevo ({@code jpeg}, {@code art}, {@code display})
     *                  o uno que no ha cambiado ({@code png})
     */
    public static String imageUri(final JsonObject uris, final String modernKey) {
        if (uris == null || modernKey == null) {
            return null;
        }
        final String url = string(uris, modernKey);
        if (url != null) {
            return url;
        }
        for (final String[] v : API) {
            if (v[1].equals(modernKey)) {
                return string(uris, v[0]);
            }
        }
        return null;
    }

    /** Si estos bytes son un WebP (RIFF....WEBP), se llame como se llame el fichero. */
    public static boolean isWebp(final byte[] head) {
        return head != null && head.length >= 12
                && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F'
                && head[8] == 'W' && head[9] == 'E' && head[10] == 'B' && head[11] == 'P';
    }

    /** Lo mismo mirando el fichero (solo los 12 primeros bytes). */
    public static boolean isWebp(final File file) {
        if (file == null || !file.isFile()) {
            return false;
        }
        final byte[] head = new byte[12];
        // Sin readNBytes: Android no lo tiene hasta la API 33.
        try (FileInputStream in = new FileInputStream(file)) {
            int got = 0;
            while (got < head.length) {
                final int n = in.read(head, got, head.length - got);
                if (n < 0) {
                    return false;
                }
                got += n;
            }
            return isWebp(head);
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * Este {@code .jpg} si esta, o el mismo nombre en {@code .webp} si esta ese,
     * o null. El {@code .webp} es lo que deja Forge cuando le llega un WebP
     * (su cambio #12983, y su descarga por expansion): sin mirarlo, lo bajado
     * contaria como que falta y se pediria otra vez para siempre.
     */
    public static File existing(final File jpg) {
        if (jpg == null) {
            return null;
        }
        if (jpg.exists()) {
            return jpg;
        }
        final File webp = webpTwin(jpg);
        return webp != null && webp.exists() ? webp : null;
    }

    /** El mismo fichero en {@code .webp}, o null si no se llama {@code .jpg}. */
    public static File webpTwin(final File jpg) {
        final String name = jpg == null ? null : jpg.getName();
        if (name == null || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".jpg")) {
            return null;
        }
        return new File(jpg.getParentFile(), name.substring(0, name.length() - 4) + ".webp");
    }

    private static String string(final JsonObject o, final String key) {
        final JsonElement e = o.get(key);
        if (e == null || !e.isJsonPrimitive()) {
            return null;
        }
        final String s = e.getAsString();
        return s == null || s.isEmpty() ? null : s;
    }

    /** {@code version=de} por {@code version=a}, solo el parametro entero. */
    private static String swapParam(final String url, final String from, final String to) {
        final String key = "version=" + from;
        int at = url.indexOf(key);
        while (at >= 0) {
            final int end = at + key.length();
            final boolean whole = (at > 0 && (url.charAt(at - 1) == '?' || url.charAt(at - 1) == '&'))
                    && (end == url.length() || url.charAt(end) == '&' || url.charAt(end) == '#');
            if (whole) {
                return url.substring(0, at) + "version=" + to + url.substring(end);
            }
            at = url.indexOf(key, end);
        }
        return url;
    }

    /** {@code cards.scryfall.io/<de>/....<ext>} por la otra carpeta y extension. */
    private static String swapCdn(final String url, final String fromDir, final String fromExt,
                                  final String toDir, final String toExt) {
        final int host = url.indexOf(CDN_HOST + fromDir);
        if (host < 0) {
            return url;
        }
        final int q = url.indexOf('?', host);
        final String path = q < 0 ? url : url.substring(0, q);
        final String rest = q < 0 ? "" : url.substring(q);
        if (!path.endsWith(fromExt)) {
            return url;
        }
        final int dir = host + CDN_HOST.length();
        return path.substring(0, dir) + toDir + path.substring(dir + fromDir.length(),
                path.length() - fromExt.length()) + toExt + rest;
    }
}
