package br.com.sebratel.monitor.collector;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MetricsExtractorTest {

    @Test
    void serviceCountersIgnoreActuatorCallsAndCountServerErrors() {
        List<Sample> samples = PrometheusTextParser.parse("""
                http_server_requests_seconds_count{uri="/api/v1/a",status="200"} 10
                http_server_requests_seconds_count{uri="/api/v1/a",status="503"} 2
                http_server_requests_seconds_count{uri="/actuator/prometheus",status="200"} 99
                http_server_requests_seconds_bucket{uri="/api/v1/a",status="200",le="0.1"} 8
                http_server_requests_seconds_bucket{uri="/api/v1/a",status="503",le="0.1"} 1
                http_server_requests_seconds_bucket{uri="/actuator/prometheus",status="200",le="0.1"} 99
                """);

        Map<String, Double> counters = MetricsExtractor.serviceCounters(samples);

        assertThat(counters.get(MetricKeys.REQUESTS)).isEqualTo(12);
        assertThat(counters.get(MetricKeys.SERVER_ERRORS)).isEqualTo(2);
        assertThat(counters.get("latency|0.1")).isEqualTo(9);
    }

    @Test
    void gatewayCountersGroupByConsumerAndSkipSlowRoutesInLatency() {
        List<Sample> samples = PrometheusTextParser.parse("""
                gateway_consumer_requests_total{consumer="n8n",status="2xx"} 100
                gateway_consumer_requests_total{consumer="n8n",status="5xx"} 5
                gateway_consumer_requests_total{consumer="portal",status="4xx"} 7
                spring_cloud_gateway_requests_seconds_bucket{routeId="svc-massivas",le="1.0"} 50
                spring_cloud_gateway_requests_seconds_bucket{routeId="slow-api-v1-consumo",le="1.0"} 3
                resilience4j_circuitbreaker_state{name="massivas",state="open"} 1
                resilience4j_circuitbreaker_state{name="pessoas",state="open"} 0
                resilience4j_circuitbreaker_state{name="pessoas",state="closed"} 1
                """);

        Map<String, Double> counters = MetricsExtractor.gatewayCounters(samples);

        assertThat(counters.get(MetricKeys.REQUESTS)).isEqualTo(112);
        assertThat(counters.get(MetricKeys.SERVER_ERRORS)).isEqualTo(5);
        assertThat(counters.get("consumer|portal|4xx")).isEqualTo(7);
        assertThat(counters.get("latency|1.0")).isEqualTo(50);
        assertThat(MetricsExtractor.openCircuits(samples)).containsExactly("massivas");
    }

    @Test
    void gaugesSumHeapPoolsAndIgnoreUndefinedMax() {
        List<Sample> samples = PrometheusTextParser.parse("""
                jvm_memory_used_bytes{area="heap",id="eden"} 100
                jvm_memory_used_bytes{area="heap",id="old"} 300
                jvm_memory_used_bytes{area="nonheap",id="meta"} 999
                jvm_memory_max_bytes{area="heap",id="eden"} -1
                jvm_memory_max_bytes{area="heap",id="old"} 1000
                process_cpu_usage 0.5
                process_uptime_seconds 60
                """);

        Map<String, Double> gauges = MetricsExtractor.gauges(samples);

        assertThat(gauges).containsEntry(MetricKeys.HEAP_USED, 400.0).containsEntry(MetricKeys.HEAP_MAX, 1000.0)
                .containsEntry(MetricKeys.CPU, 0.5).containsEntry(MetricKeys.UPTIME, 60.0);
    }
}
