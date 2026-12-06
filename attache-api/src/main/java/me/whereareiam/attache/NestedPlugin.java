package me.whereareiam.attache;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * How a plugin carries its classes nested in its jar, for a platform's launcher to load through Attache: the build
 * nests the jar at {@link #PATH}, names the class that starts the plugin as a service of the platform's entry
 * contract, such as {@code META-INF/services/me.whereareiam.attache.platform.bukkit.nested.BukkitEntry}, and writes
 * the attributes below into its manifest, from Attache's Gradle plugin:
 * <pre>{@code
 * attache {
 *     launch {
 *         downgrade.set(true)
 *     }
 * }
 * }</pre>
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class NestedPlugin {
	/** Where a plugin's jar carries its nested classes. */
	public static final String PATH = "META-INF/attache/plugin.jar";
	/** The manifest attribute that, set to {@code true}, downgrades the plugin's classes and libraries as needed. */
	public static final String DOWNGRADE = "Attache-Downgrade";
	/** The manifest attribute naming the folder of the plugin's libraries in its data folder; {@code lib} without it. */
	public static final String LIBRARIES = "Attache-Libraries";
}
