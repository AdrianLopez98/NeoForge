package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import forge.neo.NeoText
import forge.neo.android.engine.HordaBridge
import forge.neo.horde.Horde
import forge.neo.horde.MyHordes
import kotlinx.coroutines.delay

/**
 * Lo que llevas puesto en una horda que aun no se ha guardado.  Fuera de la
 * pantalla: elegir un mazo la quita y vuelve a ponerla.
 */
@Stable
class BorradorDeHorda(val antes: Horde?) {
    var nombre by mutableStateOf(antes?.name.orEmpty())
    var texto by mutableStateOf(antes?.let { MyHordes.textOf(it.cards) }.orEmpty())
    var fichas by mutableStateOf(antes?.tokens?.keys?.toList().orEmpty())
    var parte by mutableStateOf(antes?.share ?: MyHordes.Share.SOME)
    var portada by mutableStateOf(antes?.face)
    /** Dejar fuera las que la Horda juega mal. */
    var sinMalas by mutableStateOf(true)
    var lectura by mutableStateOf<HordaBridge.Lectura?>(null)
    /** El texto que hay en [lectura]: si no es el de ahora, aun no se puede guardar. */
    var leido by mutableStateOf<String?>(null)
    /** Ya ha tocado las fichas: no se le pone ninguna sola. */
    var fichasTocadas = antes != null
    /** Lo que hace Atras: lo pone la pantalla, que es quien pregunta. */
    var salir: (() -> Unit)? = null

    private val deEntrada = listOf(nombre, texto, fichas, parte, portada)
    val cambiado: Boolean get() = listOf(nombre, texto, fichas, parte, portada) != deEntrada

    val cartas: Map<String, Int> get() = lectura?.leida?.kept(!sinMalas).orEmpty()
    val alDia: Boolean get() = leido == texto
}

/**
 * HACERSE UNA HORDA (decision 926; Discord y Ana, 29-12-2026): el nombre, la
 * lista escrita o pegada (o la de uno de tus mazos), las fichas y la portada.
 *
 * Es `ui/MyHordeEditor` del PC en una sola columna que se desliza: la logica, los
 * avisos y los textos son los del jar (`MyHordes`, `horde.my.*`).
 */
@Composable
internal fun MiHordaScreen(
    b: BorradorDeHorda,
    onVolver: () -> Unit,
    onElegirMazo: () -> Unit,
    onGuardada: (String) -> Unit,
    onBorrada: (String) -> Unit,
    onAviso: (String) -> Unit,
) {
    VentanaQuietaConTeclado()
    var preguntando by remember { mutableStateOf<DudaDeHorda?>(null) }
    var guardando by remember { mutableStateOf(false) }
    val cerrar = cerrarTeclado()
    b.salir = {
        if (preguntando != null) preguntando = null
        else if (b.cambiado) preguntando = DudaDeHorda.SALIR else onVolver()
    }

    // Con una pausa: se escribe letra a letra y leer la lista cuesta decimas.
    LaunchedEffect(b.texto) {
        if (b.alDia) return@LaunchedEffect
        if (b.lectura != null) delay(450)
        val texto = b.texto
        val primera = b.lectura == null
        HordaBridge.leerLista(texto, b.fichas) { l ->
            if (b.texto != texto) return@leerLista
            // Al abrir una que se guardo CON las que juega mal, siguen dentro.
            if (primera && b.antes != null && l != null && l.leida.useless.isNotEmpty()) b.sinMalas = false
            b.lectura = l
            b.leido = texto
            if (!b.fichasTocadas && b.fichas.isEmpty() && l != null && l.leida.cards.isNotEmpty()) {
                b.fichas = listOfNotNull(l.fichas.firstOrNull()?.first)
            }
        }
    }

    val cartas = b.cartas
    val total = MyHordes.total(cartas)
    val portada = b.portada?.takeIf { it in cartas } ?: remember(cartas) { MyHordes.bestFace(cartas.keys) }
    val problema = MyHordes.problem(b.nombre, total, b.antes)

    Box(Modifier.fillMaxSize().background(Neo.Mesa).imePadding()) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = b.antes?.name ?: NeoText.get("horde.my.new"),
                subtitulo = NeoText.get("horde.my.count", total, MyHordes.tokenTotal(total, b.fichas, b.parte)) +
                    if (b.alDia && problema != null) " · " + NeoText.get(problema, MyHordes.MIN_CARDS) else "",
                onVolver = { b.salir?.invoke() },
            ) {
                b.antes?.let {
                    BotonPlano(NeoText.get("custom.delete")) { preguntando = DudaDeHorda.BORRAR }
                    // Que no se toque queriendo guardar.
                    Spacer(Modifier.width(16.dp))
                }
                BotonGrande(
                    NeoText.get("common.save"),
                    habilitado = b.alDia && problema == null && !guardando,
                    onPulsar = {
                        cerrar()
                        guardando = true
                        HordaBridge.guardarMia(b.nombre, cartas, b.fichas, b.parte, portada, b.antes) { id ->
                            guardando = false
                            if (id != null) onGuardada(id) else onAviso(NeoText.get("horde.my.failed"))
                        }
                    },
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(86.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "lista", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Titulo("horde.my.name")
                        CampoTexto(b.nombre, { b.nombre = it }, "", 1)
                        Spacer(Modifier.height(10.dp))
                        Titulo("horde.my.list")
                        // Con tope: una lista de sesenta lineas dejaba las cartas y las
                        // fichas a cuatro pantallas de distancia.
                        Box(Modifier.heightIn(max = 190.dp)) {
                            CampoTexto(b.texto, { b.texto = it }, NeoText.get("horde.my.list.hint"), 6)
                        }
                        Spacer(Modifier.height(8.dp))
                        BotonPlano(NeoText.get("horde.my.fromDeck")) {
                            cerrar()
                            onElegirMazo()
                        }
                        b.lectura?.leida?.let { l ->
                            if (l.unknown.isNotEmpty()) Aviso(NeoText.get("horde.my.unknown", algunas(l.unknown)), Neo.Aviso)
                            if (l.useless.isNotEmpty()) {
                                Aviso(NeoText.get("horde.my.useless", algunas(l.useless.keys.toList())), Neo.Aviso)
                                Spacer(Modifier.height(6.dp))
                                ChipTexto(
                                    (if (b.sinMalas) "✓ " else "") + NeoText.get("horde.my.useless.skip"), b.sinMalas,
                                ) { b.sinMalas = !b.sinMalas }
                            }
                            if (l.lands > 0) Aviso(NeoText.get("horde.my.lands"), Neo.TextoSuave)
                        }
                    }
                }
                item(key = "cartas", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Titulo("horde.my.preview")
                        Aviso(NeoText.get(if (cartas.isEmpty()) "horde.my.empty" else "horde.my.cover"), Neo.Texto)
                    }
                }
                items(cartas.entries.toList(), key = { "c " + it.key }) { (nombre, n) ->
                    b.lectura?.caras?.get(nombre)?.let { c ->
                        CartaTocable(
                            carta = c, rotulo = if (n > 1) "×$n" else "", resaltada = nombre == portada, colorResalte = Neo.Acento,
                        ) { b.portada = nombre }
                    }
                }
                item(key = "fichas", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Titulo("horde.my.tokens")
                        Aviso(NeoText.get("horde.my.tokens.note"), Neo.Texto)
                        Spacer(Modifier.height(6.dp))
                        Opciones(
                            MyHordes.Share.values().map { NeoText.get("horde.my.share." + it.name) }, b.parte.ordinal,
                        ) { b.parte = MyHordes.Share.values()[it] }
                    }
                }
                items(b.lectura?.fichas.orEmpty(), key = { "f " + it.first }) { (guion, carta) ->
                    CartaTocable(carta = carta, resaltada = guion in b.fichas, colorResalte = Neo.Acento) {
                        b.fichasTocadas = true
                        b.fichas = when {
                            guion in b.fichas -> b.fichas - guion
                            b.fichas.size < MyHordes.MAX_TOKENS -> b.fichas + guion
                            else -> b.fichas
                        }
                    }
                }
            }
        }
        when (preguntando) {
            DudaDeHorda.BORRAR -> ConfirmarPanel(
                titulo = NeoText.get("custom.delete.title", b.antes?.name.orEmpty()),
                texto = "",
                textoAceptar = NeoText.get("custom.delete"),
                onAceptar = {
                    b.antes?.let {
                        HordaBridge.borrarMia(it)
                        onBorrada(it.id)
                    }
                },
                onCancelar = { preguntando = null },
            )
            DudaDeHorda.SALIR -> ConfirmarPanel(
                titulo = NeoText.get("custom.unsaved.title"),
                texto = NeoText.get("custom.unsaved.text"),
                textoAceptar = NeoText.get("custom.unsaved.leave"),
                textoCancelar = NeoText.get("custom.unsaved.stay"),
                onAceptar = onVolver,
                onCancelar = { preguntando = null },
            )
            null -> Unit
        }
    }
}

private enum class DudaDeHorda { BORRAR, SALIR }

@Composable
private fun Titulo(clave: String) {
    Text(
        NeoText.get(clave), color = Neo.TextoSuave, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun Aviso(texto: String, color: Color) {
    Text(texto, color = color, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
}

/** Las primeras, y cuantas mas: cuarenta nombres taparian lo demas. */
private fun algunas(nombres: List<String>): String =
    if (nombres.size <= 6) nombres.joinToString(", ") else nombres.take(6).joinToString(", ") + "… +" + (nombres.size - 6)
