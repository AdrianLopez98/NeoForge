package forge.neo.android.ui

/**
 * LO QUE LA MESA PINTA.  Un retrato inmutable de la partida, y nada mas.
 *
 * Esto es la costura del proyecto, asi que conviene entender POR QUE existe en
 * vez de pintar los `*View` del motor directamente, que es lo que hace la
 * version de escritorio:
 *
 * 1. **Los `*View` cambian bajo los pies.**  `CardView`, `PlayerView` y
 *    `GameView` son objetos vivos que el motor muta desde SU hilo.  JavaFX se
 *    lo puede permitir porque repinta un nodo cuando se lo mandan; Compose
 *    recompone cuando el ESTADO cambia, y un objeto que muta por dentro sin
 *    avisar no dispara nada.  La mesa se quedaria congelada y nadie sabria por
 *    que.
 *
 * 2. **Iterar una zona mientras el motor la modifica revienta.**  Construir el
 *    retrato en un solo sitio deja UN punto donde protegerse de eso, en vez de
 *    treinta composables que iteran cada uno por su cuenta.
 *
 * 3. Y de paso: esto se puede pintar en una vista previa sin arrancar Forge.
 *
 * Lo que NO es: una copia del estado del motor para trabajar con ella.  Es de
 * solo lectura y de un solo uso; la verdad sigue estando en el motor y se le
 * pregunta a el.  Ver las notas de diseño seccion 8.
 */
data class TableSnapshot(
    /** El id de la partida (`GameView.id`), para preguntar al motor si una IA esta pensando (decision 394). */
    val idPartida: Int = -1,
    val turno: Int = 0,
    /** La ronda (decision 348), o 0 si el ajuste esta apagado.  La cuenta `RoundCounter` del escritorio. */
    val ronda: Int = 0,
    /** Es de noche, es de dia, o null si en esta partida nadie lo ha puesto (decision 936). */
    val esDeNoche: Boolean? = null,
    val fase: Fase = Fase.NINGUNA,
    val deTurno: Int = -1,
    /**
     * Two-Headed Giant (decision 687): los que juegan el turno, el equipo
     * entero.  Vacio sin 2HG.  Para las marcas de turno usar [esDeTurno].
     */
    val equipoDeTurno: Set<Int> = emptySet(),
    /**
     * Two-Headed Giant: el equipo de cada jugador (id -> equipo), para juntar
     * a los companyeros en el orden de turnos.  Vacio sin 2HG.
     */
    val equipoDe: Map<Int, Int> = emptyMap(),
    val jugadores: List<PlayerSnapshot> = emptyList(),
    val pila: List<StackSnapshot> = emptyList(),
    /** Lo que el motor esta diciendo ahora mismo.  Puede ir vacio. */
    val mensaje: String = "",
    /**
     * QUE LE PASA A LA CARTA QUE ELIJAS (decision 637): sacrificarla,
     * descartarla, exiliarla o destruirla, o null si no se sabe.  Lo saca
     * `ChoiceAction` del jar del texto del motor, igual que el escritorio.
     */
    val accionElegir: forge.neo.match.ChoiceAction? = null,
    val terminada: Boolean = false,
    /** Una REPETICION (decision 594): nada que conceder, y el final no es tuyo. */
    val repeticion: Boolean = false,
    val ganador: String? = null,
    /**
     * POR EQUIPOS gana un lado (decision 605): si es el tuyo, aunque te hayan
     * matado antes, la partida es tuya.  En todos contra todos, siempre false.
     */
    val ganaMiLado: Boolean = false,
    /**
     * UN PARTIDO DE VARIAS PARTIDAS que ESTA partida no cierra (decision 313):
     * un jefe de la Aventura o un evento juegan al mejor de tres.  Entonces el
     * final no es "Volver" sino "Siguiente partida", como el escritorio
     * (`GameOverScreen`).  Con "Volver" el match se cerraba sin ganador y la
     * Aventura lo cobraba como derrota aunque hubieras ganado.
     */
    val partidoSigue: Boolean = false,
    /** Que partida del partido se acaba de jugar (1, 2...) y de cuantas es. */
    val partidaNumero: Int = 0,
    val partidasDelPartido: Int = 0,
    /** "Marcador: Ana 1 · IA-1 0" en un partido al mejor de 3 (decision 431), o null. */
    val marcador: String? = null,
    /**
     * Por que se ha acabado, una linea por jugador (decision 442,
     * `forge.neo.match.EndReason`): el dano de comandante no sale en el registro.
     */
    val motivoFin: String? = null,
    /** Cuantas preguntas del motor han caido en un metodo sin implementar. */
    val sinImplementar: Int = 0,
    /**
     * LOS BOTONES DE LA PARTIDA.  Salen de `updateButtons` y **de ningun otro
     * sitio**: es el principio 1 del escritorio, y alli costo caro romperlo
     * (*"doy a OK para cerrar el cartel y lo que hago es pasar turno"*).
     */
    val botones: Botones = Botones(),
    /**
     * "MANTEN PARA PARAR": con "Pasar todo hasta que mantenga un boton" puesto y
     * el motor sin preguntarte nada.  Sale en el hueco del boton de pasar, que
     * entonces no hace nada.  Lo decide el jar (`forge.neo.match.HoldPriority`).
     */
    val mantenerParaParar: Boolean = false,
    /** Si hay alguien sentado a la mesa o solo estamos mirando. */
    val hayJugadorLocal: Boolean = false,
    /**
     * HOT SEAT (decision 221): el nombre de quien tiene que coger el aparato,
     * o null.  Mientras lo hay, la mesa entera va tapada.
     */
    val cortina: String? = null,
    /** Los planos activos (Planechase, decision 264); vacio sin Planechase. */
    val planos: List<CardBrief> = emptyList(),
    /**
     * LA ZONA QUE SE ESTA MIRANDO, o null.
     *
     * Va en el retrato y no en un estado suelto de Compose por una razon
     * concreta: asi **se actualiza sola**.  Si te muelen tres cartas mientras
     * miras tu cementerio, aparecen; con una copia hecha al abrir, te quedas
     * mirando una foto vieja y no hay forma de saberlo.
     *
     * Y solo se rellena la zona ABIERTA.  Un cementerio de Commander son cien
     * cartas, y construirlas todas en cada repintado - por jugador y sesenta
     * veces por segundo - es trabajo tirado el 99% del tiempo.
     */
    val zonaAbierta: ZonaAbierta? = null,
    /** Hay respuestas recordadas de la pila que se pueden olvidar (decision 152). */
    val hayRecordado: Boolean = false,
    /**
     * EL COMBATE, EMPAREJADO.  Quien ataca a quien y quien le sale al paso.
     *
     * Va en el retrato y no se deduce en la pantalla porque la unica que sabe
     * emparejar es `CombatView`, que vive en el motor: `getBlockers(atacante)`
     * y `getDefender(atacante)`.  Reconstruirlo desde las cartas seria inventar
     * reglas de combate, que es justo lo que la seccion 8 prohibe.
     *
     * Vacio cuando no hay combate, que es la mayor parte del tiempo.
     */
    val combate: List<Enfrentamiento> = emptyList(),
    /**
     * LAS PARADAS: en que fases la partida se para a preguntarte.
     *
     * Nombres de `PhaseType` ("MAIN1", "COMBAT_DECLARE_BLOCKERS"...), igual que
     * [Fase.deNombre] y por lo mismo: asi este fichero no importa nada de Forge.
     *
     * Es el mecanismo que arregla **el peor fallo de jugabilidad que tenia la
     * mesa**: sin paradas el motor te daba prioridad en las trece fases, y en
     * el turno del rival eso son cinco o seis OK seguidos para que pase algo.
     * Reportado jugando, y con razon.
     *
     * Que esten en el retrato y no escondidas en el motor es lo que las hace
     * **visibles**: la regleta pinta un punto en las fases donde va a parar, o
     * sea que "cuando me toca a mi" deja de ser algo que hay que averiguar
     * jugando.
     */
    val paradas: Set<String> = emptySet(),
    /** Las del turno del rival (decision 155).  [paradas] son las de TU turno. */
    val paradasRival: Set<String> = emptySet(),
    /** El `PhaseType` del motor tal cual, para la regleta de doce casillas. */
    val faseMotor: String = "",
    /**
     * El pago automatico de mana se ha rendido: hay que pagar a mano.
     *
     * Solo enciende una linea de ayuda.  Tocar una tierra durante un pago ya
     * funcionaba - `selectCard` es el verbo universal del motor - pero no habia
     * nada que lo dijera, y lo que el jugador veia era un boton "Auto" que no
     * hacia nada y una partida que no avanzaba.
     */
    val pagoAtascado: Boolean = false,
    /**
     * HAY UN PAGO DE MANA Y LO PAGAS TU, porque el automatico esta apagado.
     *
     * Es distinto de [pagoAtascado] y por eso son dos: aquel es *"lo he
     * intentado y no llega"*, y este es *"no lo voy a intentar, lo has pedido
     * asi"*. La ayuda que hace falta leer no es la misma, y confundirlos
     * dejaria el caso normal de quien juega con el pago a mano **sin una sola
     * linea que le diga que tiene que tocar sus tierras**.
     */
    val pagoAMano: Boolean = false,
    /**
     * Lo que estas pagando ahora (decision 392): lo que falta y de que carta,
     * para el panel de tierras, que tapa el aviso del motor.  null = no hay pago.
     */
    val pagando: Pagando? = null,
    /**
     * LA CARTA DE LA QUE VIENE LA PREGUNTA, o null.
     *
     * El motor la manda en el tercer parametro de `showPromptMessage` y aqui se
     * estaba **tirando entera**.  Y es la mitad de la respuesta: cuando el
     * juego te para, lo primero que hace falta saber es de que carta viene -
     * un nombre suelto dentro de un parrafo no basta, y menos con un disparo
     * que no has lanzado tu.  Es lo que el escritorio pone en su cartel central
     * (`PromptBanner`).
     *
     * Solo con una pregunta de verdad: con el volcado rutinario de prioridad va
     * a null, o seria un cromo plantado en la barra todo el rato senyalando
     * algo que ya paso.
     */
    val cartaDelPrompt: CardBrief? = null,
    /**
     * EL REGISTRO DE LA PARTIDA, o null si no se esta mirando.
     *
     * Va en el retrato - y no se pide aparte - por lo mismo que [zonaAbierta]:
     * asi **se actualiza solo** mientras esta abierto.  Y solo se rellena
     * cuando esta abierto, porque son cientos de lineas y construirlas en cada
     * repintado seria trabajo tirado el 99% del tiempo.
     */
    val registro: List<LineaDeRegistro>? = null,
    /** Con el registro detallado puesto (decision 342), todo como texto para copiarlo. */
    val registroParaCopiar: String? = null,
    /**
     * POR QUE EL MOTOR NO TE DEJA TERMINAR.
     *
     * Sale de `IGuiGame.message` y de `flashIncorrectAction`, que aqui se
     * estaban tirando a un cartel generico y a la basura respectivamente.  Es
     * la respuesta a un caso muy concreto de jugar: *"le doy a OK y no pasa
     * nada"* - porque te han puesto goad a todas las criaturas, o porque una
     * amenaza necesita dos bloqueadores.
     *
     * Va en la barra de accion y **no en un dialogo**: es un aviso al lado del
     * boton que acabas de pulsar, no una pregunta.  Un dialogo modal aqui
     * obligaria a cerrarlo antes de poder arreglar lo que el aviso dice.
     */
    val porQueNo: String = "",
    /**
     * EL RIVAL QUE SE ESTA VIENDO, por su id.  -1 si no hay ninguno.
     *
     * **Commander se juega hasta a cuatro, y partir la pantalla en cuatro mesas
     * dejaria las cartas ilegibles.**  Asi que se ensenya un rival cada vez y
     * se cambia con pestanyas, que es exactamente lo que hace el escritorio
     * (`OpponentTabs`) - y aqui ni siquiera existe la alternativa: en una
     * tablet no caben cuatro mesas ni apretandolas.
     *
     * Lo elige el motor por dos reglas, y las dos hacen falta:
     * al empezar el turno de un rival se pasa a su vista, y si el motor esta
     * esperando que elijas algo que esta en la mesa de otro, se pasa a esa -
     * eso ultimo no es comodidad, es lo unico que evita una partida bloqueada
     * en una pregunta que no se puede contestar.
     */
    val rivalVisto: Int = -1,
    /**
     * EL MOTOR ESPERA QUE TOQUES UN JUGADOR, no una carta.
     *
     * El caso claro: con tres o mas jugadores, quien gana el sorteo inicial
     * dice quien empieza, y el motor lo pide con *"(Click on the portrait)"*
     * **sin marcar ni una carta como elegible**.
     *
     * En una mesa de cuatro esto se convierte en un bloqueo de verdad: solo se
     * pinta la franja de UN rival, asi que a los otros dos no habria forma de
     * tocarlos y la partida se quedaria ahi para siempre.  Con esto encendido,
     * **las pestanyas hacen de retrato**: tocar una elige a ese jugador en vez
     * de cambiar de vista.
     */
    val eligiendoJugador: Boolean = false,
    /**
     * QUIENES VALEN (decision 265): los que el motor ofrece de verdad
     * (`forge.neo.match.PlayerPick`).  "Un rival elige una de las pilas" no te
     * admite a ti, y marcarte en verde era invitar a un toque que no hace nada.
     * Vacio = no se sabe (el invitado de una partida en red) y se marcan todos,
     * como antes.  Se pregunta con [puedeElegirse].
     */
    val jugadoresElegibles: Set<Int> = emptySet(),
    /**
     * EL MOTOR ESTA ESPERANDO QUE DECLARES ATACANTES.
     *
     * Cambia dos cosas de la mesa, y las dos existen por el mismo motivo:
     * `InputAttack` guarda un **defensor actual** y todo lo que toques ataca a
     * ese, mires a quien mires.
     *
     * 1. Tocar una pestanya elige ademas **a quien atacas**.
     * 2. Arrastrar una criatura sobre un jugador manda el jugador **primero**:
     *    el motor solo entiende "defensor, luego atacantes", nunca al reves.
     */
    val declarandoAtacantes: Boolean = false,
    /**
     * EL MOTOR ESTA ESPERANDO QUE DECLARES BLOQUEADORES.
     *
     * Hermano de [declarandoAtacantes], y por el mismo motivo: `InputBlock`
     * guarda un **atacante actual** y todo lo que toques se entiende referido a
     * el.  Arrastrar un bloqueador sobre un atacante tiene que mandar el
     * **atacante primero**.
     */
    val declarandoBloqueadores: Boolean = false,
    /**
     * Si las fichas indistinguibles se apilan con su "xN".
     *
     * Es un ajuste (`NeoSettings.stackCards`, el mismo del escritorio) y viaja
     * en el retrato en vez de leerse desde la pantalla por lo de siempre: el
     * fichero de ajustes se lee en el hilo del motor, y la pantalla solo pinta.
     */
    val apilarFichas: Boolean = true,
    /**
     * Si una baldosa de mesa se pinta como **tira de nombre + arte** en vez de
     * como el cromo entero encogido.
     *
     * Es un ajuste (`Ajustes.MESA_SOLO_ARTE`) y viene ENCENDIDO: al mismo alto,
     * el arte ocupa el triple y el nombre pasa de 4 dp a legible.  Quien
     * prefiera ver la carta entera lo apaga - hay quien lee el recuadro de
     * reglas de reojo, y con el pellizco la mesa se acerca.
     *
     * Viaja en el retrato por lo de siempre: el fichero de ajustes se lee en el
     * hilo del motor y la pantalla solo pinta.
     */
    val soloArte: Boolean = true,
    /** Con [soloArte], sin la tira del nombre sobre el dibujo (`Ajustes.MESA_SIN_NOMBRES`, decision 436). */
    val sinNombres: Boolean = false,
    /** Con [soloArte], la tira del nombre ENCIMA del dibujo y no sobre el (`Ajustes.MESA_NOMBRE`, decision 596). */
    val nombreEncima: Boolean = false,
    /** Con [soloArte], el marco del color de la carta (`Ajustes.MESA_MARCO_DE_COLOR`, decision 574). */
    val marcoDeColor: Boolean = true,
    /** La tira del nombre encima de cada carta de la mano (`Ajustes.MANO_NOMBRES`, decision 627). */
    val nombresEnMano: Boolean = true,
    /** La mano en abanico, o recta (`Ajustes.MANO_ABANICO`, decision 891). */
    val manoEnAbanico: Boolean = true,
    /** La carta de la mano bajo el dedo: su coste depende de una eleccion (decision 584). */
    val costeDepende: Boolean = false,
    /**
     * HACE FALTA CONFIRMAR PARA ENTRAR EN COMBATE.
     *
     * Es un ajuste (`Ajustes.CONFIRMAR_COMBATE`) y viaja en el retrato por lo
     * de siempre: el fichero de ajustes se lee en el hilo del motor y la
     * pantalla solo pinta.
     *
     * Lo que enciende no toca al motor ni a las reglas: **el primer toque sobre
     * el boton de accion, cuando acaba de aparecer una decision de combate, no
     * se manda**.  Sirve para "ya lo he visto".  Ver `AccionesContextuales`.
     */
    val confirmarCombate: Boolean = true,
    /** Tocar la mesa vacia pulsa el boton principal (`Ajustes.TOCAR_MESA_ACTUA`). */
    val tocarMesaActua: Boolean = false,
    /**
     * CUANTAS LLEVAS ELEGIDAS Y CUANTAS PIDE, o 0 si no hay eleccion abierta.
     *
     * El motor lo sabe (`countPickedSelectables` y `getSelectionMin`) y el
     * escritorio ya lo escribe en su cartel; aqui el mensaje decia *"elige tres
     * criaturas"* y **no se actualizaba nunca**, asi que despues de tocar dos
     * seguia diciendo exactamente lo mismo.
     */
    val elegidas: Int = 0,
    val necesarias: Int = 0,
    /** Cuantas deja elegir el motor como mucho (`getSelectionMax`), o 0. Para el "xN": decision 464. */
    val maximoElegir: Int = 0,
    /**
     * QUEDA ALGO QUE DECLARAR EN ESTE COMBATE, ahora mismo.
     *
     * ⚠️ **No es lo mismo que [declarandoAtacantes]**, y confundirlos hacia que
     * el boton mintiera.  Aquellos miran la FASE - que es lo que necesita el
     * arrastre, porque `InputAttack` guarda un defensor durante todo el paso -
     * y la fase **no termina al declarar**: despues sigues en ella con
     * prioridad, y ahi el boton ya no confirma un ataque, pasa prioridad.
     *
     * Esto mira el `Input` del motor, que es lo unico que sabe si queda algo
     * que decidir.  Lo leen la etiqueta del boton y la guardia de combate.
     */
    val decisionDeCombate: Boolean = false,
)

/**
 * Una linea del registro de la partida.
 *
 * @param cabeceraDeTurno si es el rotulo de un turno nuevo, que es lo que
 *   permite leer el registro hacia atras en vez de como un rio de lineas.
 * @param mia si te toca a ti o a una carta tuya.  Lo decide el motor por la
 *   carta que adjunta a la entrada, no por buscar tu nombre en el texto - eso
 *   es solo el respaldo.
 */
data class LineaDeRegistro(
    val texto: String,
    val cabeceraDeTurno: Boolean = false,
    val mia: Boolean = false,
    /**
     * LAS CARTAS DE LA LINEA (decision 399): la de la entrada en miniatura
     * delante, y los trozos del texto que son una carta, para tocarlos y verla.
     * Vacio = la linea de siempre, en texto.  Ver `forge.neo.match.LogCardLinks`.
     */
    val carta: CardBrief? = null,
    val trozos: List<TrozoDeRegistro> = emptyList(),
)

/** Un trozo de una linea del registro: texto, y la carta si es un nombre que se toca. */
data class TrozoDeRegistro(val texto: String, val carta: CardBrief? = null)

/**
 * UN ATAQUE: una criatura, a quien va y quien se le ha puesto delante.
 *
 * Existe porque el combate era **lo menos legible de la mesa**: las atacantes
 * se adelantaban un poco y las bloqueadoras tenian el borde azul, pero saber
 * cual bloquea a cual no habia forma - y eso es justo lo que hay que decidir
 * cuando el motor pide bloqueadores.
 *
 * ⚠️ **Aqui ponia que "en una tablet no hay sitio para flechas entre dos
 * franjas", y era falso** (12-09-2026, decision 80).  Las dos franjas estan una
 * encima de la otra: por ahi pasa la flecha.  Ahora se dibujan
 * (`FlechasDeCombate`) igual que en el escritorio (`CombatOverlay`) y que en
 * Arena, y este panel se queda como el resumen en palabras - que es lo unico
 * que sirve cuando el defensor esta en la mesa de un rival que no se esta
 * viendo.
 *
 * @param defensor a quien ataca: un jugador, un planeswalker, una batalla.  Ya
 *   en texto porque puede no ser una carta.
 * @param defensorJugador el id del jugador atacado, o -1 si el defensor no es
 *   un jugador.  Va **aparte del nombre** porque con el nombre no se puede
 *   dibujar: la flecha necesita saber a que barra de la mesa apuntar, y dos
 *   jugadores pueden llamarse igual.
 * @param defensorCarta el id de la carta atacada - un planeswalker, una batalla
 *   -, o -1.  Lo mismo: es lo que convierte "ataca a Nissa" en una flecha que
 *   llega hasta Nissa.
 * @param bloqueadores los que la paran AHORA.  Vacio no basta para decir que
 *   pasa sin bloquear: mira [pasaSinBloquear].
 * @param yaBloqueada la bloquearon en este combate, aunque sus bloqueadores ya
 *   hayan muerto (decision 187): sigue bloqueada y no pega.
 */
data class Enfrentamiento(
    val atacante: CardOnTable,
    val defensor: String,
    val defensorJugador: Int = -1,
    val defensorCarta: Int = -1,
    val bloqueadores: List<CardOnTable> = emptyList(),
    val yaBloqueada: Boolean = false,
) {
    /** Si el golpe entra: la informacion mas importante de toda la fase. */
    val pasaSinBloquear: Boolean get() = bloqueadores.isEmpty() && !yaBloqueada
}

/**
 * UN CONTADOR, con el color que le pone el motor.
 *
 * El color NO se elige aqui: sale de `CounterType.getRed/Green/Blue()`, que es
 * lo mismo que hace el escritorio (`CardNode.pill`).  Una lista nuestra de
 * contadores se quedaria corta en la proxima carta rara que salga.
 *
 * @param texto ya abreviado: "+3" para los +1/+1, "-2" para los -1/-1, el
 *   numero suelto para la lealtad, y "n nombre" para el resto.
 */
data class Contador(
    val texto: String,
    val color: Int,
    val destacado: Boolean = false,
    /**
     * Para la ampliacion (decision 704): «Contador +1/+1 ×1» y lo que hace
     * (`forge.neo.card.CounterHelp`).  [texto] es el corto de la pastilla
     * («+1», «1 STUN»), que en la ampliacion no se entendia.
     */
    val nombre: String = "",
    val ayuda: String = "",
)

/**
 * UNA PASTILLA DE LA RESERVA DE MANA.
 *
 * @param mascara la de [Mana] (WUBRG); **0 es el incoloro**.
 * @param restringido cuantos de esos solo se pueden gastar como dice su carta
 *   (Shang-Chi, Karolina Dean: decision 782).  Se pintan en ambar.
 * @param ayuda lo que se lee al mantenerla pulsada (`RestrictedMana.describe`,
 *   del jar: el mismo texto que el globo del escritorio); vacia sin restriccion.
 */
data class ManaFlotante(
    val mascara: Int, val cuantos: Int,
    val restringido: Int = 0, val ayuda: String = "",
)

/**
 * UNA ZONA QUE SE ESTA MIRANDO.
 *
 * Existe porque en tactil **no hay sitio fijo donde poner un cementerio**.  El
 * escritorio tiene paneles de zona siempre a la vista; aqui la mesa ya reparte
 * el alto entre dos jugadores, su mano y los botones, y una columna mas dejaria
 * las cartas ilegibles.  Asi que la zona se abre cuando se pide y se va cuando
 * se cierra, que ademas es como se mira un cementerio de verdad.
 *
 * @param cartas en el orden que las da el motor.  No se reordenan: el orden de
 *   un cementerio o de un exilio **significa algo** para unas cuantas cartas.
 */
data class ZonaAbierta(
    val jugador: String,
    val zona: String,
    val cartas: List<CardOnTable>,
    /**
     * Las zonas que el motor ha abierto a la vez, si son mas de una: los
     * cementerios de todos con The Scarab God (decision 151).  Vacia = no hay
     * pestanyas.
     */
    val pestanyas: List<PestanyaDeZona> = emptyList(),
    /**
     * Esta zona la ha abierto EL MOTOR (`openZones`/`tempShowZones`), no el
     * jugador mirando por curiosidad - un hechizo que apunta a una carta
     * oculta (Regrowth, Eternal Witness, Unearth...) necesita que esa carta se
     * pueda TOCAR, no solo mirar.  Cambia dos cosas: las cartas responden a
     * `onTocarCarta` ademas de a la ampliacion, y tocar FUERA del panel no lo
     * cierra - hay (casi siempre) un hilo del motor esperando una respuesta,
     * la misma regla que el dialogo de elegir (decision 15/28).
     */
    val puedesElegir: Boolean = false,
    /**
     * La abrio el MOTOR y **hay un hilo suyo esperando** una respuesta.
     *
     * Se separa de [puedesElegir] porque ya no son la misma cosa: una zona
     * tambien se puede tocar cuando eres TU quien va a lanzar una carta desde
     * ella (Gravecrawler desde el cementerio, un flashback, una aventura
     * exiliada).  Ahi las cartas responden igual, pero **cerrar tocando fuera
     * si vale**: no hay nadie esperando, solo estabas mirando lo que puedes
     * hacer.  Confundirlas dejaba el visor sin forma de cerrarse.
     */
    val delMotor: Boolean = false,
    /**
     * Es la MANO DE UN RIVAL (decision 933): las tapadas se pintan con su funda
     * y no responden, y tocar una vista la amplia en vez de jugarla.
     */
    val manoAjena: Boolean = false,
    val funda: Int = -1,
    val fundaId: String? = null,
    /** El titulo entero, cuando no es una zona: lo que queda en tu mazo (decision 950). */
    val titulo: String? = null,
)

/**
 * Lo que el motor deja pulsar ahora mismo.
 *
 * **Las etiquetas las manda el motor** ("OK", "Pasar", "Terminar", "No
 * bloquear", "Auto"...) y se ensenyan tal cual en vez de un "Aceptar"
 * generico: leer el boton tiene que bastar para saber que va a pasar.  Es la
 * regla de "nunca dejar al jugador sin saber que se espera de el" (seccion 7).
 */
/** Un pago de mana en curso (decision 392): lo que falta ("{3}{G}{B}") y de que carta. */
data class Pagando(val coste: String, val carta: String)

data class Botones(
    val ok: String = "",
    val okActivo: Boolean = false,
    val cancelar: String = "",
    val cancelarActivo: Boolean = false,
    /**
     * "RESOLVERLO TODO (6)" (decision 274): cuantas cosas resolveria, o 0 si no
     * toca ofrecerlo.  Lo decide el escritorio (`forge.neo.match.ResolveAll`).
     */
    val resolverTodo: Int = 0,
    /** "Si a todo (N)" en la pregunta de un disparo opcional tuyo (decision 471); 0 = no sale. */
    val siATodo: Int = 0,
    /**
     * "Deshacer (2)" cuando el motor lo ofrece y el ajuste lo saca al menu
     * (decision 391): el segundo boton dice entonces "Fin de turno" siempre, y
     * deshacer va en el menu.  null = no hay nada que deshacer, o va en el boton.
     */
    val deshacerEnMenu: String? = null,
    /** El segundo boton es nuestro "Fin de turno", no el Deshacer del motor. */
    val finDeTurno: Boolean = false,
    /**
     * Devolviendo cartas de un mulligan (decision 815): el "Auto" del motor no
     * sale - mandaba al fondo las primeras de la mano - y OK dice "Confirmar".
     * Lo reconoce el jar (`forge.neo.match.MulliganTuck`).
     */
    val devolviendoCartas: Boolean = false,
) {
    val hayAlguno: Boolean get() = ok.isNotBlank() || cancelar.isNotBlank()
}

/** Cuantas cosas hay de verdad en la pila: una fila puede juntar varias iguales. */
val List<StackSnapshot>.objetos: Int get() = sumOf { it.veces }

data class PlayerSnapshot(
    val id: Int,
    val nombre: String,
    val vida: Int,
    val esIA: Boolean,
    val haPerdido: Boolean,
    val veneno: Int,
    val mano: Int,
    /**
     * CUANTAS CARTAS DE SU MANO VES (decision 260): Sen Triplets, Telepathy...
     * Solo de los rivales; lo decide el motor (`mayView`).  Con alguna, su
     * monton de la mano se puede tocar y abre la mano con esas boca arriba.
     */
    val manoVisible: Int = 0,
    val biblioteca: Int,
    val cementerio: Int,
    val exilio: Int,
    /** Cartas de TU banquillo (decision 861); 0 si el mazo no lleva o es de otro. */
    val banquillo: Int = 0,
    /**
     * La carta de ARRIBA de tu biblioteca, SOLO si el motor te deja mirarla
     * (Bolas's Citadel y familia).  Null casi siempre: la biblioteca es
     * informacion oculta.  Cementerio y exilio no tienen equivalente: van boca
     * abajo y se miran abriendolos (decision 142).
     */
    val cimaBiblioteca: CardOnTable? = null,
    /** La funda que le reparte el motor (`getSleeveIndex`); la tuya sale de Personalizar. */
    val funda: Int = -1,
    /** La funda IMPORTADA que le elegiste a este rival (`file:x`, decision 635), o null. */
    val fundaId: String? = null,
    /**
     * La cara que le elegiste a este rival en "Contra quien juegas" (decision
     * 197): `sprite:avatar:N` o `file:<nombre>`.  Null = sin cara, como siempre.
     */
    val cara: String? = null,
    /**
     * Cuantos permanentes tiene en la mesa.
     *
     * Va aparte de [campo] porque las pestanyas de rival lo necesitan **de
     * todos** los jugadores, y de los que no se estan viendo el retrato no trae
     * el campo (ver [ligero]): retratar sesenta permanentes por rival sesenta
     * veces por segundo, para pintar un numero, es trabajo tirado.
     */
    val enJuego: Int = 0,
    /** La identidad de color de sus comandantes.  Tinye toda su franja. */
    val colores: Int,
    /**
     * LAS PALABRAS CLAVE DEL JUGADOR: lo que le pasa a EL, no a sus cartas.
     *
     * *"No puedes perder la partida"*, *"te saltas tu paso de robar"*,
     * *"tienes la mano al descubierto"*, maleficio... Son efectos que cambian
     * por completo lo que se puede hacer y **no estaban en ninguna parte**: la
     * carta que los da puede estar en la mesa del rival, o ser un emblema, o
     * haberse ido ya.
     *
     * Las publica `PlayerView.getKeywords()` y las leen las dos interfaces
     * oficiales. Aqui no se leian.
     */
    val palabras: List<String> = emptyList(),
    val comandantes: List<CardOnTable>,
    /**
     * LA ZONA DE MANDO, tal cual la da el motor.
     *
     * No es lo mismo que [comandantes]: aquello son tus comandantes **esten
     * donde esten** (en juego, en el cementerio, exiliados), y esto es lo que
     * hay AHORA en la zona.  Trae ademas emblemas y efectos sueltos, que son
     * estado de la partida que de otro modo no se ve en ningun sitio.
     *
     * Las dos listas hacen falta: con la primera se sabe **donde** esta tu
     * comandante, y con la segunda si se puede lanzar desde el mando.
     */
    val mando: List<CardOnTable> = emptyList(),
    /**
     * El danyo de comandante mas alto que ha recibido este jugador de UN solo
     * comandante.  A 21 se pierde, y hasta ahora eso no se veia en ninguna
     * parte: es una forma de perder la partida invisible.
     */
    val danoComandante: Int = 0,
    val campo: List<CardOnTable>,
    /**
     * LAS ZONAS DESDE LAS QUE PUEDES LANZAR ALGO AHORA MISMO.
     *
     * Nombres de `ZoneType` ("Graveyard", "Exile", "Command", "Library").
     * Solo del asiento propio.
     *
     * Existe para que el contador de esa zona **avise**: sin esto, que se pueda
     * lanzar Gravecrawler desde el cementerio es informacion que solo tiene
     * quien ya sabe que existe, y lo que se descubre tocando no se descubre.
     * Quien decide que hay ahi dentro es el motor entero
     * (`PlayerView.getFlashback()`), no una lista nuestra de mecanismos.
     */
    val zonasConJugable: Set<String> = emptySet(),
    /** Si este asiento es el nuestro.  Solo el nuestro ensenya su mano. */
    val esLocal: Boolean = false,
    /**
     * A ESTE JUGADOR VAN A ATACAR LAS CRIATURAS QUE TOQUES AHORA.
     *
     * Es el "defensor actual" de `InputAttack`, y **el motor ya lo publica**:
     * cada vez que cambia, marca al nuevo con `setHighlighted` y apaga a los
     * demas.  Lo estabamos tirando.
     *
     * Sin esto, repartir un ataque entre dos rivales es imposible de hacer con
     * confianza: declaras perfectamente, solo que contra quien no era, y no hay
     * forma de darse cuenta hasta que pega.
     */
    val esDefensorActual: Boolean = false,
    /**
     * SI TIENE LA PRIORIDAD (Discord, 24-10-2026: *"a better signal for who has
     * priority"*).  La marca el motor (`PhaseHandler`); la chapa y la ficha la
     * pintan con `PuntoDePrioridad`.
     */
    val tienePrioridad: Boolean = false,
    /**
     * LA MANO, y solo la del jugador local.
     *
     * Va aparte de [mano] - que es cuantas cartas hay - porque de los rivales
     * solo se sabe el numero, y ese numero SI se ensenya.  Quien decide que se
     * puede ver no somos nosotros: es `mayView()` del motor.
     */
    val cartasEnMano: List<CardOnTable> = emptyList(),
    /**
     * Lo que puedes lanzar desde el cementerio o el exilio, para ensenyarlo
     * desvaido al final de la mano (decision 571).  Vacio con el ajuste
     * apagado, y siempre en los rivales.
     */
    val cartasDeFuera: List<CardOnTable> = emptyList(),
    /**
     * ESTE RETRATO VIENE SIN CAMPO NI MANO.
     *
     * Es el de un rival que ahora mismo no se esta viendo: de el solo se pintan
     * su pestanya (nombre, vida, cuantas cartas) y nada mas.  Retratar el campo
     * entero de tres rivales en cada repintado seria construir ciento ochenta
     * cartas sesenta veces por segundo para no pintar ninguna.
     *
     * Lo lleva el retrato y no se deduce del campo vacio a proposito: un rival
     * **puede** tener la mesa vacia de verdad, y confundir las dos cosas
     * pintaria "no tiene nada" donde lo correcto es "no lo estas mirando".
     */
    val ligero: Boolean = false,
    /**
     * SUS CRIATURAS SIN GIRAR, aunque el retrato sea [ligero]: la fila del
     * reparto del ataque las ensenya de TODOS los rivales, y el que no se esta
     * viendo es justo el que no trae su campo (decision 836).
     */
    val criaturasSinGirar: Int = 0,
    /**
     * ESTE JUGADOR TIENE ALGO QUE EL MOTOR DEJA ELEGIR AHORA MISMO.
     *
     * Existe **para los retratos ligeros**, que es donde no se puede deducir:
     * de un rival que no se esta viendo el retrato no trae el campo, o sea que
     * su ficha no tendria forma de saber que la carta que el motor esta
     * pidiendo esta ahi dentro.
     *
     * El motor cambia solo de rival a la vista cuando eso pasa
     * ([rivalVisto], regla 1), asi que esto no evita ningun bloqueo - lo que
     * hace es **decir por que la mesa acaba de cambiar sola**, y marcar a quien
     * mirar cuando hay mas de un rival con algo elegible.
     */
    val tieneElegible: Boolean = false,
    /**
     * LA RESERVA DE MANA FLOTANTE.  Solo lo que hay, nunca ceros.
     *
     * Faltaba entero, y se nota en cuanto una tierra produce dos manas o se
     * lanza algo con {X}: *"tampoco veo el mana flotante que tengo"*.  Sin
     * esto, el mana que se queda en la reserva es invisible hasta que se vacia
     * al final de la fase, o sea que se pierde sin enterarte.
     *
     * OJO: `PlayerView.getMana(color)` es la RESERVA, no lo que podrias
     * producir.  Fuera de un pago casi siempre esta vacia, y eso es correcto.
     */
    val mana: List<ManaFlotante> = emptyList(),
    /**
     * EL ESTADO ENTERO, tal y como lo escribe el motor (decision 461):
     * `PlayerView.getDetails()` - vidas, veneno, mano y su maximo, tierras
     * jugadas, robadas, turnos extra, palabras clave y el dano de comandante -,
     * ya traducido.  Solo para el detalle que sale al tocar la chapa.
     */
    val detalles: String = "",
    /** Hechizos lanzados este turno: suyos y de todos (lo que cuenta la tormenta); -1 = no se sabe. */
    val hechizos: Int = -1,
    val hechizosTodos: Int = -1,
    /**
     * Los contadores del jugador: energia, experiencia, radiacion, entradas...
     *
     * El veneno va aparte ([veneno]) porque es el unico que hace perder la
     * partida y se pinta con su propio aviso.
     */
    val contadores: List<Contador> = emptyList(),
    /**
     * QUIEN TE ESTA JUGANDO EL TURNO (Mindslaver y compania), o vacio.
     *
     * Pasa poquisimo, y **justo por eso hay que decirlo**: sin un cartel, lo
     * que el jugador ve es que la partida se mueve sola.
     */
    val controladoPor: String = "",
    /**
     * SU EQUIPO, con mas de dos lados (decision 773; Discord, 04-12-2026, en un
     * 2v2v2: *"it's not easy to determine each team"*).  -1 en todos contra
     * todos; 0 el tuyo, 1.. los demas por orden de asiento.  Lo decide
     * `NeoTeams.teamSlot` del jar, como el escritorio, y el color sale de
     * `NeoTeams.TEAM_COLORS`.
     */
    val equipo: Int = -1,
    /** Si juega de tu lado (`NeoTeams.isAlly`): su chapa dice ALIADO en vez de EQUIPO N. */
    val aliado: Boolean = false,
) {
    /** El color de su equipo, o null sin equipos. */
    val colorDeEquipo: androidx.compose.ui.graphics.Color?
        get() = if (equipo < 0) null else androidx.compose.ui.graphics.Color(
            0xFF000000.toInt() or forge.neo.match.NeoTeams.TEAM_COLORS[equipo % forge.neo.match.NeoTeams.TEAM_COLORS.size])

    /**
     * TRES FILAS, no dos: criaturas, permanentes y tierras.
     *
     * Es el reparto del escritorio (`PlayerField`), y la tercera fila no es un
     * lujo: con dos, las diez tierras de Commander se mezclaban con los
     * encantamientos y los artefactos en la misma fila y **el resultado era
     * ilegible** - se ve en las capturas, catorce cartas seguidas donde no se
     * distingue una tierra de un equipo.  Separarlas cuesta una fila y ordena
     * la mitad de la mesa.
     *
     * Se calcula aqui y no en la pantalla para que las filas se partan por el
     * mismo sitio siempre.
     */
    val criaturas: List<CardOnTable> get() = campo.filter { it.esCriatura }
    val permanentes: List<CardOnTable> get() = campo.filter { !it.esCriatura && !it.esTierra }
    /**
     * Juntas por el color que dan y luego por nombre, no en el orden en que se
     * jugaron (decision 309): sin apilar, bosque - pantano - pantano - bosque
     * obligaba a contarlas una a una.  Estable: dos iguales siguen en su orden.
     */
    val tierras: List<CardOnTable> get() = campo.filter { !it.esCriatura && it.esTierra }.sortedBy { it.ordenTierra }
}

/**
 * Una carta EN LA MESA.  Su identidad ([carta]) mas lo que le esta pasando.
 *
 * Separado de [CardBrief] a proposito: lo de la carta no cambia en toda la
 * partida y lo de la mesa cambia cada turno.  Juntarlos obligaria a reconstruir
 * la identidad entera - tipo, coste, colores - cada vez que algo se gira.
 */
data class CardOnTable(
    val id: Int,
    val carta: CardBrief,
    val girada: Boolean = false,
    val enfermo: Boolean = false,
    val atacando: Boolean = false,
    val bloqueando: Boolean = false,
    val dano: Int = 0,
    val bocaAbajo: Boolean = false,
    val comandante: Boolean = false,
    val ficha: Boolean = false,
    /**
     * Provocada (decision 577, Discord: *"a visual indicator showing when a
     * creature is goaded"*).  Solo el icono; quien la provoco, al ampliarla.
     */
    val provocada: Boolean = false,
    /** Fuerza y resistencia ACTUALES, con los contadores ya aplicados. */
    val fuerza: Int = 0,
    val resistencia: Int = 0,
    /**
     * LAS IMPRESAS, o null si no se sabe (una ficha, algo boca abajo).
     *
     * Solo sirven para el color, como en Arena: un 5/5 que es un 2/2 con dos
     * auras encima se ve igual que uno de serie, y no lo es - se desinfla en
     * cuanto le quitan un aura.  Ver [colorDeFuerza].
     */
    val fuerzaImpresa: Int? = null,
    val resistenciaImpresa: Int? = null,
    val esCriatura: Boolean = false,
    /** Para partir el campo en tres filas.  Ver [PlayerSnapshot.tierras]. */
    val esTierra: Boolean = false,
    /**
     * Por donde va en la fila de tierras: el color que DA y el nombre
     * (`forge.neo.card.LandOrder`, del escritorio).  "" si no es tierra.
     */
    val ordenTierra: String = "",
    /**
     * Con «Apilar las tierras por el maná que dan» (decision 762): lo que da al
     * girarla (`forge.neo.card.LandOrder.manaStackKey`, del escritorio), y la
     * pila la junta con otras de nombre distinto que dan lo mismo.  null si no
     * esta encendido o si esta tierra hace algo mas que dar mana.
     */
    val pilaPorMana: String? = null,
    /**
     * DESPLAZADA DE FASE: sigue en el campo pero **es como si no existiera**.
     *
     * No ataca, no bloquea, no se puede senyalar y no recibe nada.  Sin
     * pintarlo, el sintoma es *"una criatura mia no hace nada y no hay forma de
     * saber por que"* - se ve igual que una sana.  Las dos interfaces oficiales
     * pintan un simbolo; aqui se apaga y se le pone el marco a rayas.
     */
    val fueraDeFase: Boolean = false,
    /**
     * LO QUE LLEVA ENCIMA: equipamientos, auras, fortificaciones.
     *
     * **Faltaba, y era la peor ceguera de la mesa:** reportado jugando, *"tenia
     * dos o tres equipamientos equipados a mi comandante y no lo veia en
     * ningun lado"*.  Antes cada equipo ocupaba su propio hueco en la fila de
     * permanentes, o sea que lo unico que se veia era que habia un equipo
     * por ahi suelto - no a QUIEN estaba pegado, que es la mitad de lo que
     * significa un equipo.
     *
     * Van con la carta anfitriona y **no ocupan hueco propio**, igual que en
     * Arena y que en el escritorio (`CardStackNode.setAttachments`).  Quien
     * decide que esta pegado a que es el motor (`getAttachedCards()`), que
     * ademas publica las dos direcciones: asi un aura del RIVAL sobre una
     * criatura tuya tambien se ve donde toca.
     */
    val enganchadas: List<CardOnTable> = emptyList(),
    /** Con las que ha mutado, sin la de arriba (`MutatePile`, del jar; decision 954).  Solo salen al ampliarla. */
    val mutadas: List<CardOnTable> = emptyList(),
    /**
     * Los contadores que lleva encima, ya abreviados y con su color.
     *
     * Una criatura 2/2 con tres +1/+1 se pinta 5/5 - eso ya se hacia - pero
     * **no se veia POR QUE**, y la diferencia importa: los contadores
     * sobreviven a un efecto que quite las auras y los -1/-1 no se curan al
     * final del turno.  Lo mismo con la lealtad de un planeswalker, que hasta
     * ahora no se veia en ninguna parte.
     */
    val contadores: List<Contador> = emptyList(),
    /**
     * LO QUE ESTA CARTA TIENE EXILIADO *"hasta que salga del campo"*.
     *
     * Media Commander hace esto (*Grasp of Fate*, *Leyline Binding*) y sin
     * pintarlo no hay forma de saber **quien retiene que**: la criatura
     * desaparece y no queda rastro de donde esta ni de como recuperarla.
     */
    val seLlevoExiliado: List<String> = emptyList(),
    /**
     * Los ids de lo que tiene exiliado (las dos listas del motor), solo para no
     * apilarla con una gemela que no lo tiene (decision 566).  No se pinta.
     */
    val atadas: String = "",
    /** Quien la tiene exiliada a ella.  El inverso del anterior. */
    val exiliadaPor: String = "",
    /** Con quien esta emparejada (almas gemelas). */
    val emparejadaCon: String = "",
    /** De que carta es copia, si es un clon. */
    val copiaDe: String = "",
    /**
     * LOS MARCADORES DE LA CARTA: en que habitacion esta, su nivel de Clase,
     * su nivel del Anillo, su engranaje, sus luces de atraccion.
     *
     * Los publica el motor en `CardView.getMarkerText()` y **no se pintaban en
     * ninguna parte**.  Al escritorio le paso lo mismo y lo tuvo que anyadir
     * despues: *"nivel de Clase, nivel del Anillo y habitacion actual no se
     * veian"*.  Es estado de juego que decide lo que hace la carta, y sin verlo
     * hay que llevarlo de cabeza.
     */
    val marcadores: List<String> = emptyList(),
    /**
     * LO ELEGIDO para la carta (decision 335): en la mesa va como un marcador
     * mas, con el valor solo ("Elf"); esto es lo mismo con su rotulo
     * ("Tipo de criatura: Elf") para la carta ampliada.  Ver
     * `forge.neo.card.ChosenValues`.
     */
    val elegido: String = "",
    val elegidoLineas: List<String> = emptyList(),
    /**
     * Cuantas criaturas le han salido al paso.  Solo si [atacando].
     *
     * **Cero con [atacando] a true significa "pasa sin bloquear"**, que es el
     * dato que decide si recibes el golpe o no.
     */
    val bloqueadaPor: Int = 0,
    /**
     * La bloquearon en este combate y sus bloqueadores ya no estan: con
     * [bloqueadaPor] a cero NO pasa sin bloquear (decision 187).
     */
    val yaBloqueada: Boolean = false,
    /** A quien bloquea esta carta, por su nombre.  Solo si [bloqueando]. */
    val bloqueaA: String = "",
    /**
     * LAS PALABRAS CLAVE QUE DECIDEN UN COMBATE: volar, tocar mortal, arrollar,
     * dan~o primero, vinculo vital, amenaza...
     *
     * Es el hueco mas grande que le quedaba a la mesa, y se ve claro con un
     * ejemplo: te atacan con un 2/2 y tienes un 3/3 para bloquear. Si el 2/2
     * tiene toque mortal, bloquear regala tu criatura; si tiene arrollar y no
     * bloqueas, pasan 2. Nada de eso se ve en la imagen de Scryfall cuando la
     * palabra clave **se la ha dado un aura**, y con la imagen impresa delante
     * lo que se lee es mentira.
     *
     * Hasta hoy habia que ampliar carta por carta en mitad del combate. Cuales
     * son "las que deciden" lo elige `CardKeywords.combat`, en el escritorio y
     * a mano: es una decision de interfaz - que cabe en un cromo -, no una
     * regla de Magic, y el motor no publica esa pregunta porque no es suya.
     */
    val combate: List<String> = emptyList(),
    /**
     * EL ICONO DE FORGE de cada palabra de [combate] (decision 642): titulo ->
     * `FSkinProp` (`IMG_ABILITY_FLYING`).  Solo las que Forge dibuja; las demas
     * siguen con su letra.  Lo decide `CardKeywords.combatIcons` del jar.
     */
    val iconosCombate: Map<String, String> = emptyMap(),
    /**
     * A quien ataca: el jugador, un planeswalker, una batalla.  Solo si
     * [atacando].  En texto porque el defensor puede no ser una carta.
     */
    val ataca: String = "",
    /**
     * EL MOTOR ESTA ESPERANDO QUE ELIJAS ESTA.  Sale de `setSelectables`.
     *
     * Es la diferencia entre una mesa y un cuadro: sin esto, cuando el motor
     * pide "elige una criatura" no hay forma de saber cuales valen, y tocar la
     * equivocada no hace nada ni dice por que.
     */
    val seleccionable: Boolean = false,
    /**
     * YA LA HAS ELEGIDO, y el motor sigue esperando mas.
     *
     * Faltaba, y se ve en cuanto una carta pide **varios** objetivos: reportado
     * jugando con un *Agent of Treachery* duplicado, que pide **dos** criaturas
     * de un rival - *"no tenia feedback de cuando seleccionaba una"*. Tocabas
     * una, no cambiaba nada en pantalla, y no habia forma de saber si habia
     * contado o si habias fallado el toque.
     *
     * Lo publica el motor desde siempre: `InputSelectEntitiesFromList` marca lo
     * que lleva elegido con `setHighlighted`, que es lo mismo que lee el
     * escritorio (`NeoMatchUI.nextUnpickedSelectable`). Aqui se estaba tirando.
     *
     * ⚠️ **No se puede guardar con `isSelecting`**, aunque lo parezca: eso
     * pregunta si hay `setSelectables` puestos, y solo los publican DOS de los
     * inputs del motor.  Convocar o quitar contadores para pagar marcan lo
     * elegido y no publican nada, asi que con esa guardia esas elecciones se
     * veian igual que no haber tocado nada.  Lo unico que se descuenta es el
     * combate, donde `setHighlighted` significa otra cosa (ver
     * `AndroidMatchUI.retratar`).
     *
     * Ademas de verse, **parte las pilas de repetidas**: ver `claveDePila`.
     */
    val elegida: Boolean = false,
    /**
     * EL ATACANTE AL QUE LE ESTAS PONIENDO BLOQUEADORES (decision 728, Discord
     * 25-11-2026: *"a clear outline around which attacking creature is
     * currently being asked for blockers"*).  `InputBlock` lo marca con
     * `setHighlighted` y lo nombra en el prompt con su id ("Azorius Arrester
     * (6)"), que en pantalla no lleva a ninguna parte: con dos atacantes del
     * mismo nombre no habia forma de saber cual era.  [elegida] lo descarta a
     * proposito (en combate significa otra cosa); esto es esa otra cosa.
     */
    val atacanteActual: Boolean = false,
    /**
     * UNA PAREJA DEL BLOQUEO, MIENTRAS LO DECLARAS (decision 732, Discord
     * 26-11-2026: *"both blocked attacker and blocking defender(s) should not
     * only share the same glow but also come to the top of any other cards
     * while the blocking is being adjusted"*).  Un atacante que ya tiene
     * bloqueadores, o una criatura que bloquea, solo mientras el motor te pide
     * los bloqueos.  Llevan el color de la flecha de bloqueo y van encima de
     * las demas de su fila: con las atacantes del rival adelantadas encima de
     * sus otras criaturas, un brillo y una flecha del mismo dorado en dos
     * cartas distintas se leian como "esta bloquea a la de debajo".
     */
    val emparejada: Boolean = false,
    /**
     * SI ALGO DE LA PILA LE APUNTA (decision 576, Discord 29-10-2026): Erode a
     * una de dos fichas de Soldado apiladas, Pyromancer Ascension lo copia, y
     * al elegir objetivo nuevo para la copia tocar la pila mandaba la de
     * delante - la MISMA del original -, y la copia se quedo sin objetivo.
     * Va dentro de `claveDePila`: la apuntada sale de la pila con su flecha.
     */
    val apuntada: Boolean = false,
    /**
     * En que zona esta, con el nombre del motor (`Command`, `Battlefield`...).
     *
     * Solo lo usa la zona de mando, y para lo unico que de verdad importa en
     * Commander: **donde esta tu comandante**.  Vacia si el motor no lo dice.
     */
    val zona: String = "",
    /**
     * EL IMPUESTO DE COMANDANTE: lo que cuesta de mas lanzarlo otra vez.
     *
     * Son dos genericos por cada vez que se ha lanzado antes, y decide si se
     * juega o no.  El motor lleva la cuenta (`getCommanderCast`); nosotros solo
     * la ensenyamos, porque de cabeza se lleva mal a partir de la tercera.
     */
    val impuesto: Int = 0,
    /**
     * Podrias usarla ahora mismo.  Sale de `setWeaklySelectable`.
     *
     * Distinto de [seleccionable]: aquello es "el motor no sigue hasta que
     * elijas una de estas"; esto es "podrias".  El motor lo calcula solo y lo
     * manda; el escritorio lo estuvo tirando a la basura durante meses.
     */
    val jugable: Boolean = false,
    /**
     * Una tierra jugable que, jugada AHORA, entraria girada (decision 707,
     * `forge.neo.card.EntersTapped`): su borde de jugable va discontinuo.
     */
    val entraGirada: Boolean = false,
    /**
     * La giraria "Auto" para lanzar la carta que tienes bajo el dedo
     * (`AndroidMatchUI.preverPago`).  Una pista, no una orden.
     */
    val porPagar: Boolean = false,
    /**
     * Cuantas de SU MONTON giraria "Auto" (decision 710): en una pila de ocho
     * Montanyas el borde ambar no dice si gira una o las ocho.  Solo lo pone
     * [apilarIguales] en la cara de una pila; 0 en una carta suelta.
     */
    val porPagarEnPila: Int = 0,
)

/**
 * UNA ENTRADA DE LA PILA.
 *
 * **Se amplio el 11-09-2026 porque la pila decia el NOMBRE y nada mas.**  Ver
 * "Bello, Bard of the Brambles" ahi puesto no distingue el hechizo de su
 * disparo, ni dice a quien apunta, ni si le han pagado un kicker.  Todo eso lo
 * publica el motor en `StackItemView` y se estaba tirando.
 */
data class StackSnapshot(
    /** Que hace, redactado por el propio script de la carta (`getText`). */
    val texto: String,
    val fuente: String,
    val quien: String,
    val colores: Int,
    /**
     * LOS COSTES OPCIONALES que le han pagado: kicker, escalada, exceso...
     *
     * El motor lo publica **aparte de la descripcion**
     * (`getOptionalCostString`), asi que no esta en el texto y sin leerlo no
     * hay forma de saberlo.  Es la respuesta a *"un hechizo del rival hace mas
     * de lo que dice su texto"*.
     */
    val costesOpcionales: String = "",
    /** Cuanto vale la X pagada, o null si no lleva X (decision 457, `StackX`). */
    val valorX: Int? = null,
    /** De cuanto es un disparo, ya escrito ("X = 14"), o null (decision 937, `StackAmounts`). */
    val cantidad: String? = null,
    /** A quien apunta: cartas y jugadores, ya en texto. */
    val objetivos: List<String> = emptyList(),
    /**
     * Lo que se puede recordar de esto, si es una habilidad (decision 152).
     * Nulo = nada: un hechizo, o una habilidad sin llave.
     */
    val recordar: RecordarDePila? = null,
    /** Los mismos objetivos por id del motor, para dibujarles la flecha (decision 151). */
    val idsCartasObjetivo: List<Int> = emptyList(),
    val idsJugadoresObjetivo: List<Int> = emptyList(),
    /** Si es un disparo y no un hechizo lanzado.  Cambia como se lee. */
    val esDisparo: Boolean = false,
    /**
     * CUANTAS IGUALES SEGUIDAS junta esta fila (decision 274, Discord: *"collapse
     * similar triggers"*).  1 casi siempre; seis disparos del mismo
     * encantamiento son una fila con 6.  Lo decide el escritorio
     * (`forge.neo.match.StackGroups`).  Para contar lo que hay en la pila de
     * verdad, [objetos].
     */
    val veces: Int = 1,
    /**
     * SI ESE DISPARO ES OPCIONAL ("puedes...").
     *
     * Cambia lo que hay que hacer con el: uno obligatorio se resuelve solo y
     * uno opcional **va a preguntar**. Verlo en la pila es saber si viene un
     * dialogo o no, y con varias cosas encima es la diferencia entre esperar y
     * quedarse mirando.
     */
    val disparoOpcional: Boolean = false,
    /**
     * Si es una HABILIDAD y no el hechizo en si.
     *
     * Un hechizo se contrarresta con un contrahechizo y una habilidad activada
     * no: son dos cosas distintas en la pila y se veian iguales.
     */
    val esHabilidad: Boolean = false,
    /** La carta de la que viene, para poder ampliarla desde la pila. */
    val carta: CardBrief? = null,
    /**
     * El texto de reglas, solo en un PERMANENTE que se esta lanzando (decision
     * 789): de una criatura el motor dice "Creature 1 / 1" y nada de lo que
     * hace.  En un instantaneo, un disparo o una habilidad ya esta en [texto].
     */
    val reglas: String = "",
)

/**
 * Las fases, agrupadas COMO SE MIRAN y no como las nombra el motor.
 *
 * El motor tiene trece `PhaseType` y cinco de ellas son combate.  Una regleta
 * con trece casillas en una tablet es ilegible, y ademas nadie piensa "estoy en
 * COMBAT_FIRST_STRIKE_DAMAGE": piensa "estamos en combate".  Asi que se agrupan
 * en siete, que es lo que cabe y lo que se entiende.
 *
 * @param etiqueta lo que se lee en la regleta.  Corto de verdad: es una casilla.
 */
enum class Fase(
    val etiqueta: String,
    /**
     * El nombre para leer, no para la regleta.
     *
     * La regleta necesita cuatro letras; una frase como "Te toca - Turno 9 -
     * Combate" necesita la palabra entera.  Son dos usos distintos del mismo
     * enum y por eso son dos campos y no uno.
     */
    val nombreLargo: String,
    val esCombate: Boolean = false,
    /**
     * LOS `PhaseType` DEL MOTOR QUE ESTA CASILLA PUEDE PARAR.
     *
     * Vacio = esta fase no se para nunca, y no es un olvido: en enderezar el
     * motor no da prioridad a nadie, asi que una parada ahi seria un boton que
     * no hace nada.
     *
     * El combate lleva DOS porque en la regleta es una sola casilla: declarar
     * atacantes y declarar bloqueadores son los dos momentos del combate en los
     * que hay algo que decidir, y separarlos en la regleta obligaria a pintar
     * trece casillas - que es justo lo que [Fase] existe para evitar.
     */
    val paradas: List<String> = emptyList(),
    /**
     * Esta parada no se puede quitar.
     *
     * Solo MAIN1, y por una razon practica: es la fase en la que se juegan las
     * tierras y los hechizos del propio turno.  Quitarla deja una partida en la
     * que no se puede hacer nada y **sin ninguna pista de por que** - y el
     * jugador que la quita sin querer no tiene forma de relacionar las dos
     * cosas.
     */
    val fija: Boolean = false,
) {
    NINGUNA("", "", false),
    ENDEREZAR(marca("END"), marca("Enderezar")),
    MANTENIMIENTO(marca("MNT"), marca("Mantenimiento"), paradas = listOf("UPKEEP")),
    ROBAR(marca("ROB"), marca("Robar"), paradas = listOf("DRAW")),
    PRINCIPAL1(marca("MAIN"), marca("Fase principal"), paradas = listOf("MAIN1"), fija = true),
    COMBATE(
        marca("COMBATE"),
        marca("Combate"),
        esCombate = true,
        paradas = listOf("COMBAT_DECLARE_ATTACKERS", "COMBAT_DECLARE_BLOCKERS"),
    ),
    PRINCIPAL2(marca("MAIN2"), marca("Fase principal 2"), paradas = listOf("MAIN2")),
    FINAL(marca("FIN"), marca("Final del turno"), paradas = listOf("END_OF_TURN"));

    companion object {
        /** Las que salen en la regleta, en orden.  NINGUNA no se pinta. */
        val REGLETA = listOf(ENDEREZAR, MANTENIMIENTO, ROBAR, PRINCIPAL1, COMBATE, PRINCIPAL2, FINAL)

        /**
         * Traduce el nombre del `PhaseType` del motor.
         *
         * Por NOMBRE y no por el enum: asi este fichero no importa nada de
         * Forge y se puede previsualizar.  El precio es que un `PhaseType`
         * nuevo caeria en NINGUNA - y por eso el `else` no se calla, deja el
         * nombre crudo en la pantalla en vez de fingir que no pasa nada.
         */
        fun deNombre(nombre: String?): Fase = when (nombre) {
            "UNTAP" -> ENDEREZAR
            "UPKEEP" -> MANTENIMIENTO
            "DRAW" -> ROBAR
            "MAIN1" -> PRINCIPAL1
            "COMBAT_BEGIN", "COMBAT_DECLARE_ATTACKERS", "COMBAT_DECLARE_BLOCKERS",
            "COMBAT_FIRST_STRIKE_DAMAGE", "COMBAT_DAMAGE", "COMBAT_END" -> COMBATE
            "MAIN2" -> PRINCIPAL2
            "END_OF_TURN", "CLEANUP" -> FINAL
            else -> NINGUNA
        }
    }
}

/** Una pestanya del visor de zonas: de quien es, que zona, y si dentro hay que elegir. */
data class PestanyaDeZona(
    val jugador: String,
    val zona: String,
    val cartas: Int,
    /** Dentro hay algo que el motor deja elegir.  Se marca en verde. */
    val conElegibles: Boolean,
    val abierta: Boolean,
)

/**
 * "No me vuelvas a preguntar por esto", para una cosa de la pila (decision 152).
 * Lo guarda el motor (`AutoYieldStore`) y lo recuerda entre partidas.
 */
data class RecordarDePila(
    val llave: String,
    /** Ya no te para: la prioridad pasa sola cuando esto esta en la pila. */
    val cediendo: Boolean,
    /** Un disparo opcional TUYO: el unico al que tiene sentido decirle "siempre". */
    val disparoMio: Boolean,
    /** "ASK", "ACCEPT" o "DECLINE", los nombres de `AutoYieldStore.TriggerDecision`. */
    val decision: String,
)

/** Si ahora mismo se puede elegir a ese jugador tocando su chapa (decision 265). */
/**
 * Si ese jugador esta jugando el turno: el del turno, o en Two-Headed Giant
 * (decision 687) cualquiera de su equipo, que lo juegan juntos.  Es lo que
 * enciende la marca de turno de cada barra.
 */
fun TableSnapshot.esDeTurno(id: Int): Boolean = id == deTurno || id in equipoDeTurno

fun TableSnapshot.puedeElegirse(id: Int): Boolean =
    eligiendoJugador && (jugadoresElegibles.isEmpty() || id in jugadoresElegibles)
