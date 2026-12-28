package me.whereareiam.attache.resolution.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A jar a library's published Maven record names as needed at runtime, at the version it names.
 */
@Value
@Builder
public class DeclaredDependency {
	/**
	 * Maven group identifier.
	 */
	@NotNull @NonNull String groupId;
	/**
	 * Maven artifact identifier.
	 */
	@NotNull @NonNull String artifactId;
	/**
	 * The version the library names.
	 */
	@NotNull @NonNull String version;
	/**
	 * Optional Maven classifier.
	 */
	@Nullable String classifier;
}
