package br.com.sebratel.monitor.dto;

import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.MonitorSnapshot;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Um ponto do historico, enxuto: sem consumidores nem instancias, que so interessam no estado atual.
 */
public record HistoryPointDTO(
        Instant timestamp,
        int gatewayInstancesUp,
        Double gatewayRequestsPerSecond,
        Double gatewayErrorRatio,
        Double gatewayP95Seconds,
        Map<String, Double> gatewayByStatus,
        List<ServicePointDTO> services) {

    public static HistoryPointDTO from(MonitorSnapshot snapshot) {
        GatewaySummary g = snapshot.gateway();
        List<ServicePointDTO> services = snapshot.services().stream()
                .map(s -> new ServicePointDTO(s.name(), s.up(), s.requestsPerSecond(), s.errorRatio(), s.p95Seconds(), s.heapRatio()))
                .toList();
        return new HistoryPointDTO(snapshot.timestamp(), g.instancesUp(), g.requestsPerSecond(), g.errorRatio(), g.p95Seconds(),
                g.byStatus(), services);
    }
}
