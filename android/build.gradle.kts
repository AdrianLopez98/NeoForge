plugins {
    alias(libs.plugins.android.application) apply false
    // Ojo: NADA de org.jetbrains.kotlin.android.  Desde AGP 9.0 el soporte de
    // Kotlin viene integrado en el propio plugin de Android, y aplicar el
    // antiguo hace fallar la configuracion con un mensaje muy claro.
    alias(libs.plugins.kotlin.compose) apply false
}
