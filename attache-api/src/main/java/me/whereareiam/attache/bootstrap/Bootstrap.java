package me.whereareiam.attache.bootstrap;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Where the jar a server loads carries what its bootstrap reads. Attache's Gradle plugin
 * {@code me.whereareiam.attache.bootstrap} builds that jar.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class Bootstrap {
	/** Where the jar carries the plugin's own jar. */
	public static final String PLUGIN_JAR = "META-INF/attache/plugin.jar";
	/** Where the jar carries the bootstrap's settings, as properties; a jar without the file uses the defaults. */
	public static final String SETTINGS = "META-INF/attache/bootstrap.properties";
	/** The setting naming the folder of the plugin's libraries in its data folder; {@code lib} without it. */
	public static final String LIBRARIES = "libraries";
}
