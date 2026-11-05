pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven { url = uri("https://www.zetetic.net/maven") }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://www.zetetic.net/maven") }
        //added the below part may remove
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "LockeeApp"
include(":app")
