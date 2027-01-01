package forge.neo.android.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import forge.ImageKeys
import forge.gui.GuiBase
import forge.item.IPaperCard
import forge.localinstance.properties.ForgeConstants
import forge.neo.card.OfflineArt
import forge.util.ImageUtil
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * EL ARTE DE LAS CARTAS: buscarlo, bajarlo y tenerlo listo para pintar.
 *
 * Es el paso 5 del plan y **es una mejora, no un requisito**: la carta ya se
 * dibuja entera sin bajar un byte (decision 11), asi que si aqui no llega nada
 * - sin internet, en modo avion, con Scryfall caido - el juego funciona igual.
 * Lo que hace esta clase es poner la foto ENCIMA cuando se puede.
 *
 * El camino de una clave de imagen:
 *
 * ```
 *   1. en memoria?          -> se devuelve
 *   2. en disco?            -> se decodifica en segundo plano
 *   3. ni una cosa ni otra  -> se le pide al motor que la baje de Scryfall
 * ```
 *
 * Mientras tanto se devuelve null y quien pinta usa el dibujo de respaldo.
 *
 * ---------------------------------------------------------------------------
 * LAS TRES REGLAS DE RENDIMIENTO, que el escritorio aprendio por las malas
 * ---------------------------------------------------------------------------
 *
 * 1. **Los hilos de carga van contados (cuatro).**  Un hilo por imagen parece
 *    mas rapido y no lo es: `ImageKeys.getImageFile` prueba una docena de
 *    variantes de nombre y puede encolar una busqueda por edicion **en el mismo
 *    pool que hace las descargas**, o sea que buscar acaba compitiendo con
 *    descargar.  Y no se pierde nada: Scryfall sirve **una peticion cada 100
 *    ms** pase lo que pase, asi que mas hilos no traen ni una imagen antes.
 *
 * 2. **Un aviso de repintado por TANDA, no por imagen.**  Ver [generacion].
 *
 * 3. **Se decodifica UNA vez por clave.**  Decodificar un JPEG cuesta
 *    milisegundos; hacerlo por fotograma hunde los fps.
 *
 * ---------------------------------------------------------------------------
 * Y LA TRAMPA QUE DEJA LA PANTALLA EN BLANCO SIN UN SOLO ERROR
 * ---------------------------------------------------------------------------
 *
 * `ImageFetcher.fetchImage` **se vuelve por donde ha venido sin llamar al
 * callback** en varios casos (Scryfall cortando, carta sin numero de
 * coleccionista, destino ya en cola).  Sin un vigilante, esa clave se queda en
 * [pendientes] para siempre y la carta sale sin arte **el resto de la sesion**.
 * Ver [vigilar].
 */
object CardImages {

    private const val TAG = "NeoImg"

    // ------------------------------------------------------------------
    // Lo que Compose lee
    // ------------------------------------------------------------------

    /**
     * EL AVISO DE "HAN LLEGADO IMAGENES", agrupado.
     *
     * No lleva la clave a proposito.  Quien pinta no sabe que carta mira cada
     * baldosa, asi que una notificacion por imagen es un repintado por imagen:
     * abriendo la rejilla de 173 comandantes serian 173 barridos de pantalla
     * mientras estan llegando, que es justo cuando peor sienta.
     *
     * Con esto, N imagenes que lleguen en la misma ventana de
     * [MS_ENTRE_AVISOS] cuestan **un** repintado.  120 ms esta por debajo de
     * los 150 ms que la seccion 7.1 considera "en el acto", asi que agrupar no
     * se nota.
     */
    var generacion by mutableStateOf(0)
        private set

    private const val MS_ENTRE_AVISOS: Long = 120

    /** La imagen si ya esta lista, o null.  **No** dispara nada: ver [pedir]. */
    fun enCache(clave: String): ImageBitmap? = cache.get(clave)

    // ------------------------------------------------------------------
    // EL RECORTE DE ARTE DE SCRYFALL
    // ------------------------------------------------------------------

    /**
     * Lo que convierte la clave de una carta en la clave de SU RECORTE DE ARTE.
     *
     * **Es una clave derivada y no una segunda cache a proposito.**  Con esto,
     * el recorte pasa por exactamente la misma maquinaria que la carta entera -
     * la cache con techo, el disco, la cache negativa, el reintento con
     * ventana, el vigilante - y no hay una copia de todo eso que mantener al
     * lado.  Lo unico que hay que saber tratar aparte son tres cosas: de que
     * fichero sale, quien lo baja y cuando se puede pedir.
     *
     * La almohadilla vale porque una clave del motor
     * (`c:Cabal Coffers|MB2|1`) no la lleva nunca.
     */
    private const val SUFIJO_RECORTE = "#crop"

    private fun esRecorte(clave: String) = clave.endsWith(SUFIJO_RECORTE)

    private fun claveBase(clave: String) = clave.removeSuffix(SUFIJO_RECORTE)

    /** La clave del recorte de arte de esa carta. */
    fun claveDeRecorte(clave: String): String = clave + SUFIJO_RECORTE

    /**
     * Pide el recorte de arte, **pero solo si ya tenemos la carta entera**.
     *
     * ⚠️ Esa condicion es la que hace que esto salga gratis, y no es un detalle.
     * Scryfall nos corta si le pedimos demasiado - hay una pastilla en la mesa
     * con la cuenta atras, asi que no es teorico -, y el recorte es una SEGUNDA
     * descarga por carta.  Pidiendolo solo cuando la carta entera ya esta en
     * disco, nunca se compite con la imagen que de verdad hace falta para la
     * mano y la ampliacion: el recorte usa lo que sobra.
     *
     * Y por eso tampoco bloquea nada: mientras no llega, la baldosa ensenya el
     * recorte que calculamos nosotros del escaneo (ver `soloElArte`).  Es la
     * misma forma de la decision 11 - lo dibujado es el caso normal y la foto
     * es la mejora que va encima -, un piso mas arriba.
     */
    fun pedirRecorte(clave: String?) {
        if (clave.isNullOrBlank() || forge.neo.horde.HordeFace.isKey(clave)) return
        if (forge.neo.custom.CustomCards.byImageKey(clave) != null) return
        if (enDisco(clave) == null) return
        // Con una imagen PROPIA no hay recorte que pedir (decision 528, Discord
        // 27-10-2026: "custom artwork works in the builder but it goes back to
        // the normal art when in game").  El recorte es el de la impresion de
        // Scryfall (o del paquete de arte sin internet): la baldosa de la mesa
        // volvia al arte original aunque la carta entera fuera la tuya.  Sin
        // recorte, la baldosa corta el arte de tu imagen (`soloElArte`).
        if (runCatching { forge.neo.card.OwnImage.isOwn(clave) }.getOrDefault(false)) return
        pedir(claveDeRecorte(clave))
    }

    /**
     * "Quiero el arte de esta carta."  Vuelve enseguida; el trabajo va detras.
     *
     * Es idempotente y barato de llamar muchas veces: quien pinta la llama en
     * cada refresco, y eso es lo que hace que una carta que fallo se recupere
     * sola cuando pasa su ventana de reintento.
     */
    fun pedir(clave: String?) {
        if (clave.isNullOrBlank()) return
        // Las cartas de reglas de la Horda se dibujan (decision 823): no hay imagen que buscar.
        if (forge.neo.horde.HordeFace.isKey(clave)) return
        val mia = forge.neo.custom.CustomCards.byImageKey(claveBase(clave))
        if (mia != null) {
            pedirMia(claveBase(clave), mia)
            return
        }
        // Un INTERINO esta en la cache y aun asi hay que seguir pidiendo: es
        // el arte por nombre mientras llega el de esta impresion.  Ver [buscar].
        if (cache.get(clave) != null && !respaldadas.contains(clave)) return
        // EL INTERINO QUE SE FUE DE LA CACHE (decision 765).  Sin red, su
        // descarga no acaba (pendiente para siempre) o acaba mal (90 s sin
        // volver a pedir), y cuando la cache con techo lo soltaba la carta se
        // quedaba dibujada: en el avion, "a veces si y a veces no".  Lo que
        // esta en el disco se vuelve a leer siempre.
        if (cache.get(clave) == null && respaldadas.contains(clave)) {
            recargarDelDisco(clave)
            return
        }
        if (sinImagen.contains(clave)) return

        val cuandoMeRendi = fallidas[clave]
        if (cuandoMeRendi != null) {
            if (System.currentTimeMillis() - cuandoMeRendi < esperaDe(clave)) return
            // Otra oportunidad, y con el contador a cero: lo que fallo casi
            // nunca era la carta, era la cola.
            fallidas.remove(clave)
            intentos.remove(clave)
        }

        if (!pendientes.add(clave)) return
        vigilar(clave)
        cargadores.execute { buscar(clave) }
    }

    /**
     * UNA CARTA CREADA POR EL JUGADOR (decision 917): no hay nada que bajar.  Se
     * dibuja (`CardFace`), y su foto, si la puso, hace de recorte de arte; o de carta
     * entera si dijo que ya lo es.
     */
    private fun pedirMia(clave: String, mia: forge.neo.custom.CustomCards.Entry) {
        val fichero = forge.neo.custom.CustomCards.pictureFile(mia)
        // Con otro marco se dibuja entera, y es lo que se ve en todos lados (decision 948).
        if (mia.card.frame.isNotEmpty() && cache.get(clave) != null) return
        if (mia.card.frame.isNotEmpty() && !fallidas.containsKey(clave)) {
            val marco = forge.neo.custom.CustomCards.frameFile(mia)
            if (PintorDeMarco.lleva(mia.card, fichero.isFile, marco.isFile)) {
                if (pendientes.add(clave)) cargadores.execute { pintarMia(clave, mia, fichero, marco) }
                return
            }
        }
        val buena = if (mia.card.wholePicture) clave else claveDeRecorte(clave)
        if (cache.get(buena) != null || fallidas.containsKey(buena) || !fichero.isFile) return
        if (!pendientes.add(buena)) return
        // La que ya es la carta entera se recorta aqui; la del dibujo, al pintarla: cada hueco tiene su forma.
        cargadores.execute { decodificar(buena, fichero, if (mia.card.wholePicture) ({ recortarFoto(mia.card, it) }) else null) }
    }

    private fun pintarMia(clave: String, mia: forge.neo.custom.CustomCards.Entry, foto: File, marco: File) {
        try {
            cache.put(clave, PintorDeMarco.pintar(mia.card,
                if (foto.isFile) BitmapFactory.decodeFile(foto.path) else null,
                if (marco.isFile) BitmapFactory.decodeFile(marco.path) else null, Bitmap.Config.RGB_565).asImageBitmap())
            rendiciones.remove(clave)
            avisar()
        } catch (t: Throwable) {
            Log.w(TAG, "marco de " + mia.name() + ": " + t)
            rendirsePorAhora(clave)
        } finally {
            pendientes.remove(clave)
        }
    }

    /** El trozo de la foto que se ve en una carta creada (decision 928), como mapa de bits aparte. */
    fun recortarFoto(carta: forge.neo.custom.CustomCard, foto: Bitmap): Bitmap {
        val r = forge.neo.custom.CardPicture.region(carta, foto.width.toDouble(), foto.height.toDouble())
        val x = r[0].toInt().coerceIn(0, foto.width - 1)
        val y = r[1].toInt().coerceIn(0, foto.height - 1)
        val ancho = Math.round(r[2]).toInt().coerceIn(1, foto.width - x)
        val alto = Math.round(r[3]).toInt().coerceIn(1, foto.height - y)
        return Bitmap.createBitmap(foto, x, y, ancho, alto)
    }

    /** La has guardado con otra foto, o sin ella: lo que hubiera en memoria no vale. */
    fun cartaCambiada(mia: forge.neo.custom.CustomCards.Entry) {
        val clave = runCatching { mia.paper()?.getImageKey(false) }.getOrNull() ?: return
        olvidar(clave)
        avisar()
    }

    // ------------------------------------------------------------------
    // La cache, con techo
    // ------------------------------------------------------------------

    /**
     * Cuanta memoria se le deja a las imagenes, en KB.
     *
     * **Por que hay techo, y por que es pequenyo.**  Una carta de Scryfall son
     * 488x680; en disco ocupa unos 75 KB pero **decodificada son 650 KB** aun
     * en RGB_565 - lo que ocupa es el mapa de bits, no el fichero.  Los 173
     * comandantes de la rejilla serian 110 MB de golpe, y el motor ya tiene
     * dentro 33.239 cartas.
     *
     * Se calcula sobre la memoria de verdad del dispositivo y no con un numero
     * fijo: el mismo APK corre en la tablet de casa y en un emulador.
     */
    private fun presupuestoKb(): Int {
        val maxKb = (Runtime.getRuntime().maxMemory() / 1024).toInt()
        val kb = (maxKb / 6).coerceIn(16 * 1024, 96 * 1024)
        // Se deja escrito una vez: el dia que alguien diga "las cartas se
        // quedan en blanco", el primer numero que hay que mirar es este.
        Log.i(TAG, "cache de imagenes: " + (kb / 1024) + " MB de " + (maxKb / 1024) + " MB")
        return kb
    }

    /**
     * `LruCache` y no un mapa: cuando toca soltar, se suelta **la que hace mas
     * que no se mira**.  Con una cola de insercion se soltarian las primeras,
     * que en una partida son justamente las que llevan toda la partida en la
     * mesa.
     *
     * Expulsar una imagen no deja la carta en blanco: se vuelve a pedir sola y
     * [buscar] mira el disco antes que la red, o sea que se relee el fichero -
     * no se vuelve a descargar - y por eso esto no puede provocar ni parpadeos
     * ni cortes de Scryfall.
     */
    private val cache = object : LruCache<String, ImageBitmap>(presupuestoKb()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            (value.width.toLong() * value.height.toLong() * 2L / 1024L).toInt().coerceAtLeast(1)
    }

    /** Cuantas imagenes hay ahora mismo en memoria.  Para el registro. */
    fun cuantasEnMemoria(): Int = cache.snapshot().size

    // ------------------------------------------------------------------
    // El estado de cada peticion
    // ------------------------------------------------------------------

    private val pendientes: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Las que no llegaron, **con la hora a la que se dejo de intentar**.
     *
     * Un conjunto a secas seria un billete sin vuelta: una carta que cayera
     * aqui se quedaria sin arte el resto de la sesion aunque el motivo fuera
     * pasajero - y casi siempre lo es, porque con cincuenta imagenes en cola
     * muchas ni se llegan a pedir.  Aqui se abandona **por ahora**.
     */
    private val fallidas = ConcurrentHashMap<String, Long>()

    /** Las que de verdad no tienen imagen que pedir.  Estas si son para siempre. */
    private val sinImagen: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val intentos = ConcurrentHashMap<String, Int>()

    private const val MS_ANTES_DE_REINTENTAR = 90_000L

    /** Lo mas que se espera entre un intento y otro.  Ver [esperaDe]. */
    private const val MS_ESPERA_MAXIMA = 30 * 60_000L

    /**
     * Cuantas veces seguidas se ha abandonado cada una (decision 852).  A cero
     * cuando llega y cuando vuelve la red.
     */
    private val rendiciones = ConcurrentHashMap<String, Int>()

    /**
     * Cuanto se espera antes de volver a pedir una que no llego: 90 s, y **el
     * doble cada vez** hasta media hora.  Una carta que no va a llegar (la
     * bloquea la red del movil, Scryfall no la tiene) se pide cada vez menos en
     * vez de cada minuto y medio toda la partida.
     */
    private fun esperaDe(clave: String): Long {
        val n = (rendiciones[clave] ?: 1).coerceIn(1, 10)
        return (MS_ANTES_DE_REINTENTAR shl (n - 1)).coerceAtMost(MS_ESPERA_MAXIMA)
    }
    private const val MAX_INTENTOS = 3

    private val cargadores = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "neo-img-load").apply { isDaemon = true }
    }

    private val reloj = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "neo-img-reloj").apply { isDaemon = true }
    }

    // ------------------------------------------------------------------
    // De clave de imagen a fichero
    // ------------------------------------------------------------------

    /**
     * TRADUCE LA CLAVE, y sin esto no se ve ni una imagen.
     *
     * `CardStateView.getImageKey()` devuelve una clave de BUSQUEDA del tipo
     * `c:Cabal Coffers|MB2|1`, pero `ImageKeys.getImageFile` espera una ruta
     * relativa del tipo `MB2/Cabal Coffers.full.jpg`.  Pasarle la clave sin
     * traducir no encuentra nada y, peor, la apunta en su cache negativa.
     */
    private fun aNombreDeFichero(clave: String): String {
        val base = claveBase(clave)
        // Una ficha sin expansion se busca con la suya (decision 467, TokenKeys del jar).
        if (!base.startsWith(ImageKeys.CARD_PREFIX)) return forge.neo.card.TokenKeys.fileKey(base)
        return try {
            val pc = ImageUtil.getPaperCardFromImageKey(base) ?: return base
            if (base.endsWith(ImageKeys.BACKFACE_POSTFIX)) pc.cardAltImageKey else pc.cardImageKey
        } catch (e: RuntimeException) {
            base
        }
    }

    /** Donde vive el recorte de arte de esa carta, lo haya o no. */
    private fun ficheroDeRecorte(clave: String): File? {
        val nombre = aNombreDeFichero(clave)
        if (nombre.isBlank()) return null
        return File(ForgeConstants.CACHE_CARD_PICS_DIR, nombre.replace(".full", ".artcrop") + ".jpg")
    }

    /**
     * LA IMPRESION EXACTA, y solo ella.
     *
     * ⚠️ Se separo del respaldo por nombre el 21-09-2026, y ese era el fallo:
     * ver [buscar].
     */
    private fun enDisco(clave: String): File? {
        // El recorte se busca a mano y no por `ImageKeys.getImageFile`: esa
        // resuelve la carta ENTERA con sus variantes de nombre, y con un
        // `.artcrop` devolveria la carta entera - o sea que la baldosa se
        // quedaria con el recorte "oficial" siendo en realidad el cromo.
        if (esRecorte(clave)) {
            return ficheroDeRecorte(clave)?.takeIf { it.exists() }
        }
        // Una ficha ELEGIDA (decision 854): su impresion y solo ella.  El motor
        // da la generica (tokens/<nombre>.jpg) para cualquiera.
        if (forge.neo.card.TokenArt.wantsExact(clave)) return forge.neo.card.TokenArt.exactFile(clave)
        return runCatching { ImageKeys.getImageFile(aNombreDeFichero(clave)) }.getOrNull()
    }

    /**
     * De esta ficha se quiere SU impresion y no la generica: la que has elegido
     * para el mazo, o la que estas mirando para elegir (decision 854).  La
     * primera vez se olvida lo que hubiera en memoria, que podia ser la generica.
     *
     * **No la pide**: el selector marca las 89 del Tesoro de una vez, y pedirlas
     * todas nos cortaria en Scryfall.  La pide quien la pinta, segun se ve.
     */
    fun quererFichaExacta(clave: String) {
        if (forge.neo.card.TokenArt.wantExact(clave)) olvidar(clave)
    }

    /**
     * EL ARTE SIN CONEXION (decision 93): una imagen por NOMBRE de carta, bajada
     * con `tools/bajar-arte.py` y subida con `arte.cmd`.  Va detras de la cache
     * normal: la impresion exacta, si esta, gana.
     *
     * La busqueda vive en el escritorio (`forge.neo.card.OfflineArt`) porque la
     * portable del PC la usa igual: una sola copia de como se llama cada
     * fichero, regla 2.2.
     */
    private fun sinConexion(clave: String): File? =
        OfflineArt.find(claveBase(clave), esRecorte(clave))
            // De una ficha elegida, la generica mientras llega la suya.
            ?: if (!esRecorte(clave) && forge.neo.card.TokenArt.wantsExact(clave)) {
                runCatching { ImageKeys.getImageFile(aNombreDeFichero(clave)) }.getOrNull()
            } else null

    /**
     * Cartas para las que **no hay imagen que pedir**, y se sabe de antemano.
     *
     * Las de Alchemy (`A-...`) y las personalizadas no existen impresas: no
     * tienen numero de coleccionista.  `ImageFetcher` lo comprueba, escribe una
     * linea en la salida estandar y **se vuelve sin avisar a nadie** - o sea
     * que sin preguntarlo aqui, el vigilante se pasaria un minuto largo
     * reintentando algo que no existe.
     */
    private fun noSePuedeBajar(clave: String): Boolean {
        if (!clave.startsWith(ImageKeys.CARD_PREFIX)) return false
        return try {
            val pc = ImageUtil.getPaperCardFromImageKey(clave)
            pc != null && (pc.rules.isCustom ||
                IPaperCard.NO_COLLECTOR_NUMBER == pc.collectorNumber)
        } catch (e: RuntimeException) {
            false
        }
    }

    // ------------------------------------------------------------------
    // Buscar, pedir y decodificar
    // ------------------------------------------------------------------

    /** Corre en un hilo de carga: mirar el disco es E/S y no va en el de interfaz. */
    private fun buscar(clave: String) {
        try {
            // 0. LAS TUYAS (pics/own, mismos nombres que pics/arte): ganan a
            // todo, tambien a la impresion bajada.  Decision 626.
            val propia = OfflineArt.own(claveBase(clave), esRecorte(clave))
            if (propia != null && propia.exists()) {
                respaldadas.remove(clave)
                decodificar(clave, propia)
                return
            }

            // 1. LA IMPRESION EXACTA.  Si esta, se acabo.
            //
            // Un fichero VACIO no cuenta (decision 801): es una descarga que se
            // corto, y como existia nadie la volvia a pedir - sin arte para
            // siempre, ni reiniciando.  Se borra y se sigue como si no estuviera.
            val exacta = enDisco(clave)
            if (exacta != null && exacta.exists() && !forge.neo.card.BrokenImage.discard(exacta)) {
                respaldadas.remove(clave)
                decodificar(clave, exacta)
                return
            }

            // 2. EL RESPALDO POR NOMBRE, QUE ES UN INTERINO Y NO UN FINAL.
            //
            // ⚠️ AQUI ESTABA EL FALLO, y no daba ningun error (21-09-2026).
            // El arte sin conexion de la decision 93 es **una imagen por NOMBRE
            // de carta**, y se consultaba dentro de `enDisco`: en cuanto la
            // encontraba, `buscar` decodificaba y **se volvia sin pedir nunca
            // la impresion exacta**.  O sea que a quien tuviera el paquete de
            // arte instalado, las cinco impresiones distintas de Sephiroth le
            // salian con **el mismo dibujo, para siempre** - y lo mismo un Sol
            // Ring de Secret Lair o cualquier arte alternativo de toda su
            // coleccion.  Reportado eligiendo comandante para una run.
            //
            // Ahora se pinta ya - que es para lo que existe, y en modo avion
            // sigue siendo lo unico que hay - pero **la descarga sigue su
            // camino**, y cuando llega la exacta esta sustituye al interino.
            val respaldo = sinConexion(clave)
            if (respaldo != null && respaldo.exists() && !forge.neo.card.BrokenImage.discard(respaldo)) {
                respaldadas.add(clave)
                decodificar(clave, respaldo)
                // `decodificar` ha sacado la clave de [pendientes]; se vuelve a
                // meter porque la peticion de verdad no ha terminado.
                pendientes.add(clave)
            }

            if (noSePuedeBajar(clave)) {
                pendientes.remove(clave)
                // Con interino puesto no es "sin imagen": es "esta es la que
                // hay".  Marcarla aqui la dejaria fuera de futuros barridos, que
                // es justo lo que se quiere - no hay nada que bajar.
                sinImagen.add(clave)
                return
            }
            descargar(clave)
        } catch (t: Throwable) {
            Log.d(TAG, "fallo buscando " + clave + ": " + t)
            pendientes.remove(clave)
            rendirsePorAhora(clave)
        }
    }

    /**
     * Las que se estan viendo con el arte POR NOMBRE mientras llega la suya.
     *
     * Hace falta un conjunto aparte porque [pedir] se corta en seco cuando la
     * clave ya esta en la cache, y un interino **esta** en la cache: sin esto,
     * la impresion exacta no se volveria a pedir jamas.
     */
    private val respaldadas: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Las que se estan volviendo a leer del disco ([recargarDelDisco]). */
    private val recargando: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * Vuelve a leer del disco una carta que ya se vio, sin tocar su descarga
     * (que sigue en [pendientes] o en [fallidas] como estuviera).  Lo de
     * siempre: la tuya, la exacta si ha llegado, y si no el arte por nombre.
     */
    private fun recargarDelDisco(clave: String) {
        if (!recargando.add(clave)) return
        cargadores.execute {
            try {
                val propia = OfflineArt.own(claveBase(clave), esRecorte(clave))?.takeIf { it.exists() }
                val exacta = if (propia == null) enDisco(clave)?.takeIf { it.exists() } else null
                val f = propia ?: exacta ?: sinConexion(clave)?.takeIf { it.exists() }
                if (f == null) {
                    // Ya no esta en el disco: que siga el camino de siempre.
                    respaldadas.remove(clave)
                } else {
                    if (propia != null || exacta != null) {
                        // Ya no es interino: fuera tambien su descarga colgada,
                        // o al soltarla la cache se quedaria sin volver.
                        respaldadas.remove(clave)
                        pendientes.remove(clave)
                        fallidas.remove(clave)
                    }
                    leer(clave, f)
                }
            } catch (t: Throwable) {
                Log.d(TAG, "no se pudo volver a leer " + clave + ": " + t)
            } finally {
                recargando.remove(clave)
            }
        }
    }

    /**
     * Le pide la descarga al motor.
     *
     * ⚠️ `fetchImage` hace `FThreads.assertExecutedByEdt(true)`: **solo se
     * puede llamar desde el hilo de interfaz** o lanza `IllegalStateException`.
     * La descarga en si la hace el fetcher en su propio pool, asi que llamarlo
     * desde el hilo principal no bloquea nada.
     */
    private fun descargar(clave: String) {
        // LAS MASCOTAS DE LA QUEST (decision 352).  Forge tiene una carta por
        // mascota y nivel ("Wolf Pet - Level 2 of 4"), pero su `fetchImage`
        // busca los tokens en otra lista y da la clave por mal formada: nunca
        // llegaban.  `PetArt` (del jar, el mismo que el escritorio) sabe la
        // direccion; se baja directa a la carpeta de tokens de Forge y a partir
        // de ahi la encuentra el camino de siempre.
        val urlMascota = runCatching { forge.neo.card.PetArt.urlFor(claveBase(clave)) }.getOrNull()
        if (urlMascota != null && !esRecorte(clave)) {
            val fetcher = fetcher()
            val enLinea = runCatching {
                forge.model.FModel.getPreferences().getPrefBoolean(
                    forge.localinstance.properties.ForgePreferences.FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER
                )
            }.getOrDefault(false)
            val fichero = forge.neo.card.PetArt.fileFor(claveBase(clave))
            if (fetcher == null || !enLinea || fichero == null) {
                pendientes.remove(clave)
                rendirsePorAhora(clave)
                return
            }
            val destino = File(forge.neo.card.PetArt.folder(), fichero)
            cargadores.execute {
                runCatching { fetcher.bajarDirecto(urlMascota, destino) }
                trasLaDescarga(clave)
            }
            return
        }
        // El recorte de arte no lo sabe pedir el motor: su `fetchImage` decide
        // entre carta entera y recorte con una preferencia GLOBAL
        // (`UI_CARD_ART_FORMAT`), que encendida dejaria tambien la mano y la
        // ampliacion sin texto.  Asi que se pide por nuestro camino.
        if (esRecorte(clave)) {
            val destino = ficheroDeRecorte(clave)
            val fetcher = fetcher()
            if (destino == null || fetcher == null) {
                pendientes.remove(clave)
                sinImagen.add(clave)
                return
            }
            cargadores.execute {
                runCatching { fetcher.bajarRecorteDeArte(claveBase(clave), destino) }
                trasLaDescarga(clave)
            }
            return
        }
        NeoThreads.runLater {
            try {
                GuiBase.getInterface().imageFetcher.fetchImage(forge.neo.card.TokenKeys.complete(clave)) {
                    cargadores.execute { trasLaDescarga(clave) }
                }
            } catch (e: RuntimeException) {
                Log.d(TAG, "no se pudo pedir " + clave + ": " + e)
                pendientes.remove(clave)
                rendirsePorAhora(clave)
            }
        }
    }

    /**
     * Donde deja el fichero una descarga que acaba de terminar.
     *
     * Se mira el fichero DIRECTAMENTE y no es un atajo: el aviso solo llega
     * cuando la descarga fue bien, o sea que el fichero esta puesto - lo que
     * pasa es que `ImageKeys` no lo sabe, porque lleva dos caches negativas que
     * siguen diciendo "no esta".
     *
     * Las tres variantes son las tres formas en que puede acabar llamandose:
     * `.fullborder` es como Scryfall sirve la carta (con borde completo),
     * `.full` la de siempre y `.artcrop` la del recorte de arte, que es otra
     * preferencia del jugador.
     */
    private fun ficheroRecienBajado(clave: String): File? {
        if (esRecorte(clave)) return ficheroDeRecorte(clave)?.takeIf { it.exists() }
        val nombre = aNombreDeFichero(clave)
        if (nombre.isBlank()) return null
        val dir = File(ForgeConstants.CACHE_CARD_PICS_DIR)
        for (candidato in arrayOf(
            nombre.replace(".full", ".fullborder") + ".jpg",
            "$nombre.jpg",
            nombre.replace(".full", ".artcrop") + ".jpg",
        )) {
            val f = File(dir, candidato)
            if (f.exists()) return f
        }
        return null
    }

    /** El camino de siempre: vaciar la cache negativa y volver a preguntar. */
    private fun buscarOtraVezEnDisco(clave: String): Boolean {
        ImageKeys.clearMissingCards()
        val f = enDisco(clave)
        if (f != null && f.exists()) {
            respaldadas.remove(clave)
            decodificar(clave, f)
            return true
        }
        return false
    }

    private fun trasLaDescarga(clave: String) {
        val directo = ficheroRecienBajado(clave)
        if (directo != null) {
            respaldadas.remove(clave)
            decodificar(clave, directo)
            return
        }
        if (buscarOtraVezEnDisco(clave)) return
        // Un solo reintento, y esperando EN EL RELOJ y no en un hilo de carga:
        // dormir aqui ataria uno de los cuatro hilos que estan sacando las
        // demas imagenes.
        reloj.schedule({
            cargadores.execute {
                if (!buscarOtraVezEnDisco(clave)) {
                    pendientes.remove(clave)
                    rendirsePorAhora(clave)
                }
            }
        }, 300, TimeUnit.MILLISECONDS)
    }

    /**
     * Decodifica y guarda.  **RGB_565 a proposito**: una carta es una foto, no
     * tiene transparencia, y a 16 bits ocupa la mitad (650 KB en vez de 1,3 MB)
     * sin que se note en una baldosa de 90 dp.  Es la diferencia entre caber
     * 150 cartas en memoria o 75.
     */
    private fun decodificar(clave: String, fichero: File, recorte: ((Bitmap) -> Bitmap)? = null) {
        try {
            if (!leer(clave, fichero, recorte)) rendirsePorAhora(clave)
        } finally {
            pendientes.remove(clave)
        }
    }

    /** Decodifica y guarda en la cache; nada mas.  false si no se pudo. */
    private fun leer(clave: String, fichero: File, recorte: ((Bitmap) -> Bitmap)? = null): Boolean {
        return try {
            val opciones = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val bmp = BitmapFactory.decodeFile(fichero.path, opciones) ?: return false
            cache.put(clave, (recorte?.invoke(bmp) ?: bmp).asImageBitmap())
            rendiciones.remove(clave)
            RegistroDeImagenes.yaEsta(clave)
            avisar()
            true
        } catch (t: Throwable) {
            Log.d(TAG, "no se pudo decodificar " + fichero + ": " + t)
            false
        }
    }

    /** Si la carta o ficha tiene ya su imagen en el disco (decision 468). */
    fun hayImagenEnDisco(clave: String): Boolean =
        runCatching {
            enDisco(clave)?.let { it.exists() && !forge.neo.card.BrokenImage.isBroken(it) } == true
        }.getOrDefault(true)

    /**
     * UNA IMAGEN PROPIA (decision 468, Discord 23-10-2026): la deja donde la
     * buscaria el juego (`forge.neo.card.OwnImage`, del jar, lo mismo que el
     * escritorio) y la vuelve a pedir, que ahora la encuentra en el disco.
     * false si la clave no tiene sitio (no es carta ni ficha).
     */
    fun usarImagenPropia(clave: String, origen: java.io.InputStream, extension: String): Boolean {
        // Con forma y tamanyo de carta (decision 502): un fondo de pantalla no
        // se pinta aplastado ni ocupa en memoria lo que diez cartas.
        val carta = comoCarta(origen.readBytes(), extension) ?: return false
        // La que habia se APARTA, no se pisa (decision 502): para volver.
        forge.neo.card.OwnImage.install(clave, carta.inputStream(), extension) ?: return false
        borrarRecorte(clave)
        olvidarYPedir(clave)
        return true
    }

    /**
     * La imagen con forma de carta (recortada por el centro si no la tiene) y
     * como mucho 672x936, como una de Scryfall.  Las cuentas, del jar
     * (`OwnImage.cardCrop` / `fittedSize`), las mismas que el escritorio.  Se
     * decodifica ya reducida (`inSampleSize`): una foto de 8K entera no cabe
     * en la memoria de un movil.  null si no es una imagen.
     */
    private fun comoCarta(bytes: ByteArray, extension: String): ByteArray? {
        val medidas = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
        val ancho = medidas.outWidth
        val alto = medidas.outHeight
        if (ancho <= 0 || alto <= 0) return null
        val corte = forge.neo.card.OwnImage.cardCrop(ancho, alto)
        val tam = forge.neo.card.OwnImage.fittedSize(corte[2], corte[3])
        if (corte[2] == ancho && corte[3] == alto && tam[0] == ancho && tam[1] == alto) return bytes
        var muestra = 1
        while (corte[2] / (muestra * 2) >= tam[0] && corte[3] / (muestra * 2) >= tam[1]) muestra *= 2
        val leida = android.graphics.BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = muestra },
        ) ?: return null
        val escala = leida.width.toDouble() / ancho
        val x = (corte[0] * escala).toInt().coerceIn(0, leida.width - 1)
        val y = (corte[1] * escala).toInt().coerceIn(0, leida.height - 1)
        val w = (corte[2] * escala).toInt().coerceIn(1, leida.width - x)
        val h = (corte[3] * escala).toInt().coerceIn(1, leida.height - y)
        val recortada = android.graphics.Bitmap.createBitmap(leida, x, y, w, h)
        val final = android.graphics.Bitmap.createScaledBitmap(recortada, tam[0], tam[1], true)
        val salida = java.io.ByteArrayOutputStream()
        val png = extension == ".png"
        final.compress(
            if (png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG,
            92, salida,
        )
        if (final !== recortada) final.recycle()
        if (recortada !== leida) recortada.recycle()
        leida.recycle()
        return salida.toByteArray()
    }

    /** Quita la imagen propia y vuelve la que habia (decision 502). */
    fun volverALaOriginal(clave: String): Boolean {
        if (!forge.neo.card.OwnImage.restore(clave)) return false
        borrarRecorte(clave)
        olvidarYPedir(clave)
        return true
    }

    /**
     * El recorte de arte de las baldosas se baja APARTE de Scryfall (el de su
     * impresion): con una imagen propia seguiria saliendo el arte de antes.  Es
     * cache, asi que se borra; sin el, la baldosa usa la carta entera, y al
     * volver a la original se vuelve a bajar (decision 513).
     */
    private fun borrarRecorte(clave: String) {
        runCatching { ficheroDeRecorte(clave)?.takeIf { it.isFile }?.delete() }
    }

    private fun olvidarYPedir(clave: String) {
        olvidar(clave)
        pedir(clave)
        // Y que se repinte todo lo que la ensenya (la baldosa vuelve a pedir su recorte).
        avisar()
    }

    private fun olvidar(clave: String) {
        ImageKeys.clearMissingCards()
        // TODO lo que podia frenar la nueva busqueda (decision 513, Discord
        // 26-10-2026: "I don't think the image replacement works on mobile").
        // Solo se limpiaban la cache y los fallos: una carta que seguia
        // PENDIENTE (su descarga colgada en la cola de Scryfall), que se pintaba
        // con el arte por nombre o que estaba marcada "sin imagen" no se volvia
        // a buscar - `pedir` se callaba - y la propia no salia nunca.  Y el
        // recorte de la baldosa tiene su propia clave.
        for (k in listOf(clave, claveDeRecorte(clave))) {
            fallidas.remove(k)
            intentos.remove(k)
            sinImagen.remove(k)
            respaldadas.remove(k)
            pendientes.remove(k)
            cache.remove(k)
        }
    }

    private fun rendirsePorAhora(clave: String) {
        val veces = rendiciones.merge(clave, 1, Integer::sum) ?: 1
        fallidas[clave] = System.currentTimeMillis()
        // UNA segunda oportunidad aunque la mesa este quieta (decision 852).
        // Quien vuelve a pedir es el repintado, y sin nada que repinte la carta
        // se quedaba sin arte con la espera ya cumplida.  Solo la primera vez:
        // las demas esperan a que algo repinte o a [haVueltoLaRed].
        if (veces == 1) {
            reloj.schedule({
                if (fallidas.containsKey(clave)) avisar()
            }, MS_ANTES_DE_REINTENTAR + 1_000L, TimeUnit.MILLISECONDS)
        }
    }

    // ------------------------------------------------------------------
    // Cuando vuelve la conexion (decision 852)
    // ------------------------------------------------------------------

    private val vueltaPendiente = AtomicBoolean(false)
    @Volatile private var ultimaVuelta = 0L
    private const val MS_ENTRE_VUELTAS = 60_000L

    /**
     * Ha vuelto la red: lo que no llego se vuelve a pedir **una vez**, sin
     * esperar su turno.  La llama [VueltaDeLaRed], nunca un reloj.
     *
     * No pide nada por su cuenta: borra las esperas y repinta, y solo vuelven a
     * pedirse las cartas que se estan VIENDO, a su ritmo de siempre (una cada
     * 100 ms).  Si no faltaba ninguna, no hace nada.  Con una wifi que va y
     * viene, una por minuto como mucho.
     */
    fun haVueltoLaRed() {
        if (fallidas.isEmpty() && pendientes.isEmpty()) return
        if (!vueltaPendiente.compareAndSet(false, true)) return
        // Tres segundos: recien conectado, los nombres aun no se resuelven.
        val espera = (ultimaVuelta + MS_ENTRE_VUELTAS - System.currentTimeMillis()).coerceIn(3_000L, MS_ENTRE_VUELTAS)
        reloj.schedule({
            vueltaPendiente.set(false)
            ultimaVuelta = System.currentTimeMillis()
            Log.d(TAG, "ha vuelto la red: se vuelven a pedir las que faltan (" + fallidas.size + ")")
            intentos.clear()
            rendiciones.clear()
            fallidas.clear()
            avisar()
        }, espera, TimeUnit.MILLISECONDS)
    }

    // ------------------------------------------------------------------
    // El vigilante
    // ------------------------------------------------------------------

    /**
     * Vigila una peticion, **porque puede no contestar nunca**.
     *
     * Aqui esta el fallo de "abro la rejilla y la mitad de las cartas se quedan
     * sin arte para siempre".  [pendientes] era un billete de ida: se anotaba
     * la clave y se confiaba en que el aviso llegara.  Pero `fetchImage` se
     * vuelve **sin llamar al callback** si Scryfall nos ha cortado, y ademas su
     * conjunto interno de descargas en curso **no se vacia nunca**, asi que una
     * segunda peticion del mismo fichero tampoco avisa.  Sin esto, esa clave se
     * queda pendiente el resto de la sesion y ni siquiera reintentandolo a mano
     * vuelve.
     *
     * A los [msDeVigilancia] sin imagen se suelta la clave y se pide un
     * repintado, que hace que quien la necesite la vuelva a pedir.  Hasta
     * [MAX_INTENTOS] veces.  Y **mientras dure el corte de Scryfall el intento
     * no cuenta**, porque no se ha llegado a preguntar nada.
     */
    private fun vigilar(clave: String) {
        reloj.schedule({
            if (cache.get(clave) != null || !pendientes.contains(clave)) return@schedule
            if (hayCorte()) {
                vigilar(clave)
                return@schedule
            }
            val n = intentos.merge(clave, 1, Integer::sum) ?: 1
            pendientes.remove(clave)
            if (n >= MAX_INTENTOS) {
                RegistroDeImagenes.sinRespuesta(clave)
                rendirsePorAhora(clave)
                return@schedule
            }
            // Un repintado hace que quien la mira la vuelva a pedir.
            avisar()
        }, msDeVigilancia(), TimeUnit.MILLISECONDS)
    }

    /**
     * El plazo, que **crece con la cola**.
     *
     * Scryfall se sirve a una peticion cada 100 ms pase lo que pase, asi que
     * con cincuenta imagenes pedidas la ultima tarda cinco segundos solo en
     * *intentarse*.  Con un plazo fijo, abrir la rejilla de mazos marcaria como
     * imposibles un monton de cartas por las que no se habia llegado ni a
     * preguntar.  Esto no mide la red: mide cuanto se espera antes de aceptar
     * que **no va a llegar aviso ninguno**.
     */
    private fun msDeVigilancia(): Long =
        (20_000L + pendientes.size * 150L).coerceAtMost(150_000L)

    // ------------------------------------------------------------------
    // El corte de Scryfall, y como se ve
    // ------------------------------------------------------------------

    private fun fetcher(): AndroidImageFetcher? =
        runCatching { GuiBase.getInterface().imageFetcher as? AndroidImageFetcher }.getOrNull()

    fun hayCorte(): Boolean = fetcher()?.isCoolingDown() == true

    /**
     * Segundos que quedan de corte de Scryfall, o 0.
     *
     * Se ensenya en la mesa a proposito: un corte real (HTTP 429) se ve
     * **identico** a un fallo nuestro - cartas sin arte y ni una pista de por
     * que.  Es un problema reportado jugando en el escritorio: *"nuevo mazo, le
     * doy a jugar, y las cartas no tienen arte"*.
     */
    fun segundosDeCorte(): Long = fetcher()?.coolingDownSecondsLeft() ?: 0

    // ------------------------------------------------------------------
    // El aviso agrupado
    // ------------------------------------------------------------------

    private val avisoPendiente = AtomicBoolean(false)
    private val tanda = AtomicInteger(0)

    /** Pide UN repintado, junto con lo que llegue en los proximos 120 ms. */
    private fun avisar() {
        tanda.incrementAndGet()
        // Solo se programa uno: lo que llegue mientras tanto entra en el mismo
        // barrido gratis.
        if (!avisoPendiente.compareAndSet(false, true)) return
        reloj.schedule({
            avisoPendiente.set(false)
            val cuantas = tanda.getAndSet(0)
            NeoThreads.runLater {
                generacion++
                Log.d(TAG, "repintando: " + cuantas + " imagen(es); en memoria " + cuantasEnMemoria())
            }
        }, MS_ENTRE_AVISOS, TimeUnit.MILLISECONDS)
    }

    /**
     * Lo que necesita [forge.neo.card.ArtHdScan] de Android (decision 177):
     * los ficheros en disco de una cara - aqui pueden ser DOS, la carta entera
     * y el recorte de arte de la mesa - y como cambiarlos.  Mismas tres
     * variantes de nombre que [ficheroRecienBajado].
     */
    val almacenHd = object : forge.neo.card.ArtHdScan.Store {
        override fun files(imageKey: String): List<File> {
            val nombre = aNombreDeFichero(imageKey)
            if (nombre.isBlank()) return emptyList()
            val dir = File(ForgeConstants.CACHE_CARD_PICS_DIR)
            return listOf(
                nombre.replace(".full", ".fullborder") + ".jpg",
                "$nombre.jpg",
                nombre.replace(".full", ".artcrop") + ".jpg",
            ).map { File(dir, it) }.filter { it.exists() }
        }

        override fun replace(imageKey: String, url: String, file: File): Boolean =
            fetcher()?.reemplazar(url, file) == true
    }

    /** Tira todo.  Solo hace falta si se cambia de idioma o de formato de arte. */
    fun vaciar() {
        cache.evictAll()
        fallidas.clear()
        sinImagen.clear()
        intentos.clear()
        rendiciones.clear()
        NeoThreads.runLater { generacion++ }
    }
}
