package me.whereareiam.attache.plugin.gradle.extension;

import lombok.Getter;
import me.whereareiam.attache.Repositories;
import me.whereareiam.attache.plugin.gradle.AttacheNotation;
import me.whereareiam.attache.plugin.gradle.model.AttacheLibraryMetadata;
import me.whereareiam.attache.plugin.gradle.model.DescriptorRelocation;
import org.gradle.api.Action;
import org.gradle.api.NamedDomainObjectContainer;
import org.gradle.api.artifacts.MinimalExternalModuleDependency;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.Provider;
import org.gradle.api.provider.ProviderConvertible;
import org.gradle.api.provider.SetProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.inject.Inject;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Attache Gradle extension.
 */
public class AttacheExtension {
	private final ObjectFactory objects;
	private final Property<Boolean> transitive;
	private final Property<Boolean> addMavenCentral;
	private final Property<Boolean> librariesOnTestRuntime;
	private final SetProperty<String> repositories;
	private final ListProperty<DescriptorRelocation> relocations;
	private final Map<String, AttacheLibraryMetadata> libraries = new LinkedHashMap<>();
	private final NamedDomainObjectContainer<AttacheGroup> groups;
	/** How the plugin starts when its classes are nested in its jar. */
	@Getter(onMethod_ = @NotNull)
	private final AttacheLaunch launch;

	@Inject
	public AttacheExtension(@NotNull ObjectFactory objects) {
		this(objects, null);
	}

	public AttacheExtension(@NotNull ObjectFactory objects, @Nullable AttacheExtension inheritedDefaults) {
		this.objects = Objects.requireNonNull(objects, "objects");
		this.transitive = objects.property(Boolean.class);
		this.addMavenCentral = objects.property(Boolean.class);
		this.librariesOnTestRuntime = objects.property(Boolean.class).convention(true);
		this.repositories = objects.setProperty(String.class);
		this.relocations = objects.listProperty(DescriptorRelocation.class).convention(Collections.emptyList());
		this.groups = objects.domainObjectContainer(AttacheGroup.class, name -> new AttacheGroup(objects, name, this));
		this.launch = objects.newInstance(AttacheLaunch.class);

		if (inheritedDefaults != null) {
			this.transitive.convention(inheritedDefaults.getTransitive());
			this.addMavenCentral.convention(inheritedDefaults.getAddMavenCentral());
			this.repositories.convention(Collections.emptySet());
			this.repositories.addAll(inheritedDefaults.getRepositories());
		} else {
			this.transitive.convention(false);
			this.addMavenCentral.convention(true);
			this.repositories.convention(Collections.emptySet());
		}
	}

	public void launch(@NotNull Action<? super AttacheLaunch> action) {
		action.execute(launch);
	}

	@NotNull
	public Property<Boolean> getTransitive() {
		return transitive;
	}

	/**
	 * Whether the project's tests run with its declared libraries on their class path, as tests that run outside Attache
	 * need; {@code true} by default. A project whose tests run inside the application, which loads its libraries through
	 * Attache (NeoForge's unit tests in a loaded game), sets it to {@code false}, so no library is there twice. Its tests
	 * still compile against them.
	 *
	 * @return whether the declared libraries are on the test runtime class path
	 */
	@NotNull
	public Property<Boolean> getLibrariesOnTestRuntime() {
		return librariesOnTestRuntime;
	}

	@NotNull
	public Property<Boolean> getAddMavenCentral() {
		return addMavenCentral;
	}

	@NotNull
	public SetProperty<String> getRepositories() {
		return repositories;
	}

	public void repository(@NotNull String repository) {
		repositories.add(repository);
	}

	public void mavenLocal() {
		repositories.add(Repositories.mavenLocal());
	}

	/**
	 * Gets the relocations applied to every library the application's descriptors declare.
	 *
	 * @return the relocations
	 */
	@NotNull
	public ListProperty<DescriptorRelocation> getRelocations() {
		return relocations;
	}

	/**
	 * Relocates a package in every library the application's descriptors declare, including the libraries of
	 * other projects, and in their transitive dependencies. Use it for a package the application shades or
	 * relocates itself, so every downloaded library refers to it by the same name.
	 *
	 * @param pattern          the package to relocate, such as {@code net{}kyori{}adventure}
	 * @param relocatedPattern the package it moves to
	 */
	public void relocate(@NotNull String pattern, @NotNull String relocatedPattern) {
		relocations.add(new DescriptorRelocation(pattern, relocatedPattern));
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull String notation, @NotNull Action<? super AttacheLibraryMetadata> action) {
		AttacheLibraryMetadata libraryMetadata = library(notation);
		action.execute(libraryMetadata);
		return libraryMetadata;
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull Provider<? extends MinimalExternalModuleDependency> dependencyProvider, @NotNull Action<? super AttacheLibraryMetadata> action) {
		AttacheLibraryMetadata libraryMetadata = library(dependencyProvider);
		action.execute(libraryMetadata);
		return libraryMetadata;
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull ProviderConvertible<? extends MinimalExternalModuleDependency> dependencyProvider, @NotNull Action<? super AttacheLibraryMetadata> action) {
		AttacheLibraryMetadata libraryMetadata = library(dependencyProvider);
		action.execute(libraryMetadata);
		return libraryMetadata;
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull String notation) {
		return libraries.computeIfAbsent(AttacheNotation.keyFromNotation(notation), key -> new AttacheLibraryMetadata(objects, key, transitive));
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull Provider<? extends MinimalExternalModuleDependency> dependencyProvider) {
		return libraries.computeIfAbsent(
				AttacheNotation.keyFromDependency(Objects.requireNonNull(dependencyProvider, "dependencyProvider").get()),
				key -> new AttacheLibraryMetadata(objects, key, transitive)
		);
	}

	@NotNull
	public AttacheLibraryMetadata library(@NotNull ProviderConvertible<? extends MinimalExternalModuleDependency> dependencyProvider) {
		return library(Objects.requireNonNull(dependencyProvider, "dependencyProvider").asProvider());
	}

	/**
	 * Declares or configures a group of libraries that the runtime loads only through {@code loadGroups}.
	 *
	 * @param name   the group name
	 * @param action configures the libraries of the group
	 * @return the group
	 */
	@NotNull
	public AttacheGroup group(@NotNull String name, @NotNull Action<? super AttacheGroup> action) {
		AttacheGroup group = groups.maybeCreate(name);
		action.execute(group);
		return group;
	}

	@NotNull
	public NamedDomainObjectContainer<AttacheGroup> getGroups() {
		return groups;
	}

	@NotNull
	public Map<String, AttacheLibraryMetadata> getLibraryMetadata() {
		return Collections.unmodifiableMap(libraries);
	}
}
