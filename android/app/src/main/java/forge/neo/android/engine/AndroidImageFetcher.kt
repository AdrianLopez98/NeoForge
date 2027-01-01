package forge.neo.android.engine

import android.graphics.BitmapFactory
import android.util.Log
import forge.ImageKeys
import forge.StaticData
import forge.gui.GuiBase
import forge.localinstance.properties.ForgeConstants
import forge.util.ImageFetcher
import forge.util.ImageUtil
import forge.util.ScryfallRateLimiter
import forge.util.TextUtil
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date

/**
 * BAJAR EL ARTE DE UNA CARTA.
 *
 * De `ImageFetcher` solo hay que implementar `getDownloadTask`: **toda la parte
 * dificil - que URL, en que idioma, a que fichero - ya la hace el motor** en
 * `fetchImage`, y ahi no se toca nada.  Lo nuestro es abrir la conexion,
 * guardar los bytes y avisar.
 *
 * ---------------------------------------------------------------------------
 * LO QUE NO SE NEGOCIA: EL TRATO CON SCRYFALL
 * ---------------------------------------------------------------------------
 *
 * Scryfall sirve **una peticion cada 100 ms pase lo que pase**, y si te pasas
 * te corta con un 429 y un `Retry-After`.  Quien lleva esa cuenta es el motor
 * (`ScryfallRateLimiter`), asi que hay que pasar por el: `shouldSkip` antes,
 * `acquire` justo antes de conectar y `noteIfRateLimited` cuando conteste mal.
 * Descargar por nuestra cuenta saltandonos esto nos deja sin imagenes durante
 * minutos, y no solo a nosotros.
 *
 * ---------------------------------------------------------------------------
 * LO QUE CAMBIA RESPECTO AL ESCRITORIO
 * ---------------------------------------------------------------------------
 *
 * Alli se decodifica con `javax.imageio` y se vuelve a escribir el JPEG.  Aqui
 * **no existe `javax.imageio`** y ademas no hace falta: se copian los bytes tal
 * cual - que es mas rapido y no reencoda nada - y se comprueba que de verdad
 * es una imagen leyendo solo sus dimensiones (`inJustDecodeBounds`), que no
 * reserva el mapa de bits.
 */
class AndroidImageFetcher : ImageFetcher() {

    /**
     * Cuando se acaba el corte de Scryfall, segun lo que vimos NOSOTROS.
     *
     * `ScryfallRateLimiter` sabe **si** hay corte pero guarda la fecha en un
     * campo privado; lo unico que ofrece es `awaitCooldownCleared`, que
     * **bloquea el hilo**, y eso para pintar un aviso en la mesa es justo lo
     * que no se puede hacer.  Asi que se apunta la fecha en el mismo sitio
     * donde se lee el `Retry-After`, que es el unico momento en que el numero
     * se conoce.  Es la misma cuenta, hecha a la vez y con el mismo numero.
     */
    @Volatile
    private var nuestroCorteHasta: Date? = null

    fun isCoolingDown(): Boolean = ScryfallRateLimiter.isCoolingDown()

    /** Segundos que quedan de corte, o 0 si no se sabe (lo provoco otro). */
    fun coolingDownSecondsLeft(): Long {
        if (!ScryfallRateLimiter.isCoolingDown()) return 0
        val hasta = nuestroCorteHasta ?: return 0
        val ms = hasta.time - System.currentTimeMillis()
        return if (ms <= 0) 0 else (ms + 999) / 1000
    }

    /**
     * Lo que fallo una vez y se puede volver a pedir (decision 801, informe 12
     * de GitHub).  `FetchRetry` es del jar, el mismo que usa el escritorio.
     */
    private val reintento = forge.neo.card.FetchRetry()

    /**
     * El de Forge, salvo si esa imagen ya fallo en esta sesion: Forge la da por
     * "bajandose" para siempre y se volveria sin hacer nada.  Entonces se
     * repite la descarga que no salio.
     */
    override fun fetchImage(imageKey: String?, callback: Callback?) {
        val enLinea = runCatching {
            forge.model.FModel.getPreferences().getPrefBoolean(
                forge.localinstance.properties.ForgePreferences.FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER
            )
        }.getOrDefault(false)
        if (enLinea) {
            val otraVez = reintento.again(imageKey) { u, d, n -> getDownloadTask(u, d, n) }
            if (otraVez != null) {
                forge.util.ThreadUtil.getServicePool().submit(otraVez)
                return
            }
        }
        reintento.asking(imageKey)
        try {
            super.fetchImage(imageKey, callback)
        } finally {
            reintento.asked()
        }
    }

    override fun getDownloadTask(
        toArray: Array<out String>?,
        destPath: String?,
        notifyObservers: Runnable?,
    ): Runnable {
        val clave = reintento.current()
        return Runnable { intentar(clave, toArray, destPath, notifyObservers) }
    }

    private fun intentar(
        clave: String?,
        toArray: Array<out String>?,
        destPath: String?,
        notifyObservers: Runnable?,
    ) {
        reintento.start()
        // Las fichas que Forge pide con un numero que Scryfall no tiene (el
        // Anillo de LTR, decision 224): la misma correccion que el escritorio.
        val urls = toArray.orEmpty().map { forge.neo.card.TokenImageFixes.fix(it) }
        val destino = destPath ?: return
        // El pool del motor se traga las excepciones: si no se capturan aqui,
        // un fallo de red se pierde en silencio y la carta se queda en blanco
        // sin que nadie sepa por que.
        try {
            for (url in urls) {
                try {
                    if (bajar(url, destino, notifyObservers)) return
                } catch (e: IOException) {
                    Log.d(TAG, "fallo bajando " + destino + " desde " + url + ": " + e)
                    if (!url.startsWith(ForgeConstants.URL_CARDFORGE)) reintento.transientFailure()
                }
            }
            reintento.exhausted(clave, toArray, destino, notifyObservers)
            Log.d(TAG, "agotadas las " + urls.size + " url(s) sin exito para " + destino)
        } catch (t: Throwable) {
            Log.e(TAG, "error inesperado con " + destino, t)
            // Tambien esto se puede volver a pedir (decision 852): sin apuntarlo,
            // Forge la da por "bajandose" hasta cerrar el juego.
            reintento.transientFailure()
            reintento.exhausted(clave, toArray, destino, notifyObservers)
        }
    }

    /**
     * EL RECORTE DE ARTE DE SCRYFALL, que es el unico que acierta con todos los
     * marcos.
     *
     * <b>Por que hace falta.</b>  La mesa recorta el arte del escaneo entero
     * con una ventana medida del marco moderno, y con eso basta para la
     * inmensa mayoria de las cartas.  Pero una carta de <b>arte completo</b> -
     * un Secret Lair, una basica de BFZ, el Sephiroth de FIN - no tiene
     * "recuadro del dibujo" que recortar: es dibujo entera, asi que de ella
     * sale una franja en vez del encuadre bueno.  Scryfall publica el recorte
     * <b>calculado carta a carta</b>, y ese acierta siempre.
     *
     * ⚠️ <b>Y no se puede pedir por el camino del motor.</b>  `fetchImage`
     * elige entre carta entera y recorte mirando `UI_CARD_ART_FORMAT`, que es
     * una preferencia GLOBAL: encenderla dejaria tambien la mano y la
     * ampliacion sin texto.  Por eso se arma la URL aqui - con el mismo
     * `ImageUtil` del motor, que ya admite el parametro - y se baja por
     * `bajar`, que es el que respeta el ritmo de Scryfall.
     *
     * ⚠️ <b>Esto NO es `NeoImageFetcher`.</b>  Su hermano del escritorio hace
     * algo parecido para el idioma, pero usa `javax.imageio`, que en Android no
     * existe.  Aqui hay que escribirlo aparte aunque se parezca.
     *
     * @return true si la imagen ha quedado en [destino]
     */
    fun bajarRecorteDeArte(imageKey: String, destino: File): Boolean {
        val carta = runCatching { ImageUtil.getPaperCardFromImageKey(imageKey) }.getOrNull()
            ?: return false
        if (carta.rules == null || carta.rules.isCustom) return false
        val edicion = runCatching {
            StaticData.instance().editions.get(carta.edition)
        }.getOrNull() ?: return false

        val cara = if (imageKey.endsWith(ImageKeys.BACKFACE_POSTFIX)) "back" else ""
        val url = runCatching {
            ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD + ImageUtil.getScryfallDownloadUrl(
                carta, cara, edicion.scryfallCode, "", true,
            )
        }.getOrNull().orEmpty()
        if (url.isBlank()) return false

        return try {
            bajar(url, destino.path, null)
        } catch (e: IOException) {
            Log.d(TAG, "fallo bajando el recorte de " + imageKey + ": " + e)
            false
        }
    }

    /**
     * Baja [url] (la CDN de Scryfall) ENCIMA de [fichero], por el `.tmp` de
     * [bajar]: si no llega entera, el fichero no se toca.  Lo usa la busqueda
     * de imagenes HD ([ImagenesHd], decision 177).
     */
    /**
     * Baja [url] a [destino] tal cual (decision 352: el arte de las mascotas de
     * la Quest, cuya direccion da `PetArt`).  Por el `.tmp` de [bajar].
     */
    fun bajarDirecto(url: String, destino: File): Boolean = try {
        bajar(url, destino.path, null)
    } catch (e: IOException) {
        Log.d(TAG, "fallo bajando " + url + ": " + e)
        false
    }

    fun reemplazar(url: String, fichero: File): Boolean = try {
        bajar(url, fichero.path, null)
    } catch (e: IOException) {
        Log.d(TAG, "fallo cambiando " + fichero + ": " + e)
        false
    }

    /** Todas pasan por aqui, y aqui se apunta por que no llego la que no llega (decision 852). */
    private fun bajar(url: String, destPath: String, notifyObservers: Runnable?): Boolean = try {
        bajar(url, destPath, notifyObservers, false).also { if (it) RegistroDeImagenes.llego(destPath) }
    } catch (t: Throwable) {
        RegistroDeImagenes.fallo(destPath, url, RegistroDeImagenes.motivoDe(t))
        throw t
    }

    /**
     * Con los nombres de Scryfall de despues del 1-1-2027 (decision 810):
     * `art_crop` y `large` solo quedan en WebP (`art`, `display`) y la carta
     * entera pasa a llamarse `jpeg`.  Android lee WebP de fabrica y se guarda
     * tal cual.  Con [antiguo], los nombres de antes: solo tras un 404 con los
     * nuevos (hasta el dia 1 puede haber cartas sin su WebP hecho).  Como
     * `NeoImageFetcher.doFetch` en el escritorio; la traduccion la hace
     * `forge.neo.card.ScryfallVersions`, del jar.
     */
    private fun bajar(pedida: String, destPath: String, notifyObservers: Runnable?, antiguo: Boolean): Boolean {
        val moderna = forge.neo.card.ScryfallVersions.modern(pedida)
        val url = if (antiguo) forge.neo.card.ScryfallVersions.legacy(moderna) else moderna
        if (disableHostedDownload && url.startsWith(ForgeConstants.URL_CARDFORGE)) return false
        if (ScryfallRateLimiter.shouldSkip(url)) {
            RegistroDeImagenes.fallo(destPath, url, "not asked: Scryfall pause")
            reintento.transientFailure()
            return false
        }

        // Scryfall sirve la carta con BORDE COMPLETO, y Forge nombra ese
        // fichero .fullborder.jpg en vez de .full.jpg.  Sin este renombrado la
        // imagen se guarda con un nombre que luego nadie busca: queda en disco
        // y la carta sigue sin arte, que es de los fallos mas desesperantes
        // porque el registro dice que la descarga fue bien.
        val destino = if (
            url.contains(".fullborder.jpg") || url.startsWith(ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD)
        ) {
            TextUtil.fastReplace(destPath, ".full.jpg", ".fullborder.jpg")
        } else {
            destPath
        }

        ScryfallRateLimiter.acquire(url)

        val con = URL(url).openConnection() as HttpURLConnection
        con.setRequestProperty("Accept", "*/*")
        con.setRequestProperty("User-Agent", forge.neo.platform.NeoUserAgent.get())
        con.connectTimeout = 10_000
        con.readTimeout = 20_000

        try {
            val codigo = con.responseCode
            if (codigo != HttpURLConnection.HTTP_OK) {
                if (codigo == 429 || codigo >= 500) reintento.transientFailure()
                if (codigo == 429 && ScryfallRateLimiter.isApiUrl(url)) {
                    val segundos = ScryfallRateLimiter.parseRetryAfterSeconds(
                        con.getHeaderField("Retry-After")
                    )
                    // El respaldo de 30 s es el DEFAULT_COOLDOWN_SECONDS del
                    // motor, que es privado.  Si algun dia lo cambian, lo unico
                    // que se desajusta es la cuenta atras que se ensenya - el
                    // corte de verdad sigue siendo el suyo.
                    nuestroCorteHasta = Date(
                        System.currentTimeMillis() + (if (segundos > 0) segundos else 30) * 1000L
                    )
                    Log.w(TAG, "Scryfall nos ha cortado. Pausando descargas.")
                    ScryfallRateLimiter.noteIfRateLimited(codigo, url, con.getHeaderField("Retry-After"))
                }
                // UN 404 CON EL IDIOMA VACIO, SE PRUEBA UNA VEZ SIN LA BARRA
                // (decision 698; 18-11-2026, Muad'Dib, Prophet Foretold del
                // Secret Lair de Dune, ensenyada ese dia).  Forge pide
                // ".../cards/sld/2918/?format=image": la barra es el hueco del
                // idioma, vacio, y con las cartas recien anunciadas Scryfall da
                // 404 por ahi y la imagen sin la barra.  Una peticion mas, solo
                // tras un 404, y la segunda ya no lleva "/?": no se repite.
                // Como NeoImageFetcher.doFetch en el escritorio.
                if (codigo == HttpURLConnection.HTTP_NOT_FOUND &&
                    url.startsWith(ForgeConstants.URL_PIC_SCRYFALL_DOWNLOAD) && url.contains("/?")
                ) {
                    con.disconnect()
                    // Esa ya prueba, si falla, el nombre de antes.
                    return bajar(pedida.replaceFirst("/?", "?"), destPath, notifyObservers, antiguo)
                }
                // Con el nombre de antes del 1-1-2027 (decision 810), una vez.
                if (codigo == HttpURLConnection.HTTP_NOT_FOUND && !antiguo &&
                    moderna != forge.neo.card.ScryfallVersions.legacy(moderna)
                ) {
                    con.disconnect()
                    return bajar(pedida, destPath, notifyObservers, true)
                }
                RegistroDeImagenes.fallo(destPath, url, "HTTP $codigo")
                // Un 403 no es "no la tengo" (eso es el 404): es algo por medio
                // que no deja pasar, y puede dejar de estar (decision 852).
                if (codigo == HttpURLConnection.HTTP_FORBIDDEN) reintento.transientFailure()
                return false
            }

            // A un .tmp primero: nadie puede leer una descarga a medias, que es
            // como se acaba con un JPEG truncado cacheado para siempre.
            val tmp = File(destino + ".tmp")
            tmp.parentFile?.mkdirs()
            con.inputStream.use { entrada ->
                tmp.outputStream().use { salida -> entrada.copyTo(salida, 32 * 1024) }
            }

            // Que de verdad sea una imagen.  Solo las dimensiones: no reserva
            // el mapa de bits, o sea que comprobar cuesta casi nada.
            val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.path, opciones)
            if (opciones.outWidth <= 0 || opciones.outHeight <= 0) {
                RegistroDeImagenes.fallo(
                    destPath, url, "not an image: " + (con.contentType ?: "?") + ", " + tmp.length() + " bytes",
                )
                tmp.delete()
                // La pagina de entrada de una wifi, o cortada a medias (decision 852).
                reintento.transientFailure()
                return false
            }

            val dest = File(destino)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                RegistroDeImagenes.fallo(destPath, url, "could not save the file")
                tmp.delete()
                reintento.transientFailure()
                return false
            }

            // notifyObservers hace assertExecutedByEdt(true) por dentro: desde
            // este hilo lanzaria IllegalStateException y el aviso no llegaria
            // nunca - la imagen quedaria en disco y nadie se enteraria.
            notifyObservers?.let { GuiBase.getInterface().invokeInEdtLater(it) }
            return true
        } finally {
            con.disconnect()
        }
    }

    companion object {
        private const val TAG = "NeoImg"
    }
}
