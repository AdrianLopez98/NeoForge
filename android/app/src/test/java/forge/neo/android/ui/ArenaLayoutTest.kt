package forge.neo.android.ui

import org.junit.Assert.*
import org.junit.Test

/** Guard the refactor's contract: presentation must never lose or merge a legal target. */
class ArenaLayoutTest {
    @Test fun blockingDropSelectsAttackerBeforeOwnBlockerAndRejectsOtherDrops() {
        val blocker = CardOnTable(10, CardBrief("Blocker"), esCriatura = true)
        val attacker = CardOnTable(20, CardBrief("Attacker"), esCriatura = true)
        val local = player(listOf(blocker)).copy(esLocal = true)
        val board = TableSnapshot(declarandoBloqueadores = true,
            jugadores = listOf(local, player(listOf(attacker)).copy(id = 2)),
            combate = listOf(Enfrentamiento(attacker, "QA")))
        assertEquals(20 to 10, parejaDeBloqueoArrastrada(board, 10, Arrastre.Blanco.Carta(20)))
        assertNull(parejaDeBloqueoArrastrada(board, 10, null))
        assertNull(parejaDeBloqueoArrastrada(board, 10, Arrastre.Blanco.Jugador(2)))
        assertNull(parejaDeBloqueoArrastrada(board, 10, Arrastre.Blanco.Carta(10)))
        assertNull(parejaDeBloqueoArrastrada(board, 20, Arrastre.Blanco.Carta(20)))
        assertNull(parejaDeBloqueoArrastrada(board, 99, Arrastre.Blanco.Carta(20)))
        assertNull(parejaDeBloqueoArrastrada(board.copy(declarandoBloqueadores = false),
            10, Arrastre.Blanco.Carta(20)))
    }

    private fun player(cards: List<CardOnTable>) = PlayerSnapshot(
        id = 1, nombre = "QA", vida = 40, esIA = false, haPerdido = false,
        veneno = 0, mano = 0, biblioteca = 30, cementerio = 0, exilio = 0,
        colores = 0, comandantes = emptyList(), campo = cards,
    )

    @Test fun everyPermanentSurvivesEveryLayoutBudget() {
        val cards = (1..100).map { id -> CardOnTable(id, CardBrief("Card $id"),
            esCriatura = id % 3 == 0, esTierra = id % 3 == 1) }
        for (height in listOf(48f, 72f, 92f, 119f, 120f, 183f, 184f, 275f, 500f)) {
            val field = arenaDistribucion(player(cards), height)
            val ids = (field.tierras + field.criaturas + field.permanentes).map { it.id }
            assertEquals("No lost or duplicated targets at $height", cards.map { it.id }.sorted(), ids.sorted())
            assertTrue(field.tierras.all { it.esTierra && !it.esCriatura })
            assertTrue(field.criaturas.all { it.esCriatura })
            assertTrue(field.permanentes.all { !it.esTierra && !it.esCriatura })
        }
    }

    @Test fun changingHeightNeverMixesCategoriesOrDetachesEquipment() {
        val equipment = CardOnTable(4, CardBrief("Equipment"))
        val creature = CardOnTable(1, CardBrief("Creature"), esCriatura = true, enganchadas = listOf(equipment))
        val land = CardOnTable(2, CardBrief("Land"), esTierra = true)
        val support = CardOnTable(3, CardBrief("Artifact"))
        val player = player(listOf(land, support, creature))
        for (height in listOf(48f, 80f, 120f, 184f, 400f)) {
            val field = arenaDistribucion(player, height)
            assertEquals(listOf(creature), field.criaturas)
            assertEquals(listOf(land), field.tierras)
            assertEquals(listOf(support), field.permanentes)
            assertEquals(listOf(equipment), field.criaturas.single().enganchadas)
        }
        assertEquals(listOf(land, support, creature), player.campo)
    }

    @Test fun animatedLandMovesToCreaturesWithoutDuplicatingTheTarget() {
        val land = CardOnTable(1, CardBrief("Animated land"), esTierra = true)
        val before = arenaDistribucion(player(listOf(land)), 80f)
        val animated = land.copy(esCriatura = true)
        val after = arenaDistribucion(player(listOf(animated)), 80f)
        assertEquals(listOf(land), before.tierras)
        assertTrue(after.tierras.isEmpty())
        assertEquals(listOf(animated), after.criaturas)
        assertTrue(after.permanentes.isEmpty())
        assertEquals(before, arenaDistribucion(player(listOf(animated.copy(esCriatura = false))), 80f))
    }

    @Test fun emptyCategoriesNeverReceiveCardsFromAnotherCategory() {
        val land = CardOnTable(1, CardBrief("Land"), esTierra = true)
        val creature = CardOnTable(2, CardBrief("Creature"), esCriatura = true)
        val artifact = CardOnTable(3, CardBrief("Artifact"))
        for (mask in 0..7) {
            val cards = listOf(land, creature, artifact).filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            for (height in listOf(48f, 119f, 120f, 183f, 500f)) {
                val field = arenaDistribucion(player(cards), height)
                assertEquals(cards.filter { it.id == land.id }, field.tierras)
                assertEquals(cards.filter { it.id == creature.id }, field.criaturas)
                assertEquals(cards.filter { it.id == artifact.id }, field.permanentes)
                assertEquals(height >= 120f && creature in cards && (land in cards || artifact in cards),
                    field.dosBandas)
            }
        }
    }

    @Test fun groupingKeepsCombatTargetsAndAttachmentsIndependent() {
        val base = CardOnTable(1, CardBrief("Plains"), esTierra = true)
        val special = listOf(base.copy(id = 3, seleccionable = true), base.copy(id = 4, atacando = true),
            base.copy(id = 5, bloqueando = true), base.copy(id = 6, enganchadas = listOf(base.copy(id = 7))))
        val groups = apilarIguales(listOf(base, base.copy(id = 2)) + special, true)
        assertEquals(6, groups.sumOf { it.cuantas })
        special.forEach { card -> assertEquals(1, groups.single { it.cara.id == card.id }.cuantas) }
        assertEquals(6, apilarIguales(listOf(base, base.copy(id = 2)) + special, false).size)
    }

    /**
     * ⚠️ **El contrato cambio al pasar la mano a flotar (decision 112).**
     *
     * Antes la mano desplegada le quitaba el alto al tablero, asi que esta
     * prueba vigilaba que quedaran 60 dp por jugador.  Ahora la mano se pinta
     * ENCIMA y lo unico que el marco reserva es el alto RECOGIDO, pase lo que
     * pase: el tablero no cambia de tamanyo al abrirla ni al cerrarla.
     *
     * Lo que si hay que seguir garantizando es que desplegarla **deje mesa a la
     * vista** - una mano que tape el tablero entero obliga a cerrarla para
     * decidir, o sea a decidir sin verla.
     */
    @Test fun openingTheHandNeverResizesOrHidesTheBattlefield() {
        for (height in listOf(140f, 150f, 183f, 184f, 229f, 230f, 360f, 411f, 800f)) {
            val abierta = arenaHandLayout(height, true, combat = false, selecting = false)
            val cerrada = arenaHandLayout(height, false, combat = false, selecting = false)
            // Lo recogido mide siempre lo mismo: es lo unico que se reserva.
            assertEquals(MANO_RECOGIDA, cerrada.height, 0.01f)
            assertFalse(cerrada.expanded)
            if (!abierta.canExpand) {
                assertFalse("No se puede desplegar a $height", abierta.expanded)
                assertEquals(MANO_RECOGIDA, abierta.height, 0.01f)
                continue
            }
            assertTrue(abierta.expanded)
            // ⚠️ LO QUE TIENE QUE SER UTIL ES LA CARTA, NO LA FRANJA.
            //
            // La mano **se sale por debajo de la pantalla** a proposito
            // (SANGRADO_DE_MANO), asi que la carta mide vez y media la franja:
            // la franja dice cuanto tablero se tapa y la carta dice si se
            // puede leer.  Confundirlas fue lo que tuvo la mano ocupando un
            // tercio de la pantalla para nada.
            val cartaDeMano = abierta.height * SANGRADO_DE_MANO
            assertTrue("Mano inutil a $height ($cartaDeMano dp de carta)", cartaDeMano >= 96f)
            // Y tablero a la vista: la franja de arriba mide 30 dp.
            val mesaVisible = height - 30f - abierta.height
            assertTrue("La mano tapa el tablero a $height", mesaVisible >= height * .40f)
        }
    }

    @Test fun combatTucksHandButPlayerAndEngineCanExposeIt() {
        assertFalse(arenaHandLayout(300f, null, combat = true, selecting = false).expanded)
        assertTrue(arenaHandLayout(300f, true, combat = true, selecting = false).expanded)
        assertTrue(arenaHandLayout(300f, null, combat = true, selecting = true).expanded)
        assertFalse(arenaHandLayout(300f, false, combat = false, selecting = false).expanded)
        // Y por debajo del suelo no se despliega ni pidiendolo: taparia la mesa.
        assertFalse(arenaHandLayout(140f, true, combat = false, selecting = true).expanded)
    }
}
