package jenkins.plugins.office365connector;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import jenkins.model.Jenkins;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class HttpWorkerTest {

    private static final String DATA = "{\"text\":\"Hello\"}";

    private final List<String> requests = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private MockedStatic<Jenkins> staticJenkins;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.start();

        staticJenkins = mockStatic(Jenkins.class);
        staticJenkins.when(Jenkins::get).thenReturn(mock(Jenkins.class));
    }

    @AfterEach
    void tearDown() {
        staticJenkins.close();
        server.stop(0);
    }

    @Test
    void run_OnErrorResponse_LogsMessageFromWebhook() {

        // given
        respondWith(500, "Webhook message delivery failed");

        // when
        String log = runWorker();

        // then
        assertThat(requests, contains(DATA, DATA, DATA));
        assertThat(log, containsString("Webhook responded with status code - 500"));
        assertThat(log, containsString("Message from webhook - Webhook message delivery failed"));
        assertThat(log, not(containsString("Failed to post data")));
    }

    @Test
    void run_OnErrorResponseWithoutBody_LogsStatusCode() {

        // given
        respondWith(404, "");

        // when
        String log = runWorker();

        // then
        assertThat(log, containsString("Webhook responded with status code - 404"));
        assertThat(log, not(containsString("Failed to post data")));
    }

    @Test
    void run_OnSuccess_SendsDataOnce() {

        // given
        respondWith(200, "1");

        // when
        String log = runWorker();

        // then
        assertThat(requests, contains(DATA));
        assertThat(log, is(emptyString()));
    }

    private void respondWith(int statusCode, String message) {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        server.createContext("/", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(statusCode, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
    }

    private String runWorker() {
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/webhook";
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        new HttpWorker(url, DATA, 5000, new PrintStream(log, true, StandardCharsets.UTF_8)).run();
        return log.toString(StandardCharsets.UTF_8);
    }
}
