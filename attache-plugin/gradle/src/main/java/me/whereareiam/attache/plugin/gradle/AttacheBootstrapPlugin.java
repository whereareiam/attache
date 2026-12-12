package me.whereareiam.attache.plugin.gradle;

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar;
import me.whereareiam.attache.bootstrap.Bootstrap;
import me.whereareiam.attache.plugin.gradle.extension.AttacheBootstrap;
import me.whereareiam.attache.plugin.gradle.task.GenerateBootstrapResourcesTask;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ModuleVersionIdentifier;
import org.gradle.api.artifacts.result.ResolvedComponentResult;
import org.gradle.api.plugins.BasePlugin;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.TaskProvider;
import org.gradle.jvm.tasks.Jar;
import org.gradle.language.base.plugins.LifecycleBasePlugin;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Builds the jar a server loads for a plugin whose own jar Attache loads, {@code me.whereareiam.attache.bootstrap}.
 * It knows no platform: whatever the {@code bootstrap} configuration and source set hold goes into that jar beside the
 * plugin's own jar.
 * <pre>{@code
 * plugins {
 *     id("me.whereareiam.attache.bootstrap")
 * }
 *
 * dependencies {
 *     bootstrap("me.whereareiam:attache-bukkit:<version>")      // the platform's bootstrap
 *     bootstrap("me.whereareiam:attache-downgrade:<version>")   // a transformer, registered because it is there
 * }
 * }</pre>
 * <ul>
 *   <li>{@code src/bootstrap/resources} holds what the server reads from the jar, such as {@code plugin.yml}, and
 *   {@code src/bootstrap/java} classes of the plugin's own that the server loads first;</li>
 *   <li>{@code src/main} is the plugin, compiled against what {@code bootstrap} brings and never packed with it;</li>
 *   <li>{@code bootstrapJar}, part of {@code assemble}, is the jar a server loads: a Shadow jar, so a plugin relocates
 *   what it ships as it does in its own.</li>
 * </ul>
 */
public class AttacheBootstrapPlugin implements Plugin<Project> {
	public static final String BOOTSTRAP = "bootstrap";
	public static final String BOOTSTRAP_JAR_TASK = "bootstrapJar";
	public static final String GENERATE_TASK = "generateBootstrapResources";
	public static final String ELEMENTS_CONFIGURATION = "bootstrapElements";

	@Override
	public void apply(Project project) {
		project.getPluginManager().apply(JavaPlugin.class);
		project.getPluginManager().apply(AttachePlugin.class);
		project.getPluginManager().apply("com.gradleup.shadow");

		AttacheBootstrap extension = project.getExtensions().create(BOOTSTRAP, AttacheBootstrap.class);
		extension.getPlugin().convention(project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class).flatMap(Jar::getArchiveFile));

		SourceSet sources = sources(project, extension);
		Configuration classpath = project.getConfigurations().getByName(sources.getRuntimeClasspathConfigurationName());
		TaskProvider<ShadowJar> jar = jar(project, extension, sources, classpath);
		leaveOutOfThePlugin(project, classpath);

		project.getConfigurations().create(ELEMENTS_CONFIGURATION, configuration -> {
			configuration.setDescription("The jar a server loads.");
			configuration.setCanBeResolved(false);
			configuration.getOutgoing().artifact(jar);
		});
		project.getTasks().named(BasePlugin.ASSEMBLE_TASK_NAME, task -> task.dependsOn(jar));
	}

	/**
	 * Makes the {@code bootstrap} configuration and source set, whose resources include what the build writes for the
	 * bootstrap; the plugin compiles against what the configuration brings.
	 */
	private static SourceSet sources(Project project, AttacheBootstrap extension) {
		Configuration bootstrap = project.getConfigurations().create(BOOTSTRAP, configuration -> {
			configuration.setCanBeConsumed(false);
			configuration.setCanBeResolved(false);
		});
		SourceSet sources = project.getExtensions().getByType(SourceSetContainer.class).create(BOOTSTRAP);
		for (String name : List.of(sources.getImplementationConfigurationName(), JavaPlugin.COMPILE_ONLY_CONFIGURATION_NAME))
			project.getConfigurations().named(name, configuration -> configuration.extendsFrom(bootstrap));

		TaskProvider<GenerateBootstrapResourcesTask> resources = project.getTasks()
				.register(GENERATE_TASK, GenerateBootstrapResourcesTask.class, task -> {
					task.getMain().set(extension.getMain());
					task.getLibraries().set(extension.getLibraries());
					task.getOutputDirectory().convention(project.getLayout().getBuildDirectory().dir("generated/resources/bootstrap"));
				});
		sources.getResources().srcDir(resources.flatMap(GenerateBootstrapResourcesTask::getOutputDirectory));

		return sources;
	}

	/**
	 * Registers the jar a server loads: the bootstrap source set, what the configuration brings, and the plugin's own
	 * jar.
	 */
	private static TaskProvider<ShadowJar> jar(Project project, AttacheBootstrap extension, SourceSet sources, Configuration classpath) {
		String folder = Bootstrap.PLUGIN_JAR.substring(0, Bootstrap.PLUGIN_JAR.lastIndexOf('/'));
		String file = Bootstrap.PLUGIN_JAR.substring(folder.length() + 1);

		return project.getTasks().register(BOOTSTRAP_JAR_TASK, ShadowJar.class, task -> {
			task.setGroup(LifecycleBasePlugin.BUILD_GROUP);
			task.setDescription("Builds the jar a server loads, whose bootstrap loads the plugin's own jar through Attache.");
			task.getArchiveClassifier().convention(BOOTSTRAP);
			task.getConfigurations().add(classpath);
			task.from(sources.getOutput());

			task.from(extension.getPlugin(), spec -> {
				spec.into(folder);
				spec.rename(name -> file);
			});
			task.mergeServiceFiles();
		});
	}

	/**
	 * Keeps what the bootstrap brings out of the plugin's own Shadow jar: the jar a server loads has it already.
	 */
	private static void leaveOutOfThePlugin(Project project, Configuration classpath) {
		Provider<Set<String>> brought = project.provider(() -> classpath.getIncoming().getResolutionResult().getAllComponents().stream()
				.map(ResolvedComponentResult::getModuleVersion)
				.filter(module -> module != null)
				.map(AttacheBootstrapPlugin::module)
				.collect(Collectors.toSet()));

		project.getTasks().named("shadowJar", ShadowJar.class, task -> task.dependencies(filter ->
				filter.exclude(dependency -> brought.get().contains(dependency.getModuleGroup() + ":" + dependency.getModuleName()))));
	}

	private static String module(ModuleVersionIdentifier module) {
		return module.getGroup() + ":" + module.getName();
	}
}
