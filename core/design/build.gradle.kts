plugins {
    id("com.android.library")
    alias(libs.plugins.jetbrains.kotlin.compose)
}

android {
    namespace = "com.hereliesaz.graffitixr.design"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // Robolectric needs the merged resources and manifest to host a Compose test (the surface placement tests).
        unitTests { isIncludeAndroidResources = true }
    }

}

dependencies {
    implementation(project(":core:common"))

    // UI Frameworks
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)
    // ConveyScrubField (spec/text-entry-audit.md): the shared ScrubField wraps it.
    implementation(libs.convey)

    // MISSING DEPENDENCY RESTORED:
    // Required for legacy vector drawables using ?attr/colorControlNormal
    implementation(libs.androidx.appcompat)
    
    // Google Fonts for Roboto Condensed
    implementation(libs.compose.ui.text.google.fonts)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    // ui-test-junit4 asks for jsr305 2.0.2 through androidx.test; the other modules resolve 3.0.2 (through Hilt).
    testImplementation("com.google.code.findbugs:jsr305:3.0.2")
    debugImplementation(libs.compose.ui.test.manifest)
}
