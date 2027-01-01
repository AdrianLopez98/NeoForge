package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.Gdx
import forge.neo.android.engine.AndroidGuiBase
import java.util.concurrent.CountDownLatch

/**
 * LA PLATAFORMA MIENTRAS SE JUEGA UN DUELO DEL ADVENTURE.
 *
 * El motor admite **una sola** `IGuiBase`, y durante un duelo del Adventure hay
 * dos interfaces vivas a la vez: nuestra mesa de Compose delante y el mapa de
 * libGDX detras, que **sigue renderizando** y sigue encargando tareas por
 * `FThreads` (cargar una fuente, una textura, refrescar su HUD).
 *
 * Esas tareas tocan OpenGL y **solo pueden correr en el hilo de render**.
 * Mandadas al hilo principal no dan un error bonito: son un crash seco
 * (las notas de diseño, seccion 5 punto 3).  Y al reves, una tarea nuestra en el hilo
 * de render revienta Compose.  Asi que hay que repartir.
 *
 * ## Es una `AndroidGuiBase` DE VERDAD, no un envoltorio
 *
 * El escritorio probo lo contrario y lo pago: su mesa pregunta
 * `instanceof NeoGuiBase` antes de pintar los botones de cada pregunta del
 * motor, y con un proxy la partida se quedaba parada en "play or draw" sin dar
 * ningun error.  Aqui se hereda por lo mismo.
 *
 * ## Como se sabe de quien es una tarea
 *
 * El escritorio lo decide por `CodeSource`: de que jar vino la clase.  **Aqui no
 * sirve**: en un APK todo se funde en `.dex` y comparte origen.
 *
 * Asi que se decide por el **nombre de la clase**, con una regla de seguridad:
 * **por defecto es nuestra**, y solo va al hilo de render lo que se sabe que es
 * de `forge-gui-mobile`.  Equivocarse hacia nuestro lado es, como mucho, una
 * tarea lenta; equivocarse hacia el suyo es un crash.
 *
 * ⚠️ **La lista de abajo esta MEDIDA, no supuesta.**  Sale de comparar las
 * clases del jar de `forge-gui-mobile` con las de `forge-gui`, `forge-core` y
 * `forge-game`: lo que solo esta en el primero es suyo.  Hacia falta medirlo
 * porque `forge.card`, `forge.deck`, `forge.sound` y `forge.util` **existen en
 * los dos lados**, asi que un prefijo suelto se llevaria al hilo de render
 * tareas del motor.
 *
 * La tarea de Gradle `aventuraCheck` vuelve a medirlo y se pone en rojo si esta
 * lista se queda atras.  Sin ella, un Forge nuevo movería una clase de sitio y
 * el sintoma seria un cuelgue en mitad de un duelo, meses despues.
 */
class RutaGuiBase(
    assetsDir: String,
    /** El hilo de render de libGDX, el que tiene el contexto de OpenGL. */
    private val hiloDeRender: Thread,
) : AndroidGuiBase(assetsDir) {

    override fun isGuiThread(): Boolean =
        Thread.currentThread() === hiloDeRender || super.isGuiThread()

    override fun invokeInEdtNow(runnable: Runnable) {
        if (!aLibgdx(runnable, esperar = true)) super.invokeInEdtNow(runnable)
    }

    override fun invokeInEdtLater(runnable: Runnable) {
        if (!aLibgdx(runnable, esperar = false)) super.invokeInEdtLater(runnable)
    }

    override fun invokeInEdtAndWait(proc: Runnable) {
        if (!aLibgdx(proc, esperar = true)) super.invokeInEdtAndWait(proc)
    }

    /** Si la tarea es del Adventure la manda a su hilo y devuelve true. */
    private fun aLibgdx(tarea: Runnable?, esperar: Boolean): Boolean {
        if (tarea == null || !esDeLibgdx(tarea.javaClass.name)) return false

        if (Thread.currentThread() === hiloDeRender) {
            tarea.run()
            return true
        }
        if (!esperar) {
            Gdx.app.postRunnable(tarea)
            return true
        }
        val hecho = CountDownLatch(1)
        Gdx.app.postRunnable {
            try {
                tarea.run()
            } finally {
                hecho.countDown()
            }
        }
        // Sin tope: el hilo de render sigue vivo detras de la mesa a proposito
        // (la Activity no se pausa, la mesa se pinta ENCIMA), asi que una espera
        // aqui se atiende.  Si algun dia el duelo se abriera en otra Activity,
        // esto seria el cuelgue de las notas de diseño 3.2.
        runCatching { hecho.await() }.onFailure { Thread.currentThread().interrupt() }
        return true
    }

    companion object {

        private const val TAG = AventuraActivity.TAG

        /**
         * Paquetes que SOLO existen en forge-gui-mobile.  Medidos, ver arriba.
         */
        private val PAQUETES = listOf(
            "forge.adventure.",
            "forge.animation.",
            "forge.assets.",
            "forge.menu.",
            "forge.screens.",
            "forge.toolbox.",
        )

        /**
         * Clases sueltas de libGDX que viven en paquetes COMPARTIDOS con el
         * motor.  Estas son las que un prefijo no puede distinguir, y las que
         * hacian falta medir.
         */
        private val CLASES = setOf(
            // forge (raiz)
            "forge.Adventure", "forge.CachedCardImage", "forge.Classic", "forge.Forge",
            "forge.FrameRate", "forge.Graphics", "forge.GuiMobile", "forge.OverlayText",
            // forge.card
            "forge.card.CardAvatarImage", "forge.card.CardFaceSymbols", "forge.card.CardFrameScale",
            "forge.card.CardImage",
            "forge.card.CardImageRenderer", "forge.card.CardListPreview", "forge.card.CardRenderer",
            "forge.card.CardSleeveImage", "forge.card.CardZoom", "forge.card.GameEntityPicker",
            // forge.deck
            "forge.deck.AddBasicLandsDialog", "forge.deck.FDeckChooser", "forge.deck.FDeckEditor",
            "forge.deck.FDeckImportDialog", "forge.deck.FDeckStatsScreen", "forge.deck.FDeckStatsView",
            "forge.deck.FDeckViewer", "forge.deck.FSideboardDialog",
            "forge.deck.FVanguardChooser",
            // forge.error
            "forge.error.BugReportDialog",
            // forge.itemmanager
            "forge.itemmanager.CardManager", "forge.itemmanager.DeckManager",
            "forge.itemmanager.ItemManager", "forge.itemmanager.SpellShopManager",
            // forge.sound
            "forge.sound.AudioClip", "forge.sound.AudioMusic", "forge.sound.MusicAudioClip",
            // forge.util
            "forge.util.BlurUtils", "forge.util.CardRendererUtils", "forge.util.GuiPrefBinders",
            "forge.util.LayoutHelper", "forge.util.LibGDXImageFetcher", "forge.util.PhysicsObject",
            "forge.util.ScreenUtil", "forge.util.ShaderUtil", "forge.util.Shaders",
            "forge.util.TextBounds", "forge.util.Utils",
        )

        /**
         * @param nombre el nombre completo de la clase del `Runnable`
         *
         * Una lambda se llama `Loquesea$$ExternalSyntheticLambda3` o
         * `Loquesea$1`, o sea que lleva delante el nombre de **donde se
         * escribio**: por eso el mismo criterio vale para las lambdas, que son
         * la mayoria de lo que llega aqui.
         */
        fun esDeLibgdx(nombre: String): Boolean {
            if (PAQUETES.any { nombre.startsWith(it) }) return true
            // Se corta por el primer '$': lo de detras es la lambda o la clase
            // interna, y lo que identifica el lado es lo de delante.
            val raiz = nombre.substringBefore('$')
            return CLASES.contains(raiz)
        }

        /** Instala esta plataforma y devuelve la que habia. */
        fun tomarElRelevo(assetsDir: String, hiloDeRender: Thread): forge.gui.interfaces.IGuiBase? {
            val anterior = forge.gui.GuiBase.getInterface()
            forge.gui.GuiBase.setInterface(RutaGuiBase(assetsDir, hiloDeRender))
            Log.i(TAG, "relevo de plataforma para el duelo; detras queda " +
                (anterior?.javaClass?.simpleName ?: "nadie"))
            return anterior
        }

        /** Y la devuelve al Adventure. */
        fun devolverElRelevo(anterior: forge.gui.interfaces.IGuiBase?) {
            if (anterior != null) {
                forge.gui.GuiBase.setInterface(anterior)
                Log.i(TAG, "plataforma devuelta al Adventure: " + anterior.javaClass.simpleName)
            }
        }
    }
}
