import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// "Colmado Licencias": aplicación de escritorio para generar y firmar las licencias de Colmado.
plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.kotlinx.coroutinesSwing)
}

compose.desktop {
    application {
        mainClass = "com.example.colmado.licencias.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "ColmadoLicencias"
            packageVersion = "1.1.0"
            vendor = "KHRONOS DeV"
        }
    }
}
