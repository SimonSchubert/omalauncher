plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin { jvmToolchain(17) }

val cli: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations[cli.implementationConfigurationName].extendsFrom(configurations.implementation.get())

application {
    mainClass = "dev.omalauncher.widgets.cli.MainKt"
    applicationName = "owl"
}

tasks.named<JavaExec>("run") { classpath = cli.runtimeClasspath }

dependencies {
    testImplementation(libs.junit)
}

tasks.register<Jar>("owlJar") {
    archiveFileName = "owl.jar"
    destinationDirectory = layout.buildDirectory.dir("cli")
    manifest { attributes["Main-Class"] = "dev.omalauncher.widgets.cli.MainKt" }
    from(sourceSets.main.get().output, cli.output)
    from(cli.runtimeClasspath.filter { it.name.endsWith(".jar") }.map { zipTree(it) })
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/*.kotlin_module", "META-INF/versions/**")
}
