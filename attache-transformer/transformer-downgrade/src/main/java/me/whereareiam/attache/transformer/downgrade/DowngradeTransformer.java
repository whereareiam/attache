package me.whereareiam.attache.transformer.downgrade;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import me.whereareiam.attache.LibraryDownloader;
import me.whereareiam.attache.LibraryTransformer;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.model.RelocationRule;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassVisitor;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.ServiceLoader;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Rewrites a library built for a newer Java than the one running, such as Adventure for Java 21 on a server on Java
 * 11, with JvmDowngrader, so a plugin runs on the oldest Java its platform does.
 * <pre>{@code
 * libraries.registerLibraryTransformer(new DowngradeTransformer(libraries));
 * }</pre>
 * A library the running Java can load passes unchanged. A downgraded library carries the stand-ins of the newer Java
 * APIs it calls under a package of its own, beside this class, so libraries never share them.
 * <p>
 * The plugin ships JvmDowngrader and its ASM; when it relocates ASM, the stand-ins the transformer downloads from
 * Maven Central are relocated alike.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public final class DowngradeTransformer implements LibraryTransformer {
	private static final String GROUP = "xyz.wagyourtail.jvmdowngrader";
	// The JvmDowngrader this module is built with, whose stand-ins it downloads.
	private static final String VERSION = "2.0.1";
	// The SHA-256 of jvmdowngrader-java-api 2.0.1 on Maven Central.
	private static final String JAVA_API_SHA256 = "e52a32873f878e64898bc04c7032cd08ed537b9e286f6b466c80c0724a209d2c";
	private static final String MAVEN_CENTRAL = "https://repo1.maven.org/maven2/";
	private static final int CLASS_VERSION_OFFSET = 44;
	// Raised whenever this transformer writes different jars, so plugins downgrade their libraries again.
	private static final int REVISION = 1;

	private final LibraryDownloader downloader;
	private final int java;
	private Path javaApi;
	private Downgrader downgrader;

	/**
	 * @param downloader what downloads JvmDowngrader's Java API stand-ins once a library needs them, such as the
	 *                   library manager the transformer is registered with
	 */
	public DowngradeTransformer(@NotNull LibraryDownloader downloader) {
		this(downloader, Runtime.version().feature());
	}

	@Override
	public @NotNull String getId() {
		return "downgrade";
	}

	@Override
	public @NotNull String getVersion() {
		return VERSION + "-" + REVISION + "-java" + java;
	}

	@Override
	public boolean appliesTo(@NotNull LibraryRequest library) {
		return !library.getGroupId().equals(GROUP);
	}

	@Override
	public synchronized @NotNull Path transform(@NotNull LibraryRequest library, @NotNull Path input, @NotNull Path output)
			throws IOException {
		int classVersion = java + CLASS_VERSION_OFFSET;
		if (newestClassVersion(input) <= classVersion) return input;

		String prefix = DowngradeTransformer.class.getPackageName().replace('.', '/') + "/api/"
				+ library.getArtifactId().replaceAll("[^A-Za-z0-9]", "_") + "/";
		downgrader().downgrade(classVersion, javaApi().toFile(), input, output, prefix);

		return output;
	}

	/**
	 * Returns the {@link JvmDowngrader}, created as a service of {@link Downgrader} in a class loader above the JDK alone.
	 */
	private Downgrader downgrader() throws IOException {
		if (downgrader != null) return downgrader;

		// Never closed: it serves every library the plugin loads, and closing it would unload JvmDowngrader.
		ClassLoader loader = new JdkClassLoader(DowngradeTransformer.class.getClassLoader());
		downgrader = ServiceLoader.load(Downgrader.class, loader).findFirst()
				.orElseThrow(() -> new IOException("The plugin carries no " + Downgrader.class.getName() + " service"));

		return downgrader;
	}

	private Path javaApi() throws IOException {
		if (javaApi != null) return javaApi;

		LibraryRequest.LibraryRequestBuilder request = LibraryRequest.builder()
				.groupId(GROUP)
				.artifactId("jvmdowngrader-java-api")
				.version(VERSION)
				.checksum(HexFormat.of().parseHex(JAVA_API_SHA256))
				.repository(MAVEN_CENTRAL);
		// Its downgrading steps call ASM, which the plugin may relocate; "{}" keeps a build from relocating the pattern.
		String asm = ClassVisitor.class.getPackageName();
		if (!asm.equals("org{}objectweb{}asm".replace("{}", ".")))
			request.relocation(RelocationRule.builder().pattern("org{}objectweb{}asm").relocatedPattern(asm).build());

		try {
			javaApi = downloader.downloadLibrary(request.build());
		} catch (URISyntaxException | NoSuchAlgorithmException failure) {
			throw new IOException("Could not download JvmDowngrader's Java API stand-ins", failure);
		}

		return javaApi;
	}

	/**
	 * Returns the newest class file version in a jar, leaving out the classes of newer Javas in a multi-release jar.
	 */
	static int newestClassVersion(@NotNull Path jar) throws IOException {
		int newest = 0;
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			Enumeration<? extends ZipEntry> entries = zip.entries();
			while (entries.hasMoreElements()) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();
				if (!name.endsWith(".class") || name.startsWith("META-INF/") || name.endsWith("module-info.class")) continue;

				try (InputStream in = zip.getInputStream(entry)) {
					byte[] header = in.readNBytes(8);
					if (header.length == 8) newest = Math.max(newest, ((header[6] & 0xFF) << 8) | (header[7] & 0xFF));
				}
			}
		}

		return newest;
	}

	/**
	 * Defines JvmDowngrader, ASM and {@link JvmDowngrader} again from the transformer's class loader, under the platform
	 * class loader, so JvmDowngrader reads the JDK's class files through a loader that has them; only {@link Downgrader}
	 * comes from the transformer's loader, so the transformer calls what this loader creates.
	 */
	private static final class JdkClassLoader extends ClassLoader {
		static {
			registerAsParallelCapable();
		}

		private final ClassLoader source;

		private JdkClassLoader(ClassLoader source) {
			super(ClassLoader.getPlatformClassLoader());
			this.source = source;
		}

		@Override
		protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			if (name.equals(Downgrader.class.getName())) return Downgrader.class;

			return super.loadClass(name, resolve);
		}

		@Override
		protected Class<?> findClass(String name) throws ClassNotFoundException {
			try (InputStream in = source.getResourceAsStream(name.replace('.', '/') + ".class")) {
				if (in == null) throw new ClassNotFoundException(name);

				byte[] bytes = in.readAllBytes();
				return defineClass(name, bytes, 0, bytes.length);
			} catch (IOException failure) {
				throw new ClassNotFoundException(name, failure);
			}
		}

		@Override
		protected URL findResource(String name) {
			return source.getResource(name);
		}

		@Override
		protected Enumeration<URL> findResources(String name) throws IOException {
			return source.getResources(name);
		}
	}
}
