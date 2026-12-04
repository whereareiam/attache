package me.whereareiam.attache.type;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Optional;

/**
 * Logging verbosity modes for library loading operations. Each is written as its word in settings, such as
 * {@code attache.verbosity-mode=summary}.
 */
@Getter
@RequiredArgsConstructor
public enum VerbosityMode {
	/**
	 * Log everything including debug information.
	 */
	VERBOSE("verbose"),

	/**
	 * Log important operations (default behavior).
	 */
	NORMAL("normal"),

	/**
	 * Only log warnings and errors, plus a final summary.
	 */
	SUMMARY("summary"),

	/**
	 * Only log errors (silent mode).
	 */
	QUIET("quiet");

	/**
	 * The word the mode is written as in settings.
	 */
	private final @NotNull String word;

	/**
	 * Finds the mode a setting names, as a caller reads it before Spring binds Attache's settings.
	 *
	 * <pre>{@code
	 * VerbosityMode mode = VerbosityMode.of(properties.getProperty("attache.verbosity-mode", "summary"))
	 *         .orElseThrow(() -> new IllegalArgumentException("No verbosity mode of that name"));
	 * }</pre>
	 *
	 * @param word the word, in any case and with surrounding spaces
	 * @return the mode, or empty when the word names none
	 */
	public static @NotNull Optional<VerbosityMode> of(@NotNull String word) {
		String written = word.trim();

		return Arrays.stream(values()).filter(mode -> mode.word.equalsIgnoreCase(written)).findFirst();
	}
}
