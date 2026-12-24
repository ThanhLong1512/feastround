package io.github.thanhlong1512.feastround.gateway;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A service behind the gateway, small enough to read: it answers every request with its own name and remembers the
 * last request it got. A path containing {@code /slow} is answered only after {@link #SLOW}; one containing
 * {@code /together} only once {@link #expectTogether} requests have arrived, or after {@link #SLOW}.
 */
final class FakeService implements AutoCloseable {

    static final Duration SLOW = Duration.ofSeconds(3);

    record Received(String method, String pathAndQuery, Headers headers, String body) {}

    private final String name;
    private final HttpServer server;
    private final AtomicReference<Received> last = new AtomicReference<>();
    private volatile CountDownLatch together = new CountDownLatch(0);

    private FakeService(String name) throws IOException {
        this.name = name;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            last.set(new Received(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getRawPath()
                            + (exchange.getRequestURI().getRawQuery() == null
                                    ? ""
                                    : "?" + exchange.getRequestURI().getRawQuery()),
                    exchange.getRequestHeaders(),
                    body));
            if (exchange.getRequestURI().getPath().contains("/together")) {
                CountDownLatch all = together;
                all.countDown();
                try {
                    all.await(SLOW.toMillis(), TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (exchange.getRequestURI().getPath().contains("/slow")) {
                try {
                    Thread.sleep(SLOW);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] answer = name.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        });
        server.start();
    }

    static FakeService start(String name) {
        try {
            return new FakeService(name);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A URL where nothing listens: the port was free a moment ago and is closed again. */
    static String nobodyListening() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return "http://127.0.0.1:" + socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    Received lastRequest() {
        return last.get();
    }

    /** The next {@code /together} requests wait until this many of them are in. */
    void expectTogether(int requests) {
        together = new CountDownLatch(requests);
    }

    void forget() {
        last.set(null);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
