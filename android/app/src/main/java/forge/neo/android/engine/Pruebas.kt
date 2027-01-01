package forge.neo.android.engine

import android.content.Intent
import android.util.Log

/**
 * GANCHOS DE PRUEBA, y **solo de prueba**.  Ver DECISIONES 34.
 *
 * El escritorio los tiene como propiedades de sistema (`-Dneo.quest.tinyRival`)
 * porque alli se arranca desde una linea de comandos.  En Android no hay `-D`,
 * asi que entran por **extras del intent**:
 *
 * ```
 * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity \
 *     --ez neo.tinyRival true
 * ```
 *
 * ## Por que existen
 *
 * Sin ellos, comprobar el camino de la VICTORIA de un duelo de la Aventura -
 * cobrar, subir de nivel, el sobre de premio, la pantalla del botin - cuesta
 * jugar una partida entera a mano por cada intento.  Y ese camino es
 * precisamente el que importa: es donde vive todo lo que puede fallar en
 * silencio.
 *
 * ## Y por que no se pueden encender sin querer
 *
 * Vienen apagados, no hay ni un boton que los encienda y el unico camino es un
 * `adb` explicito.  Ademas se dejan dichos en el registro **cada vez que
 * actuan**: una partida que se comporta raro tiene que poder explicarse
 * mirando el log, no adivinando.
 */
object Pruebas {

    private const val TAG = "NeoPruebas"

    /**
     * EL RIVAL JUEGA EN MINIMO, para que la partida acabe en un par de minutos.
     *
     * Cada modo lo consigue por donde le sale mas barato **sin tocar nada
     * compartido**:
     *
     * - **Aventura**: el rival juega con 12 cartas y pierde por quedarse sin
     *   biblioteca.  El recorte lo hace `NeoQuest.tinyCopyOf`, del escritorio,
     *   que ademas pone **las tierras delante** a proposito - recortar por
     *   orden dejaba a veces un rival con amenazas de verdad que ganaba la
     *   partida, y entonces el camino que se venia a probar no se recorria.
     * - **Ascenso**: el rival empieza con **1 vida**, que es un `setStartingLife`
     *   sobre SU asiento.  Ahi no se le puede recortar el mazo: el `Deck` del
     *   plan es el preconstruido de verdad, compartido con el pozo de rivales,
     *   y mutarlo dejaria ese mazo roto para el resto de la sesion.
     * - **Todo lo que arranca por `MatchLauncher`** (formatos del menu,
     *   limitado): las IAs empiezan con **1 vida**, por lo mismo que Ascenso.
     *   Es lo que hace comprobable el marcador de un sellado sin jugar siete
     *   partidas enteras.
     *
     * En los dos casos el objetivo es el mismo: llegar rapido al **camino de
     * la victoria**, que es donde vive todo lo que puede fallar en silencio.
     */
    @Volatile
    var rivalMinimo: Boolean = false
        private set

    /**
     * ⚠️ **EL COMBATE DE UN NODO DE ASCENSO SE DA POR GANADO SIN JUGARLO.**
     *
     * Es el gancho mas agresivo que hay aqui y existe por una razon concreta:
     * el bucle de Ascenso son **doce nodos por acto y tres actos**, y lo que
     * hay que comprobar de el no es la partida - que es la misma mesa que ya
     * funciona - sino todo lo que va **entre** partidas: el premio, el
     * descanso, la tienda, el evento, el salto de acto, el resumen y los
     * desbloqueos.  Con la partida de por medio, recorrer eso una sola vez son
     * horas.
     *
     * No toca ni una regla: `AscentMatch` devuelve el mismo `Resultado` que
     * devolveria una victoria de verdad, con la vida intacta.  Y **grita en el
     * registro cada vez**, para que una sesion de pruebas no se confunda nunca
     * con una partida.
     */
    @Volatile
    var saltarCombate: Boolean = false
        private set

    /**
     * LA SONDA DEL GENERADOR SEMBRADO (decision 546): al entrar en Ascenso,
     * genera los mazos de `AscentDeckgenProbe` con esa semilla y deja su huella
     * en el registro, para compararla con la del escritorio
     * (`run.cmd deckgenseed --seed=N`).  `--el neo.deckgenProbe 20261028`.
     */
    @Volatile
    var sondaDeckgen: Long = 0L
        private set

    /**
     * LA SONDA DE ROGUE COMMANDER (decision 717): al llegar al menu, la logica
     * del modo entera sin pantallas (`RogueProbe`).  `--ez neo.rogueProbe true`.
     */
    @Volatile
    var sondaRogue: Boolean = false

    /**
     * El nombre del plano activo en la mesa (decision 803), para probar uno largo
     * sin esperar a que salga.  `--es neo.nombrePlano "Undercity Reaches"`.
     */
    @Volatile
    var nombreDePlano: String? = null

    /** Entrar en Rogue Commander al llegar al menu (decision 718): aun no tiene casilla. `--ez neo.rogue true`. */
    @Volatile
    var abrirRogue: Boolean = false

    /**
     * Rogue Commander (decision 719): al llegar al mapa, entrar YA en un nodo de
     * ese tipo, con la logica de verdad (`RogueBridge.probarAlLlegarAlMapa`):
     * `bazar`, `cofre`, `santuario`, `evento`, `dado` (solo su dialogo), `perder` (tu empiezas a 0) o
     * `jefe` (el ultimo nodo, con el jefe a 0: ganar la run).  `--es neo.rogueMock bazar`.
     */
    @Volatile
    var rogueMock: String? = null

    /** Planar Conquest (decision 870): su logica entera sin pantallas (`ConquestProbe`). `--ez neo.conquestProbe true`. */
    @Volatile
    var sondaConquest: Boolean = false

    /** La casilla de Commander del draft y del sellado, ya puesta (decision 913). `--ez neo.limitadoCommander true`. */
    @Volatile
    var limitadoCommander: Boolean = false

    /** Lo que sale ya pegado en «Con un codigo» del draft (decision 911). `--es neo.draftCodigo DRF-...`. */
    @Volatile
    var codigoDeDraft: String? = null

    /**
     * Draftear entero cada codigo (separados por comas) y dejar todos los sobres y los mazos de los
     * rivales en `files/draftseed.txt` (decision 911): comparado con `run.cmd draftseedprint`, dice
     * si el movil abre lo mismo que el PC.  `--es neo.draftCodigos "a,b"`.
     */
    @Volatile
    var codigosDeDraft: String? = null

    /** «Buscar actualizaciones» hace como si itch.io tuviera esta (decision 915). `--es neo.versionEnItch 1.0.99`. */
    @Volatile
    var versionEnItch: String? = null

    /** Entrar en la Liga al llegar al menu.  `--ez neo.liga true`. */
    @Volatile
    var abrirLiga: Boolean = false

    /**
     * Entrar con la liga de muestra del PC (`LeagueMock`): "home", o "end" para verla
     * acabada; `end:3` = tres temporadas jugadas.  `--es neo.ligaMock end:3`.
     */
    @Volatile
    var ligaMock: String? = null

    /** Entrar en L.U.T.E. al llegar al menu.  `--ez neo.lute true`. */
    @Volatile
    var abrirLute: Boolean = false

    /**
     * Entrar en L.U.T.E. con un torneo de muestra (`LuteMock`): que, estilo, jugadores y
     * formato.  `--es neo.luteMock "ante:ANTE:8:SWISS"`; que = room, round2, ante, over.
     */
    @Volatile
    var luteMock: String? = null

    /** Entrar en Planar Conquest al llegar al menu.  `--ez neo.conquest true`. */
    @Volatile
    var abrirConquest: Boolean = false

    /**
     * Entrar con una conquista de prueba ("neo mock", cinco batallas ganadas) y,
     * encima, `rueda:SHARDS` (o BOOSTER, CHAOS...), `region`, `caos` o `mapa`.
     * `--es neo.conquestMock rueda:DOUBLE_BOOSTER`.
     */
    @Volatile
    var conquestMock: String? = null

    /**
     * LA AUTOPRUEBA DEL MODO AVENTURA, o null si no se ha pedido.
     *
     * Vale `"duelo"`, `"editor"` o `"matar-render"` (revienta el hilo de render
     * a proposito, para ver que la Aventura se cierra en vez de congelarse).  Existe porque llegar a un combate de la
     * Aventura jugando son **diez minutos**: crear el mundo, salir de la cueva
     * del tutorial, cruzar el mapa y encontrar un enemigo.  Y lo que hay que
     * comprobar ahi no es el paseo, sino lo de debajo: **las dos librerias
     * graficas a la vez, el cambio de plataforma y la vuelta**, que es donde
     * esta todo el riesgo (las notas de diseño, secciones 3.1 y 10).
     *
     * Con esto, abrir la aplicacion ya entra sola en la Aventura y lanza lo
     * que se le pida en cuanto el mapa esta cargado:
     *
     * ```
     * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity      *     --es neo.aventura.autoprueba duelo
     * ```
     *
     * `duelo3` es el mismo duelo AL MEJOR DE TRES contra un rival de 7 cartas,
     * que pierde al robar: llega en un par de turnos al final de la primera
     * partida, que es donde se ve "Siguiente partida" (decision 313).
     *
     * ⚠️ El duelo de la autoprueba **no pasa por `DuelScene`**: monta su propio
     * `HostedMatch` con dos mazos al azar.  O sea que comprueba el camino, no
     * la copia sombra - eso solo lo prueba un combate de verdad en el mapa.
     */
    @Volatile
    var autopruebaAventura: String? = null
        private set

    /**
     * CREDITOS DE REGALO EN LA QUEST, una sola vez, al abrir la tienda
     * (decision 287).  Es el `-Dneo.quest.demoCredits` del escritorio: un mazo
     * de Commander cuesta miles, y sin esto su compra - la pregunta de antes,
     * el cobro, el mazo en tu lista - no se puede recorrer sin ganar antes una
     * docena de duelos.
     *
     * ```
     * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity --ei neo.questCredits 10000
     * ```
     */
    @Volatile
    private var creditosQuest: Int = 0

    /**
     * EL BOTIN DE LA QUEST SIN JUGAR, una sola vez, al entrar en la Quest
     * (decision 294).  La pantalla de "Has ganado" solo salia ganando un duelo,
     * asi que la de pie se reviso leyendo el codigo (decision 281) y se escapo:
     * en un movil de pie las cartas quedaban en una columna de 60 dp.  Con esto
     * sale con un premio de muestra (`QuestMatch.botinDeMuestra`); al volver al
     * cuartel no queda nada de el.
     *
     * ```
     * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity --ez neo.questReward true
     * ```
     */
    @Volatile
    private var botinQuest: Boolean = false

    /**
     * LA COLECCION CON UNA BUSQUEDA PUESTA (decision 397), al entrar en el
     * cuartel de una Quest, una vez:
     *
     * ```
     * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity --es neo.questCollection "flying vigilance"
     * ```
     */
    @Volatile
    private var coleccionQuest: String? = null

    fun tomarColeccionQuest(): String? {
        val c = coleccionQuest
        coleccionQuest = null
        return c
    }

    /** Si toca ensenyar el botin de muestra, y se gasta: solo una vez. */
    fun tomarBotinQuest(): Boolean {
        val b = botinQuest
        botinQuest = false
        if (b) Log.w(TAG, "GANCHO DE PRUEBA: botin de muestra de la Quest, sin duelo")
        return b
    }

    /**
     * UNOS DADOS DE MUESTRA SOBRE LA MESA, una vez por partida, a los cuatro
     * segundos de abrirla (decision 300).  Es el `--dice-test` del escritorio:
     * "caras:resultado,resultado".  Pinta los dados sin que el motor tire; el
     * camino del motor lo comprueba el escritorio con Chaos Dragon.
     *
     * ```
     * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity --es neo.diceTest 20:20,1,13
     * ```
     */
    @Volatile
    var dadosDePrueba: String? = null
        private set

    /** Ver `EscenaEntradaComandante` (decision 413). */
    @Volatile
    var entradaDePrueba: Boolean = false
        private set

    /** La firma de la entrada de prueba (decision 422): `--es neo.entrada.firma BLACK_FEATHERS`. */
    @Volatile
    var firmaDePrueba: forge.neo.match.CommanderSignature = forge.neo.match.CommanderSignature.NONE
        private set

    /** La entrada se queda quieta en ese instante, para capturarla: `--ef neo.entrada.congelar 0.5`. */
    @Volatile
    var entradaCongelada: Float = Float.MAX_VALUE
        private set

    /** Lo mismo con un hechizo famoso: `--ef neo.hechizo.congelar 0.5`. */
    @Volatile
    var hechizoCongelado: Float = Float.MAX_VALUE
        private set

    /** Y con los destellos y las cartas que se van: `--ef neo.destellos.congelar 0.2`. */
    @Volatile
    var destelloCongelado: Float = Float.MAX_VALUE
        private set

    /** Un hechizo famoso cada 3 s: `--es neo.hechizo WRATH_OF_GOD` (decision 844). */
    @Volatile
    var hechizoDePrueba: forge.neo.match.SpellSignature = forge.neo.match.SpellSignature.NONE
        private set

    /** Las criaturas de los rivales se van, cada una de una forma, cada 2 s: `--ez neo.salidas true`. */
    @Volatile
    var salidasDePrueba: Boolean = false
        private set

    /** Ver `DestellosDeMesa` (decision 412). */
    @Volatile
    var destellosDePrueba: Boolean = false
        private set

    /**
     * El banquillo del al mejor de 3 (decision 431) sin jugar una partida entera:
     * a los 4 s de empezar, se abre con tu mazo como lo abriria el motor entre
     * partida y partida.  `--ez neo.banquillo true`.
     */
    @Volatile
    var banquilloDePrueba: Boolean = false
        private set

    /**
     * A los 3 s de empezar, la partida suelta pasa a ser la de este fichero (el formato de estado de Forge),
     * en `files/`: `--es neo.mesa cuatro.txt`.  Pide el modo desarrollador encendido (decision 929).
     */
    @Volatile
    var mesaPreparada: String? = null
        private set

    /**
     * Cualquier nodo del mapa de Ascenso es ESTE evento (decision 908):
     * `--es neo.evento horde`.  No mira si le toca salir.
     */
    @Volatile
    var eventoDePrueba: String? = null
        private set

    /** El numero del dano sobre la mesa cada 0,8 s (decision 424): `--ez neo.danyo true`. */
    @Volatile
    var danoDePrueba: Boolean = false
        private set

    /** Ver `MainActivity.aPantallaCompleta` (decision 410): "mostrar" o "tercas". */
    @Volatile
    var barrasDePrueba: String? = null
        private set

    /** Los creditos de regalo, si quedan, y se gastan: solo se dan una vez. */
    fun tomarCreditosQuest(): Int {
        val n = creditosQuest
        creditosQuest = 0
        if (n > 0) Log.w(TAG, "GANCHO DE PRUEBA: $n creditos de regalo en la Quest")
        return n
    }

    /**
     * Lee los ganchos del intent con el que se abrio la aplicacion.
     *
     * ⚠️ **SOLO EN UNA COMPILACION DE DEPURACION** (24-09-2026, para publicar).
     * `MainActivity` es exportada - tiene que serlo, es la del lanzador -, asi
     * que cualquier otra aplicacion del movil podria abrirla con estos extras y
     * dar por ganados los combates de Ascenso.  En el APK publicado
     * (`assembleRelease`, no depurable) esto no lee nada.
     */
    fun leerDe(intent: Intent?, depurable: Boolean) {
        if (!depurable) return
        val extras = intent?.extras ?: return
        if (extras.containsKey("neo.tinyRival")) {
            rivalMinimo = extras.getBoolean("neo.tinyRival", false)
        }
        if (extras.containsKey("neo.deckgenProbe")) {
            sondaDeckgen = extras.getLong("neo.deckgenProbe", 0L)
        }
        if (extras.containsKey("neo.rogueMock")) {
            rogueMock = extras.getString("neo.rogueMock")
        }
        if (extras.containsKey("neo.conquestMock")) {
            conquestMock = extras.getString("neo.conquestMock")
        }
        if (extras.containsKey("neo.ligaMock")) {
            ligaMock = extras.getString("neo.ligaMock")
        }
        if (extras.containsKey("neo.luteMock")) {
            luteMock = extras.getString("neo.luteMock")
        }
        if (extras.containsKey("neo.lute")) {
            abrirLute = extras.getBoolean("neo.lute", false)
        }
        if (extras.containsKey("neo.limitadoCommander")) {
            limitadoCommander = extras.getBoolean("neo.limitadoCommander", false)
        }
        if (extras.containsKey("neo.draftCodigo")) {
            codigoDeDraft = extras.getString("neo.draftCodigo")
        }
        if (extras.containsKey("neo.draftCodigos")) {
            codigosDeDraft = extras.getString("neo.draftCodigos")
        }
        if (extras.containsKey("neo.versionEnItch")) {
            versionEnItch = extras.getString("neo.versionEnItch")
        }
        if (extras.containsKey("neo.liga")) {
            abrirLiga = extras.getBoolean("neo.liga", false)
        }
        if (extras.containsKey("neo.conquest")) {
            abrirConquest = extras.getBoolean("neo.conquest", false)
        }
        if (extras.containsKey("neo.conquestProbe")) {
            sondaConquest = extras.getBoolean("neo.conquestProbe", false)
        }
        if (extras.containsKey("neo.rogue")) {
            abrirRogue = extras.getBoolean("neo.rogue", false)
        }
        if (extras.containsKey("neo.nombrePlano")) {
            nombreDePlano = extras.getString("neo.nombrePlano")
        }
        if (extras.containsKey("neo.rogueProbe")) {
            sondaRogue = extras.getBoolean("neo.rogueProbe", false)
        }
        // Decision 842: cuanto tarda cada prioridad.  `--ez neo.trazaPago true`
        // escribe "[pago]" en el registro (`TapPreview` y el barrido del motor);
        // `--el neo.topePago 60000` quita el tope, para comparar.  Se leen una
        // vez: tienen que ir en el arranque.
        // --es neo.tokenArt "w_1_1_soldier|MSH|3": el arte de esa ficha sin tocar el mazo (TokenArt.playIn).
        extras.getString("neo.tokenArt")?.let { System.setProperty("neo.tokenArt", it) }
        if (extras.getBoolean("neo.trazaPago", false)) {
            System.setProperty("neo.tap.trace", "true")
        }
        if (extras.containsKey("neo.topePago")) {
            System.setProperty("neo.tap.budgetMs", extras.getLong("neo.topePago", 300L).toString())
        }
        if (extras.containsKey("neo.skipFights")) {
            saltarCombate = extras.getBoolean("neo.skipFights", false)
        }
        if (rivalMinimo) {
            Log.w(TAG, "GANCHO DE PRUEBA: el rival jugara en minimo")
        }
        if (saltarCombate) {
            Log.w(TAG, "GANCHO DE PRUEBA: los combates de Ascenso se dan por ganados SIN jugarlos")
        }
        if (extras.containsKey("neo.questCredits")) {
            creditosQuest = extras.getInt("neo.questCredits", 0)
        }
        if (extras.containsKey("neo.questCollection")) {
            coleccionQuest = extras.getString("neo.questCollection") ?: ""
        }
        if (extras.containsKey("neo.questReward")) {
            botinQuest = extras.getBoolean("neo.questReward", false)
        }
        if (extras.containsKey("neo.diceTest")) {
            dadosDePrueba = extras.getString("neo.diceTest")
            Log.w(TAG, "GANCHO DE PRUEBA: dados de muestra '" + dadosDePrueba + "' al abrir la mesa")
        }
        // Decision 326: el dialogo del fallo sin esperar a uno de verdad.
        // `--es neo.falloDePrueba aventura` (o `partida`).
        // `cierre` (decision 776): un fallo DE VERDAD en el hilo principal 3 s
        // despues de arrancar el motor, que cierra la aplicacion; al volver a
        // abrirla sale el dialogo.
        if (extras.getString("neo.falloDePrueba") == "cierre") {
            Log.w(TAG, "GANCHO DE PRUEBA: la aplicacion se cierra por un fallo al arrancar el motor")
            val principal = android.os.Handler(android.os.Looper.getMainLooper())
            val cerrar = object : Runnable {
                override fun run() {
                    if (!EngineBoot.listo()) {
                        principal.postDelayed(this, 1000)
                        return
                    }
                    principal.postDelayed({ throw IllegalStateException("prueba de cierre (decision 776)") }, 3000)
                }
            }
            principal.post(cerrar)
        } else if (extras.containsKey("neo.falloDePrueba")) {
            val donde = if (extras.getString("neo.falloDePrueba") == "partida") {
                RegistroDeFallos.Donde.PARTIDA
            } else RegistroDeFallos.Donde.AVENTURA
            Log.w(TAG, "GANCHO DE PRUEBA: fallo de muestra en " + donde)
            RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(donde,
                "OutOfMemoryError: Failed to allocate a 16777232 byte allocation with 4194304 free bytes and 9MB until OOM (prueba)"))
        }
        // Decision 410: las barras del sistema que vuelven.  `--es neo.barras
        // mostrar` las saca a los 8 s (tienen que volver a esconderse solas);
        // `tercas` ademas no deja esconderlas (los menus se meten dentro).
        if (extras.containsKey("neo.barras")) {
            barrasDePrueba = extras.getString("neo.barras")
            Log.w(TAG, "GANCHO DE PRUEBA: barras del sistema '" + barrasDePrueba + "' a los 8 s")
        }
        // Decision 412: una tanda de destellos cada 0,8 s sobre lo que haya en
        // la mesa (`--ez neo.destellos true`), para capturarlos sin partida.
        // Decision 413: la entrada de comandante con tu primera criatura de la
        // mesa, cada 2,5 s (`--ez neo.entrada true`).
        if (extras.containsKey("neo.entrada")) {
            entradaDePrueba = extras.getBoolean("neo.entrada", false)
            Log.w(TAG, "GANCHO DE PRUEBA: entrada de comandante cada 2,5 s")
        }
        if (extras.containsKey("neo.entrada.firma")) {
            firmaDePrueba = runCatching {
                forge.neo.match.CommanderSignature.valueOf(extras.getString("neo.entrada.firma").orEmpty())
            }.getOrDefault(forge.neo.match.CommanderSignature.NONE)
            Log.w(TAG, "GANCHO DE PRUEBA: firma de la entrada " + firmaDePrueba)
        }
        if (extras.containsKey("neo.entrada.congelar")) {
            entradaCongelada = extras.getFloat("neo.entrada.congelar", Float.MAX_VALUE)
            Log.w(TAG, "GANCHO DE PRUEBA: la entrada se congela a los " + entradaCongelada + " s")
        }
        if (extras.containsKey("neo.hechizo.congelar")) hechizoCongelado = extras.getFloat("neo.hechizo.congelar", Float.MAX_VALUE)
        if (extras.containsKey("neo.destellos.congelar")) destelloCongelado = extras.getFloat("neo.destellos.congelar", Float.MAX_VALUE)
        if (extras.containsKey("neo.hechizo")) {
            hechizoDePrueba = runCatching {
                forge.neo.match.SpellSignature.valueOf(extras.getString("neo.hechizo").orEmpty())
            }.getOrDefault(forge.neo.match.SpellSignature.NONE)
            Log.w(TAG, "GANCHO DE PRUEBA: hechizo " + hechizoDePrueba + " cada 3 s")
        }
        if (extras.containsKey("neo.salidas")) {
            salidasDePrueba = extras.getBoolean("neo.salidas", false)
            Log.w(TAG, "GANCHO DE PRUEBA: las criaturas de los rivales se van cada 2 s")
        }
        if (extras.containsKey("neo.banquillo")) {
            banquilloDePrueba = extras.getBoolean("neo.banquillo", false)
        }
        if (extras.containsKey("neo.mesa")) {
            mesaPreparada = extras.getString("neo.mesa")?.ifBlank { null }
        }
        if (extras.containsKey("neo.evento")) {
            eventoDePrueba = extras.getString("neo.evento")?.ifBlank { null }
            // Con el rival en minimo, la Horda del evento se rinde en su primer turno.
            if (rivalMinimo) {
                System.setProperty("neo.ascent.hordeCards", "0")
                System.setProperty("neo.ascent.hordeTurns", "1")
            }
        }
        if (extras.containsKey("neo.danyo")) {
            danoDePrueba = extras.getBoolean("neo.danyo", false)
            Log.w(TAG, "GANCHO DE PRUEBA: numeros de dano sobre la mesa cada 0,8 s")
        }
        if (extras.containsKey("neo.destellos")) {
            destellosDePrueba = extras.getBoolean("neo.destellos", false)
            Log.w(TAG, "GANCHO DE PRUEBA: destellos sobre la mesa cada 0,8 s")
        }
        if (extras.containsKey("neo.aventura.autoprueba")) {
            autopruebaAventura = extras.getString("neo.aventura.autoprueba")
            Log.w(TAG, "GANCHO DE PRUEBA: autoprueba de la Aventura '" + autopruebaAventura +
                "'; se entrara solo en el modo")
        }
    }
}
