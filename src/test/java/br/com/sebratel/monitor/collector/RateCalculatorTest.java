package br.com.sebratel.monitor.collector;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RateCalculatorTest {

    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");

    @Test
    void rateIsDeltaPerSecondAndHandlesProcessRestart() {
        TargetReading before = reading(T0, Map.of("a", 100.0, "b", 500.0));
        TargetReading after = reading(T0.plusSeconds(10), Map.of("a", 150.0, "b", 20.0));

        Map<String, Double> rates = RateCalculator.rates(before, after);

        assertThat(rates.get("a")).isEqualTo(5.0);
        assertThat(rates.get("b")).isEqualTo(2.0);
    }

    @Test
    void noRateWithoutPreviousReadingOrWhenATargetWasDown() {
        TargetReading after = reading(T0, Map.of("a", 1.0));
        TargetReading down = TargetReading.failed("svc", "h", "UNKNOWN", T0.minusSeconds(15), "timeout");

        assertThat(RateCalculator.rates(null, after)).isEmpty();
        assertThat(RateCalculator.rates(down, after)).isEmpty();
    }

    @Test
    void quantileInterpolatesInsideTheBucketLikePrometheus() {
        // 100 req: 50 ate 0.1 s, 90 ate 0.5 s, 100 ate 1 s. p95 cai no bucket (0.5, 1]: 0.5 + 0.5 * (95-90)/10 = 0.75
        Map<String, Double> rates = Map.of("latency|0.1", 50.0, "latency|0.5", 90.0, "latency|1.0", 100.0, "latency|+Inf", 100.0);

        assertThat(RateCalculator.quantile(0.95, rates)).isCloseTo(0.75, within(1e-9));
    }

    @Test
    void quantileInTheInfiniteBucketReturnsTheLastFiniteBound() {
        Map<String, Double> rates = Map.of("latency|1.0", 10.0, "latency|+Inf", 100.0);

        assertThat(RateCalculator.quantile(0.95, rates)).isEqualTo(1.0);
    }

    @Test
    void quantileIsNullWithoutTraffic() {
        assertThat(RateCalculator.quantile(0.95, Map.of("latency|+Inf", 0.0))).isNull();
        assertThat(RateCalculator.quantile(0.95, Map.of())).isNull();
    }

    @Test
    void sumAndRatio() {
        assertThat(RateCalculator.sum(List.of(Map.of("a", 1.0), Map.of("a", 2.0, "b", 3.0)))).containsEntry("a", 3.0).containsEntry("b", 3.0);
        assertThat(RateCalculator.ratio(1.0, 4.0)).isEqualTo(0.25);
        assertThat(RateCalculator.ratio(1.0, 0.0)).isNull();
    }

    private static TargetReading reading(Instant at, Map<String, Double> counters) {
        return new TargetReading("svc", "h", true, "UP", at, Map.of(), counters, List.of(), null);
    }
}
