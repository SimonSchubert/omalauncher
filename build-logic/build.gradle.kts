plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly(libs.gradle.plugin.android)
    compileOnly(libs.gradle.plugin.compose)
}

gradlePlugin {
    plugins.register("sharedApp") {
        id = "omalauncher.shared-app"
        implementationClass = "SharedAppPlugin"
    }
}
