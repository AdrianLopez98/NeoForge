package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.Gdx
import forge.deck.DeckgenUtil
import forge.game.GameRules
import forge.game.GameType
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.GuiBase
import forge.model.FModel
import forge.player.GamePlayerUtil
import java.util.EnumSet

/**
 * LA AVENTURA SIN MANOS.  La seccion 10 de las notas de diseño.
 *
 * Llegar a un combate del Adventure jugando son diez minutos: crear el mundo,
 * salir de la cueva del tutorial, cruzar el mapa y encontrar un enemigo.  Y lo
 * que hay que comprobar no es el paseo: es **lo de debajo** - las dos librerias
 * graficas a la vez, el relevo de plataforma, y sobre todo **la vuelta**, que es
 * donde el escritorio se dejo horas.
 *
 * Asi que esto lanza lo mismo que lanzaria el mapa, **desde el hilo de libGDX**,
 * en cuanto el Adventure termina de cargar.  Se pide por `adb`:
 *
 * ```
 * adb shell am start -n forge.neo.android.debug/forge.neo.android.MainActivity \
 *     --es neo.aventura.autoprueba duelo
 * ```
 *
 * ⚠️ **Lo que NO comprueba**: el duelo de aqui monta su propio `HostedMatch`
 * con dos mazos al azar, asi que **no pasa por `DuelScene`** ni por la copia
 * sombra.  Eso solo lo prueba un combate de verdad en el mapa, y esta escrito
 * aqui para que nadie confunda "la autoprueba pasa" con "la Aventura funciona".
 */
object AutopruebaAventura {

    private const val TAG = AventuraActivity.TAG

    fun armar(modo: String, activity: AventuraActivity) {
        val hilo = Thread({
            if (!esperarAlAdventure()) return@Thread
            Log.w(TAG, "AUTOPRUEBA '" + modo + "': lanzando desde el hilo de libGDX")
            Gdx.app.postRunnable {
                when (modo) {
                    "duelo" -> duelo()
                    // Al mejor de tres, contra un rival de 7 cartas que pierde al
                    // robar: para llegar enseguida al final de la PRIMERA partida
                    // y ver que ofrece la siguiente (decision 313).
                    "duelo3" -> duelo(partidas = 3)
                    "editor" -> editor()
                    // Marcar para autovender con el codigo de nuestro editor y
                    // entrar en la tienda de Forge (Discord, 15-10-2026: "no
                    // salen en la pestanya Auto-Sell").  Lo que se mira: la
                    // lista antes y despues, y lo que ensenya la tienda.
                    "autoventa" -> autoventa()
                    // Lo mismo por el camino ENTERO: nuestro editor, marcar a
                    // mano en la carta ampliada, Volver, y al volver la tienda.
                    "editor-tienda" -> editor(alVolver = { abrirTienda() })
                    // El aviso de fin de duelo con ante ("Card Lost"), por el
                    // mismo camino que al acabar un duelo de verdad: nuestro
                    // fondo de avisos y encima el FOptionPane de DuelScene.
                    // Para mirarlo en vertical sin jugar (Discord, 14-10-2026).
                    "ante" -> ante()
                    // Lo mismo, pero DESPUES de un duelo en nuestra mesa (se
                    // abandona y al volver sale el aviso): el camino de verdad.
                    "ante-duelo" -> duelo(alVolver = { ante() })
                    // La eleccion de comandante de una aventura nueva, con
                    // comandantes verdes de verdad y sin tocar ninguna partida
                    // (decision 280).  Para mirar la pulsacion larga.
                    "comandante" -> MazoInicialAventura.probarEleccion(
                        activity, forge.card.ColorSet.fromMask(forge.card.MagicColor.GREEN.toInt()))
                    // Revienta el hilo de render a proposito, que es lo que hacia
                    // el permiso de vibrar que faltaba (DECISIONES 96).  Lo que
                    // tiene que pasar: la Aventura se cierra con un aviso y se
                    // vuelve al menu.  Lo que NO puede pasar: un mapa congelado.
                    "matar-render" -> throw IllegalStateException(
                        "AUTOPRUEBA: fallo provocado en el hilo de render")
                    else -> Log.w(TAG, "autoprueba desconocida: " + modo)
                }
            }
        }, "neo-aventura-autoprueba")
        hilo.isDaemon = true
        hilo.start()
    }

    /**
     * Espera a que el mapa este cargado de verdad.
     *
     * No vale mirar solo que `Gdx.app` exista: el Adventure tarda en montar sus
     * texturas y su mundo, y lanzar un duelo antes de eso comprueba un estado
     * que no se da nunca jugando.
     */
    private fun esperarAlAdventure(): Boolean {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 180_000) {
            val listo = runCatching {
                Gdx.app != null && FModel.getMagicDb() != null && FModel.getPreferences() != null &&
                    forge.Forge.isMobileAdventureMode
            }.getOrDefault(false)
            if (listo) {
                Log.i(TAG, "autoprueba: el Adventure ya esta en el mapa")
                // Un respiro: su pantalla de transicion sigue animandose.
                Thread.sleep(6000)
                return true
            }
            Thread.sleep(500)
        }
        Log.e(TAG, "autoprueba: el Adventure no termino de cargar en 3 minutos")
        return false
    }

    /**
     * Un duelo como el que montaria `DuelScene`: dos mazos al azar, variante
     * Adventure, y a jugar en nuestra mesa.
     */
    private fun duelo(partidas: Int = 1, alVolver: (() -> Unit)? = null) {
        val variantes = EnumSet.of(GameType.Adventure)
        val mio = DeckgenUtil.getRandomColorDeck(false)
        val entero = DeckgenUtil.getRandomColorDeck(true)
        val suyo = if (partidas <= 1) entero else forge.deck.Deck("Siete cartas").also { d ->
            entero.main.toFlatList().take(7).forEach { d.main.add(it) }
        }

        val humano = RegisteredPlayer.forVariants(2, variantes, mio, null, false, null, null)
        humano.player = GamePlayerUtil.getGuiPlayer()
        humano.setStartingLife(20)

        val ia = RegisteredPlayer.forVariants(2, variantes, suyo, null, false, null, null)
        ia.player = GamePlayerUtil.createAiPlayer("Goblin de prueba")
        ia.setStartingLife(20)

        val reglas = GameRules(GameType.Adventure)
        reglas.gamesPerMatch = partidas
        reglas.setManaBurn(false)
        reglas.setWarnAboutAICards(false)

        val hosted = HostedMatch()
        PuenteAventura.jugarDuelo(
            hosted, reglas, variantes, listOf(ia, humano), humano, "Goblin de prueba",
        ) {
            // Esto es lo que sostiene el bloque NEOFORGE-2 de la copia sombra: al
            // volver, el juego ya es null (endCurrentGame) pero el MATCH sigue y
            // sabe quien gano.  Si dejara de ser cierto, un duelo ganado de la
            // Aventura volveria a contar como derrota - sin dar ningun error.
            Log.w(TAG, "AUTOPRUEBA duelo: getGame()=" + hosted.game +
                " / getMatch()=" + hosted.match +
                " / ganador=" + (hosted.match?.winner) +
                " / gana el humano=" + (hosted.match != null && humano === hosted.match.winner))
            Log.w(TAG, "AUTOPRUEBA duelo: VUELTA AL ADVENTURE en el hilo " +
                Thread.currentThread().name + ", GuiBase = " +
                GuiBase.getInterface().javaClass.simpleName)
            alVolver?.invoke()
        }
    }

    /**
     * El aviso de "Card Lost" del ante, montado como lo monta
     * `DuelScene.showAnteCardPopup` (la carta a un tercio del alto, el nombre
     * y un OK), encima de [forge.neo.adventure.DialogBackdrop] como en
     * [PuenteAventura.terminar].  El OK hace lo de `afterGameEnd`: quita las
     * pantallas y vuelve a la escena.
     */
    private fun ante() {
        val carta = FModel.getMagicDb().commonCards.getCard("Grizzly Bears") ?: return
        forge.neo.adventure.DialogBackdrop.open()
        val dibujo = object : forge.toolbox.FDisplayObject() {
            val vista = forge.game.card.CardView.getCardForUi(carta)
            override fun draw(g: forge.Graphics) {
                val h = height
                val w = h / forge.toolbox.FCardPanel.ASPECT_RATIO
                forge.card.CardRenderer.drawCard(g, vista, (width - w) / 2, 0f, w, h,
                    forge.card.CardRenderer.CardStackPosition.Top)
            }
        }
        dibujo.height = forge.Forge.getScreenHeight() / 3f
        Log.w(TAG, "AUTOPRUEBA ante: pantalla de Forge " + forge.Forge.getScreenWidth() + "x" +
            forge.Forge.getScreenHeight() + ", superficie " + Gdx.graphics.width + "x" + Gdx.graphics.height +
            ", vertical=" + forge.Forge.isPortraitMode)
        forge.toolbox.FOptionPane(carta.name, null, "Card Lost", null, dibujo,
            listOf(forge.Forge.getLocalizer().getMessage("lblOK")), 0) {
            Log.w(TAG, "AUTOPRUEBA ante: OK pulsado")
            forge.Forge.clearScreenStack()
            forge.Forge.switchToLast()
        }.show()
    }

    /**
     * Lo que haria el interruptor de autovender de la carta ampliada, y luego
     * el boton "Sell" de una posada (`InnScene.sell`).  El marcado va en OTRO
     * hilo: el contexto espera al de libGDX, y desde el mismo se esperaria a si
     * mismo diez segundos.
     */
    private fun autoventa() {
        val jugador = forge.adventure.util.Current.player() ?: return
        val serra = FModel.getMagicDb().commonCards.getCard("Serra Angel") ?: return
        val algunas = forge.deck.CardPool()
        algunas.add(serra, 3)
        jugador.addCards(algunas)
        Thread({
            val ctx = forge.neo.adventure.AccesoAventura.contextoDe(jugador)
            val antes = ctx.autoSellToggle(serra, 0)
            Log.w(TAG, "AUTOPRUEBA autoventa: antes marcadas=" + antes.marked() + " sobran=" + antes.spare() +
                " lista=" + jugador.autoSellCards.countAll())
            antes.markAll().run()
            val despues = ctx.autoSellToggle(serra, 0)
            Log.w(TAG, "AUTOPRUEBA autoventa: despues marcadas=" + despues.marked() + " sobran=" + despues.spare() +
                " lista=" + jugador.autoSellCards.countAll() + " mismo jugador=" +
                (jugador === forge.adventure.util.Current.player()))
            Gdx.app.postRunnable { abrirTienda() }
        }, "neo-autoventa").start()
    }

    /** El boton "Sell" de una posada (`InnScene.sell`), en el hilo de libGDX. */
    private fun abrirTienda() {
        val jugador = forge.adventure.util.Current.player() ?: return
        Log.w(TAG, "AUTOPRUEBA autoventa: al entrar en la tienda, lista=" +
            jugador.autoSellCards.countAll() + " oro=" + jugador.gold)
        val tienda = forge.adventure.scene.ShopScene.instance(null)
        tienda.loadChanges(null)
        forge.Forge.switchScene(tienda)
        Thread({
            Thread.sleep(4000)
            Log.w(TAG, "AUTOPRUEBA autoventa: 4 s despues, lista=" +
                jugador.autoSellCards.countAll() + " oro=" + jugador.gold)
        }, "neo-autoventa-despues").start()
    }

    /** El editor, con el mazo del personaje y unas cartas metidas a mano. */
    private fun editor(alVolver: (() -> Unit)? = null) {
        val algunas = forge.deck.CardPool()
        for (n in listOf("Lightning Bolt", "Llanowar Elves", "Counterspell",
                "Arcane Signet", "Swamp", "Serra Angel")) {
            FModel.getMagicDb().commonCards.getCard(n)?.let { algunas.add(it, 2) }
        }
        forge.adventure.util.Current.player()?.addCards(algunas)

        PuenteAventura.abrirEditor {
            Log.w(TAG, "AUTOPRUEBA editor: VUELTA AL ADVENTURE, mazo = " +
                (forge.adventure.util.Current.player()?.selectedDeck?.name ?: "?") +
                ", cartas en la coleccion = " +
                (forge.adventure.util.Current.player()?.cards?.countAll() ?: 0) +
                ", GuiBase = " + GuiBase.getInterface().javaClass.simpleName +
                ", autovender = " + (forge.adventure.util.Current.player()?.autoSellCards?.countAll() ?: -1))
            alVolver?.invoke()
        }
    }
}
