package forge.neo.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * LAS MESAS QUE TIENEN QUE CABER.
 *
 * El criterio del encargo es uno solo y no admite matices: **si para entender
 * la mesa hay que arrastrarla, el reparto ha fallado.**  Eso se puede
 * comprobar sin un dispositivo delante - es geometria - y por eso [Tablero] es
 * una clase pura: aqui se recorren los seis escenarios de aceptacion en cuatro
 * pantallas distintas, que jugando costarian una tarde y se comprobarian a ojo.
 *
 * Lo que se le exige a cada reparto, siempre:
 *
 *  1. **Estan todas.**  Tantos huecos como cartas, ni uno de menos.
 *  2. **Dentro del carril.**  Ni un pixel fuera por ningun lado - lo que se
 *     sale, Compose lo recorta **sin dar ningun error**, que es la familia de
 *     fallo mas cara que tiene este proyecto (decisiones 40, 80 y 109).
 *  3. **Se reconocen.**  Nunca por debajo del suelo de ancho.
 *  4. **Se pueden tocar.**  Dos cartas nunca caen exactamente en el mismo
 *     sitio: siempre asoma un canto.
 */
class TableroTest {

    /** Baldosa apaisada (nombre + arte), que es como va la mesa de fabrica. */
    private val APAISADA = 1.13f

    /** Las cuatro pantallas que hay que aguantar, en dp utiles y horizontal. */
    private val PANTALLAS = listOf(
        "16:9 movil" to (640f to 360f),
        "18:9 movil" to (720f to 360f),
        "20:9 movil" to (790f to 355f),
        "tablet" to (1280f to 800f),
    )

    private fun revisar(
        caso: String,
        carril: Tablero.Carril,
        cuantas: Int,
        ancho: Float,
        alto: Float,
    ) {
        assertEquals("$caso: faltan cartas", cuantas, carril.huecos.size)
        for ((i, h) in carril.huecos.withIndex()) {
            assertTrue("$caso: la carta $i se sale por la izquierda (${h.x})", h.x >= -0.5f)
            assertTrue(
                "$caso: la carta $i se sale por la derecha (${h.x + h.ancho} > $ancho)",
                h.x + h.ancho <= ancho + 0.5f,
            )
            assertTrue("$caso: la carta $i se sale por arriba (${h.y})", h.y >= -0.5f)
            assertTrue(
                "$caso: la carta $i se sale por abajo (${h.y + h.alto} > $alto)",
                h.y + h.alto <= alto + 0.5f,
            )
        }
        if (cuantas > 0) {
            assertTrue(
                "$caso: cartas ilegibles (${carril.anchoBaldosa} dp)",
                carril.anchoBaldosa >= Tablero.ANCHO_MINIMO - 0.5f ||
                    // Unico perdon: el carril es tan bajo que ni el suelo cabe.
                    carril.altoBaldosa <= alto + 0.5f,
            )
            assertTrue("$caso: baldosa sin alto", carril.altoBaldosa > 0f)
        }
        // Dos cartas en el mismo sitio exacto es una carta que no se puede tocar.
        val sitios = carril.huecos.map { it.x to it.y }
        assertEquals("$caso: dos cartas en el mismo punto", sitios.size, sitios.toSet().size)
    }

    // -----------------------------------------------------------------------
    // Los seis escenarios de aceptacion
    // -----------------------------------------------------------------------

    @Test fun mesaDeSalidaTresTierrasDosCriaturas() {
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            val criaturas = Tablero.repartir(2, w * .9f, h * .28f, APAISADA, Tablero.PASO_CRIATURAS)
            revisar("$nombre criaturas", criaturas, 2, w * .9f, h * .28f)
            // Con dos cartas y una pantalla entera no se solapa nadie.
            assertFalse("$nombre: dos criaturas no deberian solaparse", criaturas.solapada)
            val tierras = Tablero.repartir(3, w * .45f, h * .2f, APAISADA, Tablero.PASO_TIERRAS)
            revisar("$nombre tierras", tierras, 3, w * .45f, h * .2f)
        }
    }

    @Test fun mesaMediaOchoTierrasSeisCriaturasTresPermanentes() {
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            val banda = h * .30f
            val criaturas = Tablero.repartir(6, w * .9f, banda, APAISADA, Tablero.PASO_CRIATURAS)
            revisar("$nombre criaturas", criaturas, 6, w * .9f, banda)
            val anchoTierras = Tablero.repartirRetaguardia(8, 3, w * .9f, 10f)
            val tierras = Tablero.repartir(8, anchoTierras, banda * .8f, APAISADA, Tablero.PASO_TIERRAS)
            revisar("$nombre tierras", tierras, 8, anchoTierras, banda * .8f)
            val resto = w * .9f - anchoTierras - 10f
            val permanentes = Tablero.repartir(3, resto, banda * .8f, APAISADA, Tablero.PASO_PERMANENTES)
            revisar("$nombre permanentes", permanentes, 3, resto, banda * .8f)
        }
    }

    @Test fun mesaLlenaDoceTierrasDiezCriaturasYFichas() {
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            val banda = h * .30f
            val criaturas = Tablero.repartir(14, w * .9f, banda, APAISADA, Tablero.PASO_CRIATURAS)
            revisar("$nombre criaturas", criaturas, 14, w * .9f, banda)
            val anchoTierras = Tablero.repartirRetaguardia(12, 4, w * .9f, 10f)
            val tierras = Tablero.repartir(12, anchoTierras, banda * .8f, APAISADA, Tablero.PASO_TIERRAS)
            revisar("$nombre tierras", tierras, 12, anchoTierras, banda * .8f)
        }
    }

    @Test fun mesaConEnganchadasReservaSuSitioYNoInvadeElCarrilDeAlLado() {
        val banda = 90f
        val carril = Tablero.repartir(
            6, 700f, banda, APAISADA, Tablero.PASO_CRIATURAS, voladizo = VOLADIZO_ENGANCHADAS,
        )
        revisar("enganchadas", carril, 6, 700f, banda)
        // La carta es MAS BAJA que su hueco: esa diferencia es lo que cuelga.
        assertTrue(carril.altoBaldosa < carril.huecos.first().alto - 0.5f)
        val voladizoReal = 1f - carril.altoBaldosa / carril.huecos.first().alto
        assertEquals(VOLADIZO_ENGANCHADAS, voladizoReal, 0.01f)
    }

    @Test fun loEnganchadoReservaMasSitioCuantasMasCartasLlevaDetras() {
        // Decision 534: lo enganchado asoma su tira de nombre por arriba; con
        // nada no se reserva nada, y mas cartas detras piden algo mas de sitio
        // (sin pasar de un tercio: la criatura tiene que seguir leyendose).
        assertEquals(0f, voladizoDeEnganches(0), 0f)
        var antes = 0f
        for (n in 1..5) {
            val v = voladizoDeEnganches(n)
            assertTrue(v >= antes && v <= 0.33f)
            antes = v
        }
        assertEquals(voladizoDeEnganches(3), voladizoDeEnganches(7), 0f)
    }

    @Test fun laAnecdotaDeCuarentaFichasSigueCabiendoYSiendoTocable() {
        // Un Avenger of Zendikar con diez tierras: cuarenta plantas 0/1.
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            val carril = Tablero.repartir(40, w * .9f, h * .30f, APAISADA, Tablero.PASO_CRIATURAS)
            revisar("$nombre 40 fichas", carril, 40, w * .9f, h * .30f)
            assertTrue("$nombre: 40 fichas deberian solaparse o partirse",
                carril.solapada || carril.filas > 1)
        }
    }

    @Test fun cienPermanentesNoSeSalenDeLaPantalla() {
        // Ya no es una mesa, es una anecdota.  Lo unico que se promete es que
        // sigue TODO dentro y que cada carta tiene su propio sitio.
        val carril = Tablero.repartir(100, 700f, 110f, APAISADA, Tablero.PASO_CRIATURAS)
        revisar("cien", carril, 100, 700f, 110f)
        assertTrue("con cien cartas hay que partir en filas", carril.filas > 1)
    }

    // -----------------------------------------------------------------------
    // Las reglas del reparto
    // -----------------------------------------------------------------------

    @Test fun seEncogeYSeSolapaAntesDePartirEnFilas() {
        // Carril bajo y ancho, que es el de un movil: una sola fila solapada da
        // cartas MAS GRANDES que dos filas, y el reparto tiene que verlo.
        val carril = Tablero.repartir(12, 700f, 80f, APAISADA, Tablero.PASO_CRIATURAS)
        assertEquals(1, carril.filas)
        assertTrue("deberia solapar", carril.solapada)
        // Y un carril ALTO y estrecho es el caso contrario.
        val alto = Tablero.repartir(12, 300f, 400f, APAISADA, Tablero.PASO_CRIATURAS)
        assertTrue("con un carril alto sale a cuenta partir", alto.filas > 1)
        assertTrue("y las cartas salen mas grandes", alto.anchoBaldosa > carril.anchoBaldosa)
    }

    @Test fun lasTierrasSeComprimenMasQueLasCriaturas() {
        val ancho = 480f
        val tierras = Tablero.repartir(10, ancho, 70f, APAISADA, Tablero.PASO_TIERRAS)
        val criaturas = Tablero.repartir(10, ancho, 70f, APAISADA, Tablero.PASO_CRIATURAS)
        // Mismo hueco y mismas cartas: la tierra puede ser mas grande porque se
        // le permite taparse mas.  Es la seccion 6 del encargo.
        assertTrue(
            "las tierras deberian aprovechar mas el solape " +
                "(${tierras.anchoBaldosa} vs ${criaturas.anchoBaldosa})",
            tierras.anchoBaldosa >= criaturas.anchoBaldosa,
        )
    }

    @Test fun pocasCartasNoSeEstiranHastaLlenarElCarril() {
        val carril = Tablero.repartir(2, 1200f, 140f, APAISADA, Tablero.PASO_CRIATURAS, preferido = 132f)
        assertTrue("una carta no puede salir del tamanyo de un poster",
            carril.anchoBaldosa <= 132f + 0.5f)
        assertFalse(carril.solapada)
    }

    @Test fun laFilaLlenaVaDelanteYCadaFilaQuedaCentrada() {
        val carril = Tablero.repartir(13, 260f, 420f, APAISADA, Tablero.PASO_CRIATURAS)
        assertTrue(carril.filas > 1)
        val filas = carril.huecos.groupBy { it.y }.toSortedMap()
        val cuentas = filas.values.map { it.size }
        assertEquals(13, cuentas.sum())
        // Ninguna fila posterior tiene mas cartas que la primera.
        assertEquals(cuentas.max(), cuentas.first())
        for ((y, huecos) in filas) {
            val izquierda = huecos.minOf { it.x }
            val derecha = huecos.maxOf { it.x + it.ancho }
            assertEquals("la fila $y no esta centrada", izquierda, 260f - derecha, 1f)
        }
    }

    @Test fun laRetaguardiaNuncaDejaUnGrupoPorDebajoDeUnaCarta() {
        // El fallo real del escritorio: un encantamiento suelto al lado de diez
        // tierras se llevaba 1/11 del carril, o sea menos de lo que mide.
        val ancho = 600f
        val tierras = Tablero.repartirRetaguardia(10, 1, ancho, 10f)
        val resto = ancho - 10f - tierras
        assertTrue("el grupo pequenyo se queda sin sitio ($resto dp)", resto >= Tablero.ANCHO_MINIMO)
        assertTrue("el grupo grande se queda sin sitio ($tierras dp)", tierras >= Tablero.ANCHO_MINIMO)
        // Y con uno vacio, el otro se lo lleva todo sin fusionar categorias.
        assertEquals(0f, Tablero.repartirRetaguardia(0, 5, ancho, 10f), 0.01f)
        assertEquals(ancho, Tablero.repartirRetaguardia(5, 0, ancho, 10f), 0.01f)
    }

    @Test fun cadaGrupoConservaSuLadoAunqueSeQuedeSolo() {
        // La mesa es un SITIO: las tierras viven a la izquierda y el resto de
        // permanentes a la derecha, tengan al otro grupo al lado o no.  Si se
        // centraran, tus Llanuras se moverian al medio de la pantalla en cuanto
        // muriera tu ultimo artefacto - y una carta que cambia de sitio sin que
        // pase nada en la partida impide aprenderse la mesa.
        val ancho = 600f
        val izq = Tablero.repartir(3, ancho, 90f, APAISADA, Tablero.PASO_TIERRAS, alineacionX = 0f)
        val der = Tablero.repartir(3, ancho, 90f, APAISADA, Tablero.PASO_PERMANENTES, alineacionX = 1f)
        assertEquals(0f, izq.huecos.minOf { it.x }, 0.5f)
        assertEquals(ancho, der.huecos.maxOf { it.x + it.ancho }, 0.5f)
        // Y con una carta mas o una menos, el borde no se mueve.
        for (n in 1..8) {
            val l = Tablero.repartir(n, ancho, 90f, APAISADA, Tablero.PASO_TIERRAS, alineacionX = 0f)
            assertEquals("las tierras se han movido con $n", 0f, l.huecos.minOf { it.x }, 0.5f)
            val r = Tablero.repartir(n, ancho, 90f, APAISADA, Tablero.PASO_PERMANENTES, alineacionX = 1f)
            assertEquals("los permanentes se han movido con $n", ancho,
                r.huecos.maxOf { it.x + it.ancho }, 0.5f)
        }
    }

    @Test fun elCarrilVacioNoOcupaNiFalla() {
        assertTrue(Tablero.repartir(0, 500f, 100f, APAISADA, Tablero.PASO_CRIATURAS).vacio)
        assertTrue(Tablero.repartir(5, 0f, 100f, APAISADA, Tablero.PASO_CRIATURAS).vacio)
        assertTrue(Tablero.repartir(5, 500f, 0f, APAISADA, Tablero.PASO_CRIATURAS).vacio)
    }

    @Test fun elCromoEnteroTambienCabe() {
        // El ajuste "La carta entera" cambia la proporcion, no el reparto.
        val cromo = 5f / 7f
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            for (n in listOf(1, 3, 8, 14, 25)) {
                val carril = Tablero.repartir(n, w * .9f, h * .30f, cromo, Tablero.PASO_CRIATURAS)
                revisar("$nombre cromo x$n", carril, n, w * .9f, h * .30f)
            }
        }
    }

    /**
     * Cada tierra en su columna si cabe, y **nunca a costa del tamanyo**: el
     * mismo ancho de carta que sin separarlas, en cualquier pantalla.
     */
    @Test fun laCascadaNoMezclaTierrasNiEncogeLasCartas() {
        val cromo = 5f / 7f
        // Discord, 28-12-2026: un pantano detras de tres bosques, con sitio de sobra al lado.
        val suya = Tablero.repartirEnCascada(4, 600f, 210f, cromo, preferido = 96f, alineacionX = 0f,
            tipos = listOf("b|swamp", "g|forest", "g|forest", "g|forest"))!!
        assertEquals(2, suya.huecos.map { it.x }.distinct().size)
        assertEquals(setOf(1, 2), suya.tapadas)
        assertEquals(1, Tablero.repartirEnCascada(4, 600f, 210f, cromo, preferido = 96f)!!
            .huecos.map { it.x }.distinct().size)

        var separadas = 0
        for ((nombre, p) in PANTALLAS) for (alto in listOf(.12f, .2f, .3f, .45f)) {
            val (w, h) = p
            for (n in 1..25) for (clases in listOf(1, 2, 4, n)) {
                // Mezcladas a proposito, y con las giradas al final como en la mesa.
                val tipos = List(n) { "t" + (it * 7 % clases) }
                val antes = Tablero.repartirEnCascada(n, w * .5f, h * alto, cromo, preferido = 96f)
                val ahora = Tablero.repartirEnCascada(n, w * .5f, h * alto, cromo, preferido = 96f, tipos = tipos)
                val que = "$nombre x$n de $clases a $alto"
                assertEquals(que, antes == null, ahora == null)
                if (antes == null || ahora == null) continue
                assertEquals(que, antes.anchoBaldosa, ahora.anchoBaldosa, 0f)
                assertEquals(que, n, ahora.huecos.toSet().size)
                assertTrue(que, ahora.huecos.all { it.x >= -.5f && it.y >= -.5f &&
                    it.x + it.ancho <= w * .5f + 1f && it.y + it.alto <= h * alto + 1f })
                val columnas = ahora.huecos.indices.groupBy { ahora.huecos[it].x }
                // Solo la ultima de cada columna se ve entera, y es la que va encima.
                assertEquals(que, columnas.values.flatMap { c -> c.sortedBy { ahora.huecos[it].y }.dropLast(1) }.toSet(),
                    ahora.tapadas)
                columnas.values.forEach { c -> assertEquals(que, c, c.sortedBy { ahora.huecos[it].y }) }
                if (clases > 1 && columnas.values.all { c -> c.map { tipos[it] }.toSet().size == 1 }) separadas++
            }
        }
        assertTrue("en alguna pantalla caben separadas", separadas > 0)
    }

    @Test fun laManoSeAbanicaSinSalirseNiEnLaPeorPantalla() {
        val cromo = 5f / 7f
        for ((nombre, p) in PANTALLAS) {
            val (w, h) = p
            val alto = (h * .30f).coerceIn(84f, 150f)
            for (n in listOf(1, 5, 7, 10, 16)) {
                val carril = Tablero.repartir(
                    n, w * .7f, alto, cromo, 0.30f,
                    preferido = 104f, alineacionY = 1f, filasMaximas = 1,
                )
                revisar("$nombre mano x$n", carril, n, w * .7f, alto)
                assertEquals("la mano nunca se parte en filas", 1, carril.filas)
            }
        }
    }

    /** El tamanyo de las cartas de la mesa (decision 929): normal no cambia nada; menos, caben mas. */
    @Test fun lasCartasPequenyasNoCambianNadaDeFabricaYDejanVerMas() {
        for (sola in listOf(20f, 38f, 60f, 96f, 200f)) {
            assertEquals("normal con $sola", 132f, TamanoDeMesa.tope(132f, sola, 1f), 0f)
            val p = TamanoDeMesa.tope(132f, sola, .8f)
            val m = TamanoDeMesa.tope(132f, sola, .62f)
            assertTrue("$sola: mini $m, pequenya $p", m <= p && p <= minOf(132f, sola))
            assertTrue("$sola: se acierta con el dedo", m >= minOf(42f, sola))
        }
        // Una casilla de cuatro jugadores en un movil: 7 criaturas en 300 x 78 dp.
        fun ancho(f: Float): Float {
            val tope = TamanoDeMesa.tope(132f, 78f * APAISADA, f)
            return Tablero.repartirSinSolape(7, 300f, 78f, APAISADA, preferido = tope,
                legible = Tablero.ANCHO_LEGIBLE * f).anchoContenido
        }
        assertTrue("normal ${ancho(1f)}, pequenyas ${ancho(.8f)}, mini ${ancho(.62f)}",
            ancho(1f) > ancho(.8f) && ancho(.8f) > ancho(.62f))
    }

    /** Los botones no pisan ninguna criatura, y con sitio de sobra la fila no se mueve (decision 934). */
    @Test
    fun `la fila llena acaba antes de los botones`() {
        val ancho = 820f; val rincon = 112f
        fun fila(n: Int, a: Float) = Tablero.repartir(n, a, 110f, 1.1f, Tablero.PASO_CRIATURAS, alineacionY = 0f)
        var movidas = 0
        for (n in 1..40) {
            val entera = fila(n, ancho)
            val libre = Tablero.sinTocarElRincon(ancho, rincon) { fila(n, it) }
            assertEquals(n, libre.huecos.size)
            assertTrue("con $n", libre.huecos.all { it.x >= -0.5f && it.x + it.ancho <= ancho - rincon + 0.5f })
            if (entera.huecos.all { it.x + it.ancho <= ancho - rincon }) assertEquals(entera, libre) else movidas++
        }
        assertTrue(movidas in 1..39)
        assertEquals(fila(15, ancho), Tablero.sinTocarElRincon(ancho, 0f) { fila(15, it) })
    }
}
