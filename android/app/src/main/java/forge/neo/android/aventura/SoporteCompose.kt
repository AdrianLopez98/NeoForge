package forge.neo.android.aventura

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * LO MINIMO QUE COMPOSE PIDE PARA PINTAR EN UNA ACTIVITY QUE NO ES SUYA.
 *
 * `AventuraActivity` hereda de `AndroidApplication`, que es la `Activity` de
 * libGDX y hereda de `android.app.Activity` **a secas**: no es una
 * `ComponentActivity`.  Y un `ComposeView` no arranca sin tres duenyos en el
 * arbol de vistas - ciclo de vida, estado guardado y almacen de ViewModels -,
 * que es justo lo que `ComponentActivity` pone por ti.
 *
 * Sin ellos el sintoma es seco y despista: al ensenyar la mesa del duelo salta
 * un `IllegalStateException: ViewTreeLifecycleOwner not found`, o sea que el
 * combate no se abre y parece que la Aventura esta rota.
 *
 * Asi que se ponen a mano.  Son cuarenta lineas y evitan la alternativa, que era
 * reescribir `AndroidApplication` - un fichero de Forge de 534 lineas.
 */
class SoporteCompose(
    /** Que hacer cuando nadie de Compose se queda con el boton Atras. */
    private val atrasDelSistema: () -> Unit,
) : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner, OnBackPressedDispatcherOwner {

    private val registro = LifecycleRegistry(this)
    private val almacen = ViewModelStore()
    private val estado = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registro
    override val viewModelStore: ViewModelStore get() = almacen
    override val savedStateRegistry: SavedStateRegistry get() = estado.savedStateRegistry

    /**
     * EL CUARTO DUENYO, y el que se descubrio jugando.
     *
     * La mesa usa `BackHandler` - para cerrar la carta ampliada con Atras -, y
     * `BackHandler` no se conforma con el ciclo de vida: pide un
     * `OnBackPressedDispatcherOwner`.  Sin el, **toda la composicion se cae**
     * con un `IllegalStateException` y lo que se ve es una **pantalla lisa del
     * color del fondo**: ni mesa, ni error, ni pista.  Se lo trago el cazador
     * de fallos y el duelo parecia no existir.
     */
    private val atras = OnBackPressedDispatcher { atrasDelSistema() }

    override val onBackPressedDispatcher: OnBackPressedDispatcher get() = atras

    /** Se llama en `onCreate`, antes de tocar ninguna vista. */
    fun alCrear(savedInstanceState: Bundle?) {
        estado.performRestore(savedInstanceState)
        registro.currentState = Lifecycle.State.CREATED
    }

    fun alGuardar(outState: Bundle) {
        estado.performSave(outState)
    }

    /** Cuelga los CUATRO duenyos de la raiz de la pantalla. */
    fun enlazar(raiz: View) {
        raiz.setViewTreeLifecycleOwner(this)
        raiz.setViewTreeViewModelStoreOwner(this)
        raiz.setViewTreeSavedStateRegistryOwner(this)
        raiz.setViewTreeOnBackPressedDispatcherOwner(this)
    }

    fun alArrancar() {
        registro.currentState = Lifecycle.State.STARTED
    }

    fun alReanudar() {
        registro.currentState = Lifecycle.State.RESUMED
    }

    fun alPausar() {
        registro.currentState = Lifecycle.State.STARTED
    }

    fun alParar() {
        registro.currentState = Lifecycle.State.CREATED
    }

    fun alDestruir() {
        registro.currentState = Lifecycle.State.DESTROYED
        almacen.clear()
    }
}
