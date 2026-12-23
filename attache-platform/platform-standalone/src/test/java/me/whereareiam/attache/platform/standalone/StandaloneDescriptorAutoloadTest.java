package me.whereareiam.attache.platform.standalone;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.type.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandaloneDescriptorAutoloadTest {
	private static final String ALPHA = "example/test/alpha/1.0.0/alpha-1.0.0.jar";

	private final String home = System.getProperty("user.home");

	@TempDir
	Path tempDir;

	@BeforeEach
	void runOnAMachineOfItsOwn() {
		System.setProperty("user.home", tempDir.resolve("home").toString());
	}

	@AfterEach
	void restoreHome() {
		System.setProperty("user.home", home);
	}

	@Test
	void loadDescriptorsLoadsPackagedDescriptors() throws Exception {
		Path sourceJar = createJar(tempDir.resolve("alpha-source.jar"));
		writeDescriptor("""
				<library group-id="example.test" artifact-id="alpha" version="1.0.0">
				  <urls>
				    <url>%s</url>
				  </urls>
				</library>
				""".formatted(sourceJar.toUri()));

		try (URLClassLoader classLoader = applicationClassLoader(); StandaloneLibraryManager manager = manager(classLoader)) {
			manager.loadDescriptors();

			assertTrue(Files.exists(manager.getSaveDirectory().resolve(ALPHA)));
		}
	}

	@Test
	void loadsAMarkedLibraryFromTheLocalRepositoryOfThisMachine() throws Exception {
		Path published = createJar(tempDir.resolve("home/.m2/repository").resolve(ALPHA));
		writeDescriptor("<library group-id=\"example.test\" artifact-id=\"alpha\" version=\"1.0.0\" maven-local=\"true\"/>");

		try (URLClassLoader classLoader = applicationClassLoader(); StandaloneLibraryManager manager = manager(classLoader)) {
			manager.loadDescriptors();

			assertArrayEquals(Files.readAllBytes(published), Files.readAllBytes(manager.getSaveDirectory().resolve(ALPHA)));
		}
	}

	@Test
	void doesNotLookInTheLocalRepositoryForAnUnmarkedLibrary() throws Exception {
		createJar(tempDir.resolve("home/.m2/repository").resolve(ALPHA));
		writeDescriptor("<library group-id=\"example.test\" artifact-id=\"alpha\" version=\"1.0.0\"/>");

		try (URLClassLoader classLoader = applicationClassLoader(); StandaloneLibraryManager manager = manager(classLoader)) {
			assertThrows(RuntimeException.class, manager::loadDescriptors);

			assertFalse(Files.exists(manager.getSaveDirectory().resolve(ALPHA)));
		}
	}

	@NotNull
	private URLClassLoader applicationClassLoader() throws IOException {
		return new URLClassLoader(new URL[]{tempDir.toUri().toURL()}, null);
	}

	@NotNull
	private StandaloneLibraryManager manager(@NotNull ClassLoader classLoader) {
		return new StandaloneLibraryManager(new NoopLoggingHelper(), tempDir.resolve("runtime"), "lib", classLoader);
	}

	/** Writes a descriptor that names no repository, so a library is found only where its own entry says. */
	private void writeDescriptor(@NotNull String library) throws IOException {
		Path descriptor = tempDir.resolve("META-INF/attache/standalone-test/attache.xml");
		Files.createDirectories(descriptor.getParent());
		Files.writeString(descriptor, """
				<?xml version="1.0" encoding="UTF-8"?>
				<attache-descriptor project-path=":standalone-test" project-name="standalone-test" add-maven-central="false">
				  <libraries>
				    %s
				  </libraries>
				</attache-descriptor>
				""".formatted(library), StandardCharsets.UTF_8);
	}

	@NotNull
	private static Path createJar(@NotNull Path file) throws IOException {
		Files.createDirectories(file.getParent());
		try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
			out.putNextEntry(new java.util.jar.JarEntry("example.txt"));
			out.write("alpha".getBytes(StandardCharsets.UTF_8));
			out.closeEntry();
		}
		return file;
	}

	private static final class NoopLoggingHelper implements LoggingHelper {
		@Override
		public void log(@NotNull Level level, @NotNull String message) {
		}

		@Override
		public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) {
		}
	}
}
