# AGENTS.md

Attache downloads, verifies, relocates and loads Maven dependencies at runtime for Minecraft server plugins and
standalone Java applications, and ships a Gradle plugin that generates the descriptors it reads.

## Modules

- `attache-api`: public API: library and repository models, descriptors, resolution contracts.
- `attache-common`: shared runtime: library loading, class loaders, relocation, descriptor reading, logging, and
  the plugin's own jar a platform's bootstrap loads (`PluginJar`).
- `attache-resolver`: the isolated Maven resolver, shaded with Maven Resolver into one jar (`bundle`).
- `attache-launcher`: downloads and starts the resolver and initializes Attache.
- `attache-platform/platform-*`: `bukkit`, `paper`, `bungeecord`, `velocity`, `standalone`, `spring` and `neoforge`;
  each is published as `me.whereareiam:attache-<platform>`. `neoforge` is no library a mod bundles but the jar a
  server installs: NeoForge's locator (`AttacheLocator`), with the Attache runtime inside it (`bundle`), on Java 21.
  One jar serves Minecraft 1.21.1 (FML 4 on ModLauncher) and every later NeoForge (FML 10 and on): it is compiled
  against FML 4 and uses only what later loaders keep, never ModLauncher. It hands every mod's declared libraries to
  NeoForge's jar-in-jar selection, nested in one game library (`LibraryCarrier`), leaving out what the game ships
  (`GameLibraries`). `bukkit` also holds `BukkitBootstrap`, the plugin a server loads to have Attache load the
  plugin's own jar, and its contract `BukkitPlugin`.
- `attache-transformer/transformer-*`: library transformers a plugin ships when it needs them; each is published as
  `me.whereareiam:attache-<transformer>`. `downgrade` downgrades jars for an older Java with JvmDowngrader, which it
  runs in a class loader of its own above the JDK and calls through `Downgrader`, a service of that loader. A
  transformer names its `LibraryTransformerFactory` in `META-INF/services`, so a bootstrap registers it by itself.
- `attache-plugin/gradle`: the Gradle plugins `me.whereareiam.attache` and `me.whereareiam.attache.bootstrap`,
  published as `me.whereareiam:attache-gradle-plugin` with their plugin markers. `attacheLibraryFolder` lays out every
  library a project loads as the runtime keeps them; the runtime's own are `RuntimeLibrary` in `attache-api`, which
  both read. The bootstrap plugin builds the jar
  a server loads from the `bootstrap` configuration and source set and knows no platform.
- `build-logic/`: conventions: `library`, `bundle`, `platform`, `transformer`, `gradle-plugin`, `publication`, `toolchain`
  (Java 17 bytecode), `testing`.

The version comes from the `VERSION` environment variable and is `dev` without it. Every module is published to
`https://maven.whereareiam.me/<realm>` by `./gradlew publish`, including the Gradle plugin; there is no Gradle Plugin
Portal publication.

## Build and test

- `./gradlew build`: compiles, tests and packages every module; this is what pull request checks run.
- `./gradlew :attache-resolver:test` and similar for one module.
- Gradle runs on Java 25; the Gradle plugin compiles with a Java 17 toolchain.

## Pull requests and releases

Build each change in its own `feature/...` branch and merge it into `dev` through a pull request.
Publishing a release draft tags `dev`, publishes the Maven artifacts and the Gradle plugin, and attaches the jars.
A development build is started by hand on any branch and publishes the next release with the commits since the last one and its commit (`3.0.0-dev.17+a92e014`, devops'
`release/version/resolve`): to
Maven, and as a GitHub pre-release of that name with the jars and the changes since the previous pre-release (the
release categories of `.github/release-drafter.yml` under a development heading). Its steps come from
`whereareiam/devops` (`release/notes/compose`, `release/prerelease/create` and `release/files/attach`, the last one
shared with the release); the workflow token makes it, so it starts no release workflow and the release draft keeps
counting from the last release.

### Release notes

A merged pull request lands in the release draft as `* <title> ([#<number>](<url>))`, under the
category of its label. Readers are plugin and application developers.

- Titles use `Area: Description`, with a past-tense description of what changed for a user:
  `Introduced`, `Changed`, `Fixed`, `Removed`.
- Areas: `Resolver`, `Loading`, `Relocation`, `Repositories`, `Descriptors`, `Gradle`, `Bukkit`, `Paper`,
  `BungeeCord`, `Velocity`, `Standalone`, `Spring`, `NeoForge`. Add an area only for a new platform, plugin or capability users
  recognise by that name, and add it to this list in the same pull request.

| Label | Use for |
| --- | --- |
| `feature` | something new for users |
| `change` | changed behavior or API |
| `bug` | a fix for a bug that shipped in a release |
| `dependencies` | a library update |
| `skip-changelog` | refactors, build, CI, tests and documentation, and fixes of bugs that never shipped |

Add `major` next to the category when users must change their code or build on upgrade.

Text written by hand, the subtitle, the summary and upgrade notes, lives in `.github/release-notes.md`;
it replaces the draft's placeholders while its `version` matches the drafted version. The release
workflow stops while a placeholder is left.
