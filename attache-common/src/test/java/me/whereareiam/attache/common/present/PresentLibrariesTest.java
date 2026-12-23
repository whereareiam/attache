package me.whereareiam.attache.common.present;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.common.logging.Logger;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.type.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PresentLibrariesTest {
	private static final String RECORD = "META-INF/maven/com.example/library/pom.properties";
	private static final LibraryRequest LIBRARY = LibraryRequest.builder()
			.groupId("com{}example").artifactId("library").version("1").build();
	private static final LibraryRequest RELOCATED = LIBRARY.toBuilder()
			.relocation(RelocationRule.builder().pattern("org{}renamed").relocatedPattern("app.renamed").build()).build();

	@TempDir Path temporary;

	@Test
	void usesACopyNoRelocationTouches() throws Exception {
		Path jar = jar("server.jar", Map.of(RECORD, "", "com/example/Library.class", "java/lang/Object"));

		assertNotNull(find(jar, RELOCATED));
	}

	@Test
	void usesACopyFoundByItsJarNameThatNoRelocationTouches() throws Exception {
		Path jar = jar("library-1.jar", Map.of("com/example/Library.class", "java/lang/Object"));

		assertNotNull(find(jar, RELOCATED));
	}

	@Test
	void leavesACopyThatHoldsARenamedPackage() throws Exception {
		Path recorded = jar("server.jar", Map.of(RECORD, "", "org/renamed/Library.class", ""));
		Path named = jar("library-1.jar", Map.of("org/renamed/Library.class", ""));

		assertNull(find(recorded, RELOCATED));
		assertNull(find(named, RELOCATED));
		assertNotNull(find(recorded, LIBRARY), "Without relocations the copy serves");
	}

	@Test
	void leavesACopyThatUsesARenamedPackage() throws Exception {
		assertNull(find(jar("calls.jar", Map.of(RECORD, "", "com/example/Library.class", "(Lorg/renamed/Type;)V")), RELOCATED));
		assertNull(find(jar("names.jar", Map.of(RECORD, "", "com/example/Library.class", "org.renamed.Type")), RELOCATED));
		assertNull(find(jar("service.jar", Map.of(RECORD, "", "META-INF/services/com.example.Service", "org.renamed.Type")), RELOCATED));
	}

	@Test
	void leavesACopyThatIsNoJarOnlyWhereRelocationsNeedItRead() throws Exception {
		Path classes = temporary.resolve("classes");
		Files.createDirectories(classes.resolve(RECORD).getParent());
		Files.writeString(classes.resolve(RECORD), "");

		assertNull(find(classes, RELOCATED));
		assertNotNull(find(classes, LIBRARY));
	}

	@Test
	void leavesACopyThatCannotBeRead() throws Exception {
		Path broken = temporary.resolve("library-1.jar");
		Files.writeString(broken, "no jar");

		assertNull(find(broken, RELOCATED));
	}

	@Test
	void findsACopyInAPathWithSpaces() throws Exception {
		Path directory = Files.createDirectories(temporary.resolve("my server"));
		Path jar = jar(directory.resolve("library-1.jar").toString(), Map.of(RECORD, "", "com/example/Library.class", ""));

		assertNotNull(find(jar, RELOCATED));
	}

	private String find(Path copy, LibraryRequest request) throws Exception {
		try (URLClassLoader classLoader = new URLClassLoader(new URL[]{copy.toUri().toURL()}, null)) {
			return new PresentLibraries(() -> classLoader, new Logger(new SilentLoggingHelper())).findUsable(request);
		}
	}

	private Path jar(String name, Map<String, String> entries) throws Exception {
		Path file = temporary.resolve(name);
		try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file))) {
			for (Map.Entry<String, String> entry : entries.entrySet()) {
				jar.putNextEntry(new JarEntry(entry.getKey()));
				jar.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
				jar.closeEntry();
			}
		}

		return file;
	}

	private static final class SilentLoggingHelper implements LoggingHelper {
		@Override
		public void log(@NotNull Level level, @NotNull String message) {
		}

		@Override
		public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) {
		}
	}
}
