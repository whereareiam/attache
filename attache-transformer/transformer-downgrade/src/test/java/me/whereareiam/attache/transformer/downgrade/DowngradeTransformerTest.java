package me.whereareiam.attache.transformer.downgrade;

import me.whereareiam.attache.LibraryDownloader;
import me.whereareiam.attache.model.LibraryRequest;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DowngradeTransformerTest {
	// Attache's classes are built for Java 17.
	private static final int JAVA_17 = 61;
	private static final int JAVA_11 = 55;

	@TempDir Path temporary;

	@Test
	void passesAJarTheRunningJavaLoadsUnchangedWithoutDownloading() throws Exception {
		Path jar = jarOf(DowngradeTransformerTest.class);
		JavaApi javaApi = new JavaApi();

		assertEquals(jar, new DowngradeTransformer(javaApi, 17).transform(library(), jar, temporary.resolve("out.jar")));
		assertTrue(javaApi.requested.isEmpty(), "A jar that needs no downgrade downloads nothing");
	}

	@Test
	void downgradesAJarBuiltForANewerJava() throws Exception {
		Path jar = jarOf(DowngradeTransformerTest.class);
		assertEquals(JAVA_17, DowngradeTransformer.newestClassVersion(jar));
		JavaApi javaApi = new JavaApi();

		Path output = temporary.resolve("out.jar");
		Path downgraded = new DowngradeTransformer(javaApi, 11).transform(library(), jar, output);

		assertEquals(output, downgraded);
		assertEquals(JAVA_11, DowngradeTransformer.newestClassVersion(downgraded));
		assertEquals(1, javaApi.requested.size());
		LibraryRequest request = javaApi.requested.get(0);
		assertEquals("jvmdowngrader-java-api", request.getArtifactId());
		assertArrayEquals(sha256(javaApi.jar()), request.getChecksum(), "The pinned checksum is the one of the Java API jar");
	}

	@Test
	void leavesOutJvmDowngradersOwnLibraries() {
		LibraryRequest javaApi = LibraryRequest.builder()
				.groupId("xyz.wagyourtail.jvmdowngrader")
				.artifactId("jvmdowngrader-java-api")
				.version("2.0.1")
				.build();
		DowngradeTransformer transformer = new DowngradeTransformer(new JavaApi(), 11);

		assertTrue(transformer.appliesTo(library()));
		assertFalse(transformer.appliesTo(javaApi));
	}

	@Test
	void namesTheJavaItDowngradesForInItsVersion() {
		assertEquals("2.0.1-1-java11", new DowngradeTransformer(new JavaApi(), 11).getVersion());
	}

	private static byte[] sha256(Path file) throws Exception {
		return MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
	}

	private static LibraryRequest library() {
		return LibraryRequest.builder().groupId("test").artifactId("library").version("1").build();
	}

	private Path jarOf(Class<?> type) throws Exception {
		String name = type.getName().replace('.', '/') + ".class";
		Path jar = temporary.resolve("source.jar");
		try (InputStream in = type.getClassLoader().getResourceAsStream(name);
		     JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
			out.putNextEntry(new JarEntry(name));
			in.transferTo(out);
			out.closeEntry();
		}

		return jar;
	}

	/**
	 * Hands out the copy of JvmDowngrader's Java API stand-ins the build resolved, and records what was asked for.
	 */
	private static final class JavaApi implements LibraryDownloader {
		private final List<LibraryRequest> requested = new ArrayList<>();

		@Override
		public @NotNull <T> Path downloadLibrary(@NotNull T library) {
			if (library instanceof LibraryRequest request) requested.add(request);

			return jar();
		}

		private Path jar() {
			return Path.of(System.getProperty("attache.test.javaApi"));
		}
	}
}
