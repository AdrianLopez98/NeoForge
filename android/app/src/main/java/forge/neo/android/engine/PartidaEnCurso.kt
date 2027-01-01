package forge.neo.android.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import forge.neo.android.ui.tr

/**
 * QUE ANDROID NO SE LLEVE UNA PARTIDA A MEDIAS (decisiones 757 y 759).
 *
 * Discord, 29-11-2026: *"A few times on android, I've lost an Ascent run to
 * unfocusing the game (but not closing it)"*.  No es que se cierre al salir:
 * con el motor de Forge cargado la app pesa mucho, y Android la mata en segundo
 * plano en cuanto le falta memoria.
 *
 * Mientras hay una partida, un servicio en primer plano con su notificacion
 * ("Partida en curso").  Con eso Android trata la app como algo que se esta
 * usando y tarda mucho mas en matarla.  Lo enciende el campo `MatchHub.partida`,
 * por donde pasan TODAS las partidas.  No impide nada: si no se puede encender
 * (Android no deja desde segundo plano), se juega igual.
 *
 * Y si aun asi se cierra, desde la 759 un combate de Ascenso o una ronda del
 * torneo a medias se repite (como Slay the Spire), venga de quien venga el
 * cierre; eso vive en el jar (`AscentBridge`, `NeoQuestCup.settleInterrupted`).
 * La 757 miraba aqui POR QUE se habia cerrado (Android 11+) para perdonar solo
 * los cierres del sistema; con la 759 ya no hace falta y se quito.
 */
object PartidaEnCurso {

    private const val TAG = "NeoPartida"
    @Volatile
    private var app: Context? = null

    /** Si hay una partida y el servicio deberia estar encendido. */
    @Volatile
    internal var queremos = false
        private set

    /** Desde `NeoAplicacion`: lo primero del proceso. */
    fun iniciar(context: Context) {
        app = context.applicationContext
    }

    // ------------------------------------------------------------------
    // 1. EL SERVICIO
    // ------------------------------------------------------------------

    /** Hay partida ([si]) o se acabo.  Desde cualquier hilo. */
    fun partida(si: Boolean) {
        if (queremos == si) return
        queremos = si
        val ctx = app ?: return
        if (si) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(ctx, Intent(ctx, ServicioDePartida::class.java))
            }.onFailure { Log.w(TAG, "no se ha podido encender el servicio de la partida: $it") }
        } else {
            ServicioDePartida.actual?.parar()
        }
    }

    // ------------------------------------------------------------------
    // LA NOTIFICACION
    // ------------------------------------------------------------------

    private const val CANAL = "partida"
    internal const val ID = 4129

    internal fun notificacion(context: Context): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.let { nm ->
                if (nm.getNotificationChannel(CANAL) == null) {
                    // Importancia BAJA: sin sonido ni vibracion.
                    nm.createNotificationChannel(NotificationChannel(CANAL, tr("Partida en curso"),
                        NotificationManager.IMPORTANCE_LOW).apply {
                        description = tr("Mientras juegas una partida, para que Android no cierre el juego si miras otra aplicación.")
                    })
                }
            }
        }
        val abrir = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ?: Intent()
        return NotificationCompat.Builder(context, CANAL)
            .setSmallIcon(forge.neo.android.R.drawable.ic_launcher_monochrome)
            .setContentTitle(tr("Partida en curso"))
            .setContentText(tr("Toca para volver a la partida."))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(PendingIntent.getActivity(context, 2, abrir,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
    }
}

/** El servicio de [PartidaEnCurso]: solo su notificacion, no hace nada mas. */
class ServicioDePartida : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        actual = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Hay que cumplir con startForeground aunque sea para irse: un
        // startForegroundService sin el es un cierre de la aplicacion.
        runCatching {
            val tipo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, PartidaEnCurso.ID, PartidaEnCurso.notificacion(this), tipo)
        }.onFailure { Log.w("NeoPartida", "sin primer plano: $it") }
        // La partida pudo acabar antes de que el servicio llegara a arrancar.
        if (!PartidaEnCurso.queremos) parar()
        return START_NOT_STICKY
    }

    internal fun parar() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    /**
     * QUITAR LA APP DE RECIENTES ES CERRARLA (decision 812).
     *
     * Este servicio esta para que ANDROID no se lleve una partida a medias por
     * falta de memoria, no para sobrevivir a que el JUGADOR cierre la app.  Sin
     * esto, al deslizarla fuera de recientes se cerraba la pantalla pero el
     * proceso seguia vivo con la partida dentro: la musica volvia a sonar sola
     * (811) y, al abrirla otra vez, salir de una mesa nueva dejaba "La mesa
     * esta vacia".  Antes de la 757 deslizarla cerraba el proceso; se vuelve a
     * eso, como el "Salir" del menu (`MainActivity.salirDelTodo`).  Lo que se
     * pierde es lo de antes de la 757: un combate de Ascenso o una ronda del
     * torneo se repiten (759).
     *
     * Salvo si el arte esta bajando: esa descarga esta hecha para seguir con la
     * app cerrada (decision 127) y su propio servicio mantiene el proceso.
     * Entonces solo se apaga este.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i("NeoPartida", "la app se ha quitado de recientes: se cierra")
        runCatching { Musica.pausar() }
        parar()
        if (DescargaDeArte.ocupado || ImportarArte.ocupado) {
            super.onTaskRemoved(rootIntent)
            return
        }
        // El margen, como en `salirDelTodo`: que termine una escritura de
        // ajustes recien pedida.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
            { android.os.Process.killProcess(android.os.Process.myPid()) }, 400)
    }

    override fun onDestroy() {
        if (actual === this) actual = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        internal var actual: ServicioDePartida? = null
    }
}
