package me.whereareiam.attache.common;

import me.whereareiam.attache.LoggingHelper;
import me.whereareiam.attache.common.DownloadAttempt.Failure;
import me.whereareiam.attache.model.LibraryRequest;
import me.whereareiam.attache.type.Level;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DownloadRetryTest {
	private static final String FIRST = "https://first.example/";
	private static final String SECOND = "https://second.example/";
	private static final DownloadAttempt JAR = DownloadAttempt.success("jar".getBytes());

	@TempDir
	Path directory;

	@Test
	void asksTheOtherRepositoriesBeforeTryingAgain() throws Exception {
		ScriptedLibraryManager libraries = new ScriptedLibraryManager(directory);
		libraries.answers(FIRST, temporary("slow"));
		libraries.answers(SECOND, JAR);

		assertEquals("jar", Files.readString(libraries.downloadLibrary(library())));
		assertEquals(List.of(FIRST, SECOND), libraries.asked);
	}

	@Test
	void triesATemporaryFailureAgain() throws Exception {
		ScriptedLibraryManager libraries = new ScriptedLibraryManager(directory);
		libraries.answers(FIRST, DownloadAttempt.failure(Failure.NOT_FOUND, "missing"));
		libraries.answers(SECOND, temporary("slow"), JAR);

		assertEquals("jar", Files.readString(libraries.downloadLibrary(library())));
		assertEquals(List.of(FIRST, SECOND, SECOND), libraries.asked, "A repository without the library is asked once");
		assertTrue(libraries.messages.contains("slow; trying again"), libraries.messages.toString());
	}

	@Test
	void namesEveryReasonOnceItGivesUp() {
		ScriptedLibraryManager libraries = new ScriptedLibraryManager(directory);
		libraries.answers(FIRST, DownloadAttempt.failure(Failure.PERMANENT, "forbidden"));
		libraries.answers(SECOND, temporary("slow"), temporary("slow"), temporary("still slow"));

		RuntimeException failure = assertThrows(RuntimeException.class, () -> libraries.downloadLibrary(library()));

		assertEquals(List.of(FIRST, SECOND, SECOND, SECOND), libraries.asked);
		assertTrue(failure.getMessage().endsWith("forbidden; still slow"), failure.getMessage());
		assertTrue(libraries.messages.stream().anyMatch(message -> message.startsWith("Failed to resolve library")
				&& message.endsWith("forbidden; still slow")), libraries.messages.toString());
	}

	private static DownloadAttempt temporary(String message) {
		return DownloadAttempt.failure(Failure.TEMPORARY, message);
	}

	private static LibraryRequest library() {
		return LibraryRequest.builder().groupId("com.example").artifactId("test-lib").version("1.0.0").build();
	}

	/**
	 * Answers each repository's requests in the declared order instead of using the network.
	 */
	private static final class ScriptedLibraryManager extends BaseLibraryManager {
		private final Map<String, Queue<DownloadAttempt>> answers = new HashMap<>();
		private final List<String> asked = new ArrayList<>();
		private final List<String> messages;

		private ScriptedLibraryManager(Path directory) {
			this(directory, new ArrayList<>());
		}

		private ScriptedLibraryManager(Path directory, List<String> messages) {
			super(new RecordingLogger(messages), directory, "lib");
			this.messages = messages;
		}

		private void answers(String repository, DownloadAttempt... attempts) {
			addRepository(repository);
			answers.put(repository, new ArrayDeque<>(List.of(attempts)));
		}

		@Override
		protected @NotNull DownloadAttempt downloadLibraryAttempt(@NotNull String url) {
			String repository = answers.keySet().stream().filter(url::startsWith).findFirst().orElseThrow();
			asked.add(repository);
			return answers.get(repository).remove();
		}

		@Override
		protected void addToClasspath(@NotNull LibraryRequest library, @NotNull Path file) {
		}
	}

	private record RecordingLogger(List<String> messages) implements LoggingHelper {
		@Override
		public void log(@NotNull Level level, @NotNull String message) {
			messages.add(message);
		}

		@Override
		public void log(@NotNull Level level, @NotNull String message, @NotNull Throwable throwable) {
			messages.add(message);
		}
	}
}
