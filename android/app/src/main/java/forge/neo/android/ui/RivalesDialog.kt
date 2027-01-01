package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.Rivales
import forge.neo.look.RivalSetup
import kotlinx.coroutines.launch

/**
 * CONTRA QUIEN JUEGAS.  Cuantos rivales, con que mazo y con que IA.
 *
 * **Commander se juega a cuatro**, y hasta ahora aqui solo se podia jugar a
 * dos: la partida se montaba con tu mazo y uno sorteado, sin nada que elegir.
 * Esta es la mitad que faltaba, y es la misma que el escritorio tiene repartida
 * por su pantalla de inicio (`HomeScreen`).
 *
 * **Por que un dialogo y no una pantalla mas.**  El caso normal - un rival,
 * mazo aleatorio, IA normal - no tiene que costar ni un toque de mas: se juega
 * dando a "Jugar" como siempre.  Esto se abre solo cuando de verdad quieres
 * cambiar algo, y el boton que lo abre ya dice como esta configurado ("2
 * rivales - IA agresiva"), asi que tampoco hay que abrirlo para saberlo.
 *
 * **Aleatorio es el valor por defecto de cada mazo rival, y eso es
 * deliberado**: elegir tres mazos a mano antes de cada partida es trabajo, y la
 * gracia de una partida a cuatro es justamente no saber que te vas a encontrar.
 * Quien quiera un emparejamiento concreto lo tiene a un toque.
 *
 * **Cada rival con su nombre, su cara y su IA** (decision 197, pedido en
 * Discord el 02-10-2026).  Se toca su cara para cambiarselos.  Se guarda en
 * `forge.neo.look.RivalSetup`, lo mismo que el PC, y no en [AjusteDeRivales]:
 * no es de esta partida sino de ese rival, y se queda.
 */
@Composable
fun RivalesDialog(
    ajuste: AjusteDeRivales,
    /** Todos los mazos del formato, para poder elegir el de un rival. */
    mazos: List<DeckLoader.DeckBrief>,
    /**
     * El tuyo.  Ya no se quita de la lista (decision 786, Discord 11-12-2026:
     * *"allow mirror matches"*): elegirlo a mano es pedir un espejo, y el PC ya
     * lo dejaba.  Lo que no hace es salir AL AZAR (`DeckLoader.mazosRivales`).
     * Y ese rival no ofrece "Comandante": lo elegido se recuerda por nombre de
     * mazo (`CommanderChoice`), asi que cambiaria tambien el tuyo.
     */
    miMazo: String?,
    /**
     * Cuantos rivales admite este formato.  Lo dice `NeoFormat`, no nosotros:
     * Commander 3, Estandar y Brawl 1.  Con 1 no se ofrece el selector - un
     * control que solo tiene una opcion no es un control.
     */
    maxRivales: Int = AjusteDeRivales.MAXIMO,
    onCambiar: (AjusteDeRivales) -> Unit,
    onCerrar: () -> Unit,
    /**
     * Elegir con que comandante juega el mazo de un rival (decision 184): la
     * clave de su mazo.  null = el formato no lo admite.  Lo elegido se
     * recuerda POR MAZO, igual que el tuyo.
     */
    onComandante: ((String) -> Unit)? = null,
    /** El formato, para el "al mejor de 3" que se recuerda por formato (decision 431). */
    formato: forge.neo.match.NeoFormat? = null,
) {
    val corta = LocalPantallaCorta.current
    // En vertical (decision 281): casi todo el ancho, y los botones del mazo de
    // cada rival en su propia fila (en una, "Cambiar" salia letra a letra).
    val estrecha = LocalPantallaEstrecha.current
    // Que rival tiene abierto su selector de mazo, o -1.
    var eligiendoPara by remember { mutableStateOf(-1) }
    // Que rival tiene abierta su ficha (nombre, cara e IA), o -1.
    var editando by remember { mutableStateOf(-1) }
    // Lo de cada rival vive en `RivalSetup` y no en un estado de Compose:
    // esto sube al cambiar algo, y lo que lo lee se vuelve a leer.
    var version by remember { mutableIntStateOf(0) }

    BackHandler(enabled = true) {
        when {
            eligiendoPara >= 0 -> eligiendoPara = -1
            editando >= 0 -> { editando = -1; version++ }
            else -> onCerrar()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.9f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(if (corta || estrecha) 12.dp else 24.dp)
                .fillMaxWidth(if (corta || estrecha) 0.96f else 0.66f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(if (corta) 14.dp else 20.dp),
        ) {
            if (eligiendoPara >= 0) {
                ElegirMazoDeRival(
                    indice = eligiendoPara,
                    mazos = mazos,
                    miMazo = miMazo,
                    generable = formato?.isCommanderStyle() == true,
                    elegido = ajuste.mazos.getOrNull(eligiendoPara),
                    onElegir = { clave ->
                        onCambiar(ajuste.conMazo(eligiendoPara, clave))
                        eligiendoPara = -1
                    },
                    onVolver = { eligiendoPara = -1 },
                )
                return@Box
            }
            if (editando >= 0) {
                EditarRival(editando, onVolver = { editando = -1; version++ })
                return@Box
            }

            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr("Contra qui\u00e9n juegas"),
                            color = Neo.Texto,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (maxRivales > 1) {
                                tr("Se juega a uno contra todos: los rivales tambi\u00e9n se atacan entre ellos.")
                            } else {
                                // Con un solo rival posible, decir POR QUE evita
                                // que parezca que falta el selector.
                                tr("Este formato se juega en duelo: solo Commander admite m\u00e1s de un rival.")
                            },
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                }

                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(16.dp))

                if (maxRivales > 1) {
                    Rotulo(tr("Cu\u00e1ntos rivales"))
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..maxRivales).forEach { n ->
                            Segmento(
                                texto = if (n == 1) tr("1 rival") else tr("{0} rivales", n),
                                elegido = ajuste.cuantos == n,
                            ) { onCambiar(ajuste.conCuantos(n)) }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // LAS VARIANTES se declaran aqui arriba: los equipos dependen de
                // Two-Headed Giant (decision 687), y 2HG no se junta con
                // Planechase ni con Archenemy (encender uno apaga los otros,
                // como el lobby de Forge y el escritorio).
                var planechase by remember {
                    mutableStateOf(Ajustes.leerBool(forge.neo.NeoSettings.PLANECHASE, false))
                }
                var archienemigo by remember {
                    mutableStateOf(Ajustes.leerBool(forge.neo.NeoSettings.ARCHENEMY, false))
                }
                var dosCabezas by remember {
                    mutableStateOf(Ajustes.leerBool(forge.neo.NeoSettings.TWO_HEADED_GIANT, false))
                }
                val con2hg = formato != null && dosCabezas &&
                    forge.neo.match.TwoHeadedGiant.applies(true, formato.gameType, minOf(ajuste.cuantos, maxRivales))

                // EQUIPOS (decision 605), como el desplegable "Equipo" del lobby
                // de Forge y el del escritorio: cada asiento en el suyo es todos
                // contra todos; dos en el mismo juegan juntos (2 contra 2, 1
                // contra 3).  Se guarda por formato, igual que en el PC.
                if (formato != null && ajuste.cuantos >= 2) {
                    Equipos(formato, ajuste.cuantos, con2hg)
                    Spacer(Modifier.height(16.dp))
                }

                Rotulo(tr("C\u00f3mo juega la IA"))
                Spacer(Modifier.height(5.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PerfilDeIA.entries.forEach { perfil ->
                        Segmento(
                            texto = perfil.etiqueta,
                            elegido = ajuste.perfil == perfil,
                        ) { onCambiar(ajuste.conPerfil(perfil)) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    ajuste.perfil.explicacion,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                // El pozo del sorteo, solo si alguien sortea: la general o un
                // rival con "Al azar" en su ficha.
                val algunoAlAzar = remember(version, ajuste.cuantos) {
                    (0 until ajuste.cuantos).any {
                        runCatching { RivalSetup.mode(it) }.getOrDefault("") == RivalSetup.RANDOM
                    }
                }
                if (ajuste.perfil == PerfilDeIA.AL_AZAR || algunoAlAzar) {
                    Spacer(Modifier.height(8.dp))
                    PozoDelSorteo()
                }
                // TUS PERFILES DE IA (decision 778): traer un .ai y quitarlo.
                Spacer(Modifier.height(10.dp))
                PerfilesPropios { quitado ->
                    if (quitado != null && ajuste.perfil.clave.equals(quitado, ignoreCase = true)) {
                        onCambiar(ajuste.conPerfil(PerfilDeIA.NORMAL))
                    }
                    version++
                }

                Spacer(Modifier.height(16.dp))

                // AL MEJOR DE 1 O DE 3 (decision 431, Discord 19-10-2026: "there
                // is no bo3 option, correct?").  El boton PARTIDO del escritorio,
                // con sus textos (jar) y guardado igual: por formato.
                if (formato != null) {
                    var partidas by remember(formato) {
                        mutableIntStateOf(runCatching { forge.neo.NeoSettings.bestOf(formato) }.getOrDefault(1))
                    }
                    Rotulo(forge.neo.NeoText.get("home.match"))
                    Spacer(Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in listOf(1, 3, 5)) {
                            Segmento(
                                texto = forge.neo.NeoText.get("home.bo" + n),
                                elegido = partidas == n,
                            ) {
                                partidas = n
                                runCatching { forge.neo.NeoSettings.setBestOf(formato, n) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // RIVALES AL AZAR POR BRACKET (decision 703): cualquiera, como
                // mucho el tuyo, el mismo o como poco el tuyo.  Solo en
                // Commander y similares, y solo para los rivales al azar.  La
                // fila se desliza de lado: en vertical no cabe entera.
                if (formato != null && runCatching { forge.neo.deck.DeckBracket.appliesTo(formato) }.getOrDefault(false)) {
                    var limite by remember(formato) {
                        mutableStateOf(runCatching { forge.neo.deck.DeckBracket.limit(formato) }
                            .getOrDefault(forge.neo.deck.DeckBracket.Limit.ANY))
                    }
                    Rotulo(forge.neo.NeoText.get("bracket.limit"))
                    Spacer(Modifier.height(5.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (l in forge.neo.deck.DeckBracket.Limit.values()) {
                            Segmento(texto = l.label(), elegido = limite == l) {
                                limite = l
                                runCatching { forge.neo.deck.DeckBracket.setLimit(formato, l) }
                            }
                        }
                    }
                    Text(
                        forge.neo.NeoText.get("bracket.limit.tip"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                    Spacer(Modifier.height(16.dp))
                }

                // PLANECHASE (decision 264): se recuerda, como en el escritorio.
                Rotulo(tr("Variante"))
                Spacer(Modifier.height(5.dp))
                // Y "un mazo para todos" (decision 282), solo con Planechase puesto.
                var compartido by remember {
                    mutableStateOf(Ajustes.leerBool(forge.neo.NeoSettings.PLANECHASE_SHARED, false))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Segmento(texto = "Planechase", elegido = planechase) {
                        planechase = !planechase
                        Ajustes.escribirBool(forge.neo.NeoSettings.PLANECHASE, planechase)
                        if (planechase && dosCabezas) {
                            dosCabezas = false
                            Ajustes.escribirBool(forge.neo.NeoSettings.TWO_HEADED_GIANT, false)
                        }
                    }
                    if (planechase) {
                        Spacer(Modifier.width(6.dp))
                        Segmento(texto = tr("Un mazo para todos"), elegido = compartido) {
                            compartido = !compartido
                            Ajustes.escribirBool(forge.neo.NeoSettings.PLANECHASE_SHARED, compartido)
                        }
                    }
                }
                if (planechase && compartido) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("Un solo mazo planar del que salen los planos de todos, sin repetir ninguno, en vez de uno por jugador. Es como lo juega mucha gente."),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("Planos y dado planar: cada jugador lleva un mazo planar al azar. El plano activo sale arriba; para tirar el dado, toca \u00abPlanar Dice\u00bb en tu zona de mando, en tu fase principal."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                Spacer(Modifier.height(10.dp))

                // ARCHENEMY (11-10-2026), como el escritorio: el interruptor y
                // quien es el archienemigo.  Lo hace `forge.neo.match.Archenemy`.
                // Solo a CUATRO, tu y tres rivales (decision 330): es uno
                // contra un equipo.  Ni en duelo (Estandar y los demas, que
                // aqui son siempre a uno) ni en Commander a dos o a tres.
                if (minOf(ajuste.cuantos, maxRivales) >= forge.neo.match.Archenemy.MIN_OPPONENTS) {
                var quien by remember {
                    mutableStateOf(Ajustes.leer(forge.neo.NeoSettings.ARCHENEMY_WHO, "me"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Segmento(texto = "Archenemy", elegido = archienemigo) {
                        archienemigo = !archienemigo
                        Ajustes.escribirBool(forge.neo.NeoSettings.ARCHENEMY, archienemigo)
                        if (archienemigo && dosCabezas) {
                            dosCabezas = false
                            Ajustes.escribirBool(forge.neo.NeoSettings.TWO_HEADED_GIANT, false)
                        }
                    }
                    if (archienemigo) {
                        listOf("me" to tr("T\u00fa"), "rival" to tr("Un rival"), "all" to tr("Todos")).forEach { (id, texto) ->
                            Spacer(Modifier.width(6.dp))
                            Segmento(texto = texto, elegido = quien == id) {
                                quien = id
                                Ajustes.escribir(forge.neo.NeoSettings.ARCHENEMY_WHO, id)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    when {
                        !archienemigo -> tr("Un jugador es el archienemigo: 40 vidas (60 en Commander), empieza \u00e9l y pone en marcha un esquema al principio de cada fase principal suya. Los dem\u00e1s juegan juntos contra \u00e9l. Los esquemas salen de la secci\u00f3n de esquemas del mazo, o 20 al azar.")
                        quien == "rival" -> tr("Un rival al azar es el archienemigo, y t\u00fa vas con los dem\u00e1s contra \u00e9l.")
                        quien == "all" -> tr("Archenemy Rumble: todos son archienemigos, cada uno con sus esquemas y 40 vidas, todos contra todos.")
                        else -> tr("T\u00fa eres el archienemigo, contra todos los rivales en un equipo. Es como lo juega Forge de f\u00e1brica.")
                    },
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                }

                // TWO-HEADED GIANT (decision 687; itch.io, 16-11-2026), como el
                // escritorio: solo a CUATRO y en Commander o un construido.  Lo
                // hace `forge.neo.match.TwoHeadedGiant` del jar; el texto es el
                // suyo (`home.2hg.tip`), ya en los once idiomas.
                if (formato != null && forge.neo.match.TwoHeadedGiant.appliesTo(formato.gameType) &&
                    minOf(ajuste.cuantos, maxRivales) == forge.neo.match.TwoHeadedGiant.OPPONENTS
                ) {
                    Spacer(Modifier.height(10.dp))
                    Segmento(texto = forge.neo.NeoText.get("home.2hg"), elegido = dosCabezas) {
                        dosCabezas = !dosCabezas
                        Ajustes.escribirBool(forge.neo.NeoSettings.TWO_HEADED_GIANT, dosCabezas)
                        if (dosCabezas) {
                            planechase = false
                            archienemigo = false
                            Ajustes.escribirBool(forge.neo.NeoSettings.PLANECHASE, false)
                            Ajustes.escribirBool(forge.neo.NeoSettings.ARCHENEMY, false)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        forge.neo.NeoText.get("home.2hg.tip"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                // TINY LEADERS A 20 (decision 890): solo en ese modo, como el PC.
                if (forge.neo.match.TinyLife.appliesTo(formato)) {
                    var veinte by remember {
                        mutableStateOf(Ajustes.leerBool(forge.neo.NeoSettings.TINY_LIFE_20, false))
                    }
                    Spacer(Modifier.height(10.dp))
                    Segmento(texto = forge.neo.NeoText.get("home.tiny20"), elegido = veinte) {
                        veinte = !veinte
                        Ajustes.escribirBool(forge.neo.NeoSettings.TINY_LIFE_20, veinte)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        forge.neo.NeoText.get("home.tiny20.tip"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                Spacer(Modifier.height(16.dp))

                // Como se llaman en la partida (decision 588): la misma clave
                // que el PC (Personalizar -> Rivales).
                Rotulo(tr("Nombres en la partida"))
                Spacer(Modifier.height(5.dp))
                var modoNombres by remember {
                    mutableStateOf(runCatching { forge.neo.NeoSettings.aiNames() }.getOrDefault(""))
                }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        forge.neo.NeoSettings.AI_NAMES_SAVED to tr("Los de siempre"),
                        forge.neo.NeoSettings.AI_NAMES_RANDOM to tr("Al azar en cada partida"),
                        forge.neo.NeoSettings.AI_NAMES_COMMANDER to tr("El de su comandante"),
                    ).forEach { (clave, texto) ->
                        Segmento(texto = texto, elegido = modoNombres == clave) {
                            modoNombres = clave
                            Ajustes.escribir(forge.neo.NeoSettings.AI_NAMES, clave)
                        }
                    }
                }
                Text(
                    tr("«El de su comandante» usa el nombre corto del comandante de su mazo (Krenko, Atraxa); sin comandante, el de siempre. No cambia a los que juega una persona."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                Spacer(Modifier.height(16.dp))

                Rotulo(tr("Cada rival y su mazo"))
                Text(
                    tr("Toca su cara para cambiarle el nombre, la cara o la IA. Con \"Persona\" ese mazo lo juega alguien en este mismo móvil: os lo vais pasando."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                Spacer(Modifier.height(5.dp))
                // BARAJAR LOS ASIENTOS (decision 875): los mismos mazos en otro
                // orden de turnos.  Solo si cambiaria algo, como en el PC; la
                // regla y los textos son los del jar (`SeatShuffle`).
                if (formato != null && ajuste.cuantos > 1) {
                    val quieto = java.util.function.IntPredicate { RivalSetup.isHuman(it) }
                    fun equiposDeAhora(): IntArray? = runCatching {
                        forge.neo.match.SeatShuffle.teamsFor(formato, ajuste.cuantos,
                            forge.neo.match.NeoTeams.fromSetting(forge.neo.NeoSettings.teams(formato), ajuste.cuantos))
                    }.getOrNull()
                    val pedidos = ajuste.mazosPedidos()
                    if (remember(version, pedidos) {
                            runCatching { forge.neo.match.SeatShuffle.canChange(pedidos, equiposDeAhora(), quieto) }
                                .getOrDefault(false)
                        }
                    ) {
                        var siempre by remember { mutableStateOf(forge.neo.match.SeatShuffle.eachGame()) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BotonPlano(forge.neo.NeoText.get("home.shuffle")) {
                                val orden = forge.neo.match.SeatShuffle.different(pedidos, equiposDeAhora(), quieto)
                                onCambiar(ajuste.copy(mazos =
                                    forge.neo.match.SeatShuffle.apply(pedidos, orden) + ajuste.mazos.drop(pedidos.size)))
                            }
                            Spacer(Modifier.width(6.dp))
                            Segmento(texto = forge.neo.NeoText.get("home.shuffle.each"), elegido = siempre) {
                                siempre = !siempre
                                forge.neo.match.SeatShuffle.setEachGame(siempre)
                            }
                        }
                        Text(
                            forge.neo.NeoText.get("home.shuffle.tip"),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    (0 until ajuste.cuantos).forEach { i ->
                        val clave = ajuste.mazos.getOrNull(i)
                        val nombre = clave?.let { c ->
                            DeckLoader.coleccionDeAzar(c)?.let { tr("Al azar de {0}", it) }
                                ?: DeckLoader.listaDeAzar(c)?.let {
                                    if (it == DeckLoader.LISTA_GENERADA) tr("Uno nuevo en cada partida")
                                    else tr("Al azar de {0}", nombreDeLista(it))
                                }
                                ?: mazos.firstOrNull { it.clave == c }?.nombre
                        }
                        val quien = remember(version, i) { Rivales.nombre(i) }
                        val cara = remember(version, i) { runCatching { RivalSetup.avatar(i) }.getOrDefault("") }
                        val modo = remember(version, i) { runCatching { RivalSetup.mode(i) }.getOrDefault("") }
                        // HOT SEAT (decision 221): este rival lo juega una persona.
                        var persona by remember(version, i) {
                            mutableStateOf(runCatching { RivalSetup.isHuman(i) }.getOrDefault(false))
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(Neo.Mesa.copy(alpha = 0.6f))
                                .border(1.dp, Neo.Borde, RoundedCornerShape(7.dp))
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Su ficha: cara, nombre y, si tiene una propia, su IA.
                            Row(
                                Modifier
                                    .clickable { editando = i }
                                    .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 6.dp)
                                    .width(if (estrecha) 112.dp else 128.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CaraDeRival(cara, quien, 30.dp)
                                Spacer(Modifier.width(7.dp))
                                Column {
                                    Text(
                                        quien,
                                        color = Neo.Texto,
                                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (persona) tr("Persona")
                                        else if (modo.isEmpty()) tr("IA general")
                                        else tr("IA {0}", PerfilDeIA.deClave(modo).enFrase),
                                        color = if (persona) Neo.Aviso else if (modo.isEmpty()) Neo.TextoSuave else Neo.Acento,
                                        style = TextStyle(fontSize = 10.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            // IA o PERSONA: quien juega este mazo.  Con una
                            // persona se juega en este mismo movil, pasandoselo
                            // (hot seat).  Se recuerda.
                            Chip(
                                if (persona) tr("Persona") else tr("IA"),
                                persona,
                                Neo.Aviso,
                            ) {
                                persona = !persona
                                runCatching { RivalSetup.setHuman(i, persona) }
                                version++
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(
                                Modifier
                                    .weight(1f)
                                    .clickable { eligiendoPara = i }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                            Text(
                                nombre ?: tr("Aleatorio"),
                                color = if (nombre == null) Neo.TextoSuave else Neo.Texto,
                                style = TextStyle(
                                    fontSize = 13.sp,
                                    fontWeight = if (nombre == null) FontWeight.Normal else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            // La corona: con que comandante juega ese mazo.  Solo
                            // con un mazo concreto (al azar no hay mazo aun).
                            if (!estrecha && nombre != null && clave != null && onComandante != null &&
                                !DeckLoader.esAzarAcotado(clave) && clave != miMazo &&
                                mazos.firstOrNull { it.clave == clave }?.comandante != null
                            ) {
                                BotonPlano(tr("Comandante")) { onComandante(clave) }
                                Spacer(Modifier.width(6.dp))
                            }
                            if (!estrecha && nombre != null) {
                                BotonPlano(tr("Aleatorio")) { onCambiar(ajuste.conMazo(i, null)) }
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(tr("Cambiar"), color = Neo.Acento, style = TextStyle(fontSize = 12.sp), maxLines = 1)
                            }
                        }
                        // En vertical, los botones del mazo debajo de su fila.
                        if (estrecha && nombre != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                if (clave != null && onComandante != null &&
                                    !DeckLoader.esAzarAcotado(clave) && clave != miMazo &&
                                    mazos.firstOrNull { it.clave == clave }?.comandante != null
                                ) {
                                    BotonPlano(tr("Comandante")) { onComandante(clave) }
                                    Spacer(Modifier.width(6.dp))
                                }
                                BotonPlano(tr("Aleatorio")) { onCambiar(ajuste.conMazo(i, null)) }
                            }
                        }
                    }
                }

                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    BotonGrande(tr("Listo"), onPulsar = onCerrar)
                }
            }
        }
    }
}

@Composable
private fun ElegirMazoDeRival(
    indice: Int,
    mazos: List<DeckLoader.DeckBrief>,
    /** El tuyo: se puede elegir a mano (decision 786), pero no cuenta en los "al azar", donde no sale. */
    miMazo: String?,
    /** Si se ofrece «uno nuevo en cada partida» (decision 597): solo con comandante. */
    generable: Boolean,
    elegido: String?,
    onElegir: (String?) -> Unit,
    onVolver: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("Mazo de {0}", Rivales.nombre(indice)),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            BotonPlano(tr("Volver"), onPulsar = onVolver)
        }
        // BUSCAR Y FILTRAR, como en tu propio mazo (decision 682, Discord,
        // 15-11-2026: *"Often I'd like to do a specific matchup but it is not easy
        // scrolling all say 400 decks"*).  Por nombre, comandante, coleccion o
        // expansion; los colores, "contiene TODOS los marcados" como en
        // DeckPickerScreen; y de quien es.  Con algo puesto, los azares se
        // apartan: lo que se busca es uno concreto.
        var busca by remember { mutableStateOf("") }
        var colores by remember { mutableStateOf(0) }
        var deQuien by remember { mutableStateOf(0) }
        val visibles = remember(mazos, busca, colores, deQuien) {
            val q = busca.trim()
            mazos.filter { m ->
                (q.isEmpty() || m.nombre.contains(q, ignoreCase = true) ||
                    (m.comandante?.nombre?.contains(q, ignoreCase = true) ?: false) ||
                    (m.coleccion?.contains(q, ignoreCase = true) ?: false) ||
                    m.edicion.contains(q, ignoreCase = true) ||
                    (m.eraNombre?.contains(q, ignoreCase = true) ?: false)) &&
                    (colores == 0 || (m.colores and colores) == colores) &&
                    when (deQuien) {
                        1 -> m.origen == DeckLoader.Origen.MIO
                        2 -> m.origen == DeckLoader.Origen.PRECON
                        else -> true
                    }
            }
        }
        val filtrando = busca.isNotBlank() || colores != 0 || deQuien != 0
        Spacer(Modifier.height(8.dp))
        CampoDeTexto(busca, Modifier.fillMaxWidth(), marcador = tr("Buscar mazo o comandante")) { busca = it }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Mana.ORDEN.forEach { m ->
                FiltroDeColor(mascara = m, activo = colores and m != 0, onPulsar = { colores = colores xor m })
            }
            Spacer(Modifier.width(4.dp))
            BotonPlano((if (deQuien == 1) "\u2713 " else "") + tr("Mis mazos")) { deQuien = if (deQuien == 1) 0 else 1 }
            BotonPlano((if (deQuien == 2) "\u2713 " else "") + tr("Los de Forge")) { deQuien = if (deQuien == 2) 0 else 2 }
        }
        if (filtrando) {
            Spacer(Modifier.height(4.dp))
            Text(tr("{0} de {1} mazos", visibles.size, mazos.size), color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp))
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.heightIn(max = 320.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            item {
                // "Aleatorio" va el PRIMERO y no al final de una lista de
                // cientos: es lo que elige casi todo el mundo casi siempre, y
                // ademas es a lo que se vuelve cuando uno se arrepiente.
                FilaDeMazoRival(tr("Aleatorio"), tr("lo sortea la partida"), elegido == null) {
                    onElegir(null)
                }
            }
            // UNO NUEVO EN CADA PARTIDA (decision 597): lo monta el generador
            // de Forge al empezar, y no se guarda.  Justo debajo de
            // "Aleatorio": es el otro azar, el que no sale de tus listas.
            if (generable && !filtrando) {
                item(key = "azar-generado") {
                    val clave = DeckLoader.claveAzarDeLista(DeckLoader.LISTA_GENERADA)
                    FilaDeMazoRival(
                        tr("Uno nuevo en cada partida"),
                        tr("un comandante al azar y un mazo para él, montado al empezar con lo que se juega en mazos reales; no se guarda"),
                        elegido == clave,
                    ) { onElegir(clave) }
                }
            }
            // Al azar DE UNA LISTA (decision 270): las mismas que tu propio
            // azar - tus mazos y los de Forge -, si tienen alguno.
            for (lista in listOf("mine", "stock")) {
                val cuantos = mazos.count {
                    it.clave != miMazo && if (lista == "mine") it.origen == DeckLoader.Origen.MIO
                    else it.origen == DeckLoader.Origen.PRECON
                }
                if (cuantos > 0 && !filtrando) {
                    item(key = "azar-lista-" + lista) {
                        val clave = DeckLoader.claveAzarDeLista(lista)
                        FilaDeMazoRival(
                            tr("Al azar de {0}", nombreDeLista(lista)),
                            tr("{0} mazos de esa lista", cuantos),
                            elegido == clave,
                        ) { onElegir(clave) }
                    }
                }
            }
            // Al azar DENTRO de una coleccion, una fila por coleccion con mazos.
            val colecciones = mazos.filter { it.clave != miMazo }.mapNotNull { it.coleccion }.groupingBy { it }.eachCount()
            if (!filtrando) colecciones.toSortedMap().forEach { (nombre, cuantos) ->
                item(key = "azar-" + nombre) {
                    val clave = DeckLoader.claveAzarDe(nombre)
                    FilaDeMazoRival(
                        tr("Al azar de {0}", nombre),
                        tr("{0} mazos de esa colecci\u00f3n", cuantos),
                        elegido == clave,
                    ) { onElegir(clave) }
                }
            }
            items(visibles, key = { it.clave }) { m ->
                // El comandante primero cuando lo hay: en Commander un mazo se
                // reconoce por su comandante mucho antes que por su nombre.
                // Y la coleccion, si esta en una: asi se elige uno concreto de
                // ella sabiendo de donde sale (decision 175).
                val detalle = listOfNotNull(
                    m.coleccion,
                    m.comandante?.nombre,
                    m.edicion.ifBlank { null },
                    tr("{0} cartas", m.cartas),
                ).joinToString("  -  ")
                FilaDeMazoRival(m.nombre, detalle, elegido == m.clave) { onElegir(m.clave) }
            }
        }
    }
}

@Composable
private fun FilaDeMazoRival(
    nombre: String,
    detalle: String,
    elegido: Boolean,
    onPulsar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (elegido) Neo.Acento.copy(alpha = 0.18f) else Neo.Mesa.copy(alpha = 0.5f))
            .border(
                1.dp,
                if (elegido) Neo.Acento.copy(alpha = 0.7f) else Neo.Borde,
                RoundedCornerShape(6.dp),
            )
            .clickable(onClick = onPulsar)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                nombre,
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detalle.isNotBlank()) {
                Text(
                    detalle,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Rotulo(texto: String) {
    Text(
        texto.uppercase(),
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
    )
}

@Composable
private fun Segmento(texto: String, elegido: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (elegido) Neo.Acento else Neo.Mesa.copy(alpha = 0.6f))
            .border(
                1.dp,
                if (elegido) Neo.Acento else Neo.Borde,
                RoundedCornerShape(6.dp),
            )
            .clickable(onClick = onPulsar)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            texto,
            color = if (elegido) Neo.Mesa else Neo.Texto,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (elegido) FontWeight.Bold else FontWeight.Normal,
            ),
        )
    }
}

/**
 * LA CARA DE UN RIVAL, redonda.  Sin cara elegida, la inicial de su nombre:
 * es como se han visto siempre las chapas en Android, y quien no toque esto no
 * tiene por que ver su mesa cambiada (decision 197).
 */
@Composable
internal fun CaraDeRival(id: String?, nombre: String, tamano: Dp, modifier: Modifier = Modifier) {
    val opcion = remember(id, Personalizacion.version) { Personalizacion.opcionDeCara(id) }
    val imagen = imagenDeOpcion(opcion, 160)
    Box(
        modifier
            .size(tamano)
            .clip(CircleShape)
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (imagen != null) {
            Image(imagen, contentDescription = nombre, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        } else {
            Text(
                nombre.take(1).uppercase(),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = (tamano.value * 0.42f).sp, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/**
 * ENTRE QUE IAS SE SORTEA "Al azar".  Es una sola para todos los rivales, la
 * misma clave que el PC (`aiPool`), y siempre queda una marcada: un pozo vacio
 * no tiene de donde sacar.
 */
/**
 * TUS PERFILES DE IA (decision 778, Discord 07-12-2026: *"Are there any plans
 * to bring custom AI profiles for opponents in the android version?"*).
 *
 * Lo mismo que el escritorio (`LookScreen.aiImportRow`), y con la misma logica
 * del jar: [forge.neo.look.AiProfiles] lo copia limpio a tus datos y desde ese
 * momento sale arriba, en la ficha de cada rival y en el pozo del sorteo.  En
 * el PC se quita con clic derecho en el pozo; aqui, que no hay clic derecho,
 * cada uno lleva su "Quitar" debajo.
 *
 * El nombre del perfil es el del FICHERO (`AiProfiles.importFile`), y lo que
 * da el selector es un `content://` sin nombre: se copia a uno temporal que se
 * llama como el original.
 *
 * @param onCambio tras importar (null) o quitar (su nombre): repintar, y si se
 *                 ha quitado el perfil general, volver a Normal
 */
@Composable
private fun PerfilesPropios(onCambio: (quitado: String?) -> Unit) {
    val ctx = LocalContext.current
    val alcance = rememberCoroutineScope()
    var estado by remember { mutableStateOf<String?>(null) }
    var trabajando by remember { mutableStateOf(false) }
    var propios by remember {
        mutableStateOf(runCatching { forge.neo.look.AiProfiles.custom().toList() }.getOrDefault(emptyList()))
    }
    fun releer() {
        propios = runCatching { forge.neo.look.AiProfiles.custom().toList() }.getOrDefault(emptyList())
    }
    val traer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !trabajando) {
            trabajando = true
            alcance.launch {
                estado = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { importarPerfil(ctx, uri) }
                releer()
                trabajando = false
                onCambio(null)
            }
        }
    }
    BotonPlano(forge.neo.NeoText.get("look.rivals.aiImport"), habilitado = !trabajando) {
        // .ai no tiene tipo propio (Android lo toma por Illustrator), asi que
        // se deja elegir cualquiera: AiProfiles ya dice si no le vale.
        runCatching { traer.launch(arrayOf("*/*")) }
            .onFailure { estado = tr("No hay ningún selector de archivos en este móvil.") }
    }
    Spacer(Modifier.height(4.dp))
    Text(
        tr("Un perfil de IA de Forge es un fichero de texto con una línea AJUSTE=valor por ajuste: cuándo hace mulligan, cuánto arriesga al atacar... Tráelo aquí y saldrá arriba, en cada rival y en el sorteo."),
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 10.sp),
    )
    estado?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, color = Neo.Aviso, style = TextStyle(fontSize = 11.sp))
    }
    propios.forEach { nombre ->
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                nombre,
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(10.dp))
            BotonPlano(tr("Quitar"), habilitado = !trabajando) {
                if (runCatching { forge.neo.look.AiProfiles.delete(nombre) }.getOrDefault(false)) {
                    estado = forge.neo.NeoText.get("look.rivals.aiImport.removed", nombre)
                    // Del pozo tambien, o el sorteo podria tocar uno que ya no esta.
                    runCatching {
                        val pozo = RivalSetup.pool().filterNot { it.equals(nombre, ignoreCase = true) }
                        if (pozo.isNotEmpty()) RivalSetup.setPool(pozo)
                    }
                }
                releer()
                onCambio(nombre)
            }
        }
    }
}

/** Trae un perfil de IA elegido en el selector; devuelve lo que hay que decir. */
private fun importarPerfil(ctx: android.content.Context, uri: android.net.Uri): String {
    val carpeta = java.io.File(ctx.cacheDir, "perfil-ia")
    return try {
        val nombre = runCatching {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "IA.ai"
        carpeta.deleteRecursively()
        carpeta.mkdirs()
        val tmp = java.io.File(carpeta, nombre)
        // Un perfil son unas decenas de lineas: si pasa de 1 MB no es un perfil
        // (y leerlo entero seria cargar en memoria un video por error).
        val tope = 1L shl 20
        val leidos = (ctx.contentResolver.openInputStream(uri) ?: error("sin datos")).use { ent ->
            tmp.outputStream().use { sal ->
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val n = ent.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > tope) break
                    sal.write(buf, 0, n)
                }
                total
            }
        }
        if (leidos > tope) return forge.neo.NeoText.get("look.rivals.aiImport.bad")
        val r = forge.neo.look.AiProfiles.importFile(tmp)
        when {
            r.name == null -> forge.neo.NeoText.get("look.rivals.aiImport.bad")
            r.skipped.isEmpty() -> forge.neo.NeoText.get("look.rivals.aiImport.ok", r.name, r.settings)
            else -> forge.neo.NeoText.get("look.rivals.aiImport.skipped", r.name, r.settings, r.skipped.size, r.skipped[0])
        }
    } catch (e: Exception) {
        android.util.Log.w("NeoRivales", "no se ha podido importar el perfil de IA " + uri, e)
        forge.neo.NeoText.get("look.rivals.aiImport.bad")
    } finally {
        carpeta.deleteRecursively()
    }
}

@Composable
private fun PozoDelSorteo() {
    var pozo by remember {
        mutableStateOf(runCatching { RivalSetup.pool().toList() }.getOrDefault(emptyList()))
    }
    Rotulo(tr("Al azar, entre"))
    Spacer(Modifier.height(5.dp))
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PerfilDeIA.DE_FORGE.forEach { p ->
            val dentro = p.clave in pozo
            Segmento(texto = p.etiqueta, elegido = dentro) {
                val nuevo = when {
                    !dentro -> pozo + p.clave
                    pozo.size > 1 -> pozo - p.clave
                    else -> pozo
                }
                pozo = nuevo
                runCatching { RivalSetup.setPool(nuevo) }
            }
        }
    }
    Spacer(Modifier.height(3.dp))
    Text(
        tr("Siempre queda una marcada: si no, no habría entre qué sortear."),
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 10.sp),
    )
}

/**
 * LA FICHA DE UN RIVAL: su nombre, su cara y como juega.
 *
 * Todo se guarda al tocarlo, sin "Guardar": es lo que hace el resto de este
 * dialogo, y un boton de guardar que se olvida de pulsar es un cambio perdido.
 */
/**
 * TUS VECINOS DEL DRAFT, y donde se cambian (decision 700; Discord, 18-11-2026:
 * *"I have looked around and really cannot find where to customize the
 * opponents in the draft environment (or at all on android)"*).  Los rivales
 * con nombre de "Contra quien juegas" se sientan a tu lado en el draft
 * (decision 695), pero desde el draft no habia forma de saberlo ni de llegar.
 * Esto los ensenya con su asiento (`DraftSeats.neighbor`, del jar, la misma
 * cuenta que el reparto) y abre su ficha de siempre (`EditarRival`).
 */
@Composable
fun VecinosDelDraftDialog(onCerrar: () -> Unit) {
    val corta = LocalPantallaCorta.current
    val estrecha = LocalPantallaEstrecha.current
    var editando by remember { mutableStateOf(-1) }
    var version by remember { mutableIntStateOf(0) }

    BackHandler(enabled = true) {
        if (editando >= 0) { editando = -1; version++ } else onCerrar()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.9f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(if (corta || estrecha) 12.dp else 24.dp)
                .fillMaxWidth(if (corta || estrecha) 0.96f else 0.66f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(if (corta) 14.dp else 20.dp),
        ) {
            if (editando >= 0) {
                EditarRival(editando, onVolver = { editando = -1; version++ })
                return@Box
            }
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            forge.neo.NeoText.get("draft.neighbors.title"),
                            color = Neo.Texto,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            forge.neo.NeoText.get("draft.neighbors.help"),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                }
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.runtime.key(version) {
                        for (i in 0 until RivalSetup.SEATS) {
                            val nombre = runCatching { RivalSetup.name(i) }.getOrNull().orEmpty()
                            val cara = runCatching { RivalSetup.avatar(i) }.getOrNull().orEmpty()
                            val dondeSeSienta = runCatching {
                                forge.neo.draft.DraftSeats.neighbor(
                                    i, VECINOS_RIVALES, nombre.ifBlank { tr("Rival {0}", i + 1) },
                                )
                            }.getOrNull() ?: tr("Rival {0}", i + 1)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(Neo.Mesa.copy(alpha = 0.6f))
                                    .border(1.dp, Neo.Borde, RoundedCornerShape(7.dp))
                                    .clickable { editando = i }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CaraDeRival(cara, nombre.ifBlank { Rivales.nombreDeFabrica(i) }, 30.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        dondeSeSienta,
                                        color = if (nombre.isBlank()) Neo.TextoSuave else Neo.Texto,
                                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (nombre.isBlank()) Text(
                                        forge.neo.NeoText.get("draft.neighbors.random"),
                                        color = Neo.TextoSuave,
                                        style = TextStyle(fontSize = 11.sp),
                                    )
                                }
                                Text("\u203a", color = Neo.Acento, style = TextStyle(fontSize = 20.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Cuantos rivales tiene un draft: siete, siempre (ocho jugadores). */
internal const val VECINOS_RIVALES = 7

@Composable
private fun EditarRival(indice: Int, onVolver: () -> Unit) {
    val ctx = LocalContext.current
    val alcance = rememberCoroutineScope()
    var nombre by remember(indice) { mutableStateOf(runCatching { RivalSetup.name(indice) }.getOrDefault("")) }
    var modo by remember(indice) { mutableStateOf(runCatching { RivalSetup.mode(indice) }.getOrDefault("")) }
    var cara by remember(indice) { mutableStateOf(runCatching { RivalSetup.avatar(indice) }.getOrDefault("")) }
    var funda by remember(indice) { mutableStateOf(runCatching { RivalSetup.sleeve(indice) }.getOrDefault("")) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var importando by remember { mutableStateOf(false) }
    val version = Personalizacion.version
    val caras = remember(version) { Personalizacion.caras() }
    // Las fundas: las tuyas y las de Forge, sin la "Clasica" (esa es solo tuya).
    val fundas = remember(version) {
        Personalizacion.opciones(Personalizacion.Tipo.FUNDA).filter { it.id != Personalizacion.NINGUNO }
    }
    val deFabrica = Rivales.nombreDeFabrica(indice)

    fun ponerCara(id: String) {
        cara = id
        runCatching { RivalSetup.setAvatar(indice, id) }
    }

    val traer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importando = true
            alcance.launch {
                val (id, fallo) = Personalizacion.importarCara(ctx, uri)
                importando = false
                if (id != null) ponerCara(id)
                aviso = fallo
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CaraDeRival(cara, nombre.ifBlank { deFabrica }, 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    tr("Rival {0}", indice + 1),
                    color = Neo.Texto,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    tr("Se guarda solo y se queda para las próximas partidas."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
            }
            BotonPlano(tr("Volver"), onPulsar = onVolver)
        }

        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(14.dp))
            Rotulo(tr("Nombre"))
            Spacer(Modifier.height(5.dp))
            CampoDeNombre(nombre, deFabrica) { nuevo ->
                nombre = nuevo.take(24)
                Rivales.ponerNombre(indice, nombre)
            }

            Spacer(Modifier.height(14.dp))
            Rotulo(tr("Cómo juega"))
            Spacer(Modifier.height(5.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Segmento(texto = tr("La general"), elegido = modo.isEmpty()) {
                    modo = ""
                    runCatching { RivalSetup.setMode(indice, "") }
                }
                PerfilDeIA.entries.forEach { p ->
                    Segmento(texto = p.etiqueta, elegido = modo == p.clave) {
                        modo = p.clave
                        runCatching { RivalSetup.setMode(indice, p.clave) }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (modo.isEmpty()) tr("La que elijas para todos en la pantalla anterior.")
                else PerfilDeIA.deClave(modo).explicacion,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
            Text(
                tr("Solo en las partidas normales: Quest, draft, sellado y Ascenso ponen la suya."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )

            Spacer(Modifier.height(14.dp))
            Rotulo(tr("Cara"))
            Spacer(Modifier.height(5.dp))
            LazyHorizontalGrid(
                rows = GridCells.Fixed(2),
                modifier = Modifier.height(112.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "sin") {
                    CasillaDeCara(elegida = cara.isEmpty(), onPulsar = { ponerCara("") }) {
                        Text(tr("Sin cara"), color = Neo.TextoSuave, style = TextStyle(fontSize = 9.sp))
                    }
                }
                item(key = "+importar") {
                    CasillaDeCara(elegida = false, onPulsar = {
                        if (!importando) {
                            runCatching { traer.launch(arrayOf("image/*")) }
                                .onFailure { aviso = tr("No hay ningún selector de archivos en este móvil.") }
                        }
                    }) {
                        Text(if (importando) "…" else "+", color = Neo.Acento,
                            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Light))
                    }
                }
                items(caras.size, key = { caras[it].id }) { n ->
                    val o = caras[n]
                    CasillaDeCara(elegida = o.id == cara, onPulsar = { ponerCara(o.id) }) {
                        val img = imagenDeOpcion(o, 160)
                        if (img != null) {
                            Image(img, contentDescription = o.nombre, modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Sin cara, su chapa se ve como siempre. El + trae una imagen tuya."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
            aviso?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, color = Neo.Peligro, style = TextStyle(fontSize = 11.sp))
            }

            // SU FUNDA (decision 635, Discord: "fixed sleeves for each AI
            // rival"). Sin elegir, una al azar en cada partida, como siempre.
            Spacer(Modifier.height(14.dp))
            Rotulo(tr("Funda"))
            Spacer(Modifier.height(5.dp))
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.height(70.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item(key = "azar") {
                    CasillaDeFunda(elegida = funda.isEmpty(), onPulsar = {
                        funda = ""
                        runCatching { RivalSetup.setSleeve(indice, "") }
                    }) {
                        Text(tr("Al azar"), color = Neo.TextoSuave, style = TextStyle(fontSize = 9.sp))
                    }
                }
                items(fundas.size, key = { fundas[it].id }) { n ->
                    val o = fundas[n]
                    CasillaDeFunda(elegida = o.id == funda, onPulsar = {
                        funda = o.id
                        runCatching { RivalSetup.setSleeve(indice, o.id) }
                    }) {
                        val img = imagenDeOpcion(o, 140)
                        if (img != null) {
                            Image(img, contentDescription = o.nombre, modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Al azar, le toca una distinta en cada partida. Las tuyas de Personalizar también valen."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
        }
    }
}

/** Una funda para elegir: con forma de carta (5:7), no redonda como las caras. */
@Composable
private fun CasillaDeFunda(elegida: Boolean, onPulsar: () -> Unit, contenido: @Composable () -> Unit) {
    Box(
        Modifier
            .height(70.dp)
            .width(50.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Neo.Mesa.copy(alpha = 0.6f))
            .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, RoundedCornerShape(4.dp))
            .clickable(onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) { contenido() }
}

@Composable
internal fun CasillaDeCara(elegida: Boolean, onPulsar: () -> Unit, contenido: @Composable () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Neo.Mesa.copy(alpha = 0.6f))
            .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, CircleShape)
            .clickable(onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) { contenido() }
}

/** El nombre, con el de siempre de fondo mientras esta vacio (ver `Buscador`). */
@Composable
private fun CampoDeNombre(valor: String, deFabrica: String, onCambio: (String) -> Unit) {
    val foco = androidx.compose.ui.platform.LocalFocusManager.current
    Box(
        Modifier
            .width(240.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = valor,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
            cursorBrush = SolidColor(Neo.Acento),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { foco.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (valor.isEmpty()) {
            Text(deFabrica, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp), maxLines = 1)
        }
    }
}

/** "Mis mazos" o "Los de Forge": como se llaman en la pantalla de mazos (decision 270). */
private fun nombreDeLista(lista: String): String =
    if (lista == "mine") tr("Mis mazos") else tr("Los de Forge")

/**
 * El equipo de cada asiento: un boton por asiento que pasa al siguiente
 * equipo, como el de la sala en red (`OnlineFlow`).  Equipos 1..asientos: con
 * mas no hace falta ninguno.  El hueco 0 eres tu (`NeoTeams`).
 */
@Composable
private fun Equipos(formato: forge.neo.match.NeoFormat, rivales: Int, dosCabezas: Boolean = false) {
    var equipos by remember(formato, rivales) {
        mutableStateOf(
            runCatching {
                forge.neo.match.NeoTeams.fromSetting(forge.neo.NeoSettings.teams(formato), rivales)
            }.getOrDefault(forge.neo.match.NeoTeams.freeForAll(rivales))
        )
    }
    val archienemigo = remember { Ajustes.leerBool(forge.neo.NeoSettings.ARCHENEMY, false) }
    Rotulo(tr("Equipos"))
    Spacer(Modifier.height(5.dp))
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (i in equipos.indices) {
            val quien = if (i == 0) tr("T\u00fa") else
                runCatching { RivalSetup.name(i - 1) }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: tr("Rival {0}", i)
            // Con Two-Headed Giant (decision 687) los pone la variante, de dos
            // en dos por asiento: se ensenyan y no se tocan.
            val equipo = if (dosCabezas) forge.neo.match.TwoHeadedGiant.teamOf(i) else equipos[i]
            BotonPlano(quien + " \u00b7 " + tr("Equipo {0}", equipo + 1), habilitado = !dosCabezas) {
                val nuevo = equipos.clone()
                nuevo[i] = (nuevo[i] + 1) % equipos.size
                equipos = nuevo
                runCatching {
                    forge.neo.NeoSettings.setTeams(formato, forge.neo.match.NeoTeams.toSetting(nuevo))
                }
            }
        }
    }
    Spacer(Modifier.height(4.dp))
    val explicacion = when {
        dosCabezas -> tr("Con Two-Headed Giant los equipos los pone la variante: t\u00fa y el rival 1 contra los rivales 2 y 3.")
        archienemigo -> tr("Con Archenemy los equipos los pone la variante.")
        !forge.neo.match.NeoTeams.isEnoughTeams(equipos) ->
            tr("Todos en el mismo equipo no se puede: se jugar\u00e1 todos contra todos.")
        forge.neo.match.NeoTeams.isFreeForAll(equipos) ->
            tr("Cada uno en su equipo: todos contra todos. Pon a dos en el mismo para jugar juntos.")
        else -> tr("Los del mismo equipo juegan juntos y ganan juntos.")
    }
    Text(explicacion, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
}
