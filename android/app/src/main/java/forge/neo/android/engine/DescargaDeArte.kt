package forge.neo.android.engine

import forge.neo.android.ui.tr
import forge.neo.android.ui.marca
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import forge.neo.card.ArtDownload
import forge.neo.card.OfflineArt
import forge.neo.platform.NeoDownloads

/**
 * BAJAR EL ARTE DESDE EL MOVIL, COMO EN EL PC (24-09-2026, decision 127).
 *
 * Hasta hoy el arte sin conexion solo llegaba por `arte.cmd` (decision 93):
 * hacia falta el PC, el cable y `adb`.  El escritorio tiene desde el 20-09 tres
 * botones en Ajustes que lo bajan solos, y aqui **no se reescribe ni una linea
 * de aquello**: la lista es `forge.neo.card.ArtDownload` y el descargador el de
 * Forge (`GuiDownloadService`), los dos por el jar (regla 2.2).  Y como el
 * destino lo decide `OfflineArt` - el mismo que lee `CardImages` -, lo que ya
 * subio `arte.cmd` cuenta como bajado y no se repite.
 *
 * Lo UNICO que es de aqui es que **siga bajando con el movil bloqueado y la
 * aplicacion cerrada**, que en el PC no hace falta pedir y en Android si:
 *
 * - Un [ServicioDeArte] en primer plano, con su notificacion.  Sin el, Android
 *   congela el proceso a los pocos segundos de apagar la pantalla.
 * - Un `WakeLock` parcial y un `WifiLock`: el servicio mantiene vivo el proceso,
 *   pero con la pantalla apagada la CPU se duerme y el wifi baja de potencia.
 *
 * ⚠️ **La descarga NO corre dentro del servicio**: corre en el hilo de fondo que
 * abre el propio `GuiDownloadService`, en este mismo proceso.  El servicio solo
 * es lo que le dice a Android "este proceso esta trabajando, no lo mates".  Por
 * eso se arranca solo mientras hay algo en marcha (contar o bajar) y se para en
 * cuanto no: una notificacion fija que dice "listo para bajar" y no baja nada
 * seria mentira y bateria.
 *
 * Todo el estado vive aqui y no en la pantalla, porque la descarga dura mas que
 * la pantalla: se sale de Ajustes, se bloquea el movil, se vuelve una hora
 * despues y la fila tiene que seguir diciendo cuanto va.
 */
object DescargaDeArte {

    private const val TAG = "NeoArte"

    /**
     * Los tres botones del escritorio, en el mismo orden y por lo mismo: son
     * tres necesidades distintas, no tres tamanyos de lo mismo.
     */
    enum class Alcance(val scope: ArtDownload.Scope, private val botonEs: String, private val tituloEs: String) {
        MIS_MAZOS(ArtDownload.Scope.MY_DECKS, marca("Mis mazos"), marca("tus mazos")),
        TODAS(ArtDownload.Scope.ALL, marca("Todas las cartas"), marca("todas las cartas")),

        /**
         * EL ARTE DE LAS FICHAS, aparte (decision 472, Discord 23-10-2026): una
         * por nombre, `forge.neo.card.TokenArtDownload` del jar.  Al acabar
         * dice "listo" sin contar las que falten (Ana).
         */
        FICHAS(ArtDownload.Scope.TOKENS, marca("Fichas"), marca("las fichas")),
        TODAS_LAS_IMPRESIONES(ArtDownload.Scope.EVERY_PRINTING, marca("Todas las impresiones"),
            marca("todas las impresiones")),

        /**
         * UNA expansion, con sus impresiones y su arte (decision 199): el
         * descargador de Forge filtrado, como su opcion por expansion.  Pedido
         * en Discord el 02-10-2026: *"Forge has options for entire formats or
         * by set (which I'm more interested in)"*.  Lo que se baja lo dice
         * [objetivo] (su codigo).
         */
        EXPANSION(ArtDownload.Scope.SET, marca("Una expansi\u00f3n"), ""),

        /** Una foto por carta legal en UN formato ([objetivo] es su nombre). */
        FORMATO(ArtDownload.Scope.FORMAT, marca("Un formato"), "");

        // Traducidos al leerlos (decision 139): el enum existe antes que el idioma.
        val boton: String get() = tr(botonEs)
        val titulo: String get() = if (pideObjetivo) nombreObjetivo else tr(tituloEs)

        /** Si hay que elegir antes una expansion o un formato. */
        val pideObjetivo: Boolean get() = this == EXPANSION || this == FORMATO
    }

    /**
     * La expansion (su codigo) o el formato (su nombre) de la descarga en
     * curso, para [Alcance.EXPANSION] y [Alcance.FORMATO].  Uno solo a la vez,
     * como la descarga.
     */
    var objetivo: String? = null
        private set

    /** "Bloomburrow (BLB)" o "Modern": lo que se lee en los textos. */
    val nombreObjetivo: String
        get() {
            val o = objetivo ?: return ""
            if (alcanceObjetivo == Alcance.EXPANSION) {
                val ed = runCatching { forge.model.FModel.getMagicDb().editions.get(o) }.getOrNull()
                return if (ed == null) o else ed.name + " (" + ed.code + ")"
            }
            return o
        }

    private var alcanceObjetivo: Alcance? = null

    sealed interface Estado {
        data object Nada : Estado

        /** Mirando el disco (y quiza bajando el indice de Scryfall: [indice] 0..100, -1 sin saber). */
        data class Contando(val alcance: Alcance, val indice: Int? = null) : Estado

        /** La lista esta hecha: esto es lo que falta y lo que ocupara. */
        data class Lista(val alcance: Alcance, val faltan: Int) : Estado

        data class Bajando(val alcance: Alcance, val hechas: Int, val total: Int, val desde: Long) : Estado

        data class Hecha(val alcance: Alcance, val total: Int) : Estado

        /** Parada a medias.  Lo bajado se queda: seguir es volver a contar. */
        data class Parada(val alcance: Alcance, val hechas: Int, val total: Int, val motivo: String) : Estado
    }

    /** Lo pinta la fila de Ajustes.  Solo se escribe en el hilo de UI. */
    var estado by mutableStateOf<Estado>(Estado.Nada)
        private set

    private var app: Context? = null
    private var control: NeoDownloads.Control? = null

    /**
     * El numero de la descarga en curso.  Los avisos del servicio de Forge
     * llegan en diferido (`invokeInEdtLater`), asi que uno de una descarga ya
     * cancelada puede llegar despues de haber empezado otra: se tira.
     */
    private var turno = 0

    val ocupado: Boolean
        get() = estado is Estado.Contando || estado is Estado.Bajando

    /** Hay red?  Sin ella la lista sale vacia y "no falta ninguna" seria mentira. */
    fun hayRed(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Si la red de ahora se paga por megas.  Se avisa antes de bajar gigas. */
    fun redDeDatos(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.isActiveNetworkMetered
    }

    /**
     * Paso 1: contar lo que falta, sin bajar ninguna carta.
     *
     * Se hace ya con el servicio encendido porque "contar" puede ser bajar el
     * indice de Scryfall (75 MB, un par de minutos) la primera vez de "todas",
     * y eso tambien tiene que sobrevivir a bloquear el movil.
     */
    fun preparar(context: Context, alcance: Alcance, objetivo: String? = this.objetivo) {
        check(NeoThreads.isUiThread()) { "DescargaDeArte se toca desde el hilo de UI" }
        // Con una importacion en marcha no: comparten el servicio y el disco.
        if (ocupado || ImportarArte.ocupado) return
        if (alcance.pideObjetivo && objetivo.isNullOrEmpty()) return
        this.objetivo = if (alcance.pideObjetivo) objetivo else null
        this.alcanceObjetivo = alcance
        val ctx = context.applicationContext
        app = ctx
        val mio = ++turno
        estado = Estado.Contando(alcance)
        ServicioDeArte.encender(ctx)

        val formato = if (alcance == Alcance.FORMATO) {
            runCatching { forge.model.FModel.getFormats().get(objetivo) }.getOrNull()
        } else null
        val servicio = if (alcance == Alcance.FICHAS) {
            forge.neo.card.TokenArtDownload()
        } else if (alcance.scope == ArtDownload.Scope.EVERY_PRINTING) {
            ArtDownload.everyPrinting()
        } else if (alcance == Alcance.EXPANSION) {
            ArtDownload.forSet(objetivo)
        } else {
            (if (formato != null) ArtDownload.forFormat(formato) else ArtDownload(alcance.scope)).also { propio ->
                // Llega desde el hilo de fondo del motor, y cada cambio de
                // porcentaje; se pasa al de UI.
                propio.setOnIndex { fraccion ->
                    NeoThreads.runLater {
                        if (mio == turno && estado is Estado.Contando) {
                            estado = Estado.Contando(alcance,
                                if (fraccion < 0) -1 else Math.round(fraccion * 100).toInt())
                            ServicioDeArte.refrescar()
                        }
                    }
                }
            }
        }

        control = try {
            NeoDownloads.watch(servicio, object : NeoDownloads.Watch {
                override fun ready(total: Int) = NeoThreads.runLater {
                    if (mio != turno) return@runLater
                    // Listo para empezar: el servicio se apaga hasta que se
                    // pulse.  Lo de "cuanto ocupa" se pregunta, no se supone.
                    estado = if (total == 0) Estado.Hecha(alcance, 0) else Estado.Lista(alcance, total)
                    ServicioDeArte.apagar(ctx, null)
                }

                override fun progress(done: Int, total: Int) = NeoThreads.runLater {
                    val ahora = estado
                    if (mio != turno || ahora !is Estado.Bajando) return@runLater
                    estado = ahora.copy(hechas = done, total = maxOf(ahora.total, total))
                    ServicioDeArte.refrescar()
                }

                // `skipped` llego del escritorio el 24-09-2026: las que el
                // servidor no tiene o pidio frenar.  Se cuentan como hechas
                // (la barra llega al final), pero se dice cuantas son.
                override fun finished(skipped: Int) = NeoThreads.runLater {
                    if (mio != turno) return@runLater
                    val ahora = estado
                    val total = (ahora as? Estado.Bajando)?.total ?: 0
                    estado = Estado.Hecha(alcance, total)
                    alTerminar()
                    ServicioDeArte.apagar(ctx, if (alcance == Alcance.FICHAS) forge.neo.NeoText.get("artdl.done.tokens")
                        else tr("Arte descargado: {0} cartas.", miles(total - skipped)) +
                        (if (skipped > 0) " " + tr("{0} no estaban disponibles.", miles(skipped)) else ""))
                }
            })
        } catch (e: RuntimeException) {
            Log.e(TAG, "no se pudo preparar la descarga", e)
            estado = Estado.Parada(alcance, 0, 0, tr("No se pudo preparar la lista: {0}", e.message))
            ServicioDeArte.apagar(ctx, null)
            null
        }
    }

    /** Paso 2: bajar.  Solo desde [Estado.Lista]. */
    fun empezar(context: Context) {
        check(NeoThreads.isUiThread()) { "DescargaDeArte se toca desde el hilo de UI" }
        val lista = estado as? Estado.Lista ?: return
        app = context.applicationContext
        estado = Estado.Bajando(lista.alcance, 0, lista.faltan, System.currentTimeMillis())
        ServicioDeArte.encender(context)
        control?.start()
    }

    /**
     * Parar, desde la fila o desde la notificacion.
     *
     * No se espera al servicio de Forge: al cancelar, su bucle acaba la carta
     * que tenga entre manos y sale **sin avisar** (no llama a `finished`).  Lo
     * ya bajado se queda en disco, y eso es lo que hay que decir.
     */
    fun parar(motivo: String = tr("Parada. Lo ya bajado se queda: para seguir, vuelve a pulsar.")) {
        NeoThreads.runLater {
            val ahora = estado
            control?.cancel()
            control = null
            turno++
            estado = when (ahora) {
                is Estado.Bajando -> Estado.Parada(ahora.alcance, ahora.hechas, ahora.total, motivo)
                is Estado.Contando -> Estado.Nada
                else -> ahora
            }
            if (ahora is Estado.Bajando) alTerminar()
            app?.let { ServicioDeArte.apagar(it, if (ahora is Estado.Bajando) motivo else null) }
        }
    }

    /** Volver a los botones sin haber empezado (desde [Estado.Lista], [Estado.Hecha] o [Estado.Parada]). */
    fun cerrar() {
        check(NeoThreads.isUiThread()) { "DescargaDeArte se toca desde el hilo de UI" }
        if (ocupado) return
        control?.cancel()
        control = null
        turno++
        estado = Estado.Nada
    }

    /**
     * Lo recien bajado tiene que VERSE sin reiniciar.
     *
     * Es lo que hace `ArtDownload.afterDownload()` en el escritorio, pero sin
     * llamarlo: aquel limpia tambien la cache de imagenes de JavaFX.  Aqui la
     * mitad compartida (`OfflineArt`, que recuerda los "no esta" de la sesion)
     * y la nuestra ([CardImages], que recuerda las claves sin imagen).
     */
    private fun alTerminar() {
        runCatching { OfflineArt.forget() }
        CardImages.vaciar()
    }

    /** Lo que ocupara, en MB.  El numero medido del escritorio. */
    fun megas(cuantas: Int): Int = ArtDownload.megabytes(cuantas)

    /** Cuanto queda, con el ritmo que lleva. */
    fun queda(b: Estado.Bajando): String {
        if (b.hechas <= 0 || b.total <= 0) return tr("calculando cu\u00e1nto queda")
        val gastado = System.currentTimeMillis() - b.desde
        val resto = (gastado / b.hechas.toDouble() * (b.total - b.hechas)).toLong()
        val minutos = maxOf(1L, Math.round(resto / 60000.0))
        // Por tr(): era un literal y salia "quedan" en todos los idiomas.
        return if (minutos < 60) tr("quedan ~{0} min", minutos)
            else tr("quedan ~{0} h {1} min", minutos / 60, minutos % 60)
    }

    fun miles(n: Int): String = String.format(java.util.Locale.getDefault(), "%,d", n)

    /** El texto de la notificacion, que es lo que se ve con el movil bloqueado. */
    internal fun textoNotificacion(): Pair<String, String> = when (val e = estado) {
        is Estado.Contando -> tr("Preparando el arte de {0}", e.alcance.titulo) to when (e.indice) {
            null -> tr("Mirando qu\u00e9 falta...")
            -1 -> tr("Bajando el \u00edndice de Scryfall...")
            else -> tr("Bajando el \u00edndice de Scryfall: {0} %", e.indice)
        }
        is Estado.Bajando -> tr("Bajando el arte de {0}", e.alcance.titulo) to
            tr("{0} de {1}", miles(e.hechas), miles(e.total)) + " - " + queda(e)
        else -> tr("Arte de las cartas") to ""
    }
}

/**
 * EL SERVICIO EN PRIMER PLANO: lo que deja bajar con el movil bloqueado.
 *
 * No baja nada: ver [DescargaDeArte].  Es la notificacion, los dos candados
 * (CPU y wifi) y el boton de "Parar" que se puede pulsar sin abrir la
 * aplicacion.
 *
 * `START_NOT_STICKY` a proposito: si Android mata el proceso, la descarga
 * necesita el motor cargado (33.000 cartas en memoria para hacer la lista), y
 * un servicio que se resucita solo sin el motor no puede hacer nada mas que
 * fallar.  Se sigue volviendo a pulsar: lo bajado se salta.
 */
class ServicioDeArte : Service() {

    private var cpu: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    private var ultimoRefresco = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        actual = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACCION_PARAR) {
            // Hay que cumplir con startForeground aunque sea para irse: si no,
            // un startForegroundService sin el es un cierre de la aplicacion.
            ponerEnPrimerPlano()
            if (ImportarArte.ocupado) ImportarArte.parar() else DescargaDeArte.parar()
            return START_NOT_STICKY
        }
        ponerEnPrimerPlano()
        // Una lista corta ("mis mazos") puede estar hecha ANTES de que el
        // servicio llegue a arrancar: entonces [apagar] no lo encontro, y sin
        // esto se quedaria para siempre con una notificacion que no baja nada.
        // (El mismo servicio sirve a [ImportarArte]: nunca van las dos a la vez.)
        if (!DescargaDeArte.ocupado && !ImportarArte.ocupado) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        cogerCandados()
        return START_NOT_STICKY
    }

    /**
     * ANDROID 15 CORTA LOS `dataSync` A LAS SEIS HORAS (por dia).
     *
     * "Todas las impresiones" son ~95.000 fotos y puede pasar de ahi con mala
     * red.  Si no se para aqui, Android cierra la aplicacion.  Se para bien, y
     * como la lista se salta lo que ya esta, seguir es volver a pulsar.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        ImportarArte.parar()
        DescargaDeArte.parar(tr("Android limita las descargas en segundo plano a seis horas al d\u00eda. Lo bajado se queda: vuelve a pulsar para seguir."))
    }

    override fun onDestroy() {
        soltarCandados()
        if (actual === this) actual = null
        super.onDestroy()
    }

    private fun ponerEnPrimerPlano() {
        val tipo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ID_EN_CURSO, notificacion(this), tipo)
    }

    @SuppressLint("WakelockTimeout")
    private fun cogerCandados() {
        if (cpu == null) {
            cpu = getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "NeoForge:arte")
                ?.apply { setReferenceCounted(false); acquire() }
        }
        if (wifi == null) {
            @Suppress("DEPRECATION")
            val modo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                WifiManager.WIFI_MODE_FULL_HIGH_PERF else WifiManager.WIFI_MODE_FULL
            wifi = applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(modo, "NeoForge:arte")
                ?.apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun soltarCandados() {
        runCatching { cpu?.takeIf { it.isHeld }?.release() }
        runCatching { wifi?.takeIf { it.isHeld }?.release() }
        cpu = null
        wifi = null
    }

    companion object {
        private const val CANAL = "arte"
        private const val ID_EN_CURSO = 4127
        private const val ID_FINAL = 4128
        private const val ACCION_PARAR = "forge.neo.android.arte.PARAR"

        @Volatile
        private var actual: ServicioDeArte? = null

        fun encender(context: Context) {
            crearCanal(context)
            val intent = Intent(context, ServicioDeArte::class.java)
            runCatching { androidx.core.content.ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.e("NeoArte", "no se pudo encender el servicio", it) }
        }

        /** Repinta la notificacion.  Como mucho una vez por segundo: son miles de avisos. */
        fun refrescar() {
            val s = actual ?: return
            val ahora = System.currentTimeMillis()
            if (ahora - s.ultimoRefresco < 1000) return
            s.ultimoRefresco = ahora
            runCatching {
                s.getSystemService(NotificationManager::class.java)?.notify(ID_EN_CURSO, notificacion(s))
            }
        }

        /** Se acabo lo que habia en marcha.  [final] deja una notificacion que se puede quitar. */
        fun apagar(context: Context, final: String?) {
            actual?.let {
                ServiceCompat.stopForeground(it, ServiceCompat.STOP_FOREGROUND_REMOVE)
                it.stopSelf()
            }
            if (final != null) {
                crearCanal(context)
                val n = NotificationCompat.Builder(context, CANAL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("NeoForge")
                    .setContentText(final)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(final))
                    .setContentIntent(abrirLaAplicacion(context))
                    .setAutoCancel(true)
                    .build()
                runCatching { context.getSystemService(NotificationManager::class.java)?.notify(ID_FINAL, n) }
            }
        }

        private fun crearCanal(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CANAL) != null) return
            // Importancia BAJA: sin sonido ni vibracion.  Es una barra que
            // avanza durante una hora, no algo que haya que atender.
            nm.createNotificationChannel(NotificationChannel(CANAL, tr("Descarga del arte"),
                NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("El progreso mientras se baja el arte de las cartas.")
            })
        }

        private fun notificacion(context: Context): Notification {
            crearCanal(context)
            val (titulo, texto) = if (ImportarArte.ocupado) ImportarArte.textoNotificacion()
                else DescargaDeArte.textoNotificacion()
            val parar = PendingIntent.getService(context, 1,
                Intent(context, ServicioDeArte::class.java).setAction(ACCION_PARAR),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = NotificationCompat.Builder(context, CANAL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(abrirLaAplicacion(context))
                .addAction(0, tr("Parar"), parar)
            val importando = ImportarArte.estado as? ImportarArte.Estado.Importando
            if (importando != null) {
                if (importando.total > 0) b.setProgress(100, ImportarArte.porciento(importando), false)
                else b.setProgress(0, 0, true)
            } else when (val e = DescargaDeArte.estado) {
                is DescargaDeArte.Estado.Bajando ->
                    b.setProgress(maxOf(1, e.total), e.hechas.coerceAtMost(e.total), false)
                is DescargaDeArte.Estado.Contando ->
                    if (e.indice != null && e.indice >= 0) b.setProgress(100, e.indice, false)
                    else b.setProgress(0, 0, true)
                else -> {}
            }
            return b.build()
        }

        /**
         * Tocar la notificacion trae la aplicacion que ya esta abierta, no una
         * nueva: el mismo intent que el lanzador.  Una MainActivity nueva
         * volveria a pasar por la pantalla de carga con el motor ya cargado.
         */
        private fun abrirLaAplicacion(context: Context): PendingIntent {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                ?: Intent()
            return PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}
