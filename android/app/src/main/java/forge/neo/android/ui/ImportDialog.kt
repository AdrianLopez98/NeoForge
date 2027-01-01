package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.DeckImportBridge
import forge.neo.match.NeoFormat

/**
 * IMPORTAR UN MAZO: pegado o por enlace.
 *
 * Un solo cuadro de texto decide el camino: si lo que hay dentro parece una
 * URL (una linea, un dominio conocido o "http") se baja de internet
 * ([DeckImportBridge]); si no, se trata como una decklist pegada.  No hay dos
 * pantallas para dos formatos que en la practica el usuario nunca distingue
 * el mismo: "tengo un mazo en otro sitio y lo quiero aqui".
 */
@Composable
fun ImportDialog(formato: NeoFormat, onCerrar: () -> Unit, onImportado: (DeckImportBridge.Resultado.Ok) -> Unit) {
    var texto by remember { mutableStateOf("") }
    var nombre by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // Va en la ventana de la Activity con `imePadding`: sin esto el teclado
    // lo sacaba por arriba (decision 317).
    VentanaQuietaConTeclado()

    Box(
        Modifier
            .fillMaxSize()
            .imePadding()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            // Se traga los toques de fuera: cerrar sin querer a mitad de pegar
            // un mazo de cien lineas seria el peor momento para perderlo.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (!cargando) onCerrar() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(24.dp)
                .widthIn(max = 620.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = cerrarTeclado(),
                )
                .padding(18.dp),
        ) {
            // Los botones van ARRIBA, en la fila del titulo, y lo demas hace
            // scroll (decision 176).  En un movil apaisado con el teclado
            // abierto quedan ~350 px de alto: abajo no cabian y se aplastaban
            // hasta quedarse en una raya o desaparecer.  Informes de itch.io
            // del 29-09-2026: "unable to select import button".
            val cerrar = cerrarTeclado()
            val alTerminar: (DeckImportBridge.Resultado) -> Unit = { resultado ->
                cargando = false
                when (resultado) {
                    is DeckImportBridge.Resultado.Ok -> onImportado(resultado)
                    is DeckImportBridge.Resultado.Error -> error = resultado.mensaje
                }
            }
            // UN .DCK DE FORGE (decision 902, Discord 27-12-2026).  El selector
            // del sistema no conoce esa extension: se ensenyan todos.
            val contexto = androidx.compose.ui.platform.LocalContext.current
            val elegirFichero = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    cargando = true
                    error = null
                    DeckImportBridge.importarFichero(contexto, uri, nombre, formato, alTerminar)
                }
            }
            val importar = {
                if (!cargando && texto.isNotBlank()) {
                    cerrar()
                    cargando = true
                    error = null
                    DeckImportBridge.importar(texto, nombre, formato, alTerminar)
                }
            }
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Importar mazo"),
                        style = MaterialTheme.typography.titleLarge,
                        color = Neo.Texto,
                        modifier = Modifier.weight(1f),
                    )
                    BotonPlano(tr("Cancelar"), habilitado = !cargando) { onCerrar() }
                    Spacer(Modifier.width(10.dp))
                    BotonGrande(
                        texto = if (cargando) tr("Importando...") else tr("Importar"),
                        habilitado = !cargando && texto.isNotBlank(),
                    ) { importar() }
                }
                // El error, justo debajo de los botones: si va al final queda
                // detras del teclado y parece que no ha pasado nada.
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error ?: "", color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("Pega una decklist (Moxfield, Archidekt, Arena) o un enlace de Moxfield, Archidekt, TappedOut o MTGGoldfish."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(14.dp))

                    CampoTexto(
                        valor = texto,
                        onCambio = { texto = it; error = null },
                        placeholder = tr("https://moxfield.com/decks/... o pega la lista aqu\u00ed"),
                        lineas = 6,
                    )
                    Spacer(Modifier.height(10.dp))
                    // El Enter del teclado en el nombre importa: es lo que se
                    // tiene mas a mano con el teclado abierto.
                    CampoTexto(
                        valor = nombre,
                        onCambio = { nombre = it },
                        placeholder = tr("Nombre del mazo (opcional)"),
                        lineas = 1,
                        alEnter = importar,
                    )
                    Spacer(Modifier.height(10.dp))
                    BotonPlano(forge.neo.NeoText.get("deck.import.file"), habilitado = !cargando) {
                        cerrar()
                        elegirFichero.launch(arrayOf("*/*"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CampoTexto(
    valor: String,
    onCambio: (String) -> Unit,
    placeholder: String,
    lineas: Int,
    alEnter: (() -> Unit)? = null,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (lineas > 1) 96.dp else 44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Mesa)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        BasicTextField(
            value = valor,
            onValueChange = onCambio,
            singleLine = lineas <= 1,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
            cursorBrush = SolidColor(Neo.Acento),
            keyboardOptions = if (alEnter != null) KeyboardOptions(imeAction = ImeAction.Go) else KeyboardOptions.Default,
            keyboardActions = KeyboardActions(onGo = { alEnter?.invoke() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (valor.isEmpty()) {
            Text(placeholder, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
        }
    }
}
