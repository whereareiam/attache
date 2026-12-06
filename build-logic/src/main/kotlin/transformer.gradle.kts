plugins {
    id("library")
}

// A transformer module publishes as attache-<transformer>, such as attache-downgrade.
publishing {
    publications.named<MavenPublication>("mavenJava") {
        artifactId = "attache-${project.name.removePrefix("transformer-")}"
    }
}
