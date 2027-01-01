package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.QuestBridge

/**
 * EL BAZAR: mejoras permanentes y mascotas.
 *
 * **No es cosmetico**, y por eso merece pantalla propia:
 *
 * - el **Elixir of Life** sube tus vidas de partida para siempre;
 * - el **mapa** y el **zepelin** acortan lo que tardan en llegar los desafios;
 * - los **estates** mejoran lo que te pagan al vender;
 * - el **sleight** te regala la primera cartada del mulligan, y eso lo aplica
 *   el motor **dentro de la partida**;
 * - las **mascotas** son una criatura que empieza contigo en la mesa, y se
 *   llevan dos a la vez.
 *
 * Todo lo hace `QuestUtil.buyQuestItem`: cobra, aplica el efecto y guarda.
 * Aqui no hay ni una regla nuestra - y lo unico que se le pide de menos son los
 * **iconos**, que salen del sistema de skins de la GUI vieja.
 *
 * ## Tocar NO compra (decision 295)
 *
 * Discord: un jugador toco Pound of Flesh varias veces buscando que hacia - el
 * texto salia cortado en "..." justo antes de los "Effect:" - y cada toque le
 * vendia una vida de partida: de 20 a 14.  Ahora tocar abre la pregunta con el
 * texto entero, lo que cuesta o lo que te dan, y tus vidas y creditos; la
 * respuesta marcada es Cancelar.  Es lo mismo que el escritorio, donde elegir
 * tampoco compra (`QuestBazaarScreen`, boton "Comprar" aparte).
 *
 * ⚠️ La lista de un puesto **cambia sola**: lo que ya has comprado desaparece y
 * las mascotas van ensenyando el nivel siguiente.  Por eso se vuelve a pedir
 * despues de cada compra, y no se refresca campo a campo.
 *
 * ## Y aqui es donde se VIAJA (DECISIONES 30)
 *
 * Suena raro que cambiar de mundo viva en el bazar y no en el cuartel, pero es
 * donde lo puso el escritorio (`QuestBazaarScreen.worldTile`) y esto es 1-1.
 * Tiene ademas su logica: el mundo decide **de que bloque salen los sobres de
 * la tienda y los rivales**, o sea que es una compra mas, solo que no se paga
 * con creditos.
 *
 * ⚠️ Viajar **cambia el mostrador entero**, asi que despues hay que volver a
 * pedir el bazar y el cuartel - los duelos de hoy ya no son los mismos.
 */
@Composable
fun QuestBazaarScreen(
    bazar: QuestBridge.Bazar?,
    mundos: List<QuestBridge.MundoBrief>,
    cargando: Boolean,
    onComprar: (Int) -> Unit,
    onElegirMascota: (hueco: Int, nombre: String?) -> Unit,
    onViajar: (Int) -> Unit,
    onVolver: () -> Unit,
    /** Apagar o bajar una mejora comprada (decision 515): la mejora y el nivel nuevo. */
    onNivelDeMejora: (QuestBridge.Mejora, Int) -> Unit = { _, _ -> },
) {
    // El articulo que se esta preguntando si comprar, o null.
    var aComprar by remember { mutableStateOf<QuestBridge.Articulo?>(null) }
    var buscaMundo by remember { mutableStateOf("") }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {

            CabeceraDeModo(
                titulo = tr("Bazar"),
                subtitulo = tr("Mejoras que se quedan contigo el resto de la campa\u00f1a"),
                onVolver = onVolver,
            ) {
                // Las vidas, al lado: el Elixir las sube y Pound of Flesh las
                // baja, y sin verlas comprar no parecia hacer nada.
                Pastilla(tr("Vidas de partida"), bazar?.vidas?.toString() ?: "\u2014", Neo.TextoSuave)
                Spacer(Modifier.width(8.dp))
                Pastilla(tr("Cr\u00e9ditos"), bazar?.creditos?.toString() ?: "\u2014")
            }

            if (bazar == null) {
                Vacio(if (cargando) tr("Abriendo el bazar...") else tr("No hay ninguna partida de Quest cargada."))
                return@Column
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {

                // ---- las mascotas que llevas puestas ----------------------
                //
                // Van ARRIBA y no al final: es lo unico de esta pantalla que se
                // cambia cada dos por tres, y ademas es una decision que
                // cambia la proxima partida.
                if (bazar.mascotas.any { it.isNotEmpty() }) {
                    item {
                        Panel {
                            Text(
                                tr("Tus mascotas"),
                                style = MaterialTheme.typography.titleMedium,
                                color = Neo.Texto,
                            )
                            Text(
                                tr("Una criatura que empieza contigo en la mesa. Llevas {0} a la vez.", bazar.huecos),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 11.sp),
                            )
                            Spacer(Modifier.height(10.dp))
                            bazar.mascotas.forEachIndexed { hueco, lista ->
                                if (lista.isEmpty()) return@forEachIndexed
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        tr("Hueco {0}", hueco + 1),
                                        color = Neo.TextoSuave,
                                        style = TextStyle(fontSize = 11.sp),
                                        modifier = Modifier.width(70.dp),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        lista.forEach { m ->
                                            // Volver a tocar la puesta la
                                            // quita: sin eso no habria forma de
                                            // jugar sin mascota una vez comprada.
                                            val alTocar = { onElegirMascota(hueco, if (m.puesta) null else m.nombre) }
                                            // Con su carta del nivel que tiene
                                            // (decision 352), y el boton debajo.
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                m.carta?.let {
                                                    CartaTocable(
                                                        carta = it,
                                                        modifier = Modifier.width(92.dp),
                                                        resaltada = m.puesta,
                                                        onTocar = alTocar,
                                                    )
                                                    Spacer(Modifier.height(4.dp))
                                                }
                                                BotonPlano((if (m.puesta) "* " else "") + m.nombre, onPulsar = alTocar)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- lo que ya has comprado (decision 508) ----------------
                if (bazar.mejoras.isNotEmpty()) {
                    item { MejorasCompradas(bazar.mejoras, onNivelDeMejora) }
                }

                // ---- los puestos ------------------------------------------
                bazar.puestos.forEach { puesto ->
                    item {
                        Column(Modifier.padding(top = 6.dp)) {
                            Text(
                                puesto.nombre,
                                style = MaterialTheme.typography.titleMedium,
                                color = Neo.Texto,
                            )
                            if (puesto.ambientacion.isNotBlank()) {
                                Text(
                                    // El parrafo lo escribe Forge y esta bien
                                    // escrito: se ensenya tal cual.
                                    puesto.ambientacion,
                                    color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 11.sp),
                                )
                            }
                        }
                    }
                    // "Ya has comprado todo" solo si es verdad: una mascota que
                    // espera a tu rango no esta agotada (decision 376).
                    if (puesto.articulos.isEmpty() && puesto.bloqueadas.isEmpty()) {
                        item {
                            Text(
                                tr("Hoy no vende nada: ya has comprado todo lo suyo."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 11.sp),
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }
                    items(puesto.articulos.size) { i ->
                        val a = puesto.articulos[i]
                        // Una mascota, con la carta del nivel que vas a comprar
                        // (decision 352).
                        Row(verticalAlignment = Alignment.CenterVertically) {
                        a.carta?.let {
                            CartaTocable(carta = it, modifier = Modifier.width(78.dp), apagada = !a.puedoPagar)
                            Spacer(Modifier.width(10.dp))
                        }
                        Box(Modifier.weight(1f)) {
                        FilaDeLista(
                            titulo = a.nombre,
                            detalle = a.descripcion.trim(),
                            // Lo que te pagan, si te pagan: "+250 cr." y no "0 cr.".
                            valor = if (a.ganancia > 0 && a.precio == 0) tr("+{0} cr.", a.ganancia)
                                else tr("{0} cr.", a.precio),
                            apagada = !a.puedoPagar,
                            // El texto ENTERO: lo que hace va en las lineas
                            // "Effect:" del final, y eran las que se cortaban.
                            lineasDetalle = Int.MAX_VALUE,
                            onTocar = { aComprar = a },
                        )
                        }
                        }
                    }
                    // Las que esperan a tu rango: apagadas, sin compra, y
                    // diciendo cuantas victorias faltan (decision 376).
                    items(puesto.bloqueadas.size) { i ->
                        val b = puesto.bloqueadas[i]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            b.carta?.let {
                                CartaTocable(carta = it, modifier = Modifier.width(78.dp), apagada = true)
                                Spacer(Modifier.width(10.dp))
                            }
                            Box(Modifier.weight(1f)) {
                                FilaDeLista(
                                    titulo = tr("{0} · nivel {1}", b.nombre, b.nivel),
                                    detalle = tr("Aún no está a la venta: se desbloquea con el rango {0} de la Quest. Te faltan {1} victoria(s).", b.rango, b.victorias),
                                    apagada = true,
                                    lineasDetalle = Int.MAX_VALUE,
                                )
                            }
                        }
                    }
                }

                // ---- los mundos -------------------------------------------
                //
                // Al final del todo a proposito: es lo que menos se toca y lo
                // que mas cambia: viajar reescribe los duelos y los sobres.
                if (mundos.isNotEmpty()) {
                    item {
                        Column(Modifier.padding(top = 14.dp)) {
                            Text(
                                tr("Viajar"),
                                style = MaterialTheme.typography.titleMedium,
                                color = Neo.Texto,
                            )
                            Text(
                                tr("El mundo decide qu\u00e9 rivales salen y qu\u00e9 sobres vende la tienda. Se puede volver cuando quieras y no cuesta nada."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 11.sp),
                            )
                        }
                    }
                    // Son 93: con buscador (itch.io, 10-10-2026).  Donde estas
                    // no se esconde nunca, como en el escritorio.
                    item {
                        Column(Modifier.padding(top = 6.dp)) {
                            BuscadorAncho(buscaMundo, { buscaMundo = it }, tr("Buscar mundo o expansión..."))
                        }
                    }
                    val visibles = mundos.indices.filter { mundos[it].actual || mundoCoincide(mundos[it], buscaMundo) }
                    items(visibles.size) { k ->
                        val i = visibles[k]
                        val m = mundos[i]
                        FilaDeLista(
                            titulo = m.nombre + (if (m.principal) "  " + tr("(por defecto)") else ""),
                            detalle = if (m.expansiones.isBlank()) {
                                tr("{0} cartas", m.cartas)
                            } else {
                                m.expansiones + "  -  " + tr("{0} cartas", m.cartas)
                            },
                            valor = if (m.actual) tr("AQU\u00cd") else tr("ir"),
                            // El mundo en el que ya estas no se puede "elegir":
                            // `travelTo` devolveria false y el unico efecto
                            // seria un aviso que no explica nada.
                            apagada = m.actual,
                            onTocar = { if (!m.actual) onViajar(i) },
                        )
                    }
                }
            }
        }

        aComprar?.let { a ->
            val b = bazar
            Confirmacion(
                titulo = tr("\u00bfComprar \u00ab{0}\u00bb?", a.nombre),
                detalle = a.descripcion.trim() + "\n\n" +
                    (if (a.ganancia > 0 && a.precio == 0) tr("Te dan {0} cr\u00e9ditos.", a.ganancia)
                    else tr("Cuesta {0} cr\u00e9ditos.", a.precio)) +
                    (if (b != null) " " + tr("Ahora tienes {0} vidas de partida y {1} cr\u00e9ditos.", b.vidas, b.creditos) else ""),
                aceptar = tr("Comprar"),
                onAceptar = { aComprar = null; onComprar(a.indice) },
                onCancelar = { aComprar = null },
            )
        }
    }
}

/**
 * LAS MEJORAS QUE YA TIENES (decision 508, Discord: *"I bought a zeppelin, I'd
 * like to show it off"*).  Desaparecen del puesto al comprarlas y no se veian
 * en ningun sitio.  Como el escritorio: una insignia por mejora, con el icono
 * de Forge, su nombre y su nivel; al tocarla, lo que hace.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MejorasCompradas(
    mejoras: List<QuestBridge.Mejora>,
    /** null = solo ensenyarlas (la vitrina); con el, cada una lleva su interruptor (decision 515). */
    onNivel: ((QuestBridge.Mejora, Int) -> Unit)? = null,
) {
    var abierta by remember { mutableStateOf<String?>(null) }
    val forma = RoundedCornerShape(8.dp)
    Panel {
        Text(
            forge.neo.NeoText.get("bazaar.upgrades"),
            style = MaterialTheme.typography.titleMedium,
            color = Neo.Texto,
        )
        if (onNivel != null && mejoras.any { it.ajustable }) {
            Spacer(Modifier.height(4.dp))
            Text(forge.neo.NeoText.get("bazaar.upgrade.hint"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            mejoras.forEach { m ->
                val elegida = abierta == m.nombre
                Column(
                    Modifier
                        .width(96.dp)
                        // Apagada: se sigue viendo, que es tuya, pero en gris (decision 515).
                        .alpha(if (m.nivel <= 0) 0.45f else 1f)
                        .clip(forma)
                        .background(if (elegida) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.6f))
                        .border(if (elegida) 2.dp else 1.dp, if (elegida) Neo.Acento else Neo.Borde, forma)
                        .clickable { abierta = if (elegida) null else m.nombre }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    m.icono?.let {
                        androidx.compose.foundation.Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = m.nombre,
                            modifier = Modifier.width(48.dp).height(48.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(m.nombre, color = Neo.Texto, style = TextStyle(fontSize = 12.sp), textAlign = TextAlign.Center)
                    if (m.maximo > 1) {
                        Text(
                            forge.neo.NeoText.get("bazaar.upgradeLevel", m.nivel, m.maximo),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 10.sp),
                            textAlign = TextAlign.Center,
                        )
                    }
                    // APAGAR O BAJAR (decision 515), como quitar una mascota: con
                    // un nivel, Activada/Apagada; con varios, "- 2 de 3 +".
                    if (onNivel != null && m.ajustable) {
                        Spacer(Modifier.height(6.dp))
                        if (m.comprado <= 1) {
                            val puesta = m.nivel > 0
                            Text(
                                forge.neo.NeoText.get(if (puesta) "bazaar.upgrade.on" else "bazaar.upgrade.off"),
                                color = if (puesta) Neo.Mesa else Neo.Texto,
                                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (puesta) Neo.Acento else Neo.Panel)
                                    .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
                                    .clickable { onNivel(m, if (puesta) 0 else 1) }
                                    .padding(vertical = 7.dp),
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BotonMejora("−", m.nivel > 0) { onNivel(m, m.nivel - 1) }
                                Text(
                                    forge.neo.NeoText.get("bazaar.upgrade.active", m.nivel, m.comprado),
                                    color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 10.sp),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f),
                                )
                                BotonMejora("+", m.nivel < m.comprado) { onNivel(m, m.nivel + 1) }
                            }
                        }
                    }
                }
            }
        }
        mejoras.firstOrNull { it.nombre == abierta }?.let { m ->
            if (m.descripcion.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(m.descripcion, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
            }
        }
    }
}

/** El "-" y el "+" de una mejora con varios niveles (decision 515): 32 dp, que es para el dedo. */
@Composable
private fun BotonMejora(texto: String, activo: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .width(32.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(6.dp))
            .alpha(if (activo) 1f else 0.35f)
            .then(if (activo) Modifier.clickable(onClick = onPulsar) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}
