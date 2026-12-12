package me.whereareiam.attache.platform.bukkit;

import me.whereareiam.attache.bootstrap.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

/**
 * A Bukkit plugin that {@link BukkitBootstrap} starts. It follows the life of the {@link JavaPlugin} the server
 * loaded, which it is handed in {@link #load}, and is created with a constructor without arguments.
 * <pre>{@code
 * public final class MyPlugin implements BukkitPlugin {
 *     @Override
 *     public void load(@NotNull JavaPlugin plugin, @NotNull BukkitLibraryManager libraries) {
 *         libraries.addMavenCentral();
 *         libraries.loadDescriptors();
 *     }
 * }
 * }</pre>
 */
public interface BukkitPlugin extends Plugin {
	/**
	 * Called in the server plugin's {@code onLoad}, once this plugin's classes are loaded.
	 *
	 * @param plugin    the plugin the server loaded, for whatever needs a {@link JavaPlugin}
	 * @param libraries the plugin's library manager, with the transformers the jar ships registered
	 */
	void load(@NotNull JavaPlugin plugin, @NotNull BukkitLibraryManager libraries);

	/**
	 * Called in the server plugin's {@code onEnable}.
	 */
	default void enable() {
	}

	/**
	 * Called in the server plugin's {@code onDisable}.
	 */
	default void disable() {
	}
}
