package me.whereareiam.attache.common.version;

import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.resolution.model.DeclaredDependency;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Finds the libraries that are parts of one project, released together at one version. Their published records show it:
 * a part names the other parts it needs at exactly its own version.
 */
@RequiredArgsConstructor
final class LibraryFamilies {
	private final @NotNull Function<LibraryRequest, Optional<List<DeclaredDependency>>> declaredDependencies;

	/**
	 * Groups libraries into families. Only records of libraries at one of the given versions are read, so a start asks
	 * for no more than the disagreement needs.
	 *
	 * @param libraries normalized requests, also of one library at several versions
	 * @param versions the versions the libraries disagree about
	 * @return the families of two libraries and more, each as the keys of its artifacts
	 */
	@NotNull List<Set<String>> among(@NotNull Collection<LibraryRequest> libraries, @NotNull Set<String> versions) {
		Set<String> listed = new LinkedHashSet<>();
		libraries.forEach(library -> listed.add(LibraryHelper.artifactKey(library)));

		Map<String, Set<String>> related = new LinkedHashMap<>();
		for (LibraryRequest library : libraries) {
			if (!versions.contains(library.getVersion())) continue;

			String key = LibraryHelper.artifactKey(library);
			for (DeclaredDependency dependency : declaredDependencies.apply(library).orElse(List.of())) {
				String other = LibraryHelper.artifactKey(dependency);
				if (!dependency.getVersion().equals(library.getVersion()) || !listed.contains(other)) continue;

				related.computeIfAbsent(key, unused -> new LinkedHashSet<>()).add(other);
				related.computeIfAbsent(other, unused -> new LinkedHashSet<>()).add(key);
			}
		}

		return connected(related);
	}

	private static @NotNull List<Set<String>> connected(@NotNull Map<String, Set<String>> related) {
		List<Set<String>> families = new ArrayList<>();
		Set<String> placed = new LinkedHashSet<>();
		for (String start : related.keySet()) {
			if (placed.contains(start)) continue;

			Set<String> family = new LinkedHashSet<>();
			Deque<String> open = new ArrayDeque<>(List.of(start));
			while (!open.isEmpty()) {
				String key = open.poll();
				if (family.add(key)) open.addAll(related.get(key));
			}

			placed.addAll(family);
			families.add(family);
		}

		return families;
	}
}
