package me.whereareiam.attache.common.present;

import me.whereareiam.attache.common.util.LibraryHelper;
import me.whereareiam.attache.model.RelocationRule;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * The packages a library's relocations rename, looked for by name in a jar.
 * <p>
 * A jar that only uses a renamed package counts as well as one that holds it, since relocating rewrites its calls. The
 * includes and excludes of a relocation are left aside, so a jar may count though they spare it, never the reverse.
 */
final class RenamedPackages {
	private static final String SERVICES = "META-INF/services/";

	private final List<String> dotted;
	private final List<String> slashed;

	RenamedPackages(@NotNull Collection<RelocationRule> relocations) {
		this.dotted = relocations.stream()
				.map(rule -> LibraryHelper.replaceWithDots(rule.getPattern()).replace('/', '.'))
				.toList();
		this.slashed = dotted.stream().map(name -> name.replace('.', '/')).toList();
	}

	boolean occurIn(@NotNull Path jar) throws IOException {
		try (JarFile file = new JarFile(jar.toFile())) {
			// Names first: they settle most jars that hold a renamed package without reading a class.
			List<JarEntry> entries = file.stream().toList();
			if (entries.stream().anyMatch(entry -> occurInText(entry.getName()))) return true;

			for (JarEntry entry : entries) {
				if (namesPackages(entry) && occurInText(read(file, entry))) return true;
			}

			return false;
		}
	}

	private static boolean namesPackages(@NotNull JarEntry entry) {
		return entry.getName().endsWith(".class") || entry.getName().startsWith(SERVICES);
	}

	// A class file keeps the names it uses as plain text, in which one byte is one character for a package's name.
	@NotNull
	private static String read(@NotNull JarFile file, @NotNull JarEntry entry) throws IOException {
		try (InputStream input = file.getInputStream(entry)) {
			return new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
		}
	}

	private boolean occurInText(@NotNull String text) {
		return slashed.stream().anyMatch(text::contains) || dotted.stream().anyMatch(text::contains);
	}
}
