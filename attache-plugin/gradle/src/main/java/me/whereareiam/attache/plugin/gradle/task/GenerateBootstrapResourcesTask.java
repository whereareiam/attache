package me.whereareiam.attache.plugin.gradle.task;

import me.whereareiam.attache.bootstrap.Bootstrap;
import me.whereareiam.attache.bootstrap.Plugin;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.inject.Inject;

/**
 * Writes what a bootstrap reads from the jar a server loads: the service file naming the plugin's class, and the
 * bootstrap's settings.
 */
@DisableCachingByDefault(because = "Writing two small files is inexpensive; local up-to-date checks suffice")
public abstract class GenerateBootstrapResourcesTask extends DefaultTask {
	@Input
	@Optional
	public abstract Property<String> getMain();

	@Input
	@Optional
	public abstract Property<String> getLibraries();

	@OutputDirectory
	public abstract DirectoryProperty getOutputDirectory();

	@Inject
	protected abstract FileSystemOperations getFiles();

	@TaskAction
	public void generate() {
		Path output = getOutputDirectory().get().getAsFile().toPath();
		getFiles().delete(spec -> spec.delete(output));

		try {
			Files.createDirectories(output);
			if (getMain().isPresent())
				write(output.resolve("META-INF/services/" + Plugin.class.getName()), getMain().get() + "\n");
			if (getLibraries().isPresent())
				write(output.resolve(Bootstrap.SETTINGS), Bootstrap.LIBRARIES + "=" + getLibraries().get() + "\n");
		} catch (IOException failure) {
			throw new UncheckedIOException("Could not write the bootstrap's resources", failure);
		}
	}

	private static void write(Path file, String content) throws IOException {
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}
}
