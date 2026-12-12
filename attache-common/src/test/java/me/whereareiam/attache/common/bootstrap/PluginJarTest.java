package me.whereareiam.attache.common.bootstrap;

import me.whereareiam.attache.LibraryDownloader;
import me.whereareiam.attache.LibraryTransformer;
import me.whereareiam.attache.LibraryTransformerFactory;
import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.bootstrap.Bootstrap;
import me.whereareiam.attache.bootstrap.Plugin;
import me.whereareiam.attache.common.BaseLibraryManager;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.type.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginJarTest {
	@TempDir Path temporary;

	@Test
	void loadsThePluginsJarIntoThePluginAndCreatesThePlugin() throws Exception {
		try (PluginLoader loader = new PluginLoader(jar("one").build());
		     Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			PluginJar jar = PluginJar.of(loader);
			assertEquals("lib", jar.getLibraries());

			SupplierPlugin plugin = jar.load(libraries, loader, "My Plugin", "1.0", SupplierPlugin.class);

			assertEquals("plugin", plugin.get());
			assertEquals(loader, plugin.getClass().getClassLoader(), "The plugin comes from the plugin's class loader");
			assertTrue(Files.exists(libraries.getSaveDirectory().resolve("attache/plugin/my-plugin/1.0/my-plugin-1.0.jar")));
		}
	}

	@Test
	void replacesTheCopyOfAPluginsJarThatChangedUnderTheSameVersion() throws Exception {
		Path saved = temporary.resolve("libraries");
		try (PluginLoader loader = new PluginLoader(jar("first").build()); Manager libraries = new Manager(saved, loader)) {
			PluginJar.of(loader).load(libraries, loader, "plugin", "1.0", SupplierPlugin.class);
		}

		try (PluginLoader loader = new PluginLoader(jar("second").build()); Manager libraries = new Manager(saved, loader)) {
			PluginJar.of(loader).load(libraries, loader, "plugin", "1.0", SupplierPlugin.class);

			assertEquals("second", marker(libraries.getSaveDirectory().resolve("attache/plugin/plugin/1.0/plugin-1.0.jar")));
		}
	}

	@Test
	void readsTheFolderOfThePluginsLibrariesFromTheSettings() throws Exception {
		try (PluginLoader loader = new PluginLoader(jar("one").file(Bootstrap.SETTINGS, Bootstrap.LIBRARIES + "=.libraries\n").build())) {
			assertEquals(".libraries", PluginJar.of(loader).getLibraries());
		}
	}

	@Test
	void registersTheTransformersTheJarShipsBeforeItLoadsThePlugin() throws Exception {
		Path jar = jar("one")
				.file("META-INF/services/" + LibraryTransformerFactory.class.getName(), Marking.class.getName())
				.type(Marking.class)
				.type(Marking.Transformer.class)
				.build();
		try (PluginLoader loader = new PluginLoader(jar); Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			PluginJar.of(loader).load(libraries, loader, "plugin", "1.0", SupplierPlugin.class);

			assertTrue(libraries.hasLibraryTransformer("marking"));
			Path copy = libraries.getSaveDirectory().resolve("attache/plugin/plugin/1.0");
			try (var files = Files.list(copy)) {
				assertTrue(files.anyMatch(file -> file.getFileName().toString().contains("marking")), "The jar was transformed");
			}
		}
	}

	@Test
	void refusesAJarWithoutAPluginsJar() throws Exception {
		Path empty = temporary.resolve("empty.jar");
		try (JarOutputStream ignored = new JarOutputStream(Files.newOutputStream(empty))) {
			// A jar that carries no plugin's jar.
		}
		try (PluginLoader loader = new PluginLoader(empty)) {
			IllegalStateException failure = assertThrows(IllegalStateException.class, () -> PluginJar.of(loader));
			assertTrue(failure.getMessage().contains(Bootstrap.PLUGIN_JAR), failure.getMessage());
		}
	}

	@Test
	void refusesAPluginOfAnotherPlatformsContract() throws Exception {
		try (PluginLoader loader = new PluginLoader(jar("one").build());
		     Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			IllegalStateException failure = assertThrows(IllegalStateException.class,
					() -> PluginJar.of(loader).load(libraries, loader, "plugin", "1.0", OtherPlugin.class));
			assertTrue(failure.getMessage().contains(OtherPlugin.class.getName()), failure.getMessage());
		}
	}

	/** A platform's plugin contract, as {@code BukkitPlugin} is one. */
	public interface SupplierPlugin extends Plugin, Supplier<String> {
	}

	/** Another platform's plugin contract. */
	public interface OtherPlugin extends Plugin {
	}

	/**
	 * The plugin the plugin's jar carries; the plugin's class loader sees no test classes besides the contracts, so it
	 * loads this class from the jar.
	 */
	public static final class Carried implements SupplierPlugin {
		@Override
		public String get() {
			return "plugin";
		}
	}

	/** A transformer the loaded jar ships, which copies a jar unchanged. */
	public static final class Marking implements LibraryTransformerFactory {
		@Override
		public @NotNull LibraryTransformer create(@NotNull LibraryDownloader downloader) {
			return new Transformer();
		}

		public static final class Transformer implements LibraryTransformer {
			@Override
			public @NotNull String getId() {
				return "marking";
			}

			@Override
			public @NotNull String getVersion() {
				return "1";
			}

			@Override
			public @NotNull Path transform(@NotNull LibraryRequest library, @NotNull Path input, @NotNull Path output) throws IOException {
				return Files.copy(input, output, StandardCopyOption.REPLACE_EXISTING);
			}
		}
	}

	private Jar jar(String marker) throws IOException {
		return new Jar(marker);
	}

	private static String marker(Path jar) throws IOException {
		try (JarFile file = new JarFile(jar.toFile()); InputStream in = file.getInputStream(file.getJarEntry("marker.txt"))) {
			return new String(in.readAllBytes());
		}
	}

	private static byte[] classBytes(Class<?> type) throws IOException {
		try (InputStream in = type.getClassLoader().getResourceAsStream(path(type))) {
			return in.readAllBytes();
		}
	}

	private static String path(Class<?> type) {
		return type.getName().replace('.', '/') + ".class";
	}

	/**
	 * The jar a server loads: the plugin's jar with {@link Carried}, the service file naming it, and what a test adds.
	 */
	private final class Jar {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private final JarOutputStream out = new JarOutputStream(bytes);
		private final String marker;

		private Jar(String marker) throws IOException {
			this.marker = marker;

			ByteArrayOutputStream plugin = new ByteArrayOutputStream();
			try (JarOutputStream jar = new JarOutputStream(plugin)) {
				jar.putNextEntry(new JarEntry(path(Carried.class)));
				jar.write(classBytes(Carried.class));
				jar.closeEntry();
				jar.putNextEntry(new JarEntry("marker.txt"));
				jar.write(marker.getBytes());
				jar.closeEntry();
			}

			out.putNextEntry(new JarEntry(Bootstrap.PLUGIN_JAR));
			out.write(plugin.toByteArray());
			out.closeEntry();
			file("META-INF/services/" + Plugin.class.getName(), Carried.class.getName());
		}

		private Jar file(String name, String content) throws IOException {
			out.putNextEntry(new JarEntry(name));
			out.write(content.getBytes());
			out.closeEntry();

			return this;
		}

		private Jar type(Class<?> type) throws IOException {
			out.putNextEntry(new JarEntry(path(type)));
			out.write(classBytes(type));
			out.closeEntry();

			return this;
		}

		private Path build() throws IOException {
			out.close();

			return Files.write(temporary.resolve("loaded-" + marker + ".jar"), bytes.toByteArray());
		}
	}

	/**
	 * A plugin's class loader over the jar the server loaded, to which the library manager adds jars. Attache's own
	 * types and the contracts come from the test's class loader, as a platform's bootstrap shares them with the plugin.
	 */
	private static final class PluginLoader extends URLClassLoader {
		private final ClassLoader shared = PluginJarTest.class.getClassLoader();

		private PluginLoader(Path jar) {
			super(new URL[]{url(jar)}, ClassLoader.getPlatformClassLoader());
		}

		@Override
		protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			if (name.equals(Carried.class.getName()) || name.startsWith(Marking.class.getName())) return super.loadClass(name, resolve);
			if (name.startsWith("me.whereareiam.attache.") || name.startsWith("org.jetbrains.")) return shared.loadClass(name);

			return super.loadClass(name, resolve);
		}

		private void add(Path jar) {
			addURL(url(jar));
		}

		private static URL url(Path jar) {
			try {
				return jar.toUri().toURL();
			} catch (IOException failure) {
				throw new UncheckedIOException(failure);
			}
		}
	}

	private static final class Manager extends BaseLibraryManager {
		private final PluginLoader loader;

		Manager(Path directory, PluginLoader loader) {
			super(new LoggingHelper() {
				@Override public void log(@NotNull Level level, @NotNull String message) { }
				@Override public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) { }
			}, directory, "libraries");
			this.loader = loader;
		}

		@Override
		protected void addToClasspath(@NotNull LibraryRequest library, @NotNull Path path) {
			loader.add(path);
		}
	}
}
