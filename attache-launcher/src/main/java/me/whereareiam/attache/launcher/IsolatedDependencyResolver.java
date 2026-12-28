package me.whereareiam.attache.launcher;

import me.whereareiam.attache.LibraryManager;
import me.whereareiam.attache.resolution.model.DeclaredDependency;
import me.whereareiam.attache.resolution.model.ResolvedArtifact;
import me.whereareiam.attache.resolution.model.ResolvedDependency;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.resolution.DependencyResolver;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

/**
 * Boots Attache's optional resolver artifact and translates its typed results into library loads.
 * Maven implementation details and repository/cache policies belong in attache-resolver.
 */
final class IsolatedDependencyResolver implements DependencyResolver {
	private final LibraryManager libraryManager;
	private final ResolverClassLoader classLoader = new ResolverClassLoader();
	private final DependencyResolver resolver;

	/**
	 * Downloads the matching, checksum-pinned resolver and loads it in an isolated class loader.
	 *
	 * @param libraryManager owner of download and relocation caches
	 * @param saveDirectory local Maven repository used by the resolver
	 */
	IsolatedDependencyResolver(@NotNull LibraryManager libraryManager, @NotNull Path saveDirectory) {
		this.libraryManager = libraryManager;
		try {
			resolver = createResolver(saveDirectory);
		} catch (Exception | LinkageError failure) {
			classLoader.closeAfterFailure(failure);
			throw new IllegalStateException("Could not initialize Attache's dependency resolver", failure);
		}
	}

	private @NotNull DependencyResolver createResolver(@NotNull Path saveDirectory) throws Exception {
		String apiPackage = DependencyResolver.class.getPackageName();
		String apiRoot = apiPackage.substring(0, apiPackage.lastIndexOf('.'));
		LibraryRequest request = resolverRequest(apiRoot);

		classLoader.addPath(libraryManager.downloadLibrary(request));
		Class<? extends DependencyResolver> resolverType = classLoader.loadClass(apiRoot + ".resolver.MavenDependencyResolver")
				.asSubclass(DependencyResolver.class);

		return resolverType.getConstructor(Path.class).newInstance(saveDirectory);
	}

	private @NotNull LibraryRequest resolverRequest(@NotNull String apiRoot) throws IOException {
		Properties metadata = resolverMetadata();
		var builder = LibraryRequest.builder()
				.groupId("me{}whereareiam")
				.artifactId("attache-resolver")
				.version(metadata.getProperty("version"))
				.checksum(HexFormat.of().parseHex(metadata.getProperty("sha256")))
				.mavenLocal(true)
				.fallbackRepository("https://registry.whereareiam.me/maven/packages/");

		String originalRoot = LibraryHelper.replaceWithDots("me{}whereareiam{}attache");
		if (!originalRoot.equals(apiRoot))
			builder.relocation(RelocationRule.builder()
					.pattern(originalRoot)
					.relocatedPattern(apiRoot)
					.build());

		return builder.build();
	}

	private @NotNull Properties resolverMetadata() throws IOException {
		Properties metadata = new Properties();
		try (var input = IsolatedDependencyResolver.class.getResourceAsStream("resolver.properties")) {
			if (input == null) throw new IllegalStateException("Missing packaged resolver metadata");

			metadata.load(input);
		}

		return metadata;
	}

	@Override
	public @NotNull Collection<ResolvedArtifact> resolve(
			@NotNull LibraryRequest library,
			@NotNull Collection<String> repositories
	) {
		return resolver.resolve(library, repositories);
	}

	@Override
	public @NotNull List<ResolvedDependency> resolve(
			@NotNull List<LibraryRequest> libraries,
			@NotNull Collection<String> repositories
	) {
		return resolver.resolve(libraries, repositories);
	}

	@Override
	public @NotNull Optional<List<DeclaredDependency>> declaredDependencies(
			@NotNull LibraryRequest library,
			@NotNull Collection<String> repositories
	) {
		return resolver.declaredDependencies(library, repositories);
	}

	@Override
	public @NotNull Comparator<String> versionOrder() {
		return resolver.versionOrder();
	}

	/**
	 * Releases the resolver's transports before closing its isolated class loader.
	 *
	 * @throws UncheckedIOException when the class loader cannot be closed
	 */
	@Override
	public void close() {
		try (classLoader) {
			resolver.close();
		} catch (IOException failure) {
			throw new UncheckedIOException(failure);
		}
	}
}
