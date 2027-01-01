package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.neo.NeoText
import forge.neo.android.engine.CardImages
import forge.neo.android.engine.NeoThreads
import forge.neo.deck.LinkedArt
import kotlin.concurrent.thread

/**
 * LOS DIBUJOS PROPIOS DE UN MAZO DE ARCHIDEKT (decision 860).  Que impresion
 * lleva cada uno, que se baja y con que tope lo decide el jar ([LinkedArt]),
 * lo mismo que el escritorio; aqui la pregunta y guardar la imagen con lo
 * nuestro ([CardImages.usarImagenPropia]).
 *
 * El mazo ya esta dentro cuando se pregunta: decir que no, o quedarse sin red
 * a medias, solo deja cartas con su dibujo de siempre.
 */
object DibujosDelMazo {

    private var pendientes by mutableStateOf<List<LinkedArt.Art>>(emptyList())

    /** Desde el hilo del motor, con el mazo ya aplicado.  Sin ninguno por poner, no pregunta. */
    fun ofrecer(todos: List<LinkedArt.Art>, mazo: Deck) {
        if (todos.isEmpty()) return
        val faltan = LinkedArt.pending(todos, mazo)
        if (faltan.isNotEmpty()) NeoThreads.runLater { pendientes = faltan }
    }

    @Composable
    fun Pregunta(onAviso: (String) -> Unit) {
        val dibujos = pendientes
        if (dibujos.isEmpty()) return
        BackHandler { pendientes = emptyList() }
        ConfirmarPanel(
            titulo = NeoText.get("deck.art.title"),
            texto = NeoText.get("deck.art.ask", dibujos.size, LinkedArt.megabytes(dibujos)),
            textoAceptar = NeoText.get("deck.art.yes"),
            textoCancelar = NeoText.get("deck.art.no"),
            colorAceptar = Neo.Acento,
            onCancelar = { pendientes = emptyList() },
            onAceptar = {
                pendientes = emptyList()
                thread(name = "neo-deck-art", isDaemon = true) {
                    val puestos = LinkedArt.download(dibujos) { clave, imagen, extension ->
                        CardImages.usarImagenPropia(clave, imagen.inputStream(), extension)
                    }
                    NeoThreads.runLater { onAviso(NeoText.get("deck.art.done", puestos, dibujos.size)) }
                }
            },
        )
    }
}
