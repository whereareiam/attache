package me.whereareiam.attache.transformer.downgrade;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Downgrades a jar for an older Java. {@link DowngradeTransformer} creates its {@link JvmDowngrader} in a class loader
 * of its own and calls it through this contract, which that loader takes from the transformer's, so the two meet
 * only in it and in JDK types.
 */
public interface Downgrader {
	/**
	 * Downgrades a jar and copies the stand-ins of the newer Java APIs it calls into it under a package of its own.
	 *
	 * @param classVersion the class file version to downgrade to
	 * @param javaApi      JvmDowngrader's Java API stand-ins
	 * @param input        the jar to downgrade
	 * @param output       the file to write the downgraded jar to
	 * @param shadePrefix  the path the stand-ins are copied under, ending in a slash
	 * @throws IOException when a jar cannot be read or written
	 */
	void downgrade(int classVersion, @NotNull File javaApi, @NotNull Path input, @NotNull Path output, @NotNull String shadePrefix)
			throws IOException;
}
