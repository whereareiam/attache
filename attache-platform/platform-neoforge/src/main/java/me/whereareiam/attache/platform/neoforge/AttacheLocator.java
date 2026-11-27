package me.whereareiam.attache.platform.neoforge;

import cpw.mods.modlauncher.api.IEnvironment;
import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.type.Level;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.nio.file.Path;
import java.util.List;

/**
 * NeoForge's locator for Attache: reads the Attache descriptors of every mod, resolves their libraries, and hands them
 * to NeoForge before the game's module layers are built, nested in one game library ({@link LibraryCarrier}) as a mod
 * nests its own. NeoForge then picks one version of every library across the mods' nested jars and Attache's, and
 * loads each as it would a mod's nested jar: a mod as a mod, a jar that names its type (a game library) as that type,
 * and a plain jar as a library of NeoForge's plugin layer, which the mods see. A library whose code uses the game's
 * classes names itself a game library in its manifest ({@code FMLModType: GAMELIBRARY}). Nothing is relocated: each
 * library is a module of its own.
 * <p>
 * The jar this class lies in is installed beside the mods (in {@code mods/}), or added to a development run's
 * launch class path; NeoForge never calls a locator nested inside another jar.
 */
public final class AttacheLocator implements IModFileCandidateLocator {
	private static final Logger LOGGER = LoggerFactory.getLogger("Attache");

	@Override
	public void findCandidates(@NotNull ILaunchContext context, @NotNull IDiscoveryPipeline pipeline) {
		Path gameDirectory = context.environment().getProperty(IEnvironment.Keys.GAMEDIR.get()).orElse(Path.of(".")).toAbsolutePath().normalize();
		List<URL> sources = DescriptorSources.find(gameDirectory.resolve("mods"));
		if (sources.isEmpty()) {
			LOGGER.info("No mod declares Attache libraries");
			return;
		}

		Path attache = gameDirectory.resolve("attache");
		NeoForgeLibraryManager manager = new NeoForgeLibraryManager(logging(), attache, GameLibraries.ofLaunch());
		manager.setDescriptorSources(sources);
		manager.loadDescriptors();

		Path carrier = LibraryCarrier.write(attache.resolve("carrier"), manager.located());
		pipeline.addPath(carrier, ModFileDiscoveryAttributes.DEFAULT.withLocator(this), IncompatibleFileReporting.ERROR);
	}

	@NotNull
	private static LoggingHelper logging() {
		return new LoggingHelper() {
			@Override
			public void log(@NotNull Level level, @NotNull String message) {
				switch (level) {
					case DEBUG -> LOGGER.debug(message);
					case INFO -> LOGGER.info(message);
					case WARN -> LOGGER.warn(message);
					case ERROR -> LOGGER.error(message);
				}
			}

			@Override
			public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) {
				switch (level) {
					case DEBUG -> LOGGER.debug(message, throwable);
					case INFO -> LOGGER.info(message, throwable);
					case WARN -> LOGGER.warn(message, throwable);
					case ERROR -> LOGGER.error(message, throwable);
				}
			}
		};
	}

	@Override
	public String toString() {
		return "attache";
	}
}
