plugins {
    id("platform")
}

description = "Attache runtime dependency manager for Paper plugins"

dependencies {
    api(projects.attacheApi)

    implementation(projects.attacheLauncher)

    compileOnly(libs.paper)
}

// Paper's API of 26.x is built for Java 25, but Paper runs from 1.20.6 on Java 21, so the manager is built for Java 21
// against it; Gradle's check of the API's Java is off for that.
java {
    disableAutoTargetJvm()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}
