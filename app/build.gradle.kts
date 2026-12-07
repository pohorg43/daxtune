plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.daxtune"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.daxtune"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    androidResources {
        localeFilters += listOf("en", "ru")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            vcsInfo {
                include = false
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Temporary debug keystore for local smoke-test verification on device
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/*.version",
                "META-INF/androidx/**/LICENSE.txt",
                "META-INF/kotlin-project-structure-metadata.json",
                "kotlin/**/*.kotlin_builtins",
                "kotlin/*.kotlin_builtins",
                "DebugProbesKt.bin"
            )
        }
    }
}

composeCompiler {
    includeSourceInformation = false
    includeTraceMarkers = false
}

dependencies {
    implementation(project(":core:dax-model"))
    implementation(project(":core:root-engine"))

    implementation("androidx.activity:activity-compose:1.14.0-alpha03")
    implementation(platform("androidx.compose:compose-bom-alpha:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
}
