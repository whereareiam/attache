package me.whereareiam.attache;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;

/**
 * Downloads library jars, the part of a {@link LibraryManager} that a transformer needs to fetch a library of its own,
 * such as a tool it runs.
 */
public interface LibraryDownloader {
	/**
	 * Downloads a library jar and caches it in the save directory if it doesn't already exist.
	 * <p>
	 * The returned jar has the library's relocations applied and has passed through the registered
	 * {@link LibraryTransformer}s.
	 *
	 * @param library the library model to download
	 * @return the path to the downloaded library jar
	 * @throws IOException              if an I/O error occurs
	 * @throws URISyntaxException       if the download URL is malformed
	 * @throws NoSuchAlgorithmException if SHA-256 algorithm is not available
	 */
	@NotNull
	<T> Path downloadLibrary(@NotNull T library) throws IOException, URISyntaxException, NoSuchAlgorithmException;
}
