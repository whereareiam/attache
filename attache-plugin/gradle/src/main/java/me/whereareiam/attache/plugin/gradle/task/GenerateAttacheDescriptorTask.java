package me.whereareiam.attache.plugin.gradle.task;

import me.whereareiam.attache.Repositories;
import me.whereareiam.attache.descriptor.AttacheDescriptorCodec;
import me.whereareiam.attache.descriptor.AttacheDescriptorFragment;
import me.whereareiam.attache.descriptor.AttacheDescriptorLibrary;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.plugin.gradle.AttachePlugin;
import me.whereareiam.attache.plugin.gradle.AttacheNotation;
import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension;
import me.whereareiam.attache.plugin.gradle.extension.AttacheGroup;
import me.whereareiam.attache.plugin.gradle.model.AttacheLibraryMetadata;
import me.whereareiam.attache.plugin.gradle.model.DescriptorExcludedDependency;
import me.whereareiam.attache.plugin.gradle.model.DescriptorRelocation;
import org.gradle.api.DefaultTask;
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
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Generates a module-scoped Attache descriptor fragment.
 */
@DisableCachingByDefault(because = "Descriptor generation is inexpensive; local up-to-date checks suffice")
public abstract class GenerateAttacheDescriptorTask extends DefaultTask {
	@OutputDirectory
	public abstract DirectoryProperty getOutputDirectory();

	@Input
	public abstract Property<String> getDescriptorPath();

	@Input
	public abstract Property<String> getDescriptorContent();

	@TaskAction
	public void generate() throws IOException {
		Path outputDirectory = getOutputDirectory().get().getAsFile().toPath();
		Path descriptorFile = outputDirectory.resolve(getDescriptorPath().get());
		Files.createDirectories(descriptorFile.getParent());
		Files.writeString(descriptorFile, getDescriptorContent().get(), StandardCharsets.UTF_8);
	}

	@NotNull
	public static String descriptorPathFor(@NotNull Project project) {
		Objects.requireNonNull(project, "project");

		Path rootDirectory = project.getRootProject().getProjectDir().toPath().toAbsolutePath().normalize();
		Path projectDirectory = project.getProjectDir().toPath().toAbsolutePath().normalize();
		String normalized;

		if (projectDirectory.equals(rootDirectory)) {
			normalized = project.getName();
		} else if (projectDirectory.startsWith(rootDirectory)) {
			normalized = rootDirectory.relativize(projectDirectory)
					.toString()
					.replace(projectDirectory.getFileSystem().getSeparator(), "/");
		} else {
			normalized = descriptorKeyFromProjectPath(project.getPath(), project.getName());
		}

		return "META-INF/attache/" + normalized + "/attache.xml";
	}

	@NotNull
	public static String descriptorPathFor(@NotNull String projectPath, @NotNull String projectName) {
		return "META-INF/attache/" + descriptorKeyFromProjectPath(projectPath, projectName) + "/attache.xml";
	}

	@NotNull
	private static String descriptorKeyFromProjectPath(@NotNull String projectPath, @NotNull String projectName) {
		String normalized = Objects.requireNonNull(projectPath, "projectPath");
		if (":".equals(normalized)) {
			normalized = Objects.requireNonNull(projectName, "projectName");
		} else {
			normalized = normalized.replaceFirst("^:", "").replace(':', '/');
		}
		return normalized;
	}

	@NotNull
	public static String renderDescriptor(@NotNull org.gradle.api.Project project) {
		return AttacheDescriptorCodec.encode(buildDescriptorFragment(project));
	}

	/**
	 * Builds the project's fragment from Gradle's resolution of its declared libraries: every jar Gradle resolves for
	 * them, at the version Gradle chose (its conflict resolution, platforms and constraints applied), listed for Attache to
	 * load as it is, never expanded again at runtime. A library's {@code transitive} switch and excluded dependencies
	 * shape that resolution; the jars it brings take its settings (repositories, relocations, isolation, loader). A jar
	 * the default libraries reach is loaded by default; one only a group's libraries reach belongs to that group.
	 *
	 * @param project the project whose declared libraries to describe
	 * @return the fragment
	 */
	@NotNull
	public static AttacheDescriptorFragment buildDescriptorFragment(@NotNull org.gradle.api.Project project) {
		AttacheExtension extension = project.getExtensions().getByType(AttacheExtension.class);
		Configuration attache = project.getConfigurations().getByName(AttachePlugin.ATTACHE_CONFIGURATION);
		Configuration attacheOnly = project.getConfigurations().getByName(AttachePlugin.ATTACHE_ONLY_CONFIGURATION);
		validateDependencies(attache);
		validateDependencies(attacheOnly);

		LinkedHashMap<String, ExternalModuleDependency> declared = new LinkedHashMap<>();
		LinkedHashSet<String> defaultRoots = new LinkedHashSet<>();
		collectDeclared(attache, declared, defaultRoots);
		collectDeclared(attacheOnly, declared, defaultRoots);

		LinkedHashMap<String, Set<String>> groupsOfRoot = new LinkedHashMap<>();
		for (AttacheGroup group : extension.getGroups()) {
			Configuration configuration = project.getConfigurations().getByName(AttachePlugin.groupConfigurationName(group.getName()));
			validateDependencies(configuration);
			LinkedHashSet<String> roots = new LinkedHashSet<>();
			collectDeclared(configuration, declared, roots);
			roots.removeAll(defaultRoots);
			roots.forEach(root -> groupsOfRoot.computeIfAbsent(root, unused -> new LinkedHashSet<>()).add(group.getName()));
		}

		AttacheDescriptorFragment fragment = new AttacheDescriptorFragment();
		fragment.setProjectPath(project.getPath());
		fragment.setProjectName(project.getName());
		fragment.setAddMavenCentral(extension.getAddMavenCentral().getOrElse(true));
		fragment.getRepositories().addAll(extension.getRepositories().getOrElse(Set.of()));
		extension.getRelocations().getOrElse(java.util.List.of()).stream()
				.map(GenerateAttacheDescriptorTask::relocationRule)
				.forEach(fragment.getRelocations()::add);
		if (declared.isEmpty()) return fragment;

		for (ReachedJar jar : resolveDeclared(project, extension, declared).values()) {
			List<String> defaultParents = jar.parents().stream().filter(defaultRoots::contains).toList();
			if (!defaultParents.isEmpty()) {
				fragment.getLibraries().add(libraryOf(project, extension, jar, settingsFrom(jar, defaultParents)));
				continue;
			}

			LinkedHashSet<String> groups = new LinkedHashSet<>();
			jar.parents().forEach(parent -> groups.addAll(groupsOfRoot.getOrDefault(parent, Set.of())));
			for (String group : groups) {
				AttacheDescriptorLibrary grouped = libraryOf(project, extension, jar, settingsFrom(jar, List.copyOf(jar.parents())));
				grouped.setGroup(group);
				fragment.getLibraries().add(grouped);
			}
		}

		return fragment;
	}

	private static void collectDeclared(
			@NotNull Configuration configuration,
			@NotNull Map<String, ExternalModuleDependency> declared,
			@NotNull Set<String> roots
	) {
		for (Dependency dependency : configuration.getAllDependencies()) {
			String key = AttacheNotation.keyFromNotation(dependency.getGroup() + ':' + dependency.getName());
			declared.putIfAbsent(key, (ExternalModuleDependency) dependency);
			roots.add(key);
		}
	}

	/** Every jar Gradle resolves for the declared libraries, by its coordinates, with the declared libraries that reach it. */
	@NotNull
	private static Map<String, ReachedJar> resolveDeclared(
			@NotNull Project project,
			@NotNull AttacheExtension extension,
			@NotNull Map<String, ExternalModuleDependency> declared
	) {
		Dependency[] dependencies = declared.entrySet().stream()
				.map(entry -> resolvable(entry.getValue(), extension, entry.getKey()))
				.toArray(Dependency[]::new);
		Configuration resolution = project.getConfigurations().detachedConfiguration(dependencies);
		resolution.setCanBeConsumed(false);
		AttributeContainer runtime = project.getConfigurations().getByName(JavaPlugin.RUNTIME_CLASSPATH_CONFIGURATION_NAME).getAttributes();
		for (Attribute<?> attribute : runtime.keySet()) copyAttribute(runtime, resolution.getAttributes(), attribute);

		ResolvedConfiguration resolved = resolution.getResolvedConfiguration();
		resolved.rethrowFailure();

		LinkedHashMap<String, ReachedJar> reached = new LinkedHashMap<>();
		for (ResolvedDependency first : resolved.getFirstLevelModuleDependencies()) {
			String root = AttacheNotation.keyFromNotation(first.getModuleGroup() + ':' + first.getModuleName());
			if (!declared.containsKey(root)) {
				throw new GradleException("Gradle resolved " + first.getName() + " for no declared Attache library of project " + project.getPath());
			}

			collectReached(first, root, reached, new LinkedHashSet<>());
		}

		return reached;
	}

	@NotNull
	private static Dependency resolvable(
			@NotNull ExternalModuleDependency declared,
			@NotNull AttacheExtension extension,
			@NotNull String key
	) {
		ExternalModuleDependency dependency = declared.copy();
		AttacheLibraryMetadata spec = extension.getLibraryMetadata().get(key);
		dependency.setTransitive(spec == null ? extension.getTransitive().getOrElse(false) : spec.getTransitive().getOrElse(false));
		if (spec != null) {
			for (DescriptorExcludedDependency excluded : spec.getExcludedTransitiveDependencies().getOrElse(java.util.List.of())) {
				dependency.exclude(Map.of("group", excluded.getGroupId(), "module", excluded.getArtifactId()));
			}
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

	/**
	 * The declared libraries whose settings a resolved jar takes: the jar's own declaration when it is declared,
	 * otherwise the given ones that reach it.
	 */
	@NotNull
	private static List<String> settingsFrom(@NotNull ReachedJar jar, @NotNull List<String> parents) {
		String own = AttacheNotation.keyFromNotation(jar.artifact().getModuleVersion().getId().getGroup() + ':' + jar.artifact().getName());
		return jar.parents().contains(own) ? List.of(own) : parents;
	}

	/** The descriptor entry of a resolved jar, with the settings of the given declared libraries, which must agree. */
	@NotNull
	private static AttacheDescriptorLibrary libraryOf(
			@NotNull Project project,
			@NotNull AttacheExtension extension,
			@NotNull ReachedJar jar,
			@NotNull List<String> parents
	) {
		AttacheDescriptorLibrary library = null;
		String first = null;
		for (String parent : parents) {
			AttacheDescriptorLibrary candidate = descriptorLibrary(extension, jar.artifact(), parent);
			if (library == null) {
				library = candidate;
				first = parent;
			} else if (!library.sameDefinition(candidate)) {
				throw new GradleException("Project " + project.getPath() + " loads " + jar.artifact().getModuleVersion().getId()
						+ " for both " + first + " and " + parent + ", whose Attache settings differ; give them the same settings");
			}
		}

		return Objects.requireNonNull(library);
	}

	@NotNull
	private static AttacheDescriptorLibrary descriptorLibrary(
			@NotNull AttacheExtension extension,
			@NotNull ResolvedArtifact artifact,
			@NotNull String parent
	) {
		AttacheDescriptorLibrary library = new AttacheDescriptorLibrary();
		library.setGroupId(artifact.getModuleVersion().getId().getGroup());
		library.setArtifactId(artifact.getName());
		library.setVersion(artifact.getModuleVersion().getId().getVersion());
		String classifier = artifact.getClassifier();
		if (classifier != null && !classifier.isBlank()) {
			library.setClassifier(classifier);
		}
		library.setMavenLocal(extension.getMavenLocal().getOrElse(false) && isFromMavenLocal(artifact));
		// Gradle has resolved what the library depends on; Attache loads this list as it is.
		library.setResolveTransitiveDependencies(false);

		AttacheLibraryMetadata spec = extension.getLibraryMetadata().get(parent);
		if (spec == null) return library;

		library.setSkipIfPresent(spec.getSkipIfPresent().getOrElse(true));
		library.setIsolated(spec.getIsolated().getOrElse(false));
		library.setLoader(spec.getLoader().getOrNull());
		library.getRepositories().addAll(spec.getRepositories().getOrElse(Set.of()));
		library.getFallbackRepositories().addAll(spec.getFallbackRepositories().getOrElse(Set.of()));
		spec.getRelocations().getOrElse(java.util.List.of()).stream()
				.map(GenerateAttacheDescriptorTask::relocationRule)
				.forEach(library.getRelocations()::add);
		return library;
	}

	private static <T> void copyAttribute(@NotNull AttributeContainer from, @NotNull AttributeContainer to, @NotNull Attribute<T> attribute) {
		to.attribute(attribute, Objects.requireNonNull(from.getAttribute(attribute)));
	}

	/** Whether Gradle took the jar from this machine's local Maven repository, whose files it uses in place. */
	private static boolean isFromMavenLocal(@NotNull ResolvedArtifact artifact) {
		Path repository = Path.of(URI.create(Repositories.mavenLocal()));
		return artifact.getFile().toPath().startsWith(repository);
	}

	private static boolean isJar(@NotNull ResolvedArtifact artifact) {
		return "jar".equalsIgnoreCase(artifact.getExtension()) || "jar".equalsIgnoreCase(artifact.getType());
	}

	/** A jar Gradle resolved, and the declared libraries that reach it. */
	private record ReachedJar(@NotNull ResolvedArtifact artifact, @NotNull Set<String> parents) {
	}

	@NotNull
	private static RelocationRule relocationRule(@NotNull DescriptorRelocation relocation) {
		return RelocationRule.builder()
				.pattern(relocation.getPattern())
				.relocatedPattern(relocation.getRelocatedPattern())
				.build();
	}

	private static void validateDependencies(@NotNull Configuration configuration) {
		for (Dependency dependency : configuration.getAllDependencies()) {
			if (dependency instanceof ProjectDependency) {
				throw new GradleException("Attache configuration does not support project dependencies: " + dependency);
			}
			if (!(dependency instanceof ExternalModuleDependency)) {
				throw new GradleException("Attache configuration only supports external module dependencies: " + dependency);
			}
		}
	}

}
