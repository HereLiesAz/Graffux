// FILE: app/build.gradle.kts
//
// Graffux — the standalone multi-layer image editor (sketching & photo editing). It hosts the
// shared :feature:editor and its core modules, which are ALSO consumed by GraffitiXR (the AR mural
// app) so the editor stays a single source of truth. No co-op here.

// FILE: app/build.gradle.kts
import org.gradle.kotlin.dsl.apply
import org.gradle.kotlin.dsl.invoke
import org.gradle.kotlin.dsl.java
import org.gradle.kotlin.dsl.kotlin
import org.gradle.kotlin.dsl.setProperty
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlinx.serialization)
}

// Load version properties
val versionPropsFile = project.rootProject.file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) {
        versionPropsFile.inputStream().use { load(it) }
    }
}

// google-services.json is never committed (see .gitignore) — CI writes it from the GOOGLE_SERVICES
// secret before this build runs (see the "Inject Google Services" step in the workflows), and local
// dev needs its own copy from the Firebase console. The google-services plugin hard-fails
// configuration when the file is missing, so only apply it when the file is actually there —
// otherwise every build without Firebase creds configured (fresh checkouts, fork PRs) would break.
val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) {
    apply(plugin = "com.google.gms.google-services")
}

// Load local properties
val localProperties = Properties().apply {
    val localPropertiesFile = project.rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        localPropertiesFile.inputStream().use { load(it) }
    }
}

// Release versions come from HereLiesAz/workflows (android-play-release / android-github-release).
// Play passes -PversionCodeOverride (one above the highest code Play has ever accepted) and
// -PversionName; read those first, without them the build fell through to 1 and Play rejected the
// upload. Both executors also rewrite versionMajor/Minor/Patch/Build in version.properties, so the
// name falls back to those fields (not the stale stored versionName). Nothing here increments.
val currentVersionCode = listOf("versionCodeOverride", "releaseVersionCode", "versionCode")
    .firstNotNullOfOrNull { (project.findProperty(it) as String?)?.trim()?.toIntOrNull() }
    ?: versionProps.getProperty("versionCode")?.trim()?.toIntOrNull()
    ?: 1
val currentVersionName = listOf("versionName", "versionNameOverride")
    .firstNotNullOfOrNull { (project.findProperty(it) as String?)?.trim()?.takeIf { v -> v.isNotEmpty() } }
    ?: listOf("versionMajor", "versionMinor", "versionPatch", "versionBuild")
        .joinToString(".") { versionProps.getProperty(it, "0").trim() }

android {
        namespace = "com.hereliesaz.graffux"
        // Robolectric needs merged resources to inflate a Compose host (BottomCarouselUiTest).
        testOptions { unitTests { isIncludeAndroidResources = true } }
        compileSdk = 37
        ndkVersion = providers.gradleProperty("graffux.ndkVersion").get()

        defaultConfig {
            applicationId = "com.hereliesaz.graffux"
            // Hardware floor: Android 10 (API 29) plus Vulkan 1.1 (AndroidManifest.xml <uses-feature>).
            // Was 26. The library modules stay at 26 because GraffitiXR shares them.
            minSdk = 29
            targetSdk = 37

            versionCode = currentVersionCode
            versionName = currentVersionName

            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            vectorDrawables {
                useSupportLibrary = true
            }

            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }

            externalNativeBuild {
                cmake {
                    cppFlags += "-std=c++17"
                }
            }
        }

        buildFeatures {
            compose = true
            buildConfig = true
        }

        packaging {
            resources {
                excludes += "/META-INF/{AL2.0,LGPL2.1}"
            }
            jniLibs {
                pickFirsts += "**/libc++_shared.so"
                // Extract native libs on install (android:extractNativeLibs="true"). Needed so
                // libgraffux_heatmap.so, an executable run via `su` (core/nativebridge
                // heatmap_helper.c), exists as a real file in nativeLibraryDir. Loading the other
                // .so files is unaffected; they are simply read from disk rather than the APK.
                useLegacyPackaging = true
            }
        }

        val envKeystoreFile = System.getenv("KEYSTORE_FILE")
        val envKeystorePassword = System.getenv("KEYSTORE_PASSWORD")
        val envKeyAlias = System.getenv("KEY_ALIAS")
        val envKeyPassword = System.getenv("KEY_PASSWORD")
        val releaseKeystoreFile = envKeystoreFile?.let { rootProject.file(it) } ?: file("keystore.jks")
        val releaseKeystore = releaseKeystoreFile
            .takeIf {
                it.exists() &&
                        !envKeystorePassword.isNullOrEmpty() &&
                        !envKeyAlias.isNullOrEmpty() &&
                        !envKeyPassword.isNullOrEmpty()
            }

        signingConfigs {
            if (releaseKeystore != null) {
                create("release") {
                    storeFile = releaseKeystore
                    storePassword = envKeystorePassword
                    keyAlias = envKeyAlias
                    keyPassword = envKeyPassword
                }
            }
        }

        // Fail loudly instead of silently shipping an unsigned release build. Without this, a
        // misconfigured signing secret (empty KEY_PASSWORD/KEY_ALIAS, or a keystore that failed
        // to generate) makes `signingConfigs.findByName("release")` null, `release.signingConfig`
        // null, and `bundleRelease`/`assembleRelease` still "succeed" — producing an unsigned AAB
        // that the Play release's `if-no-files-found: error` check is satisfied by (a file exists)
        // and that only fails, if it fails at all, much later at the Play upload with a confusing
        // Play-side error. Scoped to CI specifically via KEYSTORE_FILE — that env var is only ever
        // set by the release workflows (see android-play-release.yml, android-github-release.yml, merged-build.yml),
        // so a local `./gradlew bundleRelease` with no signing secrets configured still produces
        // an unsigned build for local testing, same as before.
        if (!envKeystoreFile.isNullOrEmpty()) {
            gradle.taskGraph.whenReady {
                val buildingSignedRelease = allTasks.any {
                    it.project == project &&
                            (it.name.startsWith("assembleRelease") || it.name.startsWith("bundleRelease"))
                }
                if (buildingSignedRelease && releaseKeystore == null) {
                    val reason = when {
                        !releaseKeystoreFile.exists() -> "the keystore file '$releaseKeystoreFile' does not exist"
                        envKeystorePassword.isNullOrEmpty() -> "KEYSTORE_PASSWORD is empty or unset"
                        envKeyAlias.isNullOrEmpty() -> "KEY_ALIAS is empty or unset"
                        else -> "KEY_PASSWORD is empty or unset"
                    }
                    throw GradleException(
                        "Refusing to build an unsigned release variant: KEYSTORE_FILE is set (this " +
                                "looks like a CI release build) but $reason. Fix the signing secrets " +
                                "rather than letting this build 'succeed' unsigned."
                    )
                }
            }
        }

        buildTypes {
            release {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
                signingConfig = signingConfigs.findByName("release")
            }
            // Debug builds use AGP's default debug keystore. They used to be signed with the release
            // key, which made every CI debug artifact a validly signed update of the Play app.
        }

        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_21
            targetCompatibility = JavaVersion.VERSION_21
        }

        bundle {
            abi { enableSplit = true }
            density { enableSplit = true }
            language { enableSplit = true }
        }
    }


tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            val version = output.versionName.get()
            val code = output.versionCode.get()
            val apkName = "Graffux-${variant.name}-$version.$code.apk"
            output.outputFileName.set(apkName)
        }
    }
}



dependencies {
    // The shared editor + its foundation (the single source of truth this app hosts).
    implementation(project(":feature:editor"))
    implementation(project(":core:common"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:design"))
    implementation(project(":core:nativebridge"))
    implementation(project(":core:ml"))

    implementation(libs.androidx.core.ktx)

    // Stripe Checkout for in-app purchases opens in a Custom Tab.

    implementation(libs.androidx.browser)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)

    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.common.ktx)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)

    // The AzNavRail host (AzHostActivityLayout + the rail DSL) that MainActivity wraps the editor in.
    // AzNavRail, for its About reader only (AboutReader.kt). Everything else on screen is Graffux's own.
    implementation(libs.az.nav.rail)
    implementation(libs.navigation.compose)

    implementation(libs.timber)
    implementation("com.github.HereLiesAz.AzNavRail:aznavrail-updates-compat:7052fedf07d3235b74c4848ab5284031393c6d5b")
    implementation("com.github.HereLiesAz.AzNavRail:aznavrail-updates-play-compat:7052fedf07d3235b74c4848ab5284031393c6d5b")
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.coil.compose)

    // Import the Firebase BoM so all Firebase library versions stay compatible; don't pin
    // individual Firebase dependency versions when using it.
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-analytics")

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    // Robolectric + Compose UI test, as :feature:editor already uses them: the bottom carousel's
    // layout (one hero slot, card tiers, the star toggle) is only checkable with a real composition.
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
