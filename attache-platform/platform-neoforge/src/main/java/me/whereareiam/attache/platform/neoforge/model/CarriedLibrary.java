package me.whereareiam.attache.platform.neoforge.model;

import lombok.Builder;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * A library Attache resolved for the game, and its jar.
 */
@Getter
@Builder
public final class CarriedLibrary {
	/** The Maven group. */
	private final @NotNull String group;
	/** The Maven artifact. */
	private final @NotNull String artifact;
	/** The version the descriptors ask for. */
	private final @NotNull String version;
	/** The downloaded jar. */
	private final @NotNull Path jar;

	/** The name the jar is carried under, unique among the carried libraries. */
	public @NotNull String carriedName() {
		return group + '.' + artifact + '-' + version + ".jar";
	}
}
