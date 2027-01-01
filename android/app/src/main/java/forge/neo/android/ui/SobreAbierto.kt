package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import forge.neo.android.engine.QuestBridge

/** Presentacion de una compra ya resuelta y guardada por el motor. Nunca compra ni genera cartas. */
@Composable
internal fun SobreAbierto(
    abierto: QuestBridge.Abierto,
    onCerrar: () -> Unit,
    /** Comprar y abrir otro igual, al lado de "Seguir" (decision 279). */
    onOtraVez: (() -> Unit)? = null,
    /** En vez de lo pagado y el saldo: Planar Conquest no tiene creditos (decision 870). */
    resumen: String? = null,
) {
    key(abierto) {
        var paso by remember { mutableIntStateOf(if (abierto.cartas.isEmpty()) 2 else 0) }
        var indice by remember { mutableIntStateOf(0) }
        var soloNuevas by remember { mutableStateOf(false) }
        val etiquetaMazo = remember { forge.neo.NeoText.get("opening.wanted.badge") }
        // El rasgado del sobre (los sonidos de Neo Forge, decision 494).
        androidx.compose.runtime.LaunchedEffect(Unit) {
            if (abierto.cartas.isNotEmpty()) {
                forge.neo.android.engine.Efectos.extra(forge.neo.sound.NeoSounds.PACK_OPEN)
            }
        }
        // Atras termina la presentacion, pero permite revisar lo recibido antes de salir.
        BackHandler(Zoom.carta == null) { if (paso < 2) paso = 2 else onCerrar() }
        // El sobre del dia trae el suyo (decision 353).
        val titulo = abierto.titulo ?: when (abierto.que) {
            "CAJA" -> tr("Tu caja est\u00e1 lista")
            "COLECTOR" -> tr("Sobre de coleccionista")
            "SOBRE" -> if (abierto.cantidad > 1) tr("Tus {0} sobres est\u00e1n listos", abierto.cantidad)
                else tr("Tu sobre est\u00e1 listo")
            "PRECON", "COMMANDER" -> tr("Tu nuevo mazo")
            "SECRET_LAIR", "DROP" -> tr("Tu lote est\u00e1 listo")
            else -> tr("Tus nuevas cartas")
        }
        Box(Modifier.fillMaxSize().background(Neo.Mesa).clickable { }
            .windowInsetsPadding(WindowInsets.safeDrawing)) {
            ArenaFondo(Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (paso == 2) tr("Tu apertura") else titulo, color = Neo.Texto,
                            style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        // Sin saber cuales son nuevas (los sobres de L.U.T.E.), solo cuantas son.
                        Text(if (abierto.nuevas.isEmpty()) forge.neo.NeoText.get("league.decks.count", abierto.cartas.size)
                            else tr("{0} cartas \u00b7 {1} nuevas", abierto.cartas.size, abierto.cuantasNuevas),
                            color = Neo.Valido, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (paso < 2) BotonPlano(tr("Revelar todas")) { paso = 2 }
                    else {
                        // "Otro sobre" justo antes de Seguir: abrir uno tras
                        // otro sin volver a la lista (Discord, 09-10-2026).
                        if (onOtraVez != null && abierto.otraVez > 0) {
                            BotonPlano(
                                if (abierto.cantidad == 1) tr("Otro sobre \u00b7 {0} cr.", abierto.otraVez)
                                else tr("Otros {0} \u00b7 {1} cr.", abierto.cantidad, abierto.otraVez),
                                habilitado = abierto.puedoOtraVez,
                            ) { onOtraVez() }
                            Spacer(Modifier.width(8.dp))
                        }
                        BotonGrande(tr("Seguir"), onPulsar = onCerrar)
                    }
                }
                Spacer(Modifier.height(8.dp))
                when (paso) {
                    0 -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(Modifier.widthIn(max = 440.dp).verticalScroll(rememberScrollState())
                            .border(2.dp, Neo.Acento, RoundedCornerShape(18.dp))
                            .background(Neo.Panel, RoundedCornerShape(18.dp)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("NEOFORGE", color = Neo.Acento, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(12.dp))
                            Text(tr("Descubre lo que te ha tocado"), color = Neo.Texto)
                            Text(tr("Las cartas ya est\u00e1n en tu colecci\u00f3n."), color = Neo.TextoSuave)
                            Spacer(Modifier.height(16.dp))
                            BotonGrande(tr("Abrir")) { paso = 1 }
                        }
                    }
                    1 -> {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val ancho = minOf(maxHeight * (5f / 7f), maxWidth * .43f)
                            AnimatedContent(indice, transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "carta revelada") { i ->
                                val carta = abierto.cartas[i]
                                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center) {
                                    CardFace(carta, Modifier.width(ancho).clickable { Zoom.mostrarEnSerie(abierto.cartas.take(i + 1), i) })
                                    Spacer(Modifier.width(20.dp))
                                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                                        Text("${i + 1} / ${abierto.cartas.size}", color = Neo.TextoSuave)
                                        Text(carta.nombre, color = Neo.Texto,
                                            style = MaterialTheme.typography.titleLarge)
                                        Text(carta.tipo, color = Neo.TextoSuave)
                                        if (abierto.nuevas.getOrElse(i) { false }) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(tr("NUEVA EN TU COLECCI\u00d3N"), color = Neo.Valido)
                                        }
                                        // Te faltaba en un mazo (decision 455).
                                        val falta = abierto.faltaEn.getOrElse(i) { "" }
                                        if (falta.isNotEmpty()) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(falta, color = Neo.Aviso, style = MaterialTheme.typography.titleSmall)
                                        }
                                        // Lo que vale en la tienda (decision 473).
                                        abierto.valores.getOrNull(i)?.let { v ->
                                            Spacer(Modifier.height(8.dp))
                                            Text(forge.neo.NeoText.get("shop.credits.short", v), color = Neo.TextoSuave,
                                                style = MaterialTheme.typography.titleSmall)
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        BotonPlano(tr("Leer carta")) { Zoom.mostrarEnSerie(abierto.cartas.take(i + 1), i) }
                                    }
                                }
                            }
                        }
                        LinearProgressIndicator(progress = { (indice + 1f) / abierto.cartas.size },
                            modifier = Modifier.fillMaxWidth(), color = Neo.Acento)
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            BotonPlano(tr("Anterior"), habilitado = indice > 0) { indice-- }
                            BotonGrande(if (indice == abierto.cartas.lastIndex) tr("Ver todas") else tr("Siguiente")) {
                                if (indice == abierto.cartas.lastIndex) paso = 2 else indice++
                            }
                        }
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(resumen ?: if (abierto.pagado > 0) tr("{0} cr. \u00b7 Saldo: {1}", abierto.pagado, abierto.creditosRestantes)
                                else tr("Premio \u00b7 Saldo: {0}", abierto.creditosRestantes),
                                color = Neo.TextoSuave, modifier = Modifier.weight(1f), maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                            if (abierto.nuevas.isNotEmpty()) BotonPlano(if (soloNuevas) tr("Ver todas") else tr("Solo nuevas")) { soloNuevas = !soloNuevas }
                        }
                        abierto.avisoMazos?.let {
                            Text(it, color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(vertical = 4.dp))
                        }
                        val indices = abierto.cartas.indices.filter {
                            !soloNuevas || abierto.nuevas.getOrElse(it) { false }
                        }
                        if (indices.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center) {
                            Text(tr("Ya ten\u00edas todas estas cartas. Se han sumado las copias."), color = Neo.TextoSuave)
                        } else RejillaDeCartas(cartas = indices.map { abierto.cartas[it] },
                            modifier = Modifier.weight(1f).fillMaxWidth(), relleno = PaddingValues(8.dp),
                            resaltada = { abierto.nuevas.getOrElse(indices[it]) { false }
                                || abierto.faltaEn.getOrElse(indices[it]) { "" }.isNotEmpty() },
                            // "Para tu mazo" gana a "Nueva": es lo que se estaba esperando.
                            rotulo = {
                                when {
                                    abierto.faltaEn.getOrElse(indices[it]) { "" }.isNotEmpty() -> etiquetaMazo
                                    abierto.nuevas.getOrElse(indices[it]) { false } -> tr("NUEVA")
                                    else -> ""
                                }
                            },
                            // Lo que vale en la tienda, debajo de cada una (decision 473).
                            detalle = { abierto.valores.getOrNull(indices[it])
                                ?.let { v -> forge.neo.NeoText.get("shop.credits.short", v) } ?: "" })
                    }
                }
            }
        }
    }
}
