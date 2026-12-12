package me.whereareiam.attache.platform.neoforge;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameLibrariesTest {
	@Test
	void knowsALibraryBelowTheGamesLibraryFolder() {
		Path libraries = Path.of("/server/libraries");
		GameLibraries game = GameLibraries.of(List.of(libraries.resolve("com/ibm/icu/icu4j/73.2/icu4j-73.2.jar")), libraries);

		assertTrue(game.contains("com.ibm.icu", "icu4j"));
		assertFalse(game.contains("com.ibm", "icu"));
	}

	@Test
	void knowsALibraryInGradlesCache() {
		Path jar = Path.of("/home/.gradle/caches/modules-2/files-2.1/com.google.guava/guava/32.1.2-jre/abc123/guava-32.1.2-jre.jar");

		assertTrue(GameLibraries.of(List.of(jar), null).contains("com.google.guava", "guava"));
	}

	@Test
	void ignoresWhatItCannotName() {
		GameLibraries game = GameLibraries.of(List.of(Path.of("/somewhere/lone.jar")), Path.of("/server/libraries"));

		assertFalse(game.contains("somewhere", "lone"));
	}

	@Test
	void readsTheClassPathModLauncherNames() {
		Properties properties = new Properties();
		properties.setProperty("legacyClassPath", String.join(File.pathSeparator, "/a.jar", "/b.jar"));
		properties.setProperty("java.class.path", "/launcher.jar");

		assertEquals(List.of(Path.of("/a.jar"), Path.of("/b.jar")), GameLibraries.launchClassPath(properties));
	}

	@Test
	void readsTheJavaClassPathWithoutModLauncher() {
		Properties properties = new Properties();
		properties.setProperty("java.class.path", String.join(File.pathSeparator, "/a.jar", "/b.jar"));

		assertEquals(List.of(Path.of("/a.jar"), Path.of("/b.jar")), GameLibraries.launchClassPath(properties));
	}
}
