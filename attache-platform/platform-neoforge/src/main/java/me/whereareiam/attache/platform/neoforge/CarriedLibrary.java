package me.whereareiam.attache.platform.neoforge;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * A library Attache resolved for the game, and its jar.
 *
 * @param group    the Maven group
 * @param artifact the Maven artifact
 * @param version  the version the descriptors ask for
 * @param jar      the downloaded jar
 */
record CarriedLibrary(@NotNull String group, @NotNull String artifact, @NotNull String version, @NotNull Path jar) {
	/** The name the jar is carried under, unique among the carried libraries. */
	@NotNull
	String carriedName() {
		return group + '.' + artifact + '-' + version + ".jar";
	}
}
