package me.whereareiam.attache.platform.neoforge;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import me.whereareiam.attache.platform.neoforge.model.CarriedLibrary;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The game library that nests Attache's libraries the way a mod nests its own (NeoForge's jar-in-jar), so that NeoForge
 * picks one version of every library across the mods' nested jars and Attache's: a folder whose manifest makes it a
 * game library and whose {@code META-INF/jarjar} holds the libraries, linked to their downloaded jars, and their
 * {@code metadata.json}. Each library asks for its version or newer.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class LibraryCarrier {
	private static final String MANIFEST = """
			Manifest-Version: 1.0
			FMLModType: GAMELIBRARY
			Automatic-Module-Name: me.whereareiam.attache.libraries
			""";

	/** Writes the carrier of the libraries to the folder, replacing what it held, and returns the folder. */
	@NotNull
	static Path write(@NotNull Path folder, @NotNull List<CarriedLibrary> libraries) {
		try {
			clear(folder);
			Path jarjar = Files.createDirectories(folder.resolve("META-INF/jarjar"));
			Files.writeString(folder.resolve("META-INF/MANIFEST.MF"), MANIFEST);
			for (CarriedLibrary library : libraries) Files.createLink(jarjar.resolve(library.carriedName()), library.getJar());
			Files.writeString(jarjar.resolve("metadata.json"), metadata(libraries));
			return folder;
		} catch (IOException e) {
			throw new UncheckedIOException("Failed to write the carrier of Attache's libraries to " + folder, e);
		}
	}

	@NotNull
	static String metadata(@NotNull List<CarriedLibrary> libraries) {
		return libraries.stream().map(LibraryCarrier::entry).collect(Collectors.joining(",\n", "{\"jars\": [\n", "\n]}\n"));
	}

	@NotNull
	private static String entry(@NotNull CarriedLibrary library) {
		String identifier = "{\"group\": " + quote(library.getGroup()) + ", \"artifact\": " + quote(library.getArtifact()) + "}";
		String version = "{\"range\": " + quote('[' + library.getVersion() + ",)")
				+ ", \"artifactVersion\": " + quote(library.getVersion()) + "}";
		String path = quote("META-INF/jarjar/" + library.carriedName());

		return "{\"identifier\": " + identifier + ", \"version\": " + version + ", \"path\": " + path + ", \"isObfuscated\": false}";
	}

	@NotNull
	private static String quote(@NotNull String value) {
		return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}

	private static void clear(@NotNull Path folder) throws IOException {
		if (!Files.exists(folder)) return;

		try (Stream<Path> paths = Files.walk(folder)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
		}
	}

}
