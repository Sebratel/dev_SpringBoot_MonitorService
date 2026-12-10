package br.com.sebratel.monitor.collector;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Le {@code /actuator/prometheus} e {@code /actuator/health} de um alvo. Falha de rede ou resposta diferente de 2xx
 * vira leitura "fora do ar" com o motivo, nunca excecao: um alvo ruim nao pode parar a coleta dos outros.
 */
@Slf4j
@Component
public class TargetScraper {

    static final String UNKNOWN = "UNKNOWN";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public TargetScraper(RestClient monitorRestClient, ObjectMapper objectMapper, Clock clock) {
        this.restClient = monitorRestClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public TargetReading scrapeGateway(String instance, String baseUrl) {
        return scrape("gateway", instance, baseUrl, true);
    }

    public TargetReading scrapeService(String name, String baseUrl) {
        return scrape(name, URI.create(baseUrl).getAuthority(), baseUrl, false);
    }

    private TargetReading scrape(String target, String instance, String baseUrl, boolean gateway) {
        Instant now = clock.instant();
        String health = readHealth(baseUrl);
        HttpResult response;
        try {
            response = get(baseUrl + "/actuator/prometheus");
        } catch (RestClientException e) {
            return TargetReading.failed(target, instance, health, now, describe(e));
        }
        if (!response.ok()) {
            return TargetReading.failed(target, instance, health, now, "HTTP " + response.status() + " em /actuator/prometheus");
        }
        List<Sample> samples = PrometheusTextParser.parse(response.body());
        Map<String, Double> counters = gateway ? MetricsExtractor.gatewayCounters(samples) : MetricsExtractor.serviceCounters(samples);
        List<String> openCircuits = gateway ? MetricsExtractor.openCircuits(samples) : List.of();
        return new TargetReading(target, instance, true, health, now, MetricsExtractor.gauges(samples), counters, openCircuits, null);
    }

    private String readHealth(String baseUrl) {
        try {
            HttpResult response = get(baseUrl + "/actuator/health");
            JsonNode status = objectMapper.readTree(response.body()).path("status");
            if (status.isTextual()) {
                return status.asText();
            }
            return response.ok() ? "UP" : "DOWN";
        } catch (JsonProcessingException e) {
            return UNKNOWN;
        } catch (RestClientException e) {
            log.debug("Saude de {} indisponivel: {}", baseUrl, describe(e));
            return UNKNOWN;
        }
    }

    /** GET sem tratar 4xx/5xx como excecao: o status entra na leitura. */
    private HttpResult get(String url) {
        return restClient.get().uri(URI.create(url)).exchange((request, response) -> new HttpResult(
                response.getStatusCode().value(), StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8)));
    }

    /** Motivo curto e legivel (a causa de rede, nao a mensagem generica do Spring). */
    static String describe(RestClientException e) {
        Throwable cause = e.getMostSpecificCause();
        String type = cause.getClass().getSimpleName();
        return cause.getMessage() == null ? type : type + ": " + cause.getMessage();
    }
}
