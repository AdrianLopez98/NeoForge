package forge.neo.android.engine

import android.util.Log
import forge.LobbyPlayer
import forge.neo.look.RivalSetup
import forge.player.GamePlayerUtil
import java.util.Random
import java.util.concurrent.ConcurrentHashMap

/**
 * CADA RIVAL: SU NOMBRE, SU CARA Y SU IA (decision 197).
 *
 * Pedido en Discord el 02-10-2026, para PC y movil a la vez: *"Customize rivals
 * more (profile pic, ai mode pool it can shuffle through, separate ai types for
 * each rival)"*.
 *
 * **Lo que se guarda es lo del PC**: `forge.neo.look.RivalSetup`, en el jar,
 * con las mismas claves de `neo.properties` (`aiNames`, `rivalAi`,
 * `rivalAvatars`, `aiPool`).  Asi un rival montado en el PC sale igual en el
 * movil cuando se comparten los datos (decision 129), y al reves.  Aqui solo
 * queda lo que es de Android: los nombres de siempre y la cara en la chapa.
 *
 * **El rival 0 es el primero que se sienta frente a ti**, en el dialogo y en
 * la partida.  Antes no lo era: el dialogo llamaba "Ajani" al primero y
 * `MatchLauncher` le ponia el nombre del asiento, que con el humano en el 0 era
 * "Liliana".
 */
object Rivales {

    private const val TAG = "NeoRivales"

    /**
     * Los nombres de siempre, para el rival que no tenga uno puesto.  Nombres
     * propios y no "IA 1": en la franja de un jugador el nombre es lo unico que
     * lo distingue de un vistazo.
     */
    private val NOMBRES = listOf("Ajani", "Liliana", "Chandra", "Nissa", "Teferi", "Kaya")

    /** El de siempre del rival [r], el que sale si no le pones otro. */
    fun nombreDeFabrica(r: Int): String = NOMBRES.getOrElse(r) { "IA " + (r + 1) }

    /** Como se llama el rival [r] (desde 0): el que le hayas puesto, o el de siempre. */
    fun nombre(r: Int): String =
        runCatching { RivalSetup.name(r) }.getOrDefault("").trim().ifEmpty { nombreDeFabrica(r) }

    /** Ponerle nombre al rival [r].  Vacio = el de siempre. */
    fun ponerNombre(r: Int, nombre: String) {
        runCatching {
            val todos = ArrayList(RivalSetup.names())
            while (todos.size <= r) todos.add("")
            todos[r] = nombre.trim()
            RivalSetup.setNames(todos)
        }.onFailure { Log.w(TAG, "no se ha podido guardar el nombre", it) }
    }

    /**
     * La cara elegida para cada rival de la partida en curso, por su nombre.
     *
     * Por nombre porque es lo que trae el `PlayerView` (como el PC,
     * `NeoPlayers.customFaceOf`).  Solo lleva los que tienen una elegida:
     * "la de siempre" en Android es **sin cara**, que es como se han visto
     * siempre las chapas, y una casilla nueva no le cambia la mesa a nadie que
     * no la toque.
     */
    private val caras = ConcurrentHashMap<String, String>()

    /** El id de la cara elegida para ese rival (`sprite:avatar:N` o `file:x`), o null. */
    fun caraDe(nombre: String): String? = caras[nombre]

    private val azar = Random()

    /**
     * LA FUNDA de cada rival de la partida en curso, por su nombre: solo las
     * IMPORTADAS (`file:x`), que el motor no sabe repartir.  Las de Forge van
     * al motor como numero (`getSleeveIndex`).  Decision 635, Discord: *"fixed
     * sleeves for each AI rival"*.
     */
    private val fundas = ConcurrentHashMap<String, String>()

    /** El id de la funda importada de ese rival, o null (entonces manda `sleeveIndex`). */
    fun fundaDe(nombre: String): String? = fundas[nombre]

    /**
     * El numero de funda que va al motor para el rival [r]: la suya de Forge
     * si tiene, y si no (o si es una importada, que se apunta en [fundas]) una
     * al azar, como hizo siempre el motor.
     */
    private fun fundaPara(r: Int, nombre: String): Int {
        val id = runCatching { RivalSetup.sleeve(r) }.getOrDefault("")
        val sprite = RivalSetup.sleeveSpriteIndexOf(id)
        if (sprite >= 0) return sprite
        if (id.isNotEmpty()) fundas[nombre] = id else fundas.remove(nombre)
        val cuantas = runCatching { forge.neo.android.ui.Personalizacion.fundasDeForge().size }.getOrDefault(0)
        return if (cuantas > 0) azar.nextInt(cuantas) else 0
    }

    /**
     * UN RIVAL DEL DRAFT EN SU ASIENTO (decision 695, `DraftSeats` del jar): su
     * nombre y su cara de ese draft, y la funda del rival guardado si lo es.  La
     * forma de jugar es la del draft, no la de su ficha.
     */
    internal fun sentarAsiento(seat: forge.neo.draft.DraftSeats.Seat, perfil: String): LobbyPlayer {
        val nombre = seat.name
        val ia = runCatching { RivalSetup.resolve(perfil, maxOf(0, seat.savedRival), azar) }.getOrDefault("")
        if (seat.face.isEmpty()) caras.remove(nombre) else caras[nombre] = seat.face
        val cuantas = runCatching { forge.neo.android.ui.Personalizacion.carasDeForge().size }.getOrDefault(0)
        val sprite = forge.neo.draft.DraftSeats.faceIndex(seat, cuantas)
        val funda = if (seat.savedRival >= 0) fundaPara(seat.savedRival, nombre) else {
            fundas.remove(nombre)
            val n = runCatching { forge.neo.android.ui.Personalizacion.fundasDeForge().size }.getOrDefault(0)
            if (n > 0) azar.nextInt(n) else 0
        }
        Log.i(TAG, "asiento del draft: " + nombre + ", IA " + ia.ifEmpty { "(la de Forge)" } + ", cara " + sprite)
        return GamePlayerUtil.createAiPlayer(nombre, sprite, funda, null, ia)
    }

    /**
     * Sienta al rival [r] con su nombre, su cara y su forma de jugar.
     *
     * @param perfil lo que pidio quien lanza la partida: un perfil, "" (el de
     *        Forge), `Random`, o `RivalSetup.perRival(...)` en una partida
     *        normal, donde cada rival juega con el suyo.  Quien lo resuelve es
     *        `RivalSetup.resolve`, el mismo codigo que el PC.
     */
    internal fun sentar(r: Int, perfil: String, mazo: forge.deck.Deck? = null): LobbyPlayer {
        val nombre = if (mazo == null) nombre(r) else nombreEnPartida(r, mazo)
        val ia = runCatching { RivalSetup.resolve(perfil, r, azar) }.getOrDefault("")
        val cara = runCatching { RivalSetup.avatar(r) }.getOrDefault("")
        if (cara.isEmpty()) caras.remove(nombre) else caras[nombre] = cara
        // El numero de la hoja va al motor si la cara es de Forge; si es una
        // imagen tuya el motor no sabe de ella y se queda con el de siempre.
        val sprite = RivalSetup.spriteIndexOf(cara)
        Log.i(TAG, "rival " + (r + 1) + ": " + nombre + ", IA " + ia.ifEmpty { "(la de Forge)" } +
            (if (cara.isEmpty()) "" else ", cara $cara"))
        return GamePlayerUtil.createAiPlayer(nombre, if (sprite >= 0) sprite else r, fundaPara(r, nombre), null, ia)
    }

    /**
     * El rival numero [r] jugado por una PERSONA en este aparato (hot seat,
     * decision 221): su nombre y su cara de siempre, pero humano.  Un
     * `LobbyPlayerHuman` aparte, nunca el tuyo: el motor tiene que poder
     * distinguirlos (`GamePlayerUtil.getGuiPlayer(..., false)`).
     */
    internal fun sentarPersona(r: Int): LobbyPlayer {
        val nombre = nombre(r)
        val cara = runCatching { RivalSetup.avatar(r) }.getOrDefault("")
        if (cara.isEmpty()) caras.remove(nombre) else caras[nombre] = cara
        val sprite = RivalSetup.spriteIndexOf(cara)
        Log.i(TAG, "rival " + (r + 1) + ": " + nombre + ", PERSONA (hot seat)")
        return GamePlayerUtil.getGuiPlayer(nombre, if (sprite >= 0) sprite else r, fundaPara(r, nombre), false)
    }

    /** Al montar otra partida: las caras de la anterior no valen. */
    internal fun nuevaPartida() {
        caras.clear()
        fundas.clear()
        enEstaPartida.clear()
    }

    /** Los nombres ya repartidos en esta partida: dos rivales no se llaman igual. */
    private val enEstaPartida = java.util.concurrent.CopyOnWriteArrayList<String>()

    /**
     * COMO SE LLAMA EN ESTA PARTIDA (decision 588, Discord: *"AI Player names
     * randomly generated or changed to the name of the commander they're
     * using"*): el de siempre, uno al azar del generador de Forge (sin
     * guardarlo) o el corto de su comandante (`NeoPlayers.commanderName`, del
     * jar).  Lo elige el dialogo de rivales; la clave es la del PC
     * (`NeoSettings.aiNames`).  Si choca con otro de la partida, un "2".
     */
    private fun nombreEnPartida(r: Int, mazo: forge.deck.Deck): String {
        val modo = runCatching { forge.neo.NeoSettings.aiNames() }.getOrDefault("")
        val elegido = when (modo) {
            forge.neo.NeoSettings.AI_NAMES_COMMANDER ->
                runCatching { forge.neo.look.NeoPlayers.commanderName(mazo) }.getOrNull()
            forge.neo.NeoSettings.AI_NAMES_RANDOM ->
                runCatching { forge.util.GuiDisplayUtil.getRandomAiName() }.getOrNull()
            else -> null
        }
        val base = elegido?.takeIf { it.isNotBlank() } ?: nombre(r)
        var unico = base
        var n = 2
        while (unico in enEstaPartida) unico = base + " " + n++
        enEstaPartida.add(unico)
        return unico
    }
}
