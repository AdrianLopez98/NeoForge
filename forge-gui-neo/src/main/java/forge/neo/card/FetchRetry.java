package forge.neo.card;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <b>Que una descarga que fallo UNA vez se pueda volver a pedir.</b>
 *
 * <p>El {@code ImageFetcher} de Forge apunta cada fichero que empieza a bajar y
 * solo lo borra de su lista si llega bien. Si falla (un corte de Scryfall, la
 * wifi que se va un momento), el fichero se queda "bajandose" para siempre:
 * toda peticion posterior se vuelve sin hacer nada y la carta sale sin arte
 * hasta que se cierra el juego. Nuestros reintentos ({@code CardImages}) lo
 * pedian otra vez, pero no llegaban a la red. Visto el 17-12-2026 investigando
 * el informe 12 de GitHub, en PC y en Android.
 *
 * <p>Sus listas son privadas y no se tocan (regla de oro). Pero la lista de
 * direcciones y el destino pasan por {@code getDownloadTask}, que es nuestro:
 * aqui se guarda lo que fallo, y la siguiente peticion de esa misma imagen se
 * hace con eso en vez de preguntarle a Forge.
 *
 * <p><b>Solo los fallos pasajeros</b> ({@link #transientFailure}). Un 404 es
 * que no esta: volver a pedirlo cada vez que se pinta la carta seria dar la
 * lata a Scryfall para nada.
 *
 * <p>Clase pura, sin JavaFX ni {@code javax.imageio}: la usa tambien Android.
 */
public final class FetchRetry {

    private static final class Failed {
        final String[] urls;
        final String dest;
        final Runnable notify;

        Failed(final String[] urls, final String dest, final Runnable notify) {
            this.urls = urls;
            this.dest = dest;
            this.notify = notify;
        }
    }

    /** Quien baja de verdad: lo mismo que {@code getDownloadTask}. */
    public interface Maker {
        Runnable task(String[] urls, String dest, Runnable notify);
    }

    /** Clave de imagen -> lo que se intento bajar y no llego. */
    private final Map<String, Failed> failed = new ConcurrentHashMap<>();

    /** La imagen que se esta pidiendo ahora. {@code fetchImage} solo corre en el hilo de interfaz. */
    private volatile String asking;

    /** Si en la tarea de ESTE hilo ha habido algun fallo pasajero. */
    private final ThreadLocal<Boolean> passing = new ThreadLocal<>();

    /** Antes de {@code super.fetchImage}; despues, {@link #asked()}. */
    public void asking(final String imageKey) {
        asking = imageKey;
    }

    public void asked() {
        asking = null;
    }

    /** De que imagen es la tarea que se esta creando; null si no viene de {@code fetchImage}. */
    public String current() {
        return asking;
    }

    /** Al empezar la tarea. */
    public void start() {
        passing.remove();
    }

    /** Sin red, Scryfall cortando o un 5xx: dentro de un rato puede ir bien. */
    public void transientFailure() {
        passing.set(Boolean.TRUE);
    }

    /** La tarea se ha quedado sin direcciones. Se guarda si el fallo era pasajero. */
    public void exhausted(final String imageKey, final String[] urls, final String dest, final Runnable notify) {
        if (imageKey != null && Boolean.TRUE.equals(passing.get())) {
            failed.put(imageKey, new Failed(urls, dest, notify));
        }
        passing.remove();
    }

    /**
     * La tarea para volver a bajar esa imagen, o null si no habia fallado: que
     * siga el camino de Forge. Se lleva lo guardado, asi que dos peticiones
     * seguidas no bajan lo mismo a la vez.
     *
     * <p>El aviso es el de la primera vez: Forge sigue teniendo apuntado a
     * quien la pidio, y cuando por fin llega le avisa y la borra de su lista.
     */
    public Runnable again(final String imageKey, final Maker maker) {
        final Failed f = imageKey == null ? null : failed.remove(imageKey);
        if (f == null) {
            return null;
        }
        asking(imageKey);
        try {
            return maker.task(f.urls, f.dest, f.notify);
        } finally {
            asked();
        }
    }
}
