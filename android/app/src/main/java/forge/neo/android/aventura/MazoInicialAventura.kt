package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.Gdx
import forge.adventure.util.AdventureModes
import forge.adventure.world.WorldSave
import forge.card.ColorSet
import forge.deck.DeckSection
import forge.item.PaperCard
import forge.model.FModel
import forge.neo.adventure.AccesoAventura
import forge.neo.android.engine.NeoThreads

/**
 * EL MAZO DE SALIDA DE UNA AVENTURA NUEVA EN COMMANDER.  Fase 7 de las notas de diseño.
 *
 * El Adventure de Forge da en ese modo **un mazo fijo por color**, asi que
 * empezar tres partidas en negro era jugar tres veces con las mismas 99 cartas.
 * En su lugar se ofrecen **tres comandantes** de los mas jugados de ese color y
 * se genera el mazo alrededor del elegido.
 *
 * **La logica no se escribe aqui**: es la del escritorio (`StarterDeck`), con
 * sus cinco listas de EDHREC dentro del jar, el generador de mazos del motor, el
 * bracket 2 y las 39 tierras.  Se llega a ella por [AccesoAventura] porque es de
 * paquete.  Lo unico que cambia en Android es **como se ensenyan** los tres
 * comandantes: alli es JavaFX, aqui es Compose.
 *
 * ## Como se engancha sin tocar Forge
 *
 * `WorldSave.generateNewWorld` emite la senal publica `onLoad` justo despues de
 * crear el personaje.  Esa misma senal sale al **cargar** una partida, asi que
 * se mira de donde viene ([AccesoAventura.vieneDeMundoNuevo], que lee la pila de
 * llamadas): una partida guardada no se toca nunca.
 *
 * Y si algo falla, **se queda el mazo fijo**, que ya esta puesto: una aventura
 * nueva sin mazo no se puede jugar.
 */
object MazoInicialAventura {

    private const val TAG = AventuraActivity.TAG

    /** Lo que hay que elegir ahora mismo, o null. */
    data class Eleccion(
        val color: ColorSet,
        val comandantes: List<PaperCard>,
    )

    @Volatile
    private var activity: AventuraActivity? = null

    fun armar(a: AventuraActivity) {
        if (!runCatching { forge.neo.NeoSettings.adventureStarter() }.getOrDefault(true)) {
            Log.i(TAG, "mazo de salida: apagado en Ajustes; se queda el fijo de Forge")
            return
        }
        activity = a
        val hilo = Thread({
            // Se espera a que el Adventure exista para poder registrarse en su
            // senal.  No hay prisa: la senal no llega hasta que alguien crea un
            // mundo, que es mucho despues.
            val t0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - t0 < 180_000) {
                val listo = runCatching { Gdx.app != null && FModel.getMagicDb() != null }
                    .getOrDefault(false)
                if (listo) {
                    Gdx.app.postRunnable { registrar() }
                    return@Thread
                }
                Thread.sleep(500)
            }
            Log.w(TAG, "mazo de salida: el Adventure no arranco a tiempo")
        }, "neo-aventura-mazo-inicial")
        hilo.isDaemon = true
        hilo.start()
    }

    fun desarmar() {
        activity = null
    }

    private fun registrar() {
        runCatching {
            WorldSave.getCurrentSave().onLoad { alCrearElMundo() }
            Log.i(TAG, "mazo de salida: enganchado a la creacion de mundos")
        }.onFailure { Log.w(TAG, "mazo de salida: no se pudo enganchar: " + it) }
    }

    /**
     * ⚠️ Corre **dentro** de `generateNewWorld`, en el hilo de libGDX, y tiene
     * que volver enseguida: el mundo todavia se esta creando.
     */
    private fun alCrearElMundo() {
        runCatching {
            if (!AccesoAventura.vieneDeMundoNuevo()) return
            val jugador = WorldSave.getCurrentSave().player ?: return
            if (jugador.adventureMode != AdventureModes.Commander) return

            val fijo = jugador.selectedDeck
            val comandante = fijo?.get(DeckSection.Commander)?.takeIf { !it.isEmpty }?.get(0)
            if (comandante == null) {
                Log.i(TAG, "mazo de salida: el mazo fijo no trae comandante; se queda")
                return
            }
            // El color lo sigue eligiendo el Adventure en SU pantalla: aqui solo
            // se lee del comandante que ya ha puesto.
            val color = comandante.rules.colorIdentity
            val opciones = AccesoAventura.comandantesDeSalida(color)
            if (opciones.isEmpty()) {
                Log.i(TAG, "mazo de salida: ningun comandante de " + color + "; se queda el fijo")
                return
            }
            Log.i(TAG, "mazo de salida: " + opciones.size + " comandantes de " + color)
            // Al frame siguiente: la pantalla de nueva partida todavia esta
            // terminando lo suyo.
            Gdx.app.postRunnable { preguntar(Eleccion(color, opciones)) }
        }.onFailure {
            // Nunca tumbar la creacion de la partida por esto.
            Log.w(TAG, "mazo de salida: no se ha podido ofrecer, se queda el fijo: " + it)
        }
    }

    /**
     * SOLO AUTOPRUEBA (`--es neo.aventura.autoprueba comandante`): la misma
     * pantalla, con los comandantes de verdad de ese color, pero **sin tocar
     * ninguna partida**: elegir solo lo apunta en el registro y la cierra.  Sirve
     * para mirar la eleccion (y su ampliada) sin crear un mundo a mano.
     */
    internal fun probarEleccion(a: AventuraActivity, color: ColorSet) {
        val opciones = AccesoAventura.comandantesDeSalida(color)
        if (opciones.isEmpty()) {
            Log.w(TAG, "AUTOPRUEBA comandante: ninguno de " + color)
            return
        }
        val delAdventure = RutaGuiBase.tomarElRelevo(
            forge.localinstance.properties.ForgeConstants.ASSETS_DIR, Thread.currentThread())
        a.mostrarEleccionDeComandante(Eleccion(color, opciones)) { elegido ->
            Log.w(TAG, "AUTOPRUEBA comandante: elegido " + elegido.name + " (no se toca la partida)")
            Gdx.app.postRunnable { RutaGuiBase.devolverElRelevo(delAdventure) }
            NeoThreads.runLater { a.ocultarEncima() }
        }
    }

    private fun preguntar(eleccion: Eleccion) {
        val a = activity ?: return
        // EL RELEVO DE PLATAFORMA, como el duelo y el editor (decision 212).
        // Sin el, las tres cartas salian SIN ARTE: la descarga la pide
        // `CardImages` con `GuiBase.getInterface().imageFetcher.fetchImage`, que
        // exige estar en el hilo de interfaz de la plataforma puesta - y la
        // puesta era la del Adventure, cuyo hilo de interfaz es el de libGDX.
        // `fetchImage` lanzaba, el fallo se tragaba y la carta se rendia.  Esto
        // corre en el hilo de libGDX (postRunnable), que es el que hay que dar.
        val delAdventure = RutaGuiBase.tomarElRelevo(
            forge.localinstance.properties.ForgeConstants.ASSETS_DIR, Thread.currentThread())
        a.mostrarEleccionDeComandante(eleccion) { elegido ->
            NeoThreads.onEngine {
                val mazo = runCatching {
                    // Con la identidad del elegido: con "todos los colores" puede
                    // no ser la del Adventure (decision 604).
                    AccesoAventura.mazoDeSalida(elegido, elegido.rules.colorIdentity)
                }.getOrNull()
                if (mazo == null) {
                    Log.w(TAG, "mazo de salida: no ha salido mazo para " + elegido.name +
                        "; se queda el fijo")
                }
                // La plataforma vuelve al Adventure en SU hilo, antes de tocar
                // al personaje: lo que venga despues es suyo otra vez.
                Gdx.app.postRunnable {
                    RutaGuiBase.devolverElRelevo(delAdventure)
                    if (mazo != null) {
                        runCatching {
                            AccesoAventura.ponerMazoDeSalida(
                                WorldSave.getCurrentSave().player, mazo)
                            Log.i(TAG, "mazo de salida: " + elegido.name + " con " +
                                mazo.main.countAll() + " cartas")
                        }.onFailure { Log.w(TAG, "mazo de salida: no se pudo aplicar: " + it) }
                    }
                }
                NeoThreads.runLater { a.ocultarEncima() }
            }
        }
    }
}
