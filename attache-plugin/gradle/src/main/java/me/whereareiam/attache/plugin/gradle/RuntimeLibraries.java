package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.type.RuntimeLibrary;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * What Attache's runtime of this plugin's version downloads for its own work: its {@link RuntimeLibrary} tools and its
 * dependency resolver, which every Attache release publishes with its own version.
 */
public final class RuntimeLibraries {
	private static final String RESOLVER = "me.whereareiam:attache-resolver:";

	private RuntimeLibraries() {
	}

	/**
	 * Resolves them from the project's repositories.
	 *
	 * @param project the project whose application is to find them
	 * @return their jars
	 */
	@NotNull
	public static Collection<ResolvedArtifact> jars(@NotNull Project project) {
		Dependency[] dependencies = Stream.concat(
				Stream.of(RuntimeLibrary.values()).map(library -> library.request().build().toString()),
				Stream.of(RESOLVER + version())
		).map(notation -> jarOnly(project, notation)).toArray(Dependency[]::new);

		return DeclaredLibraries.resolve(project, dependencies).getResolvedArtifacts();
	}

	@NotNull
	private static Dependency jarOnly(@NotNull Project project, @NotNull String notation) {
		ExternalModuleDependency dependency = (ExternalModuleDependency) project.getDependencies().create(notation);
		dependency.setTransitive(false);

		return dependency;
	}

	/**
	 * Returns the version of the Attache this plugin belongs to.
	 */
	@NotNull
	private static String version() {
		Properties attache = new Properties();
		try (InputStream input = RuntimeLibraries.class.getResourceAsStream("attache.properties")) {
			if (input == null) throw new IllegalStateException("Attache's Gradle plugin lacks its attache.properties");

			attache.load(input);
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not read the version of Attache's Gradle plugin", failure);
		}

		return attache.getProperty("version");
	}
}
