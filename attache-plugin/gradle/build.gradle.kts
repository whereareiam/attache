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

// The runtime of this version, whose dependency resolver a library folder holds.
tasks.processResources {
    val version = project.version.toString()
    inputs.property("version", version)
    filesMatching("**/attache.properties") { expand("version" to version) }
}

// The resolver and the relocator as a Maven repository, so the plugin's tests need none published.
val resolverTestRepository = configurations.create("resolverTestRepository") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    resolverTestRepository(project(mapOf("path" to ":attache-resolver", "configuration" to "resolverTestRepository")))
}

tasks.test {
    val repository: FileCollection = resolverTestRepository
    inputs.files(repository).withPropertyName("resolverTestRepository").withPathSensitivity(PathSensitivity.RELATIVE)
    val version = project.version.toString()
    jvmArgumentProviders.add {
        listOf("-Dattache.test.resolverRepository=${repository.singleFile.absolutePath}", "-Dattache.test.version=$version")
    }
}
