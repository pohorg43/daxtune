pluginManagement {
    plugins {
        id("com.android.settings") version "9.6.0-alpha09" apply false
    }
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
        maven("https://packages.jetbrains.team/maven/p/kt/dev") {
            content {
                includeGroupByRegex("org\\.jetbrains\\.kotlin.*")
            }
        }
    }
}

plugins {
    id("com.android.settings")
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://packages.jetbrains.team/maven/p/kt/dev") {
            content {
                includeGroupByRegex("org\\.jetbrains\\.kotlin.*")
            }
        }
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.topjohnwu.libsu")
            }
        }
    }
}

android {
    // Track R8 alphas independently of the version bundled with AGP.
    r8 {
        version = "9.7.0-alpha02"
    }

    // Run R8 in its own JVM so its heap/GC do not compete with Gradle.
    execution {
        profiles {
            create("local") {
                r8 {
                    runInSeparateProcess = true
                    jvmOptions += listOf("-Xms256m", "-Xmx2048m", "-XX:+UseCompactObjectHeaders", "-XX:+HeapDumpOnOutOfMemoryError")
                }
            }
            defaultProfile = "local"
        }
    }
}

rootProject.name = "DaxTune"
include(":app")
include(":core:dax-model")
include(":core:root-engine")
