package me.whereareiam.attache.common;

import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpDownloaderTest {
	private final HttpDownloader downloader = new HttpDownloader("test", Duration.ofSeconds(2), Duration.ofMillis(300));
	private HttpServer server;

	@BeforeEach
	void setUp() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.start();
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	@Test
	void returnsTheFile() {
		server.createContext("/file", exchange -> {
			exchange.sendResponseHeaders(200, 3);
			exchange.getResponseBody().write("jar".getBytes());
			exchange.close();
		});

		assertArrayEquals("jar".getBytes(), downloader.download(url("/file")).getBytes());
	}

	@ParameterizedTest(name = "{0}: not found {1}, temporary {2}")
	@CsvSource({"404, true, false", "403, false, false", "408, false, true", "429, false, true", "503, false, true"})
	void tellsWhetherAnotherAttemptMaySucceed(int status, boolean notFound, boolean temporary) {
		server.createContext("/file", exchange -> {
			exchange.sendResponseHeaders(status, -1);
			exchange.close();
		});

		DownloadAttempt attempt = downloader.download(url("/file"));

		assertEquals(notFound, attempt.isNotFound());
		assertEquals(temporary, attempt.isTemporary());
		assertTrue(attempt.getMessage().contains(Integer.toString(status)), attempt.getMessage());
		assertTrue(attempt.getMessage().contains(url("/file")), attempt.getMessage());
	}

	@Test
	void namesAServerThatSendsNothing() {
		CountDownLatch finished = new CountDownLatch(1);
		server.createContext("/file", exchange -> {
			try {
				finished.await();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				exchange.close();
			}
		});

		DownloadAttempt attempt = downloader.download(url("/file"));
		finished.countDown();

		assertTrue(attempt.isTemporary());
		assertTrue(attempt.getMessage().startsWith("Download timed out: " + url("/file")), attempt.getMessage());
	}

	@Test
	void namesARefusedConnection() {
		String url = url("/file");
		server.stop(0);

		DownloadAttempt attempt = downloader.download(url);

		assertTrue(attempt.isTemporary());
		assertTrue(attempt.getMessage().startsWith("Download failed: " + url), attempt.getMessage());
	}

	@NotNull
	private String url(@NotNull String path) {
		return "http://127.0.0.1:" + server.getAddress().getPort() + path;
	}
}
