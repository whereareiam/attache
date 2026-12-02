package me.whereareiam.attache.platform.neoforge;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The libraries the game itself runs on, which NeoForge puts on its launch class path ({@code legacyClassPath}): a
 * client's ICU4J, Guava, Gson and the rest. A mod's declared library the game already has is never loaded a second
 * time, since two modules of one package stop the game from starting; the game's own version is used.
 * <p>
 * A library is known by its group and artifact, read from where its jar lies: a Maven layout below the game's
 * library folder ({@code libraries/com/ibm/icu/icu4j/73.2/icu4j-73.2.jar}) or Gradle's cache in a development run
 * ({@code files-2.1/com.ibm.icu/icu4j/73.2/<hash>/icu4j-73.2.jar}).
 */
final class GameLibraries {
	private static final String GRADLE_CACHE = "files-2.1";

	private final Set<String> artifacts;

	private GameLibraries(@NotNull Set<String> artifacts) {
		this.artifacts = Set.copyOf(artifacts);
	}

	/** The game's libraries of this launch, from the system properties NeoForge's launcher reads. */
	@NotNull
	static GameLibraries ofLaunch() {
		String libraryDirectory = System.getProperty("libraryDirectory");
		return of(launchClassPath(), libraryDirectory == null ? null : Path.of(libraryDirectory).toAbsolutePath().normalize());
	}

	@NotNull
	static GameLibraries of(@NotNull Collection<Path> classPath, @Nullable Path libraryDirectory) {
		Set<String> artifacts = new LinkedHashSet<>();
		for (Path entry : classPath) {
			String key = artifactOf(entry.toAbsolutePath().normalize(), libraryDirectory);
			if (key != null) artifacts.add(key);
		}

		return new GameLibraries(artifacts);
	}

	/** Whether the game ships the library {@code group:artifact}, at any version. */
	boolean contains(@NotNull String group, @NotNull String artifact) {
		return artifacts.contains(group + ':' + artifact);
	}

	@Nullable
	private static String artifactOf(@NotNull Path jar, @Nullable Path libraryDirectory) {
		List<String> parts = new ArrayList<>();
		jar.forEach(part -> parts.add(part.toString()));

		int cache = parts.lastIndexOf(GRADLE_CACHE);
		if (cache >= 0 && parts.size() - cache == 6) return parts.get(cache + 1) + ':' + parts.get(cache + 2);

		if (libraryDirectory != null && jar.startsWith(libraryDirectory)) {
			Path relative = libraryDirectory.relativize(jar);
			int count = relative.getNameCount();
			if (count < 4) return null;

			String artifact = relative.getName(count - 3).toString();
			String group = relative.subpath(0, count - 3).toString().replace(relative.getFileSystem().getSeparator(), ".");
			return group + ':' + artifact;
		}

		return null;
	}

	@NotNull
	private static List<Path> launchClassPath() {
		String file = System.getProperty("legacyClassPath.file");
		if (file != null) {
			try {
				return Files.readAllLines(Path.of(file)).stream().filter(line -> !line.isBlank()).map(Path::of).toList();
			} catch (IOException e) {
				throw new UncheckedIOException("Failed to read the game's class path from " + file, e);
			}
		}

		String classPath = System.getProperty("legacyClassPath", "");
		if (classPath.isBlank()) return List.of();

		return Arrays.stream(classPath.split(File.pathSeparator)).map(Path::of).toList();
	}
}
