package forge.neo.pad;

/** De donde se lee el mando. Todo, desde UN mismo hilo (SDL lo exige). */
public interface PadReader {
    /** Rellena {@code into}. False si ahora mismo no hay ningun mando. */
    boolean read(PadState into);

    /** El nombre del mando conectado, o null. */
    String name();

    void close();
}
