package me.whereareiam.attache.plugin.gradle.extension;

import me.whereareiam.attache.bootstrap.Bootstrap;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;

/**
 * What the jar a server loads carries for its bootstrap, of the plugin {@code me.whereareiam.attache.bootstrap}:
 * <pre>{@code
 * bootstrap {
 *     main.set("com.example.MyPlugin")
 *     libraries.set(".libraries")
 * }
 * }</pre>
 */
public interface AttacheBootstrap {
	/**
	 * The plugin's class, which implements the platform's plugin contract, such as {@code BukkitPlugin}; the build
	 * names it in {@code META-INF/services/me.whereareiam.attache.bootstrap.Plugin}. A plugin that writes that file
	 * itself leaves it out.
	 */
	Property<String> getMain();

	/**
	 * The folder of the plugin's libraries in its data folder ({@value Bootstrap#LIBRARIES}); {@code lib} when left out.
	 */
	Property<String> getLibraries();

	/**
	 * The plugin's own jar, which the jar a server loads carries at {@value Bootstrap#PLUGIN_JAR}: the {@code jar}
	 * task's unless set, such as to the {@code shadowJar} task's for a plugin that shades what it ships.
	 */
	RegularFileProperty getPlugin();
}
