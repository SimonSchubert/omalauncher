plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("omalauncher.shared-app")
}

val core = rootProject.file("core/src")

android {
    defaultConfig {
        applicationId = "dev.omaracle"
        versionCode = 1
        versionName = "1.0.0"
    }

    sourceSets {
        getByName("main") {
            res.directories.clear()
            res.directories.addAll(listOf("$core/main/res", "$core/screen/res"))
        }
        val overridesShared = "src/main/res"
        for (type in listOf("debug", "release")) getByName(type).res.directories.add(overridesShared)
    }

    externalNativeBuild {
        cmake { path = file("$core/main/cpp/CMakeLists.txt") }
    }
}

tasks.withType<Test>().configureEach {
    inputs.dir("src/main")
    inputs.dir(core)
}
