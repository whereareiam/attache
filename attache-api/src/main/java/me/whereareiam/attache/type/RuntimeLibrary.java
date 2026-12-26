package me.whereareiam.attache.type;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.Repositories;
import me.whereareiam.attache.model.LibraryRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HexFormat;

/**
 * The libraries Attache downloads for its own work, beside those an application declares: when a library is relocated,
 * or rewritten for an older Java. A folder that is to hold everything an application loads holds these as well, as the
 * one of the Gradle plugin's {@code attacheLibraryFolder} task does.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public enum RuntimeLibrary {
	/** Reads and writes classes for {@link #JAR_RELOCATOR}. */
	ASM("org{}ow2{}asm", "asm", "9.9", null, Repositories.MAVEN_CENTRAL),
	/** Renames classes for {@link #JAR_RELOCATOR}. */
	ASM_COMMONS("org{}ow2{}asm", "asm-commons", "9.9", null, Repositories.MAVEN_CENTRAL),
	/** Relocates libraries. */
	JAR_RELOCATOR("me{}lucko", "jar-relocator", "1.9", null, "https://registry.whereareiam.me/maven/packages/"),
	/** Stands in for the Java APIs a downgraded library calls and an older Java lacks. */
	DOWNGRADE_JAVA_API("xyz{}wagyourtail{}jvmdowngrader", "jvmdowngrader-java-api", "2.0.1",
			"e52a32873f878e64898bc04c7032cd08ed537b9e286f6b466c80c0724a209d2c", Repositories.MAVEN_CENTRAL);

	// "{}" stands for a dot, so a build that relocates the package leaves the coordinates as they are.
	private final String groupId;
	private final String artifactId;
	private final String version;
	private final @Nullable String sha256;
	private final String repository;

	/**
	 * Starts the request that downloads this library, from the application's repositories or, when none has it, from the
	 * one it is published in. It names the library alone; whoever loads it adds the relocations it needs.
	 *
	 * @return a new request builder
	 */
	@NotNull
	public LibraryRequest.LibraryRequestBuilder request() {
		LibraryRequest.LibraryRequestBuilder request = LibraryRequest.builder()
				.groupId(groupId)
				.artifactId(artifactId)
				.version(version)
				.fallbackRepository(repository);
		if (sha256 != null) request.checksum(HexFormat.of().parseHex(sha256));

		return request;
	}
}
