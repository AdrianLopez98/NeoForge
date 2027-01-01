package forge.neo.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AvisoDeVersion
import forge.neo.update.ItchVersion

/**
 * DISCORD, ITCH.IO Y EL AVISO DE VERSION NUEVA, en el menu (28-09-2026,
 * decision 166).
 *
 * Los dos botones son los del menu del PC: el logo sobre el color de cada
 * marca, sin texto (se reconocen solos).  El de itch.io lleva un **puntito
 * ambar** mientras haya un APK mas nuevo, aunque se le haya dado "Ahora no":
 * asi el aviso deja de estorbar pero no desaparece del todo.
 *
 * Abrir un enlace es lo unico de aqui que puede fallar (un movil sin
 * navegador), y va dentro de `runCatching`: un adorno del menu no puede
 * tirar la aplicacion.
 */

/** La invitacion permanente al servidor de Discord de Neo Forge (la del PC). */
private const val DISCORD_URL = "https://discord.gg/fF5Tn7Z2pv"

private val ColorDiscord = Color(0xFF5865F2)
private val ColorItch = Color(0xFFFA5C5C)

/** La pagina de Ko-fi de Neo Forge, donde se dona (decision 292). */
private const val KOFI_URL = "https://ko-fi.com/dokkodolabs"

/** El azul de los botones de Ko-fi y el rojo de su corazon, para que se reconozca. */
private val ColorKofi = Color(0xFF29ABE0)
private val ColorKofiCorazon = Color(0xFFFF5E5B)

@Composable
fun BotonesDeComunidad(miVersion: String?) {
    val nueva = AvisoDeVersion.nueva(miVersion)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BotonDeMarca(
            icono = IconoItch,
            fondo = ColorItch,
            descripcion = if (nueva == null) tr("Neo Forge en itch.io")
                else tr("La versión {0} ya está en itch.io", nueva),
            punto = nueva != null,
            url = ItchVersion.PAGE_URL,
        )
        BotonDeMarca(
            icono = IconoDiscord,
            fondo = ColorDiscord,
            descripcion = tr("Únete a nuestro Discord"),
            punto = false,
            url = DISCORD_URL,
        )
        // Y Ko-fi, el ultimo (decision 292; Ana: "la mejor manera que hay para
        // que nos donen es meterlo en el juego").  Con el alto VISIBLE de los
        // otros dos: el de Discord, en su caja de 22, mide ~17.
        BotonDeMarca(
            icono = IconoKofi,
            fondo = ColorKofi,
            descripcion = tr("Apoya Neo Forge en Ko-fi"),
            punto = false,
            url = KOFI_URL,
            tamano = DpSize(28.dp, 17.dp),
        )
    }
}

@Composable
private fun BotonDeMarca(
    icono: ImageVector,
    fondo: Color,
    descripcion: String,
    punto: Boolean,
    url: String,
    tamano: DpSize = DpSize(22.dp, 22.dp),
    /** El nombre al lado del logo (la pestanya Apoyar); en el menu, sin texto. */
    texto: String? = null,
) {
    val abrir = LocalUriHandler.current
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    Box {
        Box(
            Modifier
                .hundir(pulsado)
                .clip(RoundedCornerShape(8.dp))
                .background(fondo)
                .clickable(interactionSource = interaccion, indication = null) {
                    runCatching { abrir.openUri(url) }
                }
                .semantics { contentDescription = descripcion }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            // Siempre 22 de alto, aunque el logo sea mas bajo (el de Ko-fi): asi
            // los tres botones miden lo mismo.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                    Image(icono, contentDescription = null, modifier = Modifier.size(tamano))
                }
                if (texto != null) {
                    Spacer(Modifier.width(10.dp))
                    Text(texto, color = Color.White, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
        if (punto) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Neo.Mesa)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Neo.Aviso),
            )
        }
    }
}

/**
 * LA PESTANYA "APOYAR" DE LOS AJUSTES (decision 403, la del PC:
 * `SettingsPanel.supportCard`).  El boton de Ko-fi del menu es un logo, y quien
 * no conoce Ko-fi no sabe que es para donar: aqui se cuenta, con buen tono, y
 * con los MISMOS botones de Ko-fi e itch.io, esta vez con su nombre al lado.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TarjetaDeApoyo() {
    val forma = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .widthIn(max = 640.dp)
            .clip(forma)
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, forma)
            .padding(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(tr("Apoya Neo Forge"), color = Neo.Texto, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold))
        Text(
            tr("¡Hola! Neo Forge es gratis, sin anuncios ni compras dentro. Su interfaz la hago yo solo, con muchísimo cariño, encima del motor de Forge, sin el que esto no sería posible. Cada arreglo, cada modo nuevo y cada expansión que llega salen de muchas horas de trabajo, y muchas de las mejores ideas vienen de lo que me contáis en itch.io y en Discord."),
            color = Neo.Texto,
            style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
        )
        Text(
            tr("Si te lo estás pasando bien y te apetece echarme una mano, una pequeña donación me ayuda un montón a seguir dedicándole tiempo y a que las actualizaciones sigan llegando. Es totalmente voluntario, y cada apoyo, por pequeño que sea, me hace muchísima ilusión."),
            color = Neo.Texto,
            style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BotonDeMarca(
                icono = IconoKofi,
                fondo = ColorKofi,
                descripcion = tr("Invítame a un café en Ko-fi"),
                punto = false,
                url = KOFI_URL,
                tamano = DpSize(28.dp, 17.dp),
                texto = tr("Invítame a un café en Ko-fi"),
            )
            BotonDeMarca(
                icono = IconoItch,
                fondo = ColorItch,
                descripcion = tr("Apóyalo en itch.io"),
                punto = false,
                url = ItchVersion.PAGE_URL,
                texto = tr("Apóyalo en itch.io"),
            )
        }
        Text(
            tr("Y si ahora no puedes, ¡no pasa nada! Valorarlo en itch.io, contarme los fallos y recomendárselo a tus amigos también ayuda muchísimo. ¡Gracias por jugar!"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontStyle = FontStyle.Italic),
        )
        // Valorar en itch.io (como en el PC): secundario, en ambar.
        val abrir = LocalUriHandler.current
        Text(
            tr("★ Valóralo en itch.io"),
            color = Neo.Aviso,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Neo.Aviso, RoundedCornerShape(8.dp))
                .clickable { runCatching { abrir.openUri(ItchVersion.RATE_URL) } }
                .padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

/**
 * "Ya ha salido la version X", con el boton que lleva a itch.io y "Ahora no".
 * No se cierra para jugar: no tapa nada.  Sale solo si hay una mas nueva y no
 * se le ha dado "Ahora no" a esa.
 *
 * @param vertical en la columna de la tablet (300 dp) no cabe en una fila
 */
@Composable
fun AvisoVersionNueva(miVersion: String?, vertical: Boolean, modifier: Modifier = Modifier) {
    val version = AvisoDeVersion.aviso(miVersion) ?: return
    val abrir = LocalUriHandler.current
    val forma = RoundedCornerShape(8.dp)
    val caja = modifier
        .clip(forma)
        .background(Neo.Aviso.copy(alpha = 0.12f))
        .border(1.dp, Neo.Aviso, forma)
        .padding(horizontal = 12.dp, vertical = 8.dp)
    val texto: @Composable () -> Unit = {
        Text(
            tr("Ya ha salido la versión {0}", version),
            color = Neo.Texto,
            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
        )
    }
    val botones: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(ColorItch)
                    .clickable { runCatching { abrir.openUri(ItchVersion.PAGE_URL) } }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    tr("Descargar en itch.io"),
                    color = Color.White,
                    style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                )
            }
            Spacer(Modifier.width(4.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { AvisoDeVersion.descartar(version) }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(tr("Ahora no"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
            }
        }
    }
    if (vertical) {
        Column(caja) {
            texto()
            Spacer(Modifier.height(6.dp))
            botones()
        }
    } else {
        Row(caja, verticalAlignment = Alignment.CenterVertically) {
            texto()
            Spacer(Modifier.width(12.dp))
            botones()
        }
    }
}

// ---- los dos logos, dibujados: sin un solo PNG ----------------------------

private fun logo(nombre: String, ancho: Float, alto: Float, trazo: String): ImageVector =
    ImageVector.Builder(nombre, 22.dp * (ancho / alto).coerceAtLeast(1f), 22.dp, ancho, alto)
        .addPath(pathData = addPathNodes(trazo), fill = SolidColor(Color.White))
        .build()

/** El de Discord (brand assets de Discord), en su caja de 127x96: el mismo trazo que el PC. */
private val IconoDiscord: ImageVector by lazy {
    logo("discord", 127.14f, 96.36f,
        "M107.7,8.07A105.15,105.15,0,0,0,81.47,0a72.06,72.06,0,0,0-3.36,6.83" +
            "A97.68,97.68,0,0,0,49,6.83,72.37,72.37,0,0,0,45.64,0,105.89,105.89,0,0,0,19.39,8.09" +
            "C2.79,32.65-1.71,56.6.54,80.21h0A105.73,105.73,0,0,0,32.71,96.36,77.7,77.7,0,0,0,39.6,85.25" +
            "a68.42,68.42,0,0,1-10.85-5.18c.91-.66,1.8-1.34,2.66-2a75.57,75.57,0,0,0,64.32,0" +
            "c.87.71,1.76,1.39,2.66,2a68.68,68.68,0,0,1-10.87,5.19,77,77,0,0,0,6.89,11.1" +
            "A105.25,105.25,0,0,0,126.6,80.22h0C129.24,52.84,122.09,29.11,107.7,8.07Z" +
            "M42.45,65.69C36.18,65.69,31,60,31,53s5-12.74,11.43-12.74S54,46,53.89,53,48.84,65.69,42.45,65.69Z" +
            "m42.24,0C78.41,65.69,73.25,60,73.25,53s5-12.74,11.44-12.74S96.23,46,96.12,53,91.08,65.69,84.69,65.69Z")
}

/**
 * El de Ko-fi (Simple Icons, CC0), el mismo trazo que el PC: la taza en blanco y
 * el corazon encima, en su rojo, que es lo que hace que se reconozca.  La caja se
 * recorta al alto de la taza (de 4,1 a 18,6 en su caja de 24x24) para que salga
 * del alto de los otros dos.
 */
private val IconoKofi: ImageVector by lazy {
    ImageVector.Builder("kofi", 28.dp, 17.dp, 24f, 14.5f)
        .addGroup(translationY = -4.1f)
        .addPath(
            pathData = addPathNodes(
                "M23.881 8.948c-.773-4.085-4.859-4.593-4.859-4.593H.723c-.604 0-.679.798-.679.798" +
                    "s-.082 7.324-.022 11.822c.164 2.424 2.586 2.672 2.586 2.672s8.267-.023 11.966-.049" +
                    "c2.438-.426 2.683-2.566 2.658-3.734 4.352.24 7.422-2.831 6.649-6.916zm-11.062 3.511" +
                    "c-1.246 1.453-4.011 3.976-4.011 3.976s-.121.119-.31.023c-.076-.057-.108-.09-.108-.09" +
                    "-.443-.441-3.368-3.049-4.034-3.954-.709-.965-1.041-2.7-.091-3.71.951-1.01 3.005-1.086 " +
                    "4.363.407 0 0 1.565-1.782 3.468-.963 1.904.82 1.832 3.011.723 4.311zm6.173.478" +
                    "c-.928.116-1.682.028-1.682.028V7.284h1.77s1.971.551 1.971 2.638c0 1.913-.985 2.667" +
                    "-2.059 3.015z"),
            fill = SolidColor(Color.White),
        )
        .addPath(
            pathData = addPathNodes(
                "M12.819 12.459c-1.246 1.453-4.011 3.976-4.011 3.976s-.121.119-.31.023" +
                    "c-.076-.057-.108-.09-.108-.09-.443-.441-3.368-3.049-4.034-3.954-.709-.965-1.041-2.7" +
                    "-.091-3.71.951-1.01 3.005-1.086 4.363.407 0 0 1.565-1.782 3.468-.963 1.904.82 1.832 " +
                    "3.011.723 4.311z"),
            fill = SolidColor(ColorKofiCorazon),
        )
        .clearGroup()
        .build()
}

/** El de itch.io (Simple Icons, CC0), en su caja de 24x24: el mismo trazo que el PC. */
private val IconoItch: ImageVector by lazy {
    logo("itch", 24f, 24f,
        "M3.13 1.338C2.08 1.96.02 4.328 0 4.95v1.03c0 1.303 1.22 2.45 2.325 2.45 " +
            "1.33 0 2.436-1.102 2.436-2.41 0 1.308 1.07 2.41 2.4 2.41 1.328 0 2.362-1.102 " +
            "2.362-2.41 0 1.308 1.137 2.41 2.466 2.41h.024c1.33 0 2.466-1.102 2.466-2.41 0 " +
            "1.308 1.034 2.41 2.363 2.41 1.33 0 2.4-1.102 2.4-2.41 0 1.308 1.106 2.41 2.435 " +
            "2.41C22.78 8.43 24 7.282 24 5.98V4.95c-.02-.62-2.082-2.99-3.13-3.612-3.253-.114" +
            "-5.508-.134-8.87-.133-3.362 0-7.945.053-8.87.133zm6.376 6.477a2.74 2.74 0 0 1-.468" +
            ".602c-.5.49-1.19.795-1.947.795a2.786 2.786 0 0 1-1.95-.795c-.182-.178-.32-.37-.446" +
            "-.59-.127.222-.303.412-.486.59a2.788 2.788 0 0 1-1.95.795c-.092 0-.187-.025-.264" +
            "-.052-.107 1.113-.152 2.176-.168 2.95v.005l-.006 1.167c.02 2.334-.23 7.564 1.03 " +
            "8.85 1.952.454 5.545.662 9.15.663 3.605 0 7.198-.21 9.15-.664 1.26-1.284 1.01" +
            "-6.514 1.03-8.848l-.006-1.167v-.004c-.016-.775-.06-1.838-.168-2.95-.077.026-.172" +
            ".052-.263.052a2.788 2.788 0 0 1-1.95-.795c-.184-.178-.36-.368-.486-.59-.127.22" +
            "-.265.412-.447.59a2.786 2.786 0 0 1-1.95.794c-.76 0-1.446-.303-1.948-.793a2.74 " +
            "2.74 0 0 1-.468-.602 2.738 2.738 0 0 1-.463.602 2.787 2.787 0 0 1-1.95.794h-.16" +
            "a2.787 2.787 0 0 1-1.95-.793 2.738 2.738 0 0 1-.464-.602zm-2.004 2.59v.002c.795" +
            ".002 1.5 0 2.373.953.687-.072 1.406-.108 2.125-.107.72 0 1.438.035 2.125.107.873" +
            "-.953 1.578-.95 2.372-.953.376 0 1.876 0 2.92 2.934l1.123 4.028c.832 2.995-.266 " +
            "3.068-1.636 3.07-2.03-.075-3.156-1.55-3.156-3.025-1.124.184-2.436.276-3.748.277" +
            "-1.312 0-2.624-.093-3.748-.277 0 1.475-1.125 2.95-3.156 3.026-1.37-.004-2.468" +
            "-.077-1.636-3.072l1.122-4.027c1.045-2.934 2.545-2.934 2.92-2.934zM12 12.714c" +
            "-.002.002-2.14 1.964-2.523 2.662l1.4-.056v1.22c0 .056.56.033 1.123.007.562.026 " +
            "1.124.05 1.124-.008v-1.22l1.4.055C14.138 14.677 12 12.713 12 12.713z")
}
