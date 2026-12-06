package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.NestedPlugin;
import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension;
import me.whereareiam.attache.plugin.gradle.extension.AttacheLaunch;
import me.whereareiam.attache.plugin.gradle.task.GenerateAttacheDescriptorTask;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.jvm.tasks.Jar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gradle plugin entry point for Attache descriptor generation.
 */
public class AttachePlugin implements Plugin<Project> {
	public static final String ATTACHE_EXTENSION = "attache";
	public static final String ATTACHE_CONFIGURATION = "attache";
	public static final String ATTACHE_API_CONFIGURATION = "attacheApi";
	public static final String ATTACHE_ONLY_CONFIGURATION = "attacheOnly";
	public static final String ATTACHE_MANIFEST_CONFIGURATION = "attacheManifest";
	public static final String GENERATE_TASK = "generateAttacheDescriptor";

	@Override
	public void apply(Project project) {
		AttacheExtension rootDefaults = rootDefaults(project);
		AttacheExtension extension = attacheExtension(project, rootDefaults);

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
		});

		launchAttributes(project, extension.getLaunch());

		project.getPluginManager().withPlugin("java-library", unused ->
				project.getConfigurations().named("compileOnlyApi", configuration -> configuration.extendsFrom(attacheApi))
		);
	}

	/**
	 * Writes how the plugin starts into the manifest of the project's jars, for what {@code launch} sets
	 * ({@link NestedPlugin}).
	 */
	private static void launchAttributes(Project project, AttacheLaunch launch) {
		Provider<Boolean> downgrade = launch.getDowngrade();
		Provider<String> libraries = launch.getLibraries();

		project.getTasks().withType(Jar.class).configureEach(jar -> {
			jar.getInputs().property("attacheLaunchDowngrade", downgrade);
			jar.getInputs().property("attacheLaunchLibraries", libraries.orElse("")).optional(true);
			jar.doFirst("attacheLaunch", task -> {
				Map<String, Object> attributes = new LinkedHashMap<>();
				if (downgrade.get()) attributes.put(NestedPlugin.DOWNGRADE, "true");
				if (libraries.isPresent()) attributes.put(NestedPlugin.LIBRARIES, libraries.get());
				((Jar) task).getManifest().attributes(attributes);
			});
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

	@NotNull
	private static AttacheExtension attacheExtension(@NotNull Project project, @Nullable AttacheExtension inheritedDefaults) {
		AttacheExtension existing = project.getExtensions().findByType(AttacheExtension.class);
		if (existing != null) {
			return existing;
		}

		if (inheritedDefaults != null && project != project.getRootProject()) {
			return project.getExtensions().create(
					ATTACHE_EXTENSION,
					AttacheExtension.class,
					project.getObjects(),
					inheritedDefaults
			);
		}

		return project.getExtensions().create(
				ATTACHE_EXTENSION,
				AttacheExtension.class,
				project.getObjects()
		);
	}

	@NotNull
	private static AttacheExtension rootDefaults(@NotNull Project project) {
		Project rootProject = project.getRootProject();
		if (project == rootProject) {
			return attacheExtension(rootProject, null);
		}

		return attacheExtension(rootProject, null);
	}
}
