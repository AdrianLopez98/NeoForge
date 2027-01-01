package forge.neo.android.ui

import android.app.ActivityManager
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Log
import forge.neo.match.SignatureMotion
import forge.neo.match.SignatureSprite
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * LAS PIEZAS DE LOS EFECTOS (decision 844): chispas, tajos, llamas, plumas, ondas.
 *
 * Las dibuja el escritorio (`forge.neo.fx.SpriteBaker`) y aqui llegan ya hechas,
 * en `assets/efectos/<pieza>.webp` (`tools/dibujos-android.py`).  Pintarlas en el
 * telefono costaria entre 60 y 230 ms cada una; leerlas, unos pocos.  Son las
 * mismas, punto por punto, y la coreografia tambien: la del jar.
 *
 * Lo que hace que esto valga en un movil modesto:
 *
 *  - se leen en otro hilo y al TAMANYO QUE SE VAN A VER (`inSampleSize`): un ascua
 *    de 20 puntos no ocupa la memoria de una de 500;
 *  - la luz (rayos, ondas, resplandores) va en gris, una de cada, y se le da su
 *    color al leerla: asi no hacen falta siete copias;
 *  - se guardan con tope (20 MB, 8 en un movil con poca memoria) y se van las que
 *    llevan mas sin usarse;
 *  - y luego son un rectangulo con textura que se mueve ([PintorDePiezas]), y lo que es
 *    luz difusa y llena la pantalla, en un lienzo pequenyo que se estira ([LienzoDeLuz]).
 *
 * Todo desde el hilo de interfaz, salvo la lectura.
 */
internal object Piezas {

    /** Una pieza a un tamanyo.  Sin [bmp] todavia no ha llegado: no se ve, y nadie espera parado. */
    class Pieza internal constructor() {
        var bmp: Bitmap? = null
            internal set

        /** Donde cae en la imagen la base del dibujo, su (0,0). */
        var baseX = 0f
            internal set
        var baseY = 0f
            internal set
        var pxPorUnidad = 1f
            internal set
        internal var fallo = false

        /** Ya esta, o no va a estar nunca. */
        val lista: Boolean get() = bmp != null || fallo
    }

    private class Ficha(val baseX: Float, val baseY: Float, val pxPorUnidad: Float, val luz: Boolean)

    private const val CARPETA = "efectos"
    private const val TAG = "NeoEfectos"

    private var assets: AssetManager? = null
    private var tope = 20_000_000L
    private var pocaMemoria = false
    private val principal = Handler(Looper.getMainLooper())

    /** Al arrancar la app: solo apunta de donde leer. */
    fun iniciar(contexto: Context) {
        val app = contexto.applicationContext
        assets = app.assets
        val memoria = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        pocaMemoria = memoria?.isLowRamDevice == true
        if (pocaMemoria) tope = 8_000_000L
        // `isLowRamDevice` es casi solo Android Go; con 3 GB tambien se va justo.
        val info = ActivityManager.MemoryInfo()
        memoria?.getMemoryInfo(info)
        if (pocaMemoria || info.totalMem in 1..3_500_000_000L) Ritmo.justo = true
    }

    /** Dos hilos sin prisa, que se van solos cuando no hay nada que leer. */
    private val lectores = ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { tarea ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DEFAULT + android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE)
            tarea.run()
        }, "neo-piezas").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    /** Algo que hacer en esos hilos (las letras, tambien): lo que devuelve se entrega en el de interfaz. */
    fun <T> aparte(hacer: () -> T, luego: (T?) -> Unit) {
        lectores.execute {
            val r = runCatching(hacer).onFailure { Log.w(TAG, "no se ha podido pintar", it) }.getOrNull()
            principal.post { luego(r) }
        }
    }

    /** `nombre baseX baseY pxPorUnidad luz|-`, una por linea. */
    private val fichas: Map<String, Ficha> by lazy {
        val out = HashMap<String, Ficha>(160)
        runCatching {
            assets!!.open("$CARPETA/indice.txt").bufferedReader().useLines { lineas ->
                for (l in lineas) {
                    val p = l.trim().split(' ')
                    if (p.size == 5) out[p[0]] = Ficha(p[1].toFloat(), p[2].toFloat(), p[3].toFloat(), p[4] == "luz")
                }
            }
        }.onFailure { Log.e(TAG, "sin el indice de las piezas no hay efectos", it) }
        out
    }

    private val guardadas = LinkedHashMap<String, Pieza>(64, 0.75f, true)
    private var ocupado = 0L

    /** @param pxPorUnidad puntos de pantalla por unidad del dibujo (mide 100) cuando mas grande se va a ver */
    fun pedir(dibujo: SignatureSprite, pxPorUnidad: Double): Pieza {
        val base = dibujo.base()
        val ficha = fichas[base] ?: return Pieza().apply { fallo = true }
        val hace = pxPorUnidad * if (pocaMemoria) 0.6 else 1.0
        // Un poco mas grande que su imagen no se nota; el doble, si.
        var parte = 1
        while (parte < 8 && ficha.pxPorUnidad / (parte * 2) * 1.15 >= hace) parte *= 2
        val clave = dibujo.name + "@" + parte
        guardadas[clave]?.let { return it }
        // Una mayor ya leida tambien vale.  Si las cartas encogen (la mesa se llena), sin
        // esto se volvia a leer casi todo en mitad de un destello, y salia incompleto.
        var mayor = parte / 2
        while (mayor >= 1) {
            guardadas[dibujo.name + "@" + mayor]?.let { if (it.bmp != null) return it }
            mayor /= 2
        }
        val pieza = Pieza()
        guardadas[clave] = pieza
        aparte({ leer(base, parte, ficha, dibujo) }) { bmp ->
            if (bmp == null) {
                pieza.fallo = true
            } else {
                pieza.baseX = ficha.baseX / parte
                pieza.baseY = ficha.baseY / parte
                pieza.pxPorUnidad = ficha.pxPorUnidad / parte
                pieza.bmp = bmp
                if (guardadas[clave] === pieza) {
                    ocupado += bmp.byteCount
                    recortar(pieza)
                }
            }
        }
        return pieza
    }

    /**
     * Cuanto se va a ver estirada, si se pinta a ese tamanyo.  La luz viene pequenya
     * (es un degradado): una onda de punta a punta de la mesa va estirada ocho veces.
     */
    fun estirada(dibujo: SignatureSprite, pxPorUnidad: Double): Double =
        fichas[dibujo.base()]?.let { pxPorUnidad / it.pxPorUnidad } ?: 0.0

    private fun leer(base: String, parte: Int, ficha: Ficha, dibujo: SignatureSprite): Bitmap {
        val o = BitmapFactory.Options().apply { inSampleSize = parte }
        val leida = assets!!.open("$CARPETA/$base.webp").use { BitmapFactory.decodeStream(it, null, o) }
            ?: error("no se puede leer $base")
        val bmp = if (!ficha.luz) leida else {
            val w = leida.width
            val h = leida.height
            val px = IntArray(w * h)
            leida.getPixels(px, 0, w, 0, 0, w, h)
            leida.recycle()
            forge.neo.fx.SpriteBaker.colour(
                px, w, ficha.baseX / parte.toDouble(), ficha.baseY / parte.toDouble(), ficha.pxPorUnidad / parte.toDouble(), dibujo,
            )
            Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }
        // Con versiones reducidas en la grafica: encogida no parpadea, y se lee mas deprisa.
        bmp.setHasMipMap(true)
        // Y que suba ya, no en el primer fotograma en que se vea.
        bmp.prepareToDraw()
        return bmp
    }

    /** Suelta las que llevan mas sin pedirse.  Si un efecto usa una, sigue viva hasta que acabe. */
    private fun recortar(menos: Pieza?) {
        val it = guardadas.values.iterator()
        while (ocupado > tope && it.hasNext()) {
            val p = it.next()
            val b = p.bmp
            if (p === menos || b == null) continue
            ocupado -= b.byteCount
            it.remove()
        }
    }

    /** Android pide memoria, o la app se va a segundo plano: se vuelven a leer en un momento. */
    fun soltar() {
        val antes = tope
        tope = 0
        recortar(null)
        tope = antes
    }

    /** Para las pruebas. */
    fun resumen(): String = "${guardadas.size} piezas, ${ocupado / 1024} KB"

    /**
     * Pide las piezas de unas cuantas coreografias sin pintarlas, para tenerlas cuando
     * hagan falta.  La cuenta de lo grandes que se van a ver, en otro hilo: con veinte
     * de una vez se notaria.
     *
     * @param cuales nacen y mueren en ese hilo: tienen memoria, y no se comparten
     */
    fun preparar(segundos: (SignatureMotion) -> Double, cuales: () -> List<SignatureMotion>, momento: (SignatureMotion, Double, DoubleArray) -> Unit) {
        aparte({
            // Aqui se lee tambien el indice, si nadie lo ha leido antes.
            fichas.size
            val largos = LinkedHashMap<SignatureSprite, Double>()
            for (m in cuales()) {
                val l = PintorDePiezas.masLargas(m.count(), segundos(m)) { t, out -> momento(m, t, out) }
                for (i in l.indices) largos.merge(m.sprite(i), l[i], ::max)
            }
            largos
        }) { largos -> largos?.forEach { (dibujo, largo) -> pedir(dibujo, largo / SignatureSprite.UNIT) } }
    }
}

/**
 * EL PINTOR DE UNA COREOGRAFIA (`SignatureMotion`, del jar): la entrada de un
 * comandante, su firma, un hechizo famoso, un destello.  Por pieza y fotograma,
 * una matriz y una opacidad; ni un objeto nuevo.
 *
 * @param segundos lo que dura; con [momento] se mira de antemano lo grande que se
 *   va a ver cada pieza, para leerla a ese tamanyo
 * @param clave si hay muchas iguales (los destellos de una clase, a un tamanyo), esa
 *   cuenta se hace una vez: son 29 miradas por pieza, y en una limpieza nacen doce
 */
internal class PintorDePiezas(
    coreografia: SignatureMotion,
    segundos: Double,
    clave: String? = null,
    momento: (Double, DoubleArray) -> Unit,
) {
    private val n = coreografia.count()

    /** Lo que deja `SignatureMotion.frame`. */
    val pose = DoubleArray(n * SignatureMotion.STRIDE)
    private val delante = BooleanArray(n) { coreografia.inFront(it) }
    private val piezas: Array<Piezas.Pieza>

    /** Las que se ven tan estiradas que en un lienzo pequenyo salen igual. */
    private val difusas = BooleanArray(n)

    init {
        val largos = largos(coreografia, segundos, clave, momento)
        piezas = Array(n) {
            val px = largos[it] / SignatureSprite.UNIT
            difusas[it] = Piezas.estirada(coreografia.sprite(it), px) >= DIFUSA
            Piezas.pedir(coreografia.sprite(it), px)
        }
    }

    fun listas(): Boolean = piezas.all { it.lista }

    /** Si se ve ahora alguna de las difusas. */
    fun hayDifusas(deDelante: Boolean): Boolean {
        for (i in 0 until n) {
            if (difusas[i] && delante[i] == deDelante && pose[i * SignatureMotion.STRIDE + SignatureMotion.ALPHA] >= 0.004) return true
        }
        return false
    }

    /** Cuales: todas, las difusas (van en el [LienzoDeLuz]) o el resto. */
    enum class Cuales { TODAS, DIFUSAS, NITIDAS }

    /** Las de delante de la carta, o las de detras, donde dice [pose]. */
    fun pintar(c: Canvas, lasDeDelante: Boolean, cuales: Cuales = Cuales.TODAS) {
        for (i in 0 until n) {
            if (delante[i] != lasDeDelante || (cuales != Cuales.TODAS && difusas[i] != (cuales == Cuales.DIFUSAS))) continue
            val o = i * SignatureMotion.STRIDE
            val alfa = pose[o + SignatureMotion.ALPHA]
            val largo = pose[o + SignatureMotion.LEN]
            if (alfa < 0.004 || largo < 1) continue
            val p = piezas[i]
            val bmp = p.bmp ?: continue
            val giro = Math.toRadians(pose[o + SignatureMotion.ROT])
            val cos = cos(giro).toFloat()
            val sin = sin(giro).toFloat()
            val sy = (largo / SignatureSprite.UNIT).toFloat() / p.pxPorUnidad
            val sx = sy * pose[o + SignatureMotion.FLIP].toFloat()
            // La base del dibujo, en su sitio; girado y escalado alrededor de ella.
            valores[0] = cos * sx
            valores[1] = -sin * sy
            valores[2] = pose[o + SignatureMotion.X].toFloat() - cos * sx * p.baseX + sin * sy * p.baseY
            valores[3] = sin * sx
            valores[4] = cos * sy
            valores[5] = pose[o + SignatureMotion.Y].toFloat() - sin * sx * p.baseX - cos * sy * p.baseY
            matriz.setValues(valores)
            pincel.alpha = (min(1.0, alfa) * 255 + 0.5).toInt()
            c.drawBitmap(bmp, matriz, pincel)
        }
    }

    companion object {
        // Uno para todos: solo se pinta desde el hilo de interfaz.
        private val matriz = Matrix()
        private val valores = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        private val pincel = Paint(Paint.FILTER_BITMAP_FLAG)

        /** Estirada mas de esto, una pieza no pierde nada en un lienzo de un cuarto. */
        private const val DIFUSA = 2.5

        /** Por clase de destello, lo mas largo que se ve cada dibujo. */
        private val sabidos = HashMap<String, Map<String, Double>>()

        private fun largos(m: SignatureMotion, segundos: Double, clave: String?, momento: (Double, DoubleArray) -> Unit): DoubleArray {
            val n = m.count()
            clave?.let { sabidos[it] }?.let { s ->
                val out = DoubleArray(n) { s[m.sprite(it).name] ?: -1.0 }
                if (out.none { it < 0 }) return out
            }
            val out = masLargas(n, segundos, momento)
            if (clave != null) {
                if (sabidos.size > 150) sabidos.clear()
                val s = HashMap<String, Double>(sabidos[clave] ?: emptyMap())
                for (i in 0 until n) s.merge(m.sprite(i).name, out[i], ::max)
                sabidos[clave] = s
            }
            return out
        }

        /** Lo mas largo que se ve cada pieza en toda su vida. */
        fun masLargas(n: Int, segundos: Double, momento: (Double, DoubleArray) -> Unit): DoubleArray {
            val out = DoubleArray(n)
            val pose = DoubleArray(n * SignatureMotion.STRIDE)
            val miradas = 28
            for (k in 0..miradas) {
                momento(segundos * k / miradas, pose)
                for (i in 0 until n) {
                    if (pose[i * SignatureMotion.STRIDE + SignatureMotion.ALPHA] > 0.02) {
                        out[i] = max(out[i], pose[i * SignatureMotion.STRIDE + SignatureMotion.LEN])
                    }
                }
            }
            return out
        }
    }
}

/**
 * SI EL MOVIL VA JUSTO: porque tiene poca memoria, o porque lo dicen los propios
 * efectos (mientras corre una entrada o un hechizo de los grandes se mira cuanto
 * tarda cada fotograma, y uno de cada tres ha llegado tarde).  Entonces se quedan
 * menos cartas ardiendo a la vez ([Fantasmas]), que es lo que mas pesa: cada una es
 * una carta entera que hay que componer.  No se guarda: es de esta sesion.
 */
internal object Ritmo {
    var justo = false
        internal set
    private var anterior = -1L
    private var vistos = 0
    private var tarde = 0

    fun empezar() {
        anterior = -1L
        vistos = 0
        tarde = 0
    }

    fun fotograma(ahora: Long) {
        // Dos efectos a la vez lo cuentan una vez.
        if (ahora == anterior) return
        if (anterior > 0) {
            vistos++
            // 40 fotogramas por segundo: por debajo ya se nota.
            if (ahora - anterior > 25_000_000L) tarde++
        }
        anterior = ahora
    }

    fun acabar() {
        // No se desdice: a la siguiente, mas ligera, le iria bien y volveriamos a empezar.
        if (vistos >= 20 && tarde * 3 > vistos) justo = true
        if (vistos > 0) Log.d("NeoEfectos", "ritmo: $tarde de $vistos fotogramas tarde" + (if (justo) ", se aligera" else "") + "; " + Piezas.resumen())
    }
}
