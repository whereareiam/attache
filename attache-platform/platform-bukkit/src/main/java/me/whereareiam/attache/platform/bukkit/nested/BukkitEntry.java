package me.whereareiam.attache.platform.bukkit.nested;

import me.whereareiam.attache.platform.bukkit.BukkitLibraryManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

/**
 * Starts a Bukkit plugin whose classes are nested in its jar; {@link NestedBukkitPlugin} creates it with its
 * constructor without arguments once the nested classes are loaded, and forwards the plugin's life to it.
 * <pre>{@code
 * public final class MyPlugin implements BukkitEntry {
 *     public void load(JavaPlugin plugin, BukkitLibraryManager libraries) {
 *         libraries.addMavenCentral();
 *         libraries.loadDescriptors();
 *     }
 * }
 * }</pre>
 */
public interface BukkitEntry {
	/**
	 * Called in the plugin's {@code onLoad}.
	 *
	 * @param plugin    the plugin Bukkit loaded, for its data folder, logger, scheduler and listeners
	 * @param libraries the plugin's library manager, which loaded the nested classes and loads their libraries
	 */
	void load(@NotNull JavaPlugin plugin, @NotNull BukkitLibraryManager libraries);

	/**
	 * Called in the plugin's {@code onEnable}.
	 */
	default void enable() {
	}

	/**
	 * Called in the plugin's {@code onDisable}.
	 */
	default void disable() {
	}
}
