import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val uploadKey = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { f -> Properties().apply { f.inputStream().use(::load) } }

val prootNdk = rootProject.file("scripts/fetch-proot.sh").readLines().first { it.startsWith("NDK_VERSION=") }.substringAfter('=')

val launcher = rootProject.file("app")
val core = rootProject.file("core/src")

android {
    namespace = "dev.omalauncher"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    ndkVersion = prootNdk

    defaultConfig {
        applicationId = "dev.omaracle"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures { buildConfig = true }

    sourceSets {
        getByName("main") {
            kotlin.directories.add("$core/main/kotlin")
            res.directories.clear()
            res.directories.addAll(listOf("$core/main/res", "$core/screen/res"))
            assets.directories.add("$core/main/assets")
            jniLibs.directories.add("$launcher/src/main/jniLibs")
        }
        val overridesShared = "src/main/res"
        for (type in listOf("debug", "release")) getByName(type).res.directories.add(overridesShared)
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    externalNativeBuild {
        cmake { path = file("$core/main/cpp/CMakeLists.txt") }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            keepDebugSymbols += listOf("**/libproot.so", "**/libproot-loader.so")
        }
    }

    bundle { language { enableSplit = false } }

    testOptions { unitTests.isReturnDefaultValues = true }

    signingConfigs {
        create("release") {
            uploadKey?.let {
                storeFile = rootProject.file(it.getProperty("storeFile"))
                storePassword = it.getProperty("storePassword")
                keyAlias = it.getProperty("keyAlias")
                keyPassword = it.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "$launcher/proguard-sherpa.pro", "$launcher/proguard-reproducible.pro")
            signingConfig = signingConfigs.getByName(if (uploadKey != null) "release" else "debug")
        }
    }
}

tasks.withType<Test>().configureEach {
    inputs.dir("src/main")
    inputs.dir(core)
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    val proot = file("$launcher/src/main/jniLibs/arm64-v8a/libproot.so")
    doFirst { check(proot.exists()) { "$proot is missing; run scripts/fetch-proot.sh" } }
}

composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("app/compose-stability.conf"))
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigationevent)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.commons.compress)
    implementation(libs.androidsvg)
    implementation(project(":owl"))
    implementation(files("$launcher/libs/sherpa-onnx.aar"))
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
