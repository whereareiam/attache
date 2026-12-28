package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension;
import me.whereareiam.attache.plugin.gradle.task.AttacheLibraryFolderTask;
import me.whereareiam.attache.plugin.gradle.task.GenerateAttacheDescriptorTask;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.ProjectDependency;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.tasks.SourceSetContainer;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Gradle plugin entry point for Attache descriptor generation. Every project that declares libraries applies it.
 * <p>
 * A root project that applies it too shares its settings: what it sets for {@code transitive}, {@code addMavenCentral},
 * {@code mavenLocal} and {@code repositories} is the default of every subproject that applies the plugin.
 */
public class AttachePlugin implements Plugin<Project> {
	public static final String PLUGIN_ID = "me.whereareiam.attache";
	public static final String ATTACHE_EXTENSION = "attache";
	public static final String ATTACHE_CONFIGURATION = "attache";
	public static final String ATTACHE_API_CONFIGURATION = "attacheApi";
	public static final String ATTACHE_ONLY_CONFIGURATION = "attacheOnly";
	public static final String ATTACHE_MANIFEST_CONFIGURATION = "attacheManifest";
	public static final String GENERATE_TASK = "generateAttacheDescriptor";
	public static final String LIBRARY_FOLDER_TASK = "attacheLibraryFolder";
	/**
	 * The configuration through which another project of the build takes the library folder.
	 */
	public static final String LIBRARY_FOLDER_CONFIGURATION = "attacheLibraryFolderElements";

	@Override
	public void apply(Project project) {
		AttacheExtension extension = project.getExtensions().create(ATTACHE_EXTENSION, AttacheExtension.class);
		inheritRootSettings(project, extension);

		Configuration attacheApi = project.getConfigurations().create(ATTACHE_API_CONFIGURATION, configuration -> {
			configuration.setCanBeConsumed(false);
			configuration.setCanBeResolved(false);
			configuration.setTransitive(false);
		});
		Configuration attache = project.getConfigurations().create(ATTACHE_CONFIGURATION, configuration -> {
			configuration.setCanBeConsumed(false);
			configuration.setCanBeResolved(false);
			configuration.setTransitive(false);
			configuration.extendsFrom(attacheApi);
		});
		Configuration attacheOnly = project.getConfigurations().create(ATTACHE_ONLY_CONFIGURATION, configuration -> {
			configuration.setCanBeConsumed(false);
			configuration.setCanBeResolved(false);
			configuration.setTransitive(false);
		});
		Configuration attacheManifest = project.getConfigurations().create(ATTACHE_MANIFEST_CONFIGURATION, configuration -> {
			configuration.setCanBeConsumed(false);
			configuration.setCanBeResolved(true);
			configuration.setTransitive(false);
			configuration.extendsFrom(attache, attacheOnly);
		});

		extension.getGroups().all(group -> {
			Configuration attacheGroup = project.getConfigurations().create(groupConfigurationName(group.getName()), configuration -> {
				configuration.setCanBeConsumed(false);
				configuration.setCanBeResolved(false);
				configuration.setTransitive(false);
				configuration.getDependencies().addAllLater(group.getDependencies().map(notations -> notations.stream()
						.map(notation -> project.getDependencies().create(notation))
						.toList()));
			});
			attacheManifest.extendsFrom(attacheGroup);
			project.getPluginManager().withPlugin("java", unused -> {
				project.getConfigurations().named(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME, configuration -> configuration.extendsFrom(attacheGroup));
				project.getConfigurations().named(JavaPlugin.TEST_COMPILE_ONLY_CONFIGURATION_NAME, configuration -> configuration.extendsFrom(attacheGroup));
				onTestRuntime(project, extension, attacheGroup);
			});
		});

		// The main source set's configurations and tasks exist once the java plugin has made them, whichever plugin a
		// build applies first.
		project.getPluginManager().withPlugin("java", unused -> {
			project.getConfigurations().named(JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME, configuration -> configuration.extendsFrom(attache));
			project.getConfigurations().named(JavaPlugin.TEST_COMPILE_ONLY_CONFIGURATION_NAME, configuration -> configuration.extendsFrom(attache));
			onTestRuntime(project, extension, attache);
			onTestRuntime(project, extension, attacheOnly);
			dependenciesOnTestRuntime(project, extension);

			var descriptorTask = project.getTasks().register(GENERATE_TASK, GenerateAttacheDescriptorTask.class, task -> {
				task.getOutputDirectory().convention(project.getLayout().getBuildDirectory().dir("generated/resources/attache"));
				task.getDescriptorPath().convention(project.provider(() -> GenerateAttacheDescriptorTask.descriptorPathFor(project)));
				task.getDescriptorContent().convention(project.provider(() ->
						GenerateAttacheDescriptorTask.renderDescriptor(project)
				));
			});

			SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
			sourceSets.named("main", sourceSet -> sourceSet.getResources().srcDir(descriptorTask.map(GenerateAttacheDescriptorTask::getOutputDirectory)));
			project.getTasks().named(JavaPlugin.PROCESS_RESOURCES_TASK_NAME, task -> task.dependsOn(descriptorTask));

			registerLibraryFolder(project);
		});

		project.getPluginManager().withPlugin("java-library", unused ->
				project.getConfigurations().named("compileOnlyApi", configuration -> configuration.extendsFrom(attacheApi))
		);
	}

	/**
	 * Registers the task that fills the project's library folder, and offers the folder to other projects.
	 */
	private static void registerLibraryFolder(@NotNull Project project) {
		var folder = project.getTasks().register(LIBRARY_FOLDER_TASK, AttacheLibraryFolderTask.class, task -> {
			task.setGroup("attache");
			task.setDescription("Fills a folder with every library the project declares, as Attache keeps them.");
			task.getOutputDirectory().convention(project.getLayout().getBuildDirectory().dir("attache/libraries"));
			task.getLibraries().convention(project.provider(() -> AttacheLibraryFolderTask.librariesOf(project)));
		});
		project.getConfigurations().create(LIBRARY_FOLDER_CONFIGURATION, configuration -> {
			configuration.setCanBeConsumed(true);
			configuration.setCanBeResolved(false);
			configuration.getOutgoing().artifact(folder.flatMap(AttacheLibraryFolderTask::getOutputDirectory));
		});
	}

	/**
	 * Puts a configuration's libraries on the test runtime class path, where tests run outside Attache
	 * ({@link AttacheExtension#getLibrariesOnTestRuntime()}).
	 */
	private static void onTestRuntime(@NotNull Project project, @NotNull AttacheExtension extension, @NotNull Configuration libraries) {
		project.getConfigurations().named(JavaPlugin.TEST_RUNTIME_ONLY_CONFIGURATION_NAME, configuration ->
				configuration.getDependencies().addAllLater(extension.getLibrariesOnTestRuntime().map(onRuntime -> onRuntime
						? libraries.getAllDependencies().stream().map(Dependency::copy).toList()
						: List.<Dependency>of()))
		);
	}

	/**
	 * Puts on the test runtime class path the libraries the project's project dependencies declare to Attache, and those
	 * their own project dependencies declare, through every project between them: the tests run the code of those
	 * projects outside Attache, as they run the project's own ({@link AttacheExtension#getLibrariesOnTestRuntime()}).
	 */
	private static void dependenciesOnTestRuntime(@NotNull Project project, @NotNull AttacheExtension extension) {
		project.getConfigurations().named(JavaPlugin.TEST_RUNTIME_ONLY_CONFIGURATION_NAME, configuration ->
				configuration.getDependencies().addAllLater(extension.getLibrariesOnTestRuntime().map(onRuntime -> onRuntime
						? librariesOfDependencies(project)
						: List.<Dependency>of()))
		);
	}

	/**
	 * The libraries every project the project's tests run declares to Attache: the projects its tests and its runtime
	 * depend on, and theirs at runtime, transitively. The project's own libraries are not among them.
	 */
	@NotNull
	private static List<Dependency> librariesOfDependencies(@NotNull Project project) {
		Set<Project> reached = new LinkedHashSet<>();
		Deque<Project> pending = new ArrayDeque<>();
		for (String name : List.of(JavaPlugin.TEST_IMPLEMENTATION_CONFIGURATION_NAME, JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME))
			projectDependencies(project, name).forEach(pending::add);

		List<Dependency> libraries = new ArrayList<>();
		while (!pending.isEmpty()) {
			Project dependency = pending.removeFirst();
			if (dependency == project || !reached.add(dependency)) continue;

			if (dependency.getPlugins().hasPlugin(AttachePlugin.class)) {
				List<String> declaring = new ArrayList<>(List.of(ATTACHE_CONFIGURATION, ATTACHE_ONLY_CONFIGURATION));
				dependency.getExtensions().getByType(AttacheExtension.class).getGroups()
						.forEach(group -> declaring.add(groupConfigurationName(group.getName())));
				for (String name : declaring)
					dependency.getConfigurations().getByName(name).getAllDependencies().forEach(library -> libraries.add(library.copy()));
			}

			for (String name : List.of(JavaPlugin.API_CONFIGURATION_NAME, JavaPlugin.IMPLEMENTATION_CONFIGURATION_NAME,
					JavaPlugin.RUNTIME_ONLY_CONFIGURATION_NAME))
				projectDependencies(dependency, name).forEach(pending::add);
		}

		return libraries;
	}

	/** The projects a configuration of the project depends on, with what it inherits; none when it has no such configuration. */
	@NotNull
	private static List<Project> projectDependencies(@NotNull Project project, @NotNull String configurationName) {
		Configuration configuration = project.getConfigurations().findByName(configurationName);
		if (configuration == null) return List.of();

		return configuration.getAllDependencies().withType(ProjectDependency.class).stream()
				.map(dependency -> project.project(dependency.getPath()))
				.toList();
	}

	/**
	 * Gets the name of the configuration that holds the dependencies of an Attache group.
	 *
	 * @param groupName the group name
	 * @return the configuration name, such as {@code attacheSqlite} for {@code sqlite}
	 */
	@NotNull
	public static String groupConfigurationName(@NotNull String groupName) {
		StringBuilder name = new StringBuilder(ATTACHE_CONFIGURATION);
		for (String part : groupName.split("[._-]")) {
			if (part.isEmpty()) continue;

			name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}

		return name.toString();
	}

	/**
	 * Makes the root project's settings the defaults of a subproject's, as soon as the root project applies the plugin
	 * itself. Subprojects then use the classes the root project loaded, so they know its extension. A root project without
	 * the plugin is left alone: Gradle loads the plugin once for each set of plugins its subprojects apply, so an extension
	 * that one of them puts there is foreign to the next.
	 */
	private static void inheritRootSettings(@NotNull Project project, @NotNull AttacheExtension extension) {
		Project root = project.getRootProject();
		if (project == root) return;

		root.getPluginManager().withPlugin(PLUGIN_ID, unused -> {
			AttacheExtension shared = root.getExtensions().getByType(AttacheExtension.class);
			extension.getTransitive().convention(shared.getTransitive());
			extension.getAddMavenCentral().convention(shared.getAddMavenCentral());
			extension.getMavenLocal().convention(shared.getMavenLocal());
			extension.getRepositories().addAll(shared.getRepositories());
		});
	}
}
