package forge.neo.android.ui

/**
 * UNA PREGUNTA DEL MOTOR, YA LISTA PARA PINTAR.
 *
 * Es el mismo truco que [TableSnapshot] y por el mismo motivo (decision 12):
 * lo que cruza del motor a Compose es inmutable y no arrastra ni una clase de
 * Forge.  Aqui ademas hay una segunda razon, que es la que de verdad manda:
 *
 * > **El motor pregunta cosas de tipos que no se parecen en nada.**  Un
 * > `getChoices` puede traer `CardView`, `PaperCard`, `String`, `PhaseType` o
 * > una pila de cartas disfrazada.  Si el dialogo conociera esos tipos habria
 * > que tocarlo cada vez que aparece uno nuevo - y son 33.239 cartas.
 *
 * Asi que el dialogo NO conoce ninguno: recibe una lista de [Opcion], que es
 * "una etiqueta y, si resulta ser una carta, su retrato".  Traducir del tipo
 * del motor a esto es trabajo de `AndroidMatchUI`, en un solo sitio.
 *
 * Y la identidad de una opcion es su **indice**, no su valor.  Dos Sol Ring en
 * la misma lista son dos opciones DISTINTAS aunque sean iguales por `equals`;
 * con un `Set` del valor, marcar una marcaria las dos.  Es un fallo que el
 * escritorio ya tuvo (ver `ChoiceDialog` alli).
 */
sealed interface Pregunta {

    /** Lo que el motor esta pidiendo.  Va grande, arriba del todo. */
    val titulo: String

    /** El renglon de debajo: la aclaracion, si el motor manda dos textos. */
    val ayuda: String

    /**
     * La carta de la que viene la pregunta, si el motor la manda.
     *
     * No es decoracion: `confirm(CardView, ...)` la trae en la firma, y sin
     * ensenyarla un disparo en tu paso final sale como una linea de texto que
     * no dice ni de que carta es.
     */
    val contexto: CardBrief?

    /**
     * ELIGE N DE ESTA LISTA.  La pieza que cubre casi todo.
     *
     * Con esto sola quedan contestados `getChoices`, `chooseSingleEntityForEffect`,
     * `chooseEntitiesForEffect`, `order`, `confirm`, `showOptionDialog` y el
     * menu de habilidades - o sea la inmensa mayoria de las interacciones raras
     * de las 33.239 cartas.  Aunque salga feo, **ninguna carta puede bloquear
     * la partida**.
     *
     * @param minimo cuantas hay que elegir como poco.  0 = se puede no elegir.
     * @param maximo cuantas como mucho.  **0 o menos significa SOLO MIRAR**:
     *   el motor manda `reveal()` como `getChoices(msg, -1, -1, ...)`, que no
     *   es una eleccion sino una lista que ensenyar.
     * @param marcadas las que vienen ya elegidas de fabrica.  Es la diferencia
     *   entre un dialogo que se contesta de un toque y uno donde hay que
     *   adivinar que se espera de ti.
     */
    data class Elegir(
        override val titulo: String,
        val opciones: List<Opcion>,
        val minimo: Int,
        val maximo: Int,
        override val ayuda: String = "",
        override val contexto: CardBrief? = null,
        val marcadas: List<Int> = emptyList(),
        /**
         * ESTE AVISO SE PUEDE APAGAR PARA SIEMPRE.
         *
         * Solo lo usa el aviso de *"la IA no sabe jugar bien estas cartas"*,
         * que Forge suelta al empezar **cada partida y por cada IA**.  Con un
         * rival es una pantalla antes de jugar; **con tres son tres**, y ahi
         * deja de ser util y pasa a estorbar.
         *
         * El ajuste existia desde el principio (`NeoSettings.HIDE_AI_WARNING`,
         * que el escritorio tiene en sus Ajustes) y aqui **solo faltaba el
         * boton**: se leia y no habia forma de encenderlo.
         */
        val silenciable: Boolean = false,
        /**
         * SE PUEDE SALIR SIN ELEGIR, aunque el minimo sea uno.
         *
         * Casi ninguna pregunta del motor lo admite - "sacrifica una
         * criatura" no acepta un "no" -, asi que viene apagado y solo lo
         * enciende quien sabe que su llamada entiende un `null`.  Hoy es **el
         * menu de habilidades**: tocar una carta y arrepentirse tiene que
         * poder hacerse - en una pantalla tactil se toca sin querer - y
         * `getAbilityToPlay` lee el `null` como "no hago nada".
         *
         * Encenderlo donde el motor NO lo admite dejaria la partida esperando
         * una respuesta que no llega, asi que se anyade de uno en uno.
         */
        val cancelable: Boolean = false,
        /**
         * El orden da igual (decision 431, el banquillo del al mejor de 3): no
         * se pinta el numero de orden encima de cada carta elegida.  Con 60
         * cartas marcadas, 60 numeros gordos tapaban el mazo entero.
         */
        val sinOrden: Boolean = false,
        /**
         * ESTO ES EL MENU DE UNA CARTA (`getAbilityToPlay`), no una lista.
         *
         * Hace falta saberlo porque ahi - y **solo** ahi - dos opciones con el
         * mismo texto son *"la misma carta lanzada de dos maneras"*, mientras
         * que en un `getChoices` serian dos cartas iguales de verdad, que no
         * hay que numerar de ninguna forma.  Ver [tronco].
         */
        val menuDeHabilidades: Boolean = false,
        /**
         * ORDENAR TODAS, como el `DualListBox` de Forge (itch.io, 28-09-2026:
         * *"I think normal Forge had an auto button for that"*).  Enciende el
         * boton **Auto**, que contesta con todas en el orden en que vienen.
         * Solo cuando hay que ordenarlas TODAS: disparos simultaneos, cartas
         * al fondo de la biblioteca (Thrumming Stone).
         */
        val ordenarTodas: Boolean = false,
        /**
         * EL MOTOR OFRECE RECORDAR ESTE ORDEN el resto de la partida
         * (`rememberOption` de `IGuiGame.order`, hoy los disparos simultaneos).
         * Sale la casilla "Usar siempre este orden", marcada de fabrica como en
         * Forge.  Se olvida desde el menu de la mesa.
         */
        val recordable: Boolean = false,
        /**
         * "NOMBRA UNA CARTA" CON LAS DE LA PARTIDA PRIMERO (decision 756;
         * Discord, 29-11-2026, Conundrum Sphinx: *"only display card names that
         * are actually in your library ... a 'show all' tickbox"*).  Los
         * indices de las opciones que salen en la partida (`NamesInGame`, del
         * jar); de fabrica solo se ven esas, con la casilla "Ver todas".
         * null = no se filtra.
         */
        val deLaPartida: List<Int>? = null,
    ) : Pregunta {

        val soloMirar: Boolean get() = maximo <= 0

        /** Si se pueden elegir varias, el ORDEN en que se tocan es la respuesta. */
        val varias: Boolean get() = maximo > 1

        /** Cuando hay carta en alguna opcion, se pintan como cartas y no como lista. */
        val hayCartas: Boolean get() = opciones.any { it.carta != null } && !mismaCarta

        /**
         * TODAS LAS OPCIONES SON LA MISMA CARTA: entonces la carta no es la
         * eleccion, es el contexto.
         *
         * El caso es el **menu de habilidades** (`getAbilityToPlay`): ciclar
         * Starstorm o lanzarla llegan como dos opciones con la MISMA carta, y
         * lo que las distingue es su texto.  Pintadas como rejilla de cartas
         * salen dos cromos identicos y el texto - que es lo unico por lo que
         * se elige - se queda en una linea recortada debajo de cada uno.
         * Visto jugando un puzzle con un Leafkin Avenger de dos habilidades.
         *
         * En lista, cada opcion se lleva el ancho entero y el texto se lee.  Y
         * la carta no se pierde: va en la cabecera, que es su sitio cuando es
         * contexto (`contexto`).
         */
        val mismaCarta: Boolean
            get() = opciones.size > 1 &&
                opciones.all { it.carta != null } &&
                opciones.mapNotNull { it.carta?.nombre }.distinct().size == 1

        /**
         * LO QUE TODAS LAS OPCIONES DICEN IGUAL, sacado a un sitio.
         *
         * Reportado jugando con **Flare of Malice**: *"salia dos veces la
         * misma accion, es porque hay 2 opciones de que coste quieres pagar
         * pero no pone cual es cual"*.  Y las dos opciones **no eran
         * iguales** - lo que pasa es que Forge las construye pegando la
         * diferencia al FINAL:
         *
         * ```
         * Each opponent sacrifices a creature or planeswalker with the
         * greatest mana value among creatures and planeswalkers they control.
         * Each opponent sacrifices a creature or planeswalker with the
         * greatest mana value among creatures and planeswalkers they control.
         *   (You may sacrifice a nontoken black creature rather than pay
         *   this spell's mana cost.)
         * ```
         *
         * (`StaticAbilityAlternativeCost`: `sb.append(sa.getDescription())`
         * y despues `sb.append(" (" + Description + ") ")`.)
         *
         * O sea que lo unico que las distingue esta detras de 130 caracteres
         * identicos, y una fila de tres lineas con `Ellipsis` **corta justo
         * ahi**.  No es un fallo del motor ni de la carta: es que la elección
         * se presenta por el lado que no distingue.
         *
         * Asi que el tronco se escribe **una vez**, arriba, y cada fila se
         * queda con su rama.  Vale para cualquier coste alternativo,
         * adicional u opcional, que son todos los que Forge escribe con este
         * molde.
         *
         * Devuelve cadena vacia cuando no aplica, que es el caso normal.
         */
        val tronco: String get() = partido?.first.orEmpty()

        /** Lo que distingue a cada opcion, en el mismo orden.  Ver [tronco]. */
        val ramas: List<String> by lazy { partido?.second ?: opciones.map { it.etiqueta } }

        // ⚠️ UNA VEZ POR PREGUNTA, y no en cada lectura: `troncoYRamas` recorre
        // TODAS las opciones.  Con los ~34.000 nombres de "elige un nombre de
        // carta", leer `ramas` por cada fila era cuadratico, y el dialogo dejo
        // el teclado a medio abrir con el hilo de interfaz al 90 % (decision 321).
        private val partido by lazy { troncoYRamas(opciones, menuDeHabilidades) }
    }

    /**
     * ESCRIBE ALGO, que casi siempre es un numero.
     *
     * Existe por un cuelgue de verdad, no por completar la coleccion.  Ver
     * las trampas conocidas: `AbstractGuiGame.getInteger` pregunta primero con una lista
     * corta (0..9 y "otro numero") y, si eliges "otro numero", cae a un
     * `while (true)` que solo sale con un numero o con una cancelacion.
     * Contestar cadena vacia deja el hilo del motor girando **para siempre, al
     * 100% de CPU y sin una sola traza**.
     *
     * Se llega ahi con cualquier X mayor que 9, con un multikicker repetido o
     * con "cuantos contadores" pasado de diez.  No es un caso raro.
     */
    /**
     * REPARTE N PUNTOS ENTRE ESTOS.  La pieza del paso 4b.
     *
     * No es una variante de [Elegir] y por eso es otra rama: alli se contesta
     * "cuales", aqui se contesta "cuanto a cada uno", y el dialogo tiene que
     * llevar la cuenta de lo que queda por repartir.  Por aqui pasan tres
     * cosas que no se parecen entre si pero que son la misma pregunta:
     *
     * - **El danyo de combate** entre varios bloqueadores (`assignCombatDamage`).
     *   Es el unico momento en el que Magic te obliga a repartir a mano.
     * - **Que mana produce una tierra de filtro**.  `specifyManaCombo` acaba en
     *   `assignGenericAmount`, y **esto contestaba solo**: el orden de
     *   `ColorSet` pone el rojo antes que el blanco, asi que una *Rugged
     *   Prairie* producia siempre {R}{R} sin preguntar.  Es un fallo que el
     *   escritorio ya se comio jugando (ver `AmountDialog` alli).
     * - **Cualquier reparto de un hechizo** con varios objetivos
     *   (`DividedAsYouChoose`), los contadores y los escudos.
     *
     * @param total lo que hay que repartir ENTERO.  Aceptar no se enciende
     *   hasta que las filas sumen exactamente esto: en Magic no se puede dejar
     *   danyo sin asignar, y un reparto que no cuadra lo rechaza el motor.
     * @param minimoUno el motor exige que **todas** las filas lleven algo
     *   (`atLeastOne`).  Cambia el suelo de cada fila de 0 a 1.
     * @param enOrden no se puede dar nada a una fila hasta que las anteriores
     *   tengan danyo **letal**.  Es la regla de ordenacion de bloqueadores de
     *   Magic, y validarla aqui evita que el motor rechace el reparto.
     * @param defensor solo en el DANYO DE COMBATE: que fila es el defensor (la
     *   casilla de arrollar). Con el, las reglas son las del escritorio
     *   ([ReglasReparto] sobre `DamageRules`): el defensor SIEMPRE espera a que
     *   todos los bloqueadores tengan el letal, y [enOrden] pasa a mandar solo
     *   entre bloqueadores. Sin el (mana, hechizos) todo sigue como estaba.
     * @param sePuedeSaltar hay efectos que permiten NO repartir; el motor lo
     *   entiende como una respuesta nula, no como cero a cada uno.
     * @param inicial con que reparto se abre.  Para el danyo es letal en orden,
     *   que es lo que se quiere el 95% de las veces - o sea que casi siempre
     *   basta con pulsar Aceptar.  Para un combo de mana va a cero A PROPOSITO:
     *   entre {R}{R} y {W}{W} no hay respuesta por defecto, y ofrecer una es
     *   justo lo que estaba mal.
     */
    data class Repartir(
        override val titulo: String,
        val filas: List<Reparto>,
        val total: Int,
        override val ayuda: String = "",
        override val contexto: CardBrief? = null,
        val minimoUno: Boolean = false,
        val enOrden: Boolean = false,
        val defensor: List<Boolean>? = null,
        val sePuedeSaltar: Boolean = false,
        val inicial: List<Int> = emptyList(),
    ) : Pregunta

    data class Escribir(
        override val titulo: String,
        override val ayuda: String = "",
        val inicial: String = "",
        val numerico: Boolean = true,
        override val contexto: CardBrief? = null,
    ) : Pregunta

    /**
     * EL BANQUILLO ENTRE PARTIDAS, con mazo y banquillo a la vista (decision
     * 610).  Hasta el 02-11-2026 iba por [Elegir]: 75 cartas sueltas en una
     * lista, el mazo marcado, y "Todas" / "Ninguna" que borraban de un toque lo
     * que habias tardado en buscar (Discord, con un boceto del jugador).
     *
     * Las copias van JUNTAS en un [GrupoDeBanquillo]: sesenta cartas son unas
     * veinticinco casillas.  La respuesta sigue siendo [Respuesta.Elegidas]
     * con los indices del pozo que quedan en el mazo.
     */
    data class Banquillo(
        override val titulo: String,
        val grupos: List<GrupoDeBanquillo>,
        val minimo: Int,
        val maximo: Int,
        override val ayuda: String = "",
        override val contexto: CardBrief? = null,
    ) : Pregunta
}

/**
 * Las copias de una carta en el banquillo: sus [indices] en el pozo del motor,
 * cuantas empiezan en el mazo, y para filtrar, sus [tipos] (los bits de
 * [TipoDeBanquillo]) y el texto en que se busca, ya plegado.
 */
data class GrupoDeBanquillo(
    val nombre: String,
    val carta: CardBrief?,
    val indices: List<Int>,
    val enMazo: Int,
    val tipos: Int,
    val busqueda: String,
)

/** Los filtros del banquillo: un bit por tipo, con su texto del jar (`group.*`). */
enum class TipoDeBanquillo(val bit: Int, val clave: String) {
    CRIATURA(1, "group.creatures"),
    HECHIZO(2, "group.spells"),
    ARTEFACTO(4, "group.artifacts"),
    ENCANTAMIENTO(8, "group.enchantments"),
    PLANESWALKER(16, "group.planeswalkers"),
    BATALLA(32, "group.battles"),
    TIERRA(64, "group.lands"),
}

/**
 * Una opcion del dialogo.
 *
 * @param indice su sitio en la lista ORIGINAL del motor.  **Esta es su
 *   identidad**: la respuesta viaja como indices, no como valores, para que dos
 *   opciones iguales sigan siendo dos.
 * @param carta si lo que se elige es una carta, se pinta como carta.  Elegir
 *   por imagen es mucho mas rapido que leer una columna de nombres, y en una
 *   tablet ademas el dedo tiene donde caer.
 * @param detalle la letra pequenya: quien la controla, en que zona esta.
 */
data class Opcion(
    val indice: Int,
    val etiqueta: String,
    val carta: CardBrief? = null,
    val detalle: String = "",
    /**
     * Si lo que se elige es una EXPANSION (el sobre de premio de la Quest), su
     * codigo: la fila lleva "Que puede salir" (decision 459).  null = no lo es.
     */
    val edicion: String? = null,
)

/**
 * UNA FILA DEL REPARTO: a quien se le puede dar, y cuanto le cabe.
 *
 * Igual que [Opcion], su identidad es el **indice** y no el valor: la respuesta
 * viaja como una lista de cantidades en el mismo orden en que se mandaron las
 * filas.  Aqui ademas hay un motivo extra y concreto: la igualdad de las vistas
 * del motor es por id (`TrackableObject.hashCode` devuelve el id), asi que en
 * cuanto dos vistas comparten id - lo que pasa con las creadas solo para
 * interfaz - el estado de las dos se colapsaria en una.  El escritorio lo tiene
 * escrito en `DamageDialog` por haberlo sufrido.
 *
 * @param tope lo maximo que admite esta fila.  En el danyo de combate es el
 *   total (el exceso hay que poder amontonarlo en alguien); en un combo de mana
 *   son las copias que deja el efecto.
 * @param letal cuanto hace falta para MATAR a este objetivo, o 0 si no aplica.
 *   No es decoracion: es lo que enciende el rotulo "letal" y lo que decide
 *   cuando se puede pasar a la fila siguiente con [Pregunta.Repartir.enOrden].
 * @param mascara si la fila es un COLOR de mana (la tierra de filtro), su
 *   mascara de [Mana]; -1 en cualquier otro caso.  Un color no es una carta ni
 *   un jugador: se pinta como una pastilla, que es como se reconoce.
 */
data class Reparto(
    val indice: Int,
    val etiqueta: String,
    val carta: CardBrief? = null,
    val tope: Int,
    val letal: Int = 0,
    val detalle: String = "",
    val mascara: Int = -1,
)

/**
 * LO QUE EL JUGADOR HA CONTESTADO.
 *
 * [Cancelada] no es lo mismo que elegir cero: significa **nadie ha contestado**
 * (se abandono la partida con el dialogo abierto).  Quien pregunto tiene que
 * poder distinguirlo para devolverle al motor su respuesta segura en vez de
 * una decision que el jugador nunca tomo.
 */
sealed interface Respuesta {
    /** @param recordar la casilla "Usar siempre este orden" ([Pregunta.Elegir.recordable]) */
    data class Elegidas(val indices: List<Int>, val recordar: Boolean = false) : Respuesta
    data class Texto(val valor: String?) : Respuesta

    /**
     * Lo repartido, en el MISMO orden en que llegaron las filas.
     *
     * `null` no es "cero a cada uno": es **no repartir**, que es una respuesta
     * distinta y que solo existe cuando el motor la admite
     * ([Pregunta.Repartir.sePuedeSaltar]).  El motor la espera como un mapa
     * nulo, y confundirla con un reparto de ceros le hace asignar danyo que el
     * jugador ha dicho expresamente que no queria asignar.
     */
    data class Repartidas(val cantidades: List<Int>?) : Respuesta

    data object Cancelada : Respuesta
}

/** Lo que una opcion dice cuando NO anyade nada a lo que dicen todas. */
// Por tr() (decision 653, Discord: *"the string 'por su coste normal'
// remains untranslated"*): como constante se pintaba tal cual en castellano y
// el comprobador de textos, que busca tr("..."), no la veia.
private val SIN_EXTRAS: String get() = tr("Por su coste normal")

/** Y lo que dicen las demas cuando el texto no las distingue.  Ver [troncoYRamas]. */
private val OTRO_COSTE: String get() = tr("Coste alternativo")

/**
 * El prefijo que comparten TODAS las etiquetas y lo que le sigue a cada una.
 *
 * Solo se aplica cuando se esta seguro de que es el molde de coste de Forge, y
 * las condiciones son a proposito estrechas: plegar por error el texto de una
 * lista normal dejaria filas vacias sin nada que leer, que es peor que el
 * problema que arregla.  Ver [Pregunta.Elegir.tronco].
 *
 * @return `null` si no aplica.
 */
private fun troncoYRamas(
    opciones: List<Opcion>,
    menuDeHabilidades: Boolean,
): Pair<String, List<String>>? {
    if (opciones.size !in 2..8) return null
    val textos = opciones.map { it.etiqueta.trim() }
    if (textos.any { it.isBlank() }) return null

    // ⚠️ EL CASO PEOR: los textos son EXACTAMENTE IGUALES.
    //
    // Es lo que se ve jugando en castellano, y es un fallo de Forge que solo
    // existe traducido: `CardTranslation.translateSingleIngameText` compara
    // **quitando el parentesis** (`descText.replaceAll("\(.*\)", "")`) y
    // luego devuelve la linea de oraculo traducida, que no lo lleva.  O sea
    // que el " (You may sacrifice...)" que `StaticAbilityAlternativeCost`
    // acaba de pegar **se pierde en la traduccion**, y las dos opciones
    // llegan aqui con la misma cadena.  En ingles se distinguen; en los otros
    // nueve idiomas, no.  No se puede arreglar donde esta roto: es
    // `forge-core`, y ahi no se toca (regla 2.1).
    //
    // Lo que SI se sabe, y lo garantiza el motor, es el ORDEN:
    // `Card.getAllPossibleAbilities` hace `abilities.add(sa)` y justo despues
    // `addAll(getAlternativeCosts(sa))`, y esas alternativas solo se generan
    // `if (sa.isBasicSpell())`.  Asi que dentro de un grupo de opciones con el
    // mismo texto y la misma carta, **la primera es la carta tal cual** y las
    // siguientes son sus otras formas de lanzarse.
    //
    // Solo en el menu de una carta: en un `getChoices` dos textos iguales son
    // dos cartas iguales, y numerarlas seria inventarse una diferencia.
    if (menuDeHabilidades && textos.distinct().size == 1 &&
        opciones.mapNotNull { it.carta?.nombre }.distinct().size == 1
    ) {
        // Y el coste impreso al lado del primero, que es el dato con el que se
        // elige: "por su coste normal" a secas no dice cuanto mana cuesta.
        val impreso = opciones[0].carta?.coste.orEmpty()
        return textos[0] to textos.indices.map { i ->
            when {
                i == 0 -> SIN_EXTRAS + if (impreso.isBlank()) "" else " " + impreso
                textos.size == 2 -> OTRO_COSTE
                else -> OTRO_COSTE + " " + i
            }
        }
    }
    val corto = textos.minOf { it.length }

    // Por delante Y POR DETRAS.  El parentesis del coste se pega al final de
    // la descripcion de SU nodo, pero `toUnsuppressedString` sigue pegando
    // detras las de las subhabilidades: sin mirar el final, una carta con
    // subhabilidades con texto no se plegaria nunca.
    //
    // ⚠️ El corte es EXACTO, sin redondear a palabra entera.  Redondeando,
    // "...they control." / "...they control. (You may...)" dejaba `control.`
    // en las DOS ramas, ninguna empezaba por parentesis y el pliegue no se
    // aplicaba nunca.  Un corte a mitad de palabra no llega a verse: si dos
    // opciones divergen ahi, la rama no empieza por `(` y no se pliega.
    var frente = 0
    while (frente < corto && textos.all { it[frente] == textos[0][frente] }) frente++

    var cola = 0
    while (cola < corto - frente &&
        textos.all { it[it.length - 1 - cola] == textos[0][textos[0].length - 1 - cola] }
    ) cola++

    val cabeza = textos[0].take(frente).trim()
    val pie = textos[0].takeLast(cola).trim()
    if (cabeza.length < 24) return null

    val ramas = textos.map { it.substring(frente, it.length - cola).trim() }
    if (ramas.distinct().size != ramas.size) return null
    // Como mucho UNA opcion puede ser "el texto pelado"...
    if (ramas.count { it.isEmpty() } > 1) return null
    if (ramas.none { it.isNotEmpty() }) return null
    // ...y las demas tienen que ser el parentesis con el que Forge escribe los
    // costes.  Sin esta comprobacion, cualquier lista con dos frases que
    // empiezan igual se plegaria, y las filas se quedarian sin nada que leer.
    if (ramas.any { it.isNotEmpty() && !it.startsWith("(") }) return null

    val tronco = (cabeza + " " + pie).trim()
    return tronco to ramas.map {
        when {
            it.isEmpty() -> SIN_EXTRAS
            it.startsWith("(") && it.endsWith(")") ->
                it.removePrefix("(").removeSuffix(")").trim().ifBlank { it }
            else -> it
        }
    }
}
