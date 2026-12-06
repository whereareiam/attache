import org.gradle.api.initialization.resolve.RepositoriesMode

rootProject.name = "Attache"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")

    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven("https://registry.whereareiam.me/maven/packages")
        maven("https://maven.whereareiam.me/release")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)

    repositories {
        mavenCentral()
        maven("https://maven.whereareiam.me/release")
        maven("https://hub.spigotmc.org/nexus/content/groups/public/")
        maven("https://repo.papermc.io/repository/maven-public/")
        // NeoForge's mod loader, which the NeoForge platform plugs into.
        maven("https://maven.neoforged.net/releases") {
            content {
                includeGroupAndSubgroups("net.neoforged")
                includeGroup("cpw.mods")
            }
        }
    }
}

include(":attache-api")
include(":attache-common")
include(":attache-transformer:transformer-downgrade")
include(":attache-launcher")
include(":attache-resolver")
include(":attache-plugin:gradle")
project(":attache-plugin:gradle").projectDir = file("attache-plugin/gradle")
include(":attache-platform:platform-bungeecord")
include(":attache-platform:platform-bukkit")
include(":attache-platform:platform-paper")
include(":attache-platform:platform-velocity")
include(":attache-platform:platform-standalone")
include(":attache-platform:platform-spring")
include(":attache-platform:platform-neoforge")
