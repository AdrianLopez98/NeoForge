package forge.neo.android.ui

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AvisoDeVersion
import forge.neo.android.engine.EngineBoot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * EL MENU PRINCIPAL.
 *
 * La lista de modos NO es la de lo que esta hecho: es la de la decision 10, que
 * exige paridad con el PC.  Los que faltan salen igualmente, apagados y
 * diciendo que faltan.
 *
 * Y eso no es un adorno de honestidad: es la unica forma de que el alcance se
 * vea.  Ensenyar solo Commander deja la impresion de que el juego es Commander,
 * y el dia que toque Aventura habra que reinventar donde va; con los diez a la
 * vista, lo que falta se cuenta de un vistazo y no se olvida.  Es el mismo
 * motivo por el que recursos.cmd se lleva TODO por defecto: lo que se deja
 * fuera en silencio, se queda fuera.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    resumen: EngineBoot.Resumen,
    onModo: (Modo) -> Unit,
    onAjustes: () -> Unit = {},
    onPersonalizar: () -> Unit = {},
) {
    // Lo que haya elegido el jugador en Personalizar: el menu es la primera
    // pantalla despues del arranque, o sea el primer sitio donde ya se puede
    // leer neo.properties.
    Personalizacion.cargar()
    // Si hay un APK mas nuevo en itch.io (decision 166): una vez por proceso,
    // en su hilo, y sin internet no pasa nada.  Ver AvisoDeVersion.
    val miVersion = versionDeLaApp()
    LaunchedEffect(Unit) { AvisoDeVersion.comprobar(miVersion) }
    // ORDENAR EL MENU (Discord, 24-10-2026, decision 495): el orden y las
    // casillas ocultas son del jugador.  `cambios` sube con cada toque para que
    // la rejilla se vuelva a leer (esconder no cambia la lista, solo el gris).
    var ordenando by remember { mutableStateOf(false) }
    var cambios by remember { mutableIntStateOf(0) }
    val modos = remember(ordenando, cambios) { OrdenDelMenu.modos(todas = ordenando) }
    BackHandler(enabled = ordenando) { ordenando = false }
    // Al entrar a ordenar, arriba del todo: las ocultas vuelven a salir, y la
    // rejilla, que guarda su sitio por clave, dejaria las de arriba fuera de la vista.
    // Y con una pantalla de casillas ya hechas por delante y por detras: en
    // vertical son una por fila, y montar cada una justo cuando asoma (textos
    // que se miden, dibujo) era un tiron por casilla (decision 824).
    val ventana = remember { LazyLayoutCacheWindow(aheadFraction = 1f, behindFraction = 1f) }
    val estadoRejilla = androidx.compose.foundation.lazy.grid.rememberLazyGridState(cacheWindow = ventana)
    LaunchedEffect(ordenando) { if (ordenando) estadoRejilla.scrollToItem(0) }
    val alCambiar: () -> Unit = { cambios++ }
    val aOrdenar: () -> Unit = { ordenando = true }
    BoxWithConstraints(Modifier.fillMaxSize().background(Neo.Mesa)
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        // ⚠️ TAMBIEN POR EL ALTO, y esa es la mitad que faltaba.  El menu mide
        // 914 dp de ancho en un movil en horizontal, o sea que pasaba de largo
        // por delante del corte de 900 y se pintaba la version de tablet:
        // columna de marca de 300 dp, tarjetas de 150 dp de alto y **dos filas y
        // media visibles de once modos**.  El ancho no era el problema - lo era
        // el alto, como en toda esta interfaz (ver LocalPantallaCorta).
        val compacta = maxWidth < 900.dp || maxHeight < 520.dp

        // El fondo no cambia al desplazar: en su capa se pinta una vez, y no el
        // degradado y sus ciento cincuenta trazos en cada fotograma.
        FondoPersonal(Personalizacion.Tipo.FONDO, Modifier.fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen })

        if (compacta) Column(Modifier.fillMaxSize()) {
            if (LocalPantallaEstrecha.current) {
                // EN VERTICAL (decision 281): marca y comunidad en una fila, y
                // Personalizar y Ajustes en otra.  Todo en una, "NeoForge" se
                // partia en "Neo / Forg / e".
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Logo(lado = 40.dp, subtitulo = lineaDeVersion())
                    }
                    BotonesDeComunidad(miVersion)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(tr("Personalizar"), onPulsar = onPersonalizar)
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(tr("Ajustes"), onPulsar = onAjustes)
                }
            } else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                // En el movil la version sustituye al lema: no hay columna
                // de marca donde ponerla, y es lo que se compara con el PC.
                Box(Modifier.weight(1f)) {
                    Logo(lado = 40.dp, subtitulo = lineaDeVersion())
                }
                BotonesDeComunidad(miVersion)
                Spacer(Modifier.width(12.dp))
                BotonPlano(tr("Personalizar"), onPulsar = onPersonalizar)
                Spacer(Modifier.width(8.dp))
                BotonPlano(tr("Ajustes"), onPulsar = onAjustes)
            }
            AvisoVersionNueva(miVersion, vertical = false,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
            if (ordenando) BarraDeOrdenar(cambios, onRestaurar = { OrdenDelMenu.restaurar(); alCambiar() },
                onListo = { ordenando = false })
            LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 240.dp), state = estadoRejilla,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)) {
                casillasDelMenu(modos, resumen.carpetasQueFaltan, compacta = true, ordenando, cambios,
                    onModo, aOrdenar, alCambiar)
            }
        } else Row(Modifier.fillMaxSize()) {

            // ---- la columna de la izquierda: quienes somos ---------------
            // Fija a 300 dp y no una fraccion: en una tablet de 10" eso deja
            // ~980 dp para los modos, que es donde tienen que caber tres
            // columnas.  Con una fraccion, cada tamanyo de pantalla parte por
            // un sitio distinto (decision 2: manda la tablet).
            Column(
                Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .padding(28.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Logo(lado = 64.dp)
                    Spacer(Modifier.height(22.dp))
                    // Los ajustes van en el menu y no dentro de la partida: lo
                    // que hay ahi cambia COMO se juega (el pase automatico, el
                    // pago de mana, cuanto piensa la IA), y eso se decide antes
                    // de sentarse, no a mitad de un combate.
                    Row {
                        BotonPlano(tr("Personalizar"), onPulsar = onPersonalizar)
                        Spacer(Modifier.width(8.dp))
                        BotonPlano(tr("Ajustes"), onPulsar = onAjustes)
                    }
                    Spacer(Modifier.height(12.dp))
                    BotonesDeComunidad(miVersion)
                }

                // LO QUE TRAE, Y QUE VERSION ES.  Hasta el 24-09-2026 aqui iba
                // el diagnostico del arranque - segundos y un "motor listo" en
                // monoespaciada -, que es de quien desarrolla, no de quien
                // juega.  Ese sigue en la pantalla de carga, por pulsacion
                // larga (decision 120).
                Column {
                    AvisoVersionNueva(miVersion, vertical = true,
                        modifier = Modifier.padding(bottom = 12.dp))
                    Text(
                        tr("{0} cartas \u00b7 {1} ediciones", miles(resumen.cartasUnicas), miles(resumen.ediciones)),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        lineaDeVersion(),
                        color = Neo.TextoSuave.copy(alpha = 0.6f),
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
            }

            // ---- los modos ----------------------------------------------
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (ordenando) BarraDeOrdenar(cambios, onRestaurar = { OrdenDelMenu.restaurar(); alCambiar() },
                    onListo = { ordenando = false }, modifier = Modifier.padding(top = 20.dp, end = 12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 260.dp),
                    state = estadoRejilla,
                    contentPadding = PaddingValues(start = 4.dp, end = 28.dp,
                        top = if (ordenando) 10.dp else 28.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    casillasDelMenu(modos, resumen.carpetasQueFaltan, compacta = false, ordenando, cambios,
                        onModo, aOrdenar, alCambiar)
                }
            }
        }
    }
}

/**
 * ORDENAR EL MENU (decision 495): la logica es la del escritorio
 * (`forge.neo.MenuLayout`, del jar), con la lista de fabrica de Android - que
 * es el orden de [Modo].  Todo dentro de `runCatching`: un ajuste raro no puede
 * dejar sin menu (regla 1 de [Ajustes]); si falla, el menu de fabrica.
 */
private object OrdenDelMenu {
    private val fabrica: List<String> get() = Modo.entries.map { it.idDeMenu }

    fun modos(todas: Boolean): List<Modo> = runCatching {
        val ids = if (todas) forge.neo.MenuLayout.order(fabrica) else forge.neo.MenuLayout.visible(fabrica)
        ids.mapNotNull { id -> Modo.entries.firstOrNull { it.idDeMenu == id } }
    }.getOrDefault(Modo.entries.toList())

    fun oculta(m: Modo): Boolean = runCatching { forge.neo.MenuLayout.isHidden(m.idDeMenu) }.getOrDefault(false)

    fun sePuedeOcultar(m: Modo): Boolean =
        runCatching { forge.neo.MenuLayout.canHide(fabrica, m.idDeMenu) }.getOrDefault(false)

    fun ocultar(m: Modo, si: Boolean) {
        runCatching { forge.neo.MenuLayout.setHidden(fabrica, m.idDeMenu, si) }
    }

    fun mover(m: Modo, cuanto: Int) {
        runCatching { forge.neo.MenuLayout.move(fabrica, m.idDeMenu, cuanto) }
    }

    fun puesto(m: Modo): Pair<Int, Int> = runCatching {
        val todas = forge.neo.MenuLayout.order(fabrica)
        todas.indexOf(m.idDeMenu) to todas.size
    }.getOrDefault(0 to 1)

    fun personalizado(): Boolean = runCatching { forge.neo.MenuLayout.customized(fabrica) }.getOrDefault(false)

    fun restaurar() {
        runCatching { forge.neo.MenuLayout.reset() }
    }
}

/**
 * El nombre de la casilla en `neo.properties`: el MISMO que en el escritorio
 * cuando es el mismo modo, para que se lea igual en los dos sitios.
 */
val Modo.idDeMenu: String
    get() = when (this) {
        Modo.TUTORIAL -> "tutorial"
        Modo.COMMANDER -> "commander"
        Modo.ASCENSO -> "ascent"
        Modo.QUEST -> "quest"
        Modo.AVENTURA -> "adventure"
        Modo.ROGUE -> "rogue"
        Modo.CONQUEST -> "conquest"
        Modo.HORDA -> "horde"
        Modo.LIGA -> "league"
        Modo.LUTE -> "lute"
        Modo.DRAFT -> "draft"
        Modo.SELLADO -> "sealed"
        Modo.PUZZLE -> "puzzles"
        Modo.ESTANDAR -> "standard"
        Modo.BRAWL -> "brawl"
        Modo.OATHBREAKER -> "oathbreaker"
        Modo.OTROS -> "otherFormats"
        Modo.ONLINE -> "online"
        Modo.ENCICLOPEDIA -> "library"
        Modo.CARTAS -> "customCards"
        Modo.LOGROS -> "achievements"
        Modo.ESTADISTICAS -> "statistics"
        Modo.REPETICIONES -> "replays"
    }

/**
 * Las casillas de la rejilla y, al final y a todo lo ancho, la puerta para
 * ordenarlas.  Al final y no en la cabecera: arriba ya no cabe nada en un movil
 * en vertical, y es donde se mira al acabar de recorrer el menu.  Ademas, una
 * pulsacion larga en cualquier casilla entra igual.
 */
private fun LazyGridScope.casillasDelMenu(
    modos: List<Modo>,
    carpetasQueFaltan: Set<String>,
    compacta: Boolean,
    ordenando: Boolean,
    cambios: Int,
    onModo: (Modo) -> Unit,
    onOrdenar: () -> Unit,
    onCambio: () -> Unit,
) {
    items(modos, key = { it.name }) { modo ->
        CasillaDelMenu(modo, carpetasQueFaltan, compacta, ordenando, cambios, onModo, onOrdenar, onCambio)
    }
    if (!ordenando) {
        item(key = "ordenar", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                BotonPlano(forge.neo.NeoText.get("menu.edit"), onPulsar = onOrdenar)
            }
        }
    }
}

/** Una casilla del menu: la tarjeta, y encima sus controles mientras se ordena. */
@Composable
private fun CasillaDelMenu(
    modo: Modo,
    carpetasQueFaltan: Set<String>,
    compacta: Boolean,
    ordenando: Boolean,
    cambios: Int,
    onModo: (Modo) -> Unit,
    onOrdenar: () -> Unit,
    onCambio: () -> Unit,
) {
    // Se lee con `cambios` de clave: lo que dice MenuLayout no es estado de
    // Compose, y un parametro que no se usa no cuenta para volver a pintar
    // (sin esto, Ocultar se guardaba y la casilla seguia igual).
    val oculta = remember(cambios, ordenando) { ordenando && OrdenDelMenu.oculta(modo) }
    val puedeOcultar = remember(cambios) { OrdenDelMenu.sePuedeOcultar(modo) }
    Box {
        Box(Modifier.alpha(if (oculta) 0.35f else 1f)) {
            // Ordenando, la tarjeta no entra en su modo: solo se mueve.
            TarjetaDeModo(modo, carpetasQueFaltan, compacta,
                onLargo = if (ordenando) null else onOrdenar) { if (!ordenando) onModo(modo) }
        }
        if (ordenando) {
            Box(Modifier.matchParentSize().border(2.dp, Neo.Acento.copy(alpha = 0.8f), RoundedCornerShape(14.dp)))
            // En arabe la rejilla va de derecha a izquierda: "antes" esta a la derecha.
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val (puesto, total) = remember(cambios) { OrdenDelMenu.puesto(modo) }
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Neo.Panel)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (oculta) {
                    Text(forge.neo.NeoText.get("menu.edit.hidden"), color = Neo.Aviso,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 4.dp))
                }
                BotonPlano(if (rtl) "\u2192" else "\u2190", habilitado = puesto > 0) {
                    OrdenDelMenu.mover(modo, -1); onCambio()
                }
                BotonPlano(if (rtl) "\u2190" else "\u2192", habilitado = puesto < total - 1) {
                    OrdenDelMenu.mover(modo, 1); onCambio()
                }
                BotonPlano(forge.neo.NeoText.get(if (oculta) "menu.edit.show" else "menu.edit.hide"),
                    habilitado = puedeOcultar, resaltado = oculta) {
                    OrdenDelMenu.ocultar(modo, !oculta); onCambio()
                }
            }
        }
    }
}

/** Mientras se ordena: que hacer, Restaurar y Listo (lo que deshace todo, lejos del Listo). */
@Composable
private fun BarraDeOrdenar(
    cambios: Int,
    onRestaurar: () -> Unit,
    onListo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(forge.neo.NeoText.get("menu.edit.hint.android"), color = Neo.Acento,
            style = TextStyle(fontSize = 13.sp), modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        BotonPlano(forge.neo.NeoText.get("menu.edit.reset"), habilitado = remember(cambios) { OrdenDelMenu.personalizado() },
            onPulsar = onRestaurar)
        Spacer(Modifier.width(8.dp))
        BotonPlano(forge.neo.NeoText.get("menu.edit.done"), resaltado = true, onPulsar = onListo)
    }
}

/**
 * LOS MODOS DEL JUEGO, los diez de la decision 10.
 *
 * @param listo si se puede entrar hoy.  Lo que no esta listo NO se esconde:
 *   sale apagado con lo que le falta escrito, para que el alcance se vea.
 * @param colores la identidad con la que se tinye la tarjeta.  Se eligen con
 *   criterio, no al azar: el modo se acaba reconociendo por su color igual que
 *   un mazo por el suyo.
 */
enum class Modo(
    val tituloEs: String,
    val descripcionEs: String,
    val colores: Int,
    val listo: Boolean,
    val falta: String = "",
    /**
     * Las carpetas de `res/` sin las que este modo sale VACIO y sin dar error.
     *
     * Se comprueban al arrancar ([EngineBoot.Resumen.carpetasQueFaltan]) y una
     * que falte apaga la tarjeta diciendo cual.  Solo se listan las que se sabe
     * que se leen: apagar un modo que funciona seria peor que no avisar.
     */
    val carpetas: List<String> = emptyList(),
) {
    // EL ORDEN DE ESTA LISTA ES EL DEL MENU (24-09-2026, decision del autor):
    // primero lo que mas se juega - Commander y las tres campanas -, luego el
    // limitado y los puzzles, y al final las variantes de construido.
    //
    // EL TUTORIAL, EL PRIMERO (23-10-2026, decision 478, enmienda a la 10):
    // Ana lo pide para Android, y la primerisima vez se entra por el.
    TUTORIAL(
        marca("Tutorial"),
        marca("Los controles de una partida, jugando: mirar cartas, lanzar, atacar y activar habilidades"),
        Mana.BLANCO or Mana.AZUL,
        true,
    ),
    COMMANDER(
        marca("Commander"),
        marca("Cien cartas y un comandante. Juegas t\u00fa contra la IA, o miras una partida entre IAs."),
        Mana.NEGRO or Mana.VERDE,
        true,
    ),
    ASCENSO(
        marca("Ascenso"),
        marca("Tres actos, un mapa que se bifurca y reliquias. Si pierdes, se pierde todo."),
        Mana.NEGRO or Mana.ROJO,
        true,
    ),
    // ⚠️ ESTE MODO SE LLAMABA "Aventura" HASTA EL 17-09-2026, Y YA NO.
    //
    // Es el modo **Quest** de Forge (`res/quest`): el de la campana con
    // cuartel, tienda y bazar.  El escritorio lo renombro a Quest justo para
    // que "Aventura" pudiera significar lo que significa en Forge - el
    // Adventure, el del mapa del mundo y las mazmorras -, y aqui se hace lo
    // mismo.  Con los dos llamandose igual, un aviso ("la Aventura no encuentra
    // sus recursos") no se sabe de cual habla.  Ver las notas de diseño, seccion 9.5.
    QUEST(
        marca("Quest"),
        marca("Una campa\u00f1a entera: duelos, desaf\u00edos, mundos, tienda de sobres, bazar y tu colecci\u00f3n."),
        Mana.VERDE or Mana.BLANCO,
        true,
        carpetas = listOf("quest"),
    ),
    // LA LIGA (decision 909): seis ligas de ocho, y las IAs tambien juegan entre
    // ellas.  Al lado de la Quest, como en el PC, y con los textos del jar.
    LIGA(
        "Liga",
        "Sube de Bronce a Leyenda contra 47 rivales",
        Mana.BLANCO or Mana.ROJO,
        true,
    ),
    // Y ESTE ES EL ADVENTURE DE FORGE, el del mapa del mundo.
    //
    // Corre sobre libGDX en su propia Activity y sus recursos son
    // `res/adventure`, que la decision 79 saco del APK por pesar 178 MB.  Sin
    // ellos la tarjeta se apaga diciendo cual falta, que es el mismo trato que
    // tienen los demas modos desde la decision 77.
    AVENTURA(
        marca("Aventura"),
        marca("El mapa del mundo: pueblos, mazmorras, objetos y 466 enemigos. Los combates, en nuestra mesa."),
        Mana.VERDE or Mana.ROJO,
        true,
        carpetas = listOf("adventure"),
    ),
    // ROGUE COMMANDER (decision 720), el roguelike que Forge estreno en su
    // escritorio (#12841) y que aun no tiene en Android.  Detras de la Aventura,
    // como en el PC.  Sus textos son los del jar (`menu.rogue*`, once idiomas):
    // ver [titulo] y [descripcion].
    ROGUE(
        // Sin `marca`: no pasan por `tr` (los textos salen del jar), asi que
        // tools/textos.py no tiene que pedir traducirlos.
        "Rogue Commander",
        "El roguelike de Forge",
        Mana.AZUL or Mana.NEGRO or Mana.ROJO,
        true,
        carpetas = listOf("rogue"),
    ),
    // PLANAR CONQUEST (decision 870): conquistar los planos de Magic casilla a
    // casilla.  Detras de Rogue Commander, como en el PC, y con los textos del jar.
    CONQUEST(
        "Planar Conquest",
        "Conquista los planos de Magic batalla a batalla",
        Mana.BLANCO or Mana.AZUL or Mana.VERDE,
        true,
        carpetas = listOf("conquest"),
    ),
    // LA HORDA (decision 819): tu mazo contra una biblioteca que se juega sola.
    // Detras de Rogue Commander, como en el PC, y con los textos del jar.
    HORDA(
        "Horda",
        "Tu mazo contra una biblioteca que se juega sola",
        Mana.NEGRO or Mana.VERDE,
        true,
    ),
    DRAFT(
        marca("Draft"),
        marca("Ocho jugadores, tres sobres, y las cartas se pasan. Los rivales draftean a tu lado."),
        Mana.ROJO or Mana.VERDE,
        true,
        carpetas = listOf("draft", "cube", "blockdata"),
    ),
    SELLADO(
        marca("Sellado"),
        marca("Seis sobres, lo que salga, y siete rivales con un pool igual de grande."),
        Mana.ROJO,
        true,
        carpetas = listOf("sealed", "blockdata"),
    ),
    // L.U.T.E. (decision 960), de Zero6288: torneos de sellado.  Con los textos del jar.
    LUTE(
        "L.U.T.E.",
        "Torneos de sellado: tu mazo mejora de ronda en ronda",
        Mana.BLANCO or Mana.VERDE,
        true,
    ),
    PUZZLE(
        marca("Puzzles"),
        marca("Posiciones de Forge con un turno para ganarlas. Empiezas t\u00fa y no hay mulligan."),
        Mana.AZUL or Mana.NEGRO,
        true,
        carpetas = listOf("puzzle"),
    ),
    ESTANDAR(
        marca("Est\u00e1ndar"),
        marca("Duelo r\u00e1pido de 60 cartas con los mazos preconstruidos del motor."),
        Mana.AZUL,
        true,
    ),
    BRAWL(
        marca("Brawl"),
        marca("Commander con las cartas de MTG Arena: cien cartas y un comandante."),
        Mana.BLANCO or Mana.AZUL,
        true,
    ),
    // OATHBREAKER: un planeswalker de comandante y su hechizo de firma.  Es un
    // `NeoFormat` del escritorio desde siempre y aqui no estaba: la capa de
    // mazos es generica desde la decision 29, asi que entra sin una linea de
    // reglas - solo faltaba la casilla.
    OATHBREAKER(
        marca("Oathbreaker"),
        marca("Un planeswalker de comandante y el hechizo con el que va de la mano."),
        Mana.AZUL or Mana.ROJO,
        true,
    ),
    // OTROS FORMATOS: Modern, Pioneer, Pauper, Vintage, PreDH, Momir...
    //
    // No son quince casillas nuevas, y esa es la decision: **una casilla es una
    // PREGUNTA distinta, no una opcion distinta**.  Todos estos contestan la
    // misma que "Commander" o "Estandar" - elige un mazo y juega - con un pozo
    // de cartas mas estrecho, asi que van agrupados detras de una sola.  Es
    // exactamente como entro en el escritorio (`OtherFormatsScreen`).
    OTROS(
        marca("Otros formatos"),
        marca("Modern, Pioneer, Pauper, Legacy, Vintage, PreDH, Momir Basic: el mismo construido con otro pozo de cartas."),
        Mana.BLANCO or Mana.NEGRO,
        true,
        carpetas = listOf("formats"),
    ),
    // LA PARTIDA EN RED (27-09-2026).  El netcode es el de Forge y la sala la
    // del PC (`NeoLobby`): un movil y un PC con la misma version juegan juntos.
    ONLINE(
        marca("Partida en red"),
        marca("Con amigos por wifi o por una red privada: crea una sala o únete con su dirección."),
        Mana.AZUL or Mana.ROJO,
        true,
    ),
    // LA ENCICLOPEDIA Y LOS LOGROS NO SON PARTIDAS (27-09-2026), y van al final
    // por eso: el menu empieza por lo que se juega.  Son casilla y no un boton
    // de la cabecera porque asi entraron en el PC, y porque la enciclopedia la
    // pidio un jugador que no la encontraba dentro del constructor.
    ENCICLOPEDIA(
        marca("Enciclopedia"),
        marca("Todas las cartas para mirarlas: por expansión, por formato, lo último, y las que te faltan de tu Quest."),
        Mana.AZUL or Mana.BLANCO,
        true,
    ),
    // EL CREADOR DE CARTAS (decision 917): detras de la enciclopedia, como en el PC.
    CARTAS(
        "Crear cartas",
        "Haz tus propias cartas",
        Mana.ROJO or Mana.AZUL,
        true,
    ),
    LOGROS(
        marca("Logros"),
        marca("Lo que el motor apunta al acabar cada partida: modos, victorias alternativas, planeswalkers y retos."),
        Mana.BLANCO or Mana.NEGRO,
        true,
    ),
    // LAS ESTADISTICAS (decision 945): con los logros y las repeticiones, que son lo que ya has jugado.
    ESTADISTICAS(
        "Estadísticas",
        "Tus partidas en cifras",
        Mana.AZUL or Mana.VERDE,
        true,
    ),
    // LAS REPETICIONES (31-10-2026, decision 594).  Tampoco son una partida,
    // y van con las otras dos.  En el PC es un boton del pie; aqui casilla,
    // decision del autor: es como se encuentra en un movil.
    REPETICIONES(
        marca("Repeticiones"),
        marca("Tus últimas 20 partidas contra la IA, grabadas solas, para volver a verlas con pausa y velocidad."),
        Mana.AZUL or Mana.NEGRO,
        true,
    ),
    // ⚠️ EL TORNEO SE HA QUITADO DE LA INTERFAZ (21-09-2026, decision del autor).
    //
    // Era la unica casilla apagada que quedaba, y una tarjeta apagada para
    // siempre es peor que ninguna: promete algo que no va a llegar.  Es la
    // misma razon por la que el tutorial nunca estuvo.  El codigo del modo en
    // el escritorio (`forge.neo.tournament`) **no se toca**: no se rompe nada,
    // simplemente no hay puerta.
    //
    // EL TUTORIAL TAMPOCO ESTA, Y NO ES UN OLVIDO (12-09-2026, decision del autor).
    //
    // Enseniya a jugar a Magic a quien no sabe, y este juego lo juega una sola
    // persona que lleva anyos jugando.  Una tarjeta apagada para siempre es
    // peor que ninguna: promete algo que no va a llegar.  Ver la enmienda a la
    // decision 10 en las notas de diseño - la paridad de modos sigue valiendo para
    // todo lo demas.
}

/**
 * LA ETIQUETA DE UN MODO: de un vistazo, que tipo de partida es.
 *
 * Sustituye a la franja "JUGAR" que llevaban las once tarjetas: una palabra
 * repetida once veces no dice nada, y era lo que mas hacia parecer el menu un
 * esqueleto.  Esto si distingue - un Draft y un Sellado se parecen en la
 * descripcion y no en esto.
 */
/**
 * El titulo y la descripcion de un modo, EN EL IDIOMA DEL JUGADOR.  Se
 * traducen al leerlos y no al construir el enum: un enum se construye una vez
 * y el idioma se sabe despues, al arrancar el motor (decision 139).
 */
val Modo.titulo: String get() = when (this) {
    Modo.ROGUE -> forge.neo.NeoText.get("menu.rogue")
    Modo.CONQUEST -> forge.neo.NeoText.get("menu.conquest")
    Modo.HORDA -> forge.neo.NeoText.get("menu.horde")
    Modo.LIGA -> forge.neo.NeoText.get("menu.league")
    Modo.LUTE -> forge.neo.NeoText.get("menu.lute")
    Modo.CARTAS -> forge.neo.NeoText.get("menu.custom")
    Modo.ESTADISTICAS -> forge.neo.NeoText.get("menu.statistics")
    else -> tr(tituloEs)
}
val Modo.descripcion: String get() = when (this) {
    Modo.ROGUE -> forge.neo.NeoText.get("menu.rogue.desc")
    Modo.CONQUEST -> forge.neo.NeoText.get("menu.conquest.desc")
    Modo.HORDA -> forge.neo.NeoText.get("menu.horde.desc")
    Modo.LIGA -> forge.neo.NeoText.get("menu.league.desc")
    Modo.LUTE -> forge.neo.NeoText.get("menu.lute.desc")
    Modo.CARTAS -> forge.neo.NeoText.get("menu.custom.desc")
    Modo.ESTADISTICAS -> forge.neo.NeoText.get("menu.statistics.desc")
    else -> tr(descripcionEs)
}

val Modo.etiqueta: String
    get() = when (this) {
        Modo.TUTORIAL -> tr("3 lecciones")
        Modo.COMMANDER -> tr("1 a 3 rivales")
        Modo.ASCENSO -> tr("Roguelike \u00b7 3 actos")
        Modo.QUEST -> tr("Campa\u00f1a \u00b7 colecci\u00f3n")
        Modo.AVENTURA -> tr("Mundo abierto")
        // "Nuevo de Forge · en pruebas", como la nota de su casilla en el PC.
        Modo.ROGUE -> forge.neo.NeoText.get("menu.rogue.note")
        Modo.CONQUEST -> forge.neo.NeoText.get("menu.conquest.note")
        Modo.HORDA -> forge.neo.NeoText.get("menu.horde.note")
        Modo.LIGA -> forge.neo.NeoText.get("menu.league.note")
        Modo.LUTE -> forge.neo.NeoText.get("menu.league.note")
        Modo.DRAFT -> tr("Limitado \u00b7 8 jugadores")
        Modo.SELLADO -> tr("Limitado \u00b7 6 sobres")
        // Los que hay de verdad: era un "372" fijo y Forge ya trae mas (decision 813).
        Modo.PUZZLE -> forge.neo.android.engine.PuzzleBridge.total.intValue.let { n ->
            if (n > 0) tr("{0} retos", n) else tr("Un turno para ganar")
        }
        Modo.ESTANDAR -> tr("60 cartas \u00b7 duelo")
        // 100 desde Forge #12523 (31-10-2026): el Brawl de Arena (decision 623).
        Modo.BRAWL -> tr("100 cartas \u00b7 comandante")
        Modo.OATHBREAKER -> tr("Planeswalker + firma")
        Modo.OTROS -> tr("15 formatos")
        Modo.ONLINE -> tr("Hasta 6 jugadores")
        Modo.ENCICLOPEDIA -> tr("Todas las cartas")
        Modo.CARTAS -> forge.neo.NeoText.get("menu.custom.note")
        Modo.LOGROS -> tr("Tu progreso")
        Modo.ESTADISTICAS -> forge.neo.NeoText.get("history.year.title", java.time.LocalDate.now().year.toString())
        Modo.REPETICIONES -> tr("Tus 20 últimas")
    }

/**
 * EL COLOR DEL DIBUJO DE UN MODO.
 *
 * No es [Mana.tinta]: esa da oro a todo lo multicolor, y como casi todos los
 * modos son de dos colores el menu salia dorado de punta a punta.  El halo ya
 * ensenya los dos colores; el dibujo toma el que mejor le va a lo que dibuja.
 */
val Modo.tintaDeDibujo: Color
    get() = when (this) {
        Modo.TUTORIAL -> Mana.W
        Modo.COMMANDER -> Mana.Oro
        Modo.ASCENSO -> Mana.R
        Modo.QUEST -> Mana.W
        Modo.AVENTURA -> Mana.G
        Modo.ROGUE -> Mana.U
        Modo.CONQUEST -> Mana.Oro
        Modo.HORDA -> Mana.B
        Modo.LIGA -> Mana.W
        Modo.LUTE -> Mana.Oro
        Modo.DRAFT -> Mana.G
        Modo.SELLADO -> Mana.R
        Modo.PUZZLE -> Mana.U
        Modo.ESTANDAR -> Mana.U
        Modo.BRAWL -> Mana.W
        Modo.OATHBREAKER -> Mana.R
        Modo.OTROS -> Mana.C
        Modo.ONLINE -> Mana.U
        Modo.ENCICLOPEDIA -> Mana.U
        Modo.CARTAS -> Mana.Oro
        Modo.LOGROS -> Mana.Oro
        Modo.ESTADISTICAS -> Mana.G
        Modo.REPETICIONES -> Mana.U
    }

/**
 * LA TARJETA DE UN MODO (rehecha el 24-09-2026, para publicar).
 *
 * La anterior era un rectangulo con el mismo rombo, un degradado casi igual en
 * todas y una franja "JUGAR" debajo: funcional, y con cara de esqueleto.  Esta
 * se construye alrededor de **un dibujo por modo** ([ilustracionDeModo]) que
 * sale por la derecha de la tarjeta, con el halo de sus colores detras, y el
 * texto a la izquierda sobre un velo que lo mantiene legible.
 *
 * Lo que NO cambia, y es a proposito: la tarjeta apagada sigue diciendo **que
 * le falta** (decision 77), y el borde sigue siendo del color del modo.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TarjetaDeModo(modo: Modo, carpetasQueFaltan: Set<String>,
    compacta: Boolean = false, onLargo: (() -> Unit)? = null, onPulsar: () -> Unit) {
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()

    // SIN SUS RECURSOS, EL MODO NO ESTA LISTO AUNQUE SU CODIGO LO ESTE.
    //
    // Con `res/quest` fuera, la campanya sale **vacia y sin un solo error**, y
    // eso es indistinguible de que este rota.  Se dice antes de entrar, con la
    // carpeta escrita, que es lo unico accionable.
    val falta = modo.porQueNoSePuede(carpetasQueFaltan)
    val listo = falta == null

    // SIN `by` A PROPOSITO (decision 824): se leen al pintar y no al componer.
    // Leidos aqui, cada toque - tambien el que empieza un desplazamiento -
    // recomponia la tarjeta entera, textos incluidos, en cada fotograma.
    val escala = animateFloatAsState(
        targetValue = if (pulsado && listo) 0.97f else 1f,
        animationSpec = tween(120),
        label = "escala",
    )
    // Al pulsar se enciende el halo: es lo que dice "esto va a pasar" antes
    // de soltar, y dura lo que el dedo.
    val brillo = animateFloatAsState(
        targetValue = if (pulsado && listo) 1f else 0f,
        animationSpec = tween(160),
        label = "brillo",
    )

    val tinta = Mana.tinta(modo.colores)
    val colores = Mana.colores(modo.colores).ifEmpty { listOf(Mana.C) }
    val forma = RoundedCornerShape(14.dp)
    val alto = if (compacta) 118.dp else 156.dp

    Box(
        Modifier
            // En su propia capa: la tarjeta (tres degradados, el dibujo y los
            // textos) se pinta una vez y al desplazar solo se mueve la imagen.
            .graphicsLayer {
                scaleX = escala.value
                scaleY = escala.value
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .height(alto)
            .clip(forma)
            // Un pelo translucida: con un fondo elegido en Personalizar, se
            // intuye detras sin ensuciar el texto (el velo del Canvas manda).
            .background(Neo.Panel.copy(alpha = 0.90f))
            // El borde, encima del contenido como lo pone `border`, pero leyendo
            // el brillo al pintar.
            .drawWithContent {
                drawContent()
                val trazo = 1.dp.toPx()
                drawRoundRect(
                    brush = if (listo) {
                        Brush.linearGradient(
                            listOf(tinta.copy(alpha = 0.25f + 0.5f * brillo.value), tinta.copy(alpha = 0.7f)),
                        )
                    } else {
                        Brush.linearGradient(listOf(Neo.Borde, Neo.Borde))
                    },
                    topLeft = Offset(trazo / 2, trazo / 2),
                    size = Size(size.width - trazo, size.height - trazo),
                    cornerRadius = CornerRadius(14.dp.toPx() - trazo / 2),
                    style = Stroke(trazo),
                )
            }
            // La pulsacion larga entra a ordenar el menu (decision 495).
            .combinedClickable(interactionSource = interaccion, indication = null,
                onLongClick = onLargo, onClick = onPulsar),
    ) {
        // ---- el fondo: halo de los colores del modo, y el dibujo ----------
        // Con el ARABE (decision 205) el texto se va a la derecha, y el dibujo
        // tiene que irse a la izquierda: el lienzo se pinta con coordenadas
        // fijas y Compose no lo espeja solo.  Solo con el arabe elegido: con
        // cualquier otro idioma ni se anyade la capa, el lienzo es el de siempre.
        val espejoArabe = if (Traduccion.idioma == ARABE) Modifier.graphicsLayer { scaleX = -1f } else Modifier
        Canvas(Modifier.fillMaxSize().then(espejoArabe)) {
            val f = if (listo) 1f else 0.35f
            val centro = Offset(size.width - size.height * 0.47f, size.height * 0.52f)
            // Un halo por color, un poco desplazados: un modo de dos colores
            // se ve de dos colores, y no de su mezcla (que suele ser barro).
            colores.forEachIndexed { i, c ->
                val dx = (i - (colores.size - 1) / 2f) * size.height * 0.35f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(c.copy(alpha = (0.30f + 0.20f * brillo.value) * f), Color.Transparent),
                        center = centro + Offset(dx, 0f),
                        radius = size.height * 0.95f,
                    ),
                    radius = size.height * 0.95f,
                    center = centro + Offset(dx, 0f),
                )
            }
            ilustracionDeModo(
                modo,
                centro = centro,
                lado = size.height * 0.74f,
                tinta = lerp(modo.tintaDeDibujo, Color.White, 0.15f),
                fondo = Neo.Panel,
                fuerza = f,
            )
            // El velo del texto: de opaco a la izquierda a nada pasado el
            // centro.  Sin el, en las tarjetas estrechas del movil la
            // descripcion quedaba encima del trazo del dibujo.
            drawRect(
                Brush.horizontalGradient(
                    0f to Neo.Panel.copy(alpha = 0.92f),
                    0.45f to Neo.Panel.copy(alpha = 0.70f),
                    0.75f to Color.Transparent,
                ),
            )
            // La luz de arriba: un hilo del color del modo en el canto
            // superior, que es lo que da a la tarjeta canto de objeto.
            drawLine(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, tinta.copy(alpha = 0.6f * f), Color.Transparent),
                ),
                Offset(0f, 0.5f), Offset(size.width, 0.5f), strokeWidth = 1.5f,
            )
        }

        // ---- el texto ----------------------------------------------------
        Column(
            Modifier
                .fillMaxSize()
                .padding(
                    start = if (compacta) 14.dp else 18.dp,
                    top = if (compacta) 10.dp else 16.dp,
                    bottom = if (compacta) 10.dp else 14.dp,
                    // Deja sitio al dibujo, pero no todo: el velo hace el resto.
                    end = alto * 0.80f,
                ),
        ) {
            // Encoge lo justo antes de cortarse: "Rogue Commander" no cabia en
            // un movil con el tamanyo de pantalla grande (24-11-2026). Los que
            // caben salen exactamente igual que antes.
            // Con el alto de la letra entera, para que la descripcion no suba
            // al encoger y quede a la par que la de las tarjetas de al lado.
            val estiloTitulo = TextStyle(
                fontSize = if (compacta) 19.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
            )
            val medidor = androidx.compose.ui.text.rememberTextMeasurer()
            val densidad = androidx.compose.ui.platform.LocalDensity.current
            val altoTitulo = remember(medidor, densidad, compacta) {
                with(densidad) { medidor.measure("Ag", estiloTitulo).size.height.toDp() }
            }
            Box(Modifier.height(altoTitulo), contentAlignment = Alignment.CenterStart) {
                TextoQueCabe(
                    modo.titulo,
                    style = estiloTitulo,
                    color = if (listo) Neo.Texto else Neo.TextoSuave,
                    minimo = if (compacta) 14.sp else 16.sp,
                )
            }
            Spacer(Modifier.height(if (compacta) 3.dp else 5.dp))
            Text(
                modo.descripcion,
                style = TextStyle(
                    fontSize = if (compacta) 12.5.sp else 14.sp,
                    lineHeight = if (compacta) 16.sp else 19.sp,
                ),
                color = Neo.TextoSuave,
                maxLines = if (compacta) 2 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (listo) {
                    // Las pastillas de sus colores: el modo se acaba
                    // reconociendo por su color, igual que un mazo.
                    colores.forEach { c ->
                        Box(
                            Modifier
                                .padding(end = 3.dp)
                                .size(9.dp)
                                .clip(RoundedCornerShape(50))
                                .background(c),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        modo.etiqueta.uppercase(),
                        color = tinta.copy(alpha = 0.9f),
                        style = TextStyle(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        falta ?: "",
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * POR QUE NO SE PUEDE ENTRAR A ESTE MODO, o null si se puede.
 *
 * Dos motivos distintos y un solo sitio que los decide, que es lo que evita que
 * la tarjeta diga una cosa y el menu haga otra: **no esta hecho** (lo que
 * declara el propio modo) o **faltan sus recursos** (lo que ha encontrado el
 * arranque).  El segundo era la deuda apuntada desde el principio: sin
 * `res/quest` la Aventura sale vacia y **sin un solo error**, que es
 * indistinguible de que este rota.
 *
 * Y el mensaje dice la carpeta, que es lo unico accionable: hay que reinstalar
 * con los recursos completos (`compilar.cmd` a secas).
 */
fun Modo.porQueNoSePuede(carpetasQueFaltan: Set<String>): String? {
    val faltan = carpetas.filter { it in carpetasQueFaltan }
    if (faltan.isNotEmpty()) {
        return tr("faltan los recursos: {0}", "res/" + faltan.joinToString(", res/"))
    }
    return if (listo) null else falta
}

/**
 * EL LOGO: el del escritorio, el mismo del icono y de la pantalla de carga
 * (decisiones 110 y 120).  Antes aqui iba uno dibujado a mano - cinco rayos -
 * que no salia en ningun otro sitio: tres logos distintos para el mismo juego
 * es lo primero que delata una version a medias.
 */
@Composable
private fun Logo(lado: Dp = 56.dp, subtitulo: String? = null) {
    val pequenyo = lado < 48.dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(forge.neo.android.R.drawable.logo_arranque),
            contentDescription = "NeoForge",
            modifier = Modifier.size(lado),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                "NeoForge",
                style = TextStyle(fontSize = if (pequenyo) 20.sp else 30.sp, fontWeight = FontWeight.Bold),
                color = Neo.Texto,
            )
            Text(
                subtitulo ?: tr("Magic contra la IA, sobre el motor de Forge"),
                style = TextStyle(fontSize = if (pequenyo) 11.sp else 12.sp),
                color = Neo.TextoSuave,
                maxLines = 1,
            )
        }
    }
}

/** La version del APK, la que dice el manifiesto: una sola fuente de verdad. */
@Composable
internal fun versionDeLaApp(): String {
    val ctx = LocalContext.current
    return remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
            .getOrNull() ?: "?"
    }
}

/**
 * La version del motor, con EL MISMO texto que el menu del PC
 * (`Neo Forge 3.9 - Forge 2.0.15-SNAPSHOT - 2026-09-26`, con puntos medios).  Pedido por un
 * jugador el 27-09-2026 para saber si el movil y el PC corren lo mismo antes
 * de pasarse las partidas guardadas: por eso no se reformatea, se compara a
 * ojo.  Sale de `forge.neo.NeoVersion`, que llega por el jar (regla 2.2), y
 * `build.properties` viaja en el APK como cualquier recurso de un jar.
 * `null` si el jar no se sello (arranque sin Maven): mejor nada que `${...}`.
 */
@Composable
internal fun versionDelMotor(): String? =
    remember { runCatching { forge.neo.NeoVersion.label() }.getOrNull() }

/**
 * LA LINEA DE VERSION DEL MENU, sin decir dos veces el mismo numero.
 *
 * Desde la 1.0.8 el APK y el jar llevan UN solo numero, y salia
 * *"version 1.0.9 · Neo Forge 1.0.9 · Forge ..."* (Discord, 02-10-2026: "2
 * version numbers").  Si coinciden, basta la del motor, que es la que se
 * compara con el PC.  Si alguna vez NO coinciden (un APK con un jar de otra
 * version), se dicen las dos: ahi el numero repetido es justo el aviso.
 */
@Composable
internal fun lineaDeVersion(): String {
    val app = versionDeLaApp()
    val motor = versionDelMotor() ?: return tr("versión {0}", app)
    val delJar = remember { runCatching { forge.neo.NeoVersion.neoVersion() }.getOrNull() }
    return if (delJar == app) motor else tr("versión {0}", app) + " · " + motor
}
