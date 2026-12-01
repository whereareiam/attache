---
version: 1.4.0
---

# Attache 1.4.0 - Library transformers

`LibraryManager#registerLibraryTransformer` lets an application change every library jar after Attache downloaded and relocated it and before it is loaded, for example to rewrite its bytecode for an older Java runtime. Attache keeps the transformed jars in its save directory, keyed by the transformer's identifier and version, so a restart reuses them and a new transformer version transforms them again.

## Upgrading

* Rebuild every project that declares libraries with Attache's Gradle plugin. Its descriptor now lists every jar Gradle resolved for them, at the version Gradle chose with its platforms and constraints, and Attache loads that list without resolving it again.
* When descriptors of one application list a library at several versions, the newest loads.
* Tests compile against and run with every declared library. A project whose tests run inside an application that loads the libraries through Attache sets `attache { librariesOnTestRuntime.set(false) }`.
* A platform manager that extends `BaseLibraryManager` implements `addToClasspath(LibraryRequest library, Path file)` instead of `addToClasspath(Path file)`.
