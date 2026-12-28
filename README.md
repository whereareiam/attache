# Attache

A runtime dependency management library for Java applications, particularly suited for Minecraft server plugins and
standalone applications.

## Overview

Attache allows you to download, cache, relocate, and load dependencies at runtime. This is particularly useful for:

- Reducing plugin file sizes by not bundling dependencies
- Avoiding conflicts between different versions of the same library
- Managing dependencies dynamically

## Features

- **Runtime Dependency Loading**: Download and load Maven artifacts at runtime
- **Relocation Support**: Relocate packages to avoid conflicts using jar-relocator
- **Multiple Platforms**: Support for standalone Java applications, Bukkit-family plugins, BungeeCord plugins, Velocity plugins and NeoForge mods
- **Repository Management**: Support for Maven Central, Maven Local, custom repositories, and more
- **Isolated Class Loading**: Load libraries in isolated class loaders when needed
- **Checksum Verification**: Verify downloaded libraries with SHA-256 checksums
- **Retried Downloads**: Ask the other repositories first, then try again after a timeout, a connection error or a failing server; a library that still fails names every address and its reason
- **Older Javas**: Downgrade libraries, and the plugin itself through a bootstrap, for the Java running

## Installation

### Gradle

Add the repository:

```gradle
repositories {
    maven("https://maven.whereareiam.me/release")
}
```

Add the dependency for your platform:

**For Standalone Applications:**

```gradle
dependencies {
    implementation("me.whereareiam:attache-standalone:VERSION")
}
```

**For Spring Boot (auto-configures a StandaloneLibraryManager):**

```gradle
dependencies {
	implementation("me.whereareiam:attache-spring:VERSION")
}
```

**For Paper Plugins:**

```gradle
dependencies {
    implementation("me.whereareiam:attache-paper:VERSION")
}
```

**For BungeeCord Plugins:**

```gradle
dependencies {
    implementation("me.whereareiam:attache-bungeecord:VERSION")
}
```

**Remember to shade and relocate Attache to avoid conflicts:**

```gradle
plugins {
    id("com.gradleup.shadow") version "9.3.0"
}

tasks.shadowJar {
    relocate("me.whereareiam.attache", "your.package.libs.attache")
}
```

### Gradle Plugin

Attache can also generate runtime descriptor fragments directly from your build.

Attache's Gradle plugins are published in the same repository as its modules. Gradle has to look there for plugins too:

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        maven("https://maven.whereareiam.me/release")
        gradlePluginPortal()
    }
}
```

Apply the plugin:

```gradle
plugins {
    id("me.whereareiam.attache") version "VERSION"
}
```

Declare Attache-managed libraries through dependency buckets:

```kotlin
dependencies {
    attache(libs.guice)
    attache(libs.configura)
    attacheOnly(libs.jedis)
}
```

`attache` and `attacheApi` libraries are compiled against (`attacheApi` also by the project's consumers); `attacheOnly`
ones only load at runtime. None of them is packaged or put on the runtime class path, since Attache loads them. Tests
compile against every declared library, grouped ones included, and run with them on their class path, since tests
usually run outside Attache. A project whose tests run inside the application, which loads the libraries through
Attache (NeoForge's unit tests in a loaded game), leaves them off the test runtime with
`attache { librariesOnTestRuntime.set(false) }`.

The descriptor lists what Gradle resolves for the declared libraries: every jar they bring, at the version Gradle chose
with its conflict resolution, platforms and constraints, so the application loads what the build was tested with and
never resolves them again. A library's `transitive` switch and `excludeTransitive` shape that resolution, and the jars a
library brings take its repositories, relocations and isolation. When descriptors of one application list a library at
several versions, the newest loads, and the libraries released together with it load at that version too: if one mod
brings `configura-common` 3.1.0 and another one `comment` 3.0.0, which was made for `configura-common` 3.0.0, `comment`
loads at 3.1.0. Attache knows such libraries by their published records, in which each names the other at exactly its own
version. A library that was never published at the newer version stays at its own, and the log says so.

Use the `attache {}` block only for Attache-specific metadata:

```kotlin
attache {
    transitive.set(true)

    mavenLocal()
    repository("https://maven.whereareiam.me/release")
    repository("https://maven.whereareiam.me/development")

    library(libs.guice) {
        relocate("com{}google{}inject", "me.whereareiam.identica.library.guice")
        relocate("com{}google{}common", "me.whereareiam.identica.library.guava")
    }

    library(libs.jedis) {
        transitive.set(false)
    }
}
```

`excludeTransitive` leaves an artifact out of a library's transitive dependencies, as a Maven exclusion does: the excluded artifact is not downloaded and neither are the dependencies it brings in. A dependency of the excluded artifact is still downloaded when another dependency of the library needs it too. Exclude an artifact your application already ships in another version, so its own dependencies do not arrive next to yours:

```kotlin
attache {
    library(libs.strata.adapter.configura) {
        excludeTransitive("me.whereareiam", "configura")
    }
}
```

`relocate` directly in the `attache {}` block relocates a package in every library the application's descriptors declare, including those other projects of the build declare, and in their transitive dependencies. Use it for a package the application shades and relocates itself, so every downloaded library refers to the shaded classes by their relocated name. A library's own relocation of the same package takes precedence, and two descriptors may not relocate one package to different names:

```kotlin
attache {
    relocate("net{}kyori{}adventure", "me.example.libs.adventure")
}
```

A library the server already provides is still taken from the server while no relocation renames anything in the server's
copy. Attache looks into that copy for the relocated packages: one that holds or uses them has the wrong names, so the
library is downloaded and relocated, and so is one whose copy Attache cannot read as a jar file. This holds for the
relocations of a single library and for transitive dependencies too.

Libraries that only some installations need, such as the driver of one database, go in a named group. A grouped library is downloaded only when the application asks for its group at runtime, and declaring it in a group also adds it as a dependency:

```kotlin
attache {
    group("postgres") {
        library(libs.postgresql)
    }

    group("sqlite") {
        library(libs.sqlite.jdbc)
    }
}
```

`mavenLocal()` lets a server on your own machine load libraries you published only there, for example with
`publishToMavenLocal`. Gradle has to look there too, so add it where your build names its repositories:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}
```

The descriptor marks each library Gradle took from the local Maven repository and names no folder. A server looks for a
marked library in the local Maven repository of the machine it runs on first, then in the other repositories; it does
not look there for the other libraries. A jar built where nothing is published locally, such as on a build server, has
no marks, so its libraries come from the other repositories on every machine.

Both while building and on the server, Attache takes the folder named by the system property `maven.repo.local` as the
local Maven repository, otherwise `~/.m2/repository`. If you build with `-Dmaven.repo.local=...`, start the server with
the same option. Attache does not read Maven's `settings.xml`, so a library Gradle took from a folder set there is not
marked.

A server keeps the jars it has loaded. After publishing the same version again, delete the server's copy from Attache's
save directory, or use a `-SNAPSHOT` version, which a server fetches at every start.

In a build with several projects, apply the plugin in each project that declares libraries. To share settings between
them, apply it in the root project too: what the root project sets for `transitive`, `addMavenCentral`, `mavenLocal()`
and `repository(...)` is the default of every subproject that applies the plugin. A subproject can set its own values,
and its repositories are added to the shared ones. Only these four settings are shared.

```kotlin
// build.gradle.kts of the root project
plugins {
    id("me.whereareiam.attache") version "VERSION"
}

attache {
    transitive.set(true)
    repository("https://maven.whereareiam.me/release")
}
```

The plugin writes one descriptor fragment per Gradle project to a path derived from the project's directory relative to the repository root:

```text
META-INF/attache/<project-path>/attache.xml
```

Examples:

```text
project(":identica-common")
-> META-INF/attache/identica-common/attache.xml

project(":identica-provider:provider-premium:premium")
-> META-INF/attache/identica-provider/provider-premium/premium/attache.xml
```

#### A folder with every library

`./gradlew attacheLibraryFolder` fills `build/attache/libraries` with every library the project declares, the libraries of
its groups included, laid out as Attache keeps them. An application that starts with a copy of it as its save directory
downloads none of them. Use it for tests that start many servers, or for a server without internet access.

The folder also holds what Attache needs for its own work: its dependency resolver, and the tools that relocate
libraries and downgrade them for an older Java. Gradle takes them from your build's repositories, so list Attache's
repository there next to Maven Central. Attache still fetches `-SNAPSHOT` libraries at every start.

Another project of the build takes the folder through `attacheLibraryFolderElements`. This one collects the libraries of
every project that declares some:

```kotlin
val libraries = configurations.create("libraries")

rootProject.subprojects {
    val path = path
    pluginManager.withPlugin("me.whereareiam.attache") {
        libraries.dependencies.add(dependencies.project(path, "attacheLibraryFolderElements"))
    }
}

tasks.register<Sync>("collectLibraries") {
    from(libraries)
    into(layout.buildDirectory.dir("libraries"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
```

At runtime, Attache managers can scan `META-INF/attache/**/attache.xml`, merge all discovered fragments, and load the declared libraries when `loadDescriptors()` is called.

## Usage

### Basic Example (Standalone)

```java
import me.whereareiam.attache.common.logging.adapter.JDKLoggingHelper;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.platform.standalone.StandaloneLibraryManager;

import java.nio.file.Paths;
import java.util.logging.Logger;

public class Example {
	public static void main(String[] args) {
		// Create library manager
		StandaloneLibraryManager libraryManager = new StandaloneLibraryManager(
				new JDKLoggingHelper(Logger.getLogger("Attache")),
				Paths.get(".")
		);

		// Add Maven Central
		libraryManager.addMavenCentral();

		// Define and load a library
		LibraryRequest library = LibraryRequest.builder()
				.groupId("com{}google{}code{}gson")  // "{}" is replaced with "."
				.artifactId("gson")
				.version("2.10.1")
				.relocation(RelocationRule.builder()
						.pattern("com{}google{}gson")
						.relocatedPattern("your{}package{}libs{}gson")
						.build())
				.build();

		// Load the library
		libraryManager.loadLibrary(library);
	}
}
```

### Paper Plugin Example

```java
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.platform.paper.PaperLibraryManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HexFormat;

public class MyPlugin extends JavaPlugin {
	@Override
	public void onEnable() {
		// Create library manager
		PaperLibraryManager libraryManager = new PaperLibraryManager(this);

		// Add Maven Central
		libraryManager.addMavenCentral();

		// Load dependencies
		LibraryRequest library = LibraryRequest.builder()
				.groupId("org{}slf4j")
				.artifactId("slf4j-api")
				.version("2.0.9")
				.relocation(RelocationRule.builder()
						.pattern("org{}slf4j")
						.relocatedPattern("your{}plugin{}libs{}slf4j")
						.build())
				// The SHA-256 of the library's jar
				.checksum(HexFormat.of().parseHex("0818930dc8d7debb403204611691da58e49d42c50b6ffcfdce02dadb7c3c2b6c"))
				.build();

		libraryManager.loadLibrary(library);
	}
}
```

### BungeeCord Plugin Example

```java
import me.whereareiam.attache.platform.bungeecord.BungeeCordLibraryManager;
import net.md_5.bungee.api.plugin.Plugin;

public final class MyProxyPlugin extends Plugin {
	@Override
	public void onEnable() {
		BungeeCordLibraryManager libraryManager = new BungeeCordLibraryManager(this);
		libraryManager.addMavenCentral();
		libraryManager.loadDescriptors();
	}
}
```

### NeoForge

On NeoForge, Attache is not bundled into a mod: a server installs `me.whereareiam:attache-neoforge` in its `mods/`
folder, and every mod that carries Attache descriptors gets its libraries from it. One jar serves every NeoForge from
Minecraft 1.21.1 on, the loader on ModLauncher (1.21.1) as well as the one that replaced it (1.21.11 and 26.x).
NeoForge fixes the classes the game can load before any mod runs, so the libraries are handed over while it is still
looking for mods: Attache's locator reads the descriptors of the jars in `mods/` (and, in a development run, of the
class path), downloads the libraries into `<game>/attache/`, and gives them to NeoForge's jar-in-jar selection as one
library that nests them all. NeoForge then loads one version of every library across what all mods nest and what
Attache brings, as it does for nested jars. A library the game itself ships (Guava, Gson, a client's ICU4J) is left
out, at any version.

```kotlin
// the mod's build: declare its libraries to Attache, nothing to shade or relocate
plugins { id("me.whereareiam.attache") version "VERSION" }

dependencies {
    attache(libs.guice)
    attacheApi(libs.configura)
}

// a development run (ModDevGradle) gets the locator on its launch class path
dependencies {
    "additionalRuntimeClasspath"("me.whereareiam:attache-neoforge:VERSION")
}
```

A library that NeoForge loads as a plain jar is one every mod sees. A library whose code uses the game's classes names
itself a game library in its manifest (`FMLModType: GAMELIBRARY`). Unit tests that run in a loaded game have the
locator in `neoForgeTestLibraries` and leave the libraries off their class path (`attache {
librariesOnTestRuntime.set(false) }`).

### Zero-Config Runtime Loading

When your jar contains Gradle-generated Attache descriptors, trigger descriptor loading explicitly after creating the manager:

```java
VelocityLibraryManager libraryManager = new VelocityLibraryManager(proxyServer, pluginContainer, logger, dataPath, ".libraries");
libraryManager.loadDescriptors();
```

Calling `loadDescriptors()` will:

- discover all `META-INF/attache/**/attache.xml` fragments on the classpath
- merge repositories, relocations and library definitions
- resolve the transitive dependencies of the libraries declared outside any group as one dependency graph
- download and load those libraries and their dependencies

One graph means every artifact loads in one version, as Maven resolves a project: the version nearest to a declared library wins, and a declared library wins over any other version of itself, so declaring a library pins its version. A dependency still loads the way each library that needs it loads, with that library's relocations and class loader, so it may load more than once, relocated differently. Two libraries that resolve transitive dependencies may not declare different versions of one artifact. Each `loadGroups` call resolves the libraries of its groups as one graph of their own.

`loadDescriptors()` leaves out libraries declared in a group. Load a group once you know it is needed, for example after reading which database is configured:

```java
libraryManager.loadDescriptors();
libraryManager.loadGroups(config.databaseType());
```

`loadGroups` skips libraries that are already loaded and throws `IllegalArgumentException` for a group that no descriptor declares.

A manager reads the descriptors of its class loader, the class loader's parents, the thread's context class loader and its own jar. A part of an application with a class loader of its own, such as an add-on loaded in a child class loader, would read the application's descriptors as well and load its libraries again. Give that part's manager its own jar as the only source before loading:

```java
LibraryManager addonLibraries = new StandaloneLibraryManager(logging, dataDirectory, "libraries", addonClassLoader);
addonLibraries.setDescriptorSources(List.of(addonJar.toUri().toURL()));
addonLibraries.loadDescriptors();
```

Libraries the application's class loader already provides are still skipped where the request allows it and no
relocation renames anything in the copy it provides. A copy Attache relocated does not count: a relocated jar leaves out
the artifact's Maven records (`META-INF/maven/`), so a library one descriptor relocates and another loads as it is is
loaded both ways.

For BungeeCord plugins, avoid declaring the same artifacts in Bungee's native `libraries` block and in Attache-managed descriptors at the same time. Let one system own each dependency to avoid duplicate loading and version ambiguity.

### Spring Boot Example (auto-configuration)

Configure in `application.yml`:

```yaml
attache:
  library-path: ".libraries" # optional; defaults to .libraries relative to working dir
  repositories:
    - https://repo.maven.apache.org/maven2/
  libraries:
    - groupId: org{}slf4j
      artifactId: slf4j-api
      version: 2.0.16
      isolated: true
      skipIfPresent: false # Spring Boot ships slf4j-api, so Attache would skip it otherwise
```

Inject the managed `StandaloneLibraryManager` to add more libraries at runtime:

```java
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.platform.standalone.StandaloneLibraryManager;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class ExtraLibrariesLoader {
	private final StandaloneLibraryManager attache;

	ExtraLibrariesLoader(StandaloneLibraryManager attache) {
		this.attache = attache;
	}

	@EventListener(ApplicationReadyEvent.class)
	public void loadExtra() {
		attache.loadLibrary(
				LibraryRequest.builder()
						.groupId("org{}apache{}commons")
						.artifactId("commons-lang3")
						.version("3.14.0")
						.build()
		);
	}
}
```

### Advanced Features

#### Custom Repositories

```java
libraryManager.addRepository("https://repo.example.com/maven/");
```

#### Maven Local

```java
libraryManager.addMavenLocal();
```

`addMavenLocal()` makes the manager look for every library in the local Maven repository of the machine the application
runs on. It honors the `maven.repo.local` system property first and otherwise uses `~/.m2/repository`.

To look there for one library only, set `mavenLocal(true)` on its `LibraryRequest`: the local Maven repository is then
asked for that library before every other one. If the [Gradle plugin](#gradle-plugin) declares your libraries, its
`mavenLocal()` does this for the libraries the build took from there.

#### Isolated Class Loading

```java
LibraryRequest library = LibraryRequest.builder()
		.groupId("com{}example")
		.artifactId("library")
		.version("1.0.0")
		.isolated(true)
		.loader("my-isolated-loader")
		.build();
```

#### Fallback Repositories

```java
LibraryRequest library = LibraryRequest.builder()
		.groupId("com{}example")
		.artifactId("library")
		.version("1.0.0")
		.repository("https://primary-repo.com/")
		.fallbackRepository(Repositories.MAVEN_CENTRAL)
		.build();
```

#### Library Transformers

A `LibraryTransformer` changes a library jar after Attache downloaded and relocated it and before it is loaded,
for example to rewrite its bytecode for an older Java runtime. Attache does not know what a transformer does; it
runs the registered transformers in order and keeps their results in the save directory:

```java
libraryManager.registerLibraryTransformer(new LibraryTransformer() {
	@Override
	public @NotNull String getId() {
		return "downgrade";
	}

	@Override
	public @NotNull String getVersion() {
		return "1";
	}

	@Override
	public boolean appliesTo(@NotNull LibraryRequest library) {
		return !library.getGroupId().equals("me.example.tools");
	}

	@Override
	public @NotNull Path transform(@NotNull LibraryRequest library, @NotNull Path input, @NotNull Path output) throws IOException {
		if (!needsChange(input)) return input;

		rewrite(input, output);
		return output;
	}
});
libraryManager.loadDescriptors();
```

- A transformer writes the changed jar to `output` and returns it, or returns `input` when the jar needs no change.
- The transformed jar lies beside the downloaded one, named after the transformer's identifier and version. It is
  reused while the jar it was made from is unchanged, so a restart transforms nothing again; change the version
  whenever the transformer writes different bytes, and the libraries are transformed anew.
- Transformers apply to every library the manager downloads, isolated ones and the libraries Attache loads for
  itself, such as its relocator and resolver, so register them before loading libraries. A transformer that loads
  its own libraries through the same manager leaves them out in `appliesTo`.
- `loadLibrary(library, file)` loads the given file as it is.
- `getLibraryTransformers()` lists the registered transformers in order, so another manager can register the same ones.

#### Downgrading for an Older Java

`attache-downgrade` is the transformer that rewrites a library built for a newer Java than the one running, with
[JvmDowngrader](https://github.com/unimined/JvmDowngrader), so a plugin built for Java 21 also runs on a server on
Java 11. A library the running Java loads passes unchanged.

```kotlin
dependencies {
    implementation("me.whereareiam:attache-downgrade:<version>") // shaded into the plugin, with JvmDowngrader
}
```

```java
libraryManager.registerLibraryTransformer(new DowngradeTransformer(libraryManager));
libraryManager.loadDescriptors();
```

- It downloads JvmDowngrader's Java API stand-ins from Maven Central once a library needs them, relocated like the
  plugin's ASM when the plugin relocates it.
- A downgraded library carries the stand-ins it calls under a package of its own, beside the transformer.
- JvmDowngrader runs in a class loader of its own, found through `META-INF/services`: a plugin that relocates Attache
  merges its service files when it shades it, such as with Shadow's `mergeServiceFiles()`, so their names follow.

#### Transforming the Plugin Itself

A transformer changes the libraries Attache loads, not the plugin that loads them: the server has loaded the plugin's
classes before any of its code runs. Where the plugin must change with its libraries, such as a plugin built for Java
21 on a server on Java 11, a bootstrap starts first and loads the plugin's own jar through Attache, like a library,
through the same transformers. A plugin downgraded when it is built instead names newer Java types as an older Java
has them, such as `Map` for `SequencedMap`, while its libraries keep them, and a call between them fails.

The Gradle plugin `me.whereareiam.attache.bootstrap` builds the jar a server loads. It knows no platform: the
`bootstrap` configuration and source set hold what goes into that jar beside the plugin's own.

```kotlin
plugins {
    id("me.whereareiam.attache.bootstrap") version "<version>"
}

dependencies {
    bootstrap("me.whereareiam:attache-bukkit:<version>")      // the platform's bootstrap
    bootstrap("me.whereareiam:attache-downgrade:<version>")   // a transformer, registered because it is there
}

bootstrap {
    main.set("com.example.MyPlugin")   // or write META-INF/services/me.whereareiam.attache.bootstrap.Plugin yourself
    libraries.set(".libraries")        // the libraries' folder; lib by default
}
```

```yaml
# src/bootstrap/resources/plugin.yml
main: me.whereareiam.attache.platform.bukkit.BukkitBootstrap
```

```java
// src/main/java
import me.whereareiam.attache.platform.bukkit.BukkitLibraryManager;
import me.whereareiam.attache.platform.bukkit.BukkitPlugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

public final class MyPlugin implements BukkitPlugin {
	@Override
	public void load(@NotNull JavaPlugin plugin, @NotNull BukkitLibraryManager libraries) {
		libraries.addMavenCentral();
		libraries.loadDescriptors();
	}

	@Override
	public void enable() {
	}
}
```

- `src/bootstrap/resources` holds what the server reads from the jar, and `src/bootstrap/java` classes of your own
  that the server loads first; `src/main` is the plugin, compiled against what `bootstrap` brings.
- `bootstrapJar`, part of `assemble`, is the jar a server loads, with the plugin's own jar at
  `META-INF/attache/plugin.jar`: the `jar` task's, or the one `bootstrap { plugin.set(...) }` names, such as the
  `shadowJar` task's. It is a Shadow jar, so relocate in it what you relocate in the plugin's, Attache included.
- A bootstrap registers every transformer whose jar is in `bootstrap`: a transformer names its
  `LibraryTransformerFactory` in `META-INF/services`.
- The plugin's classes join the plugin's own class loader, so other plugins see them as before; the copy in the
  libraries' folder is replaced whenever the plugin's jar changes.
- Bukkit has a bootstrap, `BukkitBootstrap`: its servers span Javas from 11 on. Paper's plugin class loader reads
  classes only from the plugin's own jar, so a Paper or Velocity plugin is built for the Java its oldest server runs.

## Credits

**Attache is based on [Libby](https://github.com/AlessioDP/libby) and [Libby Maven Resolver](https://github.com/AlessioDP/libby-maven-resolver)** by AlessioDP and Byteflux.

We created Attache because Libby is no longer actively maintained, and we needed a maintained version with
customizations. Special thanks to:

- **[AlessioDP](https://github.com/AlessioDP)** and **[Byteflux](https://github.com/Byteflux)** for creating Libby
- **[Luck](https://github.com/lucko)** for [LuckPerms](https://github.com/lucko/LuckPerms)
  and [jar-relocator](https://github.com/lucko/jar-relocator), which inspired the dependency management approach

## License

Attache is licensed under the MIT License, maintaining compatibility with the original Libby license.

## Building

```bash
./gradlew build
```

## Contributing

Contributions are welcome! Please feel free to submit a Pull Request.
