plugins {
    java
    application
    id("org.openjfx.javafxplugin") version "0.1.0"
}

group = "com.pixelart"
version = "1.0.0"

repositories {
    mavenCentral()
}

javafx {
    version = "21.0.2"
    modules = listOf("javafx.controls", "javafx.graphics", "javafx.swing", "javafx.base")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("com.pixelart.Launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

// 依存関係をすべて含む Fat JAR (Uber JAR) 生成タスク
val fatJar = tasks.register<Jar>("fatJar") {
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "com.pixelart.Launcher"
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get().filter { it.name.endsWith("jar") }.map { zipTree(it) }
    })
}

fun findJPackage(): String {
    val javaHome = System.getProperty("java.home")
    val jpackageInJavaHome = File(javaHome, "bin/jpackage.exe")
    if (jpackageInJavaHome.exists()) {
        return jpackageInJavaHome.absolutePath
    }
    val adoptiumJdk = File("C:/Users/amber/.gradle/jdks/eclipse_adoptium-17-amd64-windows.2/bin/jpackage.exe")
    if (adoptiumJdk.exists()) {
        return adoptiumJdk.absolutePath
    }
    return "jpackage"
}

// 1. スタンドアロン実行パッケージ (.exe 付きポータブルフォルダ) 生成タスク
tasks.register<Exec>("createExe") {
    dependsOn(fatJar)
    
    val jpackageExe = findJPackage()
    val outputDir = layout.buildDirectory.dir("export-exe").get().asFile.absolutePath
    val inputJarDir = layout.buildDirectory.dir("libs").get().asFile.absolutePath
    val fatJarName = "PixelArtGenerator-1.0.0-all.jar"
    
    doFirst {
        file(outputDir).deleteRecursively()
    }

    commandLine(
        jpackageExe,
        "--type", "app-image",
        "--name", "PixelArtGenerator",
        "--input", inputJarDir,
        "--main-jar", fatJarName,
        "--main-class", "com.pixelart.Launcher",
        "--dest", outputDir
    )
}

// 2. Windows 用インストーラー .exe 生成タスク
tasks.register<Exec>("createInstaller") {
    dependsOn(fatJar)
    
    val jpackageExe = findJPackage()
    val outputDir = layout.buildDirectory.dir("export-installer").get().asFile.absolutePath
    val inputJarDir = layout.buildDirectory.dir("libs").get().asFile.absolutePath
    val fatJarName = "PixelArtGenerator-1.0.0-all.jar"
    
    doFirst {
        file(outputDir).deleteRecursively()
    }

    commandLine(
        jpackageExe,
        "--type", "exe",
        "--name", "PixelArtGeneratorSetup",
        "--input", inputJarDir,
        "--main-jar", fatJarName,
        "--main-class", "com.pixelart.Launcher",
        "--dest", outputDir,
        "--win-shortcut",
        "--win-menu"
    )
}
