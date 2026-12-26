package me.whereareiam.attache.plugin.gradle.model;

import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.jetbrains.annotations.NotNull;

import java.io.File;

/**
 * A jar Gradle resolved, and where it lies in a library folder.
 */
public final class LibraryFile {
	private final String path;
	private final File jar;

	public LibraryFile(@NotNull String path, @NotNull File jar) {
		this.path = path;
		this.jar = jar;
	}

	/**
	 * Gets where the jar lies in the folder, with {@code /} between the path's parts.
	 */
	@Input
	@NotNull
	public String getPath() {
		return path;
	}

	/**
	 * Gets the jar where Gradle keeps it.
	 */
	@InputFile
	@PathSensitive(PathSensitivity.NONE)
	@NotNull
	public File getJar() {
		return jar;
	}
}
