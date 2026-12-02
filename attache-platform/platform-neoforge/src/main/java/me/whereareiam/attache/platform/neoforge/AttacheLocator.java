package me.whereareiam.attache.platform.neoforge;

import cpw.mods.modlauncher.api.IEnvironment;
import lombok.extern.slf4j.Slf4j;
import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.type.Level;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.jetbrains.annotations.NotNull;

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
@Slf4j(topic = "Attache")
public final class AttacheLocator implements IModFileCandidateLocator {
	@Override
	public void findCandidates(@NotNull ILaunchContext context, @NotNull IDiscoveryPipeline pipeline) {
		Path gameDirectory = context.environment()
				.getProperty(IEnvironment.Keys.GAMEDIR.get())
				.orElse(Path.of("."))
				.toAbsolutePath()
				.normalize();
		List<URL> sources = DescriptorSources.find(gameDirectory.resolve("mods"));
		if (sources.isEmpty()) {
			log.info("No mod declares Attache libraries");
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
					case DEBUG -> log.debug(message);
					case INFO -> log.info(message);
					case WARN -> log.warn(message);
					case ERROR -> log.error(message);
				}
			}

			@Override
			public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) {
				switch (level) {
					case DEBUG -> log.debug(message, throwable);
					case INFO -> log.info(message, throwable);
					case WARN -> log.warn(message, throwable);
					case ERROR -> log.error(message, throwable);
				}
			}
		};
	}

	@Override
	public String toString() {
		return "attache";
	}
}
