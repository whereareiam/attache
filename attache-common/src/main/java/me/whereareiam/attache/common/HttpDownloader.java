package me.whereareiam.attache.common;

import me.whereareiam.attache.common.DownloadAttempt.Failure;
import org.jetbrains.annotations.NotNull;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLConnection;
import java.net.UnknownHostException;
import java.time.Duration;

import static java.util.Objects.requireNonNull;

/**
 * Asks one address for a file once and says how that ended. Whether to ask again is the caller's decision.
 */
final class HttpDownloader {
	private static final int REQUEST_TIMEOUT = 408;
	private static final int TOO_MANY_REQUESTS = 429;

	private final String userAgent;
	private final Duration connectTimeout;
	private final Duration readTimeout;

	/**
	 * @param userAgent      name sent with every request
	 * @param connectTimeout how long connecting may take
	 * @param readTimeout    how long the server may send nothing
	 */
	HttpDownloader(@NotNull String userAgent, @NotNull Duration connectTimeout, @NotNull Duration readTimeout) {
		this.userAgent = userAgent;
		this.connectTimeout = connectTimeout;
		this.readTimeout = readTimeout;
	}

	@NotNull
	DownloadAttempt download(@NotNull String url) {
		try {
			URLConnection connection = URI.create(requireNonNull(url, "url")).toURL().openConnection();

			connection.setConnectTimeout((int) connectTimeout.toMillis());
			connection.setReadTimeout((int) readTimeout.toMillis());
			connection.setRequestProperty("User-Agent", userAgent);

			if (connection instanceof HttpURLConnection httpConnection) {
				int responseCode = httpConnection.getResponseCode();
				if (responseCode >= HttpURLConnection.HTTP_BAD_REQUEST)
					return refused(httpConnection, responseCode);
			}

			try (InputStream in = connection.getInputStream()) {
				return DownloadAttempt.success(in.readAllBytes());
			}
		} catch (MalformedURLException e) {
			throw new IllegalArgumentException(e);
		} catch (FileNotFoundException e) {
			return DownloadAttempt.failure(Failure.NOT_FOUND, "File not found: " + url);
		} catch (SocketTimeoutException e) {
			return DownloadAttempt.failure(Failure.TEMPORARY, "Download timed out: " + url + " (" + e.getMessage() + ")");
		} catch (UnknownHostException e) {
			return DownloadAttempt.failure(Failure.TEMPORARY, "Unknown host: " + url);
		} catch (IOException e) {
			return DownloadAttempt.failure(Failure.TEMPORARY, "Download failed: " + url + " (" + e.getMessage() + ")");
		}
	}

	@NotNull
	private DownloadAttempt refused(@NotNull HttpURLConnection connection, int responseCode) throws IOException {
		String responseMessage = connection.getResponseMessage();
		String status = responseMessage == null || responseMessage.isBlank()
				? Integer.toString(responseCode)
				: responseCode + " " + responseMessage;

		if (responseCode == HttpURLConnection.HTTP_NOT_FOUND)
			return DownloadAttempt.failure(Failure.NOT_FOUND, "File not found (" + status + "): " + connection.getURL());

		boolean temporary = responseCode >= HttpURLConnection.HTTP_INTERNAL_ERROR
				|| responseCode == REQUEST_TIMEOUT || responseCode == TOO_MANY_REQUESTS;
		return DownloadAttempt.failure(temporary ? Failure.TEMPORARY : Failure.PERMANENT,
				"Download failed (" + status + "): " + connection.getURL());
	}
}
