package br.com.sebratel.monitor.model;

import java.time.Instant;
import java.util.List;

/**
 * Uma rodada de coleta: o gateway e todos os servicos no mesmo instante.
 */
public record MonitorSnapshot(Instant timestamp, GatewaySummary gateway, List<ServiceStatus> services) {

    public long servicesUp() {
        return services.stream().filter(ServiceStatus::up).count();
    }
}
