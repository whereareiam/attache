package me.whereareiam.attache.plugin.gradle;

import me.whereareiam.attache.descriptor.AttacheDescriptorCodec;
import me.whereareiam.attache.descriptor.AttacheDescriptorFragment;
import me.whereareiam.attache.descriptor.AttacheDescriptorLibrary;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.gradle.testkit.runner.TaskOutcome.SUCCESS;
import static org.gradle.testkit.runner.TaskOutcome.UP_TO_DATE;
import static org.junit.jupiter.api.Assertions.*;

class AttachePluginFunctionalTest {
	@TempDir
	Path tempDir;

	@Test
	void generatesDescriptorFromVersionCatalogAndAttacheConfigurations() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("gson", "com.google.code.gson:gson:2.13.2")
				            library("commonsLang", "org.apache.commons:commons-lang3:3.17.0")
				        }
				    }
				}
				""");

		writeFile("build.gradle.kts", """
					import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
					import org.gradle.api.publish.maven.MavenPublication
					
					plugins {
					    `java-library`
					    `maven-publish`
					    id("me.whereareiam.attache")
					}
					
					dependencies {
					    attacheApi(libs.gson)
					    attacheOnly(libs.commonsLang)
					}

					publishing {
					    publications {
					        create<MavenPublication>("mavenJava") {
					            from(components["java"])
					        }
					    }
					}
					
					extensions.configure<AttacheExtension>("attache") {
					    repository("https://repo.example.com/releases")
					
					    library(libs.gson) {
					        transitive.set(true)
					        relocate("com.google.gson", "example.libs.gson")
					    }
					}
					
					tasks.register("verifyAttacheCompileScopes") {
					    doLast {
					        val compileOnlyNames = configurations.compileOnly.get().allDependencies.map { it.name }.toSet()
					        val compileOnlyApiNames = configurations.compileOnlyApi.get().allDependencies.map { it.name }.toSet()
					        check("gson" in compileOnlyNames)
					        check("gson" in compileOnlyApiNames)
					        check("commons-lang3" !in compileOnlyNames)
					        check("commons-lang3" !in compileOnlyApiNames)
					        // Tests run outside Attache, so the libraries it would load are on their class path.
					        val testCompileNames = configurations.testCompileClasspath.get().allDependencies.map { it.name }.toSet()
					        val testRuntimeNames = configurations.testRuntimeClasspath.get().allDependencies.map { it.name }.toSet()
					        check("gson" in testCompileNames)
					        check("gson" in testRuntimeNames)
					        check("commons-lang3" !in testCompileNames)
					        check("commons-lang3" in testRuntimeNames)
					    }
					}
					""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor", "generatePomFileForMavenJavaPublication", "verifyAttacheCompileScopes")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());
		assertEquals(SUCCESS, result.task(":generatePomFileForMavenJavaPublication").getOutcome());
		assertEquals(SUCCESS, result.task(":verifyAttacheCompileScopes").getOutcome());

		Path descriptor = tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml");
		String xml = Files.readString(descriptor);
		Path pom = tempDir.resolve("build/publications/mavenJava/pom-default.xml");
		String pomXml = Files.readString(pom);
		assertTrue(Files.exists(descriptor));
		assertTrue(xml.contains("artifact-id=\"gson\""));
		assertTrue(xml.contains("artifact-id=\"commons-lang3\""));
		// Gradle has resolved the library; Attache loads the list as it is.
		assertTrue(libraryBlock(xml, "gson").contains("resolve-transitive-dependencies=\"false\""));
		assertTrue(xml.contains("pattern=\"com.google.gson\""));
		assertTrue(xml.contains("relocated-pattern=\"example.libs.gson\""));
		assertTrue(Files.exists(pom));
		assertTrue(pomXml.contains("<artifactId>gson</artifactId>"));
        assertFalse(pomXml.contains("<artifactId>commons-lang3</artifactId>"));
	}

	@Test
	void wiresTheJavaPluginsAppliedAfterIt() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"

				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				}
				""");

		writeFile("build.gradle.kts", """
				plugins {
				    id("me.whereareiam.attache")
				    `java-library`
				}

				dependencies {
				    attacheApi("com.google.code.gson:gson:2.13.2")
				}

				tasks.register("verifyAttacheCompileScopes") {
				    doLast {
				        check("gson" in configurations.compileOnly.get().allDependencies.map { it.name })
				        check("gson" in configurations.compileOnlyApi.get().allDependencies.map { it.name })
				        check("gson" in configurations.testRuntimeClasspath.get().allDependencies.map { it.name })
				    }
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor", "verifyAttacheCompileScopes")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());
		assertEquals(SUCCESS, result.task(":verifyAttacheCompileScopes").getOutcome());
	}

	@Test
	void listsWhatALibraryBringsWithItsSettingsAndGroup() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"

				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }

				    versionCatalogs {
				        create("libs") {
				            library("commonsText", "org.apache.commons:commons-text:1.12.0")
				            library("commonsConfiguration", "org.apache.commons:commons-configuration2:2.11.0")
				            library("slf4jSimple", "org.slf4j:slf4j-simple:2.0.16")
				        }
				    }
				}
				""");

		writeFile("build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension

				plugins {
				    java
				    id("me.whereareiam.attache")
				}

				dependencies {
				    attache(libs.commonsText)
				}

				extensions.configure<AttacheExtension>("attache") {
				    transitive.set(true)

				    library(libs.commonsText) {
				        relocate("org.apache.commons.lang3", "example.libs.lang3")
				    }
				    library(libs.commonsConfiguration) {
				        excludeTransitive("commons-logging", "commons-logging")
				    }

				    group("logging") {
				        library(libs.slf4jSimple)
				    }
				    group("configuration") {
				        library(libs.commonsConfiguration)
				    }
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());

		String xml = Files.readString(tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml"));
		// commons-lang3 comes with commons-text, loaded by default and relocated as commons-text is.
		String lang = libraryBlock(xml, "commons-lang3");
		assertTrue(lang.contains("relocated-pattern=\"example.libs.lang3\""));
		assertFalse(lang.contains("group="));
		// slf4j-api comes only with the logging group's library, so it belongs to that group.
		assertTrue(libraryBlock(xml, "slf4j-api").contains("group=\"logging\""));
		// commons-configuration2's excluded dependency is left out of what Gradle resolves.
		assertTrue(libraryBlock(xml, "commons-configuration2").contains("group=\"configuration\""));
		assertFalse(xml.contains("artifact-id=\"commons-logging\""));
	}

	@Test
	void leavesTheLibrariesOffTheTestRuntimeWhereTestsRunInsideTheApplication() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"

				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				}
				""");

		writeFile("build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension

				plugins {
				    java
				    id("me.whereareiam.attache")
				}

				dependencies {
				    attache("com.google.code.gson:gson:2.13.2")
				}

				extensions.configure<AttacheExtension>("attache") {
				    librariesOnTestRuntime.set(false)
				}

				tasks.register("verifyTestScopes") {
				    doLast {
				        check("gson" in configurations.testCompileClasspath.get().allDependencies.map { it.name })
				        check("gson" !in configurations.testRuntimeClasspath.get().allDependencies.map { it.name })
				    }
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("verifyTestScopes")
				.build();

		assertEquals(SUCCESS, result.task(":verifyTestScopes").getOutcome());
	}

	@Test
	void runsTheTestsWithTheLibrariesTheProjectsTheyDependOnDeclare() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":core", ":middle", ":app", ":inside")

				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				}
				""");
		writeFile("build.gradle.kts", "");
		// core declares its libraries; middle, which depends on core, applies no Attache.
		writeFile("core/build.gradle.kts", """
				plugins {
				    `java-library`
				    id("me.whereareiam.attache")
				}

				dependencies {
				    attacheApi("com.google.code.gson:gson:2.13.2")
				    attacheOnly("org.slf4j:slf4j-api:2.0.17")
				}
				""");
		writeFile("middle/build.gradle.kts", """
				plugins {
				    `java-library`
				}

				dependencies {
				    implementation(project(":core"))
				}
				""");
		writeFile("app/build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}

				dependencies {
				    testImplementation(project(":middle"))
				}

				tasks.register("verifyTestScopes") {
				    doLast {
				        val runtime = configurations.testRuntimeClasspath.get().allDependencies.map { it.name }
				        check("gson" in runtime) { "gson missing from ${'$'}runtime" }
				        check("slf4j-api" in runtime) { "slf4j-api missing from ${'$'}runtime" }
				        check("gson" !in configurations.runtimeClasspath.get().allDependencies.map { it.name })
				    }
				}
				""");
		// Tests that run inside the application take none of them.
		writeFile("inside/build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}

				dependencies {
				    implementation(project(":core"))
				}

				attache {
				    librariesOnTestRuntime.set(false)
				}

				tasks.register("verifyTestScopes") {
				    doLast {
				        check("gson" !in configurations.testRuntimeClasspath.get().allDependencies.map { it.name })
				    }
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments(":app:verifyTestScopes", ":inside:verifyTestScopes")
				.build();

		assertEquals(SUCCESS, result.task(":app:verifyTestScopes").getOutcome());
		assertEquals(SUCCESS, result.task(":inside:verifyTestScopes").getOutcome());
	}

	@Test
	void writesGroupedLibrariesWithTheirGroup() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("gson", "com.google.code.gson:gson:2.13.2")
				            library("commonsLang", "org.apache.commons:commons-lang3:3.17.0")
				            library("commonsText", "org.apache.commons:commons-text:1.13.0")
				        }
				    }
				}
				""");

		writeFile("build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(libs.gson)
				}
				
				attache {
				    group("text-tools") {
				        library(libs.commonsText) {
				            relocate("org.apache.commons.text", "example.libs.text")
				        }
				        library("org.apache.commons:commons-lang3:3.17.0")
				    }
				
				    group("lang") {
				        library(libs.commonsLang)
				        library(libs.gson)
				    }
				}
				
				tasks.register("verifyAttacheGroupScopes") {
				    doLast {
				        val compileOnlyNames = configurations.compileOnly.get().allDependencies.map { it.name }.toSet()
				        check("commons-text" in compileOnlyNames)
				        check("commons-lang3" in compileOnlyNames)
				        val testRuntimeNames = configurations.testRuntimeClasspath.get().allDependencies.map { it.name }.toSet()
				        check("commons-text" in testRuntimeNames)
				        check(configurations.findByName("attacheTextTools") != null)
				    }
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor", "verifyAttacheGroupScopes")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());
		assertEquals(SUCCESS, result.task(":verifyAttacheGroupScopes").getOutcome());

		String xml = Files.readString(tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml"));
		assertFalse(libraryBlock(xml, "gson").contains("group="));
		assertEquals(1, xml.split("artifact-id=\"gson\"", -1).length - 1);
		assertTrue(libraryBlock(xml, "commons-text").contains("group=\"text-tools\""));
		assertTrue(libraryBlock(xml, "commons-text").contains("relocated-pattern=\"example.libs.text\""));
		assertTrue(xml.contains("artifact-id=\"commons-lang3\" version=\"3.17.0\" skip-if-present=\"true\" isolated=\"false\" resolve-transitive-dependencies=\"false\" group=\"text-tools\""));
		assertTrue(xml.contains("artifact-id=\"commons-lang3\" version=\"3.17.0\" skip-if-present=\"true\" isolated=\"false\" resolve-transitive-dependencies=\"false\" group=\"lang\""));
	}

	@Test
	void fillsAFolderWithEveryLibraryAnotherProjectTakes() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":module")

				dependencyResolutionManagement {
				    repositories {
				        maven(uri("%s")) { metadataSources { artifact() } }
				        mavenCentral()
				    }
				}
				""".formatted(Path.of(System.getProperty("attache.test.resolverRepository")).toUri()));
		writeFile("module/build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}

				dependencies {
				    attache("org.apache.commons:commons-text:1.12.0")
				}

				attache {
				    transitive.set(true)
				    group("json") {
				        library("com.google.code.gson:gson:2.13.2") { transitive.set(false) }
				    }
				}
				""");
		writeFile("build.gradle.kts", """
				val libraries by configurations.creating

				dependencies {
				    libraries(project(":module", "attacheLibraryFolderElements"))
				}

				tasks.register<Sync>("collect") {
				    from(libraries)
				    into(layout.buildDirectory.dir("collected"))
				}
				""");

		GradleRunner runner = GradleRunner.create().withProjectDir(tempDir.toFile()).withPluginClasspath().withArguments("collect");
		assertEquals(SUCCESS, runner.build().task(":module:attacheLibraryFolder").getOutcome());
		assertEquals(UP_TO_DATE, runner.build().task(":module:attacheLibraryFolder").getOutcome());

		String resolver = "me/whereareiam/attache-resolver/%1$s/attache-resolver-%1$s.jar".formatted(System.getProperty("attache.test.version"));
		assertEquals(Set.of(
				"org/apache/commons/commons-text/1.12.0/commons-text-1.12.0.jar",
				"org/apache/commons/commons-lang3/3.14.0/commons-lang3-3.14.0.jar",
				"com/google/code/gson/gson/2.13.2/gson-2.13.2.jar",
				"org/ow2/asm/asm/9.9/asm-9.9.jar",
				"org/ow2/asm/asm-commons/9.9/asm-commons-9.9.jar",
				"me/lucko/jar-relocator/1.9/jar-relocator-1.9.jar",
				"xyz/wagyourtail/jvmdowngrader/jvmdowngrader-java-api/2.0.1/jvmdowngrader-java-api-2.0.1.jar",
				resolver
		), filesOf(tempDir.resolve("build/collected")));
	}

	@Test
	void rejectsInvalidGroupName() throws Exception {
		writeFile("settings.gradle.kts", "rootProject.name = \"fixture\"\n");
		writeFile("build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				attache {
				    group("my group") {}
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.buildAndFail();

		assertTrue(result.getOutput().contains("Attache group name must start with a letter or digit"));
	}

	@Test
	void rejectsUnsupportedProjectDependencies() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":child")
				""");
		writeFile("child/build.gradle.kts", "");
		writeFile("build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(project(":child"))
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.buildAndFail();

		assertTrue(result.getOutput().contains("Attache configuration does not support project dependencies"));
	}

	@Test
	void appliesProjectLevelTransitiveDefaultAndAllowsLibraryOverride() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("commonsText", "org.apache.commons:commons-text:1.12.0")
				            library("slf4jSimple", "org.slf4j:slf4j-simple:2.0.16")
				        }
				    }
				}
				""");

		writeFile("build.gradle.kts", """
					import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
					
					plugins {
					    `java-library`
					    id("me.whereareiam.attache")
					}
					
					dependencies {
					    attache(libs.commonsText)
					    attache(libs.slf4jSimple)
					}
					
					extensions.configure<AttacheExtension>("attache") {
					    transitive.set(true)
					
					    library(libs.slf4jSimple) {
					        transitive.set(false)
					    }
					}
					""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());

		Path descriptor = tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml");
		String xml = Files.readString(descriptor);
		// The descriptor lists what Gradle resolved: commons-text with commons-lang3, which it depends on, and slf4j-simple
		// without slf4j-api, since that library is not transitive.
		assertTrue(xml.contains("artifact-id=\"commons-text\" version=\"1.12.0\""));
		assertTrue(xml.contains("artifact-id=\"commons-lang3\" version=\"3.14.0\""));
		assertTrue(xml.contains("artifact-id=\"slf4j-simple\" version=\"2.0.16\""));
		assertFalse(xml.contains("artifact-id=\"slf4j-api\""));
		assertFalse(xml.contains("resolve-transitive-dependencies=\"true\""));
	}

	@Test
	void writesRelocationsForEveryLibraryToTheDescriptor() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("gson", "com.google.code.gson:gson:2.13.2")
				        }
				    }
				}
				""");

		writeFile("build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
				
				plugins {
				    `java-library`
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(libs.gson)
				}
				
				extensions.configure<AttacheExtension>("attache") {
				    relocate("net{}kyori{}adventure", "example.libs.adventure")
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, result.task(":generateAttacheDescriptor").getOutcome());

		Path descriptor = tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml");
		AttacheDescriptorFragment fragment = AttacheDescriptorCodec.decode(Files.newInputStream(descriptor));
		assertEquals(1, fragment.getRelocations().size());
		assertEquals("net{}kyori{}adventure", fragment.getRelocations().get(0).getPattern());
		assertEquals("example.libs.adventure", fragment.getRelocations().get(0).getRelocatedPattern());
		assertTrue(fragment.getLibraries().get(0).getRelocations().isEmpty());
	}

	@Test
	void marksOnlyTheLibrariesGradleTookFromMavenLocal() throws Exception {
		writeMavenLocalFixture("mavenLocal()");
		publishLibrary("registry", "published");
		publishLibrary("local", "in-development");

		String xml = descriptorWithMavenLocal("local");

		assertTrue(libraryBlock(xml, "in-development").contains("maven-local=\"true\""));
		assertFalse(libraryBlock(xml, "published").contains("maven-local"));
	}

	@Test
	void writesTheSameDescriptorWithEveryLocalRepository() throws Exception {
		writeMavenLocalFixture("mavenLocal()");
		publishLibrary("registry", "published");
		publishLibrary("first", "in-development");
		publishLibrary("second", "in-development");

		String first = descriptorWithMavenLocal("first");
		String second = descriptorWithMavenLocal("second");

		assertEquals(first, second);
		assertFalse(first.contains("file:"));
	}

	@Test
	void marksNothingWhenGradleTookNothingFromMavenLocal() throws Exception {
		publishLibrary("registry", "published");
		publishLibrary("registry", "in-development");

		writeMavenLocalFixture("mavenLocal()");
		String withSetting = descriptorWithMavenLocal("empty");
		writeMavenLocalFixture("");
		String withoutSetting = descriptorWithMavenLocal("empty");

		assertFalse(withSetting.contains("maven-local"));
		assertEquals(withoutSetting, withSetting);
	}

	@Test
	void marksNothingWithoutTheSetting() throws Exception {
		writeMavenLocalFixture("");
		publishLibrary("registry", "published");
		publishLibrary("local", "in-development");

		assertFalse(descriptorWithMavenLocal("local").contains("maven-local"));
	}

	@Test
	void regeneratesDescriptorWhenVersionCatalogDependencyChanges() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				}
				""");
		writeFile("gradle/libs.versions.toml", """
				[versions]
				commonsLang = "3.14.0"
				
				[libraries]
				commonsLang = { group = "org.apache.commons", name = "commons-lang3", version.ref = "commonsLang" }
				""");
		writeFile("build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(libs.commonsLang)
				}
				""");

		BuildResult first = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, first.task(":generateAttacheDescriptor").getOutcome());

		writeFile("gradle/libs.versions.toml", """
				[versions]
				commonsLang = "3.17.0"
				
				[libraries]
				commonsLang = { group = "org.apache.commons", name = "commons-lang3", version.ref = "commonsLang" }
				""");

		BuildResult second = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments("generateAttacheDescriptor")
				.build();

		assertNotEquals(UP_TO_DATE, second.task(":generateAttacheDescriptor").getOutcome());

		Path descriptor = tempDir.resolve("build/generated/resources/attache/META-INF/attache/fixture/attache.xml");
		String xml = Files.readString(descriptor);
		assertTrue(xml.contains("version=\"3.17.0\""));
		assertFalse(xml.contains("version=\"3.14.0\""));
	}

	@Test
	void usesNestedProjectDirectoryForDescriptorPathWhenGradlePathIsFlattened() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				
				include(":platform-velocity-bootstrap")
				project(":platform-velocity-bootstrap").projectDir = file("platform/velocity/bootstrap")
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("commonsLang", "org.apache.commons:commons-lang3:3.17.0")
				        }
				    }
				}
				""");
		writeFile("platform/velocity/bootstrap/build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(libs.commonsLang)
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments(":platform-velocity-bootstrap:generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, result.task(":platform-velocity-bootstrap:generateAttacheDescriptor").getOutcome());
		assertTrue(Files.exists(
				tempDir.resolve("platform/velocity/bootstrap/build/generated/resources/attache/META-INF/attache/platform/velocity/bootstrap/attache.xml")
		));
		assertFalse(Files.exists(
				tempDir.resolve("platform/velocity/bootstrap/build/generated/resources/attache/META-INF/attache/platform-velocity-bootstrap/attache.xml")
		));
	}

	@Test
	void inheritsRootProjectDefaultsAndAllowsSubprojectOverrides() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":module")
				
				dependencyResolutionManagement {
				    repositories {
				        mavenCentral()
				    }
				
				    versionCatalogs {
				        create("libs") {
				            library("commonsText", "org.apache.commons:commons-text:1.12.0")
				            library("slf4jSimple", "org.slf4j:slf4j-simple:2.0.16")
				        }
				    }
				}
				""");
		writeFile("build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
				
				plugins {
				    id("me.whereareiam.attache")
				}
				
				extensions.configure<AttacheExtension>("attache") {
				    addMavenCentral.set(false)
				    transitive.set(true)
				    repository("https://repo.example.com/shared")
				}
				""");
		writeFile("module/build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
				
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache(libs.commonsText)
				    attache(libs.slf4jSimple)
				}
				
				extensions.configure<AttacheExtension>("attache") {
				    library(libs.slf4jSimple) {
				        transitive.set(false)
				    }
				
				    repository("https://repo.example.com/module")
				}
				""");

		BuildResult result = GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments(":module:generateAttacheDescriptor")
				.build();

		assertEquals(SUCCESS, result.task(":module:generateAttacheDescriptor").getOutcome());

		Path descriptor = tempDir.resolve("module/build/generated/resources/attache/META-INF/attache/module/attache.xml");
		String xml = Files.readString(descriptor);
		assertTrue(xml.contains("<repository>https://repo.example.com/shared</repository>"));
		assertTrue(xml.contains("<repository>https://repo.example.com/module</repository>"));
		assertTrue(xml.contains("add-maven-central=\"false\""));
		assertFalse(xml.contains("<repository>https://repo1.maven.org/maven2/</repository>"));
		// The root's transitive default reaches commons-lang3 through commons-text; the module's override keeps slf4j-api out.
		assertTrue(xml.contains("artifact-id=\"commons-lang3\" version=\"3.14.0\""));
		assertFalse(xml.contains("artifact-id=\"slf4j-api\""));
	}

	@Test
	void writesTheDescriptorsOfSubprojectsThatEachLoadThePlugin() throws Exception {
		publishLibrary("registry", "first");
		publishLibrary("registry", "second");
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":common", ":mod")
				
				dependencyResolutionManagement {
				    repositories {
				        maven(rootDir.resolve("registry"))
				    }
				}
				""");
		writeFile("build.gradle.kts", """
				gradle.projectsEvaluated {
				    check(project.extensions.findByName("attache") == null) { "The root project never applied the plugin" }
				}
				""");
		writeFile("common/build.gradle.kts", loadingThePlugin() + """
				dependencies {
				    "attache"("example.test:first:1.0.0")
				}
				""");
		writeFile("mod/another-plugin/another.txt", "");
		writeFile("mod/build.gradle.kts", loadingThePlugin("another-plugin") + """
				dependencies {
				    "attache"("example.test:second:1.0.0")
				}
				""");

		GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withArguments("generateAttacheDescriptor")
				.build();

		assertEquals("first", descriptorOf("common").getLibraries().get(0).getArtifactId());
		assertEquals("second", descriptorOf("mod").getLibraries().get(0).getArtifactId());
	}

	@Test
	void inheritsEverySharedSettingOfARootProjectThatAppliesThePlugin() throws Exception {
		publishLibrary("registry", "published");
		publishLibrary("local", "in-development", "published");
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":module")
				
				dependencyResolutionManagement {
				    repositories {
				        mavenLocal()
				        maven(rootDir.resolve("registry"))
				    }
				}
				""");
		writeFile("build.gradle.kts", loadingThePlugin() + """
				extensions.configure<AttacheExtension>("attache") {
				    transitive.set(true)
				    addMavenCentral.set(false)
				    mavenLocal()
				    repository("https://repo.example.com/shared")
				}
				""");
		writeFile("module/another-plugin/another.txt", "");
		writeFile("module/build.gradle.kts", loadingThePlugin("another-plugin") + """
				dependencies {
				    "attache"("example.test:in-development:1.0.0")
				}
				""");

		GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withArguments(":module:generateAttacheDescriptor", "-Dmaven.repo.local=" + tempDir.resolve("local"))
				.build();

		AttacheDescriptorFragment descriptor = descriptorOf("module");
		assertFalse(descriptor.isAddMavenCentral());
		assertEquals(Set.of("https://repo.example.com/shared"), descriptor.getRepositories());
		// The declared library brings the published one, and only what came from the local repository is marked.
		assertEquals(Map.of("in-development", true, "published", false), descriptor.getLibraries().stream()
				.collect(Collectors.toMap(AttacheDescriptorLibrary::getArtifactId, AttacheDescriptorLibrary::isMavenLocal)));
	}

	@Test
	void inheritsFromARootProjectThatAppliesThePluginAfterItsSubprojects() throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":module")
				""");
		writeFile("module/build.gradle.kts", "");
		writeFile("build.gradle.kts", """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
				
				plugins {
				    id("me.whereareiam.attache") apply false
				}
				
				subprojects {
				    apply(plugin = "java")
				    apply(plugin = "me.whereareiam.attache")
				}
				
				apply(plugin = "me.whereareiam.attache")
				
				extensions.configure<AttacheExtension>("attache") {
				    repository("https://repo.example.com/shared")
				}
				""");

		GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments(":module:generateAttacheDescriptor")
				.build();

		assertEquals(Set.of("https://repo.example.com/shared"), descriptorOf("module").getRepositories());
	}

	/**
	 * The start of a build script that applies the plugin from its own project's class path, as a {@code plugins} block
	 * naming the plugin's version does. Gradle then loads the plugin once for each class path, so projects with different
	 * other plugins get classes of their own. TestKit's {@code withPluginClasspath()} loads it once for the whole build.
	 */
	private static String loadingThePlugin(String... otherPlugins) {
		Stream<String> plugin = GradleRunner.create().withPluginClasspath().getPluginClasspath().stream().map(File::getPath);
		String classpath = Stream.concat(plugin, Stream.of(otherPlugins))
				.map(path -> '"' + path.replace('\\', '/') + '"')
				.collect(Collectors.joining(", "));

		return """
				import me.whereareiam.attache.plugin.gradle.extension.AttacheExtension
				
				buildscript {
				    dependencies {
				        classpath(files(%s))
				    }
				}
				
				apply(plugin = "java")
				apply(plugin = "me.whereareiam.attache")
				
				""".formatted(classpath);
	}

	/** A module that takes the setting from the root project and its libraries from the local repository or the registry. */
	private void writeMavenLocalFixture(String setting) throws Exception {
		writeFile("settings.gradle.kts", """
				rootProject.name = "fixture"
				include(":module")
				
				dependencyResolutionManagement {
				    repositories {
				        mavenLocal()
				        maven(rootDir.resolve("registry"))
				    }
				}
				""");
		writeFile("build.gradle.kts", """
				plugins {
				    id("me.whereareiam.attache")
				}
				
				attache {
				    %s
				}
				""".formatted(setting));
		writeFile("module/build.gradle.kts", """
				plugins {
				    java
				    id("me.whereareiam.attache")
				}
				
				dependencies {
				    attache("example.test:published:1.0.0")
				    attache("example.test:in-development:1.0.0")
				}
				""");
	}

	/** Publishes a library, with the libraries it depends on, into a Maven repository in a folder of the fixture. */
	private void publishLibrary(String repository, String artifactId, String... dependencies) throws Exception {
		String path = repository + "/example/test/" + artifactId + "/1.0.0/" + artifactId + "-1.0.0";
		String declared = Stream.of(dependencies)
				.map(dependency -> "<dependency><groupId>example.test</groupId><artifactId>" + dependency + "</artifactId><version>1.0.0</version></dependency>")
				.collect(Collectors.joining());
		writeFile(path + ".pom", """
				<project>
				  <modelVersion>4.0.0</modelVersion>
				  <groupId>example.test</groupId>
				  <artifactId>%s</artifactId>
				  <version>1.0.0</version>
				  <dependencies>%s</dependencies>
				</project>
				""".formatted(artifactId, declared));
		writeFile(path + ".jar", artifactId);
	}

	/** The module's descriptor, built with a folder of the fixture as the machine's local Maven repository. */
	private String descriptorWithMavenLocal(String repository) throws Exception {
		GradleRunner.create()
				.withProjectDir(tempDir.toFile())
				.withPluginClasspath()
				.withArguments(":module:generateAttacheDescriptor", "-Dmaven.repo.local=" + tempDir.resolve(repository))
				.build();

		return Files.readString(tempDir.resolve("module/build/generated/resources/attache/META-INF/attache/module/attache.xml"));
	}

	/** The descriptor the build wrote for a subproject. */
	private AttacheDescriptorFragment descriptorOf(String subproject) throws Exception {
		Path descriptor = tempDir.resolve(subproject + "/build/generated/resources/attache/META-INF/attache/" + subproject + "/attache.xml");
		try (InputStream content = Files.newInputStream(descriptor)) {
			return AttacheDescriptorCodec.decode(content);
		}
	}

	/** The paths of a folder's files, relative to it. */
	private static Set<String> filesOf(Path folder) throws Exception {
		try (Stream<Path> files = Files.walk(folder)) {
			return files.filter(Files::isRegularFile)
					.map(file -> folder.relativize(file).toString().replace(File.separatorChar, '/'))
					.collect(Collectors.toSet());
		}
	}

	private void writeFile(String relativePath, String content) throws Exception {
		Path file = tempDir.resolve(relativePath);
		Files.createDirectories(file.getParent());
		Files.writeString(file, content);
	}

	private String libraryBlock(String xml, String artifactId) {
		String marker = "<library";
		int start = xml.indexOf(marker);
		while (start >= 0) {
			int tagEnd = xml.indexOf('>', start);
			assertTrue(tagEnd >= 0, "Missing end of library start tag for " + artifactId);
			String header = xml.substring(start, tagEnd);
			if (header.contains("artifact-id=\"" + artifactId + '"')) {
				if (header.endsWith("/")) {
					return header;
				}

				int end = xml.indexOf("</library>", tagEnd);
				assertTrue(end >= 0, "Missing end of artifact block for " + artifactId);
				return xml.substring(start, end);
			}
			start = xml.indexOf(marker, tagEnd);
		}

		assertTrue(start >= 0, "Missing artifact block for " + artifactId);
		return "";
	}
}
