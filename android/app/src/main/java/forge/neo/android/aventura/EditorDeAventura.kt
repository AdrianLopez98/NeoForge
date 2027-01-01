package forge.neo.android.aventura

import forge.neo.android.ui.tr
import android.util.Log
import forge.adventure.util.Current
import forge.game.GameType
import forge.neo.adventure.AccesoAventura
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.NeoThreads

/**
 * EL MAZO DEL PERSONAJE, EN NUESTRO EDITOR.  Fase 5 de las notas de diseño.
 *
 * Aqui no hay ni una pantalla nueva: es **el mismo `DeckEditorScreen`** de los
 * formatos del menu, del Quest y del limitado.  Lo unico que cambia es el
 * `DeckContext`, que es quien decide de donde sale el catalogo y cuantas copias
 * caben - y ese ya existe en el escritorio como `AdventureDeckContext`, con su
 * coleccion, su tope de copias, sus artes y las basicas ilimitadas.
 *
 * **No se copia: se referencia** (regla 2.2), a traves de [AccesoAventura], que
 * es lo unico que hace falta escribir porque aquella clase es de paquete.  Entra
 * tal cual porque no toca JavaFX; lo unico de plataforma que usa es
 * `Gdx.app.postRunnable`, y libGDX aqui existe.
 */
object EditorDeAventura {

    private const val TAG = AventuraActivity.TAG

    /**
     * Lo que el editor llama para saber que esta editando.
     *
     * ⚠️ **En el hilo del motor.**  Construir el contexto recorre la coleccion
     * entera del personaje; hacerlo en el hilo que pinta seria un tiron cada vez
     * que se abre el editor.
     */
    fun abrir(onListo: (DeckEditorBridge.Retrato) -> Unit) {
        NeoThreads.onEngine {
            val jugador = Current.player()
            if (jugador == null) {
                Log.w(TAG, "editor sin personaje: no hay aventura abierta")
                return@onEngine
            }
            registroAlDia()
            val contexto = AccesoAventura.contextoDe(jugador)
            val mazo = AccesoAventura.mazoDe(contexto)
            Log.i(TAG, "editor de la Aventura: mazo '" + (mazo?.name ?: "?") +
                "', " + contexto.pool().size + " cartas distintas en la coleccion")

            // GameType.Adventure y no Commander: es el tipo con el que el propio
            // DuelScene monta la partida, asi que la legalidad que comprueba el
            // editor es la misma que le exigira el combate.
            DeckEditorBridge.abrirConContexto(contexto, GameType.Adventure, mazo, tr("Mazo"), onListo)
        }
    }

    /**
     * Lo que acabas de conseguir, ya apuntado (decision 238): el registro mira
     * cada 3 s, y la carta que compras y vas a buscar enseguida tiene que salir
     * la primera.  Como en el escritorio (`NeoDeckBridge`), en el hilo de
     * libGDX - pero sin quedarse esperando: si libGDX no contesta en medio
     * segundo, el editor se abre igual y la carta entra en el siguiente repaso.
     */
    private fun registroAlDia() {
        val app = com.badlogic.gdx.Gdx.app ?: return
        val hecho = java.util.concurrent.CountDownLatch(1)
        app.postRunnable {
            try {
                AccesoAventura.registroAlDia()
            } finally {
                hecho.countDown()
            }
        }
        if (!hecho.await(500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            Log.i(TAG, "registro de cartas: libGDX no contesta, se abre el editor igual")
        }
    }
}
