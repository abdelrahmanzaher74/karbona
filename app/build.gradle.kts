import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// The signing key stays on the developer's computer. Without this file the release build is not signed.
val signing = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "io.github.abdelrahmanzaher74.karbona"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.abdelrahmanzaher74.karbona"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Arabic is the main language, English is the second. Nothing else from the libraries is needed
        androidResources.localeFilters += listOf("ar", "en")
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("file"))
                storePassword = signing.getProperty("password")
                keyAlias = signing.getProperty("alias")
                keyPassword = signing.getProperty("password")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures.compose = true
    packaging.resources.excludes += setOf("META-INF/versions/**", "META-INF/*.version", "META-INF/LICENSE*", "kotlin/**", "okhttp3/**")
    testOptions.unitTests.isIncludeAndroidResources = true
    lint {
        abortOnError = true
        disable += listOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

// Robolectric would download its Android in the middle of a test, and the test fails when that does. Gradle tries again and keeps it
val androidForTests: Configuration by configurations.creating { isTransitive = false }
val copyAndroidForTests = tasks.register<Sync>("androidForTests") {
    from(androidForTests)
    into(layout.buildDirectory.dir("android-for-tests"))
}
tasks.withType<Test>().configureEach {
    dependsOn(copyAndroidForTests)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("android-for-tests").get().asFile.path)
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.coroutines.android)

    implementation(libs.hilt.android)
    implementation(libs.hilt.viewmodel)
    ksp(libs.hilt.compiler)

    implementation(libs.work.runtime)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)

    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    implementation(libs.okhttp)
    implementation(libs.exifinterface)

    debugImplementation(libs.compose.tooling)
    debugImplementation(libs.compose.test.manifest)

    testImplementation(project(":office"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    androidForTests(libs.robolectric.android)
    testImplementation(libs.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit4)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.junit)
    androidTestImplementation(libs.espresso.intents)
}
