package forge.neo.android.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CaraPropia
import forge.neo.android.ui.CardBrief
import forge.neo.card.PhotoTurn
import forge.neo.card.TypeIcons
import forge.neo.custom.CardDoctor
import forge.neo.custom.CardForm
import forge.neo.custom.CardFrame
import forge.neo.custom.CardGuide
import forge.neo.custom.CardPicture
import forge.neo.custom.CustomCard
import forge.neo.custom.CustomCards
import forge.neo.custom.CustomEverywhere

/**
 * EL CREADOR DE CARTAS (decision 917).  Las reglas, los ficheros y lo que esta mal
 * escrito son del jar (`forge.neo.custom`, lo mismo que el PC); aqui, lo que se esta
 * editando.  Vive en un `object` porque elegir una foto abre otra aplicacion y el
 * sistema puede tirar la pantalla mientras tanto.
 */
object CreadorBridge {

    private const val TAG = "NeoCreador"
    private const val LADO_MAXIMO = 1344

    /** Como se ve la carta que se esta haciendo. */
    class Vista(val carta: CardBrief, val cara: CaraPropia, val entera: ImageBitmap?)

    var mias by mutableStateOf<List<CustomCards.Entry>>(emptyList())
        private set

    /** Las que no se han podido cargar al arrancar: se avisa una vez, donde se eligen los mazos y aqui. */
    var rotas by mutableStateOf<List<String>>(emptyList())

    /** La que se edita.  Es un objeto de Java: Compose no lo mira por dentro, para eso esta [cambio]. */
    var carta = CustomCard()
        private set
    var editando by mutableStateOf<CustomCards.Entry?>(null)
        private set
    var cambio by mutableIntStateOf(0)
        private set

    /** Sube al poner OTRA carta: las casillas se vuelven a llenar. */
    var serie by mutableIntStateOf(0)
        private set
    var sinGuardar by mutableStateOf(false)
        private set

    /** Lo que le falta; null mientras se mira. */
    var fallos by mutableStateOf<List<CardDoctor.Problem>?>(null)
        private set
    var vista by mutableStateOf<Vista?>(null)
        private set
    var foto by mutableStateOf<ImageBitmap?>(null)
        private set
    private var fotoCambiada = false

    /** El marco que ha cargado, ya a tamanyo de carta (decision 948). */
    var marco by mutableStateOf<ImageBitmap?>(null)
        private set
    private var marcoCambiado = false
    var ocupado by mutableStateOf(false)
        private set
    var guardada by mutableStateOf(false)
        private set

    val enTodosLados: Boolean get() = runCatching { CustomEverywhere.isOn() }.getOrDefault(false)

    fun ponerEnTodosLados(si: Boolean) {
        runCatching { CustomEverywhere.set(si) }
    }

    /** Con el motor recien cargado y antes de que nadie lea un mazo ([EngineBoot]). */
    fun alArrancar() {
        CustomCards.setOnChange { forge.neo.deck.CardLibrary.invalidate() }
        CustomCards.atStartup()
        val malas = CustomCards.takePending()
        if (malas.isNotEmpty()) NeoThreads.runLater { rotas = malas }
    }

    fun recargar() {
        mias = CustomCards.all()
    }

    // ------------------------------------------------------------------
    // Que se edita
    // ------------------------------------------------------------------

    private val historia = forge.neo.custom.CardHistory()
    var sePuedeDeshacer by mutableStateOf(false)
        private set

    /** Un paso atras (decision 947).  La foto se queda; lo demas, como estaba. */
    fun deshacer() {
        carta = historia.undo() ?: return
        tocada(true)
    }

    private fun apuntar() {
        historia.changed(carta)
        sePuedeDeshacer = historia.canUndo()
    }

    private fun poner(c: CustomCard, e: CustomCards.Entry?, tocada: Boolean) {
        historia.start(c)
        sePuedeDeshacer = false
        carta = c
        editando = e
        foto = null
        fotoCambiada = false
        marco = null
        marcoCambiado = false
        sinGuardar = tocada
        guardada = false
        vista = null
        fallos = null
        serie++
        cambio++
        if (e != null) {
            val suMarco = CustomCards.frameFile(e)
            if (suMarco.isFile) NeoThreads.onEngine {
                val leido = runCatching { BitmapFactory.decodeFile(suMarco.path)?.asImageBitmap() }.getOrNull()
                NeoThreads.runLater {
                    if (editando === e && !marcoCambiado) {
                        marco = leido
                        serie++
                        cambio++
                    }
                }
            }
            val fichero = CustomCards.pictureFile(e)
            if (fichero.isFile) NeoThreads.onEngine {
                val leida = runCatching { BitmapFactory.decodeFile(fichero.path)?.asImageBitmap() }.getOrNull()
                NeoThreads.runLater {
                    if (editando === e && !fotoCambiada) {
                        foto = leida
                        cambio++
                    }
                }
            }
        }
    }

    fun nueva() = poner(CustomCard(), null, false)

    // Si su marco cargado ya no esta (te la han pasado sin el), con el de siempre.
    fun abrir(e: CustomCards.Entry) = poner(forge.neo.custom.CardFrame.drawable(e.card.copy(), CustomCards.frameFile(e).isFile), e, false)

    /** Una copia de una carta de Magic.  false si es de las que no se pueden copiar. */
    fun partirDe(real: PaperCard, onListo: (Boolean) -> Unit) = NeoThreads.onEngine {
        val c = runCatching { CardForm.startFrom(real) }.getOrNull()
        NeoThreads.runLater {
            if (c != null) poner(c, null, true)
            onListo(c != null)
        }
    }

    /** Algo ha cambiado.  [redibujar] si con eso cambian las casillas que hay. */
    fun tocada(redibujar: Boolean = false) {
        sinGuardar = true
        guardada = false
        apuntar()
        if (redibujar) serie++
        cambio++
    }

    fun aMano() {
        carta = carta.toAdvanced()
        tocada(true)
    }

    fun descartar() {
        sinGuardar = false
    }

    // ------------------------------------------------------------------
    // La foto
    // ------------------------------------------------------------------

    /** La foto elegida, de pie y ya reducida: una de 48 megapixeles no cabe entera en memoria. */
    fun leerFoto(bytes: ByteArray): ImageBitmap? = runCatching {
        val medidas = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, medidas)
        val mayor = maxOf(medidas.outWidth, medidas.outHeight)
        if (mayor <= 0) return@runCatching null
        var muestra = 1
        while (mayor / (muestra * 2) >= LADO_MAXIMO) muestra *= 2
        val leida = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = muestra }) ?: return@runCatching null
        val escala = minOf(1f, LADO_MAXIMO / maxOf(leida.width, leida.height).toFloat())
        val giro = PhotoTurn.degrees(bytes)
        if (escala == 1f && giro == 0) return@runCatching leida.asImageBitmap()
        val m = Matrix().apply {
            postScale(escala, escala)
            postRotate(giro.toFloat())
        }
        Bitmap.createBitmap(leida, 0, 0, leida.width, leida.height, m, true).asImageBitmap()
    }.onFailure { Log.w(TAG, "foto: $it") }.getOrNull()

    fun ponerFoto(nueva: ImageBitmap?) {
        foto = nueva
        fotoCambiada = true
        if (nueva == null) carta.wholePicture = false
        CardPicture.reset(carta)
        tocada()
    }

    // ------------------------------------------------------------------
    // El marco (decision 948)
    // ------------------------------------------------------------------

    /** Uno de los nuestros, o el cargado. */
    fun usarMarco(cual: String) {
        if (cual == CardFrame.OWN) {
            val m = marco ?: return
            CardFrame.useOwn(carta, PintorDeMarco.pixeles(m.asAndroidBitmap()))
        } else CardFrame.use(carta, cual)
        tocada(true)
    }

    fun cargarMarco(nuevo: ImageBitmap) {
        marco = PintorDeMarco.aMedida(nuevo.asAndroidBitmap()).asImageBitmap()
        marcoCambiado = true
        usarMarco(CardFrame.OWN)
    }

    /** Sube con cada movimiento de la foto: solo se repinta su recuadro (decision 928). */
    var encuadre by mutableIntStateOf(0)
        private set

    /** Arrastrarla y acercarla, en tanto por uno del recuadro. */
    fun moverFoto(dx: Float, dy: Float, zoom: Float) {
        val f = foto ?: return
        val w = f.width.toDouble()
        val h = f.height.toDouble()
        if (zoom != 1f) CardPicture.zoom(carta, w, h, carta.pictureZoom * zoom)
        CardPicture.drag(carta, w, h, dx.toDouble(), dy.toDouble())
        movida()
    }

    fun acercarFoto(zoom: Float) {
        val f = foto ?: return
        CardPicture.zoom(carta, f.width.toDouble(), f.height.toDouble(), zoom.toDouble())
        movida()
    }

    fun fotoComoEstaba() {
        CardPicture.reset(carta)
        movida()
    }

    private fun movida() {
        sinGuardar = true
        guardada = false
        apuntar()
        encuadre++
    }

    /** Al parar el dedo, la carta de al lado. */
    fun repintar() {
        cambio++
    }

    /** Un ejemplo de la ayuda, a la carta (decision 928). */
    fun anyadir(e: CardGuide.Example) {
        CardGuide.add(carta, e)
        tocada(true)
    }

    // ------------------------------------------------------------------
    // Como queda, y lo que le falta
    // ------------------------------------------------------------------

    private var pedida = 0

    fun revisar() {
        val mia = ++pedida
        val copia = carta.copy()
        val antes = editando?.name()
        val laFoto = foto
        val elMarco = marco
        NeoThreads.onEngine {
            val v = runCatching { retratar(copia, laFoto, elMarco) }.onFailure { Log.w(TAG, "vista: $it") }.getOrNull()
            NeoThreads.runLater { if (mia == pedida && v != null) vista = v }
            // Comprobarla monta una partida de mentira: si ya hay otro cambio, ni se empieza.
            if (mia != pedida) return@onEngine
            val malo = runCatching { CardForm.check(copia, antes) }
                .onFailure { Log.w(TAG, "revisar: $it") }.getOrDefault(emptyList<CardDoctor.Problem>())
            NeoThreads.runLater { if (mia == pedida) fallos = malo }
        }
    }

    private fun retratar(c: CustomCard, laFoto: ImageBitmap?, elMarco: ImageBitmap?): Vista {
        val reglas = CardForm.rules(c)
        val pt = CardForm.pt(c)?.split("/").orEmpty()
        val colores = reglas?.color?.color?.toInt() ?: 0
        val brief = CardBrief(
            nombre = c.cardName(),
            coste = CardForm.costSymbols(c).joinToString("") { "{$it}" },
            tipo = CardForm.typeLine(c),
            colores = colores,
            poder = pt.getOrElse(0) { "" },
            resistencia = pt.getOrElse(1) { "" },
            legendaria = reglas?.type?.isLegendary ?: false,
            texto = c.rulesText().joinToString("\n"),
        )
        val trazo = reglas?.let { runCatching { TypeIcons.pathFor(it.type) }.getOrNull() }
        val entera = c.wholePicture && laFoto != null
        if (PintorDeMarco.lleva(c, laFoto != null, elMarco != null)) return Vista(brief, CaraPropia(brief.tipo, null, trazo, c),
            PintorDeMarco.pintar(c, laFoto?.asAndroidBitmap(), elMarco?.asAndroidBitmap(), Bitmap.Config.ARGB_8888).asImageBitmap())
        return Vista(brief, CaraPropia(brief.tipo, if (entera) null else laFoto, trazo, c),
            if (entera && laFoto != null) CardImages.recortarFoto(c, laFoto.asAndroidBitmap()).asImageBitmap() else null)
    }

    // ------------------------------------------------------------------
    // Guardar y borrar
    // ------------------------------------------------------------------

    fun guardar(onAviso: (String) -> Unit) {
        if (ocupado) return
        ocupado = true
        val c = carta.copy()
        val antes = editando
        val laFoto = foto
        val conFoto = fotoCambiada
        val elMarco = marco
        val conMarco = marcoCambiado
        NeoThreads.onEngine {
            var error: String? = null
            var malo: List<CardDoctor.Problem> = emptyList()
            var ahora: CustomCards.Entry? = null
            try {
                malo = CustomCards.save(c, antes)
                if (CardDoctor.canSave(malo)) {
                    ahora = CustomCards.byName(c.cardName())
                    if (conFoto && ahora != null) guardarImagen(CustomCards.pictureFile(ahora), laFoto)
                    if (conMarco && ahora != null) guardarImagen(CustomCards.frameFile(ahora), elMarco)
                    ahora?.let { CardImages.cartaCambiada(it) }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "guardar", t)
                error = NeoText.get("custom.save.failed", t.message ?: t.javaClass.simpleName)
            }
            NeoThreads.runLater {
                ocupado = false
                val e = ahora
                if (error != null) onAviso(error)
                else if (e == null) fallos = malo
                else {
                    recargar()
                    abrir(e)
                    guardada = true
                }
            }
        }
    }

    private fun guardarImagen(fichero: java.io.File, nueva: ImageBitmap?) {
        if (nueva == null) {
            fichero.delete()
            return
        }
        fichero.outputStream().use { nueva.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** En que mazos esta, para decirlo antes de borrarla. */
    fun mazosCon(e: CustomCards.Entry, onListo: (List<String>) -> Unit) = NeoThreads.onEngine {
        val lista = runCatching { CustomCards.decksWith(e.paper()) }.getOrDefault(emptyList<String>())
        NeoThreads.runLater { onListo(lista) }
    }

    fun borrar(e: CustomCards.Entry, onListo: () -> Unit) = NeoThreads.onEngine {
        runCatching { CustomCards.delete(e) }.onFailure { Log.w(TAG, "borrar: $it") }
        NeoThreads.runLater {
            recargar()
            sinGuardar = false
            onListo()
        }
    }
}
