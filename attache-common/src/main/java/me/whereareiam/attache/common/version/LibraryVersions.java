package me.whereareiam.attache.common.version;

import me.whereareiam.attache.common.logging.Logger;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.resolution.DependencyResolver;
import me.whereareiam.attache.resolution.model.DeclaredDependency;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Settles one version of every library that loads together, where parts of an application that were built apart list
 * different ones. The newest version of a library loads, and the libraries released together with it load at that
 * version too, since a project's parts only fit each other at one version.
 */
public final class LibraryVersions {
	private final @NotNull Supplier<DependencyResolver> resolver;
	private final @NotNull Function<LibraryRequest, Collection<String>> repositories;
	private final @NotNull Logger logger;

	private final Map<String, Optional<List<DeclaredDependency>>> records = new HashMap<>();
	private final Set<String> staying = new HashSet<>();

	/**
	 * @param resolver     gives the resolver, asked only once libraries disagree on a version
	 * @param repositories gives the repositories of a library, in the order they are asked
	 * @param logger       told which versions were chosen, and where a library could not follow
	 */
	public LibraryVersions(
			@NotNull Supplier<DependencyResolver> resolver,
			@NotNull Function<LibraryRequest, Collection<String>> repositories,
			@NotNull Logger logger
	) {
		this.resolver = resolver;
		this.repositories = repositories;
		this.logger = logger;
	}

	/**
	 * Chooses the version of every library, in the repositories' version order.
	 *
	 * @param libraries the libraries to load together, one artifact possibly at several versions
	 * @return the same libraries at one version each, with what a raised library needs that no one listed; the given
	 * list itself when no two versions of one library are in it
	 */
	public @NotNull List<LibraryRequest> settle(@NotNull List<LibraryRequest> libraries) {
		if (versionsOf(libraries).values().stream().allMatch(found -> found.size() == 1)) return libraries;

		List<LibraryRequest> requests = new ArrayList<>();
		libraries.forEach(library -> requests.add(LibraryHelper.normalize(library).toBuilder()
				.version(LibraryHelper.replaceWithDots(library.getVersion())).build()));
		Map<String, Set<String>> requested = versionsOf(requests);

		// A raised library may name a newer version of another one, which can raise that one's family in turn.
		try {
			for (List<LibraryRequest> raised = raised(requests); !raised.isEmpty(); raised = raised(requests))
				requests.addAll(raised);
		} catch (IllegalStateException failure) {
			logger.warn("Could not find out which libraries were released together, so the newest version of each loads"
					+ " and some may not fit each other", failure);
		}

		Map<String, String> newest = newestOf(requests);
		logChoices(requested, newest);

		return requests.stream()
				.filter(library -> newest.get(LibraryHelper.artifactKey(library)).equals(library.getVersion()))
				.toList();
	}

	/**
	 * Requests the parts of a family that stay behind its newest part at that part's version, with their dependencies.
	 */
	private @NotNull List<LibraryRequest> raised(@NotNull List<LibraryRequest> requests) {
		Map<String, String> newest = newestOf(requests);
		Comparator<String> order = order();

		List<LibraryRequest> raised = new ArrayList<>();
		for (Set<String> family : familiesOf(requests)) {
			String target = family.stream().map(newest::get).max(order).orElseThrow();
			for (LibraryRequest library : requests) {
				String key = LibraryHelper.artifactKey(library);
				if (!family.contains(key) || !library.getVersion().equals(newest.get(key))) continue;
				if (order.compare(library.getVersion(), target) >= 0) continue;

				for (LibraryRequest request : raise(library, target, newest))
					if (raised.stream().noneMatch(other -> loadsAlike(other, request))) raised.add(request);
			}
		}

		return raised;
	}

	private @NotNull List<Set<String>> familiesOf(@NotNull List<LibraryRequest> requests) {
		Set<String> disputed = versionsOf(requests).values().stream()
				.filter(found -> found.size() > 1)
				.flatMap(Set::stream)
				.collect(Collectors.toSet());

		return new LibraryFamilies(this::declaredDependencies).among(requests, disputed);
	}

	private @NotNull List<LibraryRequest> raise(@NotNull LibraryRequest library, @NotNull String version, @NotNull Map<String, String> newest) {
		// An address or a checksum belongs to the version it was written for.
		if (library.hasChecksum() || !library.getUrls().isEmpty()) return stays(library, version, "it is pinned to one jar");

		LibraryRequest raised = library.toBuilder().version(version).build();
		Optional<List<DeclaredDependency>> needed = declaredDependencies(raised);
		if (needed.isEmpty()) return stays(library, version, "no repository holds that version");

		List<LibraryRequest> requests = new ArrayList<>(List.of(raised));
		if (library.isResolveTransitiveDependencies()) return requests;

		Set<String> leftOut = leftOut(library, newest.keySet());
		for (DeclaredDependency dependency : needed.get()) {
			String key = LibraryHelper.artifactKey(dependency);
			String listed = newest.get(key);
			if (leftOut.contains(key) || listed != null && order().compare(listed, dependency.getVersion()) >= 0) continue;

			requests.add(raised.toBuilder()
					.groupId(dependency.getGroupId())
					.artifactId(dependency.getArtifactId())
					.version(dependency.getVersion())
					.classifier(dependency.getClassifier())
					.build());
		}

		return requests;
	}

	/**
	 * Names what a library was listed without on purpose: what it excludes, and what its listed version already needed
	 * without anyone listing it.
	 */
	private @NotNull Set<String> leftOut(@NotNull LibraryRequest library, @NotNull Set<String> listed) {
		Set<String> leftOut = new HashSet<>();
		declaredDependencies(library).orElse(List.of()).forEach(dependency -> leftOut.add(LibraryHelper.artifactKey(dependency)));
		leftOut.removeAll(listed);
		library.getExcludedTransitiveDependencies().forEach(excluded ->
				leftOut.add(LibraryHelper.artifactKey(excluded.getGroupId(), excluded.getArtifactId(), null)));

		return leftOut;
	}

	private static boolean loadsAlike(@NotNull LibraryRequest one, @NotNull LibraryRequest other) {
		return one.toString().equals(other.toString())
				&& one.isIsolated() == other.isIsolated()
				&& Objects.equals(one.getLoader(), other.getLoader())
				&& List.copyOf(one.getRelocations()).equals(List.copyOf(other.getRelocations()));
	}

	private @NotNull List<LibraryRequest> stays(@NotNull LibraryRequest library, @NotNull String version, @NotNull String reason) {
		if (staying.add(library.toString()))
			logger.warn("Library " + library + " was released together with libraries that load at " + version + ", but "
					+ reason + ", so it may not fit them");

		return List.of();
	}

	private @NotNull Optional<List<DeclaredDependency>> declaredDependencies(@NotNull LibraryRequest library) {
		Optional<List<DeclaredDependency>> known = records.get(library.toString());
		if (known != null) return known;

		// A library that is only ever loaded from its own address has no repository to ask.
		Collection<String> asked = repositories.apply(library);
		Optional<List<DeclaredDependency>> read = asked.isEmpty() ? Optional.empty() : resolver.get().declaredDependencies(library, asked);
		records.put(library.toString(), read);

		return read;
	}

	private void logChoices(@NotNull Map<String, Set<String>> requested, @NotNull Map<String, String> newest) {
		requested.forEach((artifact, found) -> {
			String chosen = newest.get(artifact);
			if (!found.contains(chosen))
				logger.info("Loading " + artifact + " at " + chosen + " instead of " + String.join(", ", found)
						+ ", as the libraries it was released with");
			else if (found.size() > 1)
				logger.info("Loading " + artifact + " at " + chosen + ", the newest of " + String.join(", ", found));
		});
	}

	private @NotNull Map<String, String> newestOf(@NotNull Collection<LibraryRequest> libraries) {
		Comparator<String> order = order();
		Map<String, String> newest = new LinkedHashMap<>();
		versionsOf(libraries).forEach((artifact, found) -> newest.put(artifact, found.stream().max(order).orElseThrow()));

		return newest;
	}

	private @NotNull Comparator<String> order() {
		return resolver.get().versionOrder();
	}

	private static @NotNull Map<String, Set<String>> versionsOf(@NotNull Collection<LibraryRequest> libraries) {
		Map<String, Set<String>> versions = new LinkedHashMap<>();
		for (LibraryRequest library : libraries)
			versions.computeIfAbsent(LibraryHelper.artifactKey(library), unused -> new LinkedHashSet<>())
					.add(LibraryHelper.replaceWithDots(library.getVersion()));

		return versions;
	}
}
