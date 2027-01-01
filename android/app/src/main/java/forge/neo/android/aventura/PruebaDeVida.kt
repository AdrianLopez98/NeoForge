package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.glutils.ShapeRenderer

/**
 * LA PRUEBA DE VIDA DE LIBGDX.  Fase 1 de las notas de diseño.
 *
 * No dibuja nada del juego a proposito: **contesta la unica pregunta que no se
 * puede contestar leyendo codigo** - si libGDX y Compose pueden convivir en
 * este proceso sin dejar el motor tocado.  Por eso no toca ni una clase de
 * `forge.*`: si esto falla, el fallo es de libGDX y de nadie mas.
 *
 * Lo que hay que ver en pantalla, y cada cosa prueba una distinta:
 *
 * - **Fondo de color**: hay contexto de OpenGL y se esta pintando.
 * - **Una barra que se mueve**: el bucle de render corre de verdad, no es un
 *   fotograma suelto.  Un fotograma congelado se ve igual que una pantalla
 *   pintada bien, y es justo el sintoma de que el hilo de render esta parado.
 * - **Los cuadros de las esquinas**: el tamanyo de la superficie es el de la
 *   pantalla y no hay recorte raro.
 *
 * Se sale tocando la pantalla, que ademas prueba que la entrada llega.
 *
 * ⚠️ Todo lo de aqui corre en el **hilo de render de libGDX**, que no es
 * ninguno de los tres de `NeoThreads`.  Tocar OpenGL desde otro hilo no da un
 * error bonito: tumba la aplicacion (las notas de diseño, seccion 5 punto 3).
 */
class PruebaDeVida(private val alSalir: () -> Unit) : ApplicationAdapter() {

    private var formas: ShapeRenderer? = null
    private var t = 0f
    private var fotogramas = 0
    private var segundo = 0f

    override fun create() {
        Log.i(TAG, "create(): GL " + Gdx.gl.glGetString(GL20.GL_VERSION) +
            " | " + Gdx.gl.glGetString(GL20.GL_RENDERER) +
            " | pantalla " + Gdx.graphics.width + "x" + Gdx.graphics.height +
            " | hilo " + Thread.currentThread().name)
        formas = ShapeRenderer()
    }

    override fun render() {
        val g = formas ?: return
        val an = Gdx.graphics.width.toFloat()
        val al = Gdx.graphics.height.toFloat()
        val dt = Gdx.graphics.deltaTime
        t += dt

        // Cuenta de fotogramas por segundo, al registro.  Si esto deja de
        // subir, el hilo de render esta parado aunque la pantalla se vea.
        fotogramas++
        segundo += dt
        if (segundo >= 1f) {
            Log.i(TAG, "vivo: " + fotogramas + " fps")
            fotogramas = 0
            segundo = 0f
        }

        Gdx.gl.glClearColor(0.07f, 0.09f, 0.11f, 1f)   // el mismo fondo de NeoTheme
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)

        g.begin(ShapeRenderer.ShapeType.Filled)
        // Las cuatro esquinas: si falta alguna, la superficie no es la pantalla.
        val lado = minOf(an, al) * 0.08f
        g.setColor(0.25f, 0.60f, 0.35f, 1f)
        g.rect(0f, 0f, lado, lado)
        g.rect(an - lado, 0f, lado, lado)
        g.rect(0f, al - lado, lado, lado)
        g.rect(an - lado, al - lado, lado, lado)

        // La barra que se mueve: ida y vuelta, 3 segundos por pasada.
        val avance = (t / 3f) % 2f
        val x = if (avance <= 1f) avance else 2f - avance
        g.setColor(0.95f, 0.75f, 0.20f, 1f)
        g.rect(x * (an - lado * 2f), al / 2f - lado / 2f, lado * 2f, lado)
        g.end()

        if (Gdx.input.justTouched()) {
            Log.i(TAG, "toque: se sale de la prueba de vida")
            alSalir()
        }
    }

    override fun resize(width: Int, height: Int) {
        Log.i(TAG, "resize(): " + width + "x" + height)
        formas?.projectionMatrix?.setToOrtho2D(0f, 0f, width.toFloat(), height.toFloat())
    }

    override fun pause() {
        Log.i(TAG, "pause()")
    }

    override fun resume() {
        Log.i(TAG, "resume()")
    }

    override fun dispose() {
        Log.i(TAG, "dispose()")
        formas?.dispose()
        formas = null
    }

    private companion object {
        const val TAG = "NeoAventura"
    }
}
