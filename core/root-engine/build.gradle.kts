import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.library")
}

android {
    namespace = "com.daxtune.core.root"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_26
        targetCompatibility = JavaVersion.VERSION_26
    }
}

// releaseFast in :app falls back to this library's release variant; skip its
// release lint tasks during the fast iteration build as well.
val releaseFastRequested = gradle.startParameter.taskNames.any {
    it.contains("ReleaseFast", ignoreCase = true)
}
tasks.configureEach {
    if (releaseFastRequested && name.startsWith("lint")) {
        enabled = false
    }
}

dependencies {
    implementation(project(":core:dax-model"))
    api("com.github.topjohnwu.libsu:core:6.0.0")
    api("com.github.topjohnwu.libsu:service:6.0.0")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_26)
        freeCompilerArgs.addAll(
            "-Xfull-value-classes",
            "-Xno-param-assertions",
            "-Xno-call-assertions",
            "-Xno-receiver-assertions"
        )
    }
}
