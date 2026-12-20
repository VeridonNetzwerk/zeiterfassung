pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "zeiterfassung"

include(":shared")
include(":server")

// Die Android-App braucht das Android SDK. Im Docker-Build des Servers wird sie
// mit SKIP_ANDROID=1 weggelassen.
if (System.getenv("SKIP_ANDROID") == null) {
    include(":android")
}
