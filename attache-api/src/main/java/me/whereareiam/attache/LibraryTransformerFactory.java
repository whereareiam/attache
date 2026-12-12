package me.whereareiam.attache;

import org.jetbrains.annotations.NotNull;

/**
 * Creates a {@link LibraryTransformer} for a library manager. A transformer's jar names its factory in
 * {@code META-INF/services/me.whereareiam.attache.LibraryTransformerFactory}, so a bootstrap registers every
 * transformer the plugin's jar ships, without the plugin naming them.
 */
public interface LibraryTransformerFactory {
	/**
	 * Creates the transformer.
	 *
	 * @param downloader what downloads a library the transformer needs itself, the library manager it is registered with
	 * @return the transformer
	 */
	@NotNull LibraryTransformer create(@NotNull LibraryDownloader downloader);
}
