package forge.neo.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * LA ILUSTRACION DE CADA MODO EN EL MENU (24-09-2026).
 *
 * Hasta hoy las once tarjetas llevaban **el mismo rombo dorado**: el emblema
 * salia del numero de colores del modo, y como casi todos son de dos colores,
 * casi todos eran el mismo poligono.  Con eso el menu se leia como una rejilla
 * de huecos por rellenar - lo que Ana llamo *"parece placeholder"* -, y el modo
 * no se reconocia de reojo, que era justo para lo que estaba el emblema.
 *
 * Ahora cada modo tiene **un dibujo que dice de que va**: una corona para
 * Commander, una montanya con su camino para Ascenso, un castillo para Quest,
 * una brujula para la Aventura, tres cartas en abanico para el Draft, un sobre
 * cerrado para el Sellado, una pieza de puzzle...  Mismo criterio que los
 * iconos del mapa de Ascenso (`AscentIconos`): **se reconocen por la silueta**,
 * no por un detalle interior.
 *
 * Dibujado y no en PNG por lo mismo que el resto de la interfaz: escala a
 * cualquier densidad, no pesa nada y toma el color del modo sin una imagen por
 * cada combinacion.
 *
 * Todo se dibuja en un cuadrado de `lado` x `lado` centrado en `centro`, con el
 * mismo trazo: relleno translucido del color del modo y contorno a plena
 * tinta.  Lo translucido es lo que deja que el dibujo viva DETRAS del texto de
 * la tarjeta sin competir con el.
 */
fun DrawScope.ilustracionDeModo(
    modo: Modo,
    centro: Offset,
    lado: Float,
    tinta: Color,
    /** El color del fondo de la tarjeta: para los huecos (puerta, agujeros). */
    fondo: Color,
    /** 1 encendido, menos para un modo que no se puede jugar. */
    fuerza: Float = 1f,
) {
    val t = Trazo(lado, tinta, fondo, fuerza)
    translate(centro.x, centro.y) {
        when (modo) {
            Modo.TUTORIAL -> birrete(t)
            Modo.COMMANDER -> corona(t)
            Modo.ASCENSO -> montanya(t)
            Modo.QUEST -> castillo(t)
            Modo.AVENTURA -> brujula(t)
            Modo.ROGUE -> picaro(t)
            Modo.CONQUEST -> planeta(t)
            Modo.HORDA -> multitud(t)
            Modo.LIGA -> podio(t)
            Modo.LUTE -> laud(t)
            Modo.DRAFT -> abanico(t)
            Modo.SELLADO -> sobre(t)
            Modo.PUZZLE -> pieza(t)
            Modo.ESTANDAR -> espadasCruzadas(t)
            Modo.BRAWL -> escudo(t)
            Modo.OATHBREAKER -> baculo(t)
            Modo.OTROS -> mazos(t)
            Modo.ONLINE -> red(t)
            Modo.ENCICLOPEDIA -> libro(t)
            Modo.CARTAS -> cartaYPluma(t)
            Modo.LOGROS -> trofeo(t)
            Modo.ESTADISTICAS -> grafica(t)
            Modo.REPETICIONES -> pantallaConPlay(t)
        }
    }
}

/** Lo que comparten todos los dibujos: tamanyo, colores y grosor. */
private class Trazo(val s: Float, val tinta: Color, val fondo: Color, val fuerza: Float) {
    val linea = Stroke(width = s * 0.028f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lineaFina = Stroke(width = s * 0.016f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val contorno = tinta.copy(alpha = 0.95f * fuerza)

    /** De arriba abajo, mas denso arriba: da volumen sin sombrear nada. */
    fun relleno(): Brush = Brush.verticalGradient(
        listOf(tinta.copy(alpha = 0.42f * fuerza), tinta.copy(alpha = 0.10f * fuerza)),
        startY = -s * 0.5f,
        endY = s * 0.5f,
    )

    fun p(x: Float, y: Float) = Offset(x * s, y * s)
}

private fun poli(t: Trazo, vararg xy: Float): Path = Path().apply {
    moveTo(xy[0] * t.s, xy[1] * t.s)
    var i = 2
    while (i < xy.size) {
        lineTo(xy[i] * t.s, xy[i + 1] * t.s)
        i += 2
    }
    close()
}

private fun DrawScope.forma(t: Trazo, camino: Path) {
    drawPath(camino, t.relleno())
    drawPath(camino, t.contorno, style = t.linea)
}

private fun circulo(t: Trazo, cx: Float, cy: Float, r: Float): Path = Path().apply {
    addOval(Rect(Offset(cx * t.s, cy * t.s), r * t.s))
}

// ----------------------------------------------------------------------
//  Los once
// ----------------------------------------------------------------------

/** Commander: la corona.  El comandante es el rey de su mazo. */
private fun DrawScope.corona(t: Trazo) {
    forma(t, poli(t,
        -0.38f, 0.16f, -0.44f, -0.22f, -0.20f, 0.00f, 0f, -0.34f,
        0.20f, 0.00f, 0.44f, -0.22f, 0.38f, 0.16f))
    forma(t, Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(
            Rect(t.p(-0.40f, 0.18f), t.p(0.40f, 0.34f)),
            androidx.compose.ui.geometry.CornerRadius(t.s * 0.03f)))
    })
    for ((x, y) in listOf(-0.44f to -0.27f, 0f to -0.40f, 0.44f to -0.27f)) {
        drawCircle(t.contorno, t.s * 0.05f, t.p(x, y))
    }
    // Las joyas de la banda: el hueco es lo que hace que se lean como piedras.
    for (x in floatArrayOf(-0.22f, 0f, 0.22f)) {
        drawCircle(t.fondo.copy(alpha = 0.9f), t.s * 0.045f, t.p(x, 0.26f))
        drawCircle(t.contorno, t.s * 0.045f, t.p(x, 0.26f), style = t.lineaFina)
    }
}

/** Ascenso: la montanya, con el camino punteado hasta la bandera. */
private fun DrawScope.montanya(t: Trazo) {
    forma(t, poli(t, 0.02f, 0.38f, 0.28f, -0.02f, 0.52f, 0.38f))
    forma(t, poli(t, -0.48f, 0.38f, -0.04f, -0.30f, 0.40f, 0.38f))
    // La nieve de la cima.
    drawPath(poli(t, -0.04f, -0.30f, -0.15f, -0.13f, -0.07f, -0.17f, 0.0f, -0.11f,
        0.07f, -0.16f), t.contorno.copy(alpha = 0.55f * t.fuerza))
    // El camino: una fila de puntos, como en el mapa (decision 98).
    val tramo = listOf(-0.32f to 0.34f, -0.14f to 0.24f, -0.26f to 0.12f,
        -0.08f to 0.02f, -0.16f to -0.08f, -0.04f to -0.20f)
    for (i in 0 until tramo.size - 1) {
        val (x0, y0) = tramo[i]
        val (x1, y1) = tramo[i + 1]
        for (k in 0 until 3) {
            val f = k / 3f
            drawCircle(t.fondo.copy(alpha = 0.85f), t.s * 0.018f,
                t.p(x0 + (x1 - x0) * f, y0 + (y1 - y0) * f))
        }
    }
    // La bandera en la cima.
    drawLine(t.contorno, t.p(-0.04f, -0.30f), t.p(-0.04f, -0.50f), t.s * 0.022f, StrokeCap.Round)
    drawPath(poli(t, -0.04f, -0.50f, 0.14f, -0.45f, -0.04f, -0.39f), t.contorno)
}

/** Quest: el castillo, con su almena y su puerta. */
private fun DrawScope.castillo(t: Trazo) {
    // Muralla con almenas.
    forma(t, poli(t,
        -0.40f, 0.38f, -0.40f, -0.06f, -0.32f, -0.06f, -0.32f, 0.00f, -0.24f, 0.00f,
        -0.24f, -0.06f, -0.16f, -0.06f, -0.16f, 0.00f, 0.16f, 0.00f, 0.16f, -0.06f,
        0.24f, -0.06f, 0.24f, 0.00f, 0.32f, 0.00f, 0.32f, -0.06f, 0.40f, -0.06f,
        0.40f, 0.38f))
    // La torre del centro.
    forma(t, poli(t,
        -0.14f, 0.00f, -0.14f, -0.30f, -0.08f, -0.30f, -0.08f, -0.24f, -0.03f, -0.24f,
        -0.03f, -0.30f, 0.03f, -0.30f, 0.03f, -0.24f, 0.08f, -0.24f, 0.08f, -0.30f,
        0.14f, -0.30f, 0.14f, 0.00f))
    // El estandarte.
    drawLine(t.contorno, t.p(0f, -0.30f), t.p(0f, -0.48f), t.s * 0.02f, StrokeCap.Round)
    drawPath(poli(t, 0f, -0.48f, 0.17f, -0.44f, 0f, -0.39f), t.contorno)
    // La puerta en arco: el hueco del color de la tarjeta.
    val puerta = Path().apply {
        moveTo(-0.10f * t.s, 0.38f * t.s)
        lineTo(-0.10f * t.s, 0.20f * t.s)
        arcTo(Rect(t.p(-0.10f, 0.10f), t.p(0.10f, 0.30f)), 180f, 180f, false)
        lineTo(0.10f * t.s, 0.38f * t.s)
        close()
    }
    drawPath(puerta, t.fondo.copy(alpha = 0.9f))
    drawPath(puerta, t.contorno, style = t.lineaFina)
    // Dos ventanas.
    for (x in floatArrayOf(-0.27f, 0.27f)) {
        drawRect(t.fondo.copy(alpha = 0.9f), t.p(x - 0.03f, 0.10f), Size(t.s * 0.06f, t.s * 0.10f))
    }
}

/** Aventura: la brujula.  Es el modo del mapa del mundo. */
private fun DrawScope.brujula(t: Trazo) {
    drawCircle(t.relleno(), t.s * 0.42f, Offset.Zero)
    drawCircle(t.contorno, t.s * 0.42f, Offset.Zero, style = t.linea)
    drawCircle(t.contorno.copy(alpha = 0.5f * t.fuerza), t.s * 0.34f, Offset.Zero, style = t.lineaFina)
    // Las marcas de los ocho rumbos.
    for (i in 0 until 16) {
        val a = i / 16f * 2f * PI.toFloat()
        val largo = if (i % 4 == 0) 0.07f else if (i % 2 == 0) 0.045f else 0.025f
        drawLine(t.contorno,
            Offset(cos(a) * t.s * 0.42f, sin(a) * t.s * 0.42f),
            Offset(cos(a) * t.s * (0.42f - largo), sin(a) * t.s * (0.42f - largo)),
            t.s * 0.012f)
    }
    // La rosa: el norte relleno, el resto en contorno.
    forma(t, poli(t, 0f, -0.30f, 0.06f, 0f, 0f, 0.30f, -0.06f, 0f))
    forma(t, poli(t, -0.22f, 0f, 0f, -0.045f, 0.22f, 0f, 0f, 0.045f))
    drawPath(poli(t, 0f, -0.30f, 0.06f, 0f, -0.06f, 0f), t.contorno)
    drawCircle(t.fondo, t.s * 0.03f, Offset.Zero)
}

/**
 * Rogue Commander: un encapuchado con corona, el picaro que es tu comandante.
 * El mismo dibujo que el PC (`ModeArt.rogue`).
 */
private fun DrawScope.picaro(t: Trazo) {
    fun curvas(x0: Float, y0: Float, vararg v: Float) = Path().apply {
        moveTo(x0 * t.s, y0 * t.s)
        for (i in v.indices step 4) quadraticTo(v[i] * t.s, v[i + 1] * t.s, v[i + 2] * t.s, v[i + 3] * t.s)
        close()
    }
    // La capa y la capucha, de un trazo.
    forma(t, curvas(-0.42f, 0.44f,
        -0.40f, 0.20f, -0.22f, 0.13f, -0.33f, -0.12f, 0f, -0.27f,
        0.33f, -0.12f, 0.22f, 0.13f, 0.40f, 0.20f, 0.42f, 0.44f))
    // La cara en sombra, con los ojos.
    val cara = curvas(0f, -0.17f,
        0.21f, -0.04f, 0.13f, 0.12f, 0.08f, 0.20f, 0f, 0.22f,
        -0.08f, 0.20f, -0.13f, 0.12f, -0.21f, -0.04f, 0f, -0.17f)
    drawPath(cara, t.fondo.copy(alpha = 0.92f))
    drawPath(cara, t.contorno.copy(alpha = 0.7f * t.fuerza), style = t.lineaFina)
    for (d in listOf(1f, -1f)) {
        drawLine(t.contorno, t.p(0.035f * d, 0.055f), t.p(0.085f * d, 0.025f), t.s * 0.028f, StrokeCap.Round)
        // El vuelo de la capa.
        drawLine(t.contorno.copy(alpha = 0.5f * t.fuerza), t.p(0.10f * d, 0.24f), t.p(0.16f * d, 0.42f),
            t.s * 0.016f, StrokeCap.Round)
    }
    // La corona, encima.
    forma(t, poli(t, -0.15f, -0.31f, -0.18f, -0.48f, -0.08f, -0.40f, 0f, -0.52f, 0.08f, -0.40f, 0.18f, -0.48f, 0.15f, -0.31f))
}

/**
 * Planar Conquest: un planeta con su orbita y la bandera de haberlo conquistado.
 * El mismo dibujo que el PC (`ModeArt.planet`).
 */
private fun DrawScope.planeta(t: Trazo) {
    val e = 1.15f
    fun p(x: Float, y: Float) = t.p(x * e, y * e + 0.05f)
    fun curva(tinta: Color, vararg v: Float) {
        val camino = Path().apply {
            val a = p(v[0], v[1])
            moveTo(a.x, a.y)
            for (i in 2 until v.size step 4) {
                val c = p(v[i], v[i + 1])
                val b = p(v[i + 2], v[i + 3])
                quadraticTo(c.x, c.y, b.x, b.y)
            }
        }
        drawPath(camino, tinta, style = t.lineaFina)
    }
    val suave = t.contorno.copy(alpha = 0.5f * t.fuerza)
    drawCircle(t.fondo.copy(alpha = 0.92f), t.s * 0.25f * e, p(0f, 0.12f))
    drawCircle(t.contorno, t.s * 0.25f * e, p(0f, 0.12f), style = t.linea)
    // Dos meridianos, para que sea una esfera y no una moneda.
    curva(suave, -0.235f, 0.04f, 0f, 0.14f, 0.235f, 0.04f)
    curva(suave, -0.21f, 0.255f, 0f, 0.34f, 0.21f, 0.255f)
    curva(t.contorno.copy(alpha = 0.7f * t.fuerza),
        -0.26f, 0.20f, -0.52f, 0.36f, -0.10f, 0.30f, 0.52f, 0.18f, 0.42f, 0.01f, 0.38f, -0.05f, 0.23f, 0f)
    // La bandera.
    drawLine(t.contorno, p(0f, -0.13f), p(0f, -0.50f), t.s * 0.028f, StrokeCap.Round)
    drawPath(Path().apply {
        val a = p(0f, -0.50f); val b = p(0.21f, -0.42f); val c = p(0f, -0.33f)
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); close()
    }, t.contorno)
}

/** El creador de cartas: una carta en blanco y la pluma que la escribe. */
private fun DrawScope.cartaYPluma(t: Trazo) {
    // La carta en blanco.
    forma(t, poli(t, -0.36f, -0.34f, 0.14f, -0.34f, 0.14f, 0.38f, -0.36f, 0.38f))
    for (y in floatArrayOf(0.16f, 0.25f)) drawLine(t.contorno, t.p(-0.27f, y), t.p(0.0f, y), t.lineaFina.width)
    // La pluma que la escribe, apoyada en ella.
    val pluma = Path().apply {
        moveTo(-0.08f * t.s, 0.10f * t.s)
        quadraticTo(-0.02f * t.s, -0.22f * t.s, 0.42f * t.s, -0.42f * t.s)
        quadraticTo(0.40f * t.s, 0.0f, 0.02f * t.s, 0.08f * t.s)
        close()
    }
    drawPath(pluma, t.fondo)
    forma(t, pluma)
    drawLine(t.contorno, t.p(-0.13f, 0.17f), t.p(0.27f, -0.24f), t.lineaFina.width)
}

/** La Liga: el podio, con la estrella de quien esta arriba. */
private fun DrawScope.podio(t: Trazo) {
    fun escalon(x0: Float, x1: Float, y: Float) = forma(t, Path().apply {
        moveTo(x0 * t.s, 0.40f * t.s)
        lineTo(x0 * t.s, y * t.s)
        lineTo(x1 * t.s, y * t.s)
        lineTo(x1 * t.s, 0.40f * t.s)
        close()
    })
    escalon(-0.42f, -0.14f, 0.12f)
    escalon(0.14f, 0.42f, 0.20f)
    escalon(-0.14f, 0.14f, -0.06f)
    val estrella = Path()
    for (i in 0 until 10) {
        val a = Math.PI * i / 5 - Math.PI / 2
        val r = if (i % 2 == 0) 0.17 else 0.072
        val x = (r * Math.cos(a)).toFloat() * t.s
        val y = (-0.28 + r * Math.sin(a)).toFloat() * t.s
        if (i == 0) estrella.moveTo(x, y) else estrella.lineTo(x, y)
    }
    estrella.close()
    drawPath(estrella, t.contorno)
}

/** L.U.T.E.: el laud de Zero6288, que es quien ideo el modo.  El mismo dibujo que el PC (`ModeArt.lute`). */
private fun DrawScope.laud(t: Trazo) = rotate(35f, pivot = Offset.Zero) {
    forma(t, Path().apply {
        moveTo(-0.06f * t.s, -0.04f * t.s)
        cubicTo(-0.26f * t.s, 0.04f * t.s, -0.31f * t.s, 0.27f * t.s, -0.16f * t.s, 0.38f * t.s)
        cubicTo(-0.04f * t.s, 0.48f * t.s, 0.16f * t.s, 0.43f * t.s, 0.23f * t.s, 0.31f * t.s)
        cubicTo(0.32f * t.s, 0.15f * t.s, 0.15f * t.s, 0.02f * t.s, 0.06f * t.s, -0.04f * t.s)
        close()
    })
    forma(t, poli(t, -0.055f, -0.42f, 0.055f, -0.42f, 0.055f, 0.09f, -0.055f, 0.09f))
    forma(t, poli(t, -0.095f, -0.49f, 0.095f, -0.49f, 0.095f, -0.39f, -0.095f, -0.39f))
    drawCircle(t.contorno, t.s * 0.067f, t.p(0f, 0.18f), style = t.lineaFina)
    for (x in floatArrayOf(-0.034f, -0.011f, 0.011f, 0.034f)) {
        drawLine(t.contorno, t.p(x, -0.45f), t.p(x, 0.32f), t.lineaFina.width * 0.65f)
    }
    drawLine(t.contorno, t.p(-0.085f, 0.32f), t.p(0.085f, 0.32f), t.linea.width, StrokeCap.Round)
}

/**
 * La Horda: la multitud que se te viene encima, tres filas de cabezas y hombros
 * y solo la primera con ojos.  El mismo dibujo que el PC (`ModeArt.crowd`).
 */
private fun DrawScope.multitud(t: Trazo) {
    val filas = listOf(
        Triple(-0.24f, 0.085f, listOf(-0.30f, -0.10f, 0.10f, 0.30f)),
        Triple(-0.04f, 0.11f, listOf(-0.22f, 0f, 0.22f)),
        Triple(0.22f, 0.15f, listOf(-0.19f, 0.19f)),
    )
    filas.forEachIndexed { i, (y, r, xs) ->
        for (x in xs) {
            val hombros = Path().apply {
                moveTo((x - r * 1.5f) * t.s, (y + r * 2.3f) * t.s)
                quadraticTo((x - r * 1.4f) * t.s, (y + r * 1.05f) * t.s, x * t.s, (y + r * 1.05f) * t.s)
                quadraticTo((x + r * 1.4f) * t.s, (y + r * 1.05f) * t.s, (x + r * 1.5f) * t.s, (y + r * 2.3f) * t.s)
                close()
            }
            forma(t, hombros)
            drawCircle(t.fondo, t.s * r, t.p(x, y))
            drawCircle(t.contorno.copy(alpha = (0.5f + 0.25f * i) * t.fuerza), t.s * r, t.p(x, y), style = t.linea)
            if (i == 2) {
                drawCircle(t.contorno, t.s * 0.024f, t.p(x - 0.055f, y))
                drawCircle(t.contorno, t.s * 0.024f, t.p(x + 0.055f, y))
            }
        }
    }
}

/** Una carta de pie, para el abanico y los mazos. */
private fun DrawScope.carta(t: Trazo, cx: Float, cy: Float, ancho: Float, alto: Float) {
    val r = androidx.compose.ui.geometry.RoundRect(
        Rect(t.p(cx - ancho / 2, cy - alto / 2), t.p(cx + ancho / 2, cy + alto / 2)),
        androidx.compose.ui.geometry.CornerRadius(t.s * 0.035f))
    val camino = Path().apply { addRoundRect(r) }
    drawPath(camino, t.fondo.copy(alpha = 0.92f))
    forma(t, camino)
    // El recuadro del dibujo: sin el es un rectangulo, con el es una carta.
    drawRect(t.contorno.copy(alpha = 0.45f * t.fuerza),
        t.p(cx - ancho / 2 + 0.04f, cy - alto / 2 + 0.07f),
        Size(t.s * (ancho - 0.08f), t.s * alto * 0.42f), style = t.lineaFina)
}

/** Draft: tres cartas en abanico, que es como se pasan los sobres. */
private fun DrawScope.abanico(t: Trazo) {
    val giro = Offset(0f, t.s * 0.45f)
    for (grados in floatArrayOf(-22f, 0f, 22f)) {
        rotate(grados, pivot = giro) { carta(t, 0f, -0.05f, 0.34f, 0.50f) }
    }
    // La flecha de pasar, por encima.
    val flecha = Path().apply {
        moveTo(-0.30f * t.s, -0.40f * t.s)
        quadraticTo(0f, -0.56f * t.s, 0.30f * t.s, -0.40f * t.s)
    }
    drawPath(flecha, t.contorno, style = t.lineaFina)
    drawPath(poli(t, 0.33f, -0.38f, 0.22f, -0.37f, 0.28f, -0.46f), t.contorno)
}

/** Sellado: el sobre cerrado, con el dentado arriba y abajo. */
private fun DrawScope.sobre(t: Trazo) {
    val dientes = 6
    val camino = Path().apply {
        moveTo(-0.26f * t.s, -0.38f * t.s)
        for (i in 0..dientes) {
            val x = -0.26f + 0.52f * i / dientes
            lineTo(x * t.s, (if (i % 2 == 0) -0.38f else -0.43f) * t.s)
        }
        lineTo(0.26f * t.s, 0.38f * t.s)
        for (i in dientes downTo 0) {
            val x = -0.26f + 0.52f * i / dientes
            lineTo(x * t.s, (if (i % 2 == 0) 0.38f else 0.43f) * t.s)
        }
        close()
    }
    forma(t, camino)
    // Las dos costuras del precinto.
    for (y in floatArrayOf(-0.30f, 0.30f)) {
        drawLine(t.contorno.copy(alpha = 0.55f * t.fuerza), t.p(-0.26f, y), t.p(0.26f, y), t.s * 0.012f)
    }
    // El destello: lo que haya dentro, todavia sin abrir.
    destello(t, 0f, 0f, 0.16f)
    destello(t, 0.13f, -0.16f, 0.06f)
    destello(t, -0.12f, 0.15f, 0.05f)
}

private fun DrawScope.destello(t: Trazo, cx: Float, cy: Float, r: Float) {
    val k = r * 0.22f
    drawPath(poli(t, cx, cy - r, cx + k, cy - k, cx + r, cy, cx + k, cy + k,
        cx, cy + r, cx - k, cy + k, cx - r, cy, cx - k, cy - k), t.contorno)
}

/** Puzzles: la pieza, con dos salientes y un entrante. */
private fun DrawScope.pieza(t: Trazo) {
    val cuerpo = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(
            Rect(t.p(-0.30f, -0.22f), t.p(0.26f, 0.34f)),
            androidx.compose.ui.geometry.CornerRadius(t.s * 0.03f)))
    }
    val conArriba = Path.combine(PathOperation.Union, cuerpo, circulo(t, -0.02f, -0.30f, 0.11f))
    val conDerecha = Path.combine(PathOperation.Union, conArriba, circulo(t, 0.34f, 0.06f, 0.11f))
    val final = Path.combine(PathOperation.Difference, conDerecha, circulo(t, -0.30f, 0.06f, 0.10f))
    rotate(-8f, pivot = Offset.Zero) { forma(t, final) }
}

/** Estandar: las dos espadas cruzadas del duelo. */
private fun DrawScope.espadasCruzadas(t: Trazo) {
    for (dir in floatArrayOf(1f, -1f)) {
        rotate(40f * dir, pivot = Offset.Zero) {
            // La hoja, con su punta.
            forma(t, poli(t, -0.035f, 0.18f, -0.035f, -0.38f, 0f, -0.46f, 0.035f, -0.38f, 0.035f, 0.18f))
            // La guarda y la empunyadura.
            forma(t, poli(t, -0.14f, 0.18f, 0.14f, 0.18f, 0.14f, 0.23f, -0.14f, 0.23f))
            drawLine(t.contorno, t.p(0f, 0.23f), t.p(0f, 0.38f), t.s * 0.04f, StrokeCap.Round)
            drawCircle(t.contorno, t.s * 0.035f, t.p(0f, 0.41f))
        }
    }
}

/** Brawl: el escudo con el rayo, que es Commander deprisa. */
private fun DrawScope.escudo(t: Trazo) {
    val camino = Path().apply {
        moveTo(-0.34f * t.s, -0.34f * t.s)
        quadraticTo(0f, -0.44f * t.s, 0.34f * t.s, -0.34f * t.s)
        lineTo(0.34f * t.s, 0.02f * t.s)
        quadraticTo(0.30f * t.s, 0.30f * t.s, 0f, 0.44f * t.s)
        quadraticTo(-0.30f * t.s, 0.30f * t.s, -0.34f * t.s, 0.02f * t.s)
        close()
    }
    forma(t, camino)
    drawPath(poli(t, 0.05f, -0.28f, -0.14f, 0.04f, -0.01f, 0.04f, -0.07f, 0.30f,
        0.14f, -0.04f, 0.01f, -0.04f), t.contorno)
}

/** Oathbreaker: el baculo con la chispa del planeswalker. */
private fun DrawScope.baculo(t: Trazo) {
    rotate(18f, pivot = Offset.Zero) {
        drawLine(t.contorno, t.p(0f, -0.20f), t.p(0f, 0.46f), t.s * 0.045f, StrokeCap.Round)
        // El remate, abrazando la chispa.
        val remate = Path().apply {
            moveTo(-0.02f * t.s, -0.18f * t.s)
            cubicTo(-0.24f * t.s, -0.22f * t.s, -0.20f * t.s, -0.46f * t.s, 0f, -0.46f * t.s)
            cubicTo(0.20f * t.s, -0.46f * t.s, 0.24f * t.s, -0.22f * t.s, 0.02f * t.s, -0.18f * t.s)
        }
        drawPath(remate, t.contorno, style = t.linea)
        drawCircle(t.relleno(), t.s * 0.14f, t.p(0f, -0.32f))
        destello(t, 0f, -0.32f, 0.12f)
    }
    // Y la chispa suelta, que ya no es del baculo sino de quien lo lleva.
    destello(t, 0.28f, 0.10f, 0.07f)
    destello(t, -0.30f, -0.05f, 0.05f)
}

/**
 * Partida en red: dos cartas enfrentadas y las ondas que van de una a otra.
 * La silueta es la de las ondas del wifi, que es lo que hay entre las dos.
 */
private fun DrawScope.red(t: Trazo) {
    rotate(-10f, pivot = t.p(-0.28f, 0.10f)) { carta(t, -0.28f, 0.10f, 0.26f, 0.38f) }
    rotate(10f, pivot = t.p(0.28f, 0.10f)) { carta(t, 0.28f, 0.10f, 0.26f, 0.38f) }
    // Las ondas, abiertas hacia arriba desde el punto del medio.
    for ((k, r) in floatArrayOf(0.10f, 0.19f, 0.28f).withIndex()) {
        val arco = Path().apply {
            addArc(Rect(t.p(-r, -0.16f - r), t.p(r, -0.16f + r)), 215f, 110f)
        }
        drawPath(arco, t.contorno.copy(alpha = (0.95f - k * 0.2f) * t.fuerza), style = t.linea)
    }
    drawCircle(t.contorno, t.s * 0.035f, t.p(0f, -0.16f))
}

/** Enciclopedia: el libro abierto, con una carta en cada pagina. */
private fun DrawScope.libro(t: Trazo) {
    for (lado in floatArrayOf(-1f, 1f)) {
        // Cada pagina, con el canto de fuera un poco caido: se lee como libro
        // abierto y no como dos rectangulos.
        val pagina = Path().apply {
            moveTo(0f, -0.26f * t.s)
            quadraticTo(0.20f * lado * t.s, -0.34f * t.s, 0.44f * lado * t.s, -0.28f * t.s)
            lineTo(0.44f * lado * t.s, 0.30f * t.s)
            quadraticTo(0.20f * lado * t.s, 0.24f * t.s, 0f, 0.32f * t.s)
            close()
        }
        forma(t, pagina)
        // Una carta pequenya dibujada en la pagina.
        drawRect(
            t.contorno.copy(alpha = 0.55f * t.fuerza),
            t.p(0.13f * lado - 0.08f, -0.18f), Size(t.s * 0.16f, t.s * 0.22f), style = t.lineaFina,
        )
        // Y sus renglones.
        for (k in 0 until 3) {
            val y = 0.10f + k * 0.06f
            drawLine(
                t.contorno.copy(alpha = 0.45f * t.fuerza),
                t.p(0.07f * lado, y), t.p(0.36f * lado, y), t.s * 0.012f, StrokeCap.Round,
            )
        }
    }
    // El lomo.
    drawLine(t.contorno, t.p(0f, -0.26f), t.p(0f, 0.32f), t.s * 0.02f, StrokeCap.Round)
}

/** Tutorial: el birrete, como el escritorio (`ModeArt`). */
private fun DrawScope.birrete(t: Trazo) {
    val gorro = Path().apply {
        moveTo(-0.26f * t.s, -0.02f * t.s)
        lineTo(-0.26f * t.s, 0.20f * t.s)
        quadraticTo(0f, 0.34f * t.s, 0.26f * t.s, 0.20f * t.s)
        lineTo(0.26f * t.s, -0.02f * t.s)
        close()
    }
    forma(t, gorro)
    val tapa = Path().apply {
        moveTo(0f, -0.32f * t.s)
        lineTo(0.48f * t.s, -0.10f * t.s)
        lineTo(0f, 0.10f * t.s)
        lineTo(-0.48f * t.s, -0.10f * t.s)
        close()
    }
    forma(t, tapa)
    // La borla.
    drawLine(t.contorno, t.p(0f, -0.10f), t.p(0.38f, -0.03f), t.s * 0.014f, StrokeCap.Round)
    drawLine(t.contorno, t.p(0.38f, -0.03f), t.p(0.38f, 0.22f), t.s * 0.014f, StrokeCap.Round)
    drawCircle(t.contorno, t.s * 0.032f, t.p(0.38f, 0.25f))
}

/** Logros: el trofeo, con sus asas y la chispa del grado mitico. */
private fun DrawScope.trofeo(t: Trazo) {
    val copa = Path().apply {
        moveTo(-0.26f * t.s, -0.36f * t.s)
        lineTo(0.26f * t.s, -0.36f * t.s)
        cubicTo(0.26f * t.s, -0.02f * t.s, 0.14f * t.s, 0.08f * t.s, 0.05f * t.s, 0.10f * t.s)
        lineTo(-0.05f * t.s, 0.10f * t.s)
        cubicTo(-0.14f * t.s, 0.08f * t.s, -0.26f * t.s, -0.02f * t.s, -0.26f * t.s, -0.36f * t.s)
        close()
    }
    forma(t, copa)
    // Las asas.
    for (lado in floatArrayOf(-1f, 1f)) {
        val asa = Path().apply {
            moveTo(0.25f * lado * t.s, -0.30f * t.s)
            cubicTo(0.44f * lado * t.s, -0.30f * t.s, 0.42f * lado * t.s, -0.06f * t.s,
                0.18f * lado * t.s, -0.04f * t.s)
        }
        drawPath(asa, t.contorno, style = t.linea)
    }
    // El pie y la peana.
    forma(t, poli(t, -0.05f, 0.10f, 0.05f, 0.10f, 0.07f, 0.24f, -0.07f, 0.24f))
    forma(t, poli(t, -0.20f, 0.24f, 0.20f, 0.24f, 0.20f, 0.36f, -0.20f, 0.36f))
    destello(t, 0f, -0.16f, 0.10f)
}

/**
 * Repeticiones: una pantalla con el triangulo de reproducir, y debajo la barra
 * de avance con lo ya visto.  Se lee como "volver a ver" sin una sola letra.
 */
private fun DrawScope.pantallaConPlay(t: Trazo) {
    forma(t, Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(
            Rect(t.p(-0.42f, -0.32f), t.p(0.42f, 0.22f)),
            androidx.compose.ui.geometry.CornerRadius(t.s * 0.05f)))
    })
    // El triangulo, hueco del color del fondo para que se lea encima del relleno.
    val play = poli(t, -0.10f, -0.17f, 0.16f, -0.05f, -0.10f, 0.07f)
    drawPath(play, t.fondo.copy(alpha = 0.9f))
    drawPath(play, t.contorno, style = t.linea)
    // La barra de avance: lo visto a plena tinta, lo que queda apagado.
    drawLine(t.contorno.copy(alpha = 0.35f * t.fuerza), t.p(-0.42f, 0.34f), t.p(0.42f, 0.34f), t.s * 0.03f, StrokeCap.Round)
    drawLine(t.contorno, t.p(-0.42f, 0.34f), t.p(0.02f, 0.34f), t.s * 0.03f, StrokeCap.Round)
    drawCircle(t.contorno, t.s * 0.045f, t.p(0.02f, 0.34f))
}

/** Estadisticas: tres barras que suben y la linea que las une. */
private fun DrawScope.grafica(t: Trazo) {
    val altos = floatArrayOf(0.10f, -0.06f, -0.22f)
    for ((i, arriba) in altos.withIndex()) {
        val x = -0.34f + i * 0.25f
        forma(t, Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(
                Rect(t.p(x, arriba), t.p(x + 0.17f, 0.36f)),
                androidx.compose.ui.geometry.CornerRadius(t.s * 0.025f)))
        })
    }
    val puntos = listOf(t.p(-0.38f, -0.02f), t.p(-0.13f, -0.20f), t.p(0.08f, -0.16f), t.p(0.38f, -0.40f))
    puntos.zipWithNext { a, b -> drawLine(t.contorno, a, b, t.s * 0.028f, StrokeCap.Round) }
    puntos.forEach { drawCircle(t.contorno, t.s * 0.035f, it) }
}

/** Otros formatos: varios mazos en fila, cada uno con su pozo. */
private fun DrawScope.mazos(t: Trazo) {
    for ((i, dx) in floatArrayOf(-0.20f, 0f, 0.20f).withIndex()) {
        val dy = if (i == 1) -0.06f else 0.04f
        // Dos cartas por mazo, la de atras asomando: se lee como un monton.
        carta(t, dx + 0.025f, dy + 0.025f, 0.28f, 0.42f)
        carta(t, dx, dy, 0.28f, 0.42f)
    }
}
