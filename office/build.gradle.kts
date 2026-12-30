plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass = "io.github.abdelrahmanzaher74.karbona.office.MainKt"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.sqlite.jdbc)
    runtimeOnly(libs.slf4j.nop) // SQLite asks for a logger and prints a warning without one

    testImplementation(libs.junit)
}

tasks.named<JavaExec>("run") {
    workingDir = rootDir
}

// The office pages use the same letters as the app
tasks.processResources {
    from(rootProject.file("app/src/main/res/font")) {
        include("alexandria_regular.ttf", "alexandria_bold.ttf", "changa_bold.ttf")
        into("static")
    }
}

// One file that runs anywhere with Java 17: java -jar karbona-office.jar
tasks.register<Jar>("officeJar") {
    archiveFileName = "karbona-office.jar"
    // SQLite comes for every system there is. Offices have Windows, Linux or a Mac
    val systems = listOf("Windows/x86_64", "Linux/x86_64", "Linux/aarch64", "Mac/x86_64", "Mac/aarch64").map { "org/sqlite/native/$it/" }
    manifest.attributes("Main-Class" to application.mainClass.get(), "Enable-Native-Access" to "ALL-UNNAMED")
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({ configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) } }) {
        exclude("META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "META-INF/versions/**", "module-info.class")
        exclude { file -> file.path.startsWith("org/sqlite/native/") && !file.isDirectory && systems.none { file.path.startsWith(it) } }
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
