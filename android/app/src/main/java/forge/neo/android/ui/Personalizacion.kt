package forge.neo.android.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * LA PERSONALIZACION: el tapete de la mesa y el fondo de los menus (24-09-2026).
 *
 * Pedido para publicar: *"poder elegir minimo tapete y background general, un
 * este de personalizacion como en PC y que importes imagenes"*.
 *
 * ## El tapete es EL DEL PC, clave y carpeta
 *
 * El modelo es `forge.neo.look.NeoLook` del escritorio (regla 2.2): la misma
 * clave `playmat` en `neo.properties`, los mismos cinco fondos de Forge con los
 * mismos identificadores (`skin:bg_match.jpg`) y los importados en la misma
 * carpeta (`neo/playmats`, con id `file:<nombre>`).  Asi un tapete elegido en
 * el PC sale puesto en el movil cuando se comparte la carpeta de datos
 * (decision 129), y al reves.
 *
 * Se llama a `NeoLook.playmatsDir()`, `root()` e `importInto()` y a nada mas
 * de alli:
 * `LookItem` lleva un `javafx.scene.image.Image` dentro, y aqui no hay JavaFX.
 * Los metodos que usamos no lo tocan nunca (solo `image()`), asi que la clase
 * carga sin el - el mismo caso que `DeckEditor` en la decision 27.  Aun asi
 * todo va en `runCatching`: un tapete no puede tirar la aplicacion.
 *
 * ## El fondo de los menus es solo de Android, de momento
 *
 * El PC no lo tiene.  Clave nueva, `menuBackground`, y carpeta hermana,
 * `neo/backgrounds`, con la misma forma de identificadores: si el escritorio
 * lo anyade algun dia, basta con que lea lo mismo.
 *
 * ## "Ninguno" es lo de siempre, y es lo de fabrica
 *
 * La mesa oscura (`ArenaFondo`) sobre la que se decidio toda la estetica.  Un
 * tapete con textura compite con el arte de las cartas, asi que es una
 * eleccion y no lo que te encuentras puesto - el mismo criterio que el PC.
 */
object Personalizacion {

    /** La del PC: `NeoLook.PLAYMAT`. */
    const val TAPETE = "playmat"

    /** Solo de Android por ahora (ver arriba). */
    const val FONDO = "menuBackground"

    /**
     * La del PC: `NeoLook.SLEEVE`.  El dorso de TU biblioteca (decision 136).
     * Mismos ids que alli: `sprite:sleeve:N` para las de Forge, contadas de
     * corrido por las dos hojas, y `file:<nombre>` para las importadas.
     */
    const val FUNDA = "sleeve"

    const val NINGUNO = "none"

    /**
     * AL AZAR EN CADA PARTIDA (decision 686; itch.io, 16-11-2026), tapete y
     * funda.  El mismo valor que el PC (`NeoLook.RANDOM`).  Lo sorteado vive
     * en [tapeteSorteado] / [fundaSorteada] y se vuelve a sortear en cada
     * partida ([nuevaPartida], desde `MatchHub.asociarUi`, o sea `openView`).
     */
    const val AZAR = "random"

    enum class Tipo { TAPETE, FONDO, FUNDA }

    /** @param recorte si la imagen es una casilla de una hoja de sprites. */
    data class Opcion(
        val id: String,
        val nombre: String,
        val fichero: File?,
        val importada: Boolean,
        val recorte: android.graphics.Rect? = null,
    )

    /** Lo elegido, observable: la mesa y el menu se repintan al cambiarlo. */
    var tapete by mutableStateOf(NINGUNO)
        private set
    var fondo by mutableStateOf(NINGUNO)
        private set
    var funda by mutableStateOf(NINGUNO)
        private set

    /** Lo que ha salido al azar para esta partida (decision 686). */
    private var tapeteSorteado by mutableStateOf(NINGUNO)
    private var fundaSorteada by mutableStateOf(NINGUNO)

    /**
     * Lo que se USA ahora: lo elegido, o lo sorteado si se eligio "al azar".
     * La mesa pinta esto; Personalizar marca [elegido].
     */
    fun enUso(tipo: Tipo): String {
        val id = elegido(tipo)
        if (id != AZAR) return id
        return when (tipo) {
            Tipo.TAPETE -> tapeteSorteado
            Tipo.FUNDA -> fundaSorteada
            Tipo.FONDO -> NINGUNO
        }
    }

    /**
     * Partida nueva: vuelve a sortear lo que este al azar.  Fuera del hilo de
     * interfaz (las fundas de Forge se recortan de sus hojas la primera vez) y
     * se publica en el de interfaz.  El tapete nunca sale "ninguno": al azar
     * es querer uno.  La funda "Clasica" si vale, es una funda.
     */
    fun nuevaPartida() {
        if (elegido(Tipo.TAPETE) != AZAR && elegido(Tipo.FUNDA) != AZAR) return
        Thread({
            // Sin las ocultas (decision 745), salvo que esten todas ocultas.
            val tapete = runCatching {
                visibles(Tipo.TAPETE, opciones(Tipo.TAPETE).filter { it.id != NINGUNO }).randomOrNull()?.id
            }.getOrNull() ?: NINGUNO
            val funda = runCatching {
                visibles(Tipo.FUNDA, opciones(Tipo.FUNDA)).randomOrNull()?.id
            }.getOrNull() ?: NINGUNO
            forge.neo.android.engine.NeoThreads.runLater {
                tapeteSorteado = tapete
                fundaSorteada = funda
            }
        }, "neo-azar").apply { isDaemon = true }.start()
    }

    /**
     * OCULTAR LAS DE FABRICA (decision 745; Discord, 28-11-2026: *"Can unwanted
     * preset sleeves be deleted ... random can pick from only the ones you do
     * want"*).  Las de Forge no se borran: se ocultan, en el mismo ajuste que el
     * PC (`NeoLook.isHiddenId`, del jar).  Una oculta solo deja de salir al
     * azar; si la tienes puesta, se sigue usando.
     */
    fun oculta(tipo: Tipo, id: String): Boolean =
        tipo != Tipo.FONDO && runCatching { forge.neo.look.NeoLook.isHiddenId(clave(tipo), id) }.getOrDefault(false)

    /** Se puede ocultar: de Forge, no tuya, no "ninguno"/"Clasica", y no un fondo del menu. */
    fun ocultable(tipo: Tipo, o: Opcion): Boolean =
        tipo != Tipo.FONDO && !o.importada && runCatching { forge.neo.look.NeoLook.canHideId(o.id) }.getOrDefault(false)

    fun ocultar(tipo: Tipo, id: String, si: Boolean) {
        runCatching { forge.neo.look.NeoLook.setHiddenId(clave(tipo), id, si) }
        version++
    }

    /** Lo que puede salir al azar: sin las ocultas, o todo si no queda nada. */
    private fun visibles(tipo: Tipo, todas: List<Opcion>): List<Opcion> =
        todas.filter { !oculta(tipo, it.id) }.ifEmpty { todas }

    /** Sube al importar o borrar, para que las listas se vuelvan a leer. */
    var version by mutableIntStateOf(0)
        private set

    private var cargado = false

    /**
     * Lee lo guardado.  Se llama desde el menu y no antes: `NeoSettings` pide
     * `ForgeConstants` para saber donde esta su fichero, y eso no existe hasta
     * que el motor ha arrancado (ver [Ajustes]).
     */
    fun cargar() {
        if (cargado) return
        cargado = true
        tapete = Ajustes.leer(TAPETE, NINGUNO)
        fondo = Ajustes.leer(FONDO, NINGUNO)
        funda = Ajustes.leer(FUNDA, NINGUNO)
        nuevaPartida()
    }

    fun elegido(tipo: Tipo) = when (tipo) {
        Tipo.TAPETE -> tapete
        Tipo.FONDO -> fondo
        Tipo.FUNDA -> funda
    }

    fun elegir(tipo: Tipo, id: String) {
        when (tipo) {
            Tipo.TAPETE -> tapete = id
            Tipo.FONDO -> fondo = id
            Tipo.FUNDA -> funda = id
        }
        Ajustes.escribir(clave(tipo), id)
        if (id == AZAR) nuevaPartida()
    }

    private fun clave(tipo: Tipo) = when (tipo) {
        Tipo.TAPETE -> TAPETE
        Tipo.FONDO -> FONDO
        Tipo.FUNDA -> FUNDA
    }

    // -----------------------------------------------------------------------
    // Que hay para elegir
    // -----------------------------------------------------------------------

    /**
     * Los fondos de Forge con nombre de persona.  El PC los llama por el
     * fichero ("bg match"); aqui se ven en una rejilla y "bg match" no dice
     * nada.  Mismos identificadores, que es lo que viaja al fichero.
     */
    private val DE_FORGE = linkedMapOf(
        "bg_match.jpg" to marca("Piedra"),
        "bg_texture.jpg" to marca("Mosaico"),
        "bg_day.jpg" to marca("D\u00eda"),
        "bg_night.jpg" to marca("Noche"),
        "bg_space.png" to marca("Espacio"),
    )

    private val ninguno get() = Opcion(NINGUNO, tr("Ninguno"), null, false)

    fun opciones(tipo: Tipo): List<Opcion> {
        val importadas = runCatching { importadasEn(carpeta(tipo)) }.getOrDefault(emptyList())
        if (tipo == Tipo.FUNDA) {
            return listOf(Opcion(NINGUNO, "Cl\u00e1sica", null, false)) + importadas + fundasDeForge()
        }
        val deForge = DE_FORGE.mapNotNull { (fichero, nombre) ->
            val f = runCatching { File(forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR, fichero) }
                .getOrNull()
            if (f != null && f.isFile) Opcion("skin:" + fichero, tr(nombre), f, false) else null
        }
        // Las tuyas primero: si te has molestado en traer una, no tiene
        // sentido que quede detras de las de fabrica.  Igual que el PC.
        return listOf(ninguno) + importadas + deForge
    }

    /** El fichero de lo elegido, o null para "ninguno" o si ya no esta. */
    fun ficheroDe(tipo: Tipo, id: String): File? = runCatching {
        when {
            id.startsWith("file:") -> File(carpeta(tipo), id.removePrefix("file:"))
            id.startsWith("skin:") -> File(
                forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR, id.removePrefix("skin:"))
            else -> null
        }?.takeIf { it.isFile }
    }.getOrNull()

    /**
     * Lo elegido como opcion completa (con su recorte si es un sprite), o null
     * para "ninguno" o si ya no esta.
     */
    fun opcionDe(tipo: Tipo, id: String): Opcion? = when {
        id == NINGUNO -> null
        id.startsWith("sprite:") -> fundasDeForge().firstOrNull { it.id == id }
        else -> ficheroDe(tipo, id)?.let { Opcion(id, it.nameWithoutExtension, it, id.startsWith("file:")) }
    }

    /**
     * LA FUNDA DE UN RIVAL: la que le reparte el motor (`PlayerView.getSleeveIndex`),
     * igual que el PC (`NeoLook.builtInSleeve`).  Null si no hay hoja.
     */
    fun fundaDeRival(indice: Int): Opcion? {
        val todas = fundasDeForge()
        if (todas.isEmpty() || indice < 0) return null
        return todas[Math.floorMod(indice, todas.size)]
    }

    /**
     * LAS FUNDAS DE FORGE, recortadas de sus dos hojas como hace el PC
     * (`forge.neo.look.Sprites`): casillas de 360x500, contadas de corrido, y
     * **saltando las que tienen el centro transparente**, que son huecos de la
     * hoja.  Con la misma cuenta, `sprite:sleeve:7` es la misma funda en los dos.
     *
     * Aqui no se puede llamar a `Sprites`: lee con `javax.imageio`, que Android
     * no tiene.  Se mira la hoja reducida a un cuarto - de sobra para ver si un
     * centro es transparente - y se recuerda.
     */
    @Volatile private var fundasCache: List<Opcion>? = null

    fun fundasDeForge(): List<Opcion> {
        fundasCache?.let { return it }
        val out = ArrayList<Opcion>()
        runCatching {
            val dir = forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR
            for (nombre in listOf(
                forge.localinstance.properties.ForgeConstants.SPRITE_SLEEVES_FILE,
                forge.localinstance.properties.ForgeConstants.SPRITE_SLEEVES2_FILE,
            )) {
                val f = File(dir, nombre)
                if (!f.isFile) continue
                val muestra = 4
                val hoja = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = muestra })
                    ?: continue
                val w = 360
                val h = 500
                var y = 0
                while ((y + h) / muestra <= hoja.height) {
                    var x = 0
                    while ((x + w) / muestra <= hoja.width) {
                        val cx = ((x + w / 2) / muestra).coerceAtMost(hoja.width - 1)
                        val cy = ((y + h / 2) / muestra).coerceAtMost(hoja.height - 1)
                        if ((hoja.getPixel(cx, cy) ushr 24) != 0) {
                            val n = out.size
                            out.add(Opcion("sprite:sleeve:" + n, (n + 1).toString(), f, false,
                                android.graphics.Rect(x, y, x + w, y + h)))
                        }
                        x += w
                    }
                    y += h
                }
                hoja.recycle()
            }
        }
        fundasCache = out
        return out
    }

    private fun carpeta(tipo: Tipo): File = when (tipo) {
        Tipo.FUNDA -> forge.neo.look.NeoLook.sleevesDir()
        Tipo.TAPETE -> forge.neo.look.NeoLook.playmatsDir()
        Tipo.FONDO -> File(forge.neo.look.NeoLook.root(), "backgrounds").also { it.mkdirs() }
    }

    private fun importadasEn(dir: File): List<Opcion> =
        (dir.listFiles() ?: emptyArray()).filter { it.isFile && esImagen(it.name) }.sortedBy { it.name }
            .map { Opcion("file:" + it.name, it.nameWithoutExtension.replace('_', ' ').replace('-', ' '), it, true) }

    private fun esImagen(nombre: String): Boolean {
        val n = nombre.lowercase()
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") ||
            n.endsWith(".gif") || n.endsWith(".bmp")
    }

    // -----------------------------------------------------------------------
    // Importar y borrar
    // -----------------------------------------------------------------------

    /**
     * Trae una imagen elegida con el selector del sistema y la deja elegida.
     *
     * Se COPIA, como en el PC: guardar la ruta del jugador dejaria un tapete
     * roto el dia que borre la foto de la galeria.  El selector entrega un
     * `content://`, que no es un fichero, asi que pasa por uno temporal y de
     * ahi entra por `NeoLook.importInto`, que es quien pone el nombre libre y
     * quita las comas.
     *
     * @return null si ha ido bien; si no, que decirle al jugador.
     */
    suspend fun importar(ctx: Context, uri: Uri, tipo: Tipo): String? {
        val (id, fallo) = copiar(ctx, uri, carpeta(tipo))
        if (id != null) withContext(Dispatchers.Main) {
            version++
            elegir(tipo, id)
        }
        return fallo
    }

    /**
     * Copia la imagen en [dir] y devuelve su id (`file:<nombre>`), o el fallo
     * que decirle al jugador.  Lo comparten los fondos y las caras de los
     * rivales, que se eligen en otro sitio.
     */
    private suspend fun copiar(ctx: Context, uri: Uri, dir: File): Pair<String?, String?> =
        withContext(Dispatchers.IO) {
        try {
            val nombre = nombreDe(ctx, uri)
            if (!esImagen(nombre)) return@withContext null to tr("Eso no parece una imagen ({0}).", nombre)
            val temporal = File(ctx.cacheDir, nombre)
            ctx.contentResolver.openInputStream(uri)?.use { entrada ->
                temporal.outputStream().use { entrada.copyTo(it) }
            } ?: return@withContext null to tr("No se ha podido abrir la imagen.")
            // Que se pueda leer ANTES de darla por buena: un fichero que no
            // decodifica seria un tapete negro sin explicacion.
            val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temporal.path, limites)
            if (limites.outWidth <= 0) {
                temporal.delete()
                return@withContext null to tr("Esa imagen no se puede leer.")
            }
            val item = forge.neo.look.NeoLook.importInto(dir, temporal)
            temporal.delete()
            if (item == null) return@withContext null to tr("No se ha podido copiar la imagen.")
            item.id to null
        } catch (e: Throwable) {
            Log.e("NeoLook", "importar", e)
            null to tr("No se ha podido importar: {0}", e.message ?: e.javaClass.simpleName)
        }
    }

    // -----------------------------------------------------------------------
    // Las caras de los rivales (decision 197)
    // -----------------------------------------------------------------------

    /**
     * Las caras para un rival: las tuyas (la carpeta `neo/avatars` del PC) y
     * las de la hoja de Forge.  Los ids son los del PC (`file:<nombre>`,
     * `sprite:avatar:N`), que es lo que se guarda en `rivalAvatars`.
     */
    fun caras(): List<Opcion> =
        runCatching { importadasEn(forge.neo.look.NeoLook.avatarsDir()) }.getOrDefault(emptyList()) +
            carasDeForge()

    /** La cara con ese id, o null si no hay (o ya no esta: un fichero borrado). */
    fun opcionDeCara(id: String?): Opcion? = when {
        id.isNullOrEmpty() -> null
        id.startsWith("sprite:avatar:") -> carasDeForge().firstOrNull { it.id == id }
        id.startsWith("file:") -> runCatching {
            File(forge.neo.look.NeoLook.avatarsDir(), id.removePrefix("file:")).takeIf { it.isFile }
        }.getOrNull()?.let { Opcion(id, it.nameWithoutExtension, it, true) }
        else -> null
    }

    /**
     * TU CARA (decision 303): la de tu chapa en la mesa, con la clave del PC
     * (`NeoLook.AVATAR`) y los mismos ids que las de los rivales.  Sin elegir,
     * vacia: la chapa de siempre, como un rival sin cara.  Si la elegida era una
     * imagen tuya que ya no esta, tambien vacia.
     */
    fun miCara(): String {
        val id = runCatching { forge.neo.NeoSettings.get(forge.neo.look.NeoLook.AVATAR, "") }.getOrDefault("")
        return if (id.isNullOrEmpty() || opcionDeCara(id) == null) "" else id
    }

    fun ponerMiCara(id: String) {
        runCatching {
            forge.neo.NeoSettings.set(forge.neo.look.NeoLook.AVATAR, id)
            forge.neo.NeoSettings.save()
        }
    }

    /** Trae una imagen para la cara de un rival.  Devuelve (id, fallo). */
    suspend fun importarCara(ctx: Context, uri: Uri): Pair<String?, String?> {
        val resultado = copiar(ctx, uri, forge.neo.look.NeoLook.avatarsDir())
        if (resultado.first != null) withContext(Dispatchers.Main) { version++ }
        return resultado
    }

    @Volatile private var carasCache: List<Opcion>? = null

    /**
     * LOS AVATARES DE FORGE, recortados de `sprite_avatars.png` como hace el PC
     * (`forge.neo.look.Sprites`): casillas de 100x100, **saltando la de arriba
     * a la izquierda** (no es un avatar) y las de centro transparente (huecos de
     * la hoja).  Con la misma cuenta, `sprite:avatar:7` es la misma cara en los
     * dos, y es el numero que se le pasa al motor.
     */
    fun carasDeForge(): List<Opcion> {
        carasCache?.let { return it }
        val out = ArrayList<Opcion>()
        runCatching {
            val f = File(
                forge.localinstance.properties.ForgeConstants.DEFAULT_SKINS_DIR,
                forge.localinstance.properties.ForgeConstants.SPRITE_AVATARS_FILE,
            )
            if (f.isFile) {
                val muestra = 4
                val hoja = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = muestra })
                if (hoja != null) {
                    val lado = 100
                    var y = 0
                    while ((y + lado) / muestra <= hoja.height) {
                        var x = 0
                        while ((x + lado) / muestra <= hoja.width) {
                            val cx = ((x + lado / 2) / muestra).coerceAtMost(hoja.width - 1)
                            val cy = ((y + lado / 2) / muestra).coerceAtMost(hoja.height - 1)
                            if (!(x == 0 && y == 0) && (hoja.getPixel(cx, cy) ushr 24) != 0) {
                                val n = out.size
                                out.add(Opcion("sprite:avatar:" + n, (n + 1).toString(), f, false,
                                    android.graphics.Rect(x, y, x + lado, y + lado)))
                            }
                            x += lado
                        }
                        y += lado
                    }
                    hoja.recycle()
                }
            }
        }
        carasCache = out
        return out
    }

    /** Solo las importadas; las de Forge no se borran.  Si era la puesta, se quita. */
    fun borrar(tipo: Tipo, o: Opcion) {
        if (!o.importada) return
        runCatching { o.fichero?.delete() }
        imagenes.evictAll()
        if (elegido(tipo) == o.id) elegir(tipo, NINGUNO)
        version++
    }

    private fun nombreDe(ctx: Context, uri: Uri): String {
        val nombre = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        return (nombre ?: ("imagen." + (ctx.contentResolver.getType(uri)?.substringAfter('/') ?: "png")))
            .replace('/', '_')
    }

    // -----------------------------------------------------------------------
    // Leer las imagenes, con techo
    // -----------------------------------------------------------------------

    /**
     * Un tapete es una foto de 4000 px de lado, y la pantalla mide 2400: se
     * decodifica ya reducido (`inSampleSize`) y se guarda.  Sin eso, una foto
     * de la camara son 60 MB de memoria para pintar el fondo.
     */
    private val imagenes = LruCache<String, ImageBitmap>(24)

    internal fun decodificar(f: File, ladoMax: Int, recorte: android.graphics.Rect? = null): ImageBitmap? {
        val clave = f.path + "@" + ladoMax + "@" + f.lastModified() + "@" + recorte
        imagenes.get(clave)?.let { return it }
        if (recorte != null) return runCatching {
            // Solo la casilla, sin decodificar la hoja entera.
            var muestra = 1
            while (maxOf(recorte.width(), recorte.height()) / (muestra * 2) >= ladoMax) muestra *= 2
            @Suppress("DEPRECATION")
            val lector = android.graphics.BitmapRegionDecoder.newInstance(f.path, false)
            try {
                lector?.decodeRegion(recorte, BitmapFactory.Options().apply { inSampleSize = muestra })
                    ?.asImageBitmap()
            } finally {
                lector?.recycle()
            }
        }.getOrNull()?.also { imagenes.put(clave, it) }
        return runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var muestra = 1
            while (maxOf(o.outWidth, o.outHeight) / (muestra * 2) >= ladoMax) muestra *= 2
            BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = muestra })
                ?.asImageBitmap()
        }.getOrNull()?.also { imagenes.put(clave, it) }
    }
}

/** La imagen de una opcion (fichero entero o casilla de una hoja), fuera del hilo de interfaz. */
@Composable
internal fun imagenDeOpcion(o: Personalizacion.Opcion?, ladoMax: Int): ImageBitmap? {
    val estado by produceState<ImageBitmap?>(null, o?.id, o?.fichero?.path, ladoMax) {
        val f = o?.fichero
        value = if (f == null) null else withContext(Dispatchers.IO) {
            Personalizacion.decodificar(f, ladoMax, o.recorte)
        }
    }
    return estado
}

/** La imagen de un fichero, cargada fuera del hilo de interfaz. */
@Composable
internal fun imagenDeFondo(f: File?, ladoMax: Int): ImageBitmap? {
    val estado by produceState<ImageBitmap?>(null, f?.path, ladoMax) {
        value = if (f == null) null else withContext(Dispatchers.IO) { Personalizacion.decodificar(f, ladoMax) }
    }
    return estado
}

/**
 * EL FONDO: la imagen elegida, o la mesa de siempre.
 *
 * Con imagen lleva un velo oscuro encima, y no es opcional: el texto de los
 * menus y las cartas de la mesa se disenyaron sobre `Neo.Mesa`, y una foto a
 * plena luz se come los rotulos claros.  Mas velo en la mesa que en el menu
 * porque ahi compite con el arte de las cartas.
 */
@Composable
internal fun FondoPersonal(tipo: Personalizacion.Tipo, modifier: Modifier = Modifier) {
    val id = Personalizacion.enUso(tipo)
    val fichero = if (id == Personalizacion.NINGUNO) null else Personalizacion.ficheroDe(tipo, id)
    val imagen = imagenDeFondo(fichero, 1920)
    if (imagen == null) {
        ArenaFondo(modifier)
        return
    }
    Box(modifier) {
        Image(imagen, contentDescription = null, modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop)
        val velo = if (tipo == Personalizacion.Tipo.TAPETE) 0.50f else 0.42f
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(Neo.Mesa.copy(alpha = velo * 0.7f), Neo.Mesa.copy(alpha = minOf(1f, velo * 1.6f))),
                ),
            ),
        )
    }
}
