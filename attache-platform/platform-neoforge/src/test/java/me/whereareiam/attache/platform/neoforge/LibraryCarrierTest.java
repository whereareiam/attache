package me.whereareiam.attache.platform.neoforge;

import me.whereareiam.attache.platform.neoforge.model.CarriedLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LibraryCarrierTest {
	@TempDir Path directory;

	@Test
	void nestsEveryLibraryAsAModNestsItsOwn() throws Exception {
		Path jar = Files.writeString(directory.resolve("guice-7.0.0.jar"), "jar");
		CarriedLibrary guice = CarriedLibrary.builder()
				.group("com.google.inject")
				.artifact("guice")
				.version("7.0.0")
				.jar(jar)
				.build();

		Path carrier = LibraryCarrier.write(directory.resolve("carrier"), List.of(guice));

		assertTrue(Files.readString(carrier.resolve("META-INF/MANIFEST.MF")).contains("FMLModType: GAMELIBRARY"));
		Path nested = carrier.resolve("META-INF/jarjar/com.google.inject.guice-7.0.0.jar");
		assertTrue(Files.isSameFile(jar, nested));
		String metadata = Files.readString(carrier.resolve("META-INF/jarjar/metadata.json"));
		assertTrue(metadata.contains("\"group\": \"com.google.inject\", \"artifact\": \"guice\""));
		assertTrue(metadata.contains("\"range\": \"[7.0.0,)\", \"artifactVersion\": \"7.0.0\""));
		assertTrue(metadata.contains("\"path\": \"META-INF/jarjar/com.google.inject.guice-7.0.0.jar\""));
	}

	@Test
	void replacesWhatItCarriedBefore() throws Exception {
		Path old = Files.writeString(directory.resolve("old-1.jar"), "jar");
		CarriedLibrary library = CarriedLibrary.builder()
				.group("test")
				.artifact("old")
				.version("1")
				.jar(old)
				.build();
		Path carrier = LibraryCarrier.write(directory.resolve("carrier"), List.of(library));

		LibraryCarrier.write(carrier, List.of());

		assertFalse(Files.exists(carrier.resolve("META-INF/jarjar/test.old-1.jar")));
		assertEquals("{\"jars\": [\n\n]}\n", Files.readString(carrier.resolve("META-INF/jarjar/metadata.json")));
	}
}
