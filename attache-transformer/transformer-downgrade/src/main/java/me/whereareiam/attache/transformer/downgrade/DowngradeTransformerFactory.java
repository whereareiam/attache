package me.whereareiam.attache.transformer.downgrade;

import me.whereareiam.attache.LibraryDownloader;
import me.whereareiam.attache.LibraryTransformer;
import me.whereareiam.attache.LibraryTransformerFactory;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link DowngradeTransformer}, so a bootstrap registers it for a plugin whose jar ships this module.
 */
public final class DowngradeTransformerFactory implements LibraryTransformerFactory {
	@Override
	public @NotNull LibraryTransformer create(@NotNull LibraryDownloader downloader) {
		return new DowngradeTransformer(downloader);
	}
}
