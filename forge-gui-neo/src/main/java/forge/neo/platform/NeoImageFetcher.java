package forge.neo.platform;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.Date;

import forge.ImageKeys;
import forge.StaticData;
import forge.card.CardEdition;
import forge.item.IPaperCard;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.neo.card.CardArt;
import forge.neo.card.LocalizedPlaceholder;
import forge.util.ImageFetcher;
import forge.util.ImageUtil;
import forge.util.ScryfallRateLimiter;
import forge.util.TextUtil;
import forge.util.ThreadUtil;

/**
 * Descarga de imagenes de carta para la interfaz Neo.
 *
 * <p>Equivalente de {@code SwingImageFetcher} pero sin depender de
 * {@code forge-gui-desktop}. Usa {@code javax.imageio} (que es parte de
 * java.desktop, no de Swing) para decodificar y guardar.
 *
 * <p>Las imagenes vienen de Scryfall, y el rate limit y el enfriamiento los
 * gestiona el motor: hay que respetarlos llamando a
 * {@link ScryfallRateLimiter#acquire} y {@link ScryfallRateLimiter#noteIfRateLimited},
 * que es justo lo que hace {@link #doFetch}. No descargar por nuestra cuenta
 * saltandonos esto.
 *
 * <p><b>09-09-2026</b>: eso vivia como {@code protected} dentro de
 * {@code ImageFetcher} ({@code paceScryfall}, {@code scryfallCoolingDown},
 * {@code scryfallCooldownTime}...) y Card-Forge lo saco a la clase
 * {@link ScryfallRateLimiter}. Es exactamente el caso de la seccion 9 de
 * las notas de diseño: el rebase compila mal, el compilador dice cual, y el arreglo es
 * llamar a lo nuevo. Lo unico que no vino con ello es <b>cuanto queda</b> de
 * enfriamiento — ver {@link #coolingDownSecondsLeft()}.
 */
public class NeoImageFetcher extends ImageFetcher {

    /** {@code -Dneo.images.debug=true} para ver cada intento de descarga. */
    private static final boolean DEBUG = Boolean.getBoolean("neo.images.debug");

    /**
     * Si Scryfall nos ha limitado y estamos esperando a que se le pase.
     *
     * <p>Lo unico que hace es abrir al publico lo que la clase base guarda como
     * {@code protected}. Hace falta fuera porque durante el enfriamiento — que
     * dura lo que diga el <b>Retry-After</b> — {@code fetchImage} descarta las peticiones
     * <b>sin avisar a nadie</b>: quien esperaba una imagen no se entera de que
     * no va a llegar. Ver {@code CardImages.watch}.
     */
    public boolean isCoolingDown() {
        return ScryfallRateLimiter.isCoolingDown();
    }

    /**
     * Cuando se acaba el enfriamiento, segun lo que vimos NOSOTROS.
     *
     * <p>{@link ScryfallRateLimiter} guarda su fecha en un campo privado y no
     * publica ningun "cuanto queda": lo unico que ofrece es
     * {@code awaitCooldownCleared}, que <b>bloquea</b> el hilo, y eso en una
     * pastilla de la mesa es justo lo que no se puede hacer. Asi que se apunta
     * aqui la fecha en el mismo momento en que se le cuenta el 429, que es el
     * unico sitio donde el numero se conoce de verdad.
     *
     * <p>No se pierde nada por no ser el suyo: es la MISMA cuenta, hecha a la
     * vez y con el mismo {@code Retry-After}. Y si el corte lo provoca otro
     * (el descargador masivo del motor, por ejemplo), {@link #isCoolingDown()}
     * lo dice igual y esto devuelve 0 — la pastilla avisa sin cuenta atras, que
     * es preferible a inventarse un numero.
     */
    private static volatile Date ourCooldownUntil;

    /**
     * Cuantos segundos quedan de enfriamiento, o 0 si no se sabe.
     *
     * <p>Lo mismo que {@link #isCoolingDown()} pero con el reloj, para poder
     * decirlo en pantalla ("vuelve en 42s") en vez de solo saber que si hay
     * corte.
     */
    public long coolingDownSecondsLeft() {
        if (!ScryfallRateLimiter.isCoolingDown()) {
            return 0;
        }
        final Date until = ourCooldownUntil;
        if (until == null) {
            return 0;
        }
        final long ms = until.getTime() - System.currentTimeMillis();
        return ms <= 0 ? 0 : (ms + 999) / 1000;
    }

    /** Lo que fallo una vez y se puede volver a pedir. Ver {@link forge.neo.card.FetchRetry}. */
    private final forge.neo.card.FetchRetry retry = new forge.neo.card.FetchRetry();

    /**
     * El de Forge, salvo si esa imagen ya fallo en esta sesion: Forge la da por
     * "bajandose" para siempre y se volveria sin hacer nada. Entonces se repite
     * la descarga que no salio.
     */
    @Override
    public void fetchImage(final String imageKey, final Callback callback) {
        if (FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER)) {
            final Runnable again = retry.again(imageKey, this::getDownloadTask);
            if (again != null) {
                ThreadUtil.getServicePool().submit(again);
                return;
            }
        }
        retry.asking(imageKey);
        try {
            super.fetchImage(imageKey, callback);
        } finally {
            retry.asked();
        }
    }

    @Override
    protected Runnable getDownloadTask(final String[] downloadUrls, final String destPath,
                                       final Runnable notifyObservers) {
        final String imageKey = retry.current();
        return () -> {
            retry.start();
            if (DEBUG) {
                System.out.println("[neo-img] tarea para " + destPath
                        + " con " + downloadUrls.length + " url(s)");
            }
            // El pool se traga las excepciones: capturamos todo aqui o los
            // fallos se pierden en silencio y parece que no pasa nada.
            try {
                for (final String original : downloadUrls) {
                    // Las fichas que Forge pide con un numero que Scryfall no
                    // tiene (el Anillo de LTR): ver TokenImageFixes.
                    final String url = forge.neo.card.TokenImageFixes.fix(original);
                    try {
                        if (DEBUG) {
                            System.out.println("[neo-img] intentando " + url);
                        }
                        if (doFetch(url, destPath, notifyObservers)) {
                            return;
                        }
                    } catch (final IOException e) {
                        System.err.println("[neo-img] fallo al descargar " + destPath
                                + " desde " + url + ": " + e);
                        if (!url.startsWith(ForgeConstants.URL_CARDFORGE)) {
                            retry.transientFailure();
                        }
                    }
                }
                retry.exhausted(imageKey, downloadUrls, destPath, notifyObservers);
                System.err.println("[neo-img] agotadas las " + downloadUrls.length
                        + " url(s) sin exito para " + destPath);
            } catch (final Throwable t) {
                System.err.println("[neo-img] error inesperado con " + destPath + ": " + t);
                t.printStackTrace();
            }
        };
    }

    /**
     * Baja la carta en el idioma del juego, si Scryfall la tiene.
     *
     * <p><b>Por que no se pasa por {@code ImageFetcher.fetchImage}</b>, que es
     * el camino normal: porque se corta en seco cuando el fichero de destino ya
     * existe, y el destino que calcula es el de la carpeta COMPARTIDA. O sea
     * que para las cartas que ya tienes en ingles — que son casi todas, 172 MB
     * de cache — nunca llegaria a preguntar por la castellana. Aqui se calcula
     * nuestro destino y se pide solo esa.
     *
     * <p>Lo unico que NO se salta es el trato con Scryfall: sigue pasando por
     * {@code paceScryfall}, la cuenta atras de {@code scryfallCoolingDown} y el
     * aviso de {@code noteScryfallRateLimited} — que estan dentro de
     * {@link #doFetch} — porque es lo que evita que nos corten.
     *
     * @param whenDone se llama SIEMPRE al terminar, haya imagen o no: quien
     *                 espera tiene que poder seguir con el camino de siempre
     */
    public void fetchLocalized(final String imageKey, final Runnable whenDone) {
        final String lang = CardArt.language();
        if (lang == null) {
            whenDone.run();
            return;
        }

        // El recorte de arte no lleva texto: traducirlo no cambia nada y seria
        // una descarga entera para ver exactamente lo mismo.
        if ("Crop".equals(FModel.getPreferences()
                .getPref(ForgePreferences.FPref.UI_CARD_ART_FORMAT))) {
            whenDone.run();
            return;
        }

        final String face = imageKey.endsWith(ImageKeys.BACKFACE_POSTFIX) ? "back" : "";
        final PaperCard card = ImageUtil.getPaperCardFromImageKey(imageKey);
        if (card == null || card.getRules() == null || card.getRules().isCustom()
                || card.getCollectorNumber().equals(IPaperCard.NO_COLLECTOR_NUMBER)) {
            whenDone.run();
            return;
        }

        final String filename = "back".equals(face)
                ? card.getCardAltImageKey() : card.getCardImageKey();
        final File dest = CardArt.fileFor(filename);
        if (dest == null || dest.exists() || CardArt.isMissing(filename)) {
            whenDone.run();
            return;
        }

        final CardEdition edition = StaticData.instance().getEditions().get(card.getEdition());
        if (edition == null) {
            whenDone.run();
            return;
        }
        final String url = ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD
                + ImageUtil.getScryfallDownloadUrl(card, face, edition.getScryfallCode(), lang, false);

        final boolean back = url.contains("&face=back");
        ThreadUtil.getServicePool().submit(() -> {
            Boolean ok = null;
            try {
                ok = fetchLocalizedNow(url, back, dest);
            } catch (final RuntimeException e) {
                System.err.println("[neo-img] error pidiendo " + url + ": " + e);
            }
            if (Boolean.FALSE.equals(ok)) {
                // Que una carta no exista en este idioma es lo normal, no un
                // error. Se anota para no volver a preguntarlo cada arranque.
                // Solo cuando Scryfall LO HA DICHO: sin red, con un 429 o un
                // 5xx no sabemos nada de esta carta (antes un fallo de red la
                // marcaba para siempre), y se vuelve a preguntar otro arranque.
                CardArt.markMissing(filename);
            }
            if (DEBUG) {
                System.out.println("[neo-img] " + lang + ": "
                        + (ok == null ? "no se sabe " : ok ? "OK " : "no hay ") + filename);
            }
            whenDone.run();
        });
    }

    /**
     * Baja la traducida PREGUNTANDO ANTES por su ficha (24-11-2026).
     *
     * <p>Scryfall tiene ficha de muchas impresiones traducidas sin escaneo, y a
     * {@code format=image} les contesta con la carta INGLESA y una banda que
     * dice <i>"Localized Image Not Available"</i>: un 302 y un 200 como los de
     * una imagen buena. Lo unico que lo dice es el {@code image_status} de la
     * ficha. Asi que se pide la ficha ({@code format=json}, la misma peticion a
     * la API que antes) y la imagen sale de su {@code image_uris}, que es la
     * CDN y no gasta cupo. Y por si acaso, lo bajado se mira tambien por los
     * pixeles. Ver {@link LocalizedPlaceholder}.
     *
     * @return {@code true} guardada; {@code false} Scryfall no la tiene en ese
     *         idioma (404, ficha de relleno o imagen de relleno); {@code null}
     *         no se sabe (sin red, 429, 5xx...)
     */
    private Boolean fetchLocalizedNow(final String imageUrl, final boolean back, final File dest) {
        final String jsonUrl = imageUrl.replace("format=image", "format=json");
        if (ScryfallRateLimiter.shouldSkip(jsonUrl)) {
            return null;
        }
        final String json;
        try {
            ScryfallRateLimiter.acquire(jsonUrl);
            final HttpURLConnection http = (HttpURLConnection) new URL(jsonUrl).openConnection();
            http.setRequestProperty("Accept", "application/json");
            http.setRequestProperty("User-Agent", forge.neo.platform.NeoUserAgent.get());
            http.setConnectTimeout(10_000);
            http.setReadTimeout(20_000);
            final int code = http.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                http.disconnect();
                return false;
            }
            if (code != HttpURLConnection.HTTP_OK) {
                if (code == 429) {
                    System.err.println("[neo] Scryfall nos ha limitado. Pausando descargas.");
                    noteOurCooldown(ScryfallRateLimiter.parseRetryAfterSeconds(
                            http.getHeaderField("Retry-After")));
                    ScryfallRateLimiter.noteIfRateLimited(code, jsonUrl,
                            http.getHeaderField("Retry-After"));
                }
                http.disconnect();
                return null;
            }
            try (InputStream in = http.getInputStream()) {
                json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (final IOException e) {
            if (DEBUG) {
                System.out.println("[neo-img] ficha " + jsonUrl + " -> " + e);
            }
            return null;
        }
        if (LocalizedPlaceholder.isNotAvailable(json)) {
            return false;
        }
        // Sin url en la ficha (no deberia pasar) se pide como siempre, por la API.
        final String cdn = LocalizedPlaceholder.imageUrl(json, back);
        final boolean saved;
        try {
            saved = doFetch(cdn != null ? cdn : imageUrl, dest.getPath(), null);
        } catch (final IOException e) {
            if (DEBUG) {
                System.out.println("[neo-img] fallo " + (cdn != null ? cdn : imageUrl) + " -> " + e);
            }
            return null;
        }
        if (!saved) {
            return null;
        }
        return LocalizedPlaceholder.discardIfPlaceholder(dest) ? Boolean.FALSE : Boolean.TRUE;
    }

    /**
     * Baja UNA url a UN fichero, sin pasar por {@code fetchImage}.
     *
     * <p>Para las rebalanceadas de Arena ({@code forge.neo.card.RebalancedArt}):
     * Forge solo sabe pedirlas por la API, que ya no las tiene, y aqui se sabe
     * la url exacta de la CDN. Pasa por {@link #doFetch}, asi que el trato con
     * Scryfall es el mismo de siempre.
     *
     * @param whenDone se llama SIEMPRE al terminar, con si ha ido bien
     */
    public void fetchDirect(final String url, final String destPath,
                            final java.util.function.Consumer<Boolean> whenDone) {
        ThreadUtil.getServicePool().submit(() -> {
            boolean ok = false;
            try {
                ok = doFetch(url, destPath, null);
            } catch (final IOException | RuntimeException e) {
                System.err.println("[neo-img] fallo al descargar " + destPath + " desde " + url + ": " + e);
            }
            if (DEBUG) {
                System.out.println("[neo-img] directa " + (ok ? "OK " : "sin exito ") + destPath);
            }
            whenDone.accept(ok);
        });
    }

    /**
     * Apunta cuando se acaba el corte, con el mismo numero que usa el motor.
     *
     * <p>El respaldo de 30 s es el {@code DEFAULT_COOLDOWN_SECONDS} de
     * {@link ScryfallRateLimiter}, que es privado. Si algun dia lo cambian, lo
     * unico que se desajusta es la cuenta atras de la pastilla — nunca el
     * enfriamiento de verdad, que sigue siendo el suyo.
     */
    private static void noteOurCooldown(final long retryAfterSeconds) {
        final long secs = retryAfterSeconds > 0 ? retryAfterSeconds : 30;
        ourCooldownUntil = new Date(System.currentTimeMillis() + secs * 1000L);
    }

    /**
     * La misma url de la API de Scryfall sin el hueco del idioma vacio
     * ({@code /cards/sld/2918/?...} → {@code /cards/sld/2918?...}), o null si
     * no lo tiene.  Ver el 404 de {@link #doFetch}.
     */
    public static String withoutEmptyLanguage(final String url) {
        if (url == null || !url.startsWith(ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD)) {
            return null;
        }
        final int at = url.indexOf("/?");
        return at < 0 ? null : url.substring(0, at) + url.substring(at + 1);
    }

    private boolean doFetch(final String requested, final String requestedDest,
                            final Runnable notifyObservers) throws IOException {
        return doFetch(requested, requestedDest, notifyObservers, false);
    }

    /**
     * @param legacy pedirla con el nombre de Scryfall de antes del 1-1-2027
     *               ({@code art_crop}, {@code large}, {@code normal}): solo
     *               tras un 404 con el nuevo. Ver forge.neo.card.ScryfallVersions.
     */
    private boolean doFetch(final String requested, final String requestedDest,
                            final Runnable notifyObservers, final boolean legacy) throws IOException {
        // La calidad elegida en Ajustes -> Arte (normal, alta o maxima): Forge
        // pide siempre la normal y la guarda en pics/cards. Una carta se pide a
        // la calidad elegida y va a SU carpeta; una ficha o un sobre, como
        // siempre. Ver forge.neo.card.ImageQuality.
        final forge.neo.card.ImageQuality quality = forge.neo.card.ImageQuality.current();
        final boolean card = forge.neo.card.ImageQuality.isCardImage(requestedDest);
        // Los nombres de Scryfall de despues del 1-1-2027 (WebP; la carta
        // entera sigue en JPEG), y los de antes si se piden a proposito.
        final String modern = card ? quality.rewrite(requested)
                : forge.neo.card.ScryfallVersions.modern(requested);
        final String urlToDownload = legacy ? forge.neo.card.ScryfallVersions.legacy(modern) : modern;
        final String destPath = card ? quality.redirect(requestedDest) : requestedDest;
        if (card && quality != forge.neo.card.ImageQuality.NORMAL) {
            final java.io.File parent = new java.io.File(destPath).getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
        }

        if (disableHostedDownload && urlToDownload.startsWith(ForgeConstants.URL_CARDFORGE)) {
            return false;
        }
        if (ScryfallRateLimiter.shouldSkip(urlToDownload)) {
            retry.transientFailure();
            return false;
        }

        // Scryfall sirve las cartas con borde completo; Forge nombra ese fichero
        // .fullborder.jpg en vez de .full.jpg.
        String destination = destPath;
        if (urlToDownload.contains(".fullborder.jpg")
                || urlToDownload.startsWith(ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD)) {
            destination = TextUtil.fastReplace(destination, ".full.jpg", ".fullborder.jpg");
        }

        final URL url = new URL(urlToDownload);
        ScryfallRateLimiter.acquire(urlToDownload);

        final URLConnection connection = url.openConnection();
        connection.setRequestProperty("Accept", "*/*");
        connection.setRequestProperty("User-Agent", forge.neo.platform.NeoUserAgent.get());
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(20_000);

        if (connection instanceof HttpURLConnection http) {
            final int code = http.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                if (code == 429 || code >= 500) {
                    retry.transientFailure();
                }
                if (code == 429 && ScryfallRateLimiter.isApiUrl(urlToDownload)) {
                    System.err.println("[neo] Scryfall nos ha limitado. Pausando descargas.");
                    // El Retry-After manda; si no viene, el motor pone su
                    // propio minimo. Se apunta la MISMA cuenta para la pastilla
                    // de la mesa -- ver ourCooldownUntil.
                    final long secs = ScryfallRateLimiter.parseRetryAfterSeconds(
                            http.getHeaderField("Retry-After"));
                    noteOurCooldown(secs);
                    ScryfallRateLimiter.noteIfRateLimited(code, urlToDownload,
                            http.getHeaderField("Retry-After"));
                }
                http.disconnect();
                // UN 404 CON EL IDIOMA VACIO, SE PRUEBA UNA VEZ SIN LA BARRA
                // (18-11-2026, Muad'Dib, Prophet Foretold del Secret Lair de
                // Dune, ensenyada ese dia).  Forge pide ".../cards/sld/2918/?
                // format=image": la barra es el hueco del idioma, vacio.  Con
                // las cartas recien anunciadas Scryfall da 404 por ahi y la
                // imagen por ".../cards/sld/2918?format=image", que para el es
                // la misma peticion.  Solo cuesta una peticion mas, solo tras
                // un 404, y la segunda ya no lleva "/?" asi que no se repite.
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    final String sinIdioma = withoutEmptyLanguage(requested);
                    if (sinIdioma != null) {
                        // Esa ya prueba, si falla, el nombre de antes.
                        return doFetch(sinIdioma, requestedDest, notifyObservers, legacy);
                    }
                    // CON EL NOMBRE DE ANTES (18-12-2026): hasta el 1-1-2027
                    // puede haber cartas sin su WebP hecho todavia. Despues
                    // ya no existe y es un 404 mas, una vez y sin bucle.
                    if (!legacy && !modern.equals(forge.neo.card.ScryfallVersions.legacy(modern))) {
                        return doFetch(requested, requestedDest, notifyObservers, true);
                    }
                }
                return false;
            }
        }

        // Los bytes TAL CUAL, despues de mirar que son una imagen. Antes se
        // decodificaba y se volvia a escribir en JPG, como el Swing de Forge:
        // el PNG de la calidad "Maxima" trae transparencia, el escritor JPG de
        // Java devuelve false con ella, y no bajaba ni una carta suelta
        // (Discord, 14-10-2026). Ver forge.neo.card.ImageSave.
        final byte[] bytes;
        try (InputStream is = connection.getInputStream()) {
            bytes = is.readAllBytes();
        }
        if (!forge.neo.card.ImageSave.save(bytes, new File(destination))) {
            return false;
        }
        if (DEBUG) {
            System.out.println("[neo-img] guardada en " + destination);
        }
        // El notifyObservers de Forge hace assertExecutedByEdt(true): hay que
        // ejecutarlo en el hilo de interfaz o lanza IllegalStateException y el
        // callback nunca llega (la imagen queda en disco pero nadie se entera).
        if (notifyObservers != null) {
            forge.gui.GuiBase.getInterface().invokeInEdtLater(notifyObservers);
        }
        return true;
    }
}
