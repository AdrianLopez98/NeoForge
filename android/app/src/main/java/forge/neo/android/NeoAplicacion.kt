package forge.neo.android

import android.app.Application

/**
 * LO PRIMERO QUE CORRE EN CUALQUIER PROCESO DE LA APP (decision 312).
 *
 * Existe por una sola cosa: que los textos tengan idioma **antes** de que se
 * pinte nada, entre por donde entre Android.  La interfaz se escribe en
 * castellano y se traduce con tablas (`Traduccion`): si nadie dice el idioma, la
 * tabla esta vacia y TODO sale en castellano.  Hasta hoy lo decia cada actividad
 * en su `onCreate`, y eso deja fuera cualquier camino que no pase por ellas en el
 * orden previsto - Android puede matar la app en segundo plano (unas Meta Quest
 * lo hacen al quitarse el visor) y rehacerla directamente en la pantalla de
 * arriba.  Discord, 11-10-2026, con el dispositivo en ingles: *"Randomly the text
 * in game will switch to spanish ... sometimes it's a single field and others
 * it's the whole screen"*.
 *
 * Las actividades siguen llamando a `iniciar`: no estorba, y si el motor ya dijo
 * el idioma elegido, solo se asegura la tabla.
 */
class NeoAplicacion : Application() {
    override fun onCreate() {
        super.onCreate()
        forge.neo.android.ui.Traduccion.iniciar(this)
        // La partida en primer plano y el perdon si Android la corta (decision 757).
        forge.neo.android.engine.PartidaEnCurso.iniciar(this)
        // De donde se leen los dibujos de los efectos (decision 844).  Todavia no lee nada.
        forge.neo.android.ui.Piezas.iniciar(this)
        // Android avisa cuando vuelve la conexion (decision 852).  No pregunta nada.
        forge.neo.android.engine.VueltaDeLaRed.iniciar(this)
        // El estado que pinta la interfaz nace aqui, en el hilo principal (decision 805).
        EstadosDeCompose.crear()
    }

    /**
     * Android pide memoria en serio, o la app lleva un rato en segundo plano.  Los avisos
     * suaves, no: llegan JUGANDO, son de 2 a 5 MB, y soltarlos era volver a leer los
     * dibujos en mitad de un efecto.
     */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_BACKGROUND) forge.neo.android.ui.Piezas.soltar()
    }
}

/**
 * LOS OBJETOS CON ESTADO DE COMPOSE NACEN AL ABRIR LA APP (decision 805).
 *
 * Un `object` de Kotlin se crea la primera vez que alguien lo toca, y sus
 * `mutableStateOf` nacen en ese momento y en ese hilo.  Compose pinta con una
 * foto del estado tomada al empezar: si el objeto nace DESPUES, en otro hilo, y
 * la pantalla que se esta pintando lo lee, no existe en la foto y lanza
 * `IllegalStateException: Reading a state that was created after the snapshot
 * was taken`.  En el hilo principal, o sea que se cierra la app entera.
 *
 * Discord, 17-12-2026 (1.0.72): tocar la primera leccion del tutorial recien
 * instalado cerraba el juego.  `TutorialFlow.jugar` cambia a la mesa y arranca
 * la partida a la vez; la mesa lee `Tutorial.paso` y el hilo del motor era quien
 * creaba `Tutorial`.  Solo la primera leccion de cada arranque, y solo si
 * coinciden: por eso no se habia visto.
 *
 * Aqui solo van los que no tocan el motor al nacer (se crean antes de que
 * exista).  Los demas - `CardImages`, `DeckEditorBridge`, `OnlineBridge`,
 * `RogueBridge` - los crea siempre la interfaz.
 */
internal object EstadosDeCompose {
    fun crear() {
        // Nombrarlos es crearlos.
        val todos = listOf<Any>(
            forge.neo.android.engine.Tutorial,
            forge.neo.android.engine.MatchHub,
            forge.neo.android.engine.Repeticiones,
            forge.neo.android.engine.RegistroDeFallos,
            forge.neo.android.ui.AbanicoDePila,
            forge.neo.android.ui.Arrastre,
            forge.neo.android.ui.CartaEnLaMano,
            forge.neo.android.ui.Destellos,
            forge.neo.android.ui.Fantasmas,
            forge.neo.android.ui.Golpes,
            forge.neo.android.ui.Sacudidas,
            forge.neo.android.ui.DisposicionForge,
            forge.neo.android.ui.EnganchesEnVuelo,
            forge.neo.android.ui.EntradasEnVuelo,
            forge.neo.android.ui.EntradaComandante,
            forge.neo.android.ui.GolpeDeHechizo,
            forge.neo.android.ui.IconosDeNodo,
            forge.neo.android.ui.FilasDesplazables,
            forge.neo.android.ui.FoilReloj,
            forge.neo.android.ui.OrdenDeMano,
            forge.neo.android.ui.Zoom,
        )
        android.util.Log.i("NeoForge", "estados de Compose creados: " + todos.size)
    }
}
