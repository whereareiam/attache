plugins {
    id("gradle-plugin")
}

description = "Attache descriptor generation for Gradle dependency declarations"

gradlePlugin {
    plugins {
        create("attache") {
            id = "me.whereareiam.attache"
            implementationClass = "me.whereareiam.attache.plugin.gradle.AttachePlugin"
            displayName = "Attache Gradle Plugin"
            description = "Generates Attache descriptor fragments from Gradle dependency declarations."
        }
        create("attacheBootstrap") {
            id = "me.whereareiam.attache.bootstrap"
            implementationClass = "me.whereareiam.attache.plugin.gradle.AttacheBootstrapPlugin"
            displayName = "Attache Bootstrap Gradle Plugin"
            description = "Builds the jar a server loads for a plugin whose own jar Attache loads."
        }
    }
}

dependencies {
    implementation(projects.attacheApi)
    implementation(libs.shadow)
}
