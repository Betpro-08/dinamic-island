pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { maven(rootDir.resolve(".localrepo")); google(); maven("https://maven-central.storage-download.googleapis.com/maven2"); mavenCentral() }
}
rootProject.name = "DinamicIsland"
include(":app")
