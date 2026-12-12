import me.whereareiam.toolkit.architecture.model.ArchitectureExtension

plugins {
    id("bundle")
}

description = "Attache on NeoForge: a mod loader locator that hands every mod's declared libraries to the game as game libraries"

// One jar a server installs in its mods folder: the locator and the Attache runtime it runs, since NeoForge calls
// locators before any mod or nested jar is loaded.
extensions.configure<ArchitectureExtension>("architecture") {
    kind = assembly
}

// NeoForge 21 runs on Java 21, and its loader's API is compiled for it; later NeoForge runs on Java 25.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = JavaVersion.VERSION_21.toString()
    targetCompatibility = JavaVersion.VERSION_21.toString()
}

dependencies {
    implementation(projects.attacheApi)
    implementation(projects.attacheLauncher)

    // Compiled against the oldest loader it runs on, using only what every later loader keeps.
    compileOnly(libs.fancymodloader) { isTransitive = false }
    compileOnly(libs.slf4j.api)
}

tasks.shadowJar {
    manifest {
        attributes(
            // NeoForge loads a LIBRARY jar beside its own locators and calls the locators it provides.
            "FMLModType" to "LIBRARY",
            "Automatic-Module-Name" to "me.whereareiam.attache.neoforge",
        )
    }
}

publishing {
    publications.named<MavenPublication>("mavenJava") {
        artifactId = "attache-neoforge"
    }
}
