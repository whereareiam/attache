package me.whereareiam.attache.common.bootstrap;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.LibraryManager;
import me.whereareiam.attache.LibraryTransformerFactory;
import me.whereareiam.attache.bootstrap.Bootstrap;
import me.whereareiam.attache.bootstrap.Plugin;
import me.whereareiam.attache.common.classloader.URLClassLoaderHelper;
import me.whereareiam.attache.model.LibraryRequest;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.net.URLConnection;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import java.util.ServiceLoader;

/**
 * A plugin's own jar, which the jar a server loads carries at {@value Bootstrap#PLUGIN_JAR}. A platform's bootstrap
 * loads it through Attache into the plugin's class loader before it starts the plugin: copied and run through the
 * library transformers like a downloaded library, so whatever a transformer does to the plugin's libraries, such as
 * downgrading them for an older Java, it does to the plugin alike.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PluginJar {
	private static final String DEFAULT_LIBRARIES = "lib";

	private final URL jar;
	/** The folder of the plugin's libraries in its data folder. */
	@Getter
	private final @NotNull String libraries;
	private final byte[] checksum;

	/**
	 * Reads the plugin's jar and the bootstrap's settings from the jar the server loaded.
	 *
	 * @param loader the class loader of the jar the server loaded
	 * @return the plugin's jar
	 * @throws IllegalStateException when the jar carries no plugin's jar
	 */
	public static @NotNull PluginJar of(@NotNull ClassLoader loader) {
		URL jar = Objects.requireNonNull(loader, "loader").getResource(Bootstrap.PLUGIN_JAR);
		if (jar == null) throw new IllegalStateException("The jar carries no plugin's jar at " + Bootstrap.PLUGIN_JAR);

		try {
			byte[] bytes;
			try (InputStream in = open(jar)) {
				bytes = in.readAllBytes();
			}

			Properties settings = new Properties();
			URL file = loader.getResource(Bootstrap.SETTINGS);
			if (file != null) {
				try (InputStream in = open(file)) {
					settings.load(in);
				}
			}

			String libraries = settings.getProperty(Bootstrap.LIBRARIES, DEFAULT_LIBRARIES).trim();
			byte[] checksum = MessageDigest.getInstance("SHA-256").digest(bytes);

			return new PluginJar(jar, libraries.isEmpty() ? DEFAULT_LIBRARIES : libraries, checksum);
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not read the plugin's jar " + Bootstrap.PLUGIN_JAR, failure);
		} catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException(failure);
		}
	}

	/**
	 * Registers the transformers the loaded jar ships, loads the plugin's jar into the plugin's own class loader and
	 * creates the plugin. The library manager copies the jar and runs it through its transformers; the jar then joins
	 * the plugin's class loader itself, not where a platform keeps libraries, since its classes are the plugin's.
	 *
	 * @param libraries the plugin's library manager
	 * @param loader    the plugin's class loader
	 * @param name      the plugin's name, which names the copy in the library folder
	 * @param version   the plugin's version
	 * @param type      the platform's plugin contract
	 * @return the plugin, created with its constructor without arguments
	 * @throws IllegalStateException when the jars name no plugin, or one of another platform's contract
	 */
	public <P extends Plugin> @NotNull P load(
			@NotNull LibraryManager libraries,
			@NotNull ClassLoader loader,
			@NotNull String name,
			@NotNull String version,
			@NotNull Class<P> type
	) {
		if (!(loader instanceof URLClassLoader own))
			throw new IllegalStateException("The plugin's class loader " + loader.getClass().getName()
					+ " is no URLClassLoader, which the plugin's jar joins");

		for (LibraryTransformerFactory factory : ServiceLoader.load(LibraryTransformerFactory.class, loader))
			libraries.registerLibraryTransformer(factory.create(libraries));

		LibraryRequest request = LibraryRequest.builder()
				.groupId("attache.plugin")
				.artifactId(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "-"))
				.version(version)
				.url(jar.toString())
				.checksum(checksum)
				.build();
		try {
			new URLClassLoaderHelper(own).addToClasspath(libraries.downloadLibrary(request));
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not copy the plugin's jar " + Bootstrap.PLUGIN_JAR, failure);
		} catch (URISyntaxException | NoSuchAlgorithmException failure) {
			throw new IllegalStateException("Could not copy the plugin's jar " + Bootstrap.PLUGIN_JAR, failure);
		}

		Plugin plugin = ServiceLoader.load(Plugin.class, loader).findFirst().orElseThrow(() -> new IllegalStateException(
				"The jar names no plugin in META-INF/services/" + Plugin.class.getName()));
		if (!type.isInstance(plugin)) throw new IllegalStateException(plugin.getClass().getName() + " is no " + type.getName());

		return type.cast(plugin);
	}

	private static InputStream open(URL resource) throws IOException {
		URLConnection connection = resource.openConnection();
		// The plugin's own jar stays open in its class loader; a cached connection would hold a second handle.
		connection.setUseCaches(false);

		return connection.getInputStream();
	}
}
