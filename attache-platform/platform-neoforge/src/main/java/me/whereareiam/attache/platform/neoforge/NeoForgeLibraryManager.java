package me.whereareiam.attache.platform.neoforge;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.common.BaseLibraryManager;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.launcher.AttacheLauncher;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.platform.neoforge.model.CarriedLibrary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resolves the libraries every mod declares before the game's module layers exist. A finished jar is not added to a
 * class loader, which NeoForge closes once its layers are built, but kept, with what library it is, for the locator to
 * hand to NeoForge. A library the game itself ships is left out, at any version (see {@link GameLibraries}).
 */
final class NeoForgeLibraryManager extends BaseLibraryManager {
	private final GameLibraries gameLibraries;
	private final List<CarriedLibrary> located = new ArrayList<>();

	NeoForgeLibraryManager(
			@NotNull LoggingHelper loggingHelper,
			@NotNull Path dataDirectory,
			@NotNull GameLibraries gameLibraries
	) {
		super(loggingHelper, dataDirectory, "libraries", new AttacheLauncher());
		this.gameLibraries = Objects.requireNonNull(gameLibraries, "gameLibraries");
	}

	@Override
	protected void addToClasspath(@NotNull LibraryRequest library, @NotNull Path file) {
		CarriedLibrary carried = CarriedLibrary.builder()
				.group(LibraryHelper.replaceWithDots(library.getGroupId()))
				.artifact(LibraryHelper.replaceWithDots(library.getArtifactId()))
				.version(LibraryHelper.replaceWithDots(library.getVersion()))
				.jar(file)
				.build();
		synchronized (located) {
			located.add(carried);
		}
	}

	@Override
	public @Nullable String findSkipReason(@NotNull LibraryRequest request) {
		String group = LibraryHelper.replaceWithDots(request.getGroupId());
		String artifact = LibraryHelper.replaceWithDots(request.getArtifactId());
		if (gameLibraries.contains(group, artifact)) return "the game ships " + group + ':' + artifact;

		return super.findSkipReason(request);
	}

	/** The libraries resolved so far, in the order they finished. */
	@NotNull
	List<CarriedLibrary> located() {
		synchronized (located) {
			return List.copyOf(located);
		}
	}
}
