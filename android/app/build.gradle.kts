import java.io.File
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// ---------------------------------------------------------------------------
// Los jares del motor.
//
// NO se copian aqui: se leen de donde los deja la compilacion Maven del
// proyecto de escritorio.  Copiarlos crearia una segunda copia que se queda
// atras en silencio, que es exactamente el fallo que el proyecto padre lleva
// documentado en su seccion 4.  Ver las notas de diseño, decision 3.
// ---------------------------------------------------------------------------
val engineLibsPath: String = (project.findProperty("neo.engineLibs") as String?)
    ?: "../../forge/forge-gui-neo/target/lib"

val engineLibsDir: File = rootProject.layout.projectDirectory.dir(engineLibsPath).asFile

/**
 * Lo que se descarta y por que:
 *
 *  - javafx-*       : el toolkit del escritorio.  Aqui pinta Compose.
 *  - *-win / -osx- / -linux- : binarios nativos de otra plataforma (los trae
 *                     netty).  En un APK son peso muerto.
 *  - lwjgl-*, gdx-backend-lwjgl3, *-natives-desktop, gdx-controllers-desktop:
 *                     el backend de ESCRITORIO de libGDX y sus 53 jares de
 *                     binarios para Windows, Linux y macOS.  Llegan aqui
 *                     porque forge-gui-mobile-dev los arrastra.  En Android
 *                     libGDX corre sobre gdx-backend-android, asi que esto no
 *                     solo sobra: ademas se pisa entre si (dos jares de lwjgl
 *                     traen el mismo  liblwjgl_stb.so.sha1  y el empaquetado
 *                     se planta).  Ver las notas de diseño, seccion 6 punto 2.
 */
fun isForAndroid(name: String): Boolean {
    if (!name.endsWith(".jar")) return false
    if (name.startsWith("javafx-")) return false
    if (name.contains("-win.jar")) return false
    if (name.contains("-osx-") || name.contains("-linux-")) return false
    if (name.startsWith("lwjgl-")) return false
    // La pagina web de Forge (decision 850): la abre el PC en otro proceso. Aqui
    // no se arranca nunca, y son megas de JavaScript.
    if (name.startsWith("forge-gui-web-")) return false
    if (name.startsWith("gdx-backend-lwjgl3")) return false
    if (name.startsWith("gdx-controllers-desktop")) return false
    if (name.contains("-natives-desktop")) return false
    // El lector de WebP del escritorio (TwelveMonkeys, decision 810): va sobre
    // javax.imageio, que Android no tiene, y Android lee WebP de fabrica.
    if (name.startsWith("imageio-")) return false
    if (name.startsWith("common-lang-") || name.startsWith("common-io-") ||
        name.startsWith("common-image-")) return false
    return true
}

/**
 * El jar del propio modulo forge-gui-neo: `NeoFormat`, `DeckEditor`,
 * `DeckImporter`... la logica de mazos sin JavaFX que hace falta para el
 * editor (decision 27).  NO sale de `target/lib` - esa carpeta son las
 * DEPENDENCIAS del modulo, las deja ahi Maven aparte; el jar del modulo lo
 * deja en el `target/` de al lado, con su nombre de siempre.  Se referencia
 * igual que el resto (decision 3): no se copia ni una clase aqui.
 *
 * Este jar TAMBIEN mezcla JavaFX (`forge.neo.ui`, `NeoApp`...), pero eso deja
 * de ser un problema en cuanto `javafx-*.jar` no esta en el classpath: D8 no
 * resuelve una clase que nunca se carga, y ninguna de las clases que se usan
 * aqui (`forge.neo.deck.*`, `forge.neo.match.NeoFormat`) importa JavaFX.
 * Comprobado con  gradlew assembleDebug -Pneo.res=ninguno : compila y dexa
 * limpio.  Sin probar todavia: una build con `minifyEnabled`.
 */
val engineModuleDir: File = engineLibsDir.parentFile

val engineModuleJar: File? by lazy {
    engineModuleDir.listFiles()?.firstOrNull {
        it.name.startsWith("forge-gui-neo") && it.name.endsWith(".jar") &&
            !it.name.contains("sources") && !it.name.contains("javadoc")
    }
}

val engineJars: List<File> by lazy {
    val jars = engineLibsDir.listFiles()?.filter { isForAndroid(it.name) }?.sorted().orEmpty()
    // Falla ruidoso, nunca en silencio: sin motor no hay nada que probar, y un
    // APK que compila y luego revienta al arrancar cuesta media hora de mas.
    if (jars.none { it.name.startsWith("forge-game-") }) {
        throw GradleException(
            """
            No encuentro los jares del motor en:
                ${engineLibsDir.absolutePath}

            Compila primero el proyecto de escritorio, que es quien los produce:
                cd "..\..\forge"
                mvn -B -o install -DskipTests -pl forge-gui-neo -am

            O apunta a otra carpeta con  -Pneo.engineLibs=<ruta>  (o en gradle.properties).
            """.trimIndent()
        )
    }
    val neoJar = engineModuleJar
        ?: throw GradleException(
            """
            No encuentro el jar del propio forge-gui-neo (NeoFormat, DeckEditor,
            DeckImporter) en:
                ${engineModuleDir.absolutePath}

            Lo deja el  mvn install  del proyecto de escritorio, el mismo comando
            de arriba.  No esta en target/lib porque ese es solo el directorio de
            sus DEPENDENCIAS.
            """.trimIndent()
        )
    jars + neoJar
}

// ---------------------------------------------------------------------------
// LAS COPIAS SOMBRA, Y POR QUE EL APK DEJO DE COMPILAR SIN QUE NADIE LO TOCARA
//
// Para meter nuestra mesa dentro del modo Aventura hay que interceptar dos
// clases de Forge (forge.adventure.scene.DuelScene y DeckEditScene).  La unica
// forma es una COPIA SOMBRA: un fichero con el MISMO nombre completo que el
// suyo, con una linea anyadida.
//
// En una JVM eso funciona porque gana el primero del classpath.  En Android NO
// HAY CLASSPATH - todo se funde en .dex - y dos clases con el mismo nombre son
// "Duplicate class".  Por eso este APK dejo de compilar el dia que el proyecto
// de escritorio gano su modo Aventura, sin que nadie tocara este proyecto: sus
// copias sombra viajan dentro de forge-gui-neo.jar y chocan con las de Forge en
// forge-gui-mobile.jar.  Ver las notas de diseño, seccion 0.
//
// Aqui se resuelve de una vez para las dos cosas:
//
//   1. NUESTRAS copias se GENERAN, no se guardan (tools/copias-sombra.py), a
//      partir del fichero original de Forge y en cada compilacion.  Una copia
//      guardada se quedaria atras EN SILENCIO: Forge cambia su DuelScene, el
//      rebase no da ningun conflicto - nuestra copia no es su fichero - y
//      seguiriamos jugando con su version vieja sin que nada fallara.
//   2. Esas mismas clases se quitan de TODOS los jares, porque ya vienen de
//      nuestro codigo fuente.  No se listan a mano: se leen de lo que el guion
//      acaba de generar, asi que anyadir una tercera copia sombra es tocar un
//      solo sitio.
//
// NO se toca ni un fichero del proyecto de escritorio: se LEE su carpeta de
// Forge, igual que se leen sus jares (regla 2.2).
// ---------------------------------------------------------------------------
val sombrasGeneradas: File = layout.buildDirectory.dir("generated/sombras").get().asFile

val forgeMobileSrc: File = rootProject.layout.projectDirectory
    .dir((project.findProperty("neo.forgeSrc") as String?)
        ?: "../../forge/forge-gui-mobile/src").asFile

/**
 * Genera las copias sombra AL CONFIGURAR, no en una tarea.
 *
 * Es a proposito: lo que salga de aqui decide **que clases hay que quitar de
 * los jares** y **que fuentes se compilan**, y Gradle decide las dos cosas al
 * configurar.  Son dos ficheros y unas decimas de segundo.
 */
val sombrasListas: Boolean by lazy {
    val guion = rootProject.layout.projectDirectory.file("tools/copias-sombra.py").asFile
    if (!File(forgeMobileSrc, "forge/adventure/scene/DuelScene.java").isFile) {
        logger.lifecycle("sombras: no esta el codigo de Forge en " + forgeMobileSrc +
            "; el modo Aventura no podra jugar los combates en nuestra mesa.")
        false
    } else {
        val proceso = ProcessBuilder(
            "python", guion.absolutePath, forgeMobileSrc.absolutePath, sombrasGeneradas.absolutePath
        ).redirectErrorStream(true).start()
        val salida = proceso.inputStream.bufferedReader().readText()
        if (proceso.waitFor() != 0) {
            throw GradleException(
                salida + """
No se han podido generar las copias sombra del modo Aventura.
Si el mensaje de arriba dice que no encuentra donde insertar, Forge ha
cambiado ese fichero: hay que mirar su version nueva y actualizar el
ancla en tools/copias-sombra.py.  Esta  python  en el PATH?
""".trimIndent()
            )
        }
        salida.trim().lines().forEach { logger.lifecycle("  " + it) }
        true
    }
}

/**
 * Las clases que compilamos NOSOTROS y que por tanto sobran de los jares.
 * Se derivan de lo generado, no de una lista a mano: una tercera copia sombra
 * se anyade tocando solo el guion.
 */
val clasesSombra: Set<String> by lazy {
    // Todas las que haya generado el guion, en cualquier paquete: desde la
    // decision 731 tambien una de Rogue (forge/gamemodes/rogue/npc).
    if (!sombrasListas) emptySet() else
        sombrasGeneradas.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".java") }
            .map { it.relativeTo(sombrasGeneradas).invariantSeparatorsPath.removeSuffix(".java") }
            .toSet()
}

/** true si esta entrada del jar es una de esas clases, o una interna suya. */
fun esUnaSombra(ruta: String): Boolean {
    if (!ruta.endsWith(".class")) return false
    val sinExt = ruta.removeSuffix(".class")
    // DuelScene$1 y DuelScene$2 tambien salen de nuestro fuente.
    return clasesSombra.any { it == sinExt || sinExt.startsWith(it + "$") }
}

/**
 * Los jares que traen alguna de esas clases.  Hoy son dos - el de Forge y el
 * del proyecto de escritorio, que lleva SU propia copia sombra para su ventana
 * de JavaFX - pero no se nombran: se busca cual las trae.
 */
val jaresConSombras: List<File> by lazy {
    if (clasesSombra.isEmpty()) emptyList() else engineJars.filter { jar ->
        val zip = ZipFile(jar)
        try {
            val e = zip.entries()
            var tiene = false
            while (e.hasMoreElements() && !tiene) {
                tiene = esUnaSombra(e.nextElement().name)
            }
            tiene
        } finally {
            zip.close()
        }
    }
}

val jaresRecortados: File = layout.buildDirectory.dir("neo-jars").get().asFile

val recortarJares = tasks.register("recortarJares") {
    group = "neoforge"
    description = "Quita de los jares del motor las clases que compilamos nosotros"

    val entrada = jaresConSombras
    val destino = jaresRecortados
    inputs.files(entrada)
    inputs.property("clases", clasesSombra.sorted().joinToString(","))
    outputs.dir(destino)

    doLast {
        destino.mkdirs()
        destino.listFiles()?.forEach { it.delete() }
        if (entrada.isEmpty()) {
            logger.lifecycle("sombras: ningun jar que recortar.")
            return@doLast
        }
        logger.lifecycle("sombras: " + clasesSombra.size + " clases nuestras, fuera de " +
            entrada.size + " jar(es)")
        entrada.forEach { jar ->
            var quitadas = 0
            val salida = File(destino, jar.name)
            val zip = ZipFile(jar)
            val out = ZipOutputStream(salida.outputStream().buffered())
            try {
                val e = zip.entries()
                while (e.hasMoreElements()) {
                    val entry = e.nextElement()
                    if (esUnaSombra(entry.name)) {
                        quitadas++
                        continue
                    }
                    out.putNextEntry(ZipEntry(entry.name))
                    if (!entry.isDirectory) {
                        val dentro = zip.getInputStream(entry)
                        try {
                            dentro.copyTo(out)
                        } finally {
                            dentro.close()
                        }
                    }
                    out.closeEntry()
                }
            } finally {
                out.close()
                zip.close()
            }
            logger.lifecycle("  " + jar.name + ": -" + quitadas + " clases")
        }
    }
}

/** Lo que entra de verdad en el APK: los jares enteros menos los recortados. */
val engineJarsFinales: List<File> by lazy { engineJars - jaresConSombras.toSet() }


// ---------------------------------------------------------------------------
// LIBGDX PARA ANDROID.  Lo que hace falta para que el modo Aventura (el
// Adventure de Forge, no el Quest) pueda pintarse aqui.
//
// Tres piezas, y las tres salen del propio repositorio de Forge - NO se copian,
// se referencian, igual que el motor (regla 2.2 y decision 3):
//
//   1. gdx-backend-android.jar   el backend de Android de libGDX.  El que ya
//                                traia este proyecto por el motor es el de
//                                ESCRITORIO (gdx-backend-lwjgl3), que aqui no
//                                arranca.
//   2. libs/<abi>/*.so           los binarios de gdx, gdx-freetype y gdx-box2d
//                                para las cuatro arquitecturas.  Sin ellos
//                                libGDX no carga y no es un fallo bonito: es
//                                un UnsatisfiedLinkError al crear la Activity.
//   3. src/com/badlogic/...      CUATRO ficheros Java.  Forge PARCHEA cuatro
//                                clases del backend (AndroidApplication,
//                                DefaultAndroidInput, GLSurfaceView20 y
//                                AndroidRKeyboardHeightProvider) y las SACA del
//                                jar: comprobado, el jar no las trae.  O sea
//                                que no son copias sombra ni hay duplicado que
//                                resolver - simplemente hay que compilarlas.
//
// `gdx.jar` y `gdx-freetype.jar` de esa carpeta NO se anyaden: son byte a byte
// los mismos  gdx-1.14.2.jar  y  gdx-freetype-1.14.2.jar  que ya entran por el
// motor (md5 comprobado).  Anyadirlos seria  Duplicate class  otra vez.
//
// Tampoco entra `android-support-v4.jar`: este proyecto es AndroidX.
// ---------------------------------------------------------------------------
val androidGdxPath: String = (project.findProperty("neo.androidLibs") as String?)
    ?: "../../forge/forge-gui-android"

val androidGdxDir: File = rootProject.layout.projectDirectory.dir(androidGdxPath).asFile

/** Hay libGDX de Android disponible?  Sin el, la Aventura no se compila y ya. */
val hayLibGdxAndroid: Boolean by lazy {
    File(androidGdxDir, "libs/gdx-backend-android.jar").isFile &&
        File(androidGdxDir, "src/com/badlogic/gdx/backends/android/AndroidApplication.java").isFile
}

/**
 * Los cuatro ficheros del backend, traidos al arbol de compilacion.
 *
 * Se copian EN CADA COMPILACION desde el repositorio de Forge, asi que no
 * pueden quedarse atras: no es una segunda copia que mantener (lo que prohibe
 * la regla 2.2), es una copia generada que se rehace sola.  Hace falta porque
 * AGP 9 quito  exclude()  de los sourceSets y la carpeta  src  de
 * forge-gui-android trae tambien SU lanzador (`forge/app`), que aqui no pinta
 * nada.
 */
val backendGenerado: File = layout.buildDirectory.dir("generated/libgdx-backend").get().asFile

val backendLibgdx = tasks.register<Sync>("backendLibgdx") {
    group = "neoforge"
    description = "Trae los 4 ficheros del backend de libGDX que Forge parchea"
    from(File(androidGdxDir, "src")) {
        include("com/badlogic/gdx/backends/android/**")
    }
    into(backendGenerado)
}

val androidGdxJars: List<File> by lazy {
    if (!hayLibGdxAndroid) emptyList() else listOf(
        "gdx-backend-android.jar",       // el backend
        "gdx-controllers-android.jar",   // mandos; forge-gui-mobile pregunta por ellos
        "relinker.jar",                  // como carga los .so el GdxNativeLoader
        "publicfileprovider.jar",        // compartir ficheros, lo usa su Main
        "sun-misc.jar",                  // sun.misc.BASE64*, que en Android no existe
    ).map { File(androidGdxDir, "libs/" + it) }.filter { it.isFile }
}

// ---------------------------------------------------------------------------
// LOS RECURSOS DEL MOTOR, DENTRO DEL APK.  El paso 8 y la decision 10.
//
// Mientras res/ vaya por  adb push , el APK no es un producto: es media
// instalacion, y solo arranca en un dispositivo que haya visto este PC.  El
// requisito del proyecto es que el juego funcione entero sin PC y sin
// internet, asi que los recursos viajan dentro.
//
// Perfiles (  -Pneo.res=...  ):
//   todo     (por defecto)  res/ entera, Aventura incluida
//   jugar                   lo justo para una partida de Commander
//   ninguno                 sin recursos: vuelve al  adb push  de siempre
// ---------------------------------------------------------------------------
val resPerfil: String = (project.findProperty("neo.res") as String?) ?: "todo"

val engineResPath: String = (project.findProperty("neo.engineRes") as String?)
    ?: "../../forge/forge-gui/res"

val engineResDir: File = rootProject.layout.projectDirectory.dir(engineResPath).asFile

/**
 * Donde se deja el zip.  Es un directorio de assets mas, solo que generado.
 *
 * Se resuelve a File AQUI y no se pasa como Provider: AGP 9 rechaza los
 * Provider en la API de sourceSets (no puede saber si apuntan a algo generado o
 * escrito a mano) y el precio de darle un File es que hay que declarar a mano
 * la dependencia de tarea - que es lo que hace el  dependsOn  del final.
 */
val assetsGenerados: File = layout.buildDirectory.dir("generated/neo-assets").get().asFile

/**
 * El arbol git de res/ en el HEAD del repositorio de Forge: una huella de SU
 * contenido que cuesta milisegundos, en vez de hashear 55.034 ficheros.
 *
 * Solo cambia cuando entran cartas o ediciones nuevas: nuestros commits no tocan
 * res/ nunca (regla de oro del escritorio).  Sin esto, despues de cada
 * actualizar.bat el APK salia con el motor NUEVO y las cartas del zip VIEJO -
 * sin un solo aviso, y con cartas cuyo guion ya no casa con el motor (visto el
 * 26-09-2026: Shadow paso a habilidades estaticas y sus cartas se reescribieron).
 *
 * null si no hay git o res/ no esta en un repositorio: entonces manda lo de
 * siempre (perfil y fecha del guion).
 */
fun arbolDeRes(dir: File): String? = try {
    val p = ProcessBuilder("git", "-C", dir.absolutePath, "rev-parse", "HEAD:./")
        .redirectErrorStream(true).start()
    val salida = p.inputStream.bufferedReader().readText().trim()
    if (p.waitFor() == 0 && salida.matches(Regex("[0-9a-f]{40,64}"))) salida else null
} catch (e: Exception) {
    null
}

val empaquetarRecursos = tasks.register("empaquetarRecursos") {
    group = "neoforge"
    description = "Mete res/ dentro del APK (perfil: " + resPerfil + ")"

    val destino = assetsGenerados
    val perfil = resPerfil
    val origen = engineResDir
    val guion = rootProject.layout.projectDirectory.file("tools/empaquetar-recursos.py").asFile

    outputs.dir(destino)

    // res/ NO se declara como entrada, y es a proposito: son 55.034 ficheros y
    // Gradle los volveria a hashear en CADA compilacion, que son mas segundos
    // que los que ahorra.  Se rehace cuando cambia el PERFIL, cuando no hay
    // zip, o cuando cambia el arbol git de res/ (arbolDeRes: una actualizacion
    // de Forge).  Algo tocado a mano en res/ sin commitear no se ve: para eso,
    // clean o borrar app/build/generated/neo-assets.
    val arbolFichero = File(destino, "res.arbol")
    outputs.upToDateWhen {
        val zip = File(destino, "res.zip")
        val sello = File(destino, "res.sello")
        if (perfil == "ninguno") {
            !zip.exists()
        } else {
            // Y el GUION mas viejo que el zip.  Sin esto, sacar una carpeta de
            // su lista FUERA (music y sound, decisiones 118 y 119) no rehacia
            // nada: el APK salia con el zip de antes, sin un solo aviso, y la
            // aplicacion seguia muda sin que el codigo tuviera la culpa.
            val arbol = arbolDeRes(origen)
            val mismoArbol = arbol == null ||
                (arbolFichero.exists() && arbolFichero.readText().trim() == arbol)
            if (!mismoArbol) logger.lifecycle("recursos: Forge ha traido cambios en res/ (cartas, ediciones...): se rehace el zip")
            zip.exists() && sello.exists() && sello.readText().contains("perfil=" + perfil) &&
                zip.lastModified() >= guion.lastModified() && mismoArbol
        }
    }

    doLast {
        val dir = destino
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }

        if (perfil == "ninguno") {
            logger.lifecycle("recursos: NINGUNO.  El APK no llevara res/; hara falta  recursos.cmd")
            return@doLast
        }
        if (!origen.isDirectory) {
            throw GradleException(
                """
                No encuentro los recursos del motor en:
                    ${origen.absolutePath}

                Es la carpeta  res/  de forge-gui del proyecto de escritorio.
                Apuntala con  -Pneo.engineRes=<ruta>  (o en gradle.properties),
                o compila sin recursos dentro con  -Pneo.res=ninguno.
                """.trimIndent()
            )
        }

        logger.lifecycle("recursos: empaquetando res/ (perfil " + perfil + "). La primera vez tarda.")
        val zip = File(dir, "res.zip")
        // ProcessBuilder y no project.exec: aquello esta de salida en Gradle 9
        // y esto no necesita nada de lo que aporta.
        val proceso = ProcessBuilder(
            "python", guion.absolutePath, origen.absolutePath, zip.absolutePath, perfil
        ).redirectErrorStream(true).start()
        proceso.inputStream.bufferedReader().forEachLine { logger.lifecycle(it) }
        if (proceso.waitFor() != 0) {
            throw GradleException("El empaquetado de recursos ha fallado.  Esta  python  en el PATH?")
        }
        // Despues del zip, no antes: si el empaquetado falla a medias, que la
        // proxima compilacion vuelva a intentarlo.
        arbolDeRes(origen)?.let { arbolFichero.writeText(it) }
    }
}

android {
    namespace = "forge.neo.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "forge.neo.android"
        // 26 no es un numero al azar: java.nio.file y java.time aterrizan en
        // Android justo en API 26, y el motor usa las dos (13 ficheros de
        // forge-core/forge-gui, FileUtil y ForgeProfileProperties incluidos).
        // Es tambien el minSdk del Forge oficial de Android.
        minSdk = 26
        targetSdk = 37
        versionCode = 187
        versionName = "1.0.87"
    }

    // LA FIRMA DEL APK PUBLICADO (24-09-2026).
    //
    // Sale de  keystore.properties  en la raiz (fuera de git: son contrasenyas).
    // ⚠️ ESA CLAVE ES LA APLICACION.  Android solo instala una actualizacion
    // firmada con la MISMA clave: si se pierde, quien tenga NeoForge instalado
    // tiene que desinstalarlo (y perder sus datos) para poner la version nueva.
    // Hay que guardarla con copia, fuera de este PC.
    val firma = rootProject.file("keystore.properties")
    val propsFirma = Properties().apply {
        if (firma.isFile) firma.inputStream().use { load(it) }
    }
    signingConfigs {
        if (firma.isFile) {
            create("publicar") {
                storeFile = rootProject.file(propsFirma.getProperty("storeFile"))
                storePassword = propsFirma.getProperty("storePassword")
                keyAlias = propsFirma.getProperty("keyAlias")
                keyPassword = propsFirma.getProperty("keyPassword")
            }
        }
    }

    // El informe de librerias es para Google Play; sin -Pmedir ni se genera en la de pruebas.
    if (project.hasProperty("medir")) dependenciesInfo { includeInApk = false }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            // -Pmedir: la de pruebas sin depurar, para medir fotogramas como los de la publicada (decision 856).
            if (project.hasProperty("medir")) isDebuggable = false
            if (firma.isFile) signingConfig = signingConfigs.getByName("publicar")
        }
        release {
            // Apagado a proposito: R8 sobre 80 jares con reflexion de XStream
            // es una tarde entera, y en un APK de 386 MB de recursos el codigo
            // es lo de menos.  Cuando toque, el proguard.cfg de
            // forge-gui-android tiene la lista de -dontwarn ya hecha.
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (firma.isFile) signingConfig = signingConfigs.getByName("publicar")
        }
    }

    // El lint de release revisa los ochenta jares del motor, que no son
    // nuestros: minutos para avisos que no se pueden arreglar aqui.
    lint {
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            // El zip de recursos entra como un asset mas.
            assets.srcDir(assetsGenerados)

            if (hayLibGdxAndroid) {
                // Los CUATRO ficheros del backend que Forge parchea y saca del
                // jar (ver  backendLibgdx  mas arriba).
                java.srcDir(backendGenerado)

                // Y las copias sombra del modo Aventura, generadas desde el
                // codigo de Forge en cada compilacion.
                if (sombrasListas) {
                    java.srcDir(sombrasGeneradas)
                }

                // Los .so, por arquitectura.  La carpeta ya viene con la forma
                // que espera AGP: libs/arm64-v8a/libgdx.so, etc.
                jniLibs.srcDir(File(androidGdxDir, "libs"))
            }
        }
    }

    androidResources {
        // SIN ESTO NO SE PUEDE LEER.  AssetManager.open() no abre un asset
        // comprimido de mas de 1 MB, y este pesa cientos.  Ademas, apretar un
        // zip dentro de otro zip son minutos de empaquetado a cambio de nada.
        noCompress += "zip"
    }

    packaging {
        resources {
            // 80 jares traen 80 LICENSE/NOTICE y descriptores de servicio
            // repetidos.  Sin esto el empaquetado se planta por duplicados.
            excludes += setOf(
                "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES",
                // jna y jna-platform traen su licencia con el nombre de la
                // licencia, no "LICENSE": los dos llevan META-INF/AL2.0 y
                // META-INF/LGPL2.1 y el empaquetado los ve como duplicados.
                "META-INF/AL2.0", "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module", "META-INF/versions/**",
                "META-INF/INDEX.LIST", "META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA",
                "META-INF/maven/**", "META-INF/native-image/**", "META-INF/proguard/**",
                // netty son 28 jares y los 28 traen el mismo fichero de version.
                "META-INF/io.netty.versions.properties",
                "**/module-info.class",
            )
            // tinylog y slf4j se descubren por fichero de servicio: ese SI se
            // conserva, y ademas hay que quedarse con uno cuando se repite.
            pickFirsts += setOf("META-INF/services/**")
        }
    }
}

// guava-android (que trae el motor) y el listenablefuture-1.0 que arrastran
// las librerias de AndroidX declaran la MISMA clase, y el empaquetado se planta
// con "Duplicate class ListenableFuture".  El artefacto de 1.0 existe solo como
// marcador: lo de verdad esta dentro de guava.  Asi que fuera.
configurations.configureEach {
    exclude(group = "com.google.guava", module = "listenablefuture")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(files(engineJarsFinales))
    // Los recortados los deja  recortarJares  en su carpeta; se cogen con un
    // fileTree porque la lista no se sabe hasta que esa tarea corre.  La
    // dependencia de tarea se declara abajo, a mano.
    implementation(fileTree(jaresRecortados) { include("*.jar") })
    implementation(files(androidGdxJars))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.compose.ui.tooling.preview)
}

// ---------------------------------------------------------------------------
// EL COMPROBADOR DEL MODO AVENTURA.  Fase 8 de las notas de diseño.
//
// Lo que se comprueba aqui es lo que **no da ningun error**: que no queden
// clases repetidas entre los jares, que las copias sombra lleven sus bloques, y
// que la lista de clases de libGDX de RutaGuiBase siga siendo la de verdad.
//
// Ese ultimo es el mas traicionero: si Forge mueve una clase de sitio, la lista
// se queda atras y el sintoma llega meses despues, en forma de cuelgue en mitad
// de un duelo.
//
//     gradlew aventuraCheck
// ---------------------------------------------------------------------------
tasks.register("aventuraCheck") {
    group = "neoforge"
    description = "Lo que se rompe en silencio en el modo Aventura"

    doLast {
        var mal = 0
        fun comprobar(que: String, bien: Boolean, pista: String = "") {
            if (bien) {
                println("  [OK]  " + que)
            } else {
                mal++
                println("  [MAL] " + que + (if (pista.isEmpty()) "" else "\n         " + pista))
            }
        }

        println("== Aventura: lo que puede estar mal y funcionar igual ==")

        // 1. las copias sombra, generadas y con sus bloques
        val dir = File(sombrasGeneradas, "forge/adventure/scene")
        val duel = File(dir, "DuelScene.java")
        val deck = File(dir, "DeckEditScene.java")
        comprobar("DuelScene generada", duel.isFile,
            "No esta.  Sin ella los combates de la Aventura salen con la mesa de Forge.")
        comprobar("DeckEditScene generada", deck.isFile)
        if (duel.isFile) {
            val t = duel.readText()
            comprobar("DuelScene llama a nuestra mesa", t.contains("PuenteAventura.jugarDuelo("))
            comprobar("DuelScene pregunta el ganador al MATCH, no al juego",
                t.contains("hostedMatch.getMatch().getWinner()"),
                "Sin esto, un duelo GANADO cuenta como derrota: te echa de la mazmorra y no cobras.")
            comprobar("DuelScene pregunta el marcador de un torneo al MATCH",
                t.contains("Match match = hostedMatch.getMatch();"),
                "Sin esto, al acabar un duelo de torneo de la Aventura revienta.")
            comprobar("DuelScene lleva la marca", t.contains("NEOFORGE_COPIA_SOMBRA"))
        }
        if (deck.isFile) {
            val t = deck.readText()
            comprobar("DeckEditScene abre nuestro editor", t.contains("PuenteAventura.abrirEditor("))
            comprobar("DeckEditScene lleva la marca", t.contains("NEOFORGE_COPIA_SOMBRA"))
        }

        // 1b. la de Rogue (decision 731): sin el switch que ART rechaza.  Desde
        // Forge #13078 su propio fichero ya no lo trae, y entonces no hay copia:
        // lo que se comprueba es que el SUYO este limpio (decision 736).
        val npc = File(sombrasGeneradas, "forge/gamemodes/rogue/npc/NPCEncounterComposite.java")
        val npcDeForge = File(forgeMobileSrc.parentFile.parentFile,
            "forge-gui/src/main/java/forge/gamemodes/rogue/npc/NPCEncounterComposite.java")
        val forgeArreglado = npcDeForge.isFile &&
            !npcDeForge.readText().contains("NPCEncounter[] encounters = switch")
        comprobar("NPCEncounterComposite generada, o la de Forge ya sin el switch", npc.isFile || forgeArreglado,
            "No esta.  Sin ella Rogue Commander revienta con VerifyError al empezar una run.")
        if (forgeArreglado) {
            comprobar("NPCEncounterComposite: con Forge arreglado no queda copia vieja", !npc.isFile)
        }
        if (npc.isFile) {
            val t = npc.readText()
            comprobar("NPCEncounterComposite sin el switch de arrays (encountersOf)",
                t.contains("encountersOf(npc)") && !t.contains("NPCEncounter[] encounters = switch"))
            comprobar("NPCEncounterComposite lleva la marca", t.contains("NEOFORGE_COPIA_SOMBRA"))
        }

        // 2. ninguna clase repetida entre los jares que entran de verdad
        val porClase = HashMap<String, MutableList<String>>()
        (engineJarsFinales + File(jaresRecortados, "").listFiles()
            ?.filter { it.name.endsWith(".jar") }.orEmpty()).forEach { jar ->
            val zip = ZipFile(jar)
            try {
                val e = zip.entries()
                while (e.hasMoreElements()) {
                    val n = e.nextElement().name
                    // module-info y META-INF/versions salen en medio jar de
                    // Java y NO llegan al APK: el bloque `packaging` de arriba
                    // los excluye.  Contarlos aqui seria un rojo permanente.
                    if (n.endsWith(".class") && !n.endsWith("module-info.class") &&
                        !n.startsWith("META-INF/")) {
                        porClase.getOrPut(n) { mutableListOf() }.add(jar.name)
                    }
                }
            } finally {
                zip.close()
            }
        }
        val repetidas = porClase.filterValues { it.size > 1 }
        comprobar("ninguna clase repetida entre los jares (" + porClase.size + " clases)",
            repetidas.isEmpty(),
            repetidas.entries.take(5).joinToString("; ") {
                it.key.removeSuffix(".class").replace('/', '.') + " en " + it.value
            })

        // 3. la lista de RutaGuiBase sigue siendo la de verdad
        val fuente = File(projectDir, "src/main/java/forge/neo/android/aventura/RutaGuiBase.kt")
        if (fuente.isFile) {
            val texto = fuente.readText()
            val mobile = engineJars.firstOrNull { it.name.startsWith("forge-gui-mobile-") }
            if (mobile != null) {
                fun clases(f: File): Set<String> {
                    val out = HashSet<String>()
                    val zip = ZipFile(f)
                    try {
                        val e = zip.entries()
                        while (e.hasMoreElements()) {
                            val n = e.nextElement().name
                            if (n.endsWith(".class") && !n.contains("$")) {
                                out.add(n.removeSuffix(".class"))
                            }
                        }
                    } finally {
                        zip.close()
                    }
                    return out
                }
                // Ojo con cual es "el motor": forge-gui-neo es el modulo del
                // proyecto de escritorio y trae SUS propias copias sombra en
                // forge.adventure.scene, asi que contarlo como motor haria creer
                // que ese paquete es compartido y pediria listar 69 clases.
                val delMotor = engineJars
                    .filter { it.name.startsWith("forge-gui-2") || it.name.startsWith("forge-gui-1") ||
                        (it.name.startsWith("forge-gui-") && !it.name.contains("mobile") &&
                            !it.name.contains("neo")) ||
                        it.name.startsWith("forge-core-") || it.name.startsWith("forge-game-") ||
                        it.name.startsWith("forge-ai-") }
                    .flatMap { clases(it) }.toSet()
                // Lo que solo esta en mobile Y vive en un paquete que el motor
                // tambien usa: eso es lo que la lista de RutaGuiBase tiene que
                // nombrar una a una.
                val paquetesDelMotor = delMotor.map { it.substringBeforeLast('/') }.toSet()
                val soloMobile = (clases(mobile) - delMotor)
                    .filter { it.substringBeforeLast('/') in paquetesDelMotor }
                    .map { it.replace('/', '.') }
                    .sorted()
                // Vale por nombre exacto (CLASES) o por prefijo de paquete
                // (PAQUETES): son las dos formas que tiene RutaGuiBase de
                // reconocerlas, y comprobar solo una daria rojos que no lo son.
                val prefijos = Regex("\"(forge(?:[.][a-z]+)*[.])\"")
                    .findAll(texto).map { it.groupValues[1] }.toList()
                val faltan = soloMobile.filterNot { c ->
                    texto.contains("\"" + c + "\"") || prefijos.any { c.startsWith(it) }
                }
                comprobar("RutaGuiBase conoce las " + soloMobile.size +
                    " clases de libGDX que viven en paquetes del motor",
                    faltan.isEmpty(),
                    "Faltan: " + faltan.take(8).joinToString(", ") +
                        "\n         Anyadelas a RutaGuiBase.CLASES o una tarea suya" +
                        " acabara en el hilo equivocado.")
            }
        }

        println()
        if (mal == 0) {
            println("todo en orden")
        } else {
            throw GradleException(mal.toString() + " comprobacion(es) en rojo.  Ver arriba.")
        }
    }
}

// Un vistazo rapido a lo que se esta metiendo en el APK:  gradlew motor
tasks.register("motor") {
    group = "neoforge"
    description = "Lista los jares del motor que entran en el APK"
    doLast {
        println("Motor leido de: ${engineLibsDir.absolutePath}")
        engineJars.forEach { println("  ${it.name}  (${it.length() / 1024} KB)") }
        println("total: ${engineJars.size} jares, ${engineJars.sumOf { it.length() } / 1024 / 1024} MB")
    }
}

// La fusion de assets tiene que esperar al zip.  Por nombre y no por tipo para
// no arrastrar una importacion de las clases internas de AGP, que cambian de
// sitio entre versiones.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach { dependsOn(empaquetarRecursos) }

// Y la compilacion de Java tiene que esperar a que esten los 4 ficheros del
// backend.  Mismo motivo que arriba: srcDir toma un File, no un Provider, asi
// que la dependencia de tarea se declara a mano.
if (hayLibGdxAndroid) {
    tasks.matching { it.name.startsWith("compile") && it.name.endsWith("JavaWithJavac") }
        .configureEach { dependsOn(backendLibgdx) }
    tasks.matching { it.name.startsWith("compile") && it.name.endsWith("Kotlin") }
        .configureEach { dependsOn(backendLibgdx) }
}

// Y los jares recortados tienen que estar antes de compilar y antes de dexar:
// son el classpath.
tasks.matching {
    (it.name.startsWith("compile") || it.name.startsWith("dex") ||
        it.name.startsWith("merge") || it.name.startsWith("check") ||
        it.name.startsWith("desugar")) && it.name.contains("Debug")
}.configureEach { dependsOn(recortarJares) }
tasks.matching {
    (it.name.startsWith("compile") || it.name.startsWith("dex") ||
        it.name.startsWith("merge") || it.name.startsWith("check") ||
        it.name.startsWith("desugar") || it.name.startsWith("collect") ||
        it.name.startsWith("lintVital")) && it.name.contains("Release")
}.configureEach { dependsOn(recortarJares) }

// SIN LA CLAVE DE NEOFORGE NO SALE NINGUN APK (decision 138).
//
// Se comprueba al EMPAQUETAR y no al configurar: asi  gradlew motor ,
// aventuraCheck  y compania siguen funcionando en una maquina sin la clave.

// ---------------------------------------------------------------------------
// Stream.toList() EN ANDROID 8-13 (decision 423).
//
// `Stream.toList()` es de Java 16, y Android no lo trae hasta la API 34.  D8
// NO lo traduce (si `List.of`, decision 6), y la "desugarizacion" de
// librerias tampoco (no esta en la tabla de desugar_jdk_libs 2.0.1).  En un
// movil con Android 8-13 la llamada revienta con NoSuchMethodError, un Error
// que ningun `catch (Exception)` coge.  Paso de verdad: la tienda de la Quest
// en un mundo con formato (`QuestUtilCards.generateSinglesInShop`) revienta
// al acabar cada duelo, y el duelo no da premio ni se apunta (Discord,
// 18-10-2026, "it said I had lost when I had won").
//
// Aqui se cambia, AL COMPILAR, cada `invokeinterface Stream.toList()` de las
// clases `forge.*` (el motor y lo nuestro) por `Java16.toList(stream)`, que
// hace lo mismo y existe en todos los Android.  No se toca un solo fichero de
// Forge: es lo que hace D8 con `List.of`, solo que hecho por nosotros.  Y cubre
// tambien las que traiga Forge en el futuro.
// ---------------------------------------------------------------------------
abstract class StreamToListShim :
    com.android.build.api.instrumentation.AsmClassVisitorFactory<
        com.android.build.api.instrumentation.InstrumentationParameters.None> {

    override fun createClassVisitor(
        classContext: com.android.build.api.instrumentation.ClassContext,
        nextClassVisitor: org.objectweb.asm.ClassVisitor,
    ): org.objectweb.asm.ClassVisitor = object : org.objectweb.asm.ClassVisitor(
        org.objectweb.asm.Opcodes.ASM9, nextClassVisitor,
    ) {
        override fun visitMethod(
            access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?,
        ): org.objectweb.asm.MethodVisitor {
            val mv = super.visitMethod(access, name, descriptor, signature, exceptions)
            return object : org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9, mv) {
                override fun visitMethodInsn(
                    opcode: Int, owner: String?, name: String?, descriptor: String?, isInterface: Boolean,
                ) {
                    if (opcode == org.objectweb.asm.Opcodes.INVOKEINTERFACE && name == "toList" &&
                        descriptor == "()Ljava/util/List;" && owner == "java/util/stream/Stream"
                    ) {
                        // Misma pila: se lleva el stream y deja la lista.
                        super.visitMethodInsn(
                            org.objectweb.asm.Opcodes.INVOKESTATIC, "forge/neo/android/compat/Java16", "toList",
                            "(Ljava/util/stream/Stream;)Ljava/util/List;", false,
                        )
                    } else {
                        super.visitMethodInsn(opcode, owner, name, descriptor, isInterface)
                    }
                }
            }
        }
    }

    override fun isInstrumentable(classData: com.android.build.api.instrumentation.ClassData): Boolean =
        classData.className.startsWith("forge.") && !classData.className.startsWith("forge.neo.android.compat.")
}

// ---------------------------------------------------------------------------
// LAS LLAVES SIN ESCAPAR DE ROGUE COMMANDER (decision 717).
//
// `forge.gamemodes.rogue.TextHelper` compila `(!)?\{\{(.+?)}}`: el `}}` del
// final sin escapar.  Java lo acepta como literal; el motor de expresiones de
// Android (ICU) NO, y revienta en el inicializador estatico de la clase
// (`PatternSyntaxException` dentro de un `ExceptionInInitializerError`).  A
// partir de ahi la clase no existe: cofres, eventos, el codex y todo texto del
// modo que pase por ella.  Visto con la sonda del modo en el emulador, al abrir
// el primer cofre.
//
// Aqui se escapan esas llaves AL COMPILAR, solo en las constantes de texto de
// esa clase (`}}` -> `\}\}`), que significa exactamente lo mismo en Java.  No se
// toca un fichero de Forge; si algun dia lo escapan ellos, esto ya no encuentra
// nada que cambiar.
// ---------------------------------------------------------------------------
abstract class RogueRegexShim :
    com.android.build.api.instrumentation.AsmClassVisitorFactory<
        com.android.build.api.instrumentation.InstrumentationParameters.None> {

    override fun createClassVisitor(
        classContext: com.android.build.api.instrumentation.ClassContext,
        nextClassVisitor: org.objectweb.asm.ClassVisitor,
    ): org.objectweb.asm.ClassVisitor = object : org.objectweb.asm.ClassVisitor(
        org.objectweb.asm.Opcodes.ASM9, nextClassVisitor,
    ) {
        override fun visitMethod(
            access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?,
        ): org.objectweb.asm.MethodVisitor {
            val mv = super.visitMethod(access, name, descriptor, signature, exceptions)
            return object : org.objectweb.asm.MethodVisitor(org.objectweb.asm.Opcodes.ASM9, mv) {
                override fun visitLdcInsn(value: Any?) {
                    if (value is String && value.contains("(.+?)}}")) {
                        super.visitLdcInsn(value.replace("(.+?)}}", "(.+?)\\}\\}"))
                    } else {
                        super.visitLdcInsn(value)
                    }
                }
            }
        }
    }

    override fun isInstrumentable(classData: com.android.build.api.instrumentation.ClassData): Boolean =
        classData.className == "forge.gamemodes.rogue.TextHelper"
}

androidComponents {
    onVariants { variant ->
        variant.instrumentation.transformClassesWith(
            StreamToListShim::class.java,
            com.android.build.api.instrumentation.InstrumentationScope.ALL,
        ) {}
        variant.instrumentation.transformClassesWith(
            RogueRegexShim::class.java,
            com.android.build.api.instrumentation.InstrumentationScope.ALL,
        ) {}
        variant.instrumentation.setAsmFramesComputationMode(
            com.android.build.api.instrumentation.FramesComputationMode.COPY_FRAMES,
        )
    }
}
