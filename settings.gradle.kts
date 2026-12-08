pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Chevino"
include(":app", ":core:model", ":core:domain", ":core:common", ":core:data", ":core:recognition", ":core:sync", ":core:llm")
