package me.whereareiam.attache.platform.bukkit;

import me.whereareiam.attache.common.bootstrap.PluginJar;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The main class of a Bukkit plugin whose own jar Attache loads: it registers the transformers the jar ships, loads
 * the plugin's jar through them like a library, and hands the plugin's life to its {@link BukkitPlugin}. A plugin
 * names this class as {@code main} in its {@code plugin.yml}.
 */
public class BukkitBootstrap extends JavaPlugin {
	private BukkitPlugin plugin;

	@Override
	public void onLoad() {
		ClassLoader loader = getClassLoader();
		PluginJar jar = PluginJar.of(loader);
		BukkitLibraryManager libraries = new BukkitLibraryManager(this, jar.getLibraries());

		plugin = jar.load(libraries, loader, getName(), getDescription().getVersion(), BukkitPlugin.class);
		plugin.load(this, libraries);
	}

	@Override
	public void onEnable() {
		if (plugin != null) plugin.enable();
	}

	@Override
	public void onDisable() {
		if (plugin != null) plugin.disable();
	}
}
