package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.model.ConsumerTraffic;
import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AlertRuleCatalogTest {

    private final AlertRuleCatalog catalog = new AlertRuleCatalog(AlertEvaluatorTest.properties());

    @Test
    void healthyGatewayTriggersNothing() {
        assertThat(triggered(gateway(2, 5.0, 0.01, 0.3, List.of(), List.of()))).isEmpty();
    }

    @Test
    void degradedGatewayTriggersTheMatchingRules() {
        GatewaySummary g = gateway(1, 5.0, 0.2, 12.0, List.of("massivas"),
                List.of(new ConsumerTraffic("portal", 3.0, 2.5, 0.0)));

        assertThat(triggered(g)).containsExactlyInAnyOrder("GatewayComMenosInstancias", "TaxaDeErro5xxAlta",
                "LatenciaP95Alta", "CircuitoAberto", "ConsumidorRecebendo403Ou429");
    }

    @Test
    void noInstanceIsGatewayDownNotFewerInstances() {
        assertThat(triggered(gateway(0, null, null, null, List.of(), List.of()))).containsExactly("GatewayForaDoAr");
    }

    @Test
    void errorRatioDoesNotAlertWithAlmostNoTraffic() {
        assertThat(triggered(gateway(2, 0.05, 1.0, 0.1, List.of(), List.of()))).isEmpty();
    }

    private List<String> triggered(GatewaySummary gateway) {
        MonitorSnapshot snapshot = new MonitorSnapshot(Instant.EPOCH, gateway, List.of());
        return catalog.findAll().stream()
                .filter(rule -> !rule.check().apply(snapshot).isEmpty())
                .map(AlertRule::name)
                .collect(Collectors.toList());
    }

    private static GatewaySummary gateway(int up, Double rps, Double errorRatio, Double p95, List<String> open,
                                          List<ConsumerTraffic> consumers) {
        return new GatewaySummary(up, 2, rps, errorRatio, p95, Map.of(), consumers, List.of(), open);
    }
}
