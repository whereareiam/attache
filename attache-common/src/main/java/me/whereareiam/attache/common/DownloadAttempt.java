package me.whereareiam.attache.common;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import static java.util.Objects.requireNonNull;

/**
 * The result of asking one address for a library once: its bytes, or why it did not give them.
 */
public final class DownloadAttempt {
	private final byte[] bytes;
	private final Failure failure;
	private final String message;

	private DownloadAttempt(byte @Nullable [] bytes, @Nullable Failure failure, @Nullable String message) {
		this.bytes = bytes;
		this.failure = failure;
		this.message = message;
	}

	@NotNull
	public static DownloadAttempt success(byte @NotNull [] bytes) {
		return new DownloadAttempt(requireNonNull(bytes, "bytes"), null, null);
	}

	@NotNull
	public static DownloadAttempt failure(@NotNull Failure failure, @NotNull String message) {
		return new DownloadAttempt(null, requireNonNull(failure, "failure"), requireNonNull(message, "message"));
	}

	byte @Nullable [] getBytes() {
		return bytes;
	}

	/**
	 * Names the address and the reason of a failure.
	 *
	 * @return the reason, or null if the download succeeded
	 */
	@Nullable String getMessage() {
		return message;
	}

	boolean isSuccess() {
		return bytes != null;
	}

	boolean isNotFound() {
		return failure == Failure.NOT_FOUND;
	}

	boolean isTemporary() {
		return failure == Failure.TEMPORARY;
	}

	/**
	 * What a failure says about asking the same address again.
	 */
	public enum Failure {
		/**
		 * The address does not have the library.
		 */
		NOT_FOUND,

		/**
		 * The connection or the server failed, so another attempt may succeed.
		 */
		TEMPORARY,

		/**
		 * The address answers the same way every time, such as a refused access.
		 */
		PERMANENT
	}
}
