package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension;
import me.whereareiam.attache.plugin.gradle.extension.AttacheGroup;
import me.whereareiam.attache.plugin.gradle.model.AttacheLibraryMetadata;
import me.whereareiam.attache.plugin.gradle.model.DescriptorExcludedDependency;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.ExternalModuleDependency;
import org.gradle.api.artifacts.ProjectDependency;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.artifacts.ResolvedConfiguration;
import org.gradle.api.artifacts.ResolvedDependency;
import org.gradle.api.attributes.Attribute;
import org.gradle.api.attributes.AttributeContainer;
import org.gradle.api.plugins.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The libraries a project declares for Attache, and what Gradle resolves for them. The project's descriptor and its
 * library folder both come from here, so the folder holds what the descriptor names.
 */
public final class DeclaredLibraries {
	private final Project project;
	private final AttacheExtension extension;
	private final Map<String, ExternalModuleDependency> declared = new LinkedHashMap<>();
	private final Set<String> defaults = new LinkedHashSet<>();
	private final Map<String, Set<String>> groups = new LinkedHashMap<>();

	private DeclaredLibraries(@NotNull Project project) {
		this.project = project;
		this.extension = project.getExtensions().getByType(AttacheExtension.class);
	}

	/**
	 * Reads what a project declares, without resolving it.
	 *
	 * @param project a project that applies the plugin
	 * @return its declared libraries
	 * @throws GradleException when one of them is no external module
	 */
	@NotNull
	public static DeclaredLibraries of(@NotNull Project project) {
		DeclaredLibraries libraries = new DeclaredLibraries(project);
		libraries.collect(AttachePlugin.ATTACHE_CONFIGURATION, libraries.defaults);
		libraries.collect(AttachePlugin.ATTACHE_ONLY_CONFIGURATION, libraries.defaults);

		for (AttacheGroup group : libraries.extension.getGroups()) {
			Set<String> roots = new LinkedHashSet<>();
			libraries.collect(AttachePlugin.groupConfigurationName(group.getName()), roots);
			roots.removeAll(libraries.defaults);
			roots.forEach(root -> libraries.groups.computeIfAbsent(root, unused -> new LinkedHashSet<>()).add(group.getName()));
		}

		return libraries;
	}

	/**
	 * Gets the libraries loaded by default, by {@code group:name}.
	 */
	@NotNull
	public Set<String> getDefaults() {
		return defaults;
	}

	/**
	 * Gets the groups of each library that only groups declare, by {@code group:name}.
	 */
	@NotNull
	public Map<String, Set<String>> getGroups() {
		return groups;
	}

	/**
	 * Resolves the declared libraries, each with its own {@code transitive} switch and excluded dependencies.
	 *
	 * @return every jar Gradle resolves for them, each once
	 */
	@NotNull
	public Collection<ReachedJar> jars() {
		if (declared.isEmpty()) return List.of();

		Dependency[] dependencies = declared.entrySet().stream()
				.map(entry -> resolvable(entry.getValue(), entry.getKey()))
				.toArray(Dependency[]::new);
		Map<String, ReachedJar> reached = new LinkedHashMap<>();
		for (ResolvedDependency first : resolve(project, dependencies).getFirstLevelModuleDependencies()) {
			String root = AttacheNotation.keyFromNotation(first.getModuleGroup() + ':' + first.getModuleName());
			if (!declared.containsKey(root)) {
				throw new GradleException("Gradle resolved " + first.getName() + " for no declared Attache library of project " + project.getPath());
			}

			collectReached(first, root, reached, new LinkedHashSet<>());
		}

		return reached.values();
	}

	/**
	 * Resolves dependencies as the project's runtime class path would be, in a resolution of their own.
	 */
	@NotNull
	static ResolvedConfiguration resolve(@NotNull Project project, @NotNull Dependency... dependencies) {
		Configuration resolution = project.getConfigurations().detachedConfiguration(dependencies);
		resolution.setCanBeConsumed(false);
		AttributeContainer runtime = project.getConfigurations().getByName(JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME).getAttributes();
		for (Attribute<?> attribute : runtime.keySet()) copyAttribute(runtime, resolution.getAttributes(), attribute);

		ResolvedConfiguration resolved = resolution.getResolvedConfiguration();
		resolved.rethrowFailure();

		return resolved;
	}

	private static <T> void copyAttribute(@NotNull AttributeContainer from, @NotNull AttributeContainer to, @NotNull Attribute<T> attribute) {
		to.attribute(attribute, Objects.requireNonNull(from.getAttribute(attribute)));
	}

	private void collect(@NotNull String configuration, @NotNull Set<String> roots) {
		for (Dependency dependency : project.getConfigurations().getByName(configuration).getAllDependencies()) {
			if (dependency instanceof ProjectDependency)
				throw new GradleException("Attache configuration does not support project dependencies: " + dependency);
			if (!(dependency instanceof ExternalModuleDependency external))
				throw new GradleException("Attache configuration only supports external module dependencies: " + dependency);

			String key = AttacheNotation.keyFromNotation(dependency.getGroup() + ':' + dependency.getName());
			declared.putIfAbsent(key, external);
			roots.add(key);
		}
	}

	@NotNull
	private Dependency resolvable(@NotNull ExternalModuleDependency library, @NotNull String key) {
		ExternalModuleDependency dependency = library.copy();
		AttacheLibraryMetadata spec = extension.getLibraryMetadata().get(key);
		dependency.setTransitive(spec == null ? extension.getTransitive().getOrElse(false) : spec.getTransitive().getOrElse(false));
		if (spec == null) return dependency;

		for (DescriptorExcludedDependency excluded : spec.getExcludedTransitiveDependencies().getOrElse(List.of())) {
			dependency.exclude(Map.of("group", excluded.getGroupId(), "module", excluded.getArtifactId()));
		}

		return dependency;
	}

	private static void collectReached(
			@NotNull ResolvedDependency dependency,
			@NotNull String root,
			@NotNull Map<String, ReachedJar> reached,
			@NotNull Set<ResolvedDependency> visited
	) {
		if (!visited.add(dependency)) return;

		for (ResolvedArtifact artifact : dependency.getModuleArtifacts()) {
			if (!isJar(artifact)) continue;

			String classifier = artifact.getClassifier() == null ? "" : artifact.getClassifier();
			String key = artifact.getModuleVersion().getId().getGroup() + ':' + artifact.getName() + ':' + classifier;
			reached.computeIfAbsent(key, unused -> new ReachedJar(artifact, new LinkedHashSet<>())).parents().add(root);
		}

		for (ResolvedDependency child : dependency.getChildren()) collectReached(child, root, reached, visited);
	}

	private static boolean isJar(@NotNull ResolvedArtifact artifact) {
		return "jar".equalsIgnoreCase(artifact.getExtension()) || "jar".equalsIgnoreCase(artifact.getType());
	}

	/**
	 * A jar Gradle resolved, and the declared libraries that reach it, by {@code group:name}.
	 */
	public record ReachedJar(@NotNull ResolvedArtifact artifact, @NotNull Set<String> parents) {
	}
}
