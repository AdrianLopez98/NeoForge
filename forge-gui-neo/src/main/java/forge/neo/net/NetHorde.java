package forge.neo.net;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import forge.deck.Deck;
import forge.game.player.RegisteredPlayer;
import forge.neo.NeoText;
import forge.neo.horde.Horde;
import forge.neo.horde.HordeBattle;
import forge.neo.match.NeoFormat;

/**
 * <b>La Horda en la partida privada</b> (Ana, 21-12-2026: <i>"que se pueda
 * jugar online con amigos, como cualquier otro modo"</i>).
 *
 * <p>No es una variante de Forge: la sala no sabe nada de ella. Todos los
 * asientos de la sala (amigos e IA) son <b>supervivientes</b>, y la Horda
 * se sienta <b>al empezar y solo en el anfitrion</b>
 * ({@link NetHostedMatch#startMatch}), como un jugador IA mas con su mazo y su
 * carta de reglas. Asi sus cartas, que no estan en la base de cartas, no
 * viajan nunca por el cable: lo que ve el invitado es la partida, que ya sabe
 * pintarlas ({@code HordeFace}).
 *
 * <p>Lo que SI tiene que saber el invitado es que en la sala se juega contra la
 * Horda, y {@code GameLobbyData} no tiene donde meterlo. Viaja por el chat, con
 * una marca que la pantalla no ensenya ({@link #MARKER}), como la version
 * ({@link NetBuild}): el anfitrion la manda al cambiarla y a cada uno que llega.
 *
 * <p>Sin JavaFX: Android la usa por el jar, de anfitrion y de invitado.
 */
public final class NetHorde {

    /** Lo que empieza una linea de chat que en realidad dice a que Horda se juega. */
    public static final String MARKER = "[neoforge-horde:";
    /** Una horda distinta en cada partida. */
    public static final String RANDOM = "random";
    private static final String OFF = "off";
    /** Cuantos supervivientes como mucho: los de la Horda en solitario, tu y tres aliados. */
    public static final int MAX_SURVIVORS = HordeBattle.MAX_ALLIES + 1;

    /**
     * <b>Anfitrion</b>: cuando hay que decir (otra vez) a que Horda se juega.
     * Al cambiarla, y cada vez que hay MAS asientos remotos que la ultima vez:
     * es lo que pilla al que entra despues, tambien al que se va y vuelve, y al
     * que se llama y lleva lo mismo que el anfitrion (que {@code onBuild} toma
     * por el eco del propio anfitrion y no contesta). Lo usan
     * {@code NeoOnline.announceHorde} y {@code lobbycheck}, para que la prueba
     * vaya por el mismo camino que la partida.
     */
    public static final class Announcer {
        private boolean said;
        private NetHorde last;
        private int remotes;

        /**
         * La linea que hay que repartir ahora, o null si no toca. Firmada con
         * el nombre del asiento 0, que es con el que el invitado reconoce al
         * anfitrion ({@code NeoLobby.readHordeMessage}): asi no dependen de que
         * dos sitios calculen el mismo nombre.
         */
        public synchronized forge.gamemodes.net.event.MessageEvent next(final forge.gamemodes.match.GameLobby l) {
            if (l == null || l.getNumberOfSlots() == 0) {
                return null;
            }
            final NetHorde now = NeoLobby.hordeOf(l);
            int count = 0;
            for (int i = 0; i < l.getNumberOfSlots(); i++) {
                final forge.gamemodes.match.LobbySlot s = l.getSlot(i);
                if (s != null && s.getType() == forge.gamemodes.match.LobbySlotType.REMOTE) {
                    count++;
                }
            }
            final boolean changed = !said ? now != null : !java.util.Objects.equals(now, last);
            final boolean newcomer = count > remotes && now != null;
            remotes = count;
            if (!changed && !newcomer) {
                return null;
            }
            said = true;
            last = now;
            return new forge.gamemodes.net.event.MessageEvent(l.getSlot(0).getName(), message(now));
        }
    }

    /** El identificador de la horda ({@code Horde.getId()}) o {@link #RANDOM}. */
    public final String horde;
    public final HordeBattle.Level level;
    public final HordeBattle.Size size;
    public final HordeBattle.Life life;

    public NetHorde(final String horde, final HordeBattle.Level level, final HordeBattle.Size size,
                    final HordeBattle.Life life) {
        this.horde = horde == null ? RANDOM : horde;
        this.level = level;
        this.size = size;
        this.life = life;
    }

    /** La de fabrica: al azar, normal, corta y 40 vidas, como la pantalla de la Horda. */
    public static NetHorde defaults() {
        return new NetHorde(RANDOM, HordeBattle.Level.NORMAL, HordeBattle.Size.SHORT, HordeBattle.Life.FORTY);
    }

    public NetHorde withHorde(final String id) {
        return new NetHorde(id, level, size, life);
    }

    public NetHorde withLevel(final HordeBattle.Level l) {
        return new NetHorde(horde, l, size, life);
    }

    public NetHorde withSize(final HordeBattle.Size s) {
        return new NetHorde(horde, level, s, life);
    }

    public NetHorde withLife(final HordeBattle.Life v) {
        return new NetHorde(horde, level, size, v);
    }

    // ------------------------------------------------------------------
    // Por el chat
    // ------------------------------------------------------------------

    /** La linea de chat que dice a que Horda se juega; con null, que ya no se juega. */
    public static String message(final NetHorde h) {
        return MARKER + (h == null ? OFF : h.horde + "," + h.level + "," + h.size + "," + h.life) + "]";
    }

    /** Si esa linea de chat es una de estas (y no una frase para nadie). */
    public static boolean isMessage(final String text) {
        final String t = text == null ? "" : text.trim();
        return t.startsWith(MARKER) && t.endsWith("]");
    }

    /**
     * La Horda que dice una linea de {@link #isMessage}: null si es la de
     * apagarla, o si viene de otra version y no se entiende (mejor no ensenyar
     * nada que ensenyar algo falso).
     */
    public static NetHorde parse(final String text) {
        if (!isMessage(text)) {
            return null;
        }
        final String t = text.trim();
        final String body = t.substring(MARKER.length(), t.length() - 1);
        final String[] p = body.split(",");
        if (p.length != 4) {
            return null;
        }
        try {
            final String id = p[0].trim();
            // La hecha por el anfitrion no la tienes: su nombre viaja en el identificador.
            if (!RANDOM.equals(id) && !forge.neo.horde.MyHordes.isId(id) && Horde.find(id) == null) {
                return null;
            }
            return new NetHorde(id, HordeBattle.Level.valueOf(p[1].trim()), HordeBattle.Size.valueOf(p[2].trim()),
                    HordeBattle.Life.valueOf(p[3].trim()));
        } catch (final RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // La partida
    // ------------------------------------------------------------------

    /** La horda de esta partida: la elegida, o una al azar si es {@link #RANDOM}. */
    public Horde pick(final Random random) {
        final Horde h = RANDOM.equals(horde) ? null : Horde.byId(horde);
        if (h != null) {
            return h;
        }
        final List<Horde> all = Horde.all();
        return all.get(random.nextInt(all.size()));
    }

    /**
     * Los jugadores que ha montado la sala, convertidos en supervivientes, y la
     * Horda la ULTIMA (juega cuando ya han jugado todos). El primero de la sala
     * (el anfitrion) se lleva el primer turno, como "tu" en la Horda de siempre.
     * <b>Solo en el anfitrion</b>, desde {@link NetHostedMatch}.
     */
    public List<RegisteredPlayer> seat(final List<RegisteredPlayer> players, final NeoFormat format,
                                       final Random random) {
        if (players.isEmpty() || players.size() > MAX_SURVIVORS) {
            throw new IllegalArgumentException("la Horda en red es para 1 a " + MAX_SURVIVORS
                    + " supervivientes: " + players.size());
        }
        final Horde h = pick(random);
        final List<Deck> others = new ArrayList<>();
        for (int i = 1; i < players.size(); i++) {
            others.add(players.get(i).getDeck());
        }
        final HordeBattle battle = new HordeBattle(h, level, size, life, format,
                h.getName(), random, others);
        final List<RegisteredPlayer> out = new ArrayList<>(players.size() + 1);
        for (int i = 0; i < players.size(); i++) {
            battle.dressSurvivor(players.get(i), i == 0);
            out.add(players.get(i));
        }
        out.add(battle.hordeSeat());
        return out;
    }

    /** "Zombies · Normal · 5 turns · Short · 45 · 40 life", para la sala. */
    public String describe() {
        return describe(1);
    }

    /**
     * Igual, con las cartas que tendra de verdad con esos supervivientes
     * ({@link forge.neo.horde.HordeBattle#cards}): el anfitrion las ve asi en su
     * desplegable, y el invitado leia las de uno solo.
     */
    public String describe(final int survivors) {
        final String name = RANDOM.equals(horde) ? NeoText.get("lobby.horde.random")
                : Horde.name(horde);
        return NeoText.get("lobby.horde.summary", name,
                NeoText.get("horde.level." + level.name(), level.setupTurns),
                NeoText.get("horde.size." + size.name(), forge.neo.horde.HordeBattle.cards(size,
                        Math.max(1, Math.min(survivors, MAX_SURVIVORS)))),
                life.points);
    }

    @Override
    public boolean equals(final Object o) {
        return o instanceof NetHorde h && h.horde.equals(horde) && h.level == level && h.size == size
                && h.life == life;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(horde, level, size, life);
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%s %s %s %s", horde, level, size, life);
    }
}
