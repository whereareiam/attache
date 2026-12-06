package me.whereareiam.attache.platform.bukkit.nested;

import me.whereareiam.attache.common.nested.NestedJar;
import me.whereareiam.attache.platform.bukkit.BukkitLibraryManager;
import me.whereareiam.attache.transformer.downgrade.DowngradeTransformer;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The main class of a Bukkit plugin whose classes are nested in its jar, as {@link NestedJar} describes: it loads
 * them through Attache, downgraded where the jar asks to be and the running Java is older, and hands the plugin's
 * life to their {@link BukkitEntry}, which the nested jar names in
 * {@code META-INF/services/me.whereareiam.attache.platform.bukkit.nested.BukkitEntry}. A plugin names this class as
 * {@code main} in its {@code plugin.yml}.
 */
public class NestedBukkitPlugin extends JavaPlugin {
	private BukkitEntry entry;

	@Override
	public void onLoad() {
		ClassLoader plugin = getClassLoader();
		NestedJar nested = NestedJar.of(plugin);
		BukkitLibraryManager libraries = new BukkitLibraryManager(this, nested.getLibraries());
		// Ships with the plugin only where its nested jar asks to be downgraded.
		if (nested.isDowngrade()) libraries.registerLibraryTransformer(new DowngradeTransformer(libraries));

		entry = nested.load(libraries, plugin, getName(), getDescription().getVersion(), BukkitEntry.class);
		entry.load(this, libraries);
	}

	@Override
	public void onEnable() {
		if (entry != null) entry.enable();
	}

	@Override
	public void onDisable() {
		if (entry != null) entry.disable();
	}
}
