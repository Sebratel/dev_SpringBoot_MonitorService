package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.InstanceStatus;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import br.com.sebratel.monitor.model.ServiceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AlertEvaluatorTest {

    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");

    private MutableClock clock;
    private AlertmanagerClient alertmanager;
    private AlertEvaluator evaluator;

    @BeforeEach
    void setUp() {
        MonitorProperties properties = properties();
        clock = new MutableClock(T0);
        alertmanager = mock(AlertmanagerClient.class);
        evaluator = new AlertEvaluator(new AlertRuleCatalog(properties), alertmanager, properties, clock);
    }

    @Test
    void serviceDownIsPendingUntilTheHoldTimeThenFiresAndResolves() {
        evaluator.evaluate(snapshot(false));
        assertThat(evaluator.findActive()).singleElement().satisfies(a -> {
            assertThat(a.name()).isEqualTo("ServicoForaDoAr");
            assertThat(a.state()).isEqualTo(AlertStateEnum.PENDING);
            assertThat(a.labels()).containsEntry("service", "massivas");
        });
        verify(alertmanager, never()).send(anyList());

        clock.advance(Duration.ofSeconds(60));
        evaluator.evaluate(snapshot(false));
        assertThat(evaluator.findActive()).singleElement().extracting(Alert::state).isEqualTo(AlertStateEnum.FIRING);
        verify(alertmanager, times(1)).send(anyList());

        clock.advance(Duration.ofSeconds(15));
        evaluator.evaluate(snapshot(false));
        verify(alertmanager, times(1)).send(anyList()); // dentro do intervalo de reenvio

        clock.advance(Duration.ofSeconds(15));
        evaluator.evaluate(snapshot(true));
        assertThat(evaluator.findActive()).isEmpty();
        assertThat(evaluator.findRecentlyResolved()).singleElement().satisfies(a -> {
            assertThat(a.state()).isEqualTo(AlertStateEnum.RESOLVED);
            assertThat(a.endedAt()).isEqualTo(T0.plusSeconds(90));
        });
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Alert>> sent = ArgumentCaptor.forClass(List.class);
        verify(alertmanager, times(2)).send(sent.capture());
        assertThat(sent.getValue()).singleElement().extracting(Alert::state).isEqualTo(AlertStateEnum.RESOLVED);
    }

    @Test
    void conditionThatClearsWhilePendingIsDroppedWithoutSending() {
        evaluator.evaluate(snapshot(false));
        clock.advance(Duration.ofSeconds(30));
        evaluator.evaluate(snapshot(true));

        assertThat(evaluator.findActive()).isEmpty();
        assertThat(evaluator.findRecentlyResolved()).isEmpty();
        verify(alertmanager, never()).send(anyList());
    }

    @Test
    void firingAlertIsResentAfterTheResendInterval() {
        evaluator.evaluate(snapshot(false));
        clock.advance(Duration.ofSeconds(60));
        evaluator.evaluate(snapshot(false));
        clock.advance(Duration.ofSeconds(60));
        evaluator.evaluate(snapshot(false));

        verify(alertmanager, times(2)).send(anyList());
    }

    private static MonitorSnapshot snapshot(boolean massivasUp) {
        GatewaySummary gateway = new GatewaySummary(2, 2, 1.0, 0.0, 0.2, Map.of(), List.of(),
                List.of(new InstanceStatus("10.0.0.1", true, "UP", 0.5, 0.3, 0.1, 100.0, null)), List.of());
        ServiceStatus massivas = new ServiceStatus("massivas", "massivas:8101", massivasUp, massivasUp ? "UP" : "UNKNOWN",
                null, null, null, 0.4, 0.1, 100.0, massivasUp ? null : "ConnectException");
        return new MonitorSnapshot(T0, gateway, List.of(massivas));
    }

    static MonitorProperties properties() {
        LinkedHashMap<String, String> services = new LinkedHashMap<>();
        services.put("massivas", "http://massivas:8101");
        return new MonitorProperties(Duration.ofSeconds(15), Duration.ofSeconds(3), Duration.ofHours(6),
                new MonitorProperties.Gateway("api-gateway", 8086, 2), services,
                new MonitorProperties.Alerts("http://alertmanager:9093", "api-gateway", Duration.ofMinutes(1),
                        0.05, 0.1, 10, 0.85, 1));
    }

    /** Relogio que o teste avanca. */
    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
