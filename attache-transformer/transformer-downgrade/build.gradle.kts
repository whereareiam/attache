plugins {
    id("transformer")
}

description = "Attache library transformer that downgrades jars built for a newer Java than the one running"

// JvmDowngrader's Java API stand-ins, which the transformer downloads at runtime; its tests hand it this copy.
val javaApi = configurations.create("javaApi") {
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    api(projects.attacheApi)

    // A plugin that registers the transformer ships JvmDowngrader with it, ASM included.
    implementation(libs.jvmdowngrader)

    add("javaApi", libs.jvmdowngrader.java.api)
}

tasks.named<Test>("test") {
    val files = javaApi
    inputs.files(files).withPropertyName("javaApi").withNormalizer(ClasspathNormalizer::class.java)
    jvmArgumentProviders.add { listOf("-Dattache.test.javaApi=${files.singleFile.absolutePath}") }
}
