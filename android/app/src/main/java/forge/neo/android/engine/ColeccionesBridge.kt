package forge.neo.android.engine

import forge.neo.android.ui.tr
import forge.neo.deck.DeckCollections
import forge.neo.match.NeoFormat

/**
 * LAS COLECCIONES DE MAZOS, desde Compose.
 *
 * Pedidas en itch.io el 27-09-2026 para el escritorio ("Mis mazos / Los de
 * Forge" no basta: Estandar de ahora y sets de 2010, sin mezclar).  Todo lo que
 * importa vive en `forge.neo.deck.DeckCollections`, del escritorio, y se llama
 * tal cual (seccion 2.2): cada coleccion es una SUBCARPETA de la del formato,
 * asi que una creada aqui la ve el escritorio y la GUI de Forge, y al reves.
 *
 * Esto solo hace dos cosas: mover las llamadas al hilo del motor (tocan
 * ficheros) y traducir las claves de error del escritorio a textos de [tr].
 *
 * Cada operacion contesta en el hilo de interfaz con un error ya escrito, o
 * null si ha ido bien.  Quien llama recarga la lista con `DeckLoader`.
 */
object ColeccionesBridge {

    fun crear(formato: NeoFormat, nombre: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val n = nombre.trim()
            val problema = DeckCollections.problem(formato, n, null)
            val error = when {
                problema != null -> texto(problema, n)
                !DeckCollections.create(formato, n) -> texto("home.collection.error.disk", n)
                else -> null
            }
            NeoThreads.runLater { onListo(error) }
        }
    }

    fun renombrar(formato: NeoFormat, de: String, a: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val n = a.trim()
            val problema = if (n == de) null else DeckCollections.problem(formato, n, de)
            val error = when {
                n == de -> null
                problema != null -> texto(problema, n)
                !DeckCollections.rename(formato, de, n) -> texto("home.collection.error.disk", n)
                else -> null
            }
            NeoThreads.runLater { onListo(error) }
        }
    }

    /** Borra la coleccion; sus mazos vuelven a "Mis mazos" (no se borra ninguno). */
    fun borrar(formato: NeoFormat, nombre: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val movidos = DeckCollections.delete(formato, nombre)
            val error = if (movidos < 0) texto("home.collection.error.delete", nombre) else null
            NeoThreads.runLater { onListo(error) }
        }
    }

    /**
     * Lleva el mazo de [clave] a [destino] (null = "Mis mazos").  Si no es tuyo
     * (un preconstruido) se COPIA: el original vuelve a salir en cada arranque.
     *
     * @param onListo (error, clave con la que queda el mazo)
     */
    fun mover(formato: NeoFormat, clave: String, destino: String?,
              onListo: (String?, String?) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            if (deck == null) {
                NeoThreads.runLater { onListo(texto("home.collection.error.move", ""), null) }
                return@onEngine
            }
            val desde = DeckLoader.coleccionDeClave(clave)
            val mio = desde != null || clave.startsWith(DeckLoader.Origen.MIO.name + "/")
            val problema = DeckCollections.move(formato, deck, desde, mio, destino)
            val nueva = if (destino != null) DeckLoader.claveEnColeccion(destino, deck.name)
                else DeckLoader.Origen.MIO.name + "/" + deck.name
            NeoThreads.runLater {
                if (problema != null) onListo(texto(problema, deck.name), null)
                else onListo(null, nueva)
            }
        }
    }

    /**
     * Renombrar un mazo tuyo sin abrir el editor (decision 709, Discord
     * 21-11-2026): en su sitio, con `DeckCollections.renameDeck` del jar, el
     * mismo que usa el escritorio (la marca de bracket va con el, y no pisa
     * otro mazo).  `onListo(error, claveNueva)`.
     */
    fun renombrarMazo(formato: NeoFormat, clave: String, nombre: String,
                      onListo: (String?, String?) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val limpio = nombre.trim()
            if (deck == null) {
                NeoThreads.runLater { onListo(tr("No se ha podido renombrar \"{0}\".", limpio), null) }
                return@onEngine
            }
            val en = DeckLoader.coleccionDeClave(clave)
            val problema = DeckCollections.renameDeck(formato, en, deck, limpio)
            val nueva = if (en != null) DeckLoader.claveEnColeccion(en, limpio)
                else DeckLoader.Origen.MIO.name + "/" + limpio
            NeoThreads.runLater {
                when (problema) {
                    null -> onListo(null, nueva)
                    "deck.rename.taken" ->
                        onListo(tr("Ya tienes un mazo que se llama \"{0}\". Elige otro nombre.", limpio), null)
                    else -> onListo(tr("No se ha podido renombrar \"{0}\".", limpio), null)
                }
            }
        }
    }

    /**
     * Duplicar un mazo tuyo en su mismo sitio (decision 711, Discord
     * 22-11-2026), con `DeckCollections.duplicateDeck` del jar, el mismo que el
     * escritorio: lleva su marca de bracket y sus notas, y no pisa otro mazo.
     * `onListo(error, claveNueva)`.
     */
    fun duplicarMazo(formato: NeoFormat, clave: String, nombre: String,
                     onListo: (String?, String?) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val limpio = nombre.trim()
            if (deck == null) {
                NeoThreads.runLater { onListo(tr("No se ha podido duplicar \"{0}\".", limpio), null) }
                return@onEngine
            }
            val en = DeckLoader.coleccionDeClave(clave)
            val problema = DeckCollections.duplicateDeck(formato, en, true, deck, limpio)
            val nueva = if (en != null) DeckLoader.claveEnColeccion(en, limpio)
                else DeckLoader.Origen.MIO.name + "/" + limpio
            NeoThreads.runLater {
                when (problema) {
                    null -> onListo(null, nueva)
                    "deck.rename.taken" ->
                        onListo(tr("Ya tienes un mazo que se llama \"{0}\". Elige otro nombre.", limpio), null)
                    else -> onListo(tr("No se ha podido duplicar \"{0}\".", limpio), null)
                }
            }
        }
    }

    /** El nombre que se ofrece para la copia ("Mazo (2)"), en el hilo de interfaz. */
    fun nombreDeCopia(formato: NeoFormat, clave: String, onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val nombre = if (deck == null) "" else
                DeckCollections.duplicateName(formato, DeckLoader.coleccionDeClave(clave), true, deck)
            NeoThreads.runLater { onListo(nombre) }
        }
    }

    /** Las notas del mazo (decision 711), con sus saltos de linea. */
    fun notasDe(clave: String, onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val texto = forge.neo.deck.DeckNotes.of(DeckLoader.deckDe(clave))
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** Guarda las notas dentro del `.dck`, en su sitio.  `onListo(error)`. */
    fun guardarNotas(formato: NeoFormat, clave: String, texto: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val problema = if (deck == null) "x" else
                DeckCollections.saveNotes(formato, DeckLoader.coleccionDeClave(clave), deck, texto)
            NeoThreads.runLater {
                onListo(if (problema == null) null else tr("No se han podido guardar las notas."))
            }
        }
    }

    /**
     * Las claves de error de `DeckCollections` (son del `NeoText` del
     * escritorio) como textos de [tr], con sus literales a la vista para que
     * `tools/textos.py` los cuente.
     */
    private fun texto(clave: String, nombre: String): String = when (clave) {
        "home.collection.error.empty" -> tr("La colección necesita un nombre.")
        "home.collection.error.chars" ->
            tr("\"{0}\" no vale como nombre: como mucho 32 caracteres, y sin \\ / : * ? \" < > |", nombre)
        "home.collection.error.exists" -> tr("Ya hay una colección que se llama \"{0}\".", nombre)
        "home.collection.error.disk" -> tr("No se ha podido crear la carpeta de \"{0}\".", nombre)
        "home.collection.error.taken" ->
            tr("Ahí ya hay un mazo que se llama \"{0}\". Cámbiale el nombre a uno de los dos antes.", nombre)
        "home.collection.error.delete" ->
            tr("La carpeta de \"{0}\" no se ha podido borrar: dentro queda algo que no es un mazo.", nombre)
        else -> tr("No se ha podido mover \"{0}\".", nombre)
    }
}
