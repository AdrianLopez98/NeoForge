package forge.neo.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.NeoText
import forge.neo.android.engine.CompartirImagen
import forge.neo.android.engine.LimitedBridge
import forge.neo.draft.DraftShare
import kotlinx.coroutines.launch

/**
 * LA IMAGEN PARA COMPARTIR UN DRAFT (decision 918; Ana, 28-12-2026): se ve antes de
 * mandarla.  Que dice y donde va cada carta lo pone el jar (`DraftShare`), el mismo para el
 * escritorio; aqui se pinta con nuestras cartas.  Lo que se manda es lo que se ve: una
 * carta que aun no ha bajado sale dibujada, sin esperar a nadie.
 */
@Composable
fun DraftCompartir(foto: LimitedBridge.Foto, onCerrar: () -> Unit) {
    val capa = rememberGraphicsLayer()
    val contexto = LocalContext.current
    val ambito = rememberCoroutineScope()
    var fallo by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    var mandando by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xE6080B0F))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                val real = LocalDensity.current
                val px = with(real) { minOf(maxWidth.toPx() / DraftShare.WIDTH, maxHeight.toPx() / DraftShare.HEIGHT) }
                Box(with(real) { Modifier.size((DraftShare.WIDTH * px).toDp(), (DraftShare.HEIGHT * px).toDp()) }) {
                    // A un pixel por punto, la imagen mide siempre 1600x900 en
                    // cualquier movil; en la pantalla se ensenya encogida.
                    CompositionLocalProvider(
                        LocalDensity provides Density(1f, 1f),
                        LocalLayoutDirection provides LayoutDirection.Ltr,
                    ) {
                        Box(
                            Modifier
                                .graphicsLayer {
                                    scaleX = px
                                    scaleY = px
                                    transformOrigin = TransformOrigin(0f, 0f)
                                }
                                .sinLimite()
                                .drawWithContent {
                                    capa.record { this@drawWithContent.drawContent() }
                                    drawLayer(capa)
                                },
                        ) { Lamina(foto) }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (fallo) {
                    Text(NeoText.get("draft.share.failed"), color = Neo.Aviso, style = TextStyle(fontSize = 13.sp))
                    Spacer(Modifier.width(12.dp))
                }
                BotonPlano(NeoText.get("common.close"), onPulsar = onCerrar)
                Spacer(Modifier.width(12.dp))
                BotonGrande(NeoText.get("draft.share"), habilitado = !mandando) {
                    mandando = true
                    ambito.launch {
                        val imagen = runCatching { capa.toImageBitmap().asAndroidBitmap() }.getOrNull()
                        if (imagen == null) {
                            fallo = true
                            mandando = false
                        } else {
                            CompartirImagen.mandar(contexto, imagen, foto.que.fileName()) { bien ->
                                fallo = !bien
                                mandando = false
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Mide el hijo a su tamanyo, sin el limite de la pantalla, y lo pone en la esquina. */
private fun Modifier.sinLimite() = layout { hijo, limites ->
    val p = hijo.measure(Constraints.fixed(DraftShare.WIDTH, DraftShare.HEIGHT))
    layout(limites.constrainWidth(p.width), limites.constrainHeight(p.height)) { p.place(0, 0) }
}

@Composable
private fun Lamina(foto: LimitedBridge.Foto) {
    val que = foto.que
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF1E2733), Color(0xFF10141A))),
        ),
    ) {
        Row(
            Modifier
                .offset(DraftShare.MARGIN.dp, 22.dp)
                .size((DraftShare.WIDTH - 2 * DraftShare.MARGIN).dp, (DraftShare.TOP - 40).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    que.title, color = Neo.Texto, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 50.sp, fontWeight = FontWeight.Bold),
                )
                Text(
                    que.subtitle, color = Neo.TextoSuave, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontSize = 25.sp),
                )
            }
            Spacer(Modifier.width(30.dp))
            Text(que.record, color = Neo.Valido, style = TextStyle(fontSize = 86.sp, fontWeight = FontWeight.Bold))
        }
        que.slots.forEachIndexed { i, s ->
            CardFace(foto.cartas[i], Modifier.offset(s.x.dp, s.y.dp).width(s.width.dp))
        }
        Row(
            Modifier
                .offset(DraftShare.MARGIN.dp, (DraftShare.BOTTOM + 14).dp)
                .fillMaxWidth()
                .padding(end = (2 * DraftShare.MARGIN).dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            que.basics.forEach { b ->
                Text(
                    b.count.toString(), color = Neo.Texto,
                    style = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(Modifier.width(6.dp))
                SimboloOLetra(b.symbol, true, 32.dp, 26.sp)
                Spacer(Modifier.width(22.dp))
            }
            Spacer(Modifier.weight(1f))
            que.code?.let {
                Text(it, color = Neo.TextoSuave, maxLines = 1, style = TextStyle(fontSize = 22.sp))
                Spacer(Modifier.width(30.dp))
            }
            Image(
                painterResource(forge.neo.android.R.drawable.logo_arranque), null, Modifier.size(46.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text("Neo Forge", color = Neo.Texto, style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold))
        }
    }
}
