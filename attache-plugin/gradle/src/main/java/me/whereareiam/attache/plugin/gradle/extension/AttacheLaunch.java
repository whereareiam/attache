package me.whereareiam.attache.plugin.gradle.extension;

import lombok.Getter;
import me.whereareiam.attache.NestedPlugin;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;
import org.jetbrains.annotations.NotNull;

import javax.inject.Inject;

/**
 * How a plugin whose classes are nested in its jar starts, written into the manifest of the project's jars for a
 * platform's launcher to read ({@link NestedPlugin}):
 * <pre>{@code
 * attache {
 *     launch {
 *         downgrade.set(true)
 *         libraries.set(".libraries")
 *     }
 * }
 * }</pre>
 * The build nests the jar holding these classes at {@link NestedPlugin#PATH} of the jar a server loads, whose
 * descriptor names the platform's launcher as its main class, and names the class that starts the plugin as a service
 * of the platform's entry contract, such as {@code META-INF/services/me.whereareiam.attache.platform.bukkit.nested.BukkitEntry}.
 * Without {@code launch}, the jars carry no launch attributes.
 */
@Getter(onMethod_ = @NotNull)
public class AttacheLaunch {
	/**
	 * Whether the plugin's classes and libraries are downgraded where the running Java is older than they are built
	 * for; the plugin then ships {@code attache-downgrade}. {@code false} by default.
	 */
	private final Property<Boolean> downgrade;
	/** The folder of the plugin's libraries in its data folder; {@code lib} when left out. */
	private final Property<String> libraries;

	@Inject
	public AttacheLaunch(@NotNull ObjectFactory objects) {
		this.downgrade = objects.property(Boolean.class).convention(false);
		this.libraries = objects.property(String.class);
	}
}
