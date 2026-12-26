package me.whereareiam.attache.plugin.gradle.task;

import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.plugin.gradle.DeclaredLibraries;
import me.whereareiam.attache.plugin.gradle.DeclaredLibraries.ReachedJar;
import me.whereareiam.attache.plugin.gradle.RuntimeLibraries;
import me.whereareiam.attache.plugin.gradle.model.LibraryFile;
import org.gradle.api.DefaultTask;
import org.gradle.api.Project;
import org.gradle.api.artifacts.ResolvedArtifact;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Nested;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;
import org.jetbrains.annotations.NotNull;

import javax.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Fills a folder with the libraries a project declares, those of its groups included, and those Attache's runtime needs
 * itself, laid out as Attache keeps them. An application that starts with it as its library folder downloads none of
 * them; snapshots excepted, which Attache fetches at every start.
 */
@DisableCachingByDefault(because = "It only copies jars Gradle has already")
public abstract class AttacheLibraryFolderTask extends DefaultTask {
	/**
	 * Gets the jars of the folder.
	 */
	@Nested
	public abstract ListProperty<LibraryFile> getLibraries();

	/**
	 * Gets the folder, which holds nothing else.
	 */
	@OutputDirectory
	public abstract DirectoryProperty getOutputDirectory();

	@Inject
	protected abstract FileSystemOperations getFileSystem();

	@TaskAction
	public void fill() {
		getFileSystem().sync(folder -> {
			folder.into(getOutputDirectory());
			for (LibraryFile library : getLibraries().get()) {
				int name = library.getPath().lastIndexOf('/') + 1;
				folder.from(library.getJar(), jar -> {
					jar.into(library.getPath().substring(0, name));
					jar.rename(unused -> library.getPath().substring(name));
				});
			}
		});
	}

	/**
	 * Lists what the library folder of a project holds, resolving it.
	 *
	 * @param project a project that applies the plugin
	 * @return the jars, each path once
	 */
	@NotNull
	public static List<LibraryFile> librariesOf(@NotNull Project project) {
		Map<String, LibraryFile> files = new LinkedHashMap<>();
		Stream.concat(
				DeclaredLibraries.of(project).jars().stream().map(ReachedJar::artifact),
				RuntimeLibraries.jars(project).stream()
		).forEach(jar -> files.computeIfAbsent(pathOf(jar), path -> new LibraryFile(path, jar.getFile())));

		return List.copyOf(files.values());
	}

	@NotNull
	private static String pathOf(@NotNull ResolvedArtifact jar) {
		return LibraryRequest.builder()
				.groupId(jar.getModuleVersion().getId().getGroup())
				.artifactId(jar.getName())
				.version(jar.getModuleVersion().getId().getVersion())
				.classifier(jar.getClassifier())
				.build()
				.getJarPath();
	}
}
