package me.whereareiam.attache.common.nested;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.NestedPlugin;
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
import java.util.function.Supplier;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NestedJarTest {
	@TempDir Path temporary;

	@Test
	void loadsTheNestedClassesIntoThePluginAndCreatesTheEntry() throws Exception {
		Path plugin = plugin("one", manifest(null));
		try (PluginLoader loader = new PluginLoader(plugin); Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			NestedJar nested = NestedJar.of(loader);
			assertFalse(nested.isDowngrade());
			assertEquals("lib", nested.getLibraries());

			Supplier<?> entry = nested.load(libraries, loader, "My Plugin", "1.0", Supplier.class);

			assertEquals("entry", entry.get());
			assertEquals(loader, entry.getClass().getClassLoader(), "The entry comes from the plugin's class loader");
			assertTrue(Files.exists(libraries.getSaveDirectory().resolve("attache/nested/my-plugin/1.0/my-plugin-1.0.jar")));
		}
	}

	@Test
	void replacesTheCopyOfANestedJarThatChangedUnderTheSameVersion() throws Exception {
		Path saved = temporary.resolve("libraries");
		try (PluginLoader loader = new PluginLoader(plugin("first", manifest(null)));
		     Manager libraries = new Manager(saved, loader)) {
			NestedJar.of(loader).load(libraries, loader, "plugin", "1.0", Supplier.class);
		}

		Path second = plugin("second", manifest(null));
		try (PluginLoader loader = new PluginLoader(second); Manager libraries = new Manager(saved, loader)) {
			NestedJar.of(loader).load(libraries, loader, "plugin", "1.0", Supplier.class);

			assertEquals("second", marker(libraries.getSaveDirectory().resolve("attache/nested/plugin/1.0/plugin-1.0.jar")));
		}
	}

	@Test
	void readsTheFolderOfThePluginsLibraries() throws Exception {
		Manifest manifest = manifest(null);
		manifest.getMainAttributes().putValue(NestedPlugin.LIBRARIES, ".libraries");
		try (PluginLoader loader = new PluginLoader(plugin("one", manifest))) {
			assertEquals(".libraries", NestedJar.of(loader).getLibraries());
		}
	}

	@Test
	void refusesAPluginWithoutANestedJar() throws Exception {
		Path empty = temporary.resolve("empty.jar");
		try (JarOutputStream ignored = new JarOutputStream(Files.newOutputStream(empty))) {
			// A plugin jar without nested classes.
		}
		try (PluginLoader loader = new PluginLoader(empty)) {
			IllegalStateException failure = assertThrows(IllegalStateException.class, () -> NestedJar.of(loader));
			assertTrue(failure.getMessage().contains(NestedPlugin.PATH), failure.getMessage());
		}
	}

	@Test
	void refusesAnEntryOfAnotherContract() throws Exception {
		try (PluginLoader loader = new PluginLoader(plugin("one", manifest(null)));
		     Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			IllegalStateException failure = assertThrows(IllegalStateException.class,
					() -> NestedJar.of(loader).load(libraries, loader, "plugin", "1.0", Runnable.class));
			assertTrue(failure.getMessage().contains(Runnable.class.getName()), failure.getMessage());
		}
	}

	@Test
	void refusesToDowngradeWithoutTheDowngradeTransformer() throws Exception {
		try (PluginLoader loader = new PluginLoader(plugin("one", manifest("true")));
		     Manager libraries = new Manager(temporary.resolve("libraries"), loader)) {
			NestedJar nested = NestedJar.of(loader);
			assertTrue(nested.isDowngrade());

			IllegalStateException failure = assertThrows(IllegalStateException.class,
					() -> nested.load(libraries, loader, "plugin", "1.0", Supplier.class));
			assertTrue(failure.getMessage().contains("DowngradeTransformer"), failure.getMessage());
		}
	}

	/**
	 * The entry the nested jar carries and names as a service of {@link Supplier}; the plugin's class loader sees no
	 * test classes, so it loads it from there.
	 */
	public static final class Entry implements Supplier<String> {
		@Override
		public String get() {
			return "entry";
		}
	}

	private static Manifest manifest(String downgrade) {
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		if (downgrade != null) manifest.getMainAttributes().putValue(NestedPlugin.DOWNGRADE, downgrade);

		return manifest;
	}

	private Path plugin(String marker, Manifest manifest) throws IOException {
		Manifest written = new Manifest(manifest);
		written.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");

		ByteArrayOutputStream nested = new ByteArrayOutputStream();
		try (JarOutputStream jar = new JarOutputStream(nested, written)) {
			String name = Entry.class.getName().replace('.', '/') + ".class";
			jar.putNextEntry(new JarEntry(name));
			try (InputStream in = Entry.class.getClassLoader().getResourceAsStream(name)) {
				in.transferTo(jar);
			}
			jar.closeEntry();
			jar.putNextEntry(new JarEntry("META-INF/services/" + Supplier.class.getName()));
			jar.write(Entry.class.getName().getBytes());
			jar.closeEntry();
			jar.putNextEntry(new JarEntry("marker.txt"));
			jar.write(marker.getBytes());
			jar.closeEntry();
		}

		Path plugin = temporary.resolve("plugin-" + marker + ".jar");
		try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(plugin))) {
			jar.putNextEntry(new JarEntry(NestedPlugin.PATH));
			jar.write(nested.toByteArray());
			jar.closeEntry();
		}

		return plugin;
	}

	private static String marker(Path jar) throws IOException {
		try (JarFile file = new JarFile(jar.toFile());
		     InputStream in = file.getInputStream(file.getJarEntry("marker.txt"))) {
			return new String(in.readAllBytes());
		}
	}

	/**
	 * A plugin's class loader over its jar alone, to which the library manager adds jars.
	 */
	private static final class PluginLoader extends URLClassLoader {
		private PluginLoader(Path jar) {
			super(new URL[]{url(jar)}, ClassLoader.getPlatformClassLoader());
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
