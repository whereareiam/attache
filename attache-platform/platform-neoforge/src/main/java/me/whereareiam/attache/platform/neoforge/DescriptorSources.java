package me.whereareiam.attache.platform.neoforge;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/**
 * Where the mods' Attache descriptors lie when NeoForge looks for mods: the jars in the mods folder, and in a
 * development run the class path's folders and jars, which hold the mods' own classes and resources.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class DescriptorSources {
	private static final String ROOT = "META-INF/attache";

	/** Every jar of the mods folder and every class path entry that holds descriptors. */
	@NotNull
	static List<URL> find(@NotNull Path modsFolder) {
		List<URL> sources = new ArrayList<>();
		if (Files.isDirectory(modsFolder)) {
			try (Stream<Path> files = Files.list(modsFolder)) {
				files.filter(file -> file.toString().endsWith(".jar"))
						.sorted()
						.filter(DescriptorSources::declares)
						.map(DescriptorSources::url)
						.forEach(sources::add);
			} catch (IOException e) {
				throw new UncheckedIOException("Failed to list " + modsFolder, e);
			}
		}

		for (String entry : System.getProperty("java.class.path", "").split(File.pathSeparator)) {
			if (entry.isBlank()) continue;

			Path path = Path.of(entry);
			if (declares(path)) sources.add(url(path));
		}

		return sources;
	}

	private static boolean declares(@NotNull Path path) {
		if (Files.isDirectory(path)) return Files.isDirectory(path.resolve(ROOT));
		if (!Files.isRegularFile(path) || !path.toString().endsWith(".jar")) return false;

		try (ZipFile jar = new ZipFile(path.toFile())) {
			return jar.stream().anyMatch(entry -> entry.getName().startsWith(ROOT + '/'));
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to read " + path, e);
		}
	}

	@NotNull
	private static URL url(@NotNull Path path) {
		try {
			return path.toUri().toURL();
		} catch (MalformedURLException e) {
			throw new IllegalStateException(e);
		}
	}
}
