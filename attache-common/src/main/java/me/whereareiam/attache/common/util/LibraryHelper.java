package me.whereareiam.attache.common.util;

import me.whereareiam.attache.model.ExcludedDependency;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.resolution.model.DeclaredDependency;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

import static java.util.Objects.requireNonNull;

/**
 * Helper class for Library business logic.
 * Handles path calculations, transformations, and processing that shouldn't be in the model.
 */
public final class LibraryHelper {
	/**
	 * Normalizes a library by applying transformations like replacing "{}" with "."
	 * and ensuring repositories end with "/".
	 * <p>
	 * This MUST be called before downloading or processing a library.
	 *
	 * @param library the library to normalize
	 * @return a new library with normalized values
	 */
	@NotNull
	public static LibraryRequest normalize(@NotNull LibraryRequest library) {
		requireNonNull(library, "library");

		return library.toBuilder()
				.clearUrls()
				.urls(library.getUrls()) // Keep URLs as-is
				.groupId(replaceWithDots(library.getGroupId()))
				.artifactId(replaceWithDots(library.getArtifactId()))
				.clearExcludedTransitiveDependencies()
				.excludedTransitiveDependencies(library.getExcludedTransitiveDependencies().stream()
						.map(excluded -> new ExcludedDependency(replaceWithDots(excluded.getGroupId()),
								replaceWithDots(excluded.getArtifactId()))).toList())
				.clearRepositories()
				.repositories(normalizeRepositories(library.getRepositories()))
				.clearFallbackRepositories()
				.fallbackRepositories(normalizeRepositories(library.getFallbackRepositories()))
				.clearRelocations()
				.relocations(normalizeRelocations(library.getRelocations()))
				.build();
	}

	/**
	 * Normalizes repository URLs by ensuring they end with "/".
	 *
	 * @param repositories the repositories to normalize
	 * @return normalized repositories
	 */
	@NotNull
	private static Collection<String> normalizeRepositories(@NotNull Collection<String> repositories) {
		return repositories.stream()
				.map(url -> url.endsWith("/") ? url : url + '/')
				.collect(Collectors.toList());
	}

	/**
	 * Normalizes relocations by applying transformations.
	 *
	 * @param relocations the relocations to normalize
	 * @return normalized relocations
	 */
	@NotNull
	private static Collection<RelocationRule> normalizeRelocations(@NotNull Collection<RelocationRule> relocations) {
		return relocations.stream()
				.map(LibraryHelper::normalizeRelocation)
				.collect(Collectors.toList());
	}

	/**
	 * Normalizes single relocation.
	 *
	 * @param relocation the relocation to normalize
	 * @return normalized relocation
	 */
	@NotNull
	private static RelocationRule normalizeRelocation(@NotNull RelocationRule relocation) {
		return relocation.toBuilder()
				.pattern(replaceWithDots(relocation.getPattern()))
				.relocatedPattern(replaceWithDots(relocation.getRelocatedPattern()))
				.clearIncludes()
				.includes(normalizePatterns(relocation.getIncludes()))
				.clearExcludes()
				.excludes(normalizePatterns(relocation.getExcludes()))
				.build();
	}

	/**
	 * Replaces "{}" with "." in the provided string.
	 * <p>
	 * This is used for normalization of library coordinates and relocation patterns
	 * since "{}" is used as a convenience syntax to avoid escaping dots in annotations.
	 *
	 * @param str the string to normalize
	 * @return normalized string
	 */
	@NotNull
	public static String replaceWithDots(@NotNull String str) {
		return str.replace("{}", ".");
	}

	/**
	 * Gets the relative path to this library's relocated jar.
	 *
	 * @param library the library
	 * @return path to relocated artifact or null if it has no relocations
	 */
	@Nullable
	public static String getRelocatedPath(@NotNull LibraryRequest library) {
		requireNonNull(library, "library");

		if (!library.hasRelocations())
			return null;

		return library.getJarPath() + "-relocated-" + Math.abs(library.getRelocations().hashCode()) + ".jar";
	}

	/**
	 * Names the artifact a library is, whatever its version.
	 *
	 * @param library the library, normalized or not
	 * @return a key equal for every version of the artifact
	 */
	@NotNull
	public static String artifactKey(@NotNull LibraryRequest library) {
		return artifactKey(library.getGroupId(), library.getArtifactId(), library.getClassifier());
	}

	/**
	 * Names the artifact a dependency is, whatever its version.
	 *
	 * @param dependency the dependency a library declares
	 * @return the key {@link #artifactKey(LibraryRequest)} gives a library of that artifact
	 */
	@NotNull
	public static String artifactKey(@NotNull DeclaredDependency dependency) {
		return artifactKey(dependency.getGroupId(), dependency.getArtifactId(), dependency.getClassifier());
	}

	/**
	 * Names an artifact by its coordinates without the version.
	 *
	 * @param groupId    the Maven group
	 * @param artifactId the Maven artifact
	 * @param classifier the classifier, or null or empty for none
	 * @return a key equal for every version of the artifact
	 */
	@NotNull
	public static String artifactKey(@NotNull String groupId, @NotNull String artifactId, @Nullable String classifier) {
		return replaceWithDots(groupId) + ':' + replaceWithDots(artifactId) + ':' + (classifier == null ? "" : classifier);
	}

	@NotNull
	private static Collection<String> normalizePatterns(@Nullable Collection<String> patterns) {
		if (patterns == null) return List.of();

		return patterns.stream()
				.map(LibraryHelper::replaceWithDots)
				.collect(Collectors.toSet());
	}
}
