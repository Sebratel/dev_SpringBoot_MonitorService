package br.com.sebratel.monitor.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Coleta contra um servidor HTTP de verdade (socket bloqueante, uma resposta por conexao), com o corpo que o
 * actuator devolve.
 */
class TargetScraperTest {

    private static final String METRICS = """
            # TYPE http_server_requests_seconds histogram
            http_server_requests_seconds_count{uri="/api/v1/x",status="200"} 4
            jvm_memory_used_bytes{area="heap",id="old"} 50
            jvm_memory_max_bytes{area="heap",id="old"} 100
            resilience4j_circuitbreaker_state{name="massivas",state="open"} 1
            """;

    private ServerSocket server;
    private Thread acceptor;
    private TargetScraper scraper;
    private String baseUrl;
    private volatile int metricsStatus = 200;

    @BeforeEach
    void setUp() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        acceptor = Thread.ofVirtual().start(this::serve);
        baseUrl = "http://127.0.0.1:" + server.getLocalPort();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(2));
        scraper = new TargetScraper(RestClient.builder().requestFactory(factory).build(), new ObjectMapper(), Clock.systemUTC());
    }

    @AfterEach
    void tearDown() throws IOException {
        server.close();
        acceptor.interrupt();
    }

    @Test
    void readsServiceMetricsAndHealthEvenWhenHealthIs503() {
        TargetReading reading = scraper.scrapeService("massivas", baseUrl);

        assertThat(reading.up()).isTrue();
        assertThat(reading.health()).isEqualTo("OUT_OF_SERVICE");
        assertThat(reading.instance()).isEqualTo("127.0.0.1:" + server.getLocalPort());
        assertThat(reading.counters()).containsEntry(MetricKeys.REQUESTS, 4.0);
        assertThat(reading.gauge(MetricKeys.HEAP_USED)).isEqualTo(50.0);
        assertThat(reading.openCircuits()).isEmpty();
    }

    @Test
    void gatewayReadingIncludesOpenCircuits() {
        assertThat(scraper.scrapeGateway("127.0.0.1", baseUrl).openCircuits()).containsExactly("massivas");
    }

    @Test
    void non2xxMetricsMeansDownWithTheReason() {
        metricsStatus = 500;

        TargetReading reading = scraper.scrapeService("massivas", baseUrl);

        assertThat(reading.up()).isFalse();
        assertThat(reading.error()).isEqualTo("HTTP 500 em /actuator/prometheus");
    }

    @Test
    void unreachableTargetIsDownWithoutThrowing() throws IOException {
        server.close();

        TargetReading reading = scraper.scrapeService("massivas", baseUrl);

        assertThat(reading.up()).isFalse();
        assertThat(reading.health()).isEqualTo(TargetScraper.UNKNOWN);
        assertThat(reading.error()).contains("Connect");
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String requestLine = in.readLine();
                for (String line = in.readLine(); line != null && !line.isEmpty(); line = in.readLine()) {
                    // descarta os cabecalhos
                }
                if (requestLine != null && requestLine.contains("/actuator/health")) {
                    respond(socket, 503, "{\"status\":\"OUT_OF_SERVICE\"}");
                } else {
                    respond(socket, metricsStatus, METRICS);
                }
            } catch (SocketException e) {
                return; // servidor fechado
            } catch (IOException e) {
                // conexao ruim: segue para a proxima
            }
        }
    }

    private static void respond(Socket socket, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + " X\r\nContent-Length: " + bytes.length + "\r\nConnection: close\r\n\r\n";
        OutputStream out = socket.getOutputStream();
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(bytes);
        out.flush();
    }
}
