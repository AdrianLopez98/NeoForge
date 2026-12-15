package forge.neo.ui;

import java.util.ArrayList;
import java.util.List;

import forge.card.mana.ManaAtom;
import forge.neo.NeoText;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

/**
 * Barra de un jugador: avatar, nombre, vida, mana y tamano de cada zona.
 *
 * <p>Como en Arena: la vida es lo mas grande de la barra, y el resto son
 * contadores pequenos que se leen de un vistazo sin robar atencion.
 *
 * <p>La zona de mando lleva contador aparte porque en Commander importa:
 * es donde se ve el impuesto y el dano de comandante.
 */
public class PlayerBar extends HBox {

    private final Label name = new Label();
    /**
     * EL NOMBRE DE SU COMANDANTE, al lado del suyo (Discord, 31-10-2026: <i>"would
     * be good if in commander in yours and you opponents sections you could have
     * the name of their commander shown"</i>). Siempre, este donde este el
     * comandante: la miniatura de {@link #commanderThumbs} solo sale mientras
     * esta en la zona de mando. Es lo primero que cede si falta ancho (puntos
     * suspensivos y el nombre entero al pasar el raton); el del jugador no.
     */
    private final Label commanderName = new Label();
    private final Label life = new Label("40");
    private final Label hand = new Label();
    private final Label library = new Label();
    private final Label graveyard = new Label();
    private final Label exile = new Label();
    private final Label command = new Label();
    private final HBox manaPips = new HBox(4);

    /**
     * Los contadores del JUGADOR: veneno, energia, experiencia, radiacion,
     * entradas y fragmentos de mana.
     *
     * <p>El motor los tiene desde siempre ({@code PlayerView.getCounters}) y
     * la GUI libGDX los pinta; nosotros los enterrabamos en el detalle que sale
     * al pasar el raton. Con el <b>veneno</b> eso es un fallo de verdad: a diez
     * se pierde la partida, y perder por algo que no se ve en pantalla no es
     * una derrota, es una sorpresa.
     */
    private final HBox playerCounters = new HBox(5);

    /**
     * Las pastillas que van y vienen CADA TURNO (robadas, hechizos), en la fila
     * del nombre y no en la de {@link #playerCounters}.
     *
     * <p>En su propia fila, aparecer y desaparecer cambiaba el alto de la barra,
     * y con el la mesa entera se recolocaba y las cartas cambiaban de tamanyo un
     * momento: Discord, 19-10-2026, <i>"as a commander game progressed the UI
     * would move and seemingly rescale for a moment then go back ... It looks
     * very much like when you change the scale in the menu"</i>. Pasaba con
     * cualquier escala; la de "2 robadas" salia y se iba en cada turno. La fila
     * del nombre ya lleva pastillas del mismo alto (turno, dano de comandante),
     * asi que aqui no mueven nada.
     */
    private final HBox turnChips = new HBox(5);

    /**
     * Las reliquias de Ascenso de este jugador. Ver {@link #setRelics}.
     *
     * <p>Vacia en cualquier otro modo, y entonces no ocupa ni un pixel
     * ({@code setManaged(false)}).
     */
    private final HBox relics = new HBox(6);
    private final Label manaCaption = new Label(NeoText.get("bar.mana"));
    private final Circle avatar = new Circle(18);

    /**
     * A quien representa esta barra.
     *
     * <p>Hace falta porque el motor pide elegir JUGADOR en varios sitios
     * (quien empieza la partida, a quien va dirigido un hechizo, a quien
     * atacas). Forge lo resuelve con "click on the portrait": espera que la
     * interfaz llame a {@code IGameController.selectPlayer}. Sin esto, esas
     * peticiones cuelgan la partida para siempre.
     */
    private forge.game.player.PlayerView player;
    private java.util.function.Consumer<forge.game.player.PlayerView> onClick;
    private final Label turnMark = new Label(NeoText.get("bar.turn"));

    /**
     * "ALIADO", junto al nombre, cuando la partida va por equipos y este
     * jugador es de tu lado (ver {@code forge.neo.match.NeoTeams}).
     *
     * <p>El aliado se sienta arriba, en el sitio de los rivales, con la misma
     * barra y la misma mesa: sin esta marca no hay forma de saber de un
     * vistazo a quien no hay que atacar (las notas de diseño: el estado se ve, no se
     * lee en un detalle).
     */
    private final Label allyMark = new Label(NeoText.get("bar.ally"));

    /**
     * El color de su equipo, cuando la partida va por equipos y hay mas de
     * dos lados (un 2v2v2): "ALIADO" dice cual es el tuyo, pero no cuales de
     * los demas van juntos. Pedido en Discord el 04-12-2026: <i>"it's not easy
     * to determine each team"</i>.
     *
     * <p>Dos piezas: una franja en el borde izquierdo de la barra, que se ve
     * de reojo encima de cada mesa, y la pastilla "EQUIPO N" junto al nombre
     * (al aliado le sigue diciendo "ALIADO", en el mismo color). El numero y
     * el color salen de {@code NeoTeams.teamSlot}: el tuyo es siempre el 1 y
     * el verde. La franja no entra en el reparto del {@code HBox}: se coloca a
     * mano en {@link #layoutChildren}, asi que no mueve ni un pixel de lo
     * demas (sin equipos no existe).
     */
    private final Label teamMark = new Label();
    private final Region teamStripe = new Region();
    private int teamSlot = -1;

    /**
     * El dano de comandante que has recibido, y del que mas te ha pegado.
     *
     * <p>Va SIEMPRE a la vista y no escondido en un detalle, porque es un
     * numero que en Commander se mira cada turno: a 21 te mueres, y el motor
     * aplica esa regla desde que se arreglaron los variantes. Sin esto se
     * puede perder una partida sin haberlo visto venir.
     *
     * <p>Solo aparece cuando hay dano: una pastilla a cero seria ruido en
     * todas las partidas en las que nadie conecta con su comandante.
     */
    private final HBox commanderDamage = new HBox(4);

    /**
     * El estado completo del jugador, al pasar el raton.
     *
     * <p>Lo compone el motor entero y traducido ({@code PlayerView.getDetails}
     * mas {@code getPlayerCommanderInfo}): vidas, veneno, cartas en mano y tu
     * maximo, tierras jugadas y tu maximo, robadas este turno, turnos extra,
     * el impuesto de cada comandante...
     *
     * <p>Al pasar el raton y NO al clicar: el click de la barra ya significa
     * "elijo a este jugador" y el motor lo necesita — quien empieza, a quien
     * atacas, a quien apunta un hechizo. Robarselo colgaria la partida.
     */
    private String detailsText = "";

    // Los trozos que se recolocan en modo compacto. Ver setCompact.
    private final HBox nameRow;
    private final HBox zones;
    private final VBox info;
    private final VBox manaBox;
    private final VBox lifeBox;
    private final Region spacer;
    private boolean compact;

    /**
     * LOS COMANDANTES DEL RIVAL, en miniatura, en la barra compacta (Discord,
     * 15-10-2026). Viendo todas las mesas el campo del rival va sin pilas
     * (TableScreen: le costaban un tercio del ancho), asi que su zona de mando
     * ({@code PlayerField.setCommand}) no se ve ahi. Va en la FILA DEL NOMBRE,
     * justo a la izquierda de la vida, donde siempre sobra hueco: no entra en la
     * fila de zonas, ni en la del mana, ni en la de los contadores del jugador
     * (veneno, energia...) ni en la de las reliquias. Primero fue en una columna
     * bajo la vida, y en una tele 4K con escala automatica la fila de zonas
     * ocupaba casi toda la barra y se quitaba siempre. Del alto de la vida, para
     * no agrandar la barra; y si aun asi no cabe, se quita ella antes que apretar
     * nada (ver {@link #layoutChildren}): queda el "CMD".
     * Solo comandantes (uno, o dos con partner); hover para el detalle, clic
     * derecho amplia (lo hace la mesa para cualquier carta) y clic abre la zona.
     * Se apaga con {@code PlayerField.SHOW_OPPONENT_COMMAND}.
     */
    private final HBox commanderThumbs = new HBox(4);
    private java.util.function.Consumer<forge.neo.card.CardNode> onThumbHover;
    /** Si hay comandantes que ensenyar (aunque luego no quepan). */
    private boolean hasThumbs;

    /**
     * BARRA COMPACTA (itch.io, 04-10-2026: <i>"the part where it shows our stats
     * is so big and take so much space, turning the hand small"</i>). Ajuste,
     * apagado de fabrica: la misma barra con letra y avatar mas pequenyos y
     * menos relleno. No se esconde ningun dato.
     */
    private boolean slim;

    /**
     * Lo que se deja libre a la derecha: ahi van el texto y los botones cuando
     * la columna de la derecha esta plegada (ver {@code TableScreen}). Sin esto
     * la reserva de mana, que va al final de la barra, quedaria debajo.
     */
    private double rightReserve;

    private static final javafx.css.PseudoClass SLIM =
            javafx.css.PseudoClass.getPseudoClass("slim");

    public void setSlim(final boolean on) {
        if (slim == on) {
            return;
        }
        slim = on;
        pseudoClassStateChanged(SLIM, on);
        avatar.setRadius(on ? 13 : 18);
        applyPadding();
        requestLayout();
    }

    public void setRightReserve(final double px) {
        if (Math.abs(px - rightReserve) < 0.5) {
            return;
        }
        rightReserve = px;
        applyPadding();
    }

    /** El relleno segun la forma de la barra: dos filas o una, normal o compacta. */
    private void applyPadding() {
        final double v = slim ? 2 : (compact ? 6 : 5);
        final double hz = compact ? 10 : (slim ? 12 : 18);
        setPadding(new Insets(v, hz + rightReserve, v, hz));
    }

    public PlayerBar(final boolean opponent) {
        getStyleClass().addAll("player-bar", opponent ? "player-bar-opponent" : "player-bar-self");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(18);
        setPadding(new Insets(5, 18, 5, 18));

        avatar.getStyleClass().add("avatar");

        name.getStyleClass().add("player-name");
        turnMark.getStyleClass().add("turn-mark");
        turnMark.setVisible(false);
        // El contenedor NO lleva la clase: la llevan las pastillas de dentro.
        // Con las dos, el fondo de la pastilla se pintaba tambien detras de la
        // fila entera y se veia un recuadro suelto cuando no habia nada.
        commanderDamage.setAlignment(Pos.CENTER_LEFT);
        commanderDamage.setVisible(false);
        commanderDamage.setManaged(false);

        allyMark.getStyleClass().add("ally-mark");
        allyMark.setVisible(false);
        allyMark.setManaged(false);
        teamMark.getStyleClass().add("team-mark");
        teamMark.setVisible(false);
        teamMark.setManaged(false);
        teamStripe.getStyleClass().add("team-stripe");
        teamStripe.setManaged(false);
        teamStripe.setMouseTransparent(true);

        turnChips.setAlignment(Pos.CENTER_LEFT);
        // Lo unico de la fila que encoge es el nombre del comandante: sin esto
        // JavaFX reparte el recorte y la marca de turno se quedaba en "...".
        for (final Region r : new Region[] {name, allyMark, teamMark, turnMark, commanderDamage, turnChips}) {
            r.setMinWidth(Region.USE_PREF_SIZE);
        }
        commanderName.getStyleClass().add("bar-commander-name");
        commanderName.setVisible(false);
        commanderName.setManaged(false);
        final HBox nameRow = new HBox(8, name, commanderName, allyMark, teamMark, turnMark, commanderDamage, turnChips);
        nameRow.setAlignment(Pos.CENTER_LEFT);


        life.getStyleClass().add("life");
        final Label lifeCaption = new Label(NeoText.get("bar.life"));
        lifeCaption.getStyleClass().add("caption");
        final VBox lifeBox = new VBox(-4, life, lifeCaption);
        lifeBox.setAlignment(Pos.CENTER);

        handBox = zone(NeoText.get("zone.hand"), hand, forge.game.zone.ZoneType.Hand);
        final HBox zones = new HBox(14,
                handBox,
                zone(NeoText.get("zone.library"), library, forge.game.zone.ZoneType.Library),
                zone(NeoText.get("zone.graveyard"), graveyard, forge.game.zone.ZoneType.Graveyard),
                zone(NeoText.get("zone.exile"), exile, forge.game.zone.ZoneType.Exile),
                commandBox = zone(NeoText.get("zone.command"), command, forge.game.zone.ZoneType.Command));
        zones.setAlignment(Pos.CENTER_LEFT);

        playerCounters.setAlignment(Pos.CENTER_LEFT);
        playerCounters.setVisible(false);
        playerCounters.setManaged(false);

        final VBox info = new VBox(4, nameRow, zones, playerCounters);
        info.setAlignment(Pos.CENTER_LEFT);
        this.nameRow = nameRow;
        this.zones = zones;
        this.info = info;

        manaPips.setAlignment(Pos.CENTER_LEFT);
        manaPips.getStyleClass().add("mana-pool");
        manaPips.setPadding(new Insets(3, 8, 3, 8));

        final Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);

        // La reserva de mana va junto a los contadores de zona y con su titulo,
        // como el resto: es un dato que se consulta constantemente mientras
        // decides que lanzar, no un adorno al margen.
        manaCaption.getStyleClass().add("caption");
        manaCaption.setVisible(false);
        final VBox manaBox = new VBox(-2, manaPips, manaCaption);
        manaBox.setAlignment(Pos.CENTER_LEFT);
        this.manaBox = manaBox;
        this.lifeBox = lifeBox;
        this.spacer = gap;

        relics.setAlignment(Pos.CENTER_RIGHT);
        relics.setVisible(false);
        relics.setManaged(false);

        getChildren().addAll(avatar, lifeBox, info, gap, relics, manaBox);

        commanderThumbs.setAlignment(Pos.CENTER_RIGHT);
        commanderThumbs.getStyleClass().add("bar-commanders");
        commanderThumbs.setVisible(false);
        commanderThumbs.setManaged(false);

        // Toda la barra es zona de click, no solo el circulo: es un objetivo
        // mucho mas facil de acertar.
        setOnMouseClicked(e -> {
            if (onClick != null && player != null) {
                onClick.accept(player);
            }
        });
    }

    /**
     * La barra en DOS filas, para cuando no hay ancho.
     *
     * <p>Con tres rivales en fila cada barra se queda con un tercio de la
     * pantalla, y esta barra <b>no encoge</b>: lleva avatar, nombre, los cinco
     * contadores de zona, la reserva de mana y la vida, y por debajo de su
     * ancho natural (~520 px) se <b>recorta</b>. Medido a 1024 de ancho con
     * tres rivales: desaparecia la VIDA de los tres, que es justo el numero por
     * el que decides a quien atacas.
     *
     * <p>Y esto NO lo arregla el zoom de la mesa, aunque arregle las cartas: la
     * barra vive fuera del visor, asi que Ctrl+rueda no la toca. Habia que
     * arreglarlo aqui.
     *
     * <p>La solucion es crecer hacia abajo, que es lo que sobra: en la fila de
     * rivales las mesas quedan limitadas por el ANCHO y les sobra altura
     * (medido — darles mas alto no agranda ni un pixel las cartas). Asi que la
     * vida sube a la fila del nombre y el resto se apila debajo. <b>No se
     * esconde ni un dato</b>: con las mesas de rival sin su tira de cementerio
     * y exilio, estos contadores son el unico sitio donde se ven.
     */
    public void setCompact(final boolean on) {
        if (compact == on) {
            return;
        }
        compact = on;
        if (on) {
            nameRow.getChildren().addAll(spacer, commanderThumbs, lifeBox);
            info.getChildren().setAll(nameRow, zones, manaBox, playerCounters, relics);
            zones.setSpacing(6);
            setSpacing(10);
            applyPadding();
            getChildren().setAll(avatar, info);
            keepTeamStripe();
            HBox.setHgrow(info, Priority.ALWAYS);
        } else {
            nameRow.getChildren().removeAll(spacer, commanderThumbs, lifeBox);
            info.getChildren().setAll(nameRow, zones, playerCounters);
            zones.setSpacing(14);
            setSpacing(18);
            applyPadding();
            getChildren().setAll(avatar, lifeBox, info, spacer, relics, manaBox);
            keepTeamStripe();
        }
        requestLayout();
    }

    /** Que hacer al pasar el raton por un comandante de la barra (el detalle). */
    public void setOnCommanderHover(final java.util.function.Consumer<forge.neo.card.CardNode> handler) {
        this.onThumbHover = handler;
    }

    /**
     * Los comandantes de este jugador para la columna de la barra compacta. Ver
     * {@link #commanderThumbs}. Lo que no es comandante (emblemas, un plano) no
     * entra: para eso esta el "CMD".
     */
    public void setCommanders(final List<forge.game.card.CardView> commandZone) {
        setCommanders(commandZone, false);
    }

    /** Con {@code onlyCommanders} la lista ya son solo comandantes (la maqueta). */
    public void setCommanders(final List<forge.game.card.CardView> commandZone, final boolean onlyCommanders) {
        final List<forge.game.card.CardView> cmds = new ArrayList<>();
        if (commandZone != null && PlayerField.SHOW_OPPONENT_COMMAND) {
            for (final forge.game.card.CardView c : commandZone) {
                if (c != null && (onlyCommanders || c.isCommander())) {
                    cmds.add(c);
                }
            }
        }
        final List<forge.neo.card.CardNode> nodes = new ArrayList<>();
        for (final javafx.scene.Node n : commanderThumbs.getChildren()) {
            nodes.add((forge.neo.card.CardNode) n);
        }
        // Se reutilizan los nodos (las notas de diseño): solo se crean o se quitan los que sobran.
        while (nodes.size() > cmds.size()) {
            commanderThumbs.getChildren().remove(nodes.remove(nodes.size() - 1));
        }
        final double w = UiScale.px(40);
        while (nodes.size() < cmds.size()) {
            final forge.neo.card.CardNode n = new forge.neo.card.CardNode(w);
            n.setRotationEnabled(false);
            n.setBadgesVisible(false);
            n.setCursor(javafx.scene.Cursor.HAND);
            n.hoverProperty().addListener((o, was, is) -> {
                if (is && onThumbHover != null) {
                    onThumbHover.accept(n);
                }
            });
            n.setOnMouseClicked(e -> {
                // Que no llegue a la barra: mirarlo no es "elegir a este jugador".
                e.consume();
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY
                        && onZone != null && player != null) {
                    onZone.accept(player, forge.game.zone.ZoneType.Command);
                }
            });
            nodes.add(n);
            commanderThumbs.getChildren().add(n);
        }
        for (int i = 0; i < cmds.size(); i++) {
            nodes.get(i).setCard(cmds.get(i));
        }
        hasThumbs = !cmds.isEmpty();
        requestLayout();
    }

    /**
     * La columna de comandantes, solo en la barra compacta y SOLO si cabe sin
     * apretar lo demas: se mide lo que pide la barra entera con ella, y si no
     * llega el ancho se quita (antes de que JavaFX empiece a recortar las
     * zonas, que es lo que se veia a 1024 con tres rivales).
     */
    @Override
    protected void layoutChildren() {
        boolean want = compact && hasThumbs;
        if (want) {
            // Del alto de la vida (y nunca mas de 40 px de escala): asi la fila
            // del nombre no crece y la barra no cambia de alto.
            final double lifeH = lifeBox.prefHeight(-1);
            final double w = Math.max(16, Math.min(UiScale.px(40),
                    lifeH / forge.neo.card.CardNode.ASPECT));
            for (final javafx.scene.Node n : commanderThumbs.getChildren()) {
                final forge.neo.card.CardNode c = (forge.neo.card.CardNode) n;
                if (Math.abs(c.getCardWidth() - w) > 0.5) {
                    c.setCardWidth(w);
                }
            }
            final double thumbsW = commanderThumbs.getChildren().size() * (w + 4) + nameRow.getSpacing();
            // El nombre del comandante no cuenta entero: encoge con puntos
            // suspensivos antes que quitar la miniatura.
            final double nameGive = commanderName.isManaged()
                    ? Math.max(0, commanderName.prefWidth(-1) - UiScale.px(60)) : 0;
            final double rowW = (commanderThumbs.isManaged()
                    ? nameRow.prefWidth(-1) : nameRow.prefWidth(-1) + thumbsW) - nameGive;
            final Insets in = getInsets();
            final double need = in.getLeft() + in.getRight() + avatar.prefWidth(-1) + getSpacing() + rowW;
            want = need <= getWidth() + 0.5;
        }
        if (commanderThumbs.isManaged() != want) {
            commanderThumbs.setVisible(want);
            commanderThumbs.setManaged(want);
        }
        super.layoutChildren();
        if (teamStripe.getParent() == this) {
            // Dentro del borde: la barra lo usa para "elige a este jugador" y
            // "sobre quien trabajas", y eso no lo puede tapar un adorno.
            final Insets b = getBorder() == null ? Insets.EMPTY : getBorder().getInsets();
            teamStripe.resizeRelocate(b.getLeft(), b.getTop(), UiScale.px(5),
                    Math.max(0, getHeight() - b.getTop() - b.getBottom()));
        }
    }

    /** true si la barra esta en su version de dos filas. */
    public boolean isCompact() {
        return compact;
    }

    public void setPlayer(final forge.game.player.PlayerView p) {
        this.player = p;
    }

    /** La partida de esta chapa, para preguntar al motor si su IA esta pensando. */
    private int gameId = -1;
    private boolean thinking;

    public void setGameId(final int id) {
        gameId = id;
    }

    /**
     * LA IA ESTA PENSANDO (Forge #12265, 16-10-2026): cuando una IA lleva mas
     * de 2 s decidiendo, el motor lo publica ({@code AITimeoutTracker}) y el
     * Forge de siempre pinta una barra ambar sobre su retrato que se vacia
     * hasta su tiempo limite. Aqui es el BORDE del retrato el que se vuelve
     * ambar y se vacia: no mueve nada de la barra. Principio 9: la IA no tiene
     * manos, y sin esto una IA pensando parece una partida colgada.
     *
     * @return si esta pensando (para seguir repintando)
     */
    public boolean refreshThinking() {
        final forge.game.player.PlayerView p = player;
        final float f = p == null || gameId < 0 ? -1f
                : forge.util.AITimeoutTracker.getRemainingFraction(
                        forge.util.AITimeoutTracker.key(gameId, p.getId()));
        if (f < 0f) {
            if (thinking) {
                thinking = false;
                avatar.setStyle("");
                avatar.getStrokeDashArray().clear();
                avatar.getStyleClass().remove("avatar-thinking");
            }
            return false;
        }
        final double around = 2 * Math.PI * avatar.getRadius();
        if (!thinking) {
            thinking = true;
            avatar.getStyleClass().add("avatar-thinking");
        }
        avatar.setStyle("-fx-stroke: #E0A63C; -fx-stroke-width: 3;");
        avatar.getStrokeDashArray().setAll(Math.max(0.5, around * f), around);
        return true;
    }

    /**
     * Cuanto dano de comandante llevas y de quien.
     *
     * <p>Se pinta el PEOR, que es el que te va a matar. El desglose completo va
     * en el detalle, con el nombre de cada comandante.
     *
     * @param worst el dano mas alto recibido de un solo comandante
     */
    public void setCommanderDamage(final int worst) {
        setCommanderDamage(worst > 0
                ? List.of(new CommanderHit(null, worst)) : List.of());
    }

    /**
     * Cuanto dano de comandante llevas, <b>y de quien</b>.
     *
     * <p>Una pastilla por comandante que te haya pegado, porque el limite de
     * 21 es <b>por comandante</b> y no en total: el motor lo lleva en un
     * {@code Map<Card, Integer>} y la derrota se comprueba entrada a entrada
     * ({@code Player.java}, {@code if (entry.getValue() >= 21)}). O sea que
     * tres rivales pegandote 10 cada uno <b>no</b> te matan, y una sola
     * pastilla con el peor numero no deja verlo — que era justo la duda al
     * jugar: no habia forma de saber si ese 10 era de uno o la suma de tres.
     *
     * <p>Se ordenan de mas a menos: la que te va a matar va primero.
     */
    public void setCommanderDamage(final List<CommanderHit> hits) {
        final List<CommanderHit> list = hits == null ? List.<CommanderHit>of() : hits;
        final boolean show = !list.isEmpty();
        commanderDamage.setVisible(show);
        commanderDamage.setManaged(show);
        commanderDamage.getChildren().clear();
        if (!show) {
            return;
        }
        final List<CommanderHit> sorted = new ArrayList<>(list);
        sorted.sort((a, b) -> Integer.compare(b.damage(), a.damage()));
        for (final CommanderHit hit : sorted) {
            final Label pill = new Label(hit.who() == null
                    ? NeoText.get("bar.commanderDamage", hit.damage(), LETHAL_COMMANDER)
                    : NeoText.get("bar.commanderDamage.from", hit.who(), hit.damage(),
                            LETHAL_COMMANDER));
            pill.getStyleClass().add("commander-damage");
            // Ambar cuando queda poco, rojo cuando un golpe mas puede matarte.
            // Es el codigo de color de la seccion 6: aviso y peligro. Y por
            // pastilla, no por el peor: lo que importa es cual de ellas esta
            // cerca de los 21.
            pill.pseudoClassStateChanged(CMD_WARN,
                    hit.damage() >= LETHAL_COMMANDER / 2
                            && hit.damage() < LETHAL_COMMANDER - 6);
            pill.pseudoClassStateChanged(CMD_DANGER, hit.damage() >= LETHAL_COMMANDER - 6);
            commanderDamage.getChildren().add(pill);
        }
    }

    /**
     * Un comandante que te ha pegado, y cuanto llevas de el.
     *
     * @param who    como se le llama en la pastilla, o null para no decirlo
     *               (partidas a dos: solo puede ser uno)
     * @param damage cuanto dano de ESE comandante llevas encima
     */
    public record CommanderHit(String who, int damage) {
    }

    /** A los 21 de un mismo comandante se pierde la partida (CR 903.10a). */
    public static final int LETHAL_COMMANDER = 21;

    private static final javafx.css.PseudoClass CMD_WARN =
            javafx.css.PseudoClass.getPseudoClass("warn");
    private static final javafx.css.PseudoClass CMD_DANGER =
            javafx.css.PseudoClass.getPseudoClass("danger");

    /**
     * El estado completo del jugador, para ensenyarlo al pasar el raton.
     *
     * <p>Se guarda aqui pero lo PINTA la mesa, en un panel dentro de la
     * escena. Un {@code Tooltip} de JavaFX seria mas corto de escribir, pero
     * es una <b>ventana aparte</b>: no le afecta la escala de interfaz del
     * proyecto — que se aplica como tamanyo de fuente en la raiz de la escena —
     * asi que a 130% se quedaria pequenyo mientras todo lo demas crece.
     */
    public void setDetails(final String text) {
        this.detailsText = text == null ? "" : text;
    }

    public String getDetailsText() {
        return detailsText;
    }

    /**
     * La cara del retrato.
     *
     * <p>Se pinta como relleno del circulo y no como una imagen encima, para
     * que el recorte redondo salga solo. {@code ImagePattern} con las cuatro
     * coordenadas a 0,0,1,1 y {@code proportional} estira la imagen al circulo:
     * los avatares de Forge son cuadrados y los importados casi nunca, asi que
     * sin eso saldrian descentrados.
     *
     * <p>Un null deja el circulo gris de siempre, que es lo que hay que ver
     * cuando no se ha podido leer la imagen.
     */
    public void setAvatarImage(final javafx.scene.image.Image image) {
        if (image == null) {
            SceneFill.set(avatar, null);
            avatar.getStyleClass().remove("avatar-image");
            return;
        }
        // Solo mientras se ve: la imagen es compartida y, puesta a pelo, retenia
        // la mesa entera de cada partida (ver SceneFill).
        SceneFill.set(avatar, new javafx.scene.paint.ImagePattern(image, 0, 0, 1, 1, true));
        if (!avatar.getStyleClass().contains("avatar-image")) {
            avatar.getStyleClass().add("avatar-image");
        }
    }

    public forge.game.player.PlayerView getPlayer() {
        return player;
    }

    /**
     * El retrato, no la barra entera.
     *
     * <p>Es donde tienen que morir las flechas de ataque: en Arena la flecha
     * apunta a la cara del rival, y con seis atacantes eso se lee mucho mejor
     * que seis puntas repartidas por una barra de mil pixeles de ancho.
     */
    public javafx.scene.Node getPortrait() {
        return avatar;
    }

    public void setOnPlayerClicked(final java.util.function.Consumer<forge.game.player.PlayerView> h) {
        this.onClick = h;
    }

    /** Resalta la barra cuando el motor esta pidiendo elegir un jugador. */
    public void setSelectable(final boolean on) {
        pseudoClassStateChanged(SELECTABLE, on);
        setCursor(on ? javafx.scene.Cursor.HAND : javafx.scene.Cursor.DEFAULT);
    }

    private static final javafx.css.PseudoClass SELECTABLE =
            javafx.css.PseudoClass.getPseudoClass("selectable");

    private static final javafx.css.PseudoClass HIGHLIGHTED =
            javafx.css.PseudoClass.getPseudoClass("highlighted");

    /**
     * Resaltado que pide el motor con {@code setHighlighted}.
     *
     * <p>Mientras declaras atacantes, este es el jugador al que vas a atacar.
     * Es la informacion mas importante de la fase y en Forge Swing no se ve por
     * ningun lado.
     */
    public void setHighlighted(final boolean on) {
        pseudoClassStateChanged(HIGHLIGHTED, on);
    }

    /** Objetivo de lo de arriba del stack: borde rojo (ver {@code CardNode.setStackTarget}). */
    public void setStackTarget(final boolean on) {
        pseudoClassStateChanged(STACK_TARGET, on);
    }

    private static final javafx.css.PseudoClass STACK_TARGET =
            javafx.css.PseudoClass.getPseudoClass("stack-target");

    /**
     * Un contador de zona, clicable para ver lo que hay dentro.
     *
     * <p>Saber que hay CINCO cartas en tu cementerio no sirve de nada: lo que
     * necesitas saber es CUALES. Muchisimas cartas se juegan desde el
     * cementerio o el exilio, y en Commander la zona de mando se consulta cada
     * dos por tres.
     */
    private Region zone(final String caption, final Label value,
                        final forge.game.zone.ZoneType type) {
        value.getStyleClass().add("zone-count");
        final Label c = new Label(caption);
        c.getStyleClass().add("caption");
        final VBox box = new VBox(-2, value, c);
        box.getStyleClass().add("zone-button");
        box.setAlignment(Pos.CENTER);
        box.setMinWidth(UiScale.px(42));
        box.setCursor(javafx.scene.Cursor.HAND);
        box.setOnMouseClicked(e -> {
            // Que no llegue a la barra: mirar una zona no es "elegir a este
            // jugador" como objetivo.
            e.consume();
            if (onZone != null && player != null) {
                onZone.accept(player, type);
            }
        });
        return box;
    }

    /**
     * Las reliquias de Ascenso que lleva este jugador, en la barra.
     *
     * <h2>Por que no basta con el contador de la zona de mando</h2>
     *
     * <p>Del rival <b>no se ve la zona de mando</b>: es un contador ("2
     * MANDO") que hay que clicar. Para un comandante da igual — se ve en la
     * mesa en cuanto lo lanza —, pero una reliquia de Ascenso <b>nunca sale de
     * ahi</b>: es una pasiva permanente que esta actuando todo el rato y que
     * cambia como se juega el combate entero. Reportado jugando el 03-09-2026
     * contra el jefe del acto 1: <i>"necesito poder ver sus reliquias, esa
     * data es muy vital"</i>. Es el principio 3 — el estado se ve, no se lee —
     * y ademas el mismo caso exacto que ya obligo a sacar la velocidad aqui
     * ({@code PlayerSpeed}): un dato que el motor solo publica como una carta
     * dentro del mando, o sea invisible.
     *
     * <h2>Por que esto no toca los demas modos</h2>
     *
     * <p>No hay ni una bandera de modo. Quien llama a esto
     * ({@code TableBinder}) solo mete las cartas que {@code AscentRelics}
     * reconoce por nombre, y esas cartas <b>solo existen si se ha jugado a
     * Ascenso</b>: en Commander, en Estandar, en la aventura o en un draft la
     * lista sale vacia sola y la fila ni se pinta. Un interruptor "estoy en
     * Ascenso" habria que pasarlo por cuatro sitios y podria quedarse mal
     * puesto; esto no puede.
     *
     * <p>Cada pastilla lleva el emblema y el nombre, y se clica para ver la
     * carta entera con lo que hace. El emblema va del color de su rareza, el
     * mismo que la carta ({@code RelicArt.frameOf}): son la misma reliquia
     * vista de dos maneras.
     */
    public void setRelics(final java.util.List<forge.game.card.CardView> cards) {
        relics.getChildren().clear();
        if (cards == null || cards.isEmpty()) {
            relics.setVisible(false);
            relics.setManaged(false);
            return;
        }
        for (final forge.game.card.CardView card : cards) {
            final forge.neo.ascent.AscentRelic relic =
                    forge.neo.ascent.AscentRelics.byCardName(nameOf(card));
            if (relic == null) {
                continue;
            }
            relics.getChildren().add(relicChip(relic, card));
        }
        final boolean any = !relics.getChildren().isEmpty();
        relics.setVisible(any);
        relics.setManaged(any);
    }

    private static String nameOf(final forge.game.card.CardView card) {
        try {
            return card == null || card.getCurrentState() == null
                    ? null : card.getCurrentState().getName();
        } catch (final RuntimeException e) {
            return null;
        }
    }

    /** Una reliquia: su emblema y su nombre, y la carta detras del click. */
    private Region relicChip(final forge.neo.ascent.AscentRelic relic,
                             final forge.game.card.CardView card) {
        final javafx.scene.paint.Color frame =
                forge.neo.card.RelicArt.frameOf(relic.getRarity());
        final javafx.scene.paint.Color ink =
                forge.neo.card.RelicArt.inkOf(relic.getRarity());
        final javafx.scene.paint.Color hole =
                forge.neo.card.RelicArt.holeOf(relic.getRarity());

        final double size = 20;
        final javafx.scene.Group art = forge.neo.card.RelicEmblem.of(
                forge.neo.card.RelicEmblem.motifOf(relic.getId()), size, ink, hole);
        final StackPane holder = new StackPane(art);
        holder.setMinSize(size, size);
        holder.setPrefSize(size, size);
        holder.setMaxSize(size, size);

        final Label label = new Label(relic.getCardName());
        label.getStyleClass().add("relic-chip-name");
        label.setStyle("-fx-text-fill: " + hex(ink) + ";");
        UiScale.fixedFont(label, 11);

        final HBox chip = new HBox(6, holder, label);
        chip.getStyleClass().add("relic-chip");
        chip.setAlignment(Pos.CENTER_LEFT);
        chip.setStyle("-fx-border-color: " + hex(frame) + ";");
        chip.setCursor(javafx.scene.Cursor.HAND);
        // Como los contadores de zona: se consume para que mirar una reliquia
        // no signifique ademas elegir a este jugador como objetivo.
        chip.setOnMouseClicked(e -> {
            e.consume();
            forge.neo.ui.CardZoom.show(chip, card);
        });
        return chip;
    }

    private static String hex(final javafx.scene.paint.Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    /** Que hacer al clicar un contador de zona. */
    public void setOnZoneClicked(
            final java.util.function.BiConsumer<forge.game.player.PlayerView,
                    forge.game.zone.ZoneType> handler) {
        this.onZone = handler;
    }

    private java.util.function.BiConsumer<forge.game.player.PlayerView,
            forge.game.zone.ZoneType> onZone;

    // ---------------------------------------------------------------

    public void setPlayerName(final String n) {
        name.setText(n);
    }

    /** Los nombres de sus comandantes (dos con partner); vacio fuera de Commander. Ver {@link #commanderName}. */
    public void setCommanderNames(final List<String> names) {
        final String text = names == null || names.isEmpty() ? "" : String.join(" & ", names);
        if (text.equals(commanderName.getText())) {
            return;
        }
        commanderName.setText(text);
        commanderName.setVisible(!text.isEmpty());
        commanderName.setManaged(!text.isEmpty());
        commanderName.setTooltip(text.isEmpty() ? null : new javafx.scene.control.Tooltip(text));
    }

    /**
     * La vida, con animacion y color.
     *
     * <p>Es el numero que decide la partida y hasta ahora cambiaba en silencio:
     * la IA resuelve su turno en milisegundos y te encuentras con diez vidas
     * menos sin haber visto nada. Verde si sube, rojo si baja, y un golpe de
     * escala para que el ojo vaya solo ahi.
     *
     * <p>El color se queda puesto casi un segundo. Menos no da tiempo a verlo
     * si estabas mirando otra parte de la mesa, que es justo el caso.
     */
    public void setLife(final int v) {
        final boolean changed = lastLife != Integer.MIN_VALUE && v != lastLife;
        final boolean up = v > lastLife;
        lastLife = v;
        life.setText(String.valueOf(v));
        if (!changed) {
            return;
        }
        life.getStyleClass().removeAll("life-up", "life-down");
        life.getStyleClass().add(up ? "life-up" : "life-down");
        Anim.bump(life);
        if (Boolean.getBoolean("neo.anim.debug")) {
            System.out.printf("[anim] vida %s: %d (%s)%n",
                    name.getText(), v, up ? "sube" : "baja");
        }

        // Un solo temporizador: con varios golpes seguidos (un rayo y luego el
        // combate) el color tiene que durar desde el ULTIMO, no apagarse a
        // media cuenta del anterior.
        if (lifeReset == null) {
            lifeReset = new javafx.animation.PauseTransition(
                    javafx.util.Duration.millis(900));
            lifeReset.setOnFinished(e ->
                    life.getStyleClass().removeAll("life-up", "life-down"));
        }
        lifeReset.playFromStart();
    }

    private int lastLife = Integer.MIN_VALUE;
    private javafx.animation.PauseTransition lifeReset;

    public void setActiveTurn(final boolean active) {
        turnMark.setVisible(active);
        pseudoClassStateChanged(ACTIVE, active);
        // La barra entera encendida, si se ha pedido (NeoSettings.TURN_BAR_GLOW).
        pseudoClassStateChanged(TURN_GLOW, active && forge.neo.NeoSettings.turnBarGlow());
    }

    private static final javafx.css.PseudoClass ACTIVE =
            javafx.css.PseudoClass.getPseudoClass("active");
    private static final javafx.css.PseudoClass TURN_GLOW =
            javafx.css.PseudoClass.getPseudoClass("turn-glow");

    /** Si este jugador juega de tu lado. Ver {@link #allyMark}. */
    public void setAlly(final boolean ally) {
        allyMark.setVisible(ally);
        allyMark.setManaged(ally);
        pseudoClassStateChanged(ALLY, ally);
        refreshTeamMark();
    }

    private static final javafx.css.PseudoClass ALLY =
            javafx.css.PseudoClass.getPseudoClass("ally");

    /**
     * Su equipo, de {@code NeoTeams.teamSlot}: -1 sin equipos (no se pinta
     * nada), 0 el tuyo, 1.. los demas. Ver {@link #teamMark}.
     */
    public void setTeam(final int slot) {
        final int s = slot < 0 ? -1 : slot % TEAM_COLORS.length;
        if (s == teamSlot) {
            return;
        }
        if (teamSlot >= 0) {
            pseudoClassStateChanged(TEAM_COLORS[teamSlot], false);
        }
        teamSlot = s;
        if (s >= 0) {
            pseudoClassStateChanged(TEAM_COLORS[s], true);
            teamMark.setText(NeoText.get("bar.team", slot + 1));
        }
        keepTeamStripe();
        refreshTeamMark();
        requestLayout();
    }

    /** La pastilla del equipo, salvo si ya dice "ALIADO" (que va del mismo color). */
    private void refreshTeamMark() {
        final boolean show = teamSlot >= 0 && !allyMark.isVisible();
        teamMark.setVisible(show);
        teamMark.setManaged(show);
    }

    /** La franja, si hay equipos; {@link #setCompact} rehace los hijos con setAll. */
    private void keepTeamStripe() {
        final boolean want = teamSlot >= 0;
        if (want && teamStripe.getParent() != this) {
            getChildren().add(teamStripe);
        } else if (!want && teamStripe.getParent() == this) {
            getChildren().remove(teamStripe);
        }
    }

    /** Un color por equipo, en el CSS (.player-bar:team0 ... :team7). */
    public static final javafx.css.PseudoClass[] TEAM_COLORS = new javafx.css.PseudoClass[8];
    static {
        for (int i = 0; i < TEAM_COLORS.length; i++) {
            TEAM_COLORS[i] = javafx.css.PseudoClass.getPseudoClass("team" + i);
        }
    }

    /** El contador de la mano, para marcarlo cuando se puede ver (setHandRevealed). */
    private Region handBox;
    /** El "CMD" de la barra: fuera de Commander y vacio, no se pinta (ver setZones). */
    private Region commandBox;

    private static final javafx.css.PseudoClass REVEALED =
            javafx.css.PseudoClass.getPseudoClass("revealed");
    private static final javafx.css.PseudoClass PLAYABLE =
            javafx.css.PseudoClass.getPseudoClass("playable");

    /**
     * <b>Su mano, si la puedes ver</b> (Discord, 07-10-2026, con Sen Triplets).
     * El contador se pinta en azul si el motor te deja mirar alguna carta y en
     * verde si ademas puedes lanzar alguna; clicarlo abre su mano, con lo que se
     * ve boca arriba y lo que se lanza listo para clicar. Ver
     * {@code forge.neo.match.RevealedHand}.
     */
    public void setHandRevealed(final int visible, final int castable) {
        if (handBox == null) {
            return;
        }
        handBox.pseudoClassStateChanged(REVEALED, visible > 0 && castable == 0);
        handBox.pseudoClassStateChanged(PLAYABLE, castable > 0);
        final String tip = castable > 0 ? NeoText.get("bar.hand.castable", castable)
                : visible > 0 ? NeoText.get("bar.hand.revealed", visible) : null;
        javafx.scene.control.Tooltip.uninstall(handBox, handTip);
        handTip = null;
        if (tip != null) {
            handTip = new javafx.scene.control.Tooltip(tip);
            javafx.scene.control.Tooltip.install(handBox, handTip);
        }
    }

    private javafx.scene.control.Tooltip handTip;

    public void setZones(final int handSize, final int librarySize, final int graveSize,
                         final int exileSize, final int commandSize) {
        hand.setText(String.valueOf(handSize));
        library.setText(String.valueOf(librarySize));
        graveyard.setText(String.valueOf(graveSize));
        exile.setText(String.valueOf(exileSize));
        command.setText(String.valueOf(commandSize));
    }

    /**
     * Si se ensenya el "CMD". Fuera de Commander la zona de mando casi nunca
     * tiene nada (itch.io, 08-11-2026: <i>"The Commander zone is displayed in
     * Constructed mode"</i>), pero un emblema, un plano o una mazmorra van ahi:
     * en cuanto hay algo, vuelve.
     */
    public void setCommandShown(final boolean shown) {
        if (commandBox != null && commandBox.isVisible() != shown) {
            commandBox.setVisible(shown);
            commandBox.setManaged(shown);
        }
    }

    /**
     * Pips del mana FLOTANTE, en orden WUBRG + incoloro.
     *
     * <p>Ojo con la lectura: {@code PlayerView.getMana(color)} es la reserva de
     * mana, no lo que podrias producir. Fuera de un pago casi siempre esta
     * vacia, y eso es correcto.
     */
    public void setMana(final int w, final int u, final int b, final int r, final int g, final int c) {
        manaPips.getChildren().clear();
        // La codificacion es la de ManaAtom, no la de MagicColor: es la que usa
        // la reserva del motor y la que espera IGameController.useMana. Solo se
        // diferencian en el incoloro, que en MagicColor vale 0.
        addPip(ManaAtom.WHITE, "W", w);
        addPip(ManaAtom.BLUE, "U", u);
        addPip(ManaAtom.BLACK, "B", b);
        addPip(ManaAtom.RED, "R", r);
        addPip(ManaAtom.GREEN, "G", g);
        addPip(ManaAtom.COLORLESS, "C", c);
        manaCaption.setVisible(!manaPips.getChildren().isEmpty());
    }

    /**
     * Los contadores del jugador, en pastillas junto a las zonas.
     *
     * <p>Se pintan <b>los que tiene</b>, ni uno mas: una fila de ceros en cada
     * partida seria ruido. El color y el nombre corto los da el propio
     * {@code CounterType}, asi que no hay ninguna lista escrita a mano que se
     * quede corta cuando salga un contador nuevo.
     *
     * <p>El <b>veneno</b> se marca en rojo cuando ya es letal: es el unico de
     * estos que te hace perder la partida, y cuantos hacen falta lo dice el
     * motor ({@code GameView.getPoisonCountersToLose}), que sabe de variantes.
     */
    public void setCounters(final com.google.common.collect.Multiset<forge.game.card.CounterType> counters,
                            final int shards, final int poisonToLose,
                            final String controlledBy,
                            final int speed, final String speedText) {
        playerCounters.getChildren().clear();
        addSpeedPill(speed, speedText);
        if (controlledBy != null && !controlledBy.isBlank()) {
            // Alguien te esta jugando el turno (Mindslaver y compania). Pasa
            // poquisimo, y justo por eso hay que decirlo: sin un cartel, lo que
            // ve el jugador es que la partida hace cosas solas.
            final Label pill = new Label(NeoText.get("bar.controlledBy", controlledBy));
            pill.getStyleClass().addAll("player-counter", "player-counter-control");
            playerCounters.getChildren().add(pill);
        }
        if (counters != null) {
            final java.util.List<forge.game.card.CounterType> types =
                    new java.util.ArrayList<>(counters.elementSet());
            types.sort(java.util.Comparator.comparing(forge.game.card.CounterType::getName));
            for (final forge.game.card.CounterType type : types) {
                final int n = counters.count(type);
                if (n <= 0) {
                    continue;
                }
                final Label pill = new Label(n + " " + counterName(type));
                pill.getStyleClass().add("player-counter");
                if (type.is(forge.game.card.CounterEnumType.POISON)) {
                    pill.getStyleClass().add("player-counter-poison");
                    pill.pseudoClassStateChanged(COUNTER_LETHAL,
                            poisonToLose > 0 && n >= poisonToLose);
                } else {
                    // El color lo pone el motor: no hay lista fija que mantener.
                    pill.setStyle("-fx-border-color: rgb(" + type.getRed() + ","
                            + type.getGreen() + "," + type.getBlue() + ");");
                }
                playerCounters.getChildren().add(pill);
            }
        }
        if (shards > 0) {
            // Los fragmentos de mana de Alchemy no son un contador: van aparte.
            final Label pill = new Label(shards + " " + NeoText.get("bar.shards"));
            pill.getStyleClass().add("player-counter");
            playerCounters.getChildren().add(pill);
        }
        final boolean any = !playerCounters.getChildren().isEmpty();
        playerCounters.setVisible(any);
        playerCounters.setManaged(any);
    }

    /**
     * Lo que este jugador <b>tiene</b> de la mesa: ser el monarca, tener la
     * iniciativa. Van las primeras de la fila de pastillas.
     *
     * <p>El motor los publica como una carta de efecto en SU zona de mando
     * ("The Monarch", "The Initiative"), y del rival la zona de mando es solo
     * un contador: si el monarca era el rival, no habia forma de saberlo sin
     * abrirsela. Reportado jugando el 25-09-2026. Es lo mismo que le pasaba a
     * la velocidad ({@link #addSpeedPill}).
     *
     * <p>Se puede llamar antes o despues de {@link #setCounters}: quita las
     * suyas y las vuelve a poner delante.
     *
     * @param titles los textos ya traducidos; vacia si no tiene nada
     */
    public void setTitles(final java.util.List<String> titles) {
        playerCounters.getChildren().removeIf(n -> n.getStyleClass().contains("player-counter-title"));
        if (titles != null) {
            int at = 0;
            for (final String t : titles) {
                final Label pill = new Label(t);
                pill.getStyleClass().addAll("player-counter", "player-counter-title");
                playerCounters.getChildren().add(at++, pill);
            }
        }
        final boolean any = !playerCounters.getChildren().isEmpty();
        playerCounters.setVisible(any);
        playerCounters.setManaged(any);
    }

    /**
     * Cuantas cartas ha robado este jugador este turno, si son mas de una
     * (Discord, 14-10-2026, con Orcish Bowmasters: <i>"sometimes AI plays
     * something that I didn't catch and it draws more ... I have no way of
     * knowing how much damage I can deal"</i>). Cada disparo se pone en la pila
     * de uno en uno, eligiendo objetivo, asi que mientras eliges el primero los
     * demas no se ven en ningun sitio; lo que si se sabe es lo que ha robado.
     * Con una (la del paso de robar) no sale: seria ruido todos los turnos.
     *
     * <p>Lo da el motor ({@code PlayerView.getNumDrawnThisTurn}); antes solo
     * estaba en el texto del detalle, al pasar el raton. Va en la fila del
     * nombre ({@link #turnChips}): en la de abajo movia la mesa cada turno.
     */
    /**
     * El escudo de "este jugador esta protegido" (Discord, 06-11-2026: le
     * ataco con la mesa entera en fase por Teferi's Protection y no le hizo
     * nada, porque tenia proteccion contra todo y en la barra no lo ponia).
     * En la fila del nombre, como las robadas; el detalle, al pasar el raton.
     *
     * @param shields lo de {@code forge.neo.match.PlayerShield.of}; vacia lo quita
     */
    public void setProtection(final java.util.List<String> shields) {
        final String key = String.join("|", shields == null ? java.util.List.of() : shields);
        if (key.equals(protectionKey)) {
            return; // se llama en cada refresco: no rehacer el nodo ni su tooltip
        }
        protectionKey = key;
        turnChips.getChildren().removeIf(n -> n.getStyleClass().contains("player-counter-shield"));
        if (shields != null && !shields.isEmpty()) {
            final Label pill = new Label("\uD83D\uDEE1 " + forge.neo.match.PlayerShield.label());
            pill.getStyleClass().addAll("player-counter", "player-counter-shield");
            javafx.scene.control.Tooltip.install(pill,
                    new javafx.scene.control.Tooltip(forge.neo.match.PlayerShield.tooltip(shields)));
            turnChips.getChildren().add(0, pill);
        }
    }

    private String protectionKey = "";

    public void setDrawnThisTurn(final int drawn) {
        turnChips.getChildren().removeIf(n -> n.getStyleClass().contains("player-counter-drawn"));
        if (drawn > 1) {
            final Label pill = new Label(drawn + " " + NeoText.get("bar.drawn"));
            pill.getStyleClass().addAll("player-counter", "player-counter-drawn");
            javafx.scene.control.Tooltip.install(pill,
                    new javafx.scene.control.Tooltip(NeoText.get("bar.drawn.tip", drawn)));
            turnChips.getChildren().add(0, pill);
        }
    }

    /**
     * Cuantos hechizos ha lanzado este jugador este turno, desde el primero
     * (Discord, 18-10-2026: <i>"Spells played this turn. Helpful for Storm
     * cards in hand"</i>). Al pasar el raton, tambien los de todos: es lo que
     * cuenta la tormenta. Sale desde uno, no como las robadas: aqui uno ya es
     * dato, y la pastilla se va sola al cambiar de turno. Ver
     * {@link forge.neo.match.SpellsThisTurn}; se llama despues de
     * {@link #setCounters}, como {@link #setDrawnThisTurn}.
     */
    public void setSpellsThisTurn(final forge.neo.match.SpellsThisTurn.Count count) {
        turnChips.getChildren().removeIf(n -> n.getStyleClass().contains("player-counter-spells"));
        if (count != null && count.mine() > 0) {
            final Label pill = new Label(NeoText.get(count.mine() == 1 ? "bar.spells.one" : "bar.spells",
                    count.mine()));
            pill.getStyleClass().addAll("player-counter", "player-counter-spells");
            javafx.scene.control.Tooltip.install(pill, new javafx.scene.control.Tooltip(
                    NeoText.get("bar.spells.tip", count.mine(), count.all())));
            turnChips.getChildren().add(pill);
        }
    }

    /**
     * Las maldiciones que encantan a este jugador y las batallas que protege
     * (Discord, 03-10-2026: <i>"there's no way to actually tell who is
     * actually cursed without simply remembering or checking the log"</i>).
     *
     * <p>Por las reglas estan en la mesa de quien las controla, y ahi se
     * quedan; lo que faltaba era verlas desde el lado del que las SUFRE. Van en
     * la fila de pastillas, detras de monarca e iniciativa, con el nombre de la
     * carta; clicarla la ensenya entera. La carta, en su mesa, lleva ademas un
     * marcador con a quien va ({@code CardNode.refreshMarkers}). Ver
     * {@link forge.neo.match.AttachedToPlayer}.
     *
     * <p>Se llama despues de {@link #setCounters}, como {@link #setTitles}:
     * quita las suyas y las vuelve a poner.
     */
    public void setAttached(final java.util.List<forge.game.card.CardView> curses,
                            final java.util.List<forge.game.card.CardView> battles) {
        playerCounters.getChildren().removeIf(n -> n.getStyleClass().contains("player-counter-attached"));
        if (curses != null) {
            for (final forge.game.card.CardView c : curses) {
                playerCounters.getChildren().add(attachedPill(c, "player-counter-curse", "bar.curse.tip"));
            }
        }
        if (battles != null) {
            for (final forge.game.card.CardView c : battles) {
                playerCounters.getChildren().add(attachedPill(c, "player-counter-battle", "bar.battle.tip"));
            }
        }
        final boolean any = !playerCounters.getChildren().isEmpty();
        playerCounters.setVisible(any);
        playerCounters.setManaged(any);
    }

    private Label attachedPill(final forge.game.card.CardView card, final String style, final String tipKey) {
        final Label pill = new Label(forge.neo.match.AttachedToPlayer.nameOf(card));
        pill.getStyleClass().addAll("player-counter", "player-counter-attached", style);
        final forge.game.player.PlayerView owner = card.getController();
        pill.setTooltip(new javafx.scene.control.Tooltip(
                NeoText.get(tipKey, owner == null ? "?" : owner.getName())));
        pill.setCursor(javafx.scene.Cursor.HAND);
        // Como las reliquias: mirarla no es elegir a este jugador de objetivo.
        pill.setOnMouseClicked(e -> {
            e.consume();
            forge.neo.ui.CardZoom.show(pill, card);
        });
        return pill;
    }

    private static final javafx.css.PseudoClass COUNTER_LETHAL =
            javafx.css.PseudoClass.getPseudoClass("lethal");

    private static final javafx.css.PseudoClass SPEED_MAX =
            javafx.css.PseudoClass.getPseudoClass("max");

    /**
     * La velocidad, la primera de las pastillas.
     *
     * <p>Va aqui y no en la zona de mando porque del rival <b>no se ve la zona
     * de mando</b>, solo su contador: la velocidad del rival era invisible a
     * menos que se te ocurriera abrirsela, y es justo el dato por el que
     * decides si te puede matar este turno.
     *
     * <p>La maxima se marca aparte. No es "uno mas que tres": es el escalon en
     * el que se encienden las habilidades que dicen <i>si vas a velocidad
     * maxima</i>, o sea que cambia lo que las cartas hacen. Ver
     * {@link forge.neo.match.PlayerSpeed}, que explica por que hay que
     * deducirla en vez de pedirla.
     */
    private void addSpeedPill(final int speed, final String speedText) {
        if (speed == forge.neo.match.PlayerSpeed.NONE) {
            return;
        }
        final String text;
        if (speed == forge.neo.match.PlayerSpeed.MAX) {
            text = NeoText.get("bar.speedMax");
        } else if (speed == forge.neo.match.PlayerSpeed.UNREADABLE) {
            // No se pudo leer el numero. Se ensenya lo que dice el motor, que
            // ya viene traducido, en vez de inventarse una cifra.
            if (speedText == null || speedText.isBlank()) {
                return;
            }
            text = speedText;
        } else {
            text = NeoText.get("bar.speed", String.valueOf(speed));
        }
        final Label pill = new Label(text);
        pill.getStyleClass().addAll("player-counter", "player-counter-speed");
        pill.pseudoClassStateChanged(SPEED_MAX, speed == forge.neo.match.PlayerSpeed.MAX);
        playerCounters.getChildren().add(pill);
    }

    /**
     * Como se llama un contador de jugador en cristiano.
     *
     * <p>El motor los abrevia para que quepan sobre una carta ({@code POISN},
     * {@code NRG}) y <b>no los traduce</b> ni siquiera en su propia interfaz.
     * Aqui hay sitio de sobra, asi que los cinco que existen de verdad llevan
     * su nombre entero; cualquier otro sale como lo diga el motor, que es
     * mejor que no salir.
     */
    private static String counterName(final forge.game.card.CounterType type) {
        if (type.is(forge.game.card.CounterEnumType.POISON)) {
            return NeoText.get("counter.poison");
        }
        if (type.is(forge.game.card.CounterEnumType.ENERGY)) {
            return NeoText.get("counter.energy");
        }
        if (type.is(forge.game.card.CounterEnumType.EXPERIENCE)) {
            return NeoText.get("counter.experience");
        }
        if (type.is(forge.game.card.CounterEnumType.RAD)) {
            return NeoText.get("counter.rad");
        }
        if (type.is(forge.game.card.CounterEnumType.TICKET)) {
            return NeoText.get("counter.ticket");
        }
        return type.getCounterOnCardDisplayName();
    }

    /**
     * Que hacer al clicar un pip de mana.
     *
     * <p>Es como se gasta el mana flotante durante un pago: el motor lo recibe
     * por {@code IGameController.useMana(byte)}. Sin esto, el mana que sobra de
     * una tierra que produce dos se queda ahi y no hay forma de usarlo.
     */
    public void setOnManaClicked(final java.util.function.Consumer<Byte> handler) {
        this.onMana = handler;
    }

    /** Destaca la reserva de mana mientras hay un pago en curso. */
    public void setManaPoolActive(final boolean on) {
        manaPips.pseudoClassStateChanged(POOL_ACTIVE, on);
    }

    private static final javafx.css.PseudoClass POOL_ACTIVE =
            javafx.css.PseudoClass.getPseudoClass("pool-active");

    private java.util.function.Consumer<Byte> onMana;

    private void addPip(final int colour, final String letter, final int amount) {
        if (amount <= 0) {
            return;
        }
        // El simbolo de Forge (itch.io, 06-11-2026), con cuantos en la esquina:
        // dentro del dibujo el numero no se leeria. Sin el, la pastilla de
        // color de siempre con el numero dentro.
        final javafx.scene.Node icon = ManaIcons.pip(letter, amount, UiScale.px(20));
        final javafx.scene.Node pip;
        if (icon != null) {
            pip = icon;
            pip.getStyleClass().add("mana-pip-icon");
        } else {
            final Label circle = new Label(amount > 1 ? String.valueOf(amount) : "");
            circle.getStyleClass().addAll("mana-pip", "mana-" + letter.toLowerCase());
            UiScale.fixedCircle(circle, 20);
            circle.setAlignment(Pos.CENTER);
            pip = circle;
        }
        final StackPane sp = new StackPane(pip);
        markRestricted(sp, pip, (byte) colour, amount);
        sp.setCursor(javafx.scene.Cursor.HAND);
        sp.setOnMouseClicked(e -> {
            // No dejar que el click llegue a la barra: clicar un pip no debe
            // valer ademas como "elegir a este jugador".
            e.consume();
            if (onMana != null) {
                onMana.accept((byte) colour);
            }
        });
        manaPips.getChildren().add(sp);
    }

    /**
     * El maná de la reserva que solo vale para algunas cosas (Shang-Chi,
     * Karolina Dean...), por color. Lo da {@link forge.neo.match.RestrictedMana};
     * se pone ANTES de {@link #setMana}, que es quien pinta.
     */
    public void setRestrictedMana(final java.util.Map<Byte, List<forge.neo.match.RestrictedMana.Source>> map) {
        this.restrictedMana = map == null ? java.util.Map.of() : map;
    }

    private java.util.Map<Byte, List<forge.neo.match.RestrictedMana.Source>> restrictedMana = java.util.Map.of();

    /**
     * Si parte del maná de este pip está restringido: brillo ámbar (un efecto,
     * no un borde: no cambia el tamaño del pip) y, al pasar el ratón, cuánto
     * y la frase de la carta que lo dice.
     *
     * <p>Sigue siendo UN pip por color: clicarlo manda solo el color
     * ({@code useMana}) y el motor elige qué maná de ese color gasta, así que
     * dos pips del mismo color parecerían una elección que no existe.
     */
    private void markRestricted(final StackPane sp, final javafx.scene.Node pip,
                                final byte colour, final int amount) {
        // El texto, del jar: el mismo que la pulsacion larga de Android.
        final String tip = forge.neo.match.RestrictedMana.describe(restrictedMana, colour, amount);
        if (tip.isEmpty()) {
            return;
        }
        pip.getStyleClass().add("mana-pip-restricted");
        if (Boolean.getBoolean("neo.restrictedMana.log")) {
            // El Tooltip es una ventana aparte: --snapshot no lo captura.
            System.out.println("[mana restringido] " + tip.toString().replace("\n", " | "));
        }
        final javafx.scene.control.Tooltip t = new javafx.scene.control.Tooltip(tip.toString());
        t.setWrapText(true);
        t.setMaxWidth(UiScale.px(420));
        t.setShowDelay(javafx.util.Duration.millis(250));
        javafx.scene.control.Tooltip.install(sp, t);
    }
}

