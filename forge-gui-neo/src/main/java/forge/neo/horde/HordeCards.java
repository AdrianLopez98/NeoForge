package forge.neo.horde;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.item.PaperCard;
import forge.item.PaperToken;
import forge.model.FModel;
import forge.neo.NeoText;

/**
 * Las cartas nuestras que hacen que la Horda sea la Horda.
 *
 * <p>El motor no tiene este modo, pero si sabe hacer cada una de sus reglas si se
 * las pide una carta. Asi que las reglas son <b>una carta en la zona de mando de
 * la Horda</b> ({@link #controller}), con el guion de siempre de Forge, y las
 * fichas de su biblioteca son cartas-ficha ({@link #tokenCard}) que al
 * revelarse se cambian por la ficha de verdad. Ni una linea del motor tocada.
 *
 * <h2>No se registran en la base de cartas</h2>
 *
 * <p>Las reliquias de Ascenso entran en {@code CardDb} y por eso hay que
 * sacarlas luego a mano del constructor, de la Quest y de la enciclopedia. Estas
 * NO: se crean para la partida y van sueltas en el mazo y en la zona de mando.
 * Asi ningun otro modo puede verlas (Ana, 19-12-2026: <i>"que no por culpa de
 * este modo se rompa algo de quest"</i>). Lo vigila {@code hordecheck}.
 */
public final class HordeCards {

    /** Lo que llevan delante las cartas-ficha, para distinguirlas de las de verdad. */
    static final String TOKEN_PREFIX = "Horde ";

    /**
     * Con este nombre el motor da el primer turno a quien la tenga, sin moneda
     * ni preguntar si sales o robas ({@code GameAction.determineFirstTurnPlayer}).
     */
    static final String FIRST_TURN = "Power Play";

    private HordeCards() {
    }

    /** El nombre de la carta-ficha de ese guion: "Horde Zombie Giant". */
    static String tokenName(final PaperToken token) {
        final String name = token.getRules().getName();
        return TOKEN_PREFIX + (name.endsWith(" Token") ? name.substring(0, name.length() - 6) : name);
    }

    static PaperToken token(final String script) {
        final PaperToken t = FModel.getMagicDb().getAllTokens().getToken(script);
        if (t == null) {
            throw new IllegalStateException("no existe la ficha " + script);
        }
        return t;
    }

    /**
     * La carta-ficha: una carta con el nombre, los tipos, la fuerza y la imagen
     * de la ficha. Solo se ve al revelarla y al molerla.
     */
    static PaperCard tokenCard(final String name, final PaperToken token) {
        final CardRules r = token.getRules();
        final List<String> lines = new ArrayList<>(Arrays.asList(
                "Name:" + name, "ManaCost:no cost", "Types:" + r.getType()));
        if (r.getPower() != null && !r.getPower().isEmpty()) {
            lines.add("PT:" + r.getPower() + "/" + r.getToughness());
        }
        lines.add("AI:RemoveDeck:All");
        lines.add("Oracle:A token of the Horde.");
        return paper(lines, token.getImageKey(false));
    }

    /**
     * La carta que lleva las reglas.
     *
     * @param setupTurns cuantos turnos tiene CADA superviviente antes de que se mueva
     * @param untouchable si el danyo no le hace nada hasta que llega: ver {@link HordeBattle#raid}
     * @param survivors  cuantos supervivientes hay: tu y tus aliados
     * @param tokens     nombre de carta-ficha -> guion de la ficha
     * @param imageKey   la de {@link HordeFace}: se dibuja, no es una imagen
     */
    static PaperCard controller(final String name, final int setupTurns, final boolean untouchable,
                                final int survivors, final Map<String, String> tokens, final String imageKey) {
        return paper(controllerScript(name, setupTurns, untouchable, survivors, tokens), imageKey);
    }

    static List<String> controllerScript(final String name, final int setupTurns, final boolean untouchable,
                                         final int survivors, final Map<String, String> tokens) {
        // El contador suma un turno por superviviente, asi que con aliados la
        // espera son setupTurns RONDAS: cada uno juega sus turnos, no los repartis.
        final int waitTurns = setupTurns * Math.max(1, survivors);
        final String ready = "CheckSVar$ SurvivorTurns | SVarCompare$ GE" + waitTurns;
        final StringBuilder notToken = new StringBuilder("Card");
        final StringBuilder isToken = new StringBuilder();
        for (final String token : tokens.keySet()) {
            notToken.append(notToken.length() == 4 ? "." : "+").append("!named").append(token);
            isToken.append(isToken.length() == 0 ? "" : ",").append("Card.YouOwn+named").append(token);
        }
        final List<String> s = new ArrayList<>();
        s.add("Name:" + name);
        s.add("ManaCost:no cost");
        s.add("Types:Enchantment");

        // ---- los turnos de preparacion ----
        //
        // Se cuentan los del superviviente, no los de la Horda: un turno que el
        // motor se salta no suma en Player.getTurn, y contando los de ella no
        // empezaria nunca.
        s.add("T:Mode$ Phase | Phase$ Upkeep | ValidPlayer$ Opponent | TriggerZones$ Command | Static$ True"
                + " | Execute$ CountTurn");
        s.add("SVar:CountTurn:DB$ StoreSVar | SVar$ SurvivorTurns | Type$ CountSVar"
                + " | Expression$ SurvivorTurns/Plus.1");
        s.add("SVar:SurvivorTurns:Number$0");
        s.add("R:Event$ BeginTurn | ActiveZones$ Command | ValidPlayer$ You | CheckSVar$ SurvivorTurns"
                + " | SVarCompare$ LT" + waitTurns + " | Skip$ True | Description$ The Horde waits while"
                + " each survivor takes their first " + setupTurns + " turns.");
        String hurts = "";
        if (untouchable) {
            // Llega en su primer mantenimiento: los turnos que se salta no lo tienen.
            s.add("T:Mode$ Phase | Phase$ Upkeep | ValidPlayer$ You | TriggerZones$ Command | Static$ True"
                    + " | Execute$ Arrive");
            s.add("SVar:Arrive:DB$ StoreSVar | SVar$ HordeArrived | Type$ Number | Expression$ 1");
            s.add("SVar:HordeArrived:Number$0");
            hurts = " | CheckSVar$ HordeArrived | SVarCompare$ GE1";
        }

        // ---- no roba, no pierde por vida y no gana vida ----
        s.add("R:Event$ BeginPhase | ActiveZones$ Command | ValidPlayer$ You | Phase$ Draw | Skip$ True"
                + " | Description$ Skip your draw step.");
        // SpellEffect se queda FUERA a proposito: es por donde pierde la propia
        // Horda (mas abajo), y una carta que diga "pierde la partida" vale.
        // Y SIN Description$: el motor la escribe en el registro cada vez que lo
        // comprueba, y con la vida bajo cero lo llenaba entero. Va en el Oracle.
        s.add("R:Event$ GameLoss | ActiveZones$ Command | ValidPlayer$ You"
                + " | ValidLoseReason$ LifeReachedZero,Milled,Poisoned,CommanderDamage | Layer$ CantHappen");
        s.add("S:Mode$ CantGainLife | ValidPlayer$ You | EffectZone$ Command | Description$ The Horde can't"
                + " gain life.");

        // ---- el danyo se come la biblioteca ----
        s.add("T:Mode$ LifeLost | ValidPlayer$ You | TriggerZones$ Command | Static$ True" + hurts
                + " | Execute$ MillLife"
                + " | TriggerDescription$ Whenever the Horde loses life, it mills that many cards.");
        s.add("SVar:MillLife:DB$ Mill | Defined$ You | NumCards$ LifeLost");
        s.add("SVar:LifeLost:TriggerCount$LifeAmount");
        s.add("T:Mode$ CounterAddedOnce | ValidPlayer$ You | CounterType$ POISON | TriggerZones$ Command"
                + " | Static$ True" + hurts
                + " | Execute$ MillPoison | TriggerDescription$ Whenever the Horde gets poison"
                + " counters, it mills that many cards.");
        s.add("SVar:MillPoison:DB$ Mill | Defined$ You | NumCards$ PoisonAmount");
        s.add("SVar:PoisonAmount:TriggerCount$Amount");

        // ---- sus criaturas ----
        s.add("S:Mode$ Continuous | Affected$ Creature.YouCtrl | AddKeyword$ Haste | EffectZone$ Command"
                + " | Description$ Creatures the Horde controls have haste,");
        s.add("S:Mode$ MustAttack | ValidCreature$ Creature.YouCtrl | EffectZone$ Command"
                + " | Description$ attack each combat if able,");
        s.add("S:Mode$ CantBlock | ValidCard$ Creature.YouCtrl | EffectZone$ Command"
                + " | Description$ and can't block.");

        // ---- el turno de la Horda ----
        //
        // Revela hasta una carta que no sea ficha: las fichas entran, la carta se
        // lanza sin pagar, y lo que no se pudo lanzar (sin objetivo) va al
        // cementerio. Despues, lo que le hayan devuelto a la mano.
        //
        // Con aliados, una vez por cada superviviente que siga en pie: la regla
        // multijugador de "Battle the Horde" (Wizards, 2014: una carta mas por
        // turno por cada jugador de mas). Medido el 21-12-2026: revelando una sola
        // vez, con tres aliados los supervivientes ganaban 24 de 24. Por los que
        // siguen EN PIE y no por los que empezaron: aqui cada uno tiene sus vidas,
        // y si cae uno no le carga su parte a los demas. Solo, el de siempre.
        s.add("T:Mode$ Phase | Phase$ Main1 | ValidPlayer$ You | TriggerZones$ Command | " + ready
                + " | Execute$ " + (survivors > 1 ? "RevealEach" : "Reveal")
                + " | TriggerDescription$ " + text(survivors > 1 ? "horde.card.turn.team" : "horde.card.turn"));
        if (survivors > 1) {
            s.add("SVar:RevealEach:DB$ Repeat | RepeatSubAbility$ Reveal | MaxRepeat$ SurvivorsLeft");
            s.add("SVar:SurvivorsLeft:PlayerCountOpponents$Amount");
        }
        // Las fichas que le hayan hecho robar cuentan como reveladas.
        final String handTokens = "DB$ ChangeZoneAll | ChangeType$ " + (isToken.length() == 0 ? "Card.Self" : isToken)
                + " | Origin$ Hand | Destination$ Exile | RememberChanged$ True | SubAbility$ Dig";
        s.add("SVar:Reveal:" + handTokens);
        s.add("SVar:Dig:DB$ DigUntil | Defined$ You | Valid$ " + notToken + " | FoundDestination$ Exile"
                + " | RevealedDestination$ Exile | RememberFound$ True | RememberRevealed$ True"
                + " | SubAbility$ Token0");
        int i = 0;
        for (final Map.Entry<String, String> e : tokens.entrySet()) {
            s.add("SVar:Token" + i + ":DB$ Token | TokenOwner$ You | TokenAmount$ Amount" + i
                    + " | TokenScript$ " + e.getValue() + " | SubAbility$ Token" + (i + 1));
            s.add("SVar:Amount" + i + ":Remembered$Valid Card.named" + e.getKey());
            i++;
        }
        s.add("SVar:Token" + i + ":DB$ RemoveFromGame | Defined$ Valid" + (isToken.length() == 0 ? " Card.Self"
                : "Exile " + isToken) + " | SubAbility$ CastFound");
        s.add("SVar:CastFound:DB$ Play | Defined$ Remembered" + notToken.substring(4) + " | ValidSA$ Spell"
                + " | WithoutManaCost$ True | SubAbility$ BuryRest");
        s.add("SVar:BuryRest:DB$ ChangeZoneAll | ChangeType$ Card.IsRemembered | Origin$ Exile"
                + " | Destination$ Graveyard | SubAbility$ Forget");
        s.add("SVar:Forget:DB$ Cleanup | ClearRemembered$ True | SubAbility$ CastHand");
        s.add("SVar:CastHand:DB$ Play | Valid$ Card.YouOwn | ValidZone$ Hand | Amount$ All | ValidSA$ Spell"
                + " | WithoutManaCost$ True");

        // ---- las cartas-ficha que llegan al cementerio dejan de existir ----
        //
        // Molidas o desde donde sea, como una ficha: si se quedaran, contarian
        // para las cartas que miran su cementerio y se podrian reanimar.
        if (isToken.length() > 0) {
            s.add("T:Mode$ ChangesZone | ValidCard$ " + isToken + " | Origin$ Any | Destination$ Graveyard"
                    + " | TriggerZones$ Command | Static$ True | Execute$ Vanish");
            s.add("SVar:Vanish:DB$ RemoveFromGame | Defined$ ValidGraveyard " + isToken);
        }

        // ---- y como se le gana ----
        //
        // La pila cuenta: la ultima carta de la biblioteca puede estar ahi,
        // lanzandose, con la mesa todavia vacia. Y se mira OTRA VEZ al resolverse:
        // el disparo salta tambien a mitad del revelado, con las ultimas cartas en
        // el exilio y sin entrar todavia, y la Horda perdia sin jugarlas.
        s.add("T:Mode$ Always | TriggerZones$ Command | CheckSVar$ HordeLeft | SVarCompare$ EQ0"
                + " | Execute$ HordeFalls | TriggerDescription$ " + text("horde.card.lose"));
        s.add("SVar:HordeFalls:DB$ LosesGame | Defined$ You | ConditionCheckSVar$ HordeLeft"
                + " | ConditionSVarCompare$ EQ0");
        s.add("SVar:HordeLeft:Count$ValidLibrary Card.YouOwn/Plus.HordeBoard");
        s.add("SVar:HordeBoard:Count$Valid Creature.YouCtrl/Plus.HordeStack");
        s.add("SVar:HordeStack:Count$ValidStack Card.YouOwn");

        s.add("AI:RemoveDeck:All");
        // En el idioma del juego, como el disparo: no son cartas de Magic con su
        // traduccion aparte, y lo que sale en la pila tiene que poder leerse.
        s.add("Oracle:" + String.join("\\n", text("horde.rules.card"),
                text(untouchable ? "horde.card.setup.raid" : survivors > 1 ? "horde.card.setup.team"
                        : "horde.card.setup", setupTurns),
                text(survivors > 1 ? "horde.card.turn.team" : "horde.card.turn"), text("horde.card.creatures"),
                text("horde.card.mill"),
                text("horde.card.immune"), text("horde.card.lose")));
        return s;
    }

    /** La que te da el primer turno. Se quita sola en cuanto empieza. */
    static PaperCard firstTurn(final String imageKey) {
        return paper(Arrays.asList("Name:" + FIRST_TURN, "ManaCost:no cost", "Types:Conspiracy",
                "T:Mode$ Phase | Phase$ Upkeep | TriggerZones$ Command | Static$ True | Execute$ Leave",
                "SVar:Leave:DB$ RemoveFromGame | Defined$ Self",
                "AI:RemoveDeck:All", "Oracle:" + text("horde.card.first.text")), imageKey);
    }

    /** Un texto nuestro dentro de un guion: sin los signos con los que Forge separa los trozos. */
    private static String text(final String key, final Object... args) {
        return NeoText.get(key, args).replace('|', '/').replace('$', 'S').replace("\n", "\\n");
    }

    private static PaperCard paper(final List<String> lines, final String imageKey) {
        final CardRules rules = new CardRules.Reader().readCard(lines, "horde");
        rules.setCustom();
        return new HordePaper(rules, imageKey);
    }

    /** Guion -> nombre, en el orden de la horda. Dos fichas con el mismo nombre se numeran. */
    static Map<String, String> tokenNames(final Horde horde) {
        final Map<String, String> byName = new LinkedHashMap<>();
        for (final String script : horde.getTokens().keySet()) {
            final String base = tokenName(token(script));
            String name = base;
            for (int n = 2; byName.containsKey(name); n++) {
                name = base + " " + n;
            }
            byName.put(name, script);
        }
        return byName;
    }

    /** Una carta nuestra con la imagen que se le diga. */
    private static final class HordePaper extends PaperCard {
        private static final long serialVersionUID = 1L;
        private final String imageKey;

        HordePaper(final CardRules rules, final String imageKey) {
            super(rules, CardEdition.UNKNOWN_CODE, CardRarity.Special);
            this.imageKey = imageKey;
        }

        @Override
        public String getImageKey(final boolean altState) {
            return imageKey;
        }
    }
}
