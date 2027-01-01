package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.util.Log
import forge.game.zone.ZoneType
import forge.gamemodes.match.HostedMatch
import forge.neo.android.ui.Pregunta
import forge.neo.android.ui.Respuesta
import forge.neo.android.ui.TableSnapshot
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * LA PARTIDA EN CURSO, VISTA DESDE LA INTERFAZ.
 *
 * Una sola partida a la vez, y por eso es un objeto y no una instancia: en un
 * juego de cartas de mesa no hay dos partidas abiertas. El dia que las haya
 * (que no lo habra) esto se convierte en una clase y ya esta.
 *
 * Tres cosas viven aqui y no en `AndroidMatchUI`, y la razon es la misma para
 * las tres: **`AndroidMatchUI` lo construye el motor y lo tira al acabar**, y
 * la pantalla tiene que seguir existiendo antes y despues.
 */
object MatchHub {
    /**
     * Si se esta saliendo para empezar OTRA VEZ la misma partida: no es perder, y las
     * estadisticas (decision 945) no la cuentan, como el record del mazo.
     */
    @Volatile var reiniciando = false


    private const val TAG = "NeoMatch"

    /** Cada cuanto se deja repintar la mesa como mucho.  Ver marcarSucio. */
    const val MS_ENTRE_RETRATOS: Long = 60

    /**
     * Lo que pinta la mesa.  **Solo se escribe desde el hilo de interfaz**, que
     * es lo que hace que Compose pueda leerlo sin sincronizar nada.
     */
    var mesa by mutableStateOf(TableSnapshot())
        private set

    /** Lo que el motor ha querido decir y no cabe en la mesa.  Un aviso. */
    var aviso by mutableStateOf<String?>(null)
        private set

    /** En que va el arranque de la partida. */
    var arrancando by mutableStateOf(false)
        private set

    /**
     * LO QUE EL MOTOR ESTA PREGUNTANDO AHORA MISMO, o null.
     *
     * Una sola a la vez, y no es una simplificacion: el hilo que pregunta se
     * queda BLOQUEADO en [preguntar] hasta que se conteste, asi que no puede
     * hacer una segunda pregunta hasta que la primera se cierre.  Si algun dia
     * aparecen dos, es un fallo nuestro y hay que verlo - por eso lo de abajo
     * grita en vez de apilarlas.
     */
    var pregunta by mutableStateOf<Pregunta?>(null)
        private set

    /**
     * "VER LA MESA" CON UNA PREGUNTA ABIERTA (27-09-2026).
     *
     * Reportado en itch.io: *"can't open the logs when the app is waiting for
     * our response on opponent card on the stack"*.  El dialogo del motor tapa
     * la mesa entera y se traga los toques, asi que ni el registro ni el menu
     * se alcanzaban justo cuando mas falta hacen: para decidir que contestas
     * hay que saber que ha pasado.  Es el `Overlay.setPeeking` del escritorio:
     * el dialogo se aparta pero SIGUE abierto, con lo que llevaras marcado, y
     * vuelve con un toque.
     *
     * Mientras se mira, la mesa es **solo para mirar**: ver [gestoPermitido].
     */
    var mirandoMesa by mutableStateOf(false)
        private set

    fun mirarMesa(si: Boolean) {
        mirandoMesa = si && pregunta != null
    }

    /**
     * Los gestos que hablan con el motor se ignoran mientras hay una pregunta
     * abierta.  Hay un hilo del motor esperando ESA respuesta, y un toque en
     * una carta de la mesa iria a otro sitio (a la entrada de prioridad que
     * hay debajo) y no a la pregunta.  Antes de "ver la mesa" esto no podia
     * pasar - el dialogo tapaba todo -, asi que no cambia nada que ya
     * funcionara: solo cierra la puerta que abre mirar.
     */
    private fun gestoPermitido(): Boolean {
        // Mirando la mesa desde el reparto del ataque (decision 836): mirar,
        // no jugar.  Un toque en una ficha la declararia a medias del reparto.
        if (forge.neo.android.ui.AbanicoDePila.mirandoReparto && forge.neo.android.ui.AbanicoDePila.ids.isNotEmpty()) {
            Log.d(TAG, "gesto ignorado: mirando la mesa desde el reparto")
            return false
        }
        if (pregunta == null) return true
        Log.d(TAG, "gesto ignorado: hay una pregunta abierta")
        return false
    }

    /**
     * Quien esta esperando la respuesta.  **Solo se toca en el hilo de
     * interfaz**, igual que [pregunta]: son las dos mitades de lo mismo y
     * separarlas es como se acaba contestando a una pregunta que ya se cerro.
     */
    private var esperando: Ask<Pregunta, Respuesta>? = null

    /**
     * Con partida, el servicio en primer plano: que Android no la mate al mirar
     * otra app (decision 757).  En el campo y no en [asociar]: [abandonar] la
     * suelta sin pasar por ahi.
     */
    @Volatile
    private var partida: HostedMatch? = null
        set(m) {
            field = m
            PartidaEnCurso.partida(m != null)
            val si = m != null
            NeoThreads.runLater { conPartida = si }
        }

    /**
     * Lo mismo que [partida] pero para Compose: con partida, la pantalla no se
     * apaga sola (decision 763, la pone MainActivity con FLAG_KEEP_SCREEN_ON).
     */
    var conPartida by mutableStateOf(false)
        private set

    /** La partida en marcha, para comparar si algo es "de esta partida" (decision 644). */
    val partidaActual: Any? get() = partida

    /** Si hay una partida en marcha: la ampliacion solo ensenya las fichas que crea una carta fuera de ella (decision 468). */
    val hayPartida: Boolean get() = partida != null

    /**
     * El reloj de los retratos.
     *
     * Un hilo propio y no el del motor: el del motor esta corriendo la partida,
     * y encolarle trabajo de pintura detras de la IA significa que la mesa se
     * actualiza cuando la IA termine de pensar - o sea, tarde y a saltos.
     */
    private val reloj = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "neo-retratos").apply { isDaemon = true }
    }

    internal fun programarRetrato(tarea: Runnable) {
        reloj.schedule(tarea, MS_ENTRE_RETRATOS, TimeUnit.MILLISECONDS)
    }

    /** Algo dentro de [ms] milisegundos, en el mismo reloj (el hot seat). */
    internal fun programar(ms: Long, tarea: Runnable) {
        reloj.schedule(tarea, ms, TimeUnit.MILLISECONDS)
    }

    /** "Soy X, seguir": quita la cortina del hot seat (decision 221). */
    fun quitarCortina() {
        ui?.quitarCortina()
    }

    /**
     * Solo pinta la mesa la interfaz de LA partida en curso (decision 763): una
     * partida que se quedo huerfana (Android rehizo la pantalla y la
     * navegacion volvio al menu) seguia mandando retratos y se pintaba encima
     * de la siguiente hasta que se callaba.
     */
    internal fun publicar(de: AndroidMatchUI, retrato: TableSnapshot) {
        if (de !== ui) return
        NeoThreads.runLater { if (de === ui) mesa = retrato }
    }

    internal fun avisar(texto: String) {
        if (texto.isBlank()) return
        NeoThreads.runLater { aviso = texto }
    }

    /**
     * UNA MONEDA QUE SE LANZA (decision 291): el sorteo de quien empieza y las
     * cartas que lanzan monedas.  Forge la manda desde el 10-10-2026
     * (`IGuiGame.showCoinFlip`, con el texto ya compuesto) y la pinta
     * [forge.neo.android.ui.TableScreen]; se quita sola al caer.
     */
    data class Moneda(
        val id: Long,
        val cara: Boolean,
        val texto: String,
        val palabraCara: String,
        val palabraCruz: String,
    )

    var moneda by mutableStateOf<Moneda?>(null)
        private set

    internal fun lanzarMoneda(m: Moneda) {
        NeoThreads.runLater { moneda = m }
    }

    /** La moneda ha caido y se ha ido: se quita si sigue siendo esa. */
    fun monedaCaida(id: Long) {
        if (moneda?.id == id) moneda = null
    }

    /**
     * UNOS DADOS QUE SE TIRAN (decision 300): cada `GameEventRollDice` del
     * motor, con lo que ha salido en cada uno (hasta seis) y el texto de debajo
     * ya compuesto (`forge.neo.match.DiceCaption`).  Los pinta
     * [forge.neo.android.ui.DadosQueRuedan]; se quitan solos al caer.
     */
    data class Dados(
        val id: Long,
        val caras: Int,
        val resultados: List<Int>,
        val texto: String,
        /**
         * EL DADO PLANAR (decision 769): la cara que ha salido
         * (`forge.neo.match.PlanarDieArt`: chaos, planeswalk o blank), y
         * entonces [caras] y [resultados] no cuentan.  `null` en los demas.
         */
        val planar: String? = null,
        /** Que significa esa cara, debajo del [texto].  Solo el planar. */
        val explicacion: String = "",
    )

    var dados by mutableStateOf<Dados?>(null)
        private set

    internal fun lanzarDados(d: Dados) {
        NeoThreads.runLater { dados = d }
    }

    /** Los dados han caido y se han ido: se quitan si siguen siendo esos. */
    fun dadosCaidos(id: Long) {
        if (dados?.id == id) dados = null
    }

    fun cerrarAviso() {
        aviso = null
    }

    // ------------------------------------------------------------------
    // Preguntarle algo al jugador
    // ------------------------------------------------------------------

    /**
     * PREGUNTA Y ESPERA.  El puente entre los 37 metodos de `IGuiGame` y la
     * pantalla, y el unico sitio del proyecto donde alguien se bloquea a
     * proposito.
     *
     * El motor llama a `getChoices(...)` **desde su hilo y esperando un valor
     * de vuelta**; aqui se publica la pregunta en el hilo de interfaz y se deja
     * al que preguntaba parado en el `await()`.  Ver `NeoThreads` y `Ask`: el
     * hilo de UI ni se entera, que es lo que Android exige.
     *
     * Se puede llamar desde el hilo del MOTOR (una pregunta que sale sola: un
     * disparo, un mulligan) o desde el de ENTRADA (una pregunta que sale de un
     * gesto: tocas una carta con dos habilidades y el motor reentra pidiendo
     * cual).  Desde el de interfaz **no**, y por eso [Ask.await] lo comprueba:
     * seria esperarse a uno mismo.
     */
    fun preguntar(p: Pregunta): Respuesta {
        val ask = Ask<Pregunta, Respuesta>(p)
        NeoThreads.runLater {
            // Dos preguntas a la vez no deberia pasar (quien pregunta se queda
            // bloqueado), asi que si pasa es un fallo nuestro.  La anterior se
            // suelta con Cancelada en vez de quedarse colgada: un hilo del
            // motor esperando para siempre es una partida muerta que ni
            // siquiera da un error.
            esperando?.let {
                Log.e(TAG, "dos preguntas a la vez; se cancela la anterior")
                it.respond(Respuesta.Cancelada)
            }
            esperando = ask
            pregunta = p
            // Una pregunta nueva sale delante: mirando la mesa pasaria sin verse.
            mirandoMesa = false
        }
        val r = ask.await()
        NeoThreads.runLater {
            // Solo se limpia si sigue siendo LA NUESTRA.  Si mientras tanto
            // entro otra pregunta, borrarla aqui la dejaria sin pantalla y con
            // su hilo esperando.
            if (esperando === ask) {
                esperando = null
                pregunta = null
                mirandoMesa = false
            }
        }
        return r
    }

    /** Lo que ha contestado el jugador.  Se llama desde el hilo de interfaz. */
    fun responder(r: Respuesta) {
        val ask = esperando ?: return
        esperando = null
        pregunta = null
        mirandoMesa = false
        ask.respond(r)
    }

    internal fun marcarArrancando(si: Boolean) {
        arrancandoYa = si
        NeoThreads.runLater { arrancando = si }
    }

    /**
     * Lo mismo que [arrancando], pero puesto EN EL ACTO y no en la vuelta
     * siguiente de Compose: lo lee [hayPartidaViva] justo despues, en el mismo
     * hilo.
     */
    @Volatile
    private var arrancandoYa = false

    /**
     * SI HAY UNA PARTIDA ARRANCANDO O EN MARCHA (decision 266).
     *
     * Lo preguntan los `jugar` de Ascenso, Quest y los puzzles cuando su
     * cerrojo ya estaba echado: un segundo toque en el nodo con el duelo
     * arrancando no es un error, es el mismo duelo.  Si no hay ninguna viva, el
     * cerrojo se quedo echado sin partida detras y se puede volver a arrancar.
     */
    internal fun hayPartidaViva(): Boolean = arrancandoYa || partida != null

    internal fun asociar(match: HostedMatch?) {
        val vieja = partida
        if (match != null && vieja != null && vieja !== match) soltarHuerfana(vieja)
        partida = match
    }

    /**
     * UNA PARTIDA NUEVA CON OTRA AUN VIVA (decision 763).  Solo pasa si se
     * quedo huerfana: cada salida de la mesa pasa por [abandonar], y los modos
     * no arrancan otra con una viva ([hayPartidaViva]).  Pero si Android rehace
     * la Activity (el movil se bloquea a mitad de una partida), la navegacion
     * vuelve al menu y la partida sigue jugandose por detras.  Discord,
     * 02-12-2026: al entrar en Rogue Commander salio primero la mesa vieja,
     * con 40 disparos de Scute Swarm resolviendose, y despues la del duelo.
     * Se cierra como [abandonar], sin tocar la nueva.
     */
    private fun soltarHuerfana(vieja: HostedMatch) {
        Log.w(TAG, "habia una partida viva sin pantalla; se cierra antes de la nueva")
        val u = ui
        ui = null
        NeoThreads.runLater {
            responder(Respuesta.Cancelada)
            mesa = TableSnapshot()
            aviso = null
            caidoConEnPie = null
        }
        if (u != null) NeoThreads.onInput { runCatching { u.salir() } }
        reloj.schedule({
            NeoThreads.onEngine {
                runCatching { vieja.endCurrentGame() }
                    .onFailure { Log.w(TAG, "el motor no ha cerrado la partida huerfana", it) }
            }
        }, 6, TimeUnit.SECONDS)
    }

    // ------------------------------------------------------------------
    // EL MODO DESARROLLADOR (decision 684, como el escritorio)
    // ------------------------------------------------------------------

    /** La partida suelta en curso (MatchLauncher), o null. */
    @Volatile
    private var suelta: HostedMatch? = null

    /** Tierras sin limite y ver todas las cartas: Forge no deja leerlos. */
    val interruptoresDev = BooleanArray(2)

    internal fun marcarSuelta(match: HostedMatch?) {
        suelta = match
        interruptoresDev.fill(false)
    }

    /**
     * Las trampas de Forge (`IGameController.cheat()`) si esta partida admite
     * el modo desarrollador: ajuste encendido (`NeoSettings.DEV_MODE`, el del
     * escritorio) y partida suelta jugada por ti.  Nunca en Ascenso, Quest,
     * Aventura, draft, torneos, puzzles ni red: alli ni sale.
     */
    fun trampas(): forge.interfaces.IDevModeCheats? {
        if (!runCatching { forge.neo.NeoSettings.devMode() }.getOrDefault(false)) return null
        val m = suelta ?: return null
        if (m !== partida) return null
        return runCatching { ui?.gameController?.cheat() }.getOrNull()
    }

    /**
     * Una trampa, EN SU PROPIO HILO: casi todas preguntan algo (que carta, que
     * jugador) y [preguntar] bloquea a quien llama hasta la respuesta; desde el
     * de interfaz no se puede.  Lo que cambia la partida lo pasa Forge a su hilo.
     */
    fun trampa(accion: (forge.interfaces.IDevModeCheats) -> Unit) {
        val c = trampas() ?: return
        val t = Thread({
            try {
                accion(c)
            } catch (e: RuntimeException) {
                Log.e(TAG, "modo desarrollador", e)
            }
        }, "neo-dev-cheat")
        t.isDaemon = true
        t.start()
    }

    /** Las cartas de tu mazo que aun no has visto, sin orden (`RemainingCards`, del jar). */
    fun loQueQueda() {
        ui?.verLoQueQueda()
    }

    /** Si el menu lleva ese boton (decision 950): en todos los modos, tambien en red. */
    fun puedeVerLoQueQueda(): Boolean = ui?.puedeVerLoQueQueda() == true

    // ------------------------------------------------------------------
    // LOS GESTOS: lo que la pantalla le manda al motor
    // ------------------------------------------------------------------

    /**
     * A quien le hablan los gestos.
     *
     * La pone `openView`, que es el punto por el que pasan todas las partidas.
     * El motor construye la interfaz y la tira al acabar; la pantalla, en
     * cambio, sigue existiendo antes y despues - de ahi que la referencia viva
     * aqui y no al reves.
     */
    @Volatile
    private var ui: AndroidMatchUI? = null

    internal fun asociarUi(nueva: AndroidMatchUI?) {
        ui = nueva
        // Partida nueva: tapete y funda "al azar" se sortean otra vez (decision 686).
        if (nueva != null) runCatching { forge.neo.android.ui.Personalizacion.nuevaPartida() }
    }

    // Estas cuatro son TODA la interaccion con la partida.  Cada una entra por
    // el hilo de ENTRADA (dentro de AndroidMatchUI), nunca desde Compose.

    /**
     * "No has puesto a nadie a bloquear: ¿seguro?" a la vista (decision 211).
     * Lo decide el escritorio (`forge.neo.match.BlockGuard`, por el jar) y se
     * pinta en [forge.neo.android.ui.TableScreen].
     */
    var preguntandoBloqueo by mutableStateOf(false)
        private set

    /** "No has declarado ningun atacante: ¿seguro?" (decision 624, `AttackGuard` del jar). */
    var preguntandoAtaque by mutableStateOf(false)
        private set

    fun pulsarOk() {
        if (ui == null) Log.d(TAG, "OK sin mesa asociada")
        if (!gestoPermitido()) return
        // Repitiendo un combo, OK es "Pausa": no pasa nada, no hay que avisar.
        if (repitiendo()) {
            ui?.pulsarOk()
            return
        }
        // Con el ajuste puesto, el OK que dejaria pasar el combate sin un solo
        // bloqueo, pudiendo, pregunta antes.  Es lo de la fase principal del
        // escritorio para los bloqueos: tras una rafaga de OK a disparos, el
        // siguiente se lleva el combate.
        if (!preguntandoBloqueo && ui?.debeAvisarSinBloquear() == true) {
            preguntandoBloqueo = true
            return
        }
        // Y el que dejaria pasar tu ataque sin nadie, pudiendo (decision 624).
        if (!preguntandoAtaque && ui?.debeAvisarSinAtacar() == true) {
            preguntandoAtaque = true
            return
        }
        // Y el que te sacaria de tu fase principal (decision 512).
        ui?.preguntaAlDejarLaPrincipal()?.let {
            preguntaDeFase = it
            return
        }
        // Y el "Auto" que sacrificaria una criatura tuya, tambien (decision 500).
        ui?.sacrificioDelAuto()?.let {
            preguntandoSacrificio = it
            return
        }
        ui?.pulsarOk()
    }

    /**
     * HAS CAIDO Y QUEDAN [caidoConEnPie] JUGANDO (decision 622): mientras no es
     * null, la mesa pregunta si terminar la partida o seguir mirando.
     */
    var caidoConEnPie by mutableStateOf<Int?>(null)
        private set

    internal fun ofrecerTerminar(enPie: Int) {
        NeoThreads.runLater { caidoConEnPie = enPie }
    }

    fun terminarAlCaer() {
        caidoConEnPie = null
        ui?.terminarAlCaer()
    }

    fun seguirMirandoAlCaer() {
        caidoConEnPie = null
    }

    /** La fuente con la que "Auto" sacrificaria algo, mientras se pregunta (decision 500). */
    var preguntandoSacrificio by mutableStateOf<String?>(null)

    /** Desde el aviso: si, que pague "Auto" aunque sacrifique. */
    fun seguirSacrificando() {
        preguntandoSacrificio = null
        ui?.pulsarOk()
    }

    /** Desde el aviso: lo pago yo. */
    fun pagarAMano() {
        preguntandoSacrificio = null
    }

    /** Desde el aviso: si, sigue sin bloquear (el OK de antes). */
    fun seguirSinBloquear() {
        preguntandoBloqueo = false
        ui?.pulsarOk()
    }

    /** Desde el aviso: vuelve a la declaracion de bloqueadores. */
    fun volverABloquear() {
        preguntandoBloqueo = false
    }

    /** Desde el aviso: si, sigue sin atacar (el OK de antes). */
    fun seguirSinAtacar() {
        preguntandoAtaque = false
        ui?.pulsarOk()
    }

    /** Desde el aviso: vuelve a la declaracion de atacantes. */
    fun volverAAtacar() {
        preguntandoAtaque = false
    }

    /** Las estadisticas de la partida que acaba de terminar (decision 402). */
    fun estadisticas(): List<String> = ui?.estadisticas().orEmpty()

    fun pulsarCancelar() {
        if (!gestoPermitido()) return
        // "Fin de turno" en tu turno, con el mismo ajuste (decision 512).
        ui?.preguntaAlTerminarElTurno()?.let {
            preguntaDeFase = it
            return
        }
        ui?.pulsarCancelar()
    }

    /**
     * "¿IR AL COMBATE?" / "¿TERMINAR TU TURNO?" (decision 512, Discord
     * 26-10-2026: *"having the 'Ask before leaving your main phase' setting
     * from the PC version would be huge on mobile"*).  La regla es la del jar
     * (`PhaseGuard`) y los textos los del escritorio.
     */
    data class PreguntaDeFase(
        val titulo: String,
        val detalle: String,
        val seguir: String,
        val finDeTurno: Boolean,
    )

    var preguntaDeFase by mutableStateOf<PreguntaDeFase?>(null)
        private set

    /** "Ir al combate" / "Terminar el turno": lo que iba a hacer el boton. */
    fun seguirDeFase() {
        val p = preguntaDeFase ?: return
        preguntaDeFase = null
        if (p.finDeTurno) ui?.pulsarCancelar() else ui?.pulsarOk()
    }

    /** "Seguir en mi fase": nada. */
    fun quedarseEnLaFase() {
        preguntaDeFase = null
    }

    /** Deshacer desde el menu de la mesa (decision 391). */
    fun deshacer() {
        if (gestoPermitido()) ui?.deshacer()
    }

    /** "Si a todo" en la pregunta de un disparo opcional (decision 471). */
    fun siATodo() {
        if (gestoPermitido()) ui?.siATodo()
    }

    /** "Repetir acciones" (decision 851). */
    fun repetirAcciones() {
        if (gestoPermitido()) ui?.repetirAcciones()
    }

    fun puedeRepetir(): Boolean = ui?.puedeRepetir() == true

    fun repitiendo(): Boolean = ui?.repitiendo() == true

    /** "Resolverlo todo" (decision 274). */
    fun resolverTodo() {
        if (gestoPermitido()) ui?.resolverTodo()
    }

    /**
     * Elegir una carta desde la carta ampliada (lo que lleva encima, decision
     * 338).  Solo si el motor la sigue pidiendo: la ampliacion es una foto, y
     * si la eleccion ya acabo, el mismo toque en la mesa activaria la carta.
     */
    fun elegirCarta(id: Int) {
        if (ui?.esElegible(id) == true) tocarCarta(id)
    }

    /** La carta de tu mano bajo el dedo, o null al soltar.  Ver [AndroidMatchUI.preverPago]. */
    fun preverPago(id: Int?) {
        ui?.preverPago(id)
    }

    fun tocarCarta(id: Int) {
        if (!gestoPermitido()) return
        // El toque que cerraria una eleccion de "elige N" (descartar dos, y el
        // segundo ya descarta), con el ajuste puesto: se pregunta antes de
        // mandarlo (decision 301, `PickGuard` del escritorio).
        if (preguntaEleccion == null) {
            val pregunta = ui?.preguntaAntesDeElegir(id)
            if (pregunta != null) {
                preguntaEleccion = pregunta
                return
            }
        }
        // Te atacan y aun no se declaran bloqueadores: tocar tu criatura
        // activaria su habilidad, y casi seguro querias bloquear (decision 432,
        // `BlockIntent` del escritorio).
        if (preguntaBloquear == null) {
            val pregunta = ui?.preguntaBloquearOUsar(id)
            if (pregunta != null) {
                preguntaBloquear = pregunta
                return
            }
        }
        // El toque que activaria la habilidad de un permanente (el Looter que
        // se gira y roba), con el ajuste puesto: se pregunta antes de mandarlo
        // (decision 322, `ActivateGuard` del escritorio).
        if (preguntaActivar == null) {
            val pregunta = ui?.preguntaAntesDeActivar(id)
            if (pregunta != null) {
                preguntaActivar = pregunta
                return
            }
        }
        ui?.tocarCarta(id)
    }

    /**
     * "¿Activar Merfolk Looter?" a la vista (decision 322): la carta cuyo toque
     * se ha guardado y lo que hace esa habilidad.  Se pinta en
     * [forge.neo.android.ui.TableScreen].
     */
    data class PreguntaActivar(
        val cartaId: Int,
        val titulo: String,
        val texto: String,
        /** El boton de seguir: "Activar", o "Sí, hacerlo" desde la mano (decision 401). */
        val aceptar: String = "",
    )

    var preguntaActivar by mutableStateOf<PreguntaActivar?>(null)
        private set

    /** Desde la pregunta: si, manda el toque guardado. */
    fun confirmarActivar() {
        val p = preguntaActivar ?: return
        preguntaActivar = null
        if (gestoPermitido()) ui?.tocarCarta(p.cartaId)
    }

    /** Desde la pregunta: no, se suelta sin mandarlo. */
    fun cancelarActivar() {
        preguntaActivar = null
    }

    /**
     * "¿Bloquear con Devoted Druid?" a la vista (decision 432): te atacan,
     * tienes prioridad en el paso de atacantes y has tocado tu criatura.  Se
     * pinta en [forge.neo.android.ui.TableScreen].
     */
    data class PreguntaBloquear(val cartaId: Int, val titulo: String, val texto: String)

    var preguntaBloquear by mutableStateOf<PreguntaBloquear?>(null)
        private set

    /** "Bloquear": pasa y, al abrirse la declaracion, la pone a bloquear. */
    fun bloquearConElla() {
        val p = preguntaBloquear ?: return
        preguntaBloquear = null
        if (gestoPermitido()) ui?.bloquearAlDeclarar(p.cartaId, null)
    }

    /** "Usar sus habilidades": el toque de siempre. */
    fun usarSusHabilidades() {
        val p = preguntaBloquear ?: return
        preguntaBloquear = null
        if (gestoPermitido()) ui?.tocarCarta(p.cartaId)
    }

    /** Tocar fuera: ni una cosa ni otra. */
    fun olvidarBloquear() {
        preguntaBloquear = null
    }

    /**
     * Una criatura tuya soltada sobre un atacante ANTES de la declaracion
     * (decision 432): pasa y, al abrirse, bloquea a ese atacante.  Devuelve
     * false si no es ese momento (y entonces el arrastre no hace nada, como
     * antes).
     */
    /**
     * Un aura de la mano soltada sobre [destino]: si es una criatura, el
     * objetivo del aura se elige solo (decision 498).  Hay que llamarlo ANTES
     * de lanzarla.
     */
    fun armarAura(origen: Int, destino: forge.neo.android.ui.Arrastre.Blanco?) {
        if (!gestoPermitido()) return
        ui?.armarAura(origen, (destino as? forge.neo.android.ui.Arrastre.Blanco.Carta)?.id)
    }

    fun bloquearArrastrando(bloqueador: Int, atacante: Int): Boolean {
        if (!gestoPermitido()) return false
        return ui?.bloquearAlDeclarar(bloqueador, atacante) == true
    }

    /**
     * "¿Confirmar la eleccion?" a la vista (decision 301): la carta cuyo toque
     * se ha guardado, lo que pide el motor y lo que quedaria elegido.  Se pinta
     * en [forge.neo.android.ui.TableScreen].
     */
    data class PreguntaEleccion(val cartaId: Int, val titulo: String, val elegidas: String)

    var preguntaEleccion by mutableStateOf<PreguntaEleccion?>(null)
        private set

    /** Desde la pregunta: si, manda el toque guardado. */
    fun confirmarEleccion() {
        val p = preguntaEleccion ?: return
        preguntaEleccion = null
        if (gestoPermitido()) ui?.tocarCarta(p.cartaId)
    }

    /** Desde la pregunta: no, se suelta sin mandarlo. */
    fun cambiarEleccion() {
        preguntaEleccion = null
    }

    /** Si un toque en un jugador no puede ser una eleccion; null si no se sabe. */
    fun sinNadaQueElegir(): Boolean? = ui?.sinNadaQueElegir()

    /** Los rivales a los que se puede atacar ahora (decision 833). */
    fun rivalesAtacables(): List<Pair<Int, String>> = ui?.rivalesAtacables().orEmpty()

    /** El reparto del ataque de una pila entre rivales (decision 833). */
    fun repartirAtaque(reparto: List<Pair<Int, List<Int>>>, casa: Int) {
        if (gestoPermitido()) ui?.repartirAtaque(reparto, casa)
    }

    fun tocarJugador(id: Int) {
        if (gestoPermitido()) ui?.tocarJugador(id)
    }

    /**
     * GASTAR MANA FLOTANTE tocando su pastilla (itch.io, 28-09-2026: *"you
     * can't manually select the floating mana you want to use"*).  Es el
     * `setOnManaClicked` del escritorio.  Si no hay un pago en curso el motor
     * lo ignora; no hace falta mirarlo aqui.
     *
     * @param mascara la de [forge.neo.android.ui.Mana] (MagicColor; 0 = incoloro)
     */
    fun usarMana(mascara: Int) {
        if (gestoPermitido()) ui?.usarMana(mascara)
    }

    /** Si hay ordenes de disparos guardados.  Ver [AndroidMatchUI.olvidarOrdenes]. */
    fun hayOrdenesGuardados(): Boolean = ui?.ordenesGuardados == true

    fun olvidarOrdenes() {
        ui?.olvidarOrdenes()
    }

    /** Ver [AndroidMatchUI.releerAjustes]. */
    fun ajustesCambiados() {
        ui?.releerAjustes()
    }

    // ------------------------------------------------------------------
    // La pausa por lectura
    // ------------------------------------------------------------------

    /**
     * CUANTAS COSAS ESTA LEYENDO EL JUGADOR: la carta ampliada, la pila
     * abierta, el menu de la mesa, los ajustes.  Mientras sea mayor que cero,
     * el motor se para (ver `AndroidMatchUI.esperarMientrasLee`).
     *
     * Es un contador y no un booleano porque se solapan - ampliar una carta
     * desde la pila abierta - y cerrar la de arriba no puede reanudar la
     * partida con la otra todavia abierta.  Lo mueve [ParaLaPartidaMientrasSeVe]
     * al entrar y salir de la composicion, y lo lee el hilo del motor: por eso
     * es atomico y no un estado de Compose.
     */
    private val lectores = java.util.concurrent.atomic.AtomicInteger()

    fun empezarALeer() {
        lectores.incrementAndGet()
    }

    fun dejarDeLeer() {
        lectores.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    val jugadorLeyendo: Boolean get() = lectores.get() > 0

    // ------------------------------------------------------------------
    // Mirar una zona
    // ------------------------------------------------------------------
    //
    // Estas dos NO son gestos de partida y por eso no entran por el hilo de
    // ENTRADA: no le dicen nada al motor, solo cambian que se pinta.  Lo unico
    // que hacen es dejar dicho que zona interesa para que el proximo retrato la
    // traiga - y por eso mirar el cementerio no puede alterar una partida.

    /** @param zona el nombre del `ZoneType` del motor: "Graveyard", "Exile"... */
    fun abrirZona(jugador: Int, zona: String) {
        val tipo = runCatching { ZoneType.valueOf(zona) }.getOrNull() ?: return
        Tutorial.gesto(forge.neo.tutorial.Gesture.ZONE_OPEN)
        ui?.abrirZona(jugador, tipo)
    }

    fun cerrarZona() {
        ui?.cerrarZona()
    }

    /**
     * ALTERNAR UNA PARADA DE FASE, como los "stops" de Arena.
     *
     * Tampoco es un gesto de partida y por eso tampoco entra por el hilo de
     * ENTRADA: no le dice nada al motor ahora, cambia lo que el motor
     * CONTESTARA la proxima vez que pregunte `isUiSetToSkipPhase` - que lo hace
     * desde su propio hilo, al cambiar de fase.
     *
     * @param fase el nombre del `PhaseType`: "MAIN2", "COMBAT_DECLARE_BLOCKERS"...
     */
    fun alternarParada(fase: String) {
        Tutorial.gesto(forge.neo.tutorial.Gesture.PHASE_STOP)
        ui?.alternarParada(fase)
    }

    /** Lo que devuelve el dialogo de paradas: las de tu turno y las del rival (decision 155). */
    fun fijarParadas(mias: Set<String>, delRival: Set<String>) {
        Tutorial.gesto(forge.neo.tutorial.Gesture.PHASE_STOP)
        ui?.fijarParadas(mias, delRival)
    }

    /**
     * ABRIR O CERRAR EL REGISTRO DE LA PARTIDA.
     *
     * Tampoco le dice nada al motor: solo cambia si el proximo retrato trae las
     * lineas.  Por eso se puede mirar lo que ha pasado **en mitad del turno de
     * la IA** sin tocar la partida.
     */
    fun alternarRegistro() {
        Tutorial.gesto(forge.neo.tutorial.Gesture.LOG_OPEN)
        ui?.alternarRegistro()
    }

    /**
     * MIRAR LA MESA DE OTRO RIVAL.  Tampoco le dice nada al motor.
     *
     * @param id el `PlayerView.getId()` del rival, tal y como viene en el
     *   retrato.
     */
    fun verRival(id: Int) {
        ui?.verRival(id)
    }

    /**
     * El escape a mano de una zona que el MOTOR abrio (decision 28): solo
     * para el caso raro de una zona sin pareja de cierre.  Ver
     * `AndroidMatchUI.cerrarZonaDelMotor`.
     */
    fun cerrarZonaDelMotor() {
        ui?.cerrarZonaDelMotor()
    }

    /** "No me vuelvas a preguntar por esto", desde el cajon de la pila (decision 152). */
    fun recordarDePila(llave: String, que: String) {
        ui?.recordarDePila(llave, que)
    }

    /** La pestanya del visor cuando el motor abrio varias zonas (decision 151). */
    fun verZonaDelMotor(indice: Int) {
        ui?.verZonaDelMotor(indice)
    }

    /**
     * SALIR DE LA PARTIDA.
     *
     * No se corta por lo sano: se **concede** ([AndroidMatchUI.salir]).  Eso es
     * lo que libera al motor si estaba esperando una decision tuya y lo que
     * hace que salirse de un duelo cuente como derrota - que en la Aventura y
     * en Ascenso no es un detalle, es el modo entero.
     *
     * La mesa se limpia SIEMPRE, aunque cerrar falle.  Un jugador que ha dicho
     * "salir" y se queda mirando la misma pantalla no vuelve a pulsar: cree que
     * la aplicacion se ha colgado.
     */

    /** Si se puede rendir solo esta partida del partido (decision 618). */
    fun puedeRendirPartida(): Boolean = ui?.puedeRendirPartida() ?: false

    /** Rinde solo esta partida y sigue el partido (decision 618). */
    fun rendirPartida() {
        ui?.rendirPartida()
    }

    /** La siguiente partida del mismo partido (decision 313). Ver [AndroidMatchUI.siguientePartida]. */
    fun siguientePartida() {
        ui?.siguientePartida()
    }

    fun abandonar() {
        val m = partida
        val u = ui
        partida = null
        // Una pregunta abierta al abandonar tiene un hilo del motor esperando
        // detras.  Si se borra la pantalla sin contestarla, ese hilo se queda
        // parado para siempre con la partida entera colgando de el - y el
        // sintoma seria "la aplicacion va bien pero no se puede empezar otra".
        responder(Respuesta.Cancelada)
        ui = null
        mesa = TableSnapshot()
        aviso = null
        caidoConEnPie = null

        if (u != null) {
            // En el hilo de ENTRADA: conceder toca el motor y puede bloquearse.
            NeoThreads.onInput { runCatching { u.salir() } }
        }

        // EL VIGILANTE, y hace falta de verdad.
        //
        // Salir se le PIDE al motor, y eso da por hecho que el motor sigue
        // vivo.  Puede no estarlo: si la IA revienta se lleva el hilo de la
        // partida por delante, y entonces no hay concesion que valga - la
        // pantalla se quedaria cerrada sobre una mesa muerta.  Es el mismo
        // vigilante que el escritorio tiene documentado con su caso real.
        //
        // Si a los 6 s el match sigue vivo, se corta por lo bruto.  La partida
        // se pierde igual - ya estaba perdida - pero se sale.
        if (m != null) {
            reloj.schedule({
                NeoThreads.onEngine {
                    runCatching { m.endCurrentGame() }
                        .onFailure { Log.w(TAG, "el motor no ha cerrado la partida", it) }
                }
            }, 6, TimeUnit.SECONDS)
        }
    }
}
