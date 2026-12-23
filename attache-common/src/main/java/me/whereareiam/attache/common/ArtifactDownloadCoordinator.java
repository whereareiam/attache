package me.whereareiam.attache.common;

import me.whereareiam.attache.common.DownloadAttempt.Failure;
import me.whereareiam.attache.common.util.ArtifactIntegrity;
import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.type.VerbosityMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

import static java.util.Objects.requireNonNull;

final class ArtifactDownloadCoordinator {
	private static final int ROUNDS = 3;
	private static final Duration RETRY_PAUSE = Duration.ofSeconds(1);

	private final BaseLibraryManager libraryManager;
	private final Path saveDirectory;
	private final ConcurrentMap<Path, CompletableFuture<Path>> inFlightDownloads = new ConcurrentHashMap<>();

	ArtifactDownloadCoordinator(@NotNull BaseLibraryManager libraryManager, @NotNull Path saveDirectory) {
		this.libraryManager = requireNonNull(libraryManager, "libraryManager");
		this.saveDirectory = requireNonNull(saveDirectory, "saveDirectory");
	}

	@NotNull
	Path download(@NotNull LibraryRequest normalizedLibrary) throws IOException, URISyntaxException, NoSuchAlgorithmException {
		Path file = saveDirectory.resolve(LibraryHelper.getPath(normalizedLibrary));
		CompletableFuture<Path> future = new CompletableFuture<>();
		CompletableFuture<Path> existing = inFlightDownloads.putIfAbsent(file, future);
		if (existing != null)
			return awaitDownload(existing);

		try {
			Path downloaded = downloadNow(normalizedLibrary, file);
			future.complete(downloaded);
			return downloaded;
		} catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
			future.completeExceptionally(e);
			throw e;
		} finally {
			inFlightDownloads.remove(file, future);
		}
	}

	@NotNull
	private Path downloadNow(@NotNull LibraryRequest normalizedLibrary, @NotNull Path file) throws IOException, NoSuchAlgorithmException {
		if (Files.exists(file)) {
			// A resolver-supplied local source may already occupy the destination, including snapshots.
			boolean resolvedLocalFile = normalizedLibrary.getUrls().contains(file.toUri().toString());
			if ((!normalizedLibrary.isSnapshot() || resolvedLocalFile) && (!normalizedLibrary.hasChecksum()
					|| Arrays.equals(normalizedLibrary.getChecksum(), ArtifactIntegrity.sha256(file))))
				return file;

			Files.delete(file);
		}

		Collection<String> urls = libraryManager.resolveLibrary(normalizedLibrary);
		if (urls.isEmpty())
			throw new RuntimeException("Library '" + normalizedLibrary + "' couldn't be resolved, add a repository");

		MessageDigest md = null;
		if (normalizedLibrary.hasChecksum())
			md = MessageDigest.getInstance("SHA-256");

		Files.createDirectories(file.getParent());
		Path out = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
		try {
			Files.write(out, fetch(normalizedLibrary, urls, md));
			Files.move(out, file, StandardCopyOption.REPLACE_EXISTING);
			return file;
		} finally {
			Files.deleteIfExists(out);
		}
	}

	/**
	 * Asks every address once before asking those that failed temporarily again, so a repository that has the library
	 * is not kept waiting by the retries of one that fails.
	 */
	private byte @NotNull [] fetch(
			@NotNull LibraryRequest library,
			@NotNull Collection<String> urls,
			@Nullable MessageDigest checksum
	) {
		Map<String, DownloadAttempt> failures = new LinkedHashMap<>();
		Collection<String> remaining = urls;

		for (int round = 1; ; round++) {
			List<String> temporary = new ArrayList<>();
			for (String url : remaining) {
				DownloadAttempt attempt = verified(library, url, libraryManager.downloadLibraryAttempt(url), checksum);
				if (attempt.isSuccess())
					return attempt.getBytes();

				failures.put(url, attempt);
				if (attempt.isTemporary())
					temporary.add(url);
			}

			if (temporary.isEmpty() || round == ROUNDS)
				throw failedResolution(library, failures.values());

			pauseBeforeRetry(round, temporary, failures);
			remaining = temporary;
		}
	}

	@NotNull
	private DownloadAttempt verified(
			@NotNull LibraryRequest library,
			@NotNull String url,
			@NotNull DownloadAttempt attempt,
			@Nullable MessageDigest digest
	) {
		if (digest == null || !attempt.isSuccess())
			return attempt;

		byte[] checksum = digest.digest(attempt.getBytes());
		if (Arrays.equals(checksum, library.getChecksum()))
			return attempt;

		String expected = Base64.getEncoder().encodeToString(library.getChecksum());
		String actual = Base64.getEncoder().encodeToString(checksum);
		libraryManager.getLogger().warn("*** INVALID CHECKSUM ***");
		libraryManager.getLogger().warn(" Library :  " + library);
		libraryManager.getLogger().warn(" URL :  " + url);
		libraryManager.getLogger().warn(" Expected :  " + expected);
		libraryManager.getLogger().warn(" Actual :  " + actual);
		return DownloadAttempt.failure(Failure.PERMANENT,
				"Invalid checksum: " + url + " (expected " + expected + ", got " + actual + ")");
	}

	private void pauseBeforeRetry(int round, @NotNull List<String> urls, @NotNull Map<String, DownloadAttempt> failures) {
		if (libraryManager.getVerbosityMode() != VerbosityMode.QUIET)
			for (String url : urls)
				libraryManager.getLogger().warn(failures.get(url).getMessage() + "; trying again");

		try {
			Thread.sleep(RETRY_PAUSE.multipliedBy(round).toMillis());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new RuntimeException("Interrupted while waiting to download again", e);
		}
	}

	@NotNull
	private Path awaitDownload(@NotNull CompletableFuture<Path> future) throws IOException, URISyntaxException, NoSuchAlgorithmException {
		return libraryManager.awaitFuture(future, "Interrupted while waiting for library download");
	}

	@NotNull
	private RuntimeException failedResolution(
			@NotNull LibraryRequest library,
			@NotNull Collection<DownloadAttempt> failures
	) {
		String reasons = failures.stream().map(DownloadAttempt::getMessage).collect(Collectors.joining("; "));

		if (libraryManager.getVerbosityMode() != VerbosityMode.QUIET) {
			if (failures.stream().allMatch(DownloadAttempt::isNotFound))
				libraryManager.getLogger().info("Library not found in configured repositories: " + library);
			else
				libraryManager.getLogger().warn("Failed to resolve library from configured repositories: " + library + ": " + reasons);
		}

		return new RuntimeException("Failed to download library '" + library + "': " + reasons);
	}
}
