---
version: 2.0.0
---

# Attache 2.0.0 - Resolved Descriptors and NeoForge

Descriptors now list every jar Gradle resolved for the declared libraries, at the versions Gradle chose, and Attache loads that list without resolving it again; where descriptors disagree on a version, the newest loads. A NeoForge locator hands every mod's libraries to NeoForge, and Bukkit plugins can be nested in a bootstrap that downgrades them with their libraries for an older Java.

`LibraryManager#registerLibraryTransformer` lets an application change every library jar after Attache downloaded and relocated it and before it is loaded, for example to rewrite its bytecode for an older Java runtime. Attache keeps the transformed jars in its save directory, keyed by the transformer's identifier and version, so a restart reuses them and a new transformer version transforms them again.

A relocated library no longer hides the same library that another descriptor loads unrelocated: a relocated jar leaves out the artifact's Maven records, and jars relocated by an earlier version are relocated again.

## Upgrading

* Rebuild every project that declares libraries with Attache's Gradle plugin. Its descriptor now lists every jar Gradle resolved for them, at the version Gradle chose with its platforms and constraints, and Attache loads that list without resolving it again.
* When descriptors of one application list a library at several versions, the newest loads.
* Tests compile against and run with every declared library. A project whose tests run inside an application that loads the libraries through Attache sets `attache { librariesOnTestRuntime.set(false) }`.
* A platform manager that extends `BaseLibraryManager` implements `addToClasspath(LibraryRequest library, Path file)` instead of `addToClasspath(Path file)`.
