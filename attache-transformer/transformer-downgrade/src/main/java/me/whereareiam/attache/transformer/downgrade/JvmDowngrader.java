package me.whereareiam.attache.transformer.downgrade;

import org.jetbrains.annotations.NotNull;
import xyz.wagyourtail.jvmdg.ClassDowngrader;
import xyz.wagyourtail.jvmdg.cli.Flags;
import xyz.wagyourtail.jvmdg.compile.ApiShader;
import xyz.wagyourtail.jvmdg.compile.ZipDowngrader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The {@link Downgrader} of JvmDowngrader. {@link DowngradeTransformer} creates it in a class loader of its own above
 * the JDK, as a service of {@link Downgrader}: JvmDowngrader reads the JDK's class files through the class loader that
 * loaded it, and a plugin's class loader, such as Bukkit's, answers only from the plugin's own jar.
 */
public final class JvmDowngrader implements Downgrader {
	@Override
	public void downgrade(int classVersion, @NotNull File javaApi, @NotNull Path input, @NotNull Path output, @NotNull String shadePrefix)
			throws IOException {
		Flags flags = new Flags();
		flags.classVersion = classVersion;
		flags.api = List.of(javaApi);
		flags.quiet = true;

		Path downgraded = Files.createTempFile(output.getParent(), "downgrade", ".jar");
		try {
			try (ClassDowngrader downgrader = ClassDowngrader.downgradeTo(flags)) {
				ZipDowngrader.downgradeZip(downgrader, input, Set.of(), downgraded);
			}

			ApiShader.shadeApis(flags, shadePrefix, downgraded.toFile(), output.toFile(), Set.of(javaApi));
		} finally {
			Files.deleteIfExists(downgraded);
		}
	}
}
