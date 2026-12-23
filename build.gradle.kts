plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    kotlin("plugin.serialization") version "2.1.0"
}

group = "com.el_launcher"
version = "1.0.0"

repositories {
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    google()
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:0.8.18")
    implementation(compose.material3)
    // implementation(compose.materialIconsExtended)

    // Serialization & JSON
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // HTTP Client for API & downloads
    implementation("io.ktor:ktor-client-core:3.0.1")
    implementation("io.ktor:ktor-client-cio:3.0.1")
    implementation("io.ktor:ktor-client-content-negotiation:3.0.1")
    implementation("io.ktor:ktor-serialization-kotlinx-json:3.0.1")
}

compose.desktop {
    application {
        mainClass = "com.el_launcher.MainKt"
        nativeDistributions {
            targetFormats(org.jetbrains.compose.desktop.application.dsl.TargetFormat.Deb, org.jetbrains.compose.desktop.application.dsl.TargetFormat.AppImage)
            packageName = "MeLauncher"
            packageVersion = "1.0.0"
        }
    }
}

tasks.register<JavaExec>("runInstaller") {
    group = "application"
    mainClass.set("com.el_launcher.installer.InstallerMainKt")
    classpath = sourceSets["main"].runtimeClasspath
}

tasks.register<Jar>("launcherJar") {
    group = "build"
    archiveBaseName.set("MeLauncher")
    manifest {
        attributes["Main-Class"] = "com.el_launcher.MainKt"
    }
    from(sourceSets["main"].output)
    dependsOn(configurations.runtimeClasspath, "processResources")
    from({
        configurations.runtimeClasspath.get().filter { it.name.endsWith("jar") }.map { zipTree(it) }
    })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// Thin jar: only launcher code + resources (~1-2 MB). Dependencies live in lib/MeLauncher-libs.jar
tasks.register<Jar>("coreJar") {
    group = "build"
    archiveFileName.set("MeLauncher-core.jar")
    manifest {
        attributes["Main-Class"] = "com.el_launcher.MainKt"
        attributes["Class-Path"] = "lib/MeLauncher-libs.jar"
    }
    from(sourceSets["main"].output)
    dependsOn("classes")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// Dependencies jar: changes only when libraries change, so updates don't re-download it
tasks.register<Jar>("libsJar") {
    group = "build"
    archiveFileName.set("MeLauncher-libs.jar")
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get().filter { it.name.endsWith("jar") }.map { zipTree(it) }
    })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
