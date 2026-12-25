import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import java.io.File
import java.security.MessageDigest
import java.util.Properties

private const val PROOT_SCRIPT = "scripts/fetch-proot.sh"
private const val GHOSTTY_SCRIPT = "scripts/fetch-ghostty-vt.sh"
private const val SHERPA_SCRIPT = "scripts/fetch-sherpa.sh"

private val anyBuild = Regex("pre\\w*(Debug|Release)Build")
private val releaseBuild = Regex("pre\\w*ReleaseBuild")

class SharedAppPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val core = File(project.sharedRoot, "core")
        val sherpa = File(core, "libs/sherpa-onnx.aar")
        project.configureAndroid(core)
        project.extensions.configure<ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(project.layout.projectDirectory.file("$core/compose-stability.conf"))
        }
        project.addDependencies(sherpa)
        project.checkProot(File(core, "src/main/jniLibs/arm64-v8a"))
        project.checkGhostty(File(core, "src/main/cpp/ghostty-vt"))
        project.checkSherpa(sherpa)
    }
}

private val Project.sharedRoot: File
    get() = gradle.includedBuild("build-logic").projectDir.parentFile

private fun Project.configureAndroid(core: File) {
    val uploadKey =
        rootProject.file("keystore.properties").takeIf { it.exists() }
            ?.let { f -> Properties().apply { f.inputStream().use(::load) } }
    val prootNdk = shellValue(File(sharedRoot, PROOT_SCRIPT), "NDK_VERSION")

    extensions.configure<ApplicationExtension> {
        namespace = "dev.omalauncher"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        ndkVersion = prootNdk

        defaultConfig {
            minSdk = 29
            targetSdk = 37
            ndk { abiFilters += "arm64-v8a" }
        }

        buildFeatures { buildConfig = true }

        sourceSets.getByName("main") {
            kotlin.directories.add("$core/src/main/kotlin")
            assets.directories.add("$core/src/main/assets")
            jniLibs.directories.clear()
            jniLibs.directories.add("$core/src/main/jniLibs")
        }

        sourceSets.getByName("test") { kotlin.directories.add("$core/src/test/kotlin") }

        dependenciesInfo {
            includeInApk = false
            includeInBundle = false
        }

        packaging {
            jniLibs {
                // Android extracts libraries to nativeLibraryDir only this way, and proot is exec'd from there.
                useLegacyPackaging = true
                keepDebugSymbols += listOf("**/libproot.so", "**/libproot-loader.so")
            }
        }

        // Play's language splits would carry only the phone's language; settings can pick another (AppLanguage).
        bundle { language { enableSplit = false } }

        // Android's Log and friends are no-ops in JVM tests instead of throwing.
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
            getByName("release") {
                isMinifyEnabled = true
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    File(core, "proguard-sherpa.pro"),
                    File(core, "proguard-reproducible.pro"),
                )
                signingConfig = signingConfigs.getByName(if (uploadKey != null) "release" else "debug")
            }
        }
    }
}

private fun Project.addDependencies(sherpa: File) {
    val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
    val shared =
        listOf(
            "androidx-activity-compose",
            "androidx-navigationevent",
            "compose-runtime",
            "compose-foundation",
            "compose-ui",
            "commons-compress",
            "androidsvg",
        )
    dependencies {
        for (name in shared) add("implementation", libs.findLibrary(name).get())
        add("implementation", project(":owl"))
        add("implementation", files(sherpa))
        // Android's android.jar only has stubs of org.json.
        for (name in listOf("junit", "org-json")) add("testImplementation", libs.findLibrary(name).get())
    }
}

private fun Project.checkProot(libs: File) {
    val proot = File(libs, "libproot.so")
    tasks.matching { it.name.matches(releaseBuild) }.configureEach {
        doFirst { check(proot.exists()) { "$proot is missing; run $PROOT_SCRIPT" } }
    }
    tasks.matching { it.name.matches(anyBuild) }.configureEach {
        val root = sharedRoot
        val sources =
            listOf(File(sharedRoot, PROOT_SCRIPT)) +
                fileTree(File(root, "patches/proot")).files.filter { !it.name.startsWith(".") }.sortedBy { it.relativeTo(root).invariantSeparatorsPath }
        inputs.files(sources)
        doFirst {
            if (!proot.exists()) return@doFirst
            check(stamp(File(libs, ".source")) == sha256(sources)) { "$libs was built from an older patches/proot or $PROOT_SCRIPT; run $PROOT_SCRIPT" }
            val pinned = shellValue(sources.first(), "PROOT")
            check("\u0000$pinned\u0000" in proot.readBytes().toString(Charsets.ISO_8859_1)) { "$proot is not proot $pinned; run $PROOT_SCRIPT" }
        }
    }
}

private fun Project.checkGhostty(vt: File) {
    val script = File(sharedRoot, GHOSTTY_SCRIPT)
    tasks.matching { it.name.matches(anyBuild) }.configureEach {
        inputs.file(script)
        doFirst {
            val built = stamp(File(vt, ".source")) ?: return@doFirst
            check(built == sha256(listOf(script))) { "$vt was built by an older $GHOSTTY_SCRIPT; run it again" }
        }
    }
}

private fun Project.checkSherpa(aar: File) {
    val script = File(sharedRoot, SHERPA_SCRIPT)
    tasks.matching { it.name.matches(anyBuild) }.configureEach {
        inputs.file(script)
        doFirst {
            check(aar.isFile) { "$aar is missing; run $SHERPA_SCRIPT" }
            check(stamp(File(aar.path + ".source")) == sha256(listOf(script))) { "$aar was built by an older $SHERPA_SCRIPT; run it again" }
        }
    }
}

private fun shellValue(
    script: File,
    name: String,
) = script.readLines().first { it.startsWith("$name=") }.substringAfter('=')

private fun stamp(file: File) = file.takeIf { it.isFile }?.readText()?.trim()

private fun sha256(files: List<File>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    files.forEach { digest.update(it.readBytes()) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
