package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.config.MonitorProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Envia alertas ao Alertmanager ja existente na Sebratel (stack monitoring-containers), que os entrega ao n8n e dali
 * por e-mail. API v2: {@code POST /api/v2/alerts} com rotulos, anotacoes e, no resolvido, {@code endsAt}.
 * Sem URL configurada, os alertas ficam so na tela.
 */
@Slf4j
@Component
public class AlertmanagerClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final MonitorProperties.Alerts config;

    public AlertmanagerClient(RestClient monitorRestClient, ObjectMapper objectMapper, MonitorProperties properties) {
        this.restClient = monitorRestClient;
        this.objectMapper = objectMapper;
        this.config = properties.alerts();
    }

    public void send(List<Alert> alerts) {
        if (!config.sendingEnabled()) {
            return;
        }
        String body;
        try {
            body = objectMapper.writeValueAsString(alerts.stream().map(this::toPayload).toList());
        } catch (JsonProcessingException e) {
            log.error("Nao foi possivel montar o envio de {} alerta(s) ao Alertmanager", alerts.size(), e);
            return;
        }
        try {
            restClient.post().uri(URI.create(config.alertmanagerUrl() + "/api/v2/alerts"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Alertmanager ({}) nao aceitou {} alerta(s): {}", config.alertmanagerUrl(), alerts.size(), e.getMessage());
        }
    }

    Map<String, Object> toPayload(Alert alert) {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("alertname", alert.name());
        labels.put("severity", alert.severity());
        labels.put("origem", config.origin());
        labels.putAll(alert.labels());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("labels", labels);
        payload.put("annotations", Map.of("summary", alert.summary()));
        payload.put("startsAt", (alert.firingAt() == null ? alert.since() : alert.firingAt()).toString());
        if (alert.endedAt() != null) {
            payload.put("endsAt", alert.endedAt().toString());
        }
        return payload;
    }
}
