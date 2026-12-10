package br.com.sebratel.monitor.controller;

import br.com.sebratel.monitor.alert.AlertEvaluator;
import br.com.sebratel.monitor.collector.MonitorHistoryRepository;
import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.dto.AlertsDTO;
import br.com.sebratel.monitor.dto.ApiResponseDTO;
import br.com.sebratel.monitor.dto.HistoryPointDTO;
import br.com.sebratel.monitor.dto.OverviewDTO;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Dados da tela de monitoria. Tudo vem da memoria (a coleta roda em segundo plano): nenhuma chamada aqui toca o
 * gateway ou os servicos.
 */
@RestController
@RequestMapping("/api/v1/monitor")
public class MonitorController {

    private static final int MAX_HISTORY_POINTS = 240;

    private final MonitorHistoryRepository history;
    private final AlertEvaluator alertEvaluator;
    private final MonitorProperties properties;
    private final Clock clock;

    public MonitorController(MonitorHistoryRepository history, AlertEvaluator alertEvaluator, MonitorProperties properties,
                             Clock clock) {
        this.history = history;
        this.alertEvaluator = alertEvaluator;
        this.properties = properties;
        this.clock = clock;
    }

    @GetMapping("/overview")
    public ApiResponseDTO<OverviewDTO> getOverview() {
        OverviewDTO overview = new OverviewDTO(history.findLatest().orElse(null), alertEvaluator.findActive());
        return ApiResponseDTO.ok(overview, Map.of(
                "scrapeIntervalSeconds", properties.scrapeInterval().toSeconds(),
                "services", List.copyOf(properties.services().keySet()),
                "minGatewayInstances", properties.gateway().minInstances()));
    }

    @GetMapping("/history")
    public ApiResponseDTO<List<HistoryPointDTO>> getHistory(
            @RequestParam(defaultValue = "60") @Min(1) @Max(1440) int minutes) {
        List<HistoryPointDTO> points = history.findSince(clock.instant().minus(Duration.ofMinutes(minutes)), MAX_HISTORY_POINTS)
                .stream().map(HistoryPointDTO::from).toList();
        return ApiResponseDTO.ok(points, Map.of("minutes", minutes, "points", points.size(),
                "retentionMinutes", properties.historyRetention().toMinutes()));
    }

    @GetMapping("/alerts")
    public ApiResponseDTO<AlertsDTO> getAlerts() {
        AlertsDTO alerts = new AlertsDTO(alertEvaluator.findActive(), alertEvaluator.findRecentlyResolved());
        return ApiResponseDTO.ok(alerts, Map.of("alertmanager", properties.alerts().sendingEnabled()));
    }
}
