package forge.neo.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * EL FICHERO DE AJUSTES, ENVUELTO.
 *
 * `forge.neo.NeoSettings` es Java puro del escritorio y se referencia tal cual
 * (regla 2.2): **el mismo `neo.properties`, las mismas claves**, asi que un
 * fichero copiado de un sitio a otro se entiende en los dos.
 *
 * Esto de aqui es solo la envoltura, y existe por dos motivos concretos:
 *
 * 1. **Nada de `forge.*` puede reventar la interfaz.** `NeoSettings` parece
 *    inocente - es un `.properties` nuestro - pero para saber DONDE vive ese
 *    fichero llama a `ForgeConstants`, que no existe hasta que el motor ha
 *    arrancado.  Cada lectura va envuelta en `runCatching` y con un valor de
 *    respaldo: una pantalla de ajustes no puede tirar la aplicacion.
 * 2. **Guardar es siempre inmediato.**  El escritorio tiene un boton de guardar
 *    en algun sitio; aqui no hay ninguno, asi que cada cambio se escribe en el
 *    acto.  Si la aplicacion se cierra por el camino, lo que acabas de tocar
 *    sigue ahi.
 *
 * Las claves se repiten aqui como constantes en vez de importarse una a una
 * para que esta capa no dependa del nombre del campo Java, solo de su valor -
 * que es lo que de verdad viaja al fichero y lo que no puede cambiar sin
 * romper los ajustes de todo el mundo.
 */
object Ajustes {

    const val SMART_PASS = "smartPass"
    const val SMART_PASS_LEVEL = "smartPassLevel"
    const val AUTO_MANA = "autoMana"
    const val AI_TIMEOUT = "aiTimeout"
    const val AI_READING_SECONDS = "androidAiReadingSeconds"
    const val AI_CHEAT_SHUFFLE = "aiCheatShuffle"
    const val MULLIGAN_RULE = "mulliganRule"
    const val TOKEN_LIMIT = "tokenLimit"
    const val UNDO_HISTORY = "undoHistory"
    const val AI_LOOKAHEAD = "aiLookahead"
    const val STACK_CARDS = "stackCards"

    /**
     * En vertical, las filas de la mesa sin solapar y que se desplazan cuando no
     * caben (decision 417).  Encendido de fabrica; apagado, se solapan como antes.
     */
    const val MESA_FILAS_DESPLAZABLES = "portraitScrollRows"

    /**
     * En vertical, las cartas como en el Forge de movil (decision 551): filas
     * del mismo tamanyo que se desplazan, la mano como una fila mas, y lo demas
     * en bandas fijas que no tapan cartas.  Apagado de fabrica.
     */
    const val MESA_VERTICAL_FORGE = "androidPortraitForgeRows"

    /**
     * Lo mismo con la mesa en HORIZONTAL (decision 766): las filas de Forge que
     * se desplazan en vez de la mesa que encoge las cartas.  Apagado de fabrica.
     */
    const val MESA_HORIZONTAL_FORGE = "androidLandscapeForgeRows"

    /**
     * Lo grandes que salen las cartas en la mesa (decision 929; Benzmerc, 30-12-2026):
     * 0 normal, 1 pequenyas, 2 mini.  Ver [TamanoDeMesa].
     */
    const val MESA_TAMANO = "androidTableCardSize"

    /**
     * Con esas filas, los botones a la IZQUIERDA, para quien juega el movil con
     * la mano izquierda (decision 562).  Apagado de fabrica.
     */
    const val MESA_ZURDOS = "androidPortraitLeftHanded"

    /**
     * Con esas filas, OK a la izquierda y Cancelar a la derecha (decision 581,
     * Discord: *"swap the positions of the Confirm and Cancel buttons in the
     * original Forge layout"*).  Apagado de fabrica.
     */
    const val MESA_BOTONES_CAMBIADOS = "androidPortraitSwapButtons"

    /**
     * LA CARTA AMPLIADA (decision 178): cerrarla tocando cualquier hueco, y
     * darle a la carta casi toda la pantalla.  Pedido en itch.io el 29-09-2026;
     * los dos encendidos de fabrica y con interruptor, para quien prefiera lo
     * de antes (solo el boton Cerrar, y la carta al 40 % del ancho).
     */
    const val ZOOM_TAP_CLOSES = "zoomTapCloses"

    /**
     * LA MANO CON SU FILA ENTERA (decision 380): en vertical y en un movil
     * estrecho, tu chapa sube a una linea propia y la mano se queda con todo el
     * ancho, como en Forge.  Apagado de fabrica: la mesa pierde una linea.
     */
    const val HAND_FULL_ROW = "androidHandFullRow"
    /** Decision 544: la mano se recoge sola si no hay nada que jugar (apagado). */
    const val MANO_SE_RECOGE = "androidHandAutoCollapse"
    /**
     * Decision 758 (Discord): deslizar el dedo por la mano HOJEA las cartas
     * (encendido, lo de siempre).  Apagado, se coge la carta que habia bajo el
     * dedo al pulsar y se lleva en cualquier direccion, sin cambiar de carta.
     */
    const val MANO_HOJEAR = "androidHandBrowse"
    /** Decision 941 (Discord): cuanto crece la carta de la mano bajo el dedo, en %. */
    const val MANO_PREVIA = "androidHandPreview"

    /**
     * La mano en abanico (cartas inclinadas) o recta (decision 891).  Encendido
     * de fabrica, como `handFan` en el escritorio.
     */
    const val MANO_ABANICO = "androidHandFan"

    /**
     * "Auto giraria: Llanura · Isla", tambien en texto encima de la carta bajo
     * el dedo (decision 734).  Apagado de fabrica: es lo que quedo con la
     * decision 712, que lo pidio asi otro jugador.
     */
    const val PAGO_EN_TEXTO = "androidAutoTapLine"
    /** Decision 593: el borde dorado de la carta recien robada (encendido). */
    const val BRILLO_ROBADA = "androidDrawGlow"
    /** Decision 676: cada carta, un elemento de TalkBack con sus acciones (apagado). */
    const val LECTOR_DE_PANTALLA = "androidScreenReader"
    const val ZOOM_BIG_CARD = "zoomBigCard"

    /**
     * LA CARTA AMPLIADA EN CARRUSEL (decision 341), como el Forge de movil: la
     * carta en medio y las de antes y despues asomando a los lados, sin el
     * panel de texto (que sigue a un boton).  Encendido de fabrica; apagado,
     * la carta con su panel al lado, como antes.
     */
    const val ZOOM_CARRUSEL = "zoomCarousel"

    /**
     * Si la carta ampliada se abre en el carrusel o con su texto: el ultimo que
     * se uso (decision 361, Discord: *"remember what our last mode is"*).
     */
    const val ZOOM_VER_TEXTO = "zoomShowText"
    /**
     * Y si se dejo la carta a toda la pantalla (mantener pulsado en el
     * carrusel): la proxima vez se abre asi (decision 437, Discord: *"if we
     * last used full enlarge, then next time is full enlarge until we change
     * it"*).
     */
    const val ZOOM_COMPLETA = "zoomFull"

    /**
     * El carrusel con inercia (decision 441): un deslizamiento rapido sigue
     * pasando cartas y se frena.  Apagado de fabrica: el que no lo quiere sigue
     * pasando una por deslizamiento.
     */
    const val ZOOM_INERCIA = "zoomInertia"

    /**
     * Si lo que se dice en el chat de una partida en red sale unos segundos
     * encima de la mesa (decision 319).  Encendido de fabrica; quien quiera
     * jugar sin que le salten mensajes lo apaga, y le queda el numero del
     * boton «Chat».  Que alguien se ha caido sale SIEMPRE: eso es de la partida.
     */
    const val CHAT_POPUP = "chatPopup"

    /**
     * Atras en el menu principal pregunta "¿Salir de Neo Forge?" y Salir cierra
     * del todo (decision 332).  APAGADO de fabrica (decision 346, Ana): con
     * miles de jugadores, un cambio en lo que hace Atras se activa quien lo
     * quiera.  Apagado, Atras hace lo de Android de siempre.
     */
    const val EXIT_ON_BACK = "exitOnBack"

    /**
     * Si el panel de tierras se abre SOLO al pagar a mano (decision 258).
     * Encendido de fabrica, que es lo de siempre; hay quien prefiere tocar las
     * tierras en la mesa, que ya funcionaba, sin que el panel la tape.
     */
    const val LAND_PANEL_ON_PAY = "landPanelOnPay"

    /**
     * LA ESQUINA DE AMPLIAR DE LA MANO (decision 182): 0 apagada, 1 arriba a
     * la izquierda, 2 arriba a la derecha; y desde la 192, 3 y 4 el centro del
     * lado izquierdo y del derecho (plegables y tablets).  Ver `LupaDeMano`.
     */
    const val LUPA_DE_MANO = "handZoomCorner"

    /**
     * LOS RIVALES A LA VEZ, EN CUADRICULA (decisiones 489 y 490): apagado de
     * fabrica (pestanyas).  Clave propia: la del escritorio (`allBoards`) es
     * otra cosa, y la de antes (`androidAllBoards`, con filas) ya no se lee.
     */
    const val MESAS_RIVALES = "androidAllBoardsGrid"

    /**
     * CUANDO SE VE ESA ZONA (decision 192): 0 siempre, 1 solo al acercar la
     * carta, 2 nunca (sigue funcionando, y se ilumina con la carta encima).
     */
    const val LUPA_AVISO = "handZoomHint"

    /**
     * LA ORIENTACION DE LA MESA (decision 193): 0 horizontal (de fabrica), 1
     * seguir el giro del movil, 2 vertical.  Solo mientras hay una mesa en
     * pantalla; ver `OrientacionDeMesa`.
     */
    const val ORIENTACION_MESA = "tableOrientation"

    /**
     * El valor de [ORIENTACION_MESA] mientras dura la sesion, en un estado que
     * Compose observa: cambiarlo desde los ajustes de DENTRO de la partida gira
     * la mesa en el acto, sin esperar a la siguiente.  Null = leer del fichero.
     */
    var orientacionMesaViva by androidx.compose.runtime.mutableStateOf<Int?>(null)

    /**
     * LA MISMA ORIENTACION FUERA DE LA PARTIDA (decision 281, pedido en Discord
     * el 09-10-2026: "que todo pueda estar en vertical, no solo la mesa").
     * Apagado de fabrica: con el, los menus siguen a [ORIENTACION_MESA] en vez
     * de quedarse en horizontal.  Ver `OrientacionDeLaApp`.
     */
    const val ORIENTACION_TODO = "orientationEverywhere"

    /** Lo mismo que [orientacionMesaViva], para [ORIENTACION_TODO]. */
    var orientacionTodoViva by androidx.compose.runtime.mutableStateOf<Boolean?>(null)

    /**
     * EL AVISO DE LA MESA (decision 196): donde va (0 junto a los botones, de
     * fabrica; 1 arriba a la derecha) y si va recogido en una chapita.
     */
    const val AVISO_POSICION = "promptPosition"
    const val AVISO_RECOGIDO = "promptCollapsed"

    /** Lo mismo que [orientacionMesaViva]: cambiarlo en la partida se ve en el acto. */
    var avisoPosicionViva by androidx.compose.runtime.mutableStateOf<Int?>(null)

    /**
     * EL COLOR DE LO JUGABLE (decision 512, Discord 26-10-2026: *"The bluish
     * highlight border doesn't stand out much, especially on blue cards"*).
     * La clave y los colores son los del escritorio
     * (`NeoSettings.ACTIONABLE_COLOR`).  Vivo, para que cambie sin salir.
     */
    var colorJugableVivo by androidx.compose.runtime.mutableStateOf<Int?>(null)

    /**
     * LA LINEA DEL TURNO (decision 516): la linea entre las dos mesas del
     * color de quien juega.  Encendida de fabrica; apagada, la mesa queda como
     * antes (el turno se lee en la regleta de fases de arriba).  Vivo.
     */
    const val LINEA_DE_TURNO = "turnLine"
    var lineaDeTurnoViva by androidx.compose.runtime.mutableStateOf<Boolean?>(null)

    fun lineaDeTurno(): Boolean = lineaDeTurnoViva ?: leerBool(LINEA_DE_TURNO, true)

    /**
     * EL TEXTO DE LO DE ARRIBA DE LA PILA, EN LA MESA (decision 789; GitHub #10
     * e itch.io, 12-12-2026).  Encendido de fabrica; apagado, la chapa sola.
     * Vivo, para que cambiarlo dentro de la partida se vea en el acto.
     */
    const val PILA_CON_TEXTO = "stackTextOnTable"
    var pilaConTextoViva by androidx.compose.runtime.mutableStateOf<Boolean?>(null)

    fun pilaConTexto(): Boolean = pilaConTextoViva ?: leerBool(PILA_CON_TEXTO, true)

    /**
     * LOS COLORES DE LAS FLECHAS DE COMBATE (decision 725, Discord 25-11-2026).
     * Viven en `NeoSettings` (las mismas claves que el PC); esto solo sube al
     * cambiarlos, para que la mesa los vuelva a leer.
     */
    var flechasVersion by androidx.compose.runtime.mutableIntStateOf(0)

    fun colorFlecha(ataque: Boolean): androidx.compose.ui.graphics.Color = runCatching {
        flechasVersion.let { }
        androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(forge.neo.NeoSettings.arrowColor(ataque)))
    }.getOrDefault(if (ataque) Neo.Peligro else COLOR_BLOQUEO)

    /** El personalizado (decision 523), vivo: cambiar de tono con "Personalizado" ya elegido no cambia el indice. */
    var colorPersonalVivo by androidx.compose.runtime.mutableStateOf<String?>(null)

    fun colorJugable(): androidx.compose.ui.graphics.Color = runCatching {
        val i = (colorJugableVivo ?: forge.neo.NeoSettings.actionableColorIndex())
            .coerceIn(0, forge.neo.NeoSettings.ACTIONABLE_CUSTOM_INDEX)
        val hex = if (i == forge.neo.NeoSettings.ACTIONABLE_CUSTOM_INDEX) {
            colorPersonalVivo ?: forge.neo.NeoSettings.actionableCustom()
        } else {
            forge.neo.NeoSettings.ACTIONABLE_COLORS[i]
        }
        androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(Neo.Acento)

    /** Si el aviso va recogido, observable; null = leer del fichero. */
    var avisoRecogidoVivo by androidx.compose.runtime.mutableStateOf<Boolean?>(null)

    fun avisoRecogido(): Boolean = avisoRecogidoVivo ?: leerBool(AVISO_RECOGIDO, false)

    fun recogerAviso(si: Boolean) {
        avisoRecogidoVivo = si
        escribirBool(AVISO_RECOGIDO, si)
    }

    fun avisoArriba(): Boolean = (avisoPosicionViva ?: leerInt(AVISO_POSICION, 0)) == 1

    /**
     * COMO SE VEN LAS CARTAS DE LA MESA: solo el arte o la carta entera.
     *
     * Solo de Android, asi que la clave no esta en el `NeoSettings` del
     * escritorio - alli la mesa es otra cosa y el cromo entero se lee sin
     * problema, porque hay pantalla de sobra.
     */
    const val MESA_SOLO_ARTE = "tableArtOnly"
    /**
     * CON «SOLO EL ARTE», SIN LA TIRA DEL NOMBRE ENCIMA DEL DIBUJO (decision
     * 436; Discord, 19-10-2026: *"hide card names when there's a picture for it
     * with the 'art only' table option? Card names often cover creatures'
     * faces"*).  Apagado de fabrica: como hasta ahora.  Las cartas sin foto
     * siguen ensenyando el nombre, y el «xN» de las pilas se queda.
     */
    const val MESA_SIN_NOMBRES = "tableHideNames"
    /**
     * CON «SOLO EL ARTE», DONDE VA EL NOMBRE (decision 596; Discord,
     * 31-10-2026: *"the card name and its background overlaps the card art.
     * Would it be technically possible to shift the name/border above the
     * art"*).  [NOMBRE_SOBRE_EL_ARTE] (de fabrica: como hasta ahora),
     * [NOMBRE_ENCIMA_DEL_ARTE] o [NOMBRE_NINGUNO].  Sustituye a
     * [MESA_SIN_NOMBRES], que se sigue leyendo mientras no se haya elegido:
     * quien lo tenia encendido sigue sin nombres.
     */
    const val MESA_NOMBRE = "tableNamePlace"
    const val NOMBRE_SOBRE_EL_ARTE = 0
    const val NOMBRE_ENCIMA_DEL_ARTE = 1
    const val NOMBRE_NINGUNO = 2

    /** Donde va el nombre con «Solo el arte»: [MESA_NOMBRE], o lo que decia [MESA_SIN_NOMBRES]. */
    fun lugarDelNombre(): Int {
        val deFabrica = if (leerBool(MESA_SIN_NOMBRES, false)) NOMBRE_NINGUNO else NOMBRE_SOBRE_EL_ARTE
        return leerInt(MESA_NOMBRE, deFabrica)
    }
    /**
     * CON «SOLO EL ARTE», UN MARCO DEL COLOR DE LA CARTA (decision 574;
     * Discord, con una captura de Arena: *"a border around the Cards in Art
     * Only mode that matches each card's color"*).  Encendido de fabrica.
     */
    const val MESA_MARCO_DE_COLOR = "tableColorFrame"
    /**
     * EL NOMBRE ENCIMA DE CADA CARTA DE LA MANO (decision 627; Reddit,
     * 04-11-2026: *"Where is the option to remove the names from the cards in
     * a player's hand?"*).  Encendido de fabrica, como hasta ahora: a ese
     * tamanyo el nombre impreso no se lee.  Apagado, la carta se ve entera; el
     * coste se queda, y una carta sin foto sigue diciendo cual es.
     */
    const val MANO_NOMBRES = "handNames"
    /**
     * PEDIR CONFIRMACION AL ENTRAR EN COMBATE.
     *
     * Reportado jugando en un movil (21-09-2026): *"a veces me salto el combate
     * dando a OK como un loco"*.  Y es exactamente lo que pasa - el boton de
     * pasar prioridad esta SIEMPRE EN EL MISMO SITIO, asi que una rafaga de
     * toques en la fase principal se come tambien la peticion de atacantes, que
     * llega dos decimas despues.  En el escritorio pasa menos porque el raton
     * se mueve y el ojo va detras.
     *
     * Solo de Android, por eso mismo: es un problema del dedo, no del juego.
     */
    const val CONFIRMAR_COMBATE = "confirmCombat"

    /**
     * TOCAR LA MESA VACIA HACE LO DEL BOTON PRINCIPAL (27-09-2026).
     *
     * Pedido en itch.io: *"allow people to toggle that clicking on an empty
     * part of the arena does the same as the main action, so you can let the
     * turn advance on a tablet without constantly clicking the bottom right"*.
     * Apagado de fabrica: con el encendido, un toque perdido pasa prioridad.
     * La clave es de `neo.properties`, que comparten PC y movil, por si el
     * escritorio lo quiere con el mismo nombre.
     */
    const val TOCAR_MESA_ACTUA = "tapTableActs"
    const val HIDE_AI_WARNING = "hideAiWarning"
    const val MODERN_RIVALS = "modernRivals"
    const val ANTE = "ante"

    fun leerBool(clave: String, porDefecto: Boolean): Boolean = runCatching {
        forge.neo.NeoSettings.getBool(clave, porDefecto)
    }.getOrDefault(porDefecto)

    fun escribirBool(clave: String, valor: Boolean) {
        runCatching {
            forge.neo.NeoSettings.setBool(clave, valor)
            forge.neo.NeoSettings.save()
        }
    }

    fun leerInt(clave: String, porDefecto: Int): Int = runCatching {
        forge.neo.NeoSettings.getInt(clave, porDefecto)
    }.getOrDefault(porDefecto)

    fun escribirInt(clave: String, valor: Int) {
        runCatching {
            forge.neo.NeoSettings.setInt(clave, valor)
            forge.neo.NeoSettings.save()
        }
    }

    fun leer(clave: String, porDefecto: String): String = runCatching {
        forge.neo.NeoSettings.get(clave, porDefecto)
    }.getOrDefault(porDefecto)

    fun escribir(clave: String, valor: String) {
        runCatching {
            forge.neo.NeoSettings.set(clave, valor)
            forge.neo.NeoSettings.save()
        }
    }

    // -----------------------------------------------------------------------
    // EL IDIOMA
    // -----------------------------------------------------------------------
    //
    // No entra por `leer`/`escribir` aunque viva en el mismo fichero y con una
    // clave normal ("language"), y es a proposito: leerlo a pelo se saltaria
    // las tres cosas que `NeoLanguage` hace y que aqui harian falta igual -
    // que de fabrica valga el idioma del DISPOSITIVO, que no se pueda quedar
    // elegido un idioma que ya no esta en `res/languages`, y que la lista
    // salga de mirar la carpeta y no de una copia escrita a mano que se queda
    // atras en cuanto Forge anyade uno.  Regla 2.2: la logica esta en el
    // escritorio, aqui solo se llama.

    /** Un idioma que de verdad esta instalado. */
    data class Idioma(val id: String, val nombre: String, val conNombresDeCarta: Boolean)

    /**
     * Los que hay, mirando `res/languages`.
     *
     * Siempre devuelve al menos uno: un APK compilado con `-Pneo.res=jugar`
     * solo trae ingles y castellano, y el entero trae los diez.
     */
    fun idiomas(): List<Idioma> = runCatching {
        forge.neo.NeoLanguage.available().map {
            Idioma(it.id, it.label, it.hasCardNames())
        }
    }.getOrDefault(emptyList())

    /** En cual se esta jugando ahora mismo. */
    fun idiomaActual(): String = runCatching {
        forge.neo.NeoLanguage.current()
    }.getOrDefault(forge.neo.NeoLanguage.DEFAULT)

    /**
     * Deja elegido otro. **No se nota hasta reiniciar** - ver
     * [AjustesScreen]: los nombres de carta se precargan al arrancar el motor.
     */
    fun elegirIdioma(id: String) {
        runCatching { forge.neo.NeoLanguage.set(id) }
    }

    /**
     * CUANTO DURA UN "SIEMPRE SI / SIEMPRE NO" de la pila (decision 152).
     *
     * Es del MOTOR (`FPref.UI_AUTO_DECISION_MODE`, lo lee `YieldController`),
     * no de `neo.properties`: se guarda en las preferencias de Forge.  Los
     * cuatro valores son las constantes de `ForgeConstants`; de fabrica, "por
     * habilidad, esta partida".
     */
    val MODOS_DE_RECORDAR = listOf(
        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_CARD,
        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY,
        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY_SESSION,
        forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY_INSTALL,
    )

    fun modoDeRecordar(): String = runCatching {
        forge.model.FModel.getPreferences()
            .getPref(forge.localinstance.properties.ForgePreferences.FPref.UI_AUTO_DECISION_MODE)
    }.getOrNull()?.takeIf { it in MODOS_DE_RECORDAR }
        ?: forge.localinstance.properties.ForgeConstants.AUTO_DECISION_PER_ABILITY

    fun ponerModoDeRecordar(modo: String) {
        runCatching {
            val prefs = forge.model.FModel.getPreferences()
            prefs.setPref(forge.localinstance.properties.ForgePreferences.FPref.UI_AUTO_DECISION_MODE, modo)
            prefs.save()
        }
    }
}
