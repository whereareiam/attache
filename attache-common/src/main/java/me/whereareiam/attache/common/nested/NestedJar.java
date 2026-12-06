package me.whereareiam.attache.common.nested;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.LibraryManager;
import me.whereareiam.attache.NestedPlugin;
import me.whereareiam.attache.common.classloader.URLClassLoaderHelper;
import me.whereareiam.attache.model.LibraryRequest;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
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
import java.util.ServiceLoader;
import java.util.jar.Attributes;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;

/**
 * The classes of a plugin nested in its jar at {@value NestedPlugin#PATH}, which a platform's launcher loads through Attache into
 * the plugin's class loader before it starts them: run through the library transformers like a downloaded library, so
 * a plugin built for a newer Java is downgraded together with its libraries on an older one, and left as built where
 * the running Java loads it.
 * <p>
 * The nested jar names the class that starts the plugin as a service of the platform's entry contract. Its manifest
 * tells whether the jar asks to be downgraded, {@value NestedPlugin#DOWNGRADE}, and the folder of the plugin's
 * libraries, {@value NestedPlugin#LIBRARIES}; Attache's Gradle plugin writes them from {@code attache { launch { ... } }}.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class NestedJar {
	// The identifier of attache-downgrade's transformer.
	private static final String DOWNGRADE_TRANSFORMER = "downgrade";

	private final URL jar;
	/** Whether the plugin's classes and libraries are downgraded where the running Java is older. */
	@Getter
	private final boolean downgrade;
	/** The folder of the plugin's libraries in its data folder. */
	@Getter
	private final @NotNull String libraries;
	private final byte[] checksum;

	/**
	 * Reads the nested jar a plugin carries.
	 *
	 * @param plugin the class loader of the plugin's jar
	 * @return the nested jar
	 * @throws IllegalStateException when the plugin carries none
	 */
	public static @NotNull NestedJar of(@NotNull ClassLoader plugin) {
		URL jar = Objects.requireNonNull(plugin, "plugin").getResource(NestedPlugin.PATH);
		if (jar == null) throw new IllegalStateException("The plugin carries no nested jar at " + NestedPlugin.PATH);

		try {
			byte[] bytes;
			try (InputStream in = open(jar)) {
				bytes = in.readAllBytes();
			}

			Manifest manifest;
			try (JarInputStream nested = new JarInputStream(new ByteArrayInputStream(bytes))) {
				manifest = nested.getManifest();
			}

			Attributes attributes = manifest == null ? new Attributes() : manifest.getMainAttributes();
			byte[] checksum = MessageDigest.getInstance("SHA-256").digest(bytes);

			String libraries = attributes.getValue(NestedPlugin.LIBRARIES);

			return new NestedJar(
					jar,
					Boolean.parseBoolean(attributes.getValue(NestedPlugin.DOWNGRADE)),
					libraries == null || libraries.isBlank() ? "lib" : libraries.trim(),
					checksum
			);
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not read the nested jar " + NestedPlugin.PATH, failure);
		} catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException(failure);
		}
	}

	/**
	 * Loads the nested jar into the plugin's own class loader and creates its entry. The library manager copies it and
	 * runs it through its transformers; the jar then joins the plugin's class loader itself, not where a platform keeps
	 * libraries, such as Paper's library loader, since its classes are the plugin's and call the launcher and Attache,
	 * which libraries do not see. A jar that asks to be downgraded needs the {@code downgrade} transformer of
	 * {@code attache-downgrade} registered first, which the platform's launcher does, so the libraries the entry loads
	 * later are downgraded alike.
	 *
	 * @param libraries the plugin's library manager, which copies and transforms the nested jar
	 * @param plugin    the plugin's class loader
	 * @param name      the plugin's name, which names the copy in the library folder
	 * @param version   the plugin's version
	 * @param type      the contract of the platform's entries, of which the nested jar names its class as a service
	 * @return the entry, created with its constructor without arguments
	 * @throws IllegalStateException when the nested jar names no entry of that contract
	 */
	public <E> @NotNull E load(
			@NotNull LibraryManager libraries,
			@NotNull ClassLoader plugin,
			@NotNull String name,
			@NotNull String version,
			@NotNull Class<E> type
	) {
		if (downgrade && !libraries.hasLibraryTransformer(DOWNGRADE_TRANSFORMER))
			throw new IllegalStateException("The nested jar asks to be downgraded, but no " + DOWNGRADE_TRANSFORMER
					+ " transformer is registered; the plugin ships attache-downgrade and registers its DowngradeTransformer");

		LibraryRequest request = LibraryRequest.builder()
				.groupId("attache.nested")
				.artifactId(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "-"))
				.version(version)
				.url(jar.toString())
				.checksum(checksum)
				.build();
		if (!(plugin instanceof URLClassLoader own))
			throw new IllegalStateException("The plugin's class loader " + plugin.getClass().getName()
					+ " is no URLClassLoader, which the nested classes join");

		try {
			new URLClassLoaderHelper(own).addToClasspath(libraries.downloadLibrary(request));
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not copy the nested jar " + NestedPlugin.PATH, failure);
		} catch (URISyntaxException | NoSuchAlgorithmException failure) {
			throw new IllegalStateException("Could not copy the nested jar " + NestedPlugin.PATH, failure);
		}

		return ServiceLoader.load(type, plugin).findFirst().orElseThrow(() -> new IllegalStateException(
				"The nested jar " + NestedPlugin.PATH + " names no entry in META-INF/services/" + type.getName()));
	}

	private static InputStream open(URL jar) throws IOException {
		URLConnection connection = jar.openConnection();
		// The plugin's own jar stays open in its class loader; a cached connection would hold a second handle.
		connection.setUseCaches(false);

		return connection.getInputStream();
	}
}
