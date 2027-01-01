package forge.neo.android.engine

import forge.neo.android.ui.tr
import forge.deck.Deck
import forge.deck.DeckImportController
import forge.deck.DeckRecognizer
import forge.deck.DeckSection
import forge.deck.DeckUrlLoader
import forge.neo.deck.DeckImporter
import forge.neo.deck.HeadlessWidgets
import forge.neo.match.NeoFormat
import java.io.IOException
import java.util.Locale

/**
 * IMPORTAR UN MAZO: PEGADO O POR ENLACE, PARA CUALQUIER FORMATO.
 *
 * Las piezas de verdad ya las trae el motor, sin tocar nada (regla 2.2 del
 * las notas de diseño):
 *
 * - [DeckImporter] (en `forge.neo.deck`, ya headless) reconoce una decklist
 *   pegada - Moxfield, Archidekt, Arena - y sabe encontrar el comandante aunque
 *   venga sin etiqueta o disfrazado de banquillo.  Fija `GameType.Commander`
 *   por dentro sin dejar cambiarlo, asi que solo sirve para formatos CON
 *   comandante (ver [parsearDecklist]).
 * - [DeckUrlLoader] (en `forge.deck`, tambien sin JavaFX: solo
 *   `HttpURLConnection` y un parser de JSON de andar por casa) baja la
 *   decklist de Moxfield, Archidekt, TappedOut o MTGGoldfish y la deja igual
 *   de reconocida, para cualquier formato.
 *
 * Aqui solo se decide POR CUAL de los dos caminos entra el texto, y se guarda
 * el resultado en la carpeta de `formato` (`NeoFormat.storage()`).
 */
object DeckImportBridge {

    sealed interface Resultado {
        /** @param desconocidas lineas que no se han reconocido, para enseñarlas */
        data class Ok(
            val mazos: List<DeckLoader.DeckBrief>,
            val clave: String,
            val desconocidas: List<String>,
            /**
             * Las cartas que entran pero no valen en el formato - prohibidas,
             * fuera de la identidad, copias de mas - con su motivo (decision
             * 614, Discord 03-11-2026: *"the import doesn't give you any
             * feedback ... i just knew that because the deck didn't appear"*).
             * El mazo se guarda igual: se arregla en el editor.
             */
            val ilegales: List<String> = emptyList(),
        ) : Resultado

        data class Error(val mensaje: String) : Resultado
    }

    private val DOMINIOS_SOPORTADOS = listOf(
        "moxfield.com", "archidekt.com", "tappedout.net", "mtggoldfish.com",
    )

    /**
     * @param entrada un enlace o una decklist pegada entera
     * @param nombre con que nombre guardarlo; en blanco = se usa el que traiga
     *   el propio mazo (el de la web, o "Mazo importado" si no hay ninguno)
     */
    fun importar(entrada: String, nombre: String, formato: NeoFormat, onListo: (Resultado) -> Unit) {
        val texto = entrada.trim()
        if (texto.isBlank()) {
            onListo(Resultado.Error(tr("Pega una decklist o un enlace de Moxfield, Archidekt, TappedOut o MTGGoldfish.")))
            return
        }
        NeoThreads.onEngine {
            val resultado = try {
                if (pareceUrl(texto)) importarDeUrl(texto, nombre, formato) else importarDeTexto(texto, nombre, formato)
            } catch (e: IOException) {
                Resultado.Error(explicarFallo(texto, e.message) ?: tr("No se ha podido leer ese enlace."))
            } catch (e: RuntimeException) {
                Resultado.Error(tr("No se ha podido importar el mazo: {0}", e.message))
            }
            NeoThreads.runLater { onListo(resultado) }
        }
    }

    /**
     * UN .DCK DE FORGE, o una lista en un fichero de texto (decision 902).  Lo
     * lee la misma clase que el escritorio ([forge.neo.deck.DeckImportNew.readFile]),
     * que necesita un fichero de verdad: el que elige el sistema llega como un
     * flujo, asi que se copia a la cache y se borra al acabar.
     */
    fun importarFichero(
        contexto: android.content.Context, uri: android.net.Uri, nombre: String, formato: NeoFormat,
        onListo: (Resultado) -> Unit,
    ) {
        NeoThreads.onEngine {
            val carpeta = java.io.File(contexto.cacheDir, "importar")
            val resultado = try {
                carpeta.mkdirs()
                val copia = java.io.File(carpeta, nombreDe(contexto, uri))
                val entrada = contexto.contentResolver.openInputStream(uri) ?: throw IOException(uri.toString())
                // Con tope: el selector ensenya todos los ficheros, y un video
                // elegido por error no puede llenar la memoria.
                entrada.use { e ->
                    val datos = java.io.ByteArrayOutputStream()
                    val trozo = ByteArray(8192)
                    while (true) {
                        val n = e.read(trozo)
                        if (n < 0) break
                        datos.write(trozo, 0, n)
                        if (datos.size() > TOPE_DE_FICHERO) throw IOException("> 1 MB")
                    }
                    copia.writeBytes(datos.toByteArray())
                }
                guardarDeFichero(copia, nombre, formato)
            } catch (e: IOException) {
                Resultado.Error(tr("No se ha podido importar el mazo: {0}", e.message))
            } catch (e: RuntimeException) {
                Resultado.Error(tr("No se ha podido importar el mazo: {0}", e.message))
            } finally {
                carpeta.deleteRecursively()
            }
            NeoThreads.runLater { onListo(resultado) }
        }
    }

    private fun guardarDeFichero(fichero: java.io.File, nombre: String, formato: NeoFormat): Resultado {
        val leido = forge.neo.deck.DeckImportNew.readFile(fichero)
        val deck = leido.deck()
        if (deck == null || deck.isEmpty) {
            return Resultado.Error(tr("No se ha reconocido ninguna carta en ese texto."))
        }
        if (formato.isCommanderStyle() && !deck.has(DeckSection.Commander)) {
            return Resultado.Error(tr("Ese mazo no tiene comandante ({0}): {1} lo necesita.", deck.name, formato.label))
        }
        deck.name = nombreLibre(nombre.trim().ifBlank { deck.name }, formato)
        formato.storage().add(deck)
        return guardarYRecargar(deck, formato, leido.unknown())
    }

    /** Un mazo de una coleccion de internet (decision 903): el .dck ya leido, por el mismo camino. */
    fun importarDck(contexto: android.content.Context, texto: String, formato: NeoFormat,
        onListo: (Resultado) -> Unit) {
        NeoThreads.onEngine {
            val copia = java.io.File(contexto.cacheDir, "internet.dck")
            val resultado = try {
                copia.writeText(texto)
                guardarDeFichero(copia, "", formato)
            } catch (e: IOException) {
                Resultado.Error(tr("No se ha podido importar el mazo: {0}", e.message))
            } catch (e: RuntimeException) {
                Resultado.Error(tr("No se ha podido importar el mazo: {0}", e.message))
            } finally {
                copia.delete()
            }
            NeoThreads.runLater { onListo(resultado) }
        }
    }

    private const val TOPE_DE_FICHERO = 1024 * 1024

    /** El nombre del fichero, sin carpetas: de ahi sale el del mazo si no trae uno. */
    private fun nombreDe(contexto: android.content.Context, uri: android.net.Uri): String {
        val visto = runCatching {
            contexto.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        return visto?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: "mazo.dck"
    }

    /**
     * El "HTTP 404" de Forge, dicho de forma que se sepa que hacer (decision
     * 176): privado, bloqueado (TappedOut y su Cloudflare) o demasiadas
     * peticiones.  La clasificacion es la del escritorio
     * ([forge.neo.deck.DeckUrlFailure]); si no es ninguna, el mensaje tal cual.
     */
    internal fun explicarFallo(url: String, mensaje: String?): String? {
        val web = forge.neo.deck.DeckUrlFailure.site(url)
        return when (forge.neo.deck.DeckUrlFailure.classify(mensaje)) {
            forge.neo.deck.DeckUrlFailure.Kind.NOT_FOUND -> tr(
                "{0} no encuentra ese mazo. Suele ser porque es privado: ponlo p\u00fablico o sin listar en {0}, o copia la lista y p\u00e9gala aqu\u00ed.", web)
            forge.neo.deck.DeckUrlFailure.Kind.BLOCKED -> tr(
                "{0} no deja que un programa se baje el mazo. \u00c1brelo en el navegador, exporta la lista como texto y p\u00e9gala aqu\u00ed.", web)
            forge.neo.deck.DeckUrlFailure.Kind.TOO_MANY -> tr(
                "{0} est\u00e1 recibiendo demasiadas peticiones. Espera un minuto y vuelve a probar.", web)
            else -> mensaje
        }
    }

    /** Tambien la usa [DeckEditorBridge]: pegar una URL dentro del editor es el mismo truco. */
    internal fun pareceUrl(texto: String): Boolean {
        // Una decklist pegada tiene VARIAS lineas casi siempre (cantidad +
        // nombre, una carta por linea); un enlace es una sola.  Con eso de
        // sobra para no confundir "1 Sol Ring" con una URL.
        if (texto.contains('\n')) return false
        val t = texto.lowercase(Locale.ROOT)
        if (t.startsWith("http://") || t.startsWith("https://")) return true
        return DOMINIOS_SOPORTADOS.any { t.contains(it) }
    }

    private fun importarDeUrl(url: String, nombreDeseado: String, formato: NeoFormat): Resultado {
        // NeoDeckUrlLoader: DeckUrlLoader, y si una impresion rara (los World
        // Championship, WC03...) lo tumba, otra vez sin esa impresion.
        val traido = forge.deck.NeoDeckUrlLoader.loadAll(url)
        val deck = traido.deck()
            ?: return Resultado.Error(tr("Ese enlace no trae ning\u00fan mazo."))
        if (formato.isCommanderStyle() && !deck.has(DeckSection.Commander)) {
            return Resultado.Error(
                tr("Ese mazo no tiene comandante ({0}): {1} lo necesita.", deck.name, formato.label)
            )
        }
        val base = nombreDeseado.trim().ifBlank { deck.name.ifBlank { tr("Mazo de internet") } }
        deck.name = nombreLibre(base, formato)
        // De donde salio, para "Actualizar desde el enlace" (decision 589).
        forge.neo.deck.DeckSource.set(deck, url)
        formato.storage().add(deck)
        // Los dibujos propios que traiga, si los trae (decision 860).
        forge.neo.android.ui.DibujosDelMazo.ofrecer(traido.art(), deck)
        return guardarYRecargar(deck, formato, traido.unknown())
    }

    private fun importarDeTexto(texto: String, nombreDeseado: String, formato: NeoFormat): Resultado {
        val base = nombreDeseado.trim().ifBlank { tr("Mazo importado") }
        val resultado = parsearDecklist(texto, nombreLibre(base, formato), formato)
        val deck: Deck = resultado.deck
            ?: return Resultado.Error(tr("No se ha reconocido ninguna carta en ese texto."))
        if (deck.main.countAll() == 0 && !deck.has(DeckSection.Commander)) {
            return Resultado.Error(tr("No se ha reconocido ninguna carta en ese texto."))
        }
        formato.storage().add(deck)
        return guardarYRecargar(deck, formato, resultado.problemas)
    }

    private fun guardarYRecargar(deck: Deck, formato: NeoFormat, desconocidas: List<String>): Resultado {
        val mazos = DeckLoader.cargarMazosAhora(formato)
        val clave = DeckLoader.Origen.MIO.name + "/" + deck.name
        // Las mismas cuentas que el editor (`DeckEditor.illegalCards`), con el
        // mismo motivo que ensenya alli.  Si fallan, se importa sin la lista.
        val ilegales = runCatching {
            val ed = forge.neo.deck.DeckEditor(formato, deck)
            ed.illegalCards().map { c ->
                val motivo = ed.rejectionReason(c)
                if (motivo == null) c.name else c.name + " - " + motivo
            }
        }.getOrDefault(emptyList())
        return Resultado.Ok(mazos, clave, desconocidas, ilegales)
    }

    /** Un nombre libre en la carpeta de `formato`, anyadiendo "(2)", "(3)"... si hace falta. */
    internal fun nombreLibre(base: String, formato: NeoFormat): String {
        val storage = formato.storage()
        if (!storage.contains(base)) return base
        var n = 2
        while (storage.contains(base + " (" + n + ")")) n++
        return base + " (" + n + ")"
    }
}

/** Lo que hace falta de [DeckImporter.Result], sin depender de su constructor package-private. */
internal data class ResultadoDeParseo(val deck: Deck?, val problemas: List<String>)

/**
 * Convierte un texto pegado en un [Deck], respetando las reglas del FORMATO -
 * no siempre Commander.  [DeckImporter.importCommander] es el atajo que ya usa
 * el escritorio, pero fija `GameType.Commander` por dentro sin dejar
 * cambiarlo: vale para Commander y Brawl (los dos tienen comandante, y la
 * unica imprecision - un mazo de Brawl con una carta prohibida en Commander
 * pero no en Brawl, o al reves - es un caso raro documentado en las trampas conocidas).
 *
 * Para un formato SIN comandante hace falta la pieza de verdad de debajo,
 * `DeckImportController`, con el `GameType` que toca - es la MISMA clase que
 * usa `DeckImporter` por dentro (compartida, `forge-gui`), solo que aqui se
 * llama directamente en vez de a traves del atajo de Commander.  Ninguna
 * regla de reconocimiento se reescribe: `HeadlessWidgets` (tambien del
 * escritorio, `forge.neo.deck`) ya trae los widgets sin pantalla que pide.
 */
internal fun parsearDecklist(texto: String, nombre: String, formato: NeoFormat): ResultadoDeParseo =
    parsearDecklist(texto, nombre, formato.deckFormat(), formato.gameType)

/**
 * Igual, pero para cualquier `DeckContext` y no solo para un `NeoFormat`.
 *
 * Hace falta desde que la AVENTURA tiene su propio contexto de mazos
 * (`QuestDeckContext`: catalogo = tu coleccion, cajon = los mazos de la
 * aventura).  Ahi no hay `NeoFormat` que valga - el formato es "Quest", con sus
 * reglas de construccion y ademas las de Commander si la aventura lo es - pero
 * las DOS cosas que este parseo necesita salen igual del contexto: sus reglas
 * de construccion (`DeckFormat`) y con que `GameType` reconocer las secciones.
 */
internal fun parsearDecklist(
    texto: String,
    nombre: String,
    reglas: forge.deck.DeckFormat,
    gameType: forge.game.GameType,
): ResultadoDeParseo {
    if (reglas.hasCommander()) {
        val r = DeckImporter.importCommander(texto, nombre)
        return ResultadoDeParseo(r.deck, r.problems)
    }

    val controller = DeckImportController(
        HeadlessWidgets.CheckBox(false),
        HeadlessWidgets.ComboBox<String>(),
        HeadlessWidgets.ComboBox<Int>(),
        false,
    )
    controller.setGameFormat(gameType)
    // SIN esto, `DeckSection.Commander.validate()` acepta de cualquier manera
    // un instant o un sorcery sueltos - vale como "hechizo de firma" en
    // Oathbreaker, y esa regla no distingue formato - asi que una carta como
    // Shock o Cancel, sin seccion explicita en el texto pegado, se colaba en
    // [Commander] en vez de en [Main] incluso en Estandar. Con la lista de
    // secciones puesta, el recognizer sabe que aqui Commander no es una
    // seccion valida y las deja en Main, que es donde tenian que caer.
    controller.setAllowedSections(ArrayList(reglas.primaryDeckSections))
    // Lo prohibido y restringido, DENTRO, como en DeckImporter (decision 586):
    // si no, accept() lo tira sin decirlo. La legalidad la marca el editor.
    controller.importBannedAndRestrictedCards(true)
    val tokens = controller.parseInput(texto)

    val problemas = ArrayList<String>()
    for (t in tokens) {
        if (t.type == DeckRecognizer.TokenType.UNKNOWN_CARD || t.type == DeckRecognizer.TokenType.UNSUPPORTED_CARD) {
            problemas.add(t.text)
        }
    }
    // Una carta que existe con una edicion que Forge no tiene ("Comet Storm
    // [P10]", decision 591): otra pasada sin esa edicion, como DeckImporter.
    if (problemas.isNotEmpty()) {
        val otraVez = DeckImporter.withoutUnknownPrintings(texto, problemas)
        if (otraVez != null) return parsearDecklist(otraVez, nombre, reglas, gameType)
    }

    val deck = controller.accept(nombre)
    if (deck != null && nombre.isNotBlank()) deck.name = nombre
    return ResultadoDeParseo(deck, problemas)
}
