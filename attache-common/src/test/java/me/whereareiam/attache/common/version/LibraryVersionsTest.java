package me.whereareiam.attache.common.version;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.common.logging.Logger;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.resolution.DependencyResolver;
import me.whereareiam.attache.resolution.model.DeclaredDependency;
import me.whereareiam.attache.resolution.model.ResolvedArtifact;
import me.whereareiam.attache.type.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class LibraryVersionsTest {
	private final Records records = new Records();
	private final List<String> warnings = new ArrayList<>();
	private final LibraryVersions versions = new LibraryVersions(() -> records, library -> List.of("https://example.invalid/"), logger());

	@Test
	void raisesThePartsReleasedWithTheNewestOne() {
		records.publish("common:1", "api:1").publish("comment:1", "common:1", "yaml:5");
		records.publish("common:2", "api:2").publish("comment:2", "common:2", "yaml:5").publish("api:1").publish("api:2").publish("yaml:5");

		assertEquals(List.of("api:2", "comment:2", "common:2", "yaml:5"),
				settle("api:1", "common:1", "comment:1", "yaml:5", "api:2", "common:2"));
		assertTrue(warnings.isEmpty());
	}

	@Test
	void raisesAPartWhoseFamilyIsReachedOnlyThroughAnotherPart() {
		records.publish("api:1").publish("middle:1", "api:1").publish("outer:1", "middle:1");
		records.publish("api:2").publish("middle:2", "api:2").publish("outer:2", "middle:2");

		assertEquals(List.of("api:2", "middle:2", "outer:2"), settle("api:1", "middle:1", "outer:1", "api:2"));
	}

	@Test
	void leavesALibraryOfAnotherProjectAtItsVersion() {
		records.publish("common:1").publish("common:2").publish("user:7", "common:1").publish("user:8", "common:2");

		assertEquals(List.of("common:2", "user:7"), settle("common:1", "user:7", "common:2"));
	}

	@Test
	void addsWhatARaisedLibraryNewlyNeedsButNotWhatWasLeftOut() {
		records.publish("api:1").publish("api:2").publish("part:1", "api:1", "provided:3").publish("part:2", "api:2", "provided:3", "fresh:4");

		assertEquals(List.of("api:2", "fresh:4", "part:2"), settle("api:1", "part:1", "api:2"));
	}

	@Test
	void raisesTheFamilyOfALibraryThatARaisedOneNeedsNewer() {
		records.publish("api:1").publish("api:2").publish("part:1", "api:1").publish("part:2", "api:2", "tool:6");
		records.publish("tool:5").publish("tool:6").publish("tool-extra:5", "tool:5").publish("tool-extra:6", "tool:6");

		assertEquals(List.of("api:2", "part:2", "tool-extra:6", "tool:6"), settle("api:1", "part:1", "tool:5", "tool-extra:5", "api:2"));
	}

	@Test
	void keepsALibraryNeverPublishedAtTheNewerVersionAndSaysSo() {
		records.publish("api:1").publish("api:2").publish("gone:1", "api:1");

		assertEquals(List.of("api:2", "gone:1"), settle("api:1", "gone:1", "api:2"));
		assertEquals(1, warnings.size());
		assertTrue(warnings.get(0).contains("test:gone:1"), warnings.get(0));
	}

	@Test
	void keepsALibraryPinnedToOneJar() {
		records.publish("api:1").publish("api:2").publish("part:1", "api:1").publish("part:2", "api:2");
		LibraryRequest pinned = library("part:1").toBuilder().url("https://example.invalid/part.jar").build();

		assertEquals(List.of(pinned, library("api:2")), versions.settle(List.of(library("api:1"), pinned, library("api:2"))));
		assertEquals(1, warnings.size());
	}

	@Test
	void raisesEveryWayALibraryLoads() {
		records.publish("api:1").publish("api:2").publish("part:1", "api:1").publish("part:2", "api:2");
		LibraryRequest relocated = library("part:1").toBuilder()
				.relocation(RelocationRule.builder().pattern("part").relocatedPattern("own.part").build()).build();

		List<LibraryRequest> settled = versions.settle(List.of(library("api:1"), library("part:1"), relocated, library("api:2")));

		assertEquals(List.of(library("api:2"), library("part:2"), relocated.toBuilder().version("2").build()), settled);
	}

	@Test
	void loadsTheNewestOfEachWhenTheRepositoriesDoNotAnswer() {
		records.reachable = false;

		assertEquals(List.of("api:2", "part:1"), settle("api:1", "part:1", "api:2"));
		assertEquals(1, warnings.size());
	}

	@Test
	void asksNothingWhileLibrariesAgree() {
		records.reachable = false;
		List<LibraryRequest> libraries = List.of(library("api:1"), library("part:1"));

		assertSame(libraries, versions.settle(libraries));
	}

	private List<String> settle(String... libraries) {
		return versions.settle(Arrays.stream(libraries).map(LibraryVersionsTest::library).toList()).stream()
				.map(library -> library.getArtifactId() + ':' + library.getVersion())
				.sorted().toList();
	}

	private static LibraryRequest library(String coordinates) {
		String[] parts = coordinates.split(":");
		return LibraryRequest.builder().groupId("test").artifactId(parts[0]).version(parts[1]).build();
	}

	private Logger logger() {
		return new Logger(new LoggingHelper() {
			@Override public void log(@NotNull Level level, @NotNull String message) {
				if (level == Level.WARN) warnings.add(message);
			}

			@Override public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable failure) { log(level, message); }
		});
	}

	/**
	 * Published records by coordinates; what is not in it no repository holds.
	 */
	private static final class Records implements DependencyResolver {
		private final Map<String, List<DeclaredDependency>> published = new HashMap<>();
		private boolean reachable = true;

		Records publish(String coordinates, String... dependencies) {
			published.put("test:" + coordinates, Arrays.stream(dependencies).map(dependency -> dependency.split(":"))
					.map(parts -> DeclaredDependency.builder().groupId("test").artifactId(parts[0]).version(parts[1]).build())
					.toList());
			return this;
		}

		@Override
		public @NotNull Optional<List<DeclaredDependency>> declaredDependencies(@NotNull LibraryRequest library, @NotNull Collection<String> repositories) {
			if (!reachable) throw new IllegalStateException("unreachable");

			return Optional.ofNullable(published.get(library.toString()));
		}

		@Override
		public @NotNull Collection<ResolvedArtifact> resolve(@NotNull LibraryRequest library, @NotNull Collection<String> repositories) {
			throw new AssertionError("no jar is resolved to choose versions");
		}

		@Override public @NotNull Comparator<String> versionOrder() { return Comparator.naturalOrder(); }
		@Override public void close() { }
	}
}
