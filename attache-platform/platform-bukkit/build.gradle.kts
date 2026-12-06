plugins {
    id("platform")
}

description = "Attache runtime dependency manager for Bukkit plugins"

dependencies {
    api(projects.attacheApi)

    implementation(projects.attacheLauncher)

    compileOnly(libs.bukkit)
    // The launcher of nested plugins registers it for a plugin that ships it.
    compileOnly(projects.attacheTransformer.transformerDowngrade)
}
