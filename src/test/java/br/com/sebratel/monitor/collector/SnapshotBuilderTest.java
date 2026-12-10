package br.com.sebratel.monitor.collector;

import br.com.sebratel.monitor.model.MonitorSnapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SnapshotBuilderTest {

    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");

    @Test
    void firstRoundHasNoRatesAndSecondRoundSumsGatewayInstances() {
        SnapshotBuilder builder = new SnapshotBuilder();
        MonitorSnapshot first = builder.build(T0,
                List.of(gateway("10.0.0.1", T0, 100, 0, 10), gateway("10.0.0.2", T0, 200, 0, 0)),
                List.of(service("massivas", T0, 50, 0)));

        assertThat(first.gateway().requestsPerSecond()).isNull();
        assertThat(first.gateway().instancesUp()).isEqualTo(2);
        assertThat(first.services().get(0).requestsPerSecond()).isNull();

        Instant t1 = T0.plusSeconds(10);
        MonitorSnapshot second = builder.build(t1,
                List.of(gateway("10.0.0.1", t1, 140, 5, 15), gateway("10.0.0.2", t1, 245, 0, 5)),
                List.of(service("massivas", t1, 70, 2)));

        assertThat(second.gateway().requestsPerSecond()).isEqualTo(10.0);
        assertThat(second.gateway().errorRatio()).isEqualTo(0.05);
        assertThat(second.gateway().byStatus()).containsEntry("5xx", 0.5).containsEntry("2xx", 8.5).containsEntry("4xx", 1.0);
        assertThat(second.gateway().consumers()).hasSize(1);
        assertThat(second.gateway().consumers().get(0).clientErrorsPerSecond()).isEqualTo(1.0);
        assertThat(second.gateway().instances()).extracting(i -> i.requestsPerSecond()).containsExactly(5.0, 5.0);
        assertThat(second.services().get(0).requestsPerSecond()).isEqualTo(2.0);
        assertThat(second.services().get(0).errorRatio()).isEqualTo(0.1);
        assertThat(second.services().get(0).heapRatio()).isEqualTo(0.5);
    }

    @Test
    void serviceDownKeepsTheReasonAndHasNoRates() {
        SnapshotBuilder builder = new SnapshotBuilder();
        TargetReading down = TargetReading.failed("pessoas", "pessoas-service-stage:8106", "UNKNOWN", T0, "ConnectException");

        MonitorSnapshot snapshot = builder.build(T0, List.of(), List.of(down));

        assertThat(snapshot.gateway().instancesTotal()).isZero();
        assertThat(snapshot.services().get(0).up()).isFalse();
        assertThat(snapshot.services().get(0).error()).isEqualTo("ConnectException");
        assertThat(snapshot.servicesUp()).isZero();
    }

    private static TargetReading gateway(String ip, Instant at, double ok, double serverErrors, double clientErrors) {
        Map<String, Double> counters = Map.of(
                MetricKeys.REQUESTS, ok + serverErrors + clientErrors,
                MetricKeys.SERVER_ERRORS, serverErrors,
                "consumer|n8n|2xx", ok,
                "consumer|n8n|5xx", serverErrors,
                "consumer|n8n|4xx", clientErrors,
                "latency|0.5", ok + serverErrors + clientErrors,
                "latency|+Inf", ok + serverErrors + clientErrors);
        return new TargetReading("gateway", ip, true, "UP", at, Map.of(), counters, List.of(), null);
    }

    private static TargetReading service(String name, Instant at, double requests, double serverErrors) {
        return new TargetReading(name, name + ":8101", true, "UP", at,
                Map.of(MetricKeys.HEAP_USED, 50.0, MetricKeys.HEAP_MAX, 100.0),
                Map.of(MetricKeys.REQUESTS, requests, MetricKeys.SERVER_ERRORS, serverErrors), List.of(), null);
    }
}
