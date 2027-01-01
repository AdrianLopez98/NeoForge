package forge.neo.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import forge.neo.android.engine.CarpetaPublica
import forge.neo.android.engine.DescargaDeArte
import forge.neo.android.engine.ImportarArte
import forge.neo.android.engine.ImagenesHd
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/**
 * LOS AJUSTES.
 *
 * **Aqui no hay ni un interruptor que no haga nada**, y esa es la regla que
 * decide que sale en esta pantalla.  El escritorio tiene cuarenta ajustes
 * (`SettingsPanel`), y la mitad son de cosas que en Android no existen -
 * pantalla completa, el panel que sale al pasar el raton, ver cuatro mesas a
 * la vez.  (El volumen estuvo en esta lista hasta el 23-09-2026, y salio por
 * la misma regla: el dia que sono algo, tuvo su fila.)  Ofrecerlos aqui seria el peor fallo posible en una pantalla
 * de ajustes: *"lo active y no cambia nada"*, que es el principio 1 del
 * escritorio (un control que no hace lo que parece es peor que no tenerlo).
 *
 * Asi que se ofrece **lo que de verdad tiene efecto hoy**, y cada linea dice
 * que hace.  Cuando se implemente algo nuevo, su ajuste se anyade aqui.
 *
 * **Se guardan en el mismo fichero que el escritorio** (`NeoSettings`), asi que
 * un `neo.properties` copiado de un sitio a otro se entiende en los dos.
 *
 * ⚠️ Esta pantalla **solo se abre con el motor ya arrancado**: `NeoSettings`
 * necesita `ForgeConstants` para saber donde vive su fichero, y tocarlo antes
 * revienta la aplicacion entera (ver las trampas conocidas).
 */
@Composable
fun AjustesScreen(
    onVolver: () -> Unit,
    /**
     * Abierta desde el menu de la mesa, con una partida en curso (itch.io,
     * 28-09-2026: *"opening setting while in game"*).  Se esconde lo que ahi
     * no pinta o hace dano: el idioma REINICIA la aplicacion - y se llevaria
     * la partida -, la carpeta de datos se muda con el motor en marcha, y la
     * descarga del arte, la Aventura, los rivales y las versiones no tienen
     * nada que ver con la partida que tienes delante.
     */
    enPartida: Boolean = false,
) {
    // Si esta actividad atiende selectores y permisos (la de la Aventura, no).
    val hayRegistro = androidx.activity.compose.LocalActivityResultRegistryOwner.current != null
    // Una version que sube cada vez que se cambia algo.
    //
    // ⚠️ NO es lo que repinta las filas - cada una lleva su propio estado, ver
    // [recordarAjuste] -, y creer que lo era fue justo el fallo.  Lo unico que
    // hace es volver a ejecutar ESTE cuerpo, que es donde viven los ajustes
    // que aparecen y desaparecen segun otro ("Cuanto se para" solo sale con
    // las paradas encendidas).  Eso si funciona, porque el `if` esta aqui.
    var version by remember { mutableStateOf(0) }
    val tocado: () -> Unit = { version++ }

    BackHandler(onBack = onVolver)

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 10, intensidad = 0.3f)

        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(tr("Ajustes"), color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                    Text(
                        tr("Se guardan solos, en el mismo fichero que la versi\u00f3n de PC."),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
            }

            // LAS PESTANYAS (decision 227, itch.io: *"separate into different
            // tabs each config part, it would be easier to find stuff other
            // than having to scroll through everything"*).  Las mismas que el
            // escritorio menos "Pantalla", que aqui no tiene nada, y con los
            // mismos ids y la misma clave: un `neo.properties` copiado abre
            // por la misma.  Dentro de una partida solo las que pintan algo
            // ahi (Partida, Mesa y Sonido), como antes de las pestanyas.
            val pestanyas = PestanyaAjustes.entries.filter { !enPartida || it.enPartida }
            var pestanya by remember {
                mutableStateOf(
                    PestanyaAjustes.porId(Ajustes.leer(PestanyaAjustes.CLAVE, PestanyaAjustes.PARTIDA.id))
                        .takeIf { it in pestanyas } ?: PestanyaAjustes.PARTIDA
                )
            }
            val desplazamiento = rememberScrollState()
            // BUSCAR (decision 487, Discord: "Search bar in Settings"): con
            // texto salen todas las pestanyas a la vez y solo las filas que lo
            // nombran (Fila y FilaAncha miran LocalBusquedaAjustes).
            var consulta by remember { mutableStateOf("") }
            val buscando = consulta.isNotBlank()
            PanelConPestanyas(carril = {
                CarrilDePestanyas(pestanyas, pestanya) {
                    pestanya = it
                    Ajustes.escribir(PestanyaAjustes.CLAVE, it.id)
                }
            }) {
            // Al cambiar de pestanya se vuelve arriba: la nueva empieza por su
            // principio, no a la altura a la que estaba la otra.
            androidx.compose.runtime.LaunchedEffect(pestanya) { desplazamiento.scrollTo(0) }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(desplazamiento)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                // La version se lee aqui para que TODA la lista dependa de ella
                // y se repinte entera al cambiar cualquier cosa.
                @Suppress("UNUSED_EXPRESSION")
                version
                val p = pestanya
                BuscadorAncho(consulta, { consulta = it }, forge.neo.NeoText.get("settings.search"))
                Spacer(Modifier.height(12.dp))
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalBusquedaAjustes provides plegarBusqueda(consulta.trim()),
                ) {

                // EL IDIOMA VA EL PRIMERO, y no por orden alfabetico: es el
                // unico ajuste de esta pantalla que cambia TODO lo que se lee
                // jugando, y el unico que hay que tocar una vez y no volver a
                // mirar nunca.  Ver DECISIONES 71.
                if (!enPartida && (buscando || p == PestanyaAjustes.GENERAL)) {
                    Seccion(tr("El idioma"))
                    FilaIdioma(onCambio = tocado)

                    Spacer(Modifier.height(18.dp))
                    Seccion(tr("T\u00fa"))
                    FilaNombre()

                    Spacer(Modifier.height(18.dp))
                    // Decision 482, Discord: el editor de mazos a una mano.
                    Seccion(forge.neo.NeoText.get("deck.oneHand.section"))
                    Interruptor(
                        titulo = forge.neo.NeoText.get("deck.oneHand"),
                        explicacion = forge.neo.NeoText.get("deck.oneHand.tip"),
                        clave = EDITOR_A_LA_DERECHA,
                        porDefecto = false,
                        onCambio = tocado,
                    )
                    // Decision 944: las ganadas y perdidas de cada mazo.
                    Interruptor(
                        titulo = forge.neo.NeoText.get("settings.deckRecords"),
                        explicacion = forge.neo.NeoText.get("settings.deckRecords.note"),
                        clave = forge.neo.NeoSettings.SHOW_DECK_RECORDS,
                        porDefecto = true,
                        onCambio = tocado,
                    )
                    // Decision 945: apagado, no se graba ninguna partida.
                    Interruptor(
                        titulo = forge.neo.NeoText.get("settings.recordStats"),
                        explicacion = forge.neo.NeoText.get("settings.recordStats.note"),
                        clave = forge.neo.NeoSettings.RECORD_STATS,
                        porDefecto = true,
                        onCambio = tocado,
                    )

                    Spacer(Modifier.height(18.dp))
                }
                if ((buscando || p == PestanyaAjustes.SONIDO)) {
                Seccion(tr("El sonido"))
                FilaVolumen(
                    clave = forge.neo.NeoSettings.MUSIC_VOLUME,
                    titulo = tr("Volumen de la m\u00fasica"),
                    explicacion = tr("Las pistas de Forge: unas en los men\u00fas y otras en partida. Vale tambi\u00e9n para la Aventura, y si lo cambias all\u00ed dentro, aqu\u00ed se queda lo que dejaste. A 0 no suena nada."),
                    leer = { forge.neo.android.engine.Musica.volumen() },
                    poner = { v, guardar -> forge.neo.android.engine.Musica.ponerVolumen(v, guardar) },
                )
                FilaVolumen(
                    clave = forge.neo.NeoSettings.SOUND_VOLUME,
                    titulo = tr("Volumen de los efectos"),
                    explicacion = tr("Girar una tierra, robar, lanzar, el golpe del combate. Al soltar suena uno de muestra. Tambi\u00e9n vale para la Aventura."),
                    leer = { forge.neo.android.engine.Efectos.volumen() },
                    poner = { v, guardar ->
                        forge.neo.android.engine.Efectos.ponerVolumen(v, guardar)
                        if (guardar) forge.neo.android.engine.Efectos.muestra()
                    },
                )

                // Los sonidos de Neo Forge (decision 494), la clave del escritorio.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.neoSounds"),
                    explicacion = forge.neo.NeoText.get("settings.neoSounds.tip"),
                    clave = forge.neo.sound.NeoSounds.SETTING,
                    porDefecto = forge.neo.sound.NeoSounds.DEFAULT,
                    onCambio = tocado,
                )

                // Que suena, y traer tus canciones (decision 557).
                FilaMusicaPropia()

                }

                if ((buscando || p == PestanyaAjustes.PARTIDA)) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("La partida"))

                Interruptor(
                    titulo = tr("Pararse cuando pasa algo importante"),
                    explicacion = tr("Respeta las paradas de fase aunque no tengas acciones disponibles, y pide prioridad ante las jugadas del rival. Apagado, el juego pasa solo si no puedes hacer nada. Se aplica en la siguiente partida."),
                    clave = Ajustes.SMART_PASS,
                    // Encendido de fabrica: ver decision 140.
                    porDefecto = true,
                    onCambio = tocado,
                )

                if (Ajustes.leerBool(Ajustes.SMART_PASS, true)) {
                    Opciones(
                        titulo = tr("Cu\u00e1nto se para"),
                        explicacion = tr("Poco: solo si te atacan o el rival lanza algo. Medio: adem\u00e1s, lo que te apunta a ti o a lo tuyo y los barridos. Mucho: adem\u00e1s, cada disparo y cada revelaci\u00f3n."),
                        clave = Ajustes.SMART_PASS_LEVEL,
                        etiquetas = listOf(tr("Poco"), tr("Medio"), tr("Mucho")),
                        porDefecto = 0,
                        onCambio = tocado,
                    )
                }

                // Decision 893: con lo de arriba apagado, el motor pasa solo si
                // cree que no puedes hacer nada, y con algunas cartas se equivoca.
                // Encendido ya para en las fases con parada: aqui no pintaria nada.
                if (!Ajustes.leerBool(Ajustes.SMART_PASS, true)) {
                    Interruptor(
                        titulo = forge.neo.NeoText.get("settings.stopAtMain"),
                        explicacion = forge.neo.NeoText.get("settings.stopAtMain.note"),
                        clave = forge.neo.NeoSettings.STOP_AT_MAIN,
                        porDefecto = false,
                        onCambio = tocado,
                    )
                }

                // Discord, 28-12-2026: pasarlo todo y pararse solo donde se
                // mantiene un boton.  Fuera del `if` de arriba: no lo mira.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.holdPriority"),
                    explicacion = forge.neo.NeoText.get("settings.holdPriority.note.touch"),
                    clave = forge.neo.NeoSettings.HOLD_PRIORITY,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 444, Discord: "Fin de turno" que te lleve al final del
                // turno sin cortes.  Fuera del `if`: vale tambien sin el de arriba.
                Interruptor(
                    titulo = tr("«Fin de turno» se para si un rival te ataca o lanza algo"),
                    explicacion = tr("Así puedes responder. Apagado, «Fin de turno» te lleva hasta el final del turno sin cortes, como antes de la 1.0.27, y el pase automático tampoco se para por eso. Se aplica en la siguiente partida."),
                    clave = forge.neo.NeoSettings.END_TURN_INTERRUPTS,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Discord, 10-10-2026: veinte reliquias, veinte OK por turno
                // (decision 296).  Se lee en vivo: vale tambien para la partida
                // que este abierta.
                Interruptor(
                    titulo = tr("Ascenso: los disparos de tus reliquias se resuelven solos"),
                    explicacion = tr("Sin pulsar OK en cada uno. Lo que te pregunten (un objetivo, un \u00abpuedes\u00bb) te lo siguen preguntando, y los del rival te esperan."),
                    clave = forge.neo.NeoSettings.RELIC_PASS,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // La nota de draft (decision 672; Discord, 13-11-2026: «a card
                // rating filter when drafting» en Ascenso).  El mismo ajuste que
                // el escritorio: se lee al abrir cada sobre y cada premio.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.draftRanking"),
                    explicacion = tr("Sale de las valoraciones de draft, por expansión: en verde las buenas. También en los premios de Ascenso. Apagado de fábrica: a quien ya sabe draftear le da la respuesta antes de pensarla."),
                    clave = forge.neo.NeoSettings.DRAFT_RANKING,
                    porDefecto = false,
                    onCambio = tocado,
                )
                // De donde sale (decision 939). El texto nombra a 17Lands: es su licencia.
                Opciones(
                    titulo = forge.neo.NeoText.get("settings.draftRatingSource"),
                    explicacion = forge.neo.NeoText.get("settings.draftRatingSource.note", forge.neo.draft.Ratings17Lands.sets().size),
                    clave = forge.neo.NeoSettings.DRAFT_RATINGS_17L,
                    etiquetas = listOf(forge.neo.NeoText.get("settings.draftRatingSource.forge"), "17Lands"),
                    porDefecto = 0,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Pagar el man\u00e1 autom\u00e1ticamente"),
                    explicacion = tr("Al lanzar algo, el juego gira las tierras por ti. Apagado, las tocas t\u00fa una a una."),
                    clave = Ajustes.AUTO_MANA,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 517 (Discord, 26-10-2026), apagados de fabrica: que no
                // gire criaturas, y el interruptor en el menu de la mesa.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.autoManaNoCreatures"),
                    explicacion = forge.neo.NeoText.get("settings.autoManaNoCreatures.tip"),
                    clave = forge.neo.NeoSettings.AUTO_MANA_NO_CREATURES,
                    porDefecto = false,
                    onCambio = tocado,
                )
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.autoManaQuick"),
                    explicacion = forge.neo.NeoText.get("settings.autoManaQuick.tip"),
                    clave = forge.neo.NeoSettings.AUTO_MANA_QUICK,
                    porDefecto = false,
                    onCambio = tocado,
                )
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.deckLeft"),
                    explicacion = forge.neo.NeoText.get("settings.deckLeft.note"),
                    clave = forge.neo.NeoSettings.DECK_LEFT,
                    porDefecto = false,
                    onCambio = tocado,
                )
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.hotSeatCurtain"),
                    explicacion = forge.neo.NeoText.get("settings.hotSeatCurtain.note"),
                    clave = forge.neo.NeoSettings.HOT_SEAT_CURTAIN,
                    porDefecto = true,
                    onCambio = tocado,
                )
                // EL MODO DESARROLLADOR (decision 684): el mismo ajuste que el escritorio.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.devMode"),
                    explicacion = tr("Añade «Dev» al menú de la mesa en las partidas sueltas contra la IA: maná, girar y enderezar, vidas, contadores, buscar o añadir cartas... Son las herramientas de Forge para probar combos. Nunca sale en Ascenso, Quest, Aventura, draft, torneos, puzzles ni en red."),
                    clave = forge.neo.NeoSettings.DEV_MODE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Discord, 07-10-2026: "an option to disable the land pop ups
                // when paying manually" (decision 258).
                Interruptor(
                    titulo = tr("Abrir el panel de tierras al pagar a mano"),
                    explicacion = tr("Al pagar tú, sale solo el panel con tus tierras. Apagado, las tocas en la mesa; el panel sigue en su botón."),
                    clave = Ajustes.LAND_PANEL_ON_PAY,
                    porDefecto = true,
                    onCambio = tocado,
                )

                Opciones(
                    titulo = tr("L\u00edmite de c\u00e1lculo de la IA"),
                    explicacion = tr("El tiempo máximo que piensa cada decisión (hechizos, ataque y bloqueo); si se le acaba, sigue con lo que tenga. Con tres rivales, cada segundo se multiplica por tres."),
                    clave = Ajustes.AI_TIMEOUT,
                    etiquetas = listOf("1 s", "2 s", "3 s", "5 s"),
                    valores = listOf(1, 2, 3, 5),
                    porDefecto = 2,
                    onCambio = tocado,
                )

                // Que la IA pruebe varias jugadas antes de decidir (decision 865).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.aiLookahead"),
                    explicacion = forge.neo.NeoText.get("settings.aiLookahead.note"),
                    clave = Ajustes.AI_LOOKAHEAD,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // "Agresividad de la IA contigo" (decision 398): solo en una
                // partida normal de Commander; de fabrica, Normal.  Ver
                // forge.neo.match.FriendlyAttacks (del jar).
                Opciones(
                    titulo = tr("Agresividad de la IA contigo (Commander)"),
                    explicacion = tr("Solo en partidas de Commander contra la IA. Con «Baja» o «Muy baja», las IA prefieren atacarse entre ellas; si eres claramente la mayor amenaza, te atacan igual. No cambia sus hechizos."),
                    clave = forge.neo.match.FriendlyAttacks.SETTING,
                    etiquetas = listOf(tr("Normal"), tr("Baja"), tr("Muy baja")),
                    valores = listOf(0, 1, 2),
                    porDefecto = 0,
                    onCambio = tocado,
                )

                Opciones(
                    titulo = tr("Pausa para leer las jugadas de la IA"),
                    explicacion = tr("Tiempo para ver cada tierra y hechizo de los rivales. No cambia cu\u00e1nto piensa la IA. Se aplica en la siguiente partida."),
                    clave = Ajustes.AI_READING_SECONDS,
                    etiquetas = listOf(tr("Sin pausa"), "1 s", "2 s", "3 s", "5 s"),
                    valores = listOf(0, 1, 2, 3, 5),
                    porDefecto = Ajustes.leerInt(Ajustes.AI_TIMEOUT, 2),
                    onCambio = tocado,
                )

                // La pausa por lectura del escritorio, con su misma clave.  Ver
                // AndroidMatchUI.esperarMientrasLee.
                Interruptor(
                    titulo = tr("Parar la partida mientras lees"),
                    explicacion = tr("Mientras tienes una carta ampliada, la pila abierta, el men\u00fa de la mesa o estos ajustes, la IA espera. Al cerrarlo, ves entrar lo que haga."),
                    clave = forge.neo.NeoSettings.PAUSE_WHILE_READING,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // "Order hand by CMC and color" de Forge, con la misma clave que
                // el escritorio y el mismo orden (forge.neo.card.HandOrder).
                Interruptor(
                    titulo = tr("Ordenar la mano por coste y color"),
                    explicacion = tr("Las tierras primero, y luego de menos a más coste. Como la opción de Forge."),
                    clave = forge.neo.NeoSettings.ORDER_HAND,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Lo que se puede lanzar desde fuera, en la mano (decision 571),
                // con la clave del escritorio.
                Interruptor(
                    titulo = tr("Lo que puedes lanzar desde fuera, en la mano"),
                    explicacion = tr("Las cartas del cementerio o del exilio que puedes lanzar ahora salen al final de tu mano, desvaídas y con su zona. Se lanzan igual, subiéndolas a la mesa."),
                    clave = forge.neo.NeoSettings.HAND_OUTSIDE,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Lo que un permanente tiene exiliado, asomando (decision 572).
                Interruptor(
                    titulo = tr("Lo exiliado por un permanente, asomando"),
                    explicacion = tr("Lo que se llevó un Oblivion Ring o un Banishing Light asoma desvaído junto a él, como un equipo. La carta sigue en el exilio."),
                    clave = forge.neo.NeoSettings.LINKED_EXILE,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // El tapete sin pasar por debajo de la mano ni las chapas (decision 877).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.playmatFieldOnly"),
                    explicacion = "",
                    clave = forge.neo.NeoSettings.PLAYMAT_FIELD_ONLY,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Los iconos de habilidad de Forge en vez de letras (decision 642).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.keywordBadges"),
                    explicacion = tr("Volar, toque mortal, arrollar… con los iconos de Forge, en el mismo hueco que las letras. Apagado, las letras de siempre."),
                    clave = forge.neo.NeoSettings.KEYWORD_BADGES,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Que le pasa a la carta que eliges, pintado encima (decision 656).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.choiceActionTint"),
                    explicacion = "",
                    clave = forge.neo.match.ChoiceAction.SETTING,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // La fuerza/resistencia como en las cartas de Magic, del color
                // de la carta (decision 658).  Apagado: la pastilla negra.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.ptCardStyle"),
                    explicacion = "",
                    clave = forge.neo.card.PtBoxStyle.CARD_STYLE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // La lealtad abajo a la derecha, encima de la impresa (decision 767).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.loyaltyBottomRight"),
                    explicacion = "",
                    clave = forge.neo.card.CounterHelp.LOYALTY_BOTTOM_RIGHT,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // El icono de la carta sin foto, de su color o en gris (decision 650).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.typeIconColoured"),
                    explicacion = "",
                    clave = forge.neo.card.TypeIcons.COLOURED,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Los simbolos de mana de Forge (decision 639), con la clave del escritorio.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.manaIcons"),
                    explicacion = forge.neo.NeoText.get("settings.manaIcons.tip"),
                    clave = forge.neo.NeoSettings.MANA_ICONS,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // El brillo de las foil (decision 252), con la clave del escritorio.
                Interruptor(
                    titulo = tr("Brillo de las foil"),
                    explicacion = tr("Las cartas foil de tu mazo brillan, con un reflejo que las cruza de vez en cuando."),
                    clave = forge.neo.NeoSettings.FOIL_EFFECT,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        FoilReloj.encendido = FoilReloj.leer()
                    },
                )

                // Los destellos de los hechizos (decision 412), con la clave del escritorio.
                Interruptor(
                    titulo = tr("Efectos de los hechizos y del combate"),
                    explicacion = tr("El hechizo vuela hasta lo que tenía por objetivo y estalla con su color: fuego, humo, agua, hojas, luz o chispas, y lo que entra lanzado se materializa en la mesa. En combate, la criatura que golpea se lanza hacia su víctima y salta el número del daño. Apágalo si solo quieres rendimiento."),
                    clave = forge.neo.NeoSettings.IMPACT_EFFECTS,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        Destellos.encendido = Destellos.leer()
                    },
                )

                // La entrada de tu comandante (decision 413), con la clave del escritorio.
                Interruptor(
                    titulo = tr("Entrada de los comandantes"),
                    explicacion = tr("Cuando un comandante entra en la mesa, el tuyo o el de un rival: su carta en grande con rayos de sus colores, su nombre, y una onda al posarse. Algunos famosos traen la suya (Sephiroth, Cloud, Jin Sakai)."),
                    clave = forge.neo.NeoSettings.COMMANDER_ENTRANCE,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        EntradaComandante.encendida = EntradaComandante.leer()
                    },
                )

                FilaRecordar()

                FilaAfk()

                // Modo streamer (Discord, 09-11-2026): aqui, porque en la pantalla
                // de red la IP ya sale al entrar, antes de poder marcarlo.
                Interruptor(
                    titulo = tr("Modo streamer (ocultar las IP)"),
                    explicacion = tr("Las IP salen en puntos en la partida privada: tu dirección, las de la sala, los errores de conexión y lo que escribes para unirte. «Copiar» sigue copiando la de verdad."),
                    clave = forge.neo.NeoSettings.STREAMER_MODE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // EL REGISTRO DETALLADO (decision 342, Discord: "an extended version of
                // the game log ... so we can better report bugs").  Lo escribe el
                // escritorio (DetailLog); se ve en el registro de la partida.
                Interruptor(
                    titulo = tr("Registro detallado de la partida"),
                    explicacion = tr("El registro de la partida apunta tambi\u00e9n cada fase (y si te paras en ella), la pila entera con objetivos y costes, cada aviso, tus toques y cada elecci\u00f3n con lo que contestaste, en ingl\u00e9s. Con \"Copiar todo\" lo pegas en un informe de fallo. Vale desde la partida siguiente."),
                    clave = forge.neo.android.engine.AndroidMatchUI.REGISTRO_DETALLADO,
                    porDefecto = false,
                    onCambio = { tocado() },
                )

                // Decision 525: tu mano en el registro, cada turno (HandLog del jar).
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.handLog"),
                    explicacion = forge.neo.NeoText.get("settings.handLog.note"),
                    clave = forge.neo.match.HandLog.SETTING,
                    porDefecto = false,
                    onCambio = { tocado() },
                )

                // DESHACER EN EL MENU (decision 391, Discord): el segundo boton es
                // "Fin de turno" o "Deshacer" segun lo ultimo que hiciste, y la
                // memoria muscular acaba deshaciendo la tierra.
                Interruptor(
                    titulo = tr("Deshacer en el menú ☰"),
                    explicacion = tr("El segundo botón dice siempre \"Fin de turno\", también después de jugar una tierra, y Deshacer pasa al menú ☰ de la partida."),
                    clave = forge.neo.android.engine.AndroidMatchUI.DESHACER_EN_MENU,
                    porDefecto = false,
                    onCambio = { tocado() },
                )

                // LA RONDA AL LADO DEL TURNO (decision 348, Discord: "Turn 23
                // (Round 12)").  La cuenta el escritorio (RoundCounter).
                Interruptor(
                    titulo = tr("Mostrar la ronda junto al turno"),
                    explicacion = tr("En la regleta de fases y en el aviso: \"Turno 23 (Ronda 12)\". Una ronda acaba cuando el turno vuelve a quien la empezó; los turnos extra no cuentan."),
                    clave = forge.neo.android.engine.AndroidMatchUI.MOSTRAR_RONDA,
                    porDefecto = false,
                    onCambio = { tocado() },
                )

                Interruptor(
                    titulo = tr("La IA hace trampas al barajar"),
                    explicacion = tr("Le deja acomodar sus tierras al barajar. No la hace mejor jugando: solo le quita manos malas."),
                    clave = Ajustes.AI_CHEAT_SHUFFLE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Texto(
                    titulo = tr("Regla de mulligan"),
                    explicacion = tr("La que se usa al repartir. London es la actual de Magic; con Amistoso, todos los mulligans que quieras y siempre a siete.") +
                        " " + forge.neo.NeoText.get("settings.mulligan.firstFree.note"),
                    clave = Ajustes.MULLIGAN_RULE,
                    // "Friendly" no es de Forge: London sin devolver cartas
                    // (FriendlyMulligan, del jar; decision 232).
                    // Y la del primero gratis, igual (decision 896).
                    opciones = listOf("London", "Vancouver", "Paris", "Original", "Houston",
                        forge.neo.match.FriendlyMulligan.FIRST_FREE_RULE,
                        forge.neo.match.FriendlyMulligan.RULE),
                    etiquetas = listOf("London", "Vancouver", "Paris", "Original", "Houston",
                        forge.neo.NeoText.get("settings.mulligan.firstFree"), tr("Amistoso")),
                    porDefecto = "London",
                    onCambio = tocado,
                )

                // El limite de fichas (decision 858): lo pone `TokenLimit`, del
                // jar, en el gancho de todas las partidas.  Apagado de fabrica.
                Texto(
                    titulo = forge.neo.NeoText.get("settings.tokenLimit"),
                    explicacion = forge.neo.NeoText.get("settings.tokenLimit.note") + " " +
                        forge.neo.NeoText.get("settings.nextGame"),
                    clave = Ajustes.TOKEN_LIMIT,
                    opciones = forge.neo.match.TokenLimit.CHOICES.map { it.toString() },
                    etiquetas = forge.neo.match.TokenLimit.CHOICES.map {
                        if (it == 0) forge.neo.NeoText.get("settings.tokenLimit.off") else it.toString()
                    },
                    porDefecto = "0",
                    onCambio = tocado,
                )

                // Poder deshacer (decision 862): apagado, el motor no guarda el
                // historial y queda mas memoria para las fichas.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.undoHistory"),
                    explicacion = forge.neo.NeoText.get("settings.undoHistory.note"),
                    clave = Ajustes.UNDO_HISTORY,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        runCatching { forge.neo.match.TurnMemory.applyUndo() }
                    },
                )

                }

                if ((buscando || p == PestanyaAjustes.MESA)) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("La mesa"))

                // Todos los rivales a la vez (decision 489), la clave del escritorio.
                // En cuadricula (decision 490); "en filas" se quito.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.allBoards"),
                    explicacion = forge.neo.NeoText.get("settings.allBoards.tip.android"),
                    clave = Ajustes.MESAS_RIVALES,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Opciones(
                    titulo = tr("Las cartas de la mesa"),
                    explicacion = tr("SOLO EL ARTE: una tira con el nombre y el dibujo recortado; el dibujo se ve m\u00e1s grande y el nombre siempre se lee. LA CARTA ENTERA: la carta completa, como una de verdad. En los dos casos la mesa se acerca pellizcando."),
                    clave = Ajustes.MESA_SOLO_ARTE,
                    etiquetas = listOf(tr("Solo el arte"), tr("La carta entera")),
                    valores = listOf(1, 0),
                    porDefecto = 1,
                    onCambio = tocado,
                )

                // Decisiones 436 y 596: el nombre tapa la cara de las criaturas.
                // Era un interruptor (sin nombre); ahora son tres sitios, y el
                // de fabrica sale de aquel para no cambiarle nada a nadie.
                Opciones(
                    titulo = tr("El nombre de la carta"),
                    explicacion = tr("Con «Solo el arte». SOBRE EL ARTE: una tira translúcida encima del dibujo. ENCIMA DEL ARTE: la tira arriba y el dibujo debajo, sin nada que lo tape; en las cartas muy pequeñas vuelve a ir sobre el dibujo para que se siga viendo. SIN NOMBRE: solo el dibujo. Las cartas que aún no tienen foto siguen enseñando su nombre, y mantener pulsada una carta la amplía."),
                    clave = Ajustes.MESA_NOMBRE,
                    etiquetas = listOf(tr("Sobre el arte"), tr("Encima del arte"), tr("Sin nombre")),
                    valores = listOf(Ajustes.NOMBRE_SOBRE_EL_ARTE, Ajustes.NOMBRE_ENCIMA_DEL_ARTE, Ajustes.NOMBRE_NINGUNO),
                    porDefecto = remember { Ajustes.lugarDelNombre() },
                    onCambio = tocado,
                )

                // Decision 891: la mano en abanico, el mismo ajuste del escritorio.
                Interruptor(
                    titulo = tr("Mano en abanico"),
                    explicacion = tr("Las cartas de tu mano, un poco inclinadas, como si las llevaras en la mano. Apagado, salen todas rectas."),
                    clave = Ajustes.MANO_ABANICO,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 627: la tira del nombre sobre las cartas de la mano.
                Interruptor(
                    titulo = tr("Nombre en las cartas de la mano"),
                    explicacion = tr("Una tira con el nombre encima de cada carta de tu mano. Apagado, la carta se ve entera, sin nada encima; el coste se sigue viendo y mantener pulsada una carta la amplía."),
                    clave = Ajustes.MANO_NOMBRES,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 574: el marco del color, como Arena.
                Interruptor(
                    titulo = tr("Marco del color de la carta"),
                    explicacion = tr("Con «Solo el arte», cada carta lleva un marco fino de su color (oro si es de varios, gris si no tiene) y la tira del nombre se tiñe igual: el color de una criatura se ve de un vistazo."),
                    clave = Ajustes.MESA_MARCO_DE_COLOR,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // QUE IMPRESION DE CADA CARTA.  Las mismas dos claves que el
                // escritorio, y se aplican en caliente: `StaticData` tiene
                // setter de verdad.  Afecta a lo que la aplicacion elige sola
                // (mazos de la IA, puzzles, lo que importas sin edicion).
                Interruptor(
                    titulo = tr("El arte m\u00e1s reciente de cada carta"),
                    explicacion = tr("Cuando una carta tiene varias impresiones y nadie ha dicho cu\u00e1l, sale la m\u00e1s nueva, como en Arena. Apagado, la m\u00e1s antigua."),
                    clave = forge.neo.NeoSettings.CARD_ART_LATEST,
                    porDefecto = forge.neo.NeoSettings.CARD_ART_LATEST_DEFAULT,
                    onCambio = { tocado(); aplicarArte() },
                )

                Interruptor(
                    titulo = tr("Solo ediciones normales"),
                    explicacion = tr("Deja fuera promos, Secret Lair y ediciones de broma al elegir la impresi\u00f3n."),
                    clave = forge.neo.NeoSettings.CARD_ART_CORE_ONLY,
                    porDefecto = forge.neo.NeoSettings.CARD_ART_CORE_ONLY_DEFAULT,
                    onCambio = { tocado(); aplicarArte() },
                )

                // Decision 380: en vertical, la mano sola en su fila.
                Interruptor(
                    titulo = tr("En vertical, la mano en su propia fila"),
                    explicacion = tr("En un móvil estrecho en vertical, tu nombre y tu vida suben a una línea propia encima de la mano, y la mano se queda con todo el ancho: las cartas salen más grandes. La mesa pierde esa línea."),
                    clave = Ajustes.HAND_FULL_ROW,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 544 (Discord): la mano baja sola si no hay nada que jugar.
                Interruptor(
                    titulo = tr("Recoger la mano si no puedes jugar nada"),
                    explicacion = tr("Cuando ninguna carta de tu mano se puede jugar ahora mismo, la mano baja sola y deja ver la mesa. Vuelve a subir en cuanto haya algo que jugar, o si la despliegas tú."),
                    clave = Ajustes.MANO_SE_RECOGE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 758 (Discord): deslizar por la mano, apagable.
                Interruptor(
                    titulo = tr("Hojear la mano deslizando el dedo"),
                    explicacion = tr("Deslizar el dedo de lado por la mano va ampliando cada carta. Apagado, coges la carta que tocas al pulsar y la llevas en cualquier dirección, sin cambiar a la de al lado."),
                    clave = Ajustes.MANO_HOJEAR,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 941 (Discord): el tamano de la carta que se levanta.
                Opciones(
                    titulo = tr("Tamaño de la carta al pasar el dedo por la mano"),
                    explicacion = tr("Cuánto crece la carta que tocas en tu mano. Si no cabe, se queda en lo que quepa."),
                    clave = Ajustes.MANO_PREVIA,
                    etiquetas = listOf(tr("Pequeña"), tr("Normal"), tr("Grande"), tr("Máxima")),
                    valores = listOf(75, 100, 135, 200),
                    porDefecto = 100,
                    onCambio = tocado,
                )

                // Decision 734 (Discord): lo que giraria "Auto", tambien en texto.
                Interruptor(
                    titulo = tr("«Auto giraría», también en texto"),
                    explicacion = tr("Con una carta de la mano bajo el dedo, encima de ella sale qué tierras giraría «Auto» (por ejemplo «Llanura · Isla ×2»), además del borde ámbar en la mesa. Útil si la carta tapa tus tierras."),
                    clave = Ajustes.PAGO_EN_TEXTO,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 593 (Discord): el brillo de la recien robada se apaga.
                Interruptor(
                    titulo = tr("Resaltar la carta que acabas de robar"),
                    explicacion = tr("La carta que entra en tu mano lleva un borde dorado un par de segundos, para que sepas cuál es aunque la mano se ordene sola."),
                    clave = Ajustes.BRILLO_ROBADA,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 676 (Discord): las cartas, para TalkBack.
                Interruptor(
                    titulo = tr("Lector de pantalla (TalkBack)"),
                    explicacion = tr("Cada carta de tu mano y de la mesa se puede enfocar con TalkBack, que lee su nombre y cómo está. Toque doble: jugarla o elegirla. Toque doble y mantener: verla ampliada (también está en el menú de acciones de TalkBack)."),
                    clave = Ajustes.LECTOR_DE_PANTALLA,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 417: en vertical, filas sin solape que se desplazan.
                Interruptor(
                    titulo = tr("En vertical, filas que se desplazan"),
                    explicacion = tr("Con la mesa en vertical, si una fila no cabe, sus cartas van una al lado de otra sin taparse y la fila se desplaza a los lados; en los bordes se ve cuántas quedan fuera. Apagado, se solapan para que quepan todas."),
                    clave = Ajustes.MESA_FILAS_DESPLAZABLES,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        FilasDesplazables.encendido = FilasDesplazables.leer()
                    },
                )

                // Decision 551 (Discord): en vertical, las cartas como en el Forge de movil.
                Interruptor(
                    titulo = tr("En vertical, las cartas en filas como en Forge"),
                    explicacion = tr("Con la mesa en vertical, las cartas van como en el Forge de móvil: dos filas por jugador, todas las cartas enteras y del mismo tamaño, cada fila se desplaza a los lados y tu mano es una fila más. Las chapas, el aviso y los botones van en sus propias bandas, sin tapar ninguna carta. Apagado, la mesa de siempre."),
                    clave = Ajustes.MESA_VERTICAL_FORGE,
                    porDefecto = false,
                    onCambio = {
                        tocado()
                        DisposicionForge.encendida = DisposicionForge.leer()
                    },
                )
                // Decision 766 (Ana): las mismas filas con la mesa en horizontal.
                Interruptor(
                    titulo = tr("En horizontal, las cartas en filas como en Forge"),
                    explicacion = tr("La mesa en horizontal de siempre, pero las cartas de cada jugador en dos filas, enteras y del mismo tamaño; si no caben, la fila se desplaza a los lados en vez de encoger las cartas. La mano, las chapas y los botones no cambian."),
                    clave = Ajustes.MESA_HORIZONTAL_FORGE,
                    porDefecto = false,
                    onCambio = {
                        tocado()
                        DisposicionForge.enHorizontal = DisposicionForge.leerHorizontal()
                    },
                )
                // Decision 562 (Discord): para jugar con la mano izquierda.
                Interruptor(
                    titulo = tr("Botones a la izquierda (zurdos)"),
                    explicacion = tr("Con las cartas en filas como en Forge, los botones de la partida van abajo a la izquierda en vez de a la derecha, para jugar con el móvil en la mano izquierda."),
                    clave = Ajustes.MESA_ZURDOS,
                    porDefecto = false,
                    onCambio = tocado,
                )
                // Decision 581 (Discord): OK y Cancelar cambiados de sitio.
                Interruptor(
                    titulo = tr("OK a la izquierda de Cancelar"),
                    explicacion = tr("Con las cartas en filas como en Forge, el botón de confirmar (OK, Pasar) va a la izquierda y Cancelar a la derecha."),
                    clave = Ajustes.MESA_BOTONES_CAMBIADOS,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Apilar las cartas iguales"),
                    explicacion = tr("Diez Pantanos, u once fichas id\u00e9nticas, salen como una sola carta con un \"x10\" encima. Nunca se apila lo que est\u00e1 en combate ni lo que el juego te pide elegir."),
                    clave = Ajustes.STACK_CARDS,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 762 (Discord, 01-12-2026): en Commander la fila de
                // tierras es larguisima. Apagado de fabrica.
                Interruptor(
                    titulo = tr("Apilar las tierras por el maná que dan"),
                    explicacion = tr("Un Bosque y una tierra que solo da {G} van en la misma pila, aunque se llamen distinto. Las que hacen algo más (las de dolor, las que tienen otra habilidad) siguen sueltas."),
                    clave = forge.neo.NeoSettings.STACK_LANDS_BY_MANA,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 274: los disparos iguales seguidos, en una fila con su
                // "×6".  El mismo ajuste que el escritorio (`NeoSettings.GROUP_STACK`).
                Interruptor(
                    titulo = tr("Juntar en la pila los disparos iguales"),
                    explicacion = tr("Varios disparos iguales seguidos (los de un mismo encantamiento, por ejemplo) salen como una sola entrada con un \"\u00d76\". Se siguen resolviendo uno a uno; para pasarlos todos de una vez est\u00e1 el bot\u00f3n \u00abResolverlo todo\u00bb."),
                    clave = forge.neo.NeoSettings.GROUP_STACK,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 789: el texto de lo de arriba de la pila, en la mesa.
                Interruptor(
                    titulo = tr("El texto de la pila, a la vista"),
                    explicacion = tr("El texto entero de lo que est\u00e1 arriba de la pila se queda en la mesa, a la derecha, hasta que se resuelve o lo pliegas toc\u00e1ndolo. Mientras tienes que elegir algo, se pliega solo. Apagado, solo sale la chapa con el nombre."),
                    clave = Ajustes.PILA_CON_TEXTO,
                    porDefecto = true,
                    onCambio = {
                        Ajustes.pilaConTextoViva = Ajustes.leerBool(Ajustes.PILA_CON_TEXTO, true)
                        tocado()
                    },
                )

                Interruptor(
                    titulo = tr("Cerrar la carta ampliada tocando fuera"),
                    explicacion = tr("Al mirar una carta en grande, un toque en cualquier hueco la cierra. El texto de la carta no: ahí se puede tocar y desplazar para leer. Apagado, solo la cierra el botón Cerrar."),
                    clave = Ajustes.ZOOM_TAP_CLOSES,
                    porDefecto = true,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Carta ampliada más grande"),
                    explicacion = tr("La carta ocupa casi toda la pantalla y el panel de texto se queda con lo que sobra. Apagado, la carta y el panel se reparten el ancho como antes."),
                    clave = Ajustes.ZOOM_BIG_CARD,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 341: Discord, con capturas del Forge de movil.
                Interruptor(
                    titulo = tr("Carta ampliada en carrusel"),
                    explicacion = tr("La carta en medio y, a los lados, las de antes y después, que siguen al dedo al pasar: así se ve por dónde vas. El texto, con el botón «Texto». Mantén pulsada la carta para verla a toda la pantalla. Apagado, la carta con su panel de texto al lado."),
                    clave = Ajustes.ZOOM_CARRUSEL,
                    porDefecto = true,
                    onCambio = tocado,
                )
                // Decision 441: Discord, "freely scroll as far as we want to".
                Interruptor(
                    titulo = tr("Deslizar el carrusel con inercia"),
                    explicacion = tr("Un deslizamiento rápido sigue pasando cartas y se va frenando, para llegar lejos de un gesto. Apagado, cada deslizamiento pasa una carta, o las que recorra el dedo si lo arrastras."),
                    clave = Ajustes.ZOOM_INERCIA,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 319: Discord, el mismo dia que salio el chat en la mesa.
                Interruptor(
                    titulo = tr("Mensajes del chat sobre la mesa"),
                    explicacion = tr("En una partida en red, lo que escriben los demás sale unos segundos arriba. Apagado, solo se enciende el número del botón «Chat». Que alguien se ha caído o ha vuelto sale siempre."),
                    clave = Ajustes.CHAT_POPUP,
                    porDefecto = true,
                    onCambio = tocado,
                )

                FilaZonaDeAmpliar(onCambio = tocado)

                Opciones(
                    titulo = tr("Orientación de la mesa"),
                    explicacion = tr("«Girar» sigue al móvil, vertical u horizontal, salvo que tengas bloqueado el giro automático: entonces se queda como esté, igual que las demás apps. Si no marcas «También fuera de la partida», solo cambia la mesa y los menús siguen en horizontal. La Aventura se abre así (con «Girar», como tengas el móvil al entrar) y dentro no gira.") +
                        " " + tr("«Según jugadores» la pone en vertical si sois dos y en horizontal si sois más."),
                    clave = Ajustes.ORIENTACION_MESA,
                    etiquetas = listOf(tr("Horizontal"), tr("Girar"), tr("Vertical"), tr("Según jugadores")),
                    valores = listOf(MESA_HORIZONTAL, MESA_SEGUIR_GIRO, MESA_VERTICAL, MESA_POR_JUGADORES),
                    porDefecto = MESA_HORIZONTAL,
                    onCambio = {
                        // Si se cambia desde los ajustes de dentro de la
                        // partida, la mesa gira en el acto.
                        Ajustes.orientacionMesaViva = Ajustes.leerInt(Ajustes.ORIENTACION_MESA, MESA_HORIZONTAL)
                        tocado()
                    },
                )

                Interruptor(
                    titulo = tr("También fuera de la partida"),
                    explicacion = tr("Los menús, el constructor, la Quest, el draft y el resto de pantallas giran igual que la mesa. Con la mesa en «Horizontal» no cambia nada."),
                    clave = Ajustes.ORIENTACION_TODO,
                    porDefecto = false,
                    onCambio = {
                        Ajustes.orientacionTodoViva = Ajustes.leerBool(Ajustes.ORIENTACION_TODO, false)
                        tocado()
                    },
                )

                // Decision 516: la linea del turno, encendida de fabrica.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.turnLine"),
                    explicacion = forge.neo.NeoText.get("settings.turnLine.tip"),
                    clave = Ajustes.LINEA_DE_TURNO,
                    porDefecto = true,
                    onCambio = {
                        Ajustes.lineaDeTurnoViva = Ajustes.leerBool(Ajustes.LINEA_DE_TURNO, true)
                        tocado()
                    },
                )

                // Decision 512: el color de lo que puedes jugar.
                Opciones(
                    titulo = forge.neo.NeoText.get("settings.actionableColor"),
                    explicacion = forge.neo.NeoText.get("settings.actionableColor.tip"),
                    clave = forge.neo.NeoSettings.ACTIONABLE_COLOR,
                    etiquetas = forge.neo.NeoSettings.ACTIONABLE_COLOR_KEYS.map {
                        forge.neo.NeoText.get("settings.actionableColor.$it")
                    } + forge.neo.NeoText.get("settings.actionableColor.custom"),
                    valores = (0..forge.neo.NeoSettings.ACTIONABLE_CUSTOM_INDEX).toList(),
                    porDefecto = 0,
                    onCambio = {
                        Ajustes.colorJugableVivo = Ajustes.leerInt(forge.neo.NeoSettings.ACTIONABLE_COLOR, 0)
                        tocado()
                    },
                )
                // Y con "Personalizado", la paleta (decision 523).
                if ((Ajustes.colorJugableVivo ?: Ajustes.leerInt(forge.neo.NeoSettings.ACTIONABLE_COLOR, 0)) ==
                    forge.neo.NeoSettings.ACTIONABLE_CUSTOM_INDEX
                ) {
                    PaletaDeColor(Ajustes.colorPersonalVivo ?: forge.neo.NeoSettings.actionableCustom()) { hex ->
                        runCatching {
                            forge.neo.NeoSettings.setActionableCustom(hex)
                            forge.neo.NeoSettings.save()
                        }
                        Ajustes.colorPersonalVivo = hex
                        tocado()
                    }
                }
                // Decision 725: los colores de las flechas de combate.
                ColorDeFlecha(ataque = true) { tocado() }
                ColorDeFlecha(ataque = false) { tocado() }

                // Decision 929 (Benzmerc, supporter): a cuatro, para verlo todo.
                Opciones(
                    titulo = tr("Tamaño de las cartas en la mesa"),
                    explicacion = tr("Más pequeñas caben más a la vez, sobre todo a cuatro jugadores. La mano y la carta ampliada no cambian."),
                    clave = Ajustes.MESA_TAMANO,
                    etiquetas = listOf(tr("Normal"), tr("Pequeñas"), tr("Mini")),
                    valores = listOf(0, 1, 2),
                    porDefecto = 0,
                    onCambio = {
                        TamanoDeMesa.leer()
                        tocado()
                    },
                )

                Opciones(
                    titulo = tr("Dónde va el aviso de la partida"),
                    explicacion = tr("El recuadro que dice qué te pide el juego. Junto a los botones de abajo, o arriba a la derecha, debajo de las fases. Tocándolo se recoge en una chapita, y tocando la chapita vuelve."),
                    clave = Ajustes.AVISO_POSICION,
                    etiquetas = listOf(tr("Junto a los botones"), tr("Arriba a la derecha")),
                    valores = listOf(0, 1),
                    porDefecto = 0,
                    onCambio = {
                        Ajustes.avisoPosicionViva = Ajustes.leerInt(Ajustes.AVISO_POSICION, 0)
                        tocado()
                    },
                )

                Opciones(
                    titulo = tr("Cuándo se ve la zona de ampliar"),
                    explicacion = tr("Siempre que sacas una carta, solo cuando la acercas a la zona, o nunca. Sin verse funciona igual, y se ilumina al tener la carta encima."),
                    clave = Ajustes.LUPA_AVISO,
                    etiquetas = listOf(tr("Siempre"), tr("Al acercarla"), tr("Nunca")),
                    valores = listOf(LUPA_AVISO_SIEMPRE, LUPA_AVISO_CERCA, LUPA_AVISO_NUNCA),
                    porDefecto = LUPA_AVISO_SIEMPRE,
                    onCambio = tocado,
                )

                // Decision 512: el del escritorio, con su clave y sus textos.
                // Apagado de fabrica en Android: aqui ya esta el de arriba.
                Opciones(
                    titulo = forge.neo.NeoText.get("settings.confirmPhase"),
                    explicacion = forge.neo.NeoText.get("settings.confirmPhase.tip"),
                    clave = forge.neo.NeoSettings.CONFIRM_PHASE,
                    etiquetas = listOf(
                        forge.neo.NeoText.get("settings.confirmPhase.never"),
                        forge.neo.NeoText.get("settings.confirmPhase.combat"),
                        forge.neo.NeoText.get("settings.confirmPhase.both"),
                    ),
                    valores = listOf(0, 1, 2),
                    porDefecto = 0,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Confirmar al entrar en combate"),
                    explicacion = tr("El bot\u00f3n de acci\u00f3n est\u00e1 siempre en el mismo sitio, y tocarlo muchas veces seguidas puede saltarse tu ataque. Con esto, el primer toque ante una decisi\u00f3n de combate solo la muestra: el que declara es el segundo."),
                    clave = Ajustes.CONFIRMAR_COMBATE,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 211: apagado de fabrica, como lo pidio quien lo propuso.
                // La clave es la del escritorio (NeoSettings.CONFIRM_NO_BLOCK).
                Interruptor(
                    titulo = tr("Preguntar si no bloqueas con nada"),
                    explicacion = tr("Tras muchos OK seguidos a disparos es fácil dejar pasar el combate sin bloquear. Con esto, si vas a seguir sin poner a nadie a bloquear pudiendo hacerlo, se pregunta antes."),
                    clave = forge.neo.NeoSettings.CONFIRM_NO_BLOCK,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 624: el mismo, al atacar.  Textos del jar.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.confirmAttack"),
                    explicacion = forge.neo.NeoText.get("settings.confirmAttack.tip"),
                    clave = forge.neo.NeoSettings.CONFIRM_NO_ATTACK,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 301: apagado de fabrica, como el de arriba.  La clave
                // es la del escritorio (NeoSettings.CONFIRM_LAST_PICK).
                Interruptor(
                    titulo = tr("Preguntar antes de cerrar una elección de cartas"),
                    explicacion = tr("Cuando el juego te pide elegir varias cartas (descartar, sacrificar...), confirma solo en cuanto tocas la última. Con esto, antes de esa última te pregunta, para que puedas mirarlas con calma."),
                    clave = forge.neo.NeoSettings.CONFIRM_LAST_PICK,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 636: el descarte de la limpieza, ENCENDIDO de fabrica.
                // La clave y el valor de fabrica son los del jar (PickGuard).
                Interruptor(
                    titulo = tr("Preguntar antes del descarte al final del turno"),
                    explicacion = tr("Con más de siete cartas al acabar el turno, antes de descartar la última te pregunta. Mantén pulsada una carta para leerla sin elegirla. Si el de arriba está puesto, pregunta en todas."),
                    clave = forge.neo.NeoSettings.CONFIRM_DISCARD,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 322: apagado de fabrica.  La clave es la del
                // escritorio (NeoSettings.CONFIRM_ACTIVATE).
                Interruptor(
                    titulo = tr("Preguntar antes de activar una habilidad"),
                    explicacion = tr("Tocar un permanente con una sola habilidad (una criatura que se gira para robar, por ejemplo) la activa al momento. Con esto, antes te dice qué va a hacer y puedes cancelar si lo has tocado sin querer. Las de maná no preguntan."),
                    clave = forge.neo.NeoSettings.CONFIRM_ACTIVATE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                // Decision 401: ENCENDIDO de fabrica (Ana).  Ciclar sin querer
                // una carta que no se puede lanzar.  Clave del escritorio.
                Interruptor(
                    titulo = tr("Preguntar antes de ciclar una carta de la mano"),
                    explicacion = tr("Si una carta de tu mano no se puede lanzar ahora (por ejemplo, con algo en la pila) y tocarla la ciclaría o usaría otra habilidad, pregunta antes."),
                    clave = forge.neo.NeoSettings.CONFIRM_HAND_ABILITY,
                    porDefecto = true,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Tocar la mesa vacía pulsa el botón principal"),
                    explicacion = tr("Para dejar avanzar el turno sin ir cada vez a la esquina: un toque en una parte de la mesa sin cartas hace lo mismo que el botón de acción. En una decisión de combate no, que ahí un toque perdido se lleva el ataque."),
                    clave = Ajustes.TOCAR_MESA_ACTUA,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Interruptor(
                    titulo = tr("Avisar de las cartas que la IA no sabe jugar"),
                    explicacion = tr("Sale al empezar cada partida, una vez por rival."),
                    clave = Ajustes.HIDE_AI_WARNING,
                    porDefecto = false,
                    invertido = true,
                    onCambio = tocado,
                )

                }

                if ((buscando || p == PestanyaAjustes.ARTE)) {
                // Decision 290: las cartas que Forge no asigna a ninguna
                // expansion salen dibujadas, sin foto posible (casi todas Alchemy
                // A-).  El interruptor del motor las deja fuera al abrir la app,
                // en todos los modos: lo hace el jar (forge.neo.card.ArtlessCards).
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Cartas sin arte"))
                val sinArte = remember { runCatching { forge.neo.card.ArtlessCards.present().size }.getOrDefault(0) }
                Interruptor(
                    titulo = tr("Ocultar las cartas sin arte"),
                    explicacion = (if (forge.neo.card.ArtlessCards.hiddenThisSession())
                        tr("Ocultas: las cartas sin expansi\u00f3n ni imagen (casi todas Alchemy A-) ya no se ofrecen en ning\u00fan modo. Si un d\u00eda Forge les da expansi\u00f3n e imagen, vuelven solas.")
                    else tr("Las cartas que Forge no asigna a ninguna expansi\u00f3n, y por eso no tienen imagen (casi todas son Alchemy A-): ahora hay {0}. Ocultas, no se ofrecen en ning\u00fan modo; si un mazo tuyo ya lleva alguna, la conserva.", sinArte)) +
                        " " + tr("Se aplica al volver a abrir la aplicaci\u00f3n."),
                    clave = forge.neo.card.ArtlessCards.KEY,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Spacer(Modifier.height(18.dp))
                Seccion(tr("El arte sin conexi\u00f3n"))
                // ⚠️ Las filas que piden algo al sistema (un permiso, un fichero)
                // solo donde hay quien lo atienda: en la Aventura (la actividad de
                // libGDX) pedirlo revienta el proceso.  Ver CardZoom.
                if (hayRegistro) {
                    FilaArte()
                    FilaImportarArte()
                }
                FilaImagenesHd()

                }

                if ((buscando || p == PestanyaAjustes.PARTIDA) && !enPartida) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Los rivales"))

                Interruptor(
                    titulo = tr("Preferir rivales modernos"),
                    explicacion = tr("Al sortear el mazo de un rival, favorece los de los \u00faltimos a\u00f1os."),
                    clave = Ajustes.MODERN_RIVALS,
                    porDefecto = true,
                    onCambio = tocado,
                )

                }

                // Decision 524: las cartas prohibidas de cada formato, editables.
                if (!buscando && p == PestanyaAjustes.MODOS) {
                    Spacer(Modifier.height(18.dp))
                    Seccion(forge.neo.NeoText.get("banlist.section"))
                    ListaDeProhibidas()
                }

                // Decision 726: las cartas custom en los mazos (la preferencia de Forge).
                if (buscando || p == PestanyaAjustes.MODOS) {
                    CartasCustom()
                }

                if ((buscando || p == PestanyaAjustes.MODOS)) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Quest"))

                // Decision 247: los sobres del mundo en que estas.  Encendido de
                // fabrica desde la 269: quien empieza en Shandalar espera sus
                // sobres, y apagado nadie sabia que existia.
                Interruptor(
                    titulo = tr("Sobres solo del mundo en que estás"),
                    explicacion = tr("La tienda y el sobre de premio solo ofrecen expansiones del mundo actual: para lo de los gremios, hay que viajar a Ravnica. En el mundo principal no cambia nada."),
                    clave = forge.neo.quest.NeoQuest.WORLD_SHOP,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 366: el sobre del dia, apagable.  Uno para todas las
                // Quests (Ana: uno por Quest y otro general se contradecian).
                // Lo lee NeoDailyPack.available, el mismo del escritorio:
                // apagado, el cuartel no lo ensenya.
                Interruptor(
                    titulo = tr("El sobre del día"),
                    explicacion = tr("Un sobre gratis al día de las expansiones de tu Quest. Apágalo si prefieres ganarte los sobres solo jugando: deja de salir en el cuartel."),
                    clave = forge.neo.quest.NeoDailyPack.ENABLED,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 460, Discord: "Can we have a way to disable the alchemy
                // packs?".  La misma clave que el escritorio (NeoQuestShop.ALCHEMY):
                // la tienda, el sobre de premio y el del dia leen de ahi.
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.questAlchemy"),
                    explicacion = forge.neo.NeoText.get("settings.questAlchemy.tip"),
                    clave = forge.neo.quest.NeoQuestShop.ALCHEMY,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 647, Discord: "Real card prices in quest mode shop".
                // Encender BAJA la lista de precios de Forge; apagar la borra
                // (forge.neo.quest.QuestPrices, por el jar).
                FilaPreciosReales()

                // Decision 449, Discord: "does winning a match always sell your only
                // spare stuff?".  La venta de las repetidas al terminar un duelo
                // (NeoQuestRewards, por el jar) ya estaba encendida aqui, pero sin
                // interruptor: en el escritorio si lo habia.  La misma clave.
                Interruptor(
                    titulo = tr("Vender solas las cartas repetidas"),
                    explicacion = tr("Al terminar cada duelo, ganes o pierdas. Conserva una de cada arte (cuatro en una Quest que no es de Commander), así que no pierdes ninguna impresión, y lo vendido vuelve al mostrador."),
                    clave = forge.neo.quest.NeoQuestRewards.AUTO_SELL,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // Decision 451: el trofeo (NeoQuestTrophy, por el jar), una carta
                // del mazo del rival al ganar un duelo.  La misma clave que el PC.
                Interruptor(
                    titulo = tr("Una carta de trofeo del mazo del rival al ganar"),
                    explicacion = tr("Una carta del mazo al que ganas en un duelo, nunca una tierra básica: primero las que no tienes en ninguna impresión, y cuanto más rara, menos probable. Los desafíos y los torneos tienen su propio premio."),
                    clave = forge.neo.quest.NeoQuestTrophy.ENABLED,
                    porDefecto = true,
                    onCambio = tocado,
                )

                // El sobre de consolacion al perder en cualquier dificultad
                // (NeoQuestPrize, por el jar; Discord, 21-11-2026).  Forge solo lo
                // da en Facil: apagado de fabrica.  La misma clave que el PC.
                Interruptor(
                    titulo = tr("Sobre de consolación al perder, en cualquier dificultad"),
                    explicacion = tr("Forge solo da sobre al perder en Fácil. Con esto lo da en todas, con la misma cadencia que al ganar."),
                    clave = forge.neo.quest.NeoQuestPrize.LOSS_ANY_DIFFICULTY,
                    porDefecto = false,
                    onCambio = tocado,
                )

                Spacer(Modifier.height(18.dp))
                Seccion(tr("La Aventura"))

                Interruptor(
                    titulo = tr("Elegir comandante al empezar"),
                    explicacion = tr("En una Aventura nueva de Commander, en vez de un mazo fijo por color se ofrecen tres comandantes de los m\u00e1s jugados de ese color, y el mazo se monta alrededor del que elijas."),
                    clave = forge.neo.NeoSettings.ADVENTURE_STARTER,
                    porDefecto = true,
                    onCambio = tocado,
                )

                }

                if ((buscando || p == PestanyaAjustes.GENERAL)) {
                // Decision 594: la clave y los textos son los del escritorio.  Se
                // pasa al motor en el acto: vale desde la partida siguiente.
                Spacer(Modifier.height(18.dp))
                Seccion(forge.neo.NeoText.get("replays.title"))
                Interruptor(
                    titulo = forge.neo.NeoText.get("settings.replays.on"),
                    explicacion = tr("Las 20 últimas partidas contra la IA, en Repeticiones del menú. Las de red y la Aventura no se graban."),
                    clave = forge.neo.NeoSettings.RECORD_REPLAYS,
                    porDefecto = true,
                    onCambio = {
                        tocado()
                        forge.neo.android.engine.EngineBoot.grabarRepeticiones(
                            Ajustes.leerBool(forge.neo.NeoSettings.RECORD_REPLAYS, true))
                    },
                )

                // Decision 853.
                Spacer(Modifier.height(18.dp))
                Seccion(forge.neo.NeoText.get("pad.mode.pad"))
                FilaMando()

                // Decision 166.  Se apaga aqui porque preguntar a itch.io le
                // ensenya tu IP; encenderlo pregunta al volver al menu.
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Versiones nuevas"))

                Interruptor(
                    titulo = tr("Avisar cuando salga una versión nueva"),
                    explicacion = tr("Al abrir el juego pregunta a itch.io cuál es la última. Sin internet no hace nada."),
                    clave = forge.neo.android.engine.AvisoDeVersion.ACTIVO,
                    porDefecto = true,
                    onCambio = tocado,
                )
                FilaBuscarVersion()

                // Decision 346: era apagado de fabrica.  Desde la 768, encendido.
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Salir del juego"))
                Interruptor(
                    titulo = tr("Atrás en el menú cierra el juego del todo"),
                    explicacion = tr("Al pulsar Atrás en el menú principal te pregunta si quieres salir, y Salir cierra Neo Forge por completo en vez de dejarlo en segundo plano. Apagado, Atrás hace lo de siempre en Android."),
                    clave = Ajustes.EXIT_ON_BACK,
                    porDefecto = true,
                    onCambio = tocado,
                )

                }

                if ((buscando || p == PestanyaAjustes.DATOS)) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Tus datos"))
                if (hayRegistro) {
                    FilaCarpeta()
                    FilaExportarImportar()
                }
                // Decision 326: lo que ha cerrado la Aventura o parado una partida.
                Spacer(Modifier.height(12.dp))
                FilaUltimosFallos()
                // Decision 852: que imagenes no han llegado y por que.
                if (hayRegistro) {
                    Spacer(Modifier.height(12.dp))
                    FilaImagenes()
                }

                }

                // Decision 403: pedir apoyo, en su propia pestanya.
                if (!buscando && p == PestanyaAjustes.APOYO) {
                Spacer(Modifier.height(18.dp))
                TarjetaDeApoyo()
                }

                if ((buscando || p == PestanyaAjustes.PARTIDA) && !enPartida) {
                Spacer(Modifier.height(18.dp))
                Seccion(tr("Lo raro"))

                Interruptor(
                    titulo = tr("Jugar por apuesta (ante)"),
                    explicacion = tr("\u26a0\ufe0f PIERDES cartas de tu mazo de verdad. Solo afecta a las pocas cartas antiguas que tienen una habilidad de apuesta."),
                    clave = Ajustes.ANTE,
                    porDefecto = false,
                    onCambio = tocado,
                )

                }

                }
                Spacer(Modifier.height(30.dp))
            }
            }
        }
    }
}

/**
 * LAS PESTANYAS DE LOS AJUSTES (decision 227).  Los ids son los del escritorio
 * (`forge.neo.ui.SettingsPanel.Tab`) y la clave la misma, `settingsTab`.
 */
private enum class PestanyaAjustes(val id: String, val enPartida: Boolean) {
    GENERAL("general", false),
    PARTIDA("game", true),
    MESA("table", true),
    SONIDO("sound", true),
    ARTE("art", false),
    MODOS("modes", false),
    DATOS("data", false),
    /** Decision 403: no es un ajuste, es pedir apoyo. La ultima, como en el PC. */
    APOYO("support", false);

    fun titulo(): String = when (this) {
        GENERAL -> tr("General")
        PARTIDA -> tr("Partida")
        MESA -> tr("Mesa")
        SONIDO -> tr("Sonido")
        ARTE -> tr("Arte")
        MODOS -> tr("Modos")
        DATOS -> tr("Datos")
        APOYO -> tr("Apoyar")
    }

    /** La de Apoyar, con el rojo del corazon de Ko-fi: no es un ajuste mas. */
    fun colorTexto(): androidx.compose.ui.graphics.Color =
        if (this == APOYO) androidx.compose.ui.graphics.Color(0xFFFF7A77) else Neo.Texto

    fun colorFondo(): androidx.compose.ui.graphics.Color =
        if (this == APOYO) androidx.compose.ui.graphics.Color(0xFFFF5E5B) else Neo.Acento

    companion object {
        const val CLAVE = "settingsTab"

        fun porId(id: String): PestanyaAjustes =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PARTIDA
    }
}

/**
 * El carril de la izquierda: una pestanya por fila, la elegida con el acento.
 * Con su propio desplazamiento por si el movil va en vertical (los ajustes de
 * dentro de una partida pueden abrirse asi).
 */
@Composable
private fun CarrilDePestanyas(
    pestanyas: List<PestanyaAjustes>,
    elegida: PestanyaAjustes,
    onElegir: (PestanyaAjustes) -> Unit,
) {
    // En vertical (decision 281), una fila que se desliza, arriba: la columna de
    // 150 dp dejaba los ajustes en la mitad de un movil.
    if (LocalPantallaEstrecha.current) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Neo.Panel.copy(alpha = 0.55f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            pestanyas.forEach { t ->
                val puesta = t == elegida
                Text(
                    t.titulo(),
                    color = if (puesta) Neo.Mesa else t.colorTexto(),
                    fontSize = 14.sp,
                    fontWeight = if (puesta) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (puesta) t.colorFondo() else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onElegir(t) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        return
    }
    Column(
        Modifier
            .width(150.dp)
            .fillMaxSize()
            .background(Neo.Panel.copy(alpha = 0.55f))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        pestanyas.forEach { t ->
            val puesta = t == elegida
            Text(
                t.titulo(),
                color = if (puesta) Neo.Mesa else t.colorTexto(),
                fontSize = 14.sp,
                fontWeight = if (puesta) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (puesta) t.colorFondo() else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onElegir(t) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}

/**
 * Las pestanyas y lo de cada una: el carril a la izquierda, o en vertical
 * (decision 281) arriba, con el contenido debajo a todo el ancho.
 */
@Composable
private fun PanelConPestanyas(carril: @Composable () -> Unit, cuerpo: @Composable () -> Unit) {
    if (LocalPantallaEstrecha.current) {
        Column(Modifier.fillMaxSize()) {
            carril()
            Box(Modifier.weight(1f).fillMaxWidth()) { cuerpo() }
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            carril()
            Box(Modifier.weight(1f).fillMaxHeight()) { cuerpo() }
        }
    }
}

/**
 * BAJAR EL ARTE, COMO EN LA VERSION DE PC (decision 127).
 *
 * Los mismos tres botones que `ArtDownloadPanel` del escritorio y en el mismo
 * orden de pasos: primero se CUENTA (cuantas faltan y cuanto ocupan), y solo
 * despues se pulsa Empezar - son gigas, y eso se pregunta.  La diferencia es
 * que aqui sigue bajando con el movil bloqueado o fuera de la aplicacion: el
 * estado vive en [DescargaDeArte], no en esta fila, y la notificacion lleva la
 * barra y un boton de Parar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaArte() {
    val context = LocalContext.current
    val estado = DescargaDeArte.estado
    var sinRed by remember { mutableStateOf(false) }
    // Que alcance esta pidiendo su expansion o su formato, o null.
    var eligiendo by remember { mutableStateOf<DescargaDeArte.Alcance?>(null) }

    // Android 13+ pide permiso para ensenyar notificaciones.  Se pide al
    // pulsar Empezar y no antes: es cuando se entiende para que.  Y si dice que
    // no, se baja igual - solo que sin la barra en la notificacion.
    val pedirPermiso = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { DescargaDeArte.empezar(context) }
    val empezar: () -> Unit = {
        val falta = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (falta) pedirPermiso.launch(Manifest.permission.POST_NOTIFICATIONS)
        else DescargaDeArte.empezar(context)
    }
    val preparar: (DescargaDeArte.Alcance) -> Unit = { alcance ->
        sinRed = !DescargaDeArte.hayRed(context)
        if (!sinRed) DescargaDeArte.preparar(context, alcance)
    }
    val prepararCon: (DescargaDeArte.Alcance, String) -> Unit = { alcance, objetivo ->
        sinRed = !DescargaDeArte.hayRed(context)
        if (!sinRed) DescargaDeArte.preparar(context, alcance, objetivo)
    }

    FilaAncha(
        titulo = tr("Bajar el arte para jugar sin internet"),
        explicacion = tr("Para que las cartas salgan siempre con foto, tambi\u00e9n en modo avi\u00f3n. Sigue bajando con el m\u00f3vil bloqueado o fuera de la aplicaci\u00f3n, y se puede parar cuando quieras: lo ya bajado se queda."),
    ) {
        when (estado) {
            DescargaDeArte.Estado.Nada -> if (ImportarArte.ocupado) {
                LineaArte(tr("Hay una importaci\u00f3n en marcha: espera a que acabe o p\u00e1rala."))
            } else if (eligiendo != null) {
                ElegirObjetivoDeArte(
                    eligiendo!!,
                    onElegir = { objetivo ->
                        val a = eligiendo!!
                        eligiendo = null
                        prepararCon(a, objetivo)
                    },
                    onVolver = { eligiendo = null },
                )
            } else Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DescargaDeArte.Alcance.entries.forEach { a ->
                        Segmento(a.boton, false) { if (a.pideObjetivo) eligiendo = a else preparar(a) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                LineaArte(tr("MIS MAZOS: solo las cartas de tus mazos; unos cientos de MB y un par de minutos. TODAS LAS CARTAS: una foto por carta, ~36.000 y unos 3 GB. TODAS LAS IMPRESIONES: cada edici\u00f3n de cada carta, ~95.000 y unos 7 GB. UNA EXPANSI\u00d3N: sus cartas con el arte de esa expansi\u00f3n. UN FORMATO: una foto por cada carta legal en \u00e9l."))
                // Las fichas, aparte (decision 472): su explicacion, la del escritorio.
                LineaArte(forge.neo.NeoText.get("artdl.note.tokens"))
                if (sinRed) LineaArte(tr("No hay conexi\u00f3n: hace falta internet para bajar."), Neo.Aviso)
            }

            is DescargaDeArte.Estado.Contando -> Column {
                val indice = estado.indice
                Barra(if (indice == null || indice < 0) null else indice / 100f)
                LineaArte(when (indice) {
                    null -> tr("Mirando qu\u00e9 arte falta de {0}...", estado.alcance.titulo)
                    -1 -> tr("Bajando el \u00edndice de Scryfall (unos 75 MB, solo la primera vez)...")
                    else -> tr("Bajando el \u00edndice de Scryfall: {0} %", indice)
                })
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Cancelar")) { DescargaDeArte.parar() }
            }

            is DescargaDeArte.Estado.Lista -> Column {
                val megas = DescargaDeArte.megas(estado.faltan)
                LineaArte(tr("Faltan {0} fotos de {1}: unos {2} MB.", DescargaDeArte.miles(estado.faltan),
                    estado.alcance.titulo, DescargaDeArte.miles(megas)), Neo.Texto)
                val libres = (runCatching {
                    java.io.File(forge.localinstance.properties.ForgeConstants.CACHE_DIR).usableSpace
                }.getOrDefault(0L) / (1024 * 1024)).toInt()
                if (libres in 1 until megas) {
                    LineaArte(tr("En el m\u00f3vil quedan {0} MB libres: no cabe entero. Libera espacio, o empieza por Mis mazos.",
                        DescargaDeArte.miles(libres)), Neo.Aviso)
                }
                if (DescargaDeArte.redDeDatos(context)) {
                    LineaArte(tr("Est\u00e1s con datos m\u00f3viles, no con wifi."), Neo.Aviso)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonGrande(tr("Empezar"), onPulsar = empezar)
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(tr("Volver")) { DescargaDeArte.cerrar() }
                }
            }

            is DescargaDeArte.Estado.Bajando -> Column {
                Barra(if (estado.total > 0) estado.hechas / estado.total.toFloat() else 0f)
                LineaArte(tr("{0} de {1} ({2} MB)", DescargaDeArte.miles(estado.hechas),
                    DescargaDeArte.miles(estado.total),
                    DescargaDeArte.miles(DescargaDeArte.megas(estado.hechas))) + " - " +
                    DescargaDeArte.queda(estado), Neo.Texto)
                LineaArte(tr("Puedes bloquear el m\u00f3vil o salir de la aplicaci\u00f3n: sigue bajando."))
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Parar")) { DescargaDeArte.parar() }
            }

            is DescargaDeArte.Estado.Hecha -> Column {
                LineaArte(if (estado.alcance == DescargaDeArte.Alcance.FICHAS) forge.neo.NeoText.get("artdl.done.tokens")
                    else if (estado.total == 0) tr("No falta ninguna: el arte de {0} ya est\u00e1 en el m\u00f3vil.", estado.alcance.titulo)
                    else tr("Hecho: {0} fotos bajadas. Ya se ven en la mesa.", DescargaDeArte.miles(estado.total)), Neo.Valido)
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Volver")) { DescargaDeArte.cerrar() }
            }

            is DescargaDeArte.Estado.Parada -> Column {
                LineaArte(estado.motivo, Neo.Aviso)
                if (estado.total > 0) LineaArte(tr("Iban {0} de {1}.", DescargaDeArte.miles(estado.hechas), DescargaDeArte.miles(estado.total)))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonGrande(tr("Seguir")) { DescargaDeArte.cerrar(); preparar(estado.alcance) }
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(tr("Volver")) { DescargaDeArte.cerrar() }
                }
            }
        }
    }
}

/**
 * TRAER LAS IMAGENES DEL PC EN UN ZIP (decision 128).
 *
 * El selector del sistema y no una ruta: la carpeta donde viven las imagenes
 * (`Android/data/...`) no la ve ningun gestor de archivos desde Android 11, asi
 * que el zip lo descomprime la aplicacion.  El selector no pide permisos.
 */
@Composable
private fun FilaImportarArte() {
    val context = LocalContext.current
    val estado = ImportarArte.estado
    val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ImportarArte.empezar(context, uri)
    }

    FilaAncha(
        titulo = tr("Traer las im\u00e1genes del PC"),
        explicacion = tr("Si ya tienes cartas bajadas en NeoForge o en Forge del PC, no hace falta volver a bajarlas: comprime la carpeta pics (en NeoForge est\u00e1 en datos\\cache\\pics), pasa el zip al m\u00f3vil y el\u00edgelo aqu\u00ed. Lo que ya tengas se salta."),
    ) {
        when (estado) {
            ImportarArte.Estado.Nada -> Column {
                if (DescargaDeArte.ocupado) {
                    LineaArte(tr("Hay una descarga en marcha: espera a que acabe o p\u00e1rala."))
                } else {
                    BotonPlano(tr("Elegir el zip")) {
                        // Los tres tipos: segun el gestor, un zip llega como uno u otro.
                        runCatching {
                            elegir.launch(arrayOf("application/zip", "application/x-zip-compressed",
                                "application/octet-stream"))
                        }
                    }
                }
            }

            is ImportarArte.Estado.Importando -> Column {
                Barra(if (estado.total > 0) ImportarArte.porciento(estado) / 100f else null)
                LineaArte(estado.nombre + ": " + tr("{0} fotos copiadas", DescargaDeArte.miles(estado.fotos)) +
                    (if (estado.total > 0) " (" + ImportarArte.porciento(estado) + " %)" else "") + ".",
                    Neo.Texto)
                LineaArte(tr("Puedes bloquear el m\u00f3vil o salir de la aplicaci\u00f3n: sigue copiando."))
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Parar")) { ImportarArte.parar() }
            }

            is ImportarArte.Estado.Hecha -> Column {
                LineaArte(
                    if (estado.fotos == 0) tr("No hab\u00eda nada nuevo: las {0} fotos del zip ya estaban en el m\u00f3vil.",
                        DescargaDeArte.miles(estado.yaEstaban))
                    else tr("Hecho: {0} fotos nuevas", DescargaDeArte.miles(estado.fotos)) +
                        (if (estado.yaEstaban > 0) " (" + tr("{0} ya estaban", DescargaDeArte.miles(estado.yaEstaban)) +
                            ")" else "") + ". " + tr("Ya se ven en la mesa."),
                    Neo.Valido,
                )
                if (estado.ignoradas > 0) LineaArte(tr("{0} ficheros del zip no eran im\u00e1genes de cartas y se han dejado fuera.",
                    DescargaDeArte.miles(estado.ignoradas)))
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Volver")) { ImportarArte.cerrar() }
            }

            is ImportarArte.Estado.Parada -> Column {
                LineaArte(estado.motivo, Neo.Aviso)
                if (estado.fotos > 0) LineaArte(tr("Se copiaron {0} fotos.", DescargaDeArte.miles(estado.fotos)))
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Volver")) { ImportarArte.cerrar() }
            }
        }
    }
}

/**
 * BUSCAR IMAGENES MEJORES (HD), decision 177: lo mismo que el boton del
 * escritorio.  Pedido en itch.io el 29-09-2026: "se nos paso" en Android.
 */
@Composable
private fun FilaImagenesHd() {
    val estado = ImagenesHd.estado
    FilaAncha(
        titulo = tr("Buscar im\u00e1genes mejores (HD)"),
        explicacion = tr("Scryfall pone im\u00e1genes provisionales en las expansiones reci\u00e9n salidas hasta que tiene el escaneo bueno. Esto mira las expansiones de los \u00faltimos 18 meses de las que tienes cartas bajadas y cambia solo las que ya tienen la imagen HD. Lo dem\u00e1s no se toca."),
    ) {
        when (estado) {
            ImagenesHd.Estado.Nada -> BotonPlano(tr("Buscar")) { ImagenesHd.empezar() }

            is ImagenesHd.Estado.Buscando -> Column {
                Barra(if (estado.total > 0) estado.hechas.toFloat() / estado.total else null)
                LineaArte(
                    if (estado.espera > 0) tr("Scryfall pide esperar un poco: se sigue en {0} s...", estado.espera)
                    else if (estado.total == 0) tr("Mirando qu\u00e9 expansiones tienes...")
                    else tr("Expansi\u00f3n {0} de {1}: {2}. {3} im\u00e1genes cambiadas.",
                        minOf(estado.hechas + 1, estado.total), estado.total, estado.expansion, estado.cambiadas),
                    Neo.Texto,
                )
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Parar")) { ImagenesHd.parar() }
            }

            is ImagenesHd.Estado.Hecha -> Column {
                val r = estado.resultado
                LineaArte(
                    when {
                        r.sets() == 0 -> tr("No hay cartas bajadas de expansiones recientes: no hay nada que mirar.")
                        r.stoppedByNetwork() -> tr("Parado: sin conexi\u00f3n o Scryfall pide esperar. {0} im\u00e1genes cambiadas hasta ah\u00ed.", r.updated())
                        else -> tr("Hecho: {0} im\u00e1genes cambiadas en {1} expansiones.", r.updated(), r.sets())
                    },
                    if (r.stoppedByNetwork()) Neo.Aviso else Neo.Valido,
                )
                Spacer(Modifier.height(8.dp))
                BotonPlano(tr("Volver")) { ImagenesHd.cerrar() }
            }
        }
    }
}

/**
 * LOS DATOS EN Documents/NeoForge (decision 129).
 *
 * Tres pasos y ninguno se salta: el permiso (en los ajustes de Android, que es
 * el unico sitio donde se puede dar), decir QUE va a pasar - sobre todo si alli
 * ya hay datos, porque mandan esos -, y reiniciar.  La mudanza la hace el
 * arranque, con el motor parado: ver [CarpetaPublica].
 */
@Composable
private fun FilaCarpeta() {
    val context = LocalContext.current
    val elegida = CarpetaPublica.elegida(context)
    // "confirmar" es el paso de antes de reiniciar: a donde se va.
    var confirmar by remember { mutableStateOf<Boolean?>(null) }
    var sinPermiso by remember { mutableStateOf(false) }

    val alVolverDelPermiso: () -> Unit = {
        if (CarpetaPublica.hayPermiso(context)) { sinPermiso = false; confirmar = true } else sinPermiso = true
    }
    val ajustesDeAndroid = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { alVolverDelPermiso() }
    val permisoViejo = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { alVolverDelPermiso() }
    val pedirPermiso: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // La pantalla de ESTA app; si el fabricante no la tiene, la lista general.
            val propia = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                android.net.Uri.parse("package:" + context.packageName),
            )
            runCatching { ajustesDeAndroid.launch(propia) }.onFailure {
                runCatching {
                    ajustesDeAndroid.launch(android.content.Intent(
                        android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
            }
        } else {
            permisoViejo.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }

    FilaAncha(
        titulo = tr("Guardar los datos en una carpeta visible"),
        explicacion = tr("Tus mazos, partidas guardadas (Quest, Aventura, Ascenso), ajustes e im\u00e1genes pasan a {0}, donde los ve cualquier gestor de archivos: para hacer copia, pasarlos a otro m\u00f3vil o sincronizarlos con el PC. Tiene la misma forma que la carpeta datos de NeoForge en Windows. Pide el permiso de Android \u00abacceso a todos los archivos\u00bb, y se queda aunque desinstales la aplicaci\u00f3n.",
            CarpetaPublica.rutaVisible()),
    ) {
        Column {
            when {
                confirmar == true -> {
                    if (CarpetaPublica.publicaConDatos()) {
                        LineaArte(tr("En {0} ya hay datos (de otra instalaci\u00f3n, o tra\u00eddos del PC). Se usar\u00e1n ESOS. Los del m\u00f3vil no se borran: se quedan guardados en la carpeta de la aplicaci\u00f3n.",
                            CarpetaPublica.rutaVisible()), Neo.Aviso)
                    } else {
                        LineaArte(tr("Al reiniciar se copian tus datos y se mueven las im\u00e1genes. Con muchas im\u00e1genes tarda unos minutos, con la barra en la pantalla de carga. Los datos del m\u00f3vil se quedan tambi\u00e9n donde estaban, de copia."),
                            Neo.Texto)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BotonGrande(tr("Reiniciar y usar {0}", CarpetaPublica.rutaVisible())) {
                            CarpetaPublica.elegir(context, true)
                            reiniciarLaAplicacion(context)
                        }
                        Spacer(Modifier.width(10.dp))
                        BotonPlano(tr("Cancelar")) { confirmar = null }
                    }
                }

                confirmar == false -> {
                    LineaArte(tr("Al reiniciar se copian tus datos de {0} a la carpeta de la aplicaci\u00f3n y vuelven las im\u00e1genes. La carpeta {0} NO se borra: es tuya.",
                        CarpetaPublica.rutaVisible()), Neo.Texto)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BotonGrande(tr("Reiniciar y volver")) {
                            CarpetaPublica.elegir(context, false)
                            reiniciarLaAplicacion(context)
                        }
                        Spacer(Modifier.width(10.dp))
                        BotonPlano(tr("Cancelar")) { confirmar = null }
                    }
                }

                elegida && CarpetaPublica.sinPermiso -> {
                    LineaArte(tr("Elegiste {0}, pero Android le ha quitado el permiso a la aplicaci\u00f3n: ahora mismo se est\u00e1n usando los datos de la carpeta de la aplicaci\u00f3n, NO los de all\u00ed. Da el permiso y reinicia para recuperarlos.",
                        CarpetaPublica.rutaVisible()),
                        Neo.Aviso)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BotonGrande(tr("Dar el permiso")) {
                            if (CarpetaPublica.hayPermiso(context)) reiniciarLaAplicacion(context)
                            else pedirPermiso()
                        }
                        Spacer(Modifier.width(10.dp))
                        if (CarpetaPublica.hayPermiso(context)) {
                            BotonPlano(tr("Reiniciar ahora")) { reiniciarLaAplicacion(context) }
                        }
                    }
                }

                elegida -> {
                    LineaArte(tr("Ahora: {0}.", CarpetaPublica.rutaVisible()), Neo.Valido)
                    LineaArte(tr("No abras la misma carpeta en el PC y en el m\u00f3vil a la vez: el \u00faltimo que guarde pisa al otro."))
                    Spacer(Modifier.height(8.dp))
                    BotonPlano(tr("Volver a la carpeta de la aplicaci\u00f3n")) { confirmar = false }
                }

                else -> {
                    LineaArte(tr("Ahora: la carpeta privada de la aplicaci\u00f3n (solo la ve NeoForge)."), Neo.Texto)
                    if (sinPermiso) LineaArte(tr("Sin ese permiso no se puede: la aplicaci\u00f3n no podr\u00eda leer ni escribir en {0}.",
                        CarpetaPublica.rutaVisible()), Neo.Aviso)
                    Spacer(Modifier.height(8.dp))
                    BotonPlano(tr("Usar {0}", CarpetaPublica.rutaVisible())) {
                        if (CarpetaPublica.hayPermiso(context)) confirmar = true else pedirPermiso()
                    }
                }
            }
        }
    }
}

/**
 * ELEGIR LA EXPANSION O EL FORMATO antes de contar (decision 199).
 *
 * Las expansiones son casi setecientas: con buscador (nombre o codigo) y de la
 * mas nueva a la mas vieja, que es lo que se busca casi siempre.  Los formatos
 * son una docena y van en botones.  Las dos listas salen del escritorio
 * (`ArtDownload.editions()` / `formats()`), las mismas que alli.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElegirObjetivoDeArte(
    alcance: DescargaDeArte.Alcance,
    onElegir: (String) -> Unit,
    onVolver: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        if (alcance == DescargaDeArte.Alcance.EXPANSION) {
            var busca by remember { mutableStateOf("") }
            val todas = remember {
                runCatching { forge.neo.card.ArtDownload.editions() }.getOrDefault(emptyList())
            }
            LineaArte(tr("Elige la expansi\u00f3n: se bajan sus cartas con el arte de esa expansi\u00f3n."), Neo.Texto)
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Panel)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = busca,
                    onValueChange = { busca = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Neo.Acento),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busca.isEmpty()) {
                    Text(tr("Buscar por nombre o c\u00f3digo"), color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
                }
            }
            Spacer(Modifier.height(6.dp))
            val vistas = remember(busca, todas) {
                val q = busca.trim()
                if (q.isEmpty()) todas
                else todas.filter { it.name.contains(q, ignoreCase = true) || it.code.contains(q, ignoreCase = true) }
            }
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.height(240.dp).widthIn(max = 520.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(vistas.size, key = { vistas[it].code }) { i ->
                    val ed = vistas[i]
                    val anyo = ed.date?.let { java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT).format(it) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Neo.Mesa.copy(alpha = 0.5f))
                            .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
                            .clickable { onElegir(ed.code) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ed.name, color = Neo.Texto, style = TextStyle(fontSize = 13.sp),
                            modifier = Modifier.weight(1f), maxLines = 1)
                        Text(ed.code + (if (anyo != null) "  \u00b7  $anyo" else ""), color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp))
                    }
                }
            }
        } else {
            val todos = remember {
                runCatching { forge.neo.card.ArtDownload.formats() }.getOrDefault(emptyList())
            }
            LineaArte(tr("Elige el formato: se baja una foto de cada carta legal en \u00e9l."), Neo.Texto)
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                todos.forEach { f -> Segmento(f.name, false) { onElegir(f.name) } }
            }
        }
        Spacer(Modifier.height(8.dp))
        BotonPlano(tr("Volver"), onPulsar = onVolver)
    }
}

@Composable
private fun LineaArte(texto: String, color: androidx.compose.ui.graphics.Color = Neo.TextoSuave) {
    Text(
        texto,
        color = color,
        style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
        modifier = Modifier.widthIn(max = 700.dp).padding(top = 4.dp),
    )
}

/** La barra: [fraccion] null es "no se sabe cuanto" (se mueve sola). */
@Composable
private fun Barra(fraccion: Float?) {
    val m = Modifier.widthIn(max = 520.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
    if (fraccion == null) {
        LinearProgressIndicator(modifier = m, color = Neo.Acento, trackColor = Neo.Borde)
    } else {
        LinearProgressIndicator(progress = { fraccion.coerceIn(0f, 1f) }, modifier = m,
            color = Neo.Acento, trackColor = Neo.Borde)
    }
    Spacer(Modifier.height(4.dp))
}

/** La preferencia de arte, al motor.  Sin reiniciar: ver EngineBoot. */
private fun aplicarArte() {
    runCatching { forge.neo.NeoSettings.applyCardArtToEngine() }
}

// ---------------------------------------------------------------------------
// Las piezas
// ---------------------------------------------------------------------------

/**
 * EL VALOR DE UNA FILA, Y POR QUE NO SE LEE DEL FICHERO CADA VEZ.
 *
 * Esta pantalla nacio con un contador (`version`) que subia al tocar cualquier
 * cosa, con la idea de que subirlo repintase la lista entera y cada fila
 * volviera a leer su valor de `NeoSettings`.  **No repintaba nada**, y el
 * sintoma era el peor que puede tener una pantalla de ajustes: tocabas "Mucho",
 * se guardaba de verdad en `neo.properties`... y la casilla seguia marcando
 * "Poco". Al salir y volver a entrar aparecia bien, asi que parecia que los
 * ajustes no se guardaban cuando lo que no funcionaba era el dibujo.
 *
 * La causa es de Compose y no se ve leyendo: una funcion `@Composable` cuyos
 * parametros son todos estables **se salta la recomposicion si esos parametros
 * no han cambiado**.  Los de una fila son su titulo, su clave y su valor por
 * defecto - constantes -, asi que cambiara lo que cambiara el fichero, Compose
 * daba la fila por buena y no volvia a ejecutarla.  Leer `NeoSettings` dentro
 * no arregla nada: **un fichero no es un estado observable**, y Compose no
 * tiene forma de enterarse de que ha cambiado.
 *
 * Asi que el valor vive donde Compose sabe mirarlo: en un estado de la propia
 * fila, sembrado con lo que hay en el fichero y actualizado a mano al escribir.
 * El fichero sigue siendo la verdad entre sesiones; esto es la verdad mientras
 * la pantalla esta abierta.
 *
 * @param clave la del ajuste: si cambiara, el estado se vuelve a sembrar.
 */
@Composable
private fun <T> recordarAjuste(clave: String, inicial: () -> T) =
    remember(clave) { mutableStateOf(inicial()) }

@Composable
private fun Seccion(texto: String) {
    // Buscando, sin titulos de seccion: no se sabe si alguna fila suya sale.
    if (LocalBusquedaAjustes.current.isNotEmpty()) return
    Text(
        texto.uppercase(),
        color = Neo.Acento,
        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
    )
    Spacer(Modifier.height(8.dp))
}

/**
 * Un si/no.
 *
 * @param invertido para los ajustes que el motor guarda al reves de como se
 *   leen ("ocultar el aviso" se ensenya como "avisar").  Sin esto habria que
 *   rotular la fila en negativo, y una casilla que dice "ocultar" marcada
 *   cuando el aviso SALE es justo lo que nadie entiende.
 */
@Composable
private fun Interruptor(
    titulo: String,
    explicacion: String,
    clave: String,
    porDefecto: Boolean,
    invertido: Boolean = false,
    onCambio: () -> Unit,
) {
    // ⚠️ EL VALOR VIVE EN UN ESTADO DE ESTA FILA, no se relee del fichero.
    // Ver [recordarAjuste]: sin esto la fila se guarda bien y NO SE REPINTA.
    var guardado by recordarAjuste(clave) { Ajustes.leerBool(clave, porDefecto) }
    val puesto = if (invertido) !guardado else guardado
    Fila(titulo, explicacion) {
        Segmento(tr("S\u00ed"), puesto) {
            val nuevo = !invertido
            Ajustes.escribirBool(clave, nuevo)
            guardado = nuevo
            onCambio()
        }
        Spacer(Modifier.width(6.dp))
        Segmento(tr("No"), !puesto) {
            val nuevo = invertido
            Ajustes.escribirBool(clave, nuevo)
            guardado = nuevo
            onCambio()
        }
    }
}

/** Una lista corta de numeros: el indice manda salvo que se den [valores]. */
@Composable
private fun Opciones(
    titulo: String,
    explicacion: String,
    clave: String,
    etiquetas: List<String>,
    porDefecto: Int,
    valores: List<Int>? = null,
    onCambio: () -> Unit,
) {
    val lista = valores ?: etiquetas.indices.toList()
    var actual by recordarAjuste(clave) { Ajustes.leerInt(clave, porDefecto) }
    Fila(titulo, explicacion) {
        etiquetas.forEachIndexed { i, e ->
            Segmento(e, lista[i] == actual) {
                Ajustes.escribirInt(clave, lista[i])
                actual = lista[i]
                onCambio()
            }
            if (i < etiquetas.lastIndex) Spacer(Modifier.width(6.dp))
        }
    }
}

/**
 * EL TIEMPO DE AFK EN RED (decision 174): la preferencia de Forge
 * `NET_AFK_TIMEOUT` (minutos, 0 = nunca), que el ANFITRION lee al esperar la
 * prioridad de cada jugador.  Pedido en itch.io: "Customizable AFK timeout".
 * Se guarda en las preferencias de red de Forge, donde la lee el motor.
 */
@Composable
private fun FilaAfk() {
    val prefs = remember { runCatching { forge.model.FModel.getNetPreferences() }.getOrNull() } ?: return
    val clave = forge.localinstance.properties.ForgeNetPreferences.FNetPref.NET_AFK_TIMEOUT
    val valores = listOf(0, 1, 2, 5, 10, 30)
    var actual by remember { mutableStateOf(runCatching { prefs.getPrefInt(clave) }.getOrDefault(5)) }
    Fila(
        tr("Tiempo de AFK en red (minutos)"),
        tr("Si alguien no juega su prioridad en ese tiempo, la pasa solo. Cuenta el ajuste de quien crea la partida."),
    ) {
        valores.forEachIndexed { i, v ->
            Segmento(if (v == 0) tr("No") else v.toString(), v == actual) {
                runCatching {
                    prefs.setPref(clave, v.toString())
                    prefs.save()
                }
                actual = v
            }
            if (i < valores.lastIndex) Spacer(Modifier.width(6.dp))
        }
    }
}

/**
 * CUANTO DURA UN "SIEMPRE SI / SIEMPRE NO" de la pila (decision 152).  Es el
 * ajuste de Forge `UI_AUTO_DECISION_MODE`, con sus cuatro valores.
 */
@Composable
private fun FilaRecordar() {
    var actual by recordarAjuste("UI_AUTO_DECISION_MODE") { Ajustes.modoDeRecordar() }
    val etiquetas = listOf(tr("Esta carta"), tr("Esta partida"), tr("Hasta cerrar"), tr("Para siempre"))
    Fila(
        tr("Cu\u00e1nto se recuerda \u00absiempre s\u00ed / siempre no\u00bb"),
        tr("Lo que marcas en el caj\u00f3n de la pila para un disparo o una habilidad. Esta carta: solo esa copia, en esta partida. Esta partida: esa habilidad en cualquier copia, hasta que acabe. Hasta cerrar: hasta salir de la aplicaci\u00f3n. Para siempre: se guarda."),
    ) {
        Ajustes.MODOS_DE_RECORDAR.forEachIndexed { i, modo ->
            Segmento(etiquetas[i], modo == actual) {
                Ajustes.ponerModoDeRecordar(modo)
                actual = modo
            }
            if (i < Ajustes.MODOS_DE_RECORDAR.lastIndex) Spacer(Modifier.width(6.dp))
        }
    }
}

/** Una lista corta de cadenas. */
@Composable
private fun Texto(
    titulo: String,
    explicacion: String,
    clave: String,
    opciones: List<String>,
    porDefecto: String,
    onCambio: () -> Unit,
    /** Lo que se ve en cada boton, si no es el valor tal cual (mismo orden). */
    etiquetas: List<String>? = null,
) {
    var actual by recordarAjuste(clave) { Ajustes.leer(clave, porDefecto) }
    Fila(titulo, explicacion) {
        opciones.forEachIndexed { i, o ->
            Segmento(etiquetas?.getOrNull(i) ?: o, o == actual) {
                Ajustes.escribir(clave, o)
                actual = o
                onCambio()
            }
            if (i < opciones.lastIndex) Spacer(Modifier.width(6.dp))
        }
    }
}

/**
 * COMO TE LLAMAS EN LA MESA.
 *
 * Existe porque **el motor lo preguntaba solo**, y lo hacia en el peor momento
 * posible: `GamePlayerUtil.setPlayerName()` abre el dialogo de primera vez de
 * Forge - *"Personalize Forge Gameplay"*, en ingles y sin traducir en ningun
 * idioma - **en mitad del arranque de tu primera partida**.  Visto en el
 * emulador entrando al primer combate de una run de Ascenso, con el teclado
 * tapando el campo de texto (21-09-2026).
 *
 * El escritorio no lo pregunta nunca: lee su propio ajuste.  Y es **el mismo
 * ajuste**, `NeoLook.playerName`, o sea la misma clave del mismo
 * `neo.properties` - si algun dia se comparte el fichero, se llama uno igual en
 * los dos sitios.
 *
 * Se guarda al escribir y no con un boton: es lo que hacen las demas filas de
 * esta pantalla.
 */
@Composable
private fun FilaNombre() {
    // El valor vive en un estado propio y no se relee del fichero en cada
    // recomposicion: es la leccion de la decision 71 - un fichero no es un
    // estado observable, y Compose se salta una fila cuyos parametros no han
    // cambiado.
    var nombre by remember {
        mutableStateOf(runCatching { forge.neo.look.NeoLook.playerName() }.getOrDefault(""))
    }
    Fila(
        titulo = tr("Tu nombre en la mesa"),
        explicacion = tr("El que sale en tu chapa y en el registro de la partida. Si lo dejas vac\u00edo te llamar\u00e1s \"Jugador\"."),
    ) {
        CampoDeTexto(
            valor = nombre,
            modifier = Modifier.widthIn(min = 150.dp, max = 240.dp),
            marcador = tr("Jugador"),
        ) { texto ->
            // Se recorta a algo razonable: el nombre va en una franja de mesa,
            // y ahi cuarenta caracteres empujan la vida fuera de su hueco.
            nombre = texto.take(24)
            runCatching { forge.neo.look.NeoLook.setPlayerName(nombre) }
        }
    }
}

/**
 * UN VOLUMEN: la musica o los efectos, y cada uno es UNO para toda la aplicacion.
 *
 * Las claves son las del escritorio (`musicVolume`, `soundVolume`), y las mismas
 * que recibe la Aventura al abrirse: lo que se pone aqui es lo que suena en el
 * mapa.  Por eso la explicacion lo dice - en el PC la Aventura sonaba al 100
 * con el volumen bajado, y quien lo sufrio no tenia forma de saber si era
 * culpa suya.
 *
 * Se oye al arrastrar y se guarda al soltar: `poner` recibe si hay que guardar.
 */
@Composable
private fun FilaVolumen(
    clave: String,
    titulo: String,
    explicacion: String,
    leer: () -> Int,
    poner: (Int, Boolean) -> Unit,
) {
    var valor by recordarAjuste(clave) { leer().toFloat() }
    FilaAncha(titulo = titulo, explicacion = explicacion) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = valor,
                onValueChange = {
                    valor = it
                    poner(it.toInt(), false)
                },
                onValueChangeFinished = { poner(valor.toInt(), true) },
                valueRange = 0f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = Neo.Acento,
                    activeTrackColor = Neo.Acento,
                    inactiveTrackColor = Neo.Borde,
                ),
                modifier = Modifier.weight(1f).widthIn(max = 520.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                if (valor.toInt() == 0) tr("Apagado") else valor.toInt().toString(),
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                modifier = Modifier.width(64.dp),
            )
        }
    }
}

/**
 * UNA FILA DE AJUSTE: titulo y explicacion a la izquierda, botones a la derecha.
 *
 * **En vertical los botones bajan debajo del texto** (Discord, 03-10-2026:
 * *"While in vertical lot of settings text got squished"*).  En un `Row` los
 * botones se miden primero y el texto se queda con lo que sobra: con cuatro o
 * cinco opciones en un movil de pie, lo que sobraba era el ancho de UNA letra,
 * y el texto salia en columna, letra a letra.  Ahora se mide lo que ocupan los
 * botones: si al texto le quedan al menos [TEXTO_MINIMO], se colocan al lado
 * exactamente como antes (en horizontal no cambia nada); si no, debajo, y en un
 * `FlowRow` que salta de linea si ni aun asi caben.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Fila(titulo: String, explicacion: String, controles: @Composable () -> Unit) {
    if (!coincideBusqueda(titulo, explicacion)) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel.copy(alpha = 0.5f))
            .padding(14.dp),
    ) {
        Layout(
            content = {
                Column {
                    Text(
                        titulo,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    )
                    Spacer(Modifier.height(3.dp))
                    // La explicacion no es adorno: es lo que separa un ajuste de
                    // una palabra suelta que hay que probar para entender.
                    Text(
                        explicacion,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
                    )
                }
                FlowRow(verticalArrangement = Arrangement.spacedBy(6.dp)) { controles() }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { medibles, c ->
            val ancho = c.maxWidth
            val hueco = 16.dp.roundToPx()
            val tope = 700.dp.roundToPx()
            val anchoBotones = medibles[1].maxIntrinsicWidth(Constraints.Infinity)
            if (ancho - anchoBotones - hueco >= TEXTO_MINIMO.roundToPx()) {
                // Lo de siempre: el texto con lo que sobra (hasta 700) y los
                // botones justo detras, centrados en alto.
                val anchoTexto = minOf(ancho - anchoBotones - hueco, tope)
                val botones = medibles[1].measure(Constraints(maxWidth = anchoBotones))
                val texto = medibles[0].measure(Constraints(minWidth = anchoTexto, maxWidth = anchoTexto))
                val alto = maxOf(texto.height, botones.height)
                layout(ancho, alto) {
                    texto.placeRelative(0, (alto - texto.height) / 2)
                    botones.placeRelative(anchoTexto + hueco, (alto - botones.height) / 2)
                }
            } else {
                val texto = medibles[0].measure(Constraints(maxWidth = minOf(ancho, tope)))
                val botones = medibles[1].measure(Constraints(maxWidth = ancho))
                val separa = 10.dp.roundToPx()
                layout(ancho, texto.height + separa + botones.height) {
                    texto.placeRelative(0, 0)
                    botones.placeRelative(0, texto.height + separa)
                }
            }
        }
    }
}

/** Lo minimo que se le deja al texto de una [Fila] antes de bajar los botones debajo. */
private val TEXTO_MINIMO = 240.dp

@Composable
private fun Segmento(texto: String, elegido: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (elegido) Neo.Acento else Neo.Mesa.copy(alpha = 0.7f))
            .border(1.dp, if (elegido) Neo.Acento else Neo.Borde, RoundedCornerShape(6.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        TextoQueCabe(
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
 * DONDE SALE LA ZONA DE AMPLIAR (decisiones 182 y 192): "No" y cuatro dibujos
 * de la pantalla con la zona en su sitio - las dos esquinas de arriba y el
 * centro de cada lado.
 *
 * Dibujos y no texto: cinco posiciones escritas no caben al lado del titulo en
 * un movil, y con flechas las diagonales (↖ ↗) salian de otra letra, mas
 * pequenyas y finas que ← →.  Un dibujo de la pantalla dice donde va sin leer.
 */
@Composable
private fun FilaZonaDeAmpliar(onCambio: () -> Unit) {
    val clave = Ajustes.LUPA_DE_MANO
    var actual by recordarAjuste(clave) { Ajustes.leerInt(clave, LUPA_ARRIBA_DERECHA) }
    val elegir = { v: Int ->
        Ajustes.escribirInt(clave, v)
        actual = v
        onCambio()
    }
    Fila(
        tr("Ampliar una carta de la mano arrastrándola a una zona"),
        tr("Al sacar una carta de la mano aparece una zona: si la sueltas ahí, se amplía con su texto en vez de jugarse. Una esquina de arriba o el centro de un lado, más cómodo en plegables y tablets."),
    ) {
        Segmento(tr("No"), actual == LUPA_APAGADA) { elegir(LUPA_APAGADA) }
        for (v in listOf(LUPA_ARRIBA_IZQUIERDA, LUPA_ARRIBA_DERECHA, LUPA_CENTRO_IZQUIERDA, LUPA_CENTRO_DERECHA)) {
            Spacer(Modifier.width(6.dp))
            SegmentoDeZona(v, actual == v) { elegir(v) }
        }
    }
}

/** Un segmento con el dibujo de la pantalla y la zona de ampliar en su sitio. */
@Composable
private fun SegmentoDeZona(valor: Int, elegido: Boolean, onPulsar: () -> Unit) {
    val derecha = valor == LUPA_ARRIBA_DERECHA || valor == LUPA_CENTRO_DERECHA
    val enMedio = valor == LUPA_CENTRO_IZQUIERDA || valor == LUPA_CENTRO_DERECHA
    val tinta = if (elegido) Neo.Mesa else Neo.Texto
    val zona = if (elegido) Neo.Mesa else Neo.Aviso
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (elegido) Neo.Acento else Neo.Mesa.copy(alpha = 0.7f))
            .border(1.dp, if (elegido) Neo.Acento else Neo.Borde, RoundedCornerShape(6.dp))
            .clickable(onClick = onPulsar)
            .semantics {
                contentDescription = when (valor) {
                    LUPA_ARRIBA_IZQUIERDA -> tr("Arriba a la izquierda")
                    LUPA_ARRIBA_DERECHA -> tr("Arriba a la derecha")
                    LUPA_CENTRO_IZQUIERDA -> tr("En el centro, a la izquierda")
                    else -> tr("En el centro, a la derecha")
                }
            }
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        // 7 + 18 + 7: el mismo alto que el segmento de texto "No" de al lado.
        Canvas(Modifier.size(width = 28.dp, height = 18.dp)) {
            val esquina = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
            val radio = size.height * if (enMedio) 0.42f else 0.62f
            val centro = Offset(if (derecha) size.width else 0f, if (enMedio) size.height / 2f else 0f)
            clipRect {
                drawCircle(zona, radius = radio, center = centro)
            }
            drawRoundRect(tinta, cornerRadius = esquina, style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

// ---------------------------------------------------------------------------
// EL IDIOMA
// ---------------------------------------------------------------------------

/**
 * En que idioma se juega.
 *
 * Es la fila mas rara de la pantalla y por tres motivos, todos del mismo sitio:
 * **el idioma no se puede cambiar en caliente**.  El motor precarga los nombres
 * de carta traducidos ANTES de leer las 33.239 cartas, asi que lo que se elige
 * aqui se guarda hoy y entra al arrancar (ver [EngineBoot]).  De ahi que:
 *
 * 1. No sea un segmento de dos como las demas: son hasta diez, asi que se
 *    envuelven en varias lineas y van DEBAJO del texto, no al lado.
 * 2. Diga a gritos que hace falta reiniciar, y **solo cuando de verdad hace
 *    falta**: se compara lo elegido con lo que el motor cargo de verdad
 *    ([EngineBoot.idiomaCargado]), no con lo que habia al abrir la pantalla.
 *    Asi, elegir y volver al de antes no deja un aviso mintiendo.
 * 3. Cuando solo hay un idioma instalado no se pinte ningun control.  Un APK
 *    compilado con `-Pneo.res=jugar` trae dos, pero uno recortado a mano podria
 *    traer uno solo - y una lista de un elemento es exactamente el "interruptor
 *    que no hace nada" que esta pantalla tiene prohibido.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaIdioma(onCambio: () -> Unit) {
    val context = LocalContext.current
    val idiomas = remember { Ajustes.idiomas() }
    var actual by recordarAjuste("language") { Ajustes.idiomaActual() }
    val cargado = forge.neo.android.engine.EngineBoot.idiomaCargado
    val pendiente = cargado != null && cargado != actual

    FilaAncha(
        titulo = tr("Idioma"),
        explicacion = tr("El de toda la aplicaci\u00f3n: los men\u00fas, la mesa y lo que pregunta el juego. En ocho idiomas se traduce adem\u00e1s el NOMBRE de las cartas."),
    ) {
        if (idiomas.size < 2) {
            // Honesto en vez de vacio: sin esto la seccion sale con un titulo
            // y nada debajo, y eso parece un fallo.
            Text(
                tr(
                    "Este APK solo trae un idioma instalado{0}. Los diez van dentro del APK completo.",
                    idiomas.firstOrNull()?.let { " (" + it.nombre + ")" } ?: "",
                ),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
            )
            return@FilaAncha
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            idiomas.forEach { idioma ->
                Segmento(idioma.nombre, idioma.id == actual) {
                    Ajustes.elegirIdioma(idioma.id)
                    actual = idioma.id
                    onCambio()
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            if (idiomas.firstOrNull { it.id == actual }?.conNombresDeCarta == true) {
                tr("Este idioma traduce tambi\u00e9n el nombre de las cartas.")
            } else {
                tr("Este idioma traduce los textos, pero las cartas mantienen su nombre en ingl\u00e9s.")
            },
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
        )

        if (pendiente) {
            Spacer(Modifier.height(10.dp))
            Text(
                tr("El juego est\u00e1 cargado en otro idioma. Se cambia al reiniciar, y volver a leer las cartas tarda medio minuto."),
                color = Neo.Acento,
                style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
            )
            Spacer(Modifier.height(8.dp))
            BotonPlano(tr("Reiniciar ahora")) { reiniciarLaAplicacion(context) }
        }
    }
}

/**
 * Como [Fila], pero con los controles DEBAJO y a todo lo ancho.
 *
 * Existe para lo que no cabe en un renglon: diez idiomas puestos a la derecha
 * del texto empujarian la explicacion hasta dejarla en una palabra por linea.
 */
/**
 * TU MUSICA (decision 557): lo mismo que "Personalizar -> Musica" del escritorio,
 * con su `NeoMusic` y sus textos (`look.music.*`).  Dos listas, la de los menus
 * y la de la partida; cada pista suena o no (sin marcar ninguna, las de Forge,
 * como siempre), las tuyas se pueden borrar, y "Importar..." trae una del
 * selector del sistema (MP3, M4A o WAV: los que suenan en todos los Android y en
 * el PC).  Borrar pregunta en la misma fila: no se deshace.
 */
@Composable
private fun FilaMusicaPropia() {
    val context = LocalContext.current
    var menus by remember { mutableStateOf<List<forge.neo.android.engine.Musica.PistaVista>?>(null) }
    var partida by remember { mutableStateOf<List<forge.neo.android.engine.Musica.PistaVista>?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var trayendo by remember { mutableStateOf(false) }
    var destino by remember { mutableStateOf(forge.sound.MusicPlaylist.MENUS) }
    val recargar = {
        forge.neo.android.engine.Musica.pistas { m, pa -> menus = m; partida = pa }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { recargar() }
    // ⚠️ En la Aventura no hay quien atienda el selector, y pedirlo cierra la
    // aplicacion (decision 927; Discord, 29-12-2026).  Alli se elige que suena; importar, no.
    val hayRegistro = androidx.activity.compose.LocalActivityResultRegistryOwner.current != null
    val elegir = if (!hayRegistro) null else rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            trayendo = true
            forge.neo.android.engine.Musica.importar(context, uri, destino) { fallo ->
                trayendo = false
                aviso = fallo
                recargar()
            }
        }
    }
    val atascada: (forge.neo.android.engine.Musica.PistaVista) -> (Boolean) -> Unit = { v ->
        { ok -> aviso = if (ok) null else forge.neo.NeoText.get("look.music.stuck", v.nombre); recargar() }
    }
    FilaAncha(
        titulo = forge.neo.NeoText.get("look.tab.music"),
        explicacion = forge.neo.NeoText.get("look.music.hint") +
            if (elegir == null) "" else " " + tr("Puedes traer tus canciones en MP3, M4A o WAV."),
    ) {
        aviso?.let {
            Text(it, color = Neo.Aviso, style = TextStyle(fontSize = 12.sp))
            Spacer(Modifier.height(6.dp))
        }
        if (trayendo) {
            Text(tr("Importando..."), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            Spacer(Modifier.height(6.dp))
        }
        for ((titulo, lista, pistas) in listOf(
            Triple(forge.neo.NeoText.get("look.music.menus"), forge.sound.MusicPlaylist.MENUS, menus),
            Triple(forge.neo.NeoText.get("look.music.match"), forge.sound.MusicPlaylist.MATCH, partida),
        )) {
            Spacer(Modifier.height(8.dp))
            Text(titulo, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(4.dp))
            pistas?.forEach { v ->
                androidx.compose.runtime.key(v.lista, v.fichero) {
                    FilaDePista(
                        v,
                        onAlternar = { forge.neo.android.engine.Musica.alternar(v, atascada(v)) },
                        onBorrar = { forge.neo.android.engine.Musica.borrar(v, atascada(v)) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            if (elegir != null) BotonPlano(forge.neo.NeoText.get("look.import"), habilitado = !trayendo) {
                destino = lista
                // Lo que el selector deje elegir: audio.  El formato se mira al traerla.
                runCatching { elegir.launch(arrayOf("audio/*")) }
            }
        }
    }
}

@Composable
private fun FilaDePista(
    v: forge.neo.android.engine.Musica.PistaVista,
    onAlternar: () -> Unit,
    onBorrar: () -> Unit,
) {
    var preguntando by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            v.nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp),
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        if (preguntando) {
            Segmento(tr("Borrar"), true) { preguntando = false; onBorrar() }
            Spacer(Modifier.width(6.dp))
            Segmento(tr("Cancelar"), false) { preguntando = false }
        } else {
            Segmento(forge.neo.NeoText.get("look.music.on"), v.suena) { if (!v.suena) onAlternar() }
            Spacer(Modifier.width(6.dp))
            Segmento(forge.neo.NeoText.get("look.music.off"), !v.suena) { if (v.suena) onAlternar() }
            if (v.tuya) {
                Spacer(Modifier.width(6.dp))
                Segmento("\u2715", false) { preguntando = true }
            }
        }
    }
}

@Composable
private fun FilaAncha(titulo: String, explicacion: String, contenido: @Composable () -> Unit) {
    if (!coincideBusqueda(titulo, explicacion)) return
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel.copy(alpha = 0.5f))
            .padding(14.dp),
    ) {
        Text(
            titulo,
            color = Neo.Texto,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            explicacion,
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
            modifier = Modifier.widthIn(max = 700.dp),
        )
        Spacer(Modifier.height(10.dp))
        contenido()
    }
}


/**
 * EXPORTAR E IMPORTAR TUS DATOS EN UN ZIP (decision 186).
 *
 * El mismo zip que el escritorio (`forge.neo.data.NeoBackup`), asi que vale
 * para pasar los datos del PC al movil y al reves, o guardarlos antes de
 * actualizar.  Importar NO escribe ahora: deja el zip preparado y reinicia; se
 * aplica al arrancar, antes del motor, y antes se guarda una copia de lo que
 * habia.  Ver [DatosPuente].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaExportarImportar() {
    val context = LocalContext.current
    var conMusica by remember { mutableStateOf(false) }
    var estado by remember { mutableStateOf<String?>(null) }
    var propuesta by remember { mutableStateOf<Pair<java.io.File, forge.neo.data.NeoBackup.Summary>?>(null) }
    val musicaMb = remember { runCatching { forge.neo.android.engine.DatosPuente.musicaMb(context) }.getOrDefault(0L) }

    val exportar = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            estado = tr("Exportando…")
            forge.neo.android.engine.DatosPuente.exportar(context, uri, conMusica) { estado = it }
        }
    }
    val importar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            propuesta = null
            forge.neo.android.engine.DatosPuente.mirar(context, uri) { f, s ->
                if (f != null && s != null && s.valid) {
                    estado = null
                    propuesta = f to s
                } else {
                    estado = tr("Ese zip no es una copia de datos de Neo Forge.")
                }
            }
        }
    }

    FilaAncha(
        titulo = tr("Exportar e importar tus datos"),
        explicacion = tr("Tus mazos (con su arte y foil), la Quest, la Aventura, Ascenso, los logros y los ajustes en un zip: para pasarlos a otro ordenador o a Android, o guardarlos antes de actualizar."),
    ) {
        Column {
            // FlowRow y no Row: en vertical la casilla de la musica se quedaba
            // sin ancho y su texto salia letra a letra (decision 207).  La
            // casilla va con su texto en un Row propio, para que salten juntos.
            FlowRow(
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BotonPlano(tr("Exportar mis datos…")) {
                    val hoy = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())
                    exportar.launch("NeoForge-datos-$hoy.zip")
                }
                BotonPlano(tr("Importar datos…")) {
                    importar.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = conMusica, onCheckedChange = { conMusica = it })
                    Text(tr("Incluir la música importada ({0} MB)", musicaMb), color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp))
                }
            }
            estado?.let {
                Spacer(Modifier.height(8.dp))
                LineaArte(it, Neo.Texto)
            }
            propuesta?.let { (zip, s) ->
                Spacer(Modifier.height(8.dp))
                LineaArte(tr("Copia de {0} (Neo Forge {1}, {2}): {3} mazos, {4} ficheros en total.",
                    s.platform.replaceFirstChar { it.uppercase() }.ifEmpty { "?" },
                    s.version.ifEmpty { "?" }, s.date, s.decks, s.total()), Neo.Texto)
                Spacer(Modifier.height(8.dp))
                val ir: (forge.neo.data.NeoBackup.Mode) -> Unit = { modo ->
                    val error = forge.neo.android.engine.DatosPuente.preparar(context, zip, modo)
                    if (error == null) reiniciarLaAplicacion(context)
                    else estado = tr("No se ha podido: {0}", error)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonGrande(tr("Añadir lo que no tengo")) { ir(forge.neo.data.NeoBackup.Mode.ADD) }
                    Spacer(Modifier.width(10.dp))
                    LineaArte(tr("Lo que ya tienes no se toca."))
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(tr("Reemplazar todo")) { ir(forge.neo.data.NeoBackup.Mode.REPLACE) }
                    Spacer(Modifier.width(10.dp))
                    LineaArte(tr("Queda como en el zip; lo tuyo se guarda antes en una copia."))
                }
                Spacer(Modifier.height(6.dp))
                BotonPlano(tr("Cancelar")) { propuesta = null }
            }
        }
    }
}

/**
 * Cierra y vuelve a abrir la aplicacion.
 *
 * **Hace falta un proceso nuevo, no una Activity nueva.**  Todo lo que hay que
 * releer - el `Localizer`, `Lang`, `CardTranslation` y las 33.239 cartas - vive
 * en estaticos del motor, y esos solo se van cuando se va la VM.  Recrear la
 * Activity dejaria el motor exactamente igual y el idioma sin cambiar, que es
 * la peor forma de fallar: la pantalla diria que si y el juego seguiria en
 * ingles.
 *
 * `makeRestartActivityTask` arranca el lanzador en una tarea limpia, y el
 * `exit(0)` de despues mata este proceso; Android abre el nuevo en cuanto la
 * tarea entra.  Se llama solo desde Ajustes, que solo se abre desde el menu:
 * no hay ninguna partida a medias que llevarse por delante, y lo de las
 * campanas esta guardado en disco a cada paso.
 */
private fun reiniciarLaAplicacion(context: android.content.Context) {
    val componente = context.packageManager
        .getLaunchIntentForPackage(context.packageName)
        ?.component
    if (componente != null) {
        context.startActivity(android.content.Intent.makeRestartActivityTask(componente))
    }
    // Aunque no se haya podido pedir el arranque: cerrar es peor que reiniciar
    // pero mucho mejor que dejar al jugador con un boton que no hace nada.
    Runtime.getRuntime().exit(0)
}

/** Lo que se busca en Ajustes, ya plegado (decision 487); vacio = no se busca. */
private val LocalBusquedaAjustes = androidx.compose.runtime.compositionLocalOf { "" }

/** Minusculas y sin tildes: "musica" encuentra "Música". */
private fun plegarBusqueda(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "")

@Composable
private fun coincideBusqueda(titulo: String, explicacion: String): Boolean {
    val q = LocalBusquedaAjustes.current
    return q.isEmpty() || plegarBusqueda(titulo + " " + explicacion).contains(q)
}

/**
 * LA PALETA DEL COLOR PERSONALIZADO (decision 523, Discord 26-10-2026: *"Does
 * that let us pick our own colors from a palette?"*).  Doce tonos en tres
 * intensidades y una fila de grises: con el dedo, una rueda de color fina se
 * acierta peor que una casilla.  El elegido lleva el borde y sale en grande
 * con su codigo.
 */
@Composable
private fun PaletaDeColor(actual: String, onElegir: (String) -> Unit) {
    val filas = remember {
        val tonos = (0 until 12).map { it * 30f }
        listOf(
            tonos.map { h -> android.graphics.Color.HSVToColor(floatArrayOf(h, 0.85f, 1f)) },
            tonos.map { h -> android.graphics.Color.HSVToColor(floatArrayOf(h, 0.45f, 1f)) },
            tonos.map { h -> android.graphics.Color.HSVToColor(floatArrayOf(h, 1f, 0.7f)) },
            listOf(0xFFFFFFFF, 0xFFDDDDDD, 0xFFBBBBBB, 0xFF999999).map { it.toInt() },
        ).map { fila -> fila.map { c -> String.format(java.util.Locale.ROOT, "#%06X", c and 0xFFFFFF) } }
    }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(actual)))
            )
            Spacer(Modifier.width(10.dp))
            Text(
                forge.neo.NeoText.get("settings.actionableColor.pick") + "  " + actual,
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(8.dp))
        for (fila in filas) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (hex in fila) {
                    val elegido = hex.equals(actual, ignoreCase = true)
                    Box(
                        Modifier
                            .padding(3.dp)
                            .size(32.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(hex)))
                            .border(
                                if (elegido) 3.dp else 1.dp,
                                if (elegido) Neo.Texto else Neo.Borde,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable { onElegir(hex) }
                    )
                }
            }
        }
    }
}

/**
 * EL COLOR DE UNA FLECHA DE COMBATE (decision 725, Discord 25-11-2026: *"it just
 * need a thicker color like yellow ... or maybe add a custom color picker"*).
 * Como el de lo jugable: el de fabrica, los de la lista y "Personalizado" con la
 * paleta.  Las claves y los colores son los de `NeoSettings`, como el PC.
 */
@Composable
private fun ColorDeFlecha(ataque: Boolean, onCambio: () -> Unit) {
    val clave = if (ataque) forge.neo.NeoSettings.ATTACK_ARROW_COLOR else forge.neo.NeoSettings.BLOCK_ARROW_COLOR
    val claves = forge.neo.NeoSettings.ARROW_COLOR_KEYS
    Opciones(
        titulo = forge.neo.NeoText.get(if (ataque) "settings.attackArrowColor" else "settings.blockArrowColor"),
        explicacion = forge.neo.NeoText.get("settings.arrowColor.tip"),
        clave = clave,
        etiquetas = claves.mapIndexed { i, k ->
            forge.neo.NeoText.get(if (i <= 1) "settings.arrowColor.$k" else "settings.actionableColor.$k")
        } + forge.neo.NeoText.get("settings.actionableColor.custom"),
        valores = (0..forge.neo.NeoSettings.ARROW_CUSTOM_INDEX).toList(),
        porDefecto = 0,
        onCambio = {
            Ajustes.flechasVersion++
            onCambio()
        },
    )
    // La paleta, solo con su fila a la vista: buscando otra cosa, la fila no
    // sale y una paleta suelta no se sabria de que es.
    val visible = coincideBusqueda(
        forge.neo.NeoText.get(if (ataque) "settings.attackArrowColor" else "settings.blockArrowColor"),
        forge.neo.NeoText.get("settings.arrowColor.tip"),
    )
    if (visible && Ajustes.flechasVersion >= 0 && Ajustes.leerInt(clave, 0) == forge.neo.NeoSettings.ARROW_CUSTOM_INDEX) {
        PaletaDeColor(forge.neo.NeoSettings.arrowCustom(ataque)) { hex ->
            runCatching {
                forge.neo.NeoSettings.setArrowCustom(ataque, hex)
                forge.neo.NeoSettings.save()
            }
            Ajustes.flechasVersion++
            onCambio()
        }
    }
}

/**
 * LAS CARTAS CUSTOM EN LOS MAZOS (decision 726, Discord 25-11-2026: *"it says
 * 'enable custom cards in forge preferences to use this deck'... I couldn't find
 * the option"*).  Es la preferencia de FORGE (`ALLOW_CUSTOM_CARDS_IN_DECKS_CONFORMANCE`,
 * en forge.preferences, no en neo.properties), la misma casilla que sus dos GUIs y
 * que el escritorio.  El motor la lee una vez al arrancar: vale al volver a abrir.
 */
@Composable
private fun CartasCustom() {
    val pref = forge.localinstance.properties.ForgePreferences.FPref.ALLOW_CUSTOM_CARDS_IN_DECKS_CONFORMANCE
    var puesto by remember {
        mutableStateOf(runCatching { forge.model.FModel.getPreferences().getPrefBoolean(pref) }.getOrDefault(false))
    }
    fun poner(si: Boolean) {
        runCatching {
            forge.model.FModel.getPreferences().setPref(pref, si)
            forge.model.FModel.getPreferences().save()
        }
        puesto = si
    }
    Fila(forge.neo.NeoText.get("settings.customCards"), forge.neo.NeoText.get("settings.customCards.note")) {
        Segmento(tr("Sí"), puesto) { poner(true) }
        Spacer(Modifier.width(6.dp))
        Segmento(tr("No"), !puesto) { poner(false) }
    }
}

/**
 * LAS CARTAS PROHIBIDAS DE CADA FORMATO (decision 524, Discord 26-10-2026).  Lo
 * hace `forge.neo.deck.BanList` del jar, igual que en el escritorio: cambia la
 * lista interna del formato de Forge y todo lo que comprueba la legalidad se
 * entera al momento.  Aqui: el formato, sus prohibidas con su ✕, un buscador
 * para anyadir y volver a la oficial.  [version] sube con cada cambio y obliga
 * a releer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListaDeProhibidas() {
    val formatos = remember { runCatching { forge.neo.deck.BanList.formats() }.getOrDefault(emptyList()) }
    if (formatos.isEmpty()) return
    var formato by remember { mutableStateOf(formatos.first()) }
    var version by remember { mutableStateOf(0) }
    var busca by remember { mutableStateOf("") }
    val prohibidas = remember(formato, version) { forge.neo.deck.BanList.banned(formato) }
    val editada = remember(formato, version) { forge.neo.deck.BanList.isEdited(formato) }
    val sugerencias = remember(formato, version, busca) {
        forge.neo.deck.BanList.search(busca, 12 + prohibidas.size).filter { it !in prohibidas }.take(12)
    }
    fun local(c: String): String = runCatching {
        val t = forge.util.CardTranslation.getTranslatedName(c)
        if (t.isNullOrBlank() || t == c) c else "$t ($c)"
    }.getOrDefault(c)

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (f in formatos) Segmento(f, f == formato) { formato = f }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                forge.neo.NeoText.get(if (editada) "banlist.edited" else "banlist.official", prohibidas.size),
                color = if (editada) Neo.Aviso else Neo.TextoSuave,
                style = TextStyle(fontSize = 13.sp),
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (editada) {
                Segmento(forge.neo.NeoText.get("banlist.reset"), false) {
                    forge.neo.deck.BanList.reset(formato)
                    version++
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        CampoDeTexto(busca, Modifier.fillMaxWidth(), marcador = forge.neo.NeoText.get("banlist.search")) { busca = it }
        if (sugerencias.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in sugerencias) Segmento("+ " + local(c), false) {
                    forge.neo.deck.BanList.ban(formato, c)
                    version++
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in prohibidas) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Neo.Panel)
                        .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
                        .clickable {
                            forge.neo.deck.BanList.unban(formato, c)
                            version++
                        }
                        .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(local(c), color = Neo.Texto, style = TextStyle(fontSize = 13.sp))
                    Spacer(Modifier.width(8.dp))
                    Text("✕", color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(forge.neo.NeoText.get("banlist.note"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp))
    }
}

/**
 * PRECIOS REALES EN LA TIENDA DE LA QUEST (decision 647).  No es un ajuste
 * guardado: lo que manda es si esta la lista de precios de Forge en el disco
 * (`QuestPrices.isOn`).  Encender la baja (una vez, con tope); si falla, la
 * fila vuelve a "No" y lo dice.
 */
@Composable
private fun FilaPreciosReales() {
    var puesto by remember { mutableStateOf(runCatching { forge.neo.quest.QuestPrices.isOn() }.getOrDefault(false)) }
    var nota by remember { mutableStateOf<String?>(null) }
    var bajando by remember { mutableStateOf(false) }
    val alcance = androidx.compose.runtime.rememberCoroutineScope()
    Fila(forge.neo.NeoText.get("settings.questPrices"), nota ?: "") {
        Segmento(tr("Sí"), puesto) {
            if (puesto || bajando) return@Segmento
            bajando = true
            nota = forge.neo.NeoText.get("settings.questPrices.downloading")
            alcance.launch {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { forge.neo.quest.QuestPrices.download() }.getOrDefault(false)
                }
                bajando = false
                puesto = ok
                nota = forge.neo.NeoText.get(if (ok) "settings.questPrices.on" else "settings.questPrices.failed")
            }
        }
        Spacer(Modifier.width(6.dp))
        Segmento(tr("No"), !puesto) {
            if (!puesto || bajando) return@Segmento
            runCatching { forge.neo.quest.QuestPrices.remove() }
            puesto = false
            nota = forge.neo.NeoText.get("settings.questPrices.off")
        }
    }
}

/** El mismo boton, para las filas que viven en su fichero ([FilaMando]). */
@Composable
internal fun SegmentoDeAjuste(texto: String, elegido: Boolean, onPulsar: () -> Unit) = Segmento(texto, elegido, onPulsar)
