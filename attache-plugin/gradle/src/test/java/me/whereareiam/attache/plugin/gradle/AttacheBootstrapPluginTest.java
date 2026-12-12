package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.bootstrap.Bootstrap;
import me.whereareiam.attache.bootstrap.Plugin;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AttacheBootstrapPluginTest {
	@TempDir Path project;

	@Test
	void buildsTheJarAServerLoadsAroundThePluginsOwnJar() throws Exception {
		library("libs/platform.jar", "platform/Bootstrap.class");
		write("settings.gradle.kts", "rootProject.name = \"fixture\"\n");
		write("build.gradle.kts", """
				plugins {
				    id("me.whereareiam.attache.bootstrap")
				}

				dependencies {
				    bootstrap(files("libs/platform.jar"))
				}

				bootstrap {
				    main.set("com.example.MyPlugin")
				    libraries.set(".libraries")
				}
				""");
		write("src/bootstrap/resources/plugin.yml", "main: platform.Bootstrap\n");
		write("src/main/java/com/example/MyPlugin.java", "package com.example; public class MyPlugin {}\n");

		build("assemble");

		try (JarFile jar = new JarFile(project.resolve("build/libs/fixture-bootstrap.jar").toFile())) {
			assertEquals("main: platform.Bootstrap\n", text(jar, "plugin.yml"));
			assertTrue(jar.getEntry("platform/Bootstrap.class") != null, "What bootstrap brings is in the jar");
			assertEquals("com.example.MyPlugin", text(jar, "META-INF/services/" + Plugin.class.getName()).trim());
			assertEquals(Bootstrap.LIBRARIES + "=.libraries", text(jar, Bootstrap.SETTINGS).trim());
			assertNull(jar.getEntry("com/example/MyPlugin.class"), "The plugin's classes stay in its own jar");

			Set<String> plugin = entries(jar, Bootstrap.PLUGIN_JAR);
			assertTrue(plugin.contains("com/example/MyPlugin.class"), plugin.toString());
			assertFalse(plugin.contains("plugin.yml"), plugin.toString());
			assertFalse(plugin.contains("platform/Bootstrap.class"), plugin.toString());
		}
	}

	@Test
	void writesNoServiceFileOrSettingsWithoutThem() throws Exception {
		write("settings.gradle.kts", "rootProject.name = \"fixture\"\n");
		write("build.gradle.kts", """
				plugins {
				    id("me.whereareiam.attache.bootstrap")
				}
				""");
		write("src/main/java/com/example/MyPlugin.java", "package com.example; public class MyPlugin {}\n");

		build("bootstrapJar");

		try (JarFile jar = new JarFile(project.resolve("build/libs/fixture-bootstrap.jar").toFile())) {
			assertNull(jar.getEntry("META-INF/services/" + Plugin.class.getName()));
			assertNull(jar.getEntry(Bootstrap.SETTINGS));
			assertTrue(entries(jar, Bootstrap.PLUGIN_JAR).contains("com/example/MyPlugin.class"));
		}
	}

	@Test
	void carriesTheJarThePluginNamesAsItsOwn() throws Exception {
		library("libs/platform.jar", "platform/Bootstrap.class");
		library("libs/shaded.jar", "shaded/Library.class");
		write("settings.gradle.kts", "rootProject.name = \"fixture\"\n");
		write("build.gradle.kts", """
				plugins {
				    id("me.whereareiam.attache.bootstrap")
				}

				dependencies {
				    bootstrap(files("libs/platform.jar"))
				    implementation(files("libs/shaded.jar"))
				}

				bootstrap {
				    plugin.set(tasks.shadowJar.flatMap { it.archiveFile })
				}
				""");
		write("src/main/java/com/example/MyPlugin.java", "package com.example; public class MyPlugin {}\n");

		build("bootstrapJar");

		try (JarFile jar = new JarFile(project.resolve("build/libs/fixture-bootstrap.jar").toFile())) {
			Set<String> plugin = entries(jar, Bootstrap.PLUGIN_JAR);
			assertTrue(plugin.contains("shaded/Library.class"), plugin.toString());
			assertTrue(plugin.contains("com/example/MyPlugin.class"), plugin.toString());
			assertNull(jar.getEntry("shaded/Library.class"), "What the plugin shades stays in its own jar");
		}
	}

	private void build(String task) {
		GradleRunner.create()
				.withProjectDir(project.toFile())
				.withPluginClasspath()
				.withArguments(task)
				.build();
	}

	private void write(String path, String content) throws IOException {
		Path file = project.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}

	private void library(String path, String entry) throws IOException {
		Path file = project.resolve(path);
		Files.createDirectories(file.getParent());
		try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(file))) {
			jar.putNextEntry(new JarEntry(entry));
			jar.closeEntry();
		}
	}

	private static String text(JarFile jar, String entry) throws IOException {
		try (InputStream in = jar.getInputStream(jar.getEntry(entry))) {
			return new String(in.readAllBytes());
		}
	}

	private static Set<String> entries(JarFile jar, String nested) throws IOException {
		Set<String> names = new HashSet<>();
		try (InputStream in = jar.getInputStream(jar.getEntry(nested));
		     JarInputStream stream = new JarInputStream(new ByteArrayInputStream(in.readAllBytes()))) {
			for (JarEntry entry = stream.getNextJarEntry(); entry != null; entry = stream.getNextJarEntry()) names.add(entry.getName());
		}

		return names;
	}
}
