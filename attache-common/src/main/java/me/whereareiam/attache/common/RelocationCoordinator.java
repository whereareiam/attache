package me.whereareiam.attache.common;

import me.whereareiam.attache.common.util.ArtifactIntegrity;
import me.whereareiam.attache.common.util.RelocationHelper;
import me.whereareiam.attache.model.RelocationRule;
import me.whereareiam.attache.type.VerbosityMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static java.util.Objects.requireNonNull;

final class RelocationCoordinator implements AutoCloseable {
	/**
	 * Maven's record of an artifact inside its jar. A relocated jar leaves it out: its classes are no longer the
	 * artifact's, and a library manager that found the record would take the artifact as present and skip it.
	 */
	private static final String MAVEN_METADATA = "META-INF/maven/";

	/**
	 * The form of a relocated jar, written before the source's fingerprint, so a jar relocated in an earlier form is
	 * relocated again.
	 */
	private static final String FORM = "2";

	private final BaseLibraryManager libraryManager;
	private final Path saveDirectory;
	private final ConcurrentMap<Path, CompletableFuture<Path>> inFlightRelocations = new ConcurrentHashMap<>();

	private RelocationHelper relocator;

	RelocationCoordinator(@NotNull BaseLibraryManager libraryManager, @NotNull Path saveDirectory) {
		this.libraryManager = requireNonNull(libraryManager, "libraryManager");
		this.saveDirectory = requireNonNull(saveDirectory, "saveDirectory");
	}

	@NotNull
	Path relocate(@NotNull Path in, @NotNull String out, @NotNull Collection<RelocationRule> relocations) {
		requireNonNull(in, "in");
		requireNonNull(out, "out");
		requireNonNull(relocations, "relocations");

		Path file = saveDirectory.resolve(out);
		CompletableFuture<Path> future = new CompletableFuture<>();
		CompletableFuture<Path> existing = inFlightRelocations.putIfAbsent(file, future);
		if (existing != null)
			return awaitRelocation(existing);

		try {
			Path relocated = relocateNow(in, file, relocations);
			future.complete(relocated);
			return relocated;
		} catch (RuntimeException e) {
			future.completeExceptionally(e);
			throw e;
		} finally {
			inFlightRelocations.remove(file, future);
		}
	}

	@NotNull
	private Path relocateNow(@NotNull Path in, @NotNull Path file, @NotNull Collection<RelocationRule> relocations) {
		Path tmpOut = null;
		try {
			String fingerprint = FORM + ":" + HexFormat.of().formatHex(ArtifactIntegrity.sha256(in));
			Path marker = file.resolveSibling(file.getFileName() + ".source.sha256");
			if (Files.exists(file) && Files.isRegularFile(marker)
					&& Files.readString(marker).equals(fingerprint))
				return file;

			Files.createDirectories(file.getParent());
			tmpOut = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");

			getRelocator().relocate(in, tmpOut, relocations);
			withoutMavenMetadata(tmpOut);
			Files.move(tmpOut, file, StandardCopyOption.REPLACE_EXISTING);
			Files.writeString(marker, fingerprint);

			if (libraryManager.getVerbosityMode() == VerbosityMode.VERBOSE)
				libraryManager.getLogger().info("Relocations applied to " + in.getFileName());

			return file;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		} finally {
			deleteTemporaryOutput(tmpOut);
		}
	}

	// Rewrites the jar without Maven's records of the artifacts it came from.
	private static void withoutMavenMetadata(@NotNull Path jar) throws IOException {
		Path rewritten = jar.resolveSibling(jar.getFileName() + ".rewrite");
		try {
			copyWithoutMavenMetadata(jar, rewritten);
			Files.move(rewritten, jar, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(rewritten);
		}
	}

	private static void copyWithoutMavenMetadata(@NotNull Path from, @NotNull Path to) throws IOException {
		try (ZipInputStream source = new ZipInputStream(Files.newInputStream(from));
		     ZipOutputStream target = new ZipOutputStream(Files.newOutputStream(to))) {
			for (ZipEntry entry = source.getNextEntry(); entry != null; entry = source.getNextEntry()) {
				if (entry.getName().startsWith(MAVEN_METADATA))
					continue;

				target.putNextEntry(new ZipEntry(entry.getName()));
				source.transferTo(target);
				target.closeEntry();
			}
		}
	}

	private void deleteTemporaryOutput(@Nullable Path file) {
		if (file == null)
			return;

		try {
			Files.deleteIfExists(file);
		} catch (IOException failure) {
			libraryManager.getLogger().debug("Could not remove temporary relocation output " + file);
		}
	}

	@NotNull
	private RelocationHelper getRelocator() {
		synchronized (this) {
			if (relocator == null)
				relocator = new RelocationHelper(libraryManager);

			return relocator;
		}
	}

	@NotNull
	private Path awaitRelocation(@NotNull CompletableFuture<Path> future) {
		try {
			return future.join();
		} catch (CompletionException e) {
			Throwable cause = e.getCause();
			if (cause instanceof RuntimeException runtimeException)
				throw runtimeException;

			throw e;
		}
	}

	@Override
	public void close() {
		if (relocator == null)
			return;

		try {
			relocator.close();
		} catch (Exception e) {
			libraryManager.getLogger().error("Failed to close relocator", e);
		}
	}
}
