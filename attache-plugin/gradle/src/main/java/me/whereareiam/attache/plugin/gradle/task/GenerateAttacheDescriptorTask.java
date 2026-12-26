package me.whereareiam.attache.plugin.gradle.task;

import me.whereareiam.attache.Repositories;
import me.whereareiam.attache.descriptor.AttacheDescriptorCodec;
import me.whereareiam.attache.descriptor.AttacheDescriptorFragment;
import me.whereareiam.attache.descriptor.AttacheDescriptorLibrary;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.plugin.gradle.AttacheNotation;
import me.whereareiam.attache.plugin.gradle.DeclaredLibraries;
import me.whereareiam.attache.plugin.gradle.DeclaredLibraries.ReachedJar;
import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension;
import me.whereareiam.attache.plugin.gradle.model.AttacheLibraryMetadata;
import me.whereareiam.attache.plugin.gradle.model.DescriptorRelocation;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.file.DirectoryProperty;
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
import java.util.LinkedHashSet;
import java.util.List;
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
		DeclaredLibraries declared = DeclaredLibraries.of(project);

		AttacheDescriptorFragment fragment = new AttacheDescriptorFragment();
		fragment.setProjectPath(project.getPath());
		fragment.setProjectName(project.getName());
		fragment.setAddMavenCentral(extension.getAddMavenCentral().getOrElse(true));
		fragment.getRepositories().addAll(extension.getRepositories().getOrElse(Set.of()));
		extension.getRelocations().getOrElse(java.util.List.of()).stream()
				.map(GenerateAttacheDescriptorTask::relocationRule)
				.forEach(fragment.getRelocations()::add);

		for (ReachedJar jar : declared.jars()) {
			List<String> defaultParents = jar.parents().stream().filter(declared.getDefaults()::contains).toList();
			if (!defaultParents.isEmpty()) {
				fragment.getLibraries().add(libraryOf(project, extension, jar, settingsFrom(jar, defaultParents)));
				continue;
			}

			LinkedHashSet<String> groups = new LinkedHashSet<>();
			jar.parents().forEach(parent -> groups.addAll(declared.getGroups().getOrDefault(parent, Set.of())));
			for (String group : groups) {
				AttacheDescriptorLibrary grouped = libraryOf(project, extension, jar, settingsFrom(jar, List.copyOf(jar.parents())));
				grouped.setGroup(group);
				fragment.getLibraries().add(grouped);
			}
		}

		return fragment;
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

	/** Whether Gradle took the jar from this machine's local Maven repository, whose files it uses in place. */
	private static boolean isFromMavenLocal(@NotNull ResolvedArtifact artifact) {
		Path repository = Path.of(URI.create(Repositories.mavenLocal()));
		return artifact.getFile().toPath().startsWith(repository);
	}

	@NotNull
	private static RelocationRule relocationRule(@NotNull DescriptorRelocation relocation) {
		return RelocationRule.builder()
				.pattern(relocation.getPattern())
				.relocatedPattern(relocation.getRelocatedPattern())
				.build();
	}
}
