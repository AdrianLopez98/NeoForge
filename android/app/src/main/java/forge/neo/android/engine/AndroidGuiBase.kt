package forge.neo.android.engine

import forge.gamemodes.match.HostedMatch
import forge.gui.download.GuiDownloadService
import forge.gui.interfaces.IGuiBase
import forge.gui.interfaces.IGuiGame
import forge.item.PaperCard
import forge.neo.android.ui.Opcion
import forge.neo.android.ui.Pregunta
import forge.neo.android.ui.Respuesta
import forge.neo.android.ui.tr
import forge.localinstance.skin.FSkinProp
import forge.localinstance.skin.ISkinImage
import forge.sound.IAudioClip
import forge.sound.IAudioMusic
import forge.util.FSerializableFunction
import forge.util.ImageFetcher
import org.jupnp.UpnpServiceConfiguration
import java.io.File
import java.util.function.Consumer

/**
 * IGuiBase para Android: la capa de plataforma que el motor usa para pedir
 * hilos, ficheros, imagenes y sonido.
 *
 * Lo que aun no esta hecho lanza una excepcion con un mensaje que dice QUE
 * falta. Es a proposito, y es la misma decision que tomo el escritorio al
 * principio: falla ruidoso, nunca en silencio. Un metodo que devuelve null
 * calladito se convierte tres pantallas despues en un fallo que no se sabe de
 * donde viene.
 *
 * @param assetsDir carpeta con res/ dentro. TIENE que acabar en separador:
 *   ForgeConstants hace  ASSETS_DIR + "res" + separador  y sin la barra final
 *   sale ".../filesres/" y no encuentra ni una carta. Es la trampa que el
 *   proyecto de escritorio tiene documentada en su seccion 14.
 */
// `open` porque el modo Aventura la hereda: mientras se juega un duelo del
// Adventure hace falta una IGuiBase que sea ESTA de verdad - la mesa y el motor
// preguntan por su comportamiento - pero que reparta los encargos de hilo entre
// Compose y el hilo de render de libGDX.  Ver forge.neo.android.aventura.RutaGuiBase
// y las notas de diseño 3.1.
open class AndroidGuiBase(private val assetsDir: String) : IGuiBase {

    init {
        require(assetsDir.endsWith(File.separatorChar)) {
            "assetsDir tiene que acabar en separador; llego: " + assetsDir
        }
    }

    // --- identidad ----------------------------------------------------------

    // false hace que ForgeProfileProperties tome su rama de movil y cuelgue
    // data/ y cache/ del propio assetsDir. O sea que no hace falta escribir
    // ningun forge.profile.properties: el motor ya lo resuelve solo.
    override fun isRunningOnDesktop(): Boolean = false

    // false: NO somos el port de libgdx. Importa de verdad - HostedMatch,
    // InputConfirm e InputPayMana cambian de comportamiento con esta bandera, y
    // lo que queremos es el camino de siempre, el mismo que sigue el escritorio.
    override fun isLibgdxPort(): Boolean = false

    // "git" en la cadena hace que Forge se considere en modo desarrollo.
    override fun getGuiName(): String = "NeoForge Android"

    override fun getCurrentVersion(): String = "neo-android-dev-git"

    // Forge lo pide a cada interfaz desde el 21-10-2026 (antes, BuildInfo.getUserAgent).
    override fun getUserAgent(): String = forge.neo.platform.NeoUserAgent.get()

    override fun getAssetsDir(): String = assetsDir

    // --- hilos --------------------------------------------------------------
    //
    // Toda la politica vive en NeoThreads. isGuiThread() NO PUEDE MENTIR: el
    // motor llama a FThreads.assertExecutedByEdt(false) antes de bloquearse, y
    // si le decimos que su hilo es el de interfaz, lanza IllegalStateException
    // y la partida no arranca siquiera.

    open override fun invokeInEdtNow(runnable: Runnable) = NeoThreads.runAndWait(runnable)

    // Salvo lo que manda el cable: ver NeoThreads.onRed.  Sin este desvio, la
    // primera pregunta del motor al invitado de una partida en red bloquearia
    // el hilo principal.
    open override fun invokeInEdtLater(runnable: Runnable) =
        if (NeoThreads.isNettyThread()) NeoThreads.onRed(runnable) else NeoThreads.runLater(runnable)

    open override fun invokeInEdtAndWait(proc: Runnable) = NeoThreads.runAndWait(proc)

    open override fun isGuiThread(): Boolean = NeoThreads.isUiThread()

    override fun runBackgroundTask(message: String?, task: Runnable) {
        // El nombre empieza por "Game" por convencion de Forge: marca el hilo
        // como "este no es el de interfaz".
        Thread(task, "Game-neo-android-bg").apply { isDaemon = true }.start()
    }

    // --- imagenes -----------------------------------------------------------

    // Uno solo para toda la aplicacion: ImageFetcher lleva por dentro el
    // registro de descargas en curso, y con dos instancias cada una creeria que
    // la otra no ha pedido nada y bajaria la misma carta dos veces.
    private val fetcher = AndroidImageFetcher()

    override fun getImageFetcher(): ImageFetcher = fetcher

    override fun clearImageCache() = CardImages.vaciar()

    // ---- los iconos del sistema de skins de la GUI vieja --------------------
    //
    // ⚠️ ESTOS CUATRO NO PUEDEN LANZAR (DECISIONES 33), y no es prudencia: es
    // un fallo medido.
    //
    // Al terminar CUALQUIER partida, `PlayerControllerHuman.updateAchievements`
    // llama a `AchievementCollection.updateAll`, y como `isLibgdxPort()` nos
    // vale false (decision 4) eso corre **en el hilo del motor, sincrono**.  En
    // cuanto un logro cruza su umbral - ganar la primera partida, por ejemplo -
    // `Achievement.updateTrophyImage()` pide `createLayeredImage`, y con esto
    // lanzando la excepcion se lleva por delante el hilo del motor **justo en
    // el game over**: la partida se queda a medias, sin ganador y sin un solo
    // mensaje que explique nada.
    //
    // No es un caso de la Aventura: pasa igual en un duelo suelto de Commander.
    // Se descubrio leyendo el camino del botin de la Aventura y resulta que
    // afectaba a todo.
    //
    // Devolver un icono vacio es correcto: aqui las cartas se dibujan
    // (decision 11) y estas hojas de skin no se usan para nada.  `ISkinImage`
    // es un interfaz **sin un solo metodo**, asi que nadie puede pedirle nada.
    private val sinIcono = object : ISkinImage {}

    override fun getSkinIcon(skinProp: FSkinProp?): ISkinImage = sinIcono

    override fun getUnskinnedIcon(path: String?): ISkinImage = sinIcono

    override fun getCardArt(card: PaperCard?, backFace: Boolean): ISkinImage = sinIcono

    override fun createLayeredImage(
        card: PaperCard?,
        background: FSkinProp?,
        overlayFilename: String?,
        opacity: Float,
    ): ISkinImage = sinIcono

    // --- cosmetica ----------------------------------------------------------

    override fun encodeSymbols(str: String?, formatReminderText: Boolean): String = str.orEmpty()

    // Las hojas de Forge traen 126 avatares y 40 fundas. Numeros reales y no
    // cero: hay sitios del motor que reparten con un modulo sobre esto.
    override fun getAvatarCount(): Int = 126

    override fun getSleevesCount(): Int = 40

    override fun getScreenScale(): Float = 1f

    override fun preventSystemSleep(preventSleep: Boolean) {
        // lo hara la Activity con FLAG_KEEP_SCREEN_ON cuando haya partida
    }

    // --- lo que la prueba de concepto no necesita todavia --------------------

    override fun download(service: GuiDownloadService?, callback: Consumer<Boolean>?) {
        // Aqui no se descarga nada por su cuenta (decision 10: offline total).
        // Contestar "no se ha hecho" es la respuesta honesta; lanzar mataria el
        // hilo desde el que el motor lo pidiera.
        android.util.Log.i("NeoGui", "descarga del motor ignorada: este juego no baja nada solo")
        callback?.accept(false)
    }

    override fun copyToClipboard(text: String?) {
        // El portapapeles de verdad lo hace la pantalla (necesita el Context);
        // el motor solo llega aqui por caminos suyos - exportar un mazo desde
        // dentro de una pantalla del motor - que en Android no existen.
        android.util.Log.i("NeoGui", "copyToClipboard del motor ignorado (" + (text?.length ?: 0) + " caracteres)")
    }

    override fun browseToUrl(url: String?) {
        android.util.Log.i("NeoGui", "browseToUrl ignorado: " + url)
    }

    /**
     * "Mira estas cartas".
     *
     * Lo llama {@code QuestWinLoseController} al repartir el botin.  Se ensenya
     * con el MISMO dialogo de elegir de siempre en modo revelar (maximo 0), que
     * es exactamente lo que hace `reveal()` dentro de una partida.  Si nadie
     * puede contestar - sin pantalla, o desde el hilo de interfaz - se apunta y
     * se sigue: una revelacion perdida no puede parar un botin.
     */
    override fun showCardList(title: String?, message: String?, list: MutableList<PaperCard>?) {
        val cartas = list.orEmpty()
        if (cartas.isEmpty() || NeoThreads.isUiThread()) {
            anotar(title.orEmpty().ifBlank { message.orEmpty() })
            return
        }
        MatchHub.preguntar(
            Pregunta.Elegir(
                titulo = title.orEmpty().ifBlank { tr("Cartas") },
                ayuda = message.orEmpty(),
                opciones = cartas.mapIndexed { i, c -> opcionDeCarta(i, c) },
                minimo = 0,
                maximo = 0,
            )
        )
    }

    /**
     * Un producto sellado abierto (una caja, un fat pack).
     *
     * Devuelve si el jugador quiere quedarselo.  Se contesta que **si**: en la
     * Aventura ya se ha pagado antes de llegar aqui, y decir que no dejaria las
     * cartas fuera de la coleccion despues de haberlas cobrado.
     */
    override fun showBoxedProduct(title: String?, message: String?, list: MutableList<PaperCard>?): Boolean {
        showCardList(title, message, list)
        return true
    }

    override fun showBugReportDialog(title: String?, text: String?, showExitAppBtn: Boolean) {
        // Lo llama el motor cuando algo suyo revienta.  Antes lanzaba, o sea que
        // encima del fallo original se apilaba el nuestro y el de verdad se
        // perdia.  Se apunta y se sigue.
        android.util.Log.e("NeoGui", "el motor ha reportado un fallo: " + title + " / " + text)
        anotar(title.orEmpty().ifBlank { "Fallo del motor" })
    }

    /**
     * "Enhorabuena, has conseguido un trofeo".
     *
     * ⚠️ **Esto NO puede lanzar.**  Lo llama el motor al actualizar los LOGROS
     * al ganar un duelo de la Aventura, desde el hilo que esta repartiendo las
     * recompensas.  Una excepcion aqui se lleva ese hilo por delante y con el
     * el botin entero - creditos incluidos - sin dar ni un mensaje: el sintoma
     * seria "gane el duelo y no me dieron nada".
     *
     * Se guarda la linea y la recoge quien pinte el botin ([drenarAvisos]).  Es
     * el mismo apanyo que `NeoGuiBase.drainNotices()` en el escritorio, y por
     * el mismo motivo.
     */
    override fun showImageDialog(image: ISkinImage?, message: String?, title: String?) {
        val linea = (if (title.isNullOrBlank()) "" else title + ": ") + message.orEmpty()
        anotar(linea)
    }

    // --- los dialogos del MOTOR (no los de la partida) ----------------------
    //
    // Estos tres no vienen de `IGuiGame` sino de `IGuiBase`, o sea que los usa
    // el motor FUERA de una partida: el nombre del jugador al sentarte por
    // primera vez, un aviso del lobby, una eleccion de un modo.  Van al mismo
    // dialogo generico que ya existe (DECISIONES 15): son exactamente la misma
    // pregunta hecha desde otro sitio.
    //
    // ⚠️ Que esto lanzara tenia un sintoma muy concreto y nada obvio: la
    // primera partida con jugador humano **no arrancaba**, porque
    // `HostedMatch.startGame` pide el nombre del jugador si esta en blanco y
    // esa peticion acaba justo aqui.

    override fun showOptionDialog(
        message: String?,
        title: String?,
        icon: FSkinProp?,
        options: MutableList<String>?,
        defaultOption: Int,
    ): Int {
        val ops = options.orEmpty()
        if (ops.isEmpty() || NeoThreads.isUiThread()) return sinPreguntar("showOptionDialog", defaultOption)
        val r = MatchHub.preguntar(
            Pregunta.Elegir(
                titulo = title.orEmpty().ifBlank { message.orEmpty() },
                ayuda = if (title.isNullOrBlank()) "" else message.orEmpty(),
                opciones = ops.mapIndexed { i, t -> Opcion(i, t) },
                minimo = 1,
                maximo = 1,
                marcadas = listOf(defaultOption.coerceIn(0, ops.size - 1)),
            )
        )
        return (r as? Respuesta.Elegidas)?.indices?.firstOrNull() ?: defaultOption
    }

    override fun showInputDialog(
        message: String?,
        title: String?,
        icon: FSkinProp?,
        initialInput: String?,
        inputOptions: MutableList<String>?,
        isNumeric: Boolean,
    ): String? {
        if (NeoThreads.isUiThread()) return sinPreguntar("showInputDialog", initialInput)

        if (!inputOptions.isNullOrEmpty()) {
            val r = MatchHub.preguntar(
                Pregunta.Elegir(
                    titulo = title.orEmpty().ifBlank { message.orEmpty() },
                    ayuda = if (title.isNullOrBlank()) "" else message.orEmpty(),
                    opciones = inputOptions.mapIndexed { i, t -> Opcion(i, t) },
                    minimo = 1,
                    maximo = 1,
                )
            )
            val i = (r as? Respuesta.Elegidas)?.indices?.firstOrNull() ?: return null
            return inputOptions.getOrNull(i)
        }

        val r = MatchHub.preguntar(
            Pregunta.Escribir(
                titulo = title.orEmpty().ifBlank { tr("Escribe un valor") },
                ayuda = message.orEmpty(),
                inicial = initialInput.orEmpty(),
                numerico = isNumeric,
            )
        )
        return (r as? Respuesta.Texto)?.valor
    }

    /**
     * No se puede preguntar desde aqui: se devuelve lo menos danyino y se deja
     * dicho en el registro.
     *
     * Pasa cuando el motor pregunta **desde el hilo de interfaz**, que es el
     * unico desde el que no se puede esperar una respuesta (seria esperarse a
     * uno mismo).  Igual que en `AndroidMatchUI.pendiente`: no se lanza, porque
     * una excepcion aqui mata la partida a medias en vez de dar un mensaje.
     */
    private fun <T> sinPreguntar(que: String, respuesta: T): T {
        android.util.Log.w(
            "NeoGui",
            "'" + que + "' pedido desde el hilo de interfaz: no se puede preguntar, se contesta lo de siempre",
        )
        return respuesta
    }

    override fun showFileDialog(title: String?, defaultDir: String?): String = pendiente("showFileDialog")

    override fun getSaveFile(defaultFile: File?): File = pendiente("getSaveFile")

    override fun <T : Any?> order(
        title: String?,
        top: String?,
        remainingObjectsMin: Int,
        remainingObjectsMax: Int,
        sourceChoices: MutableList<T>?,
        destChoices: MutableList<T>?,
    ): MutableList<T> {
        val fuente = sourceChoices.orEmpty()
        val ya = ArrayList<T>(destChoices.orEmpty())
        if (fuente.isEmpty() || NeoThreads.isUiThread()) {
            ya.addAll(fuente)
            return ya
        }
        // Los limites del motor son cuantas pueden QUEDAR, no cuantas elegir.
        // Es la misma vuelta que da `AndroidMatchUI.order`, y darsela mal deja
        // un "deja como mucho una" leyendose del reves.
        val n = fuente.size
        val lo = if (remainingObjectsMax < 0) 0 else (n - remainingObjectsMax).coerceAtLeast(0)
        val hi = if (remainingObjectsMin < 0) n else (n - remainingObjectsMin).coerceIn(lo, n)
        val elegidas = elegirIndices(
            titulo = title.orEmpty().ifBlank { tr("Ponlas en orden") },
            ayuda = top.orEmpty(),
            opciones = fuente,
            minimo = lo,
            maximo = maxOf(lo, hi),
        )
        if (elegidas == null) {
            ya.addAll(fuente)
            return ya
        }
        ya.addAll(elegidas.mapNotNull { fuente.getOrNull(it) })
        return ya
    }

    /**
     * "ELIGE N DE ESTA LISTA", pero **fuera de una partida**.
     *
     * No es un duplicado del de `AndroidMatchUI`: aquel solo existe mientras
     * hay mesa, y esto lo llama el motor cuando no la hay.  El caso de verdad
     * es el **sobre de premio de la Aventura** (`NeoQuestPrize.award`), que
     * pregunta de que expansion lo quieres desde el hilo que reparte el botin —
     * y con esto lanzando, ese hilo moria y las cartas del premio no llegaban
     * nunca a la coleccion.
     */
    override fun <T : Any?> getChoices(
        message: String?,
        min: Int,
        max: Int,
        choices: MutableCollection<T>?,
        selected: MutableCollection<T>?,
        display: FSerializableFunction<T, String>?,
    ): MutableList<T> {
        // La carta de premio de la Quest (decision 521, `QuestRewardPick` del
        // jar): con contexto, por rareza y con cuantas tienes.
        val premio = runCatching { forge.neo.quest.QuestRewardPick.applies(message, choices) }.getOrDefault(false)
        val fuente = if (premio) forge.neo.quest.QuestRewardPick.sorted(choices.orEmpty()) else choices.orEmpty().toList()
        // Los "min" primeros: la unica respuesta que siempre es legal.
        val seguro = { ArrayList(fuente.take(min.coerceAtLeast(0))) }
        if (fuente.isEmpty() || NeoThreads.isUiThread()) return sinPreguntar("getChoices", seguro())

        // LA PREGUNTA QUE YA ESTA CONTESTADA.
        //
        // El escritorio tiene un gancho estatico (`NeoGuiBase.Chooser`) para el
        // unico caso en que el motor pregunta algo **que el jugador ya ha
        // elegido en nuestra pantalla**: el draft de cubo, donde
        // `BoosterDraft.createDraft(Custom)` levanta un `SGuiChoose` de "que
        // cubo" por dentro.  Se instala un contestador de usar y tirar antes de
        // la llamada y se quita en el `finally` (ver `NeoDraft.startCube`).
        //
        // Aqui se mira el MISMO gancho, y no uno nuestro, porque si no
        // `startCube` funcionaria en el PC y en Android sacaria un dialogo
        // preguntando otra vez lo mismo.  Fuera de ese instante no hay ninguno
        // puesto y esto no cuesta nada.
        val puesto = runCatching { forge.neo.platform.NeoGuiBase.getChooser() }.getOrNull()
        if (puesto != null) {
            val respuesta = runCatching {
                puesto.choose(
                    message.orEmpty(), min, max, fuente, selected.orEmpty().toList(),
                    display?.let { d -> java.util.function.Function<T, String> { t -> d.apply(t).orEmpty() } },
                )
            }.getOrNull()
            if (respuesta != null && (min <= 0 || respuesta.isNotEmpty())) {
                return ArrayList(respuesta)
            }
        }

        val elegidas = elegirIndices(
            titulo = if (premio) forge.neo.quest.QuestRewardPick.title() else message.orEmpty().ifBlank { tr("Elige") },
            ayuda = if (premio) forge.neo.quest.QuestRewardPick.help(message) else "",
            opciones = fuente,
            minimo = min,
            maximo = max,
            etiqueta = display?.let { d -> { t: T -> runCatching { d.apply(t).orEmpty() }.getOrDefault("") } },
        ) ?: return seguro()
        return ArrayList(elegidas.mapNotNull { fuente.getOrNull(it) })
    }

    override fun chooseCard(title: String?, message: String?, list: MutableList<PaperCard>?): PaperCard? {
        val cartas = list.orEmpty()
        if (cartas.isEmpty()) return null
        if (NeoThreads.isUiThread()) return sinPreguntar("chooseCard", cartas.first())
        val elegidas = elegirIndices(
            titulo = title.orEmpty().ifBlank { tr("Elige una carta") },
            ayuda = message.orEmpty(),
            opciones = cartas,
            minimo = 1,
            maximo = 1,
        ) ?: return cartas.first()
        return elegidas.firstOrNull()?.let { cartas.getOrNull(it) } ?: cartas.first()
    }

    /**
     * El puente al dialogo generico, y **el unico sitio de esta clase que
     * conoce los tipos del motor**.
     *
     * Devuelve INDICES y no valores por lo mismo que decision 15: dos Sol Ring
     * son dos opciones distintas aunque `equals()` diga que son la misma.
     *
     * @return null si nadie contesto.  Distinto de una lista vacia, que es una
     *   decision del jugador; quien llame tiene que caer a su respuesta segura.
     */
    private fun <T> elegirIndices(
        titulo: String,
        ayuda: String,
        opciones: List<T>,
        minimo: Int,
        maximo: Int,
        etiqueta: ((T) -> String)? = null,
    ): List<Int>? {
        // El mismo caso "revelar" que dentro de una partida: min/max negativos
        // no piden elegir, piden ensenyar.
        val revelar = minimo < 0 || maximo <= 0
        val lo = if (revelar) 0 else minimo.coerceIn(0, opciones.size)
        val hi = if (revelar) 0 else maximo.coerceIn(lo, opciones.size)
        val r = MatchHub.preguntar(
            Pregunta.Elegir(
                titulo = titulo,
                ayuda = ayuda,
                opciones = opciones.mapIndexed { i, v ->
                    val texto = etiqueta?.invoke(v).orEmpty().ifBlank { v?.toString().orEmpty() }
                    if (v is PaperCard) opcionDeCarta(i, v, texto)
                    // Una expansion lleva su codigo: "Que puede salir" (decision 459).
                    else if (v is forge.card.CardEdition) Opcion(i, texto, edicion = v.code)
                    else Opcion(i, texto)
                },
                minimo = lo,
                maximo = hi,
            )
        )
        return (r as? Respuesta.Elegidas)?.indices
    }

    /** Una carta de papel se pinta COMO UNA CARTA, igual que en la mesa. */
    private fun opcionDeCarta(i: Int, carta: PaperCard, texto: String = ""): Opcion = Opcion(
        indice = i,
        etiqueta = texto.ifBlank { carta.name.orEmpty() },
        carta = runCatching { DeckLoader.retratarCarta(carta) }.getOrNull(),
        // Y en el premio de la Quest, cuantas tienes (decision 521).
        detalle = carta.edition.orEmpty() +
            (runCatching { forge.neo.quest.QuestRewardPick.caption(carta) }.getOrNull()?.let { " · $it" } ?: ""),
    )

    /**
     * Lo que el motor ha querido contar y aqui no habia dialogo que lo pintara.
     *
     * Son los logros y los avisos que llegan por `IGuiBase` en mitad del
     * reparto de un botin.  Se guardan en vez de tirarse porque son la mitad de
     * lo que hace que ganar un duelo se note.
     */
    private fun anotar(linea: String) {
        if (linea.isBlank()) return
        synchronized(AVISOS) {
            // Con tope: si algo empezara a avisar en bucle, esto no puede crecer
            // sin freno mientras nadie lo mira.
            if (AVISOS.size < 200) AVISOS.add(linea)
        }
        android.util.Log.i("NeoGui", "[aviso del motor] " + linea)
    }

    // --- sonido -------------------------------------------------------------
    //
    // No revientan nunca: SoundSystem los pide en cuanto empieza una partida, y
    // ahi una excepcion tiraria el hilo del motor por un efecto de audio.
    // Perder el sonido es aceptable; perder la partida, no.
    //
    // Y YA SUENA TODO: la musica (ver Musica, decision 118) y los efectos (ver
    // Efectos, decision 119).  El formato decide que ficheros de res/music y
    // res/sound ve SoundSystem.

    override fun isSupportedAudioFormat(file: File?): Boolean =
        file != null && Musica.esFormatoValido(file.name)

    override fun createAudioClip(filename: String?): IAudioClip? =
        filename?.let { Efectos.crear(it) }

    override fun createAudioMusic(filename: String?): IAudioMusic? =
        filename?.let { Musica.crear(it) }

    override fun startAltSoundSystem(filename: String?, isSynchronized: Boolean) {
        // sin sistema alternativo de sonido
    }

    // --- pantallas del motor ------------------------------------------------

    // La tienda y el bazar los abre NUESTRA pantalla, no el motor: estos dos
    // solo existen porque la GUI vieja los llamaba desde su propio menu.
    override fun showSpellShop() {
        android.util.Log.i("NeoGui", "showSpellShop del motor ignorado: la tienda la abre la pantalla")
    }

    override fun showBazaar() {
        android.util.Log.i("NeoGui", "showBazaar del motor ignorado: el bazar lo abre la pantalla")
    }

    /**
     * A quien le habla el motor durante una partida.
     *
     * Parece un detalle y es el enchufe entero del modo observador: sin
     * jugadores humanos, `HostedMatch.startGame()` **no** usa la GUI que le
     * pases en `startMatch` (le pasas null), sino que registra un espectador
     * pidiendo una aqui.  Si esto lanzara, una partida de IA contra IA no
     * arrancaria y el mensaje no diria nada de todo esto.
     *
     * La fabrica la pone `MatchLauncher` justo antes de arrancar.  Sigue
     * lanzando si no hay ninguna puesta: que el motor pida una interfaz cuando
     * nadie ha montado una partida es un fallo de verdad.
     */
    override fun getNewGuiGame(): IGuiGame =
        fabricaDeGui?.invoke() ?: pendiente("getNewGuiGame (nadie ha puesto la fabrica)")

    /**
     * EL `HostedMatch` QUE MONTA EL MOTOR POR SU CUENTA.
     *
     * `MatchLauncher` construye el suyo y lo controla; la Aventura **no puede**:
     * su partida la monta entera `QuestUtil.finishStartingGame()`, que es quien
     * sabe de vidas, del bazar, de la variante Commander y de las cartas con
     * las que empieza el rival - cuarenta lineas de reglas que no vamos a
     * reescribir (regla 2.2).  Y para montarla pide el `HostedMatch` **aqui**.
     *
     * Sin este gancho no habria forma de enterarse de que la partida ha
     * terminado ni de asociarla al hub, o sea que quien la lanzo se quedaria
     * esperando para siempre.  Es el mismo `setOnMatchCreated` que tiene
     * `NeoGuiBase` en el escritorio, y por lo mismo.
     */
    override fun hostMatch(): HostedMatch {
        // Hospedando una sala, la del escritorio: una sola partida (el lobby de
        // Forge sacaria un Bo3 de sus preferencias) y la apuesta y el barajado
        // segun nuestros Ajustes.  Ver forge.neo.net.NetHostedMatch.
        // Ninguna de estas es Old School: Chaos Orb del Oracle (ChaosOrbErrata).
        forge.neo.match.ChaosOrbErrata.forFormat(null)
        val match = if (forge.neo.net.NeoLobby.isHostingLobby()) {
            forge.neo.net.NetHostedMatch()
        } else {
            HostedMatch()
        }
        return alCrearPartida?.invoke(match) ?: match
    }

    // --- red ----------------------------------------------------------------

    override fun getUpnpPlatformService(): UpnpServiceConfiguration? = null

    override fun hasNetGame(): Boolean = false

    companion object {
        /**
         * Estatica porque el motor no tiene por donde alcanzar la instancia:
         * llama por `GuiBase.getInterface()`, que devuelve el IGuiBase y nada
         * mas.  Es el mismo apanyo que usa `NeoGuiBase` en el escritorio.
         */
        @Volatile
        private var fabricaDeGui: (() -> IGuiGame)? = null

        fun setGuiGameFactory(fabrica: (() -> IGuiGame)?) {
            fabricaDeGui = fabrica
        }

        /** Ver [hostMatch].  Lo pone quien lanza una partida que monta el motor. */
        @Volatile
        private var alCrearPartida: ((HostedMatch) -> HostedMatch)? = null

        fun setOnMatchCreated(gancho: ((HostedMatch) -> HostedMatch)?) {
            alCrearPartida = gancho
        }

        private val AVISOS = ArrayList<String>()

        /**
         * Se lleva los avisos pendientes del motor y los borra.
         *
         * Lo llama quien pinta el botin de un duelo de la Aventura, que es
         * donde tienen sentido: "has subido de nivel", "has desbloqueado
         * Zendikar".  Equivale a `NeoGuiBase.drainNotices()` del escritorio -
         * y hace falta uno NUESTRO porque el suyo lee la lista de SU
         * implementacion de `IGuiBase`, que en Android no se instancia jamas.
         */
        fun drenarAvisos(): List<String> = synchronized(AVISOS) {
            val fuera = ArrayList(AVISOS)
            AVISOS.clear()
            fuera
        }
    }

    private fun pendiente(que: String): Nothing = throw UnsupportedOperationException(
        "AndroidGuiBase: '" + que + "' todavia no esta implementado. " +
            "Ver las notas de diseño, seccion 'Por donde va esto'."
    )
}
