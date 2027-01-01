package forge.neo.android.compat

/**
 * LO QUE ANDROID 8-13 NO TRAE DE JAVA 16 (decision 423).
 *
 * El build cambia cada `Stream.toList()` de las clases `forge.*` por una
 * llamada a esto (`StreamToListShim`, en app/build.gradle.kts): Android solo
 * lo trae desde la API 34, y en un movil anterior revienta con
 * `NoSuchMethodError`.  Hace lo mismo: una lista que no se puede cambiar y que
 * admite nulos.
 */
object Java16 {
    @JvmStatic
    fun <T> toList(stream: java.util.stream.Stream<T>): List<T> =
        java.util.Collections.unmodifiableList(stream.collect(java.util.stream.Collectors.toList()))
}
