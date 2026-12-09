import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.runtime)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

compose.desktop {
    application {
        mainClass = "com.example.colmado.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Colmado"
            packageVersion = "1.1.0"
            vendor = "KHRONOS DeV"
            description = "Colmado: punto de venta e inventario"
            copyright = "© 2026 KHRONOS DeV"
            // SQLite (java.sql) y las preferencias no se incluyen solos en el paquete
            modules("java.sql", "java.naming", "java.prefs", "jdk.unsupported")
            windows {
                menuGroup = "Colmado"
                shortcut = true
                dirChooser = true
                upgradeUuid = "6f1c2b9a-4d3e-4b8a-9c71-2e5d8a0b7f34"
                // Icono del ejecutable, del instalador y de los accesos directos (el logo de Colmado)
                iconFile.set(project.file("icons/colmado.ico"))
            }
        }
    }
}
