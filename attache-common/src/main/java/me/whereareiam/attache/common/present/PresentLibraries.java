package me.whereareiam.attache.common.present;

import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.common.logging.Logger;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.LibraryRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Finds the libraries an application's class loader, its parents or the class path already provide.
 */
@RequiredArgsConstructor
public final class PresentLibraries {
	private final Supplier<ClassLoader> classLoader;
	private final Logger logger;

	/**
	 * Finds a copy of a library that serves in place of a downloaded one, at whatever version its Maven records name.
	 * Where the library has relocations, the copy serves only if they rename nothing in it. A copy whose jar cannot be
	 * read does not serve then.
	 *
	 * @param request the library to look for
	 * @return where the copy was found, or null if the library is to be loaded
	 */
	@Nullable
	public String findUsable(@NotNull LibraryRequest request) {
		if (!request.isSkipIfPresent()) return null;

		Copy copy = findCopy(request);
		if (copy == null) return null;
		if (request.hasRelocations() && isRenamed(request, copy)) return null;

		return copy.description();
	}

	private boolean isRenamed(@NotNull LibraryRequest request, @NotNull Copy copy) {
		try {
			Path jar = copy.jar();
			if (jar == null) {
				logger.debug("Loading " + request + " despite " + copy.description() + ": the copy is no jar file to check for relocated packages");
				return true;
			}

			return new RenamedPackages(request.getRelocations()).occurIn(jar);
		} catch (IOException | URISyntaxException e) {
			logger.warn("Loading " + request + " despite " + copy.description() + ": the copy could not be checked for relocated packages", e);
			return true;
		}
	}

	@Nullable
	private Copy findCopy(@NotNull LibraryRequest request) {
		Copy recorded = findMavenMetadata(request);
		return recorded == null ? findJar(request) : recorded;
	}

	@Nullable
	private Copy findMavenMetadata(@NotNull LibraryRequest request) {
		String groupId = LibraryHelper.replaceWithDots(request.getGroupId());
		String artifactId = LibraryHelper.replaceWithDots(request.getArtifactId());
		String resource = "META-INF/maven/" + groupId + "/" + artifactId + "/pom.properties";
		URL found = findResource(resource);

		return found == null ? null : new Copy("maven metadata present: " + resource, () -> jarHolding(found));
	}

	@Nullable
	private URL findResource(@NotNull String resource) {
		for (ClassLoader current = classLoader.get(); current != null; current = current.getParent()) {
			URL found = current.getResource(resource);
			if (found != null) return found;
		}

		return ClassLoader.getSystemResource(resource);
	}

	@Nullable
	private static Path jarHolding(@NotNull URL resource) throws IOException, URISyntaxException {
		if (!(resource.openConnection() instanceof JarURLConnection connection)) return null;

		return fileOf(connection.getJarFileURL());
	}

	@Nullable
	private static Path fileOf(@NotNull URL url) throws URISyntaxException {
		return "file".equals(url.getProtocol()) ? Path.of(url.toURI()) : null;
	}

	@Nullable
	private Copy findJar(@NotNull LibraryRequest request) {
		String fileName = expectedJarName(request);
		if (fileName == null) return null;

		for (ClassLoader current = classLoader.get(); current != null; current = current.getParent()) {
			URL found = matchingUrl(urlsOf(current), fileName);
			if (found != null) return new Copy("classpath jar present: " + found.getPath(), () -> fileOf(found));
		}

		return findClassPathEntry(fileName);
	}

	@Nullable
	private static Copy findClassPathEntry(@NotNull String fileName) {
		String classPath = System.getProperty("java.class.path");
		if (classPath == null || classPath.isBlank()) return null;

		for (String entry : classPath.split(File.pathSeparator)) {
			if (entry.endsWith(fileName)) return new Copy("classpath jar present: " + entry, () -> Path.of(entry));
		}

		return null;
	}

	@Nullable
	private static String expectedJarName(@NotNull LibraryRequest request) {
		String artifactId = LibraryHelper.replaceWithDots(request.getArtifactId());
		String version = LibraryHelper.replaceWithDots(request.getVersion());
		if (artifactId.isBlank() || version.isBlank()) return null;

		String name = artifactId + '-' + version;
		return (request.hasClassifier() ? name + '-' + request.getClassifier() : name) + ".jar";
	}

	@Nullable
	private static URL matchingUrl(@Nullable URL[] urls, @NotNull String fileName) {
		if (urls == null) return null;

		for (URL url : urls) {
			if (url != null && url.getPath().endsWith(fileName)) return url;
		}

		return null;
	}

	@Nullable
	private static URL[] urlsOf(@NotNull ClassLoader classLoader) {
		if (classLoader instanceof URLClassLoader urlClassLoader) return urlClassLoader.getURLs();

		try {
			Method method = classLoader.getClass().getMethod("getURLs");
			return (URL[]) method.invoke(classLoader);
		} catch (ReflectiveOperationException | ClassCastException ignored) {
			return null;
		}
	}

	private record Copy(@NotNull String description, @NotNull JarLocation location) {
		@Nullable
		private Path jar() throws IOException, URISyntaxException {
			return location.find();
		}
	}

	private interface JarLocation {
		@Nullable
		Path find() throws IOException, URISyntaxException;
	}
}
