package me.whereareiam.attache.bootstrap;

/**
 * A plugin a platform's bootstrap starts: the server loads the bootstrap as the plugin, and the bootstrap loads this
 * plugin's jar through Attache, like a library, before it creates it. Each platform has its own contract that extends
 * this one, such as {@code BukkitPlugin}.
 * <p>
 * A plugin names its class in {@code META-INF/services/me.whereareiam.attache.bootstrap.Plugin}, which Attache's Gradle
 * plugin writes from {@code bootstrap { main.set("com.example.MyPlugin") }}, and has a constructor without arguments.
 */
public interface Plugin {
}
