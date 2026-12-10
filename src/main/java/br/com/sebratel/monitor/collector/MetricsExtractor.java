package br.com.sebratel.monitor.collector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * Extrai das metricas brutas o que a tela usa. Os nomes das metricas sao os do Micrometer no formato Prometheus,
 * os mesmos que o gateway e os servicos ja exportam (nada muda neles).
 */
public final class MetricsExtractor {

    static final String SLOW_ROUTE_PREFIX = "slow-";

    private MetricsExtractor() {
    }

    /** Heap, CPU e tempo no ar: iguais para gateway e servicos. */
    public static Map<String, Double> gauges(List<Sample> samples) {
        Map<String, Double> gauges = new HashMap<>();
        double heapUsed = sum(samples, "jvm_memory_used_bytes", s -> "heap".equals(s.label("area")));
        double heapMax = sum(samples, "jvm_memory_max_bytes", s -> "heap".equals(s.label("area")) && s.value() > 0);
        if (heapUsed > 0) {
            gauges.put(MetricKeys.HEAP_USED, heapUsed);
        }
        if (heapMax > 0) {
            gauges.put(MetricKeys.HEAP_MAX, heapMax);
        }
        first(samples, "process_cpu_usage").ifPresent(v -> gauges.put(MetricKeys.CPU, v));
        first(samples, "process_uptime_seconds").ifPresent(v -> gauges.put(MetricKeys.UPTIME, v));
        return gauges;
    }

    /**
     * Contadores de um servico Spring MVC ({@code http_server_requests_seconds}). As chamadas ao proprio actuator
     * (inclusive as desta coleta) ficam de fora.
     */
    public static Map<String, Double> serviceCounters(List<Sample> samples) {
        Predicate<Sample> business = s -> !s.label("uri").startsWith("/actuator");
        Map<String, Double> counters = new HashMap<>();
        counters.put(MetricKeys.REQUESTS, sum(samples, "http_server_requests_seconds_count", business));
        counters.put(MetricKeys.SERVER_ERRORS, sum(samples, "http_server_requests_seconds_count",
                business.and(s -> s.label("status").startsWith("5"))));
        addBuckets(counters, samples, "http_server_requests_seconds_bucket", business);
        return counters;
    }

    /**
     * Contadores do gateway: requisicoes por consumidor e classe de status ({@code gateway_consumer_requests_total})
     * e o histograma de latencia das rotas ({@code spring_cloud_gateway_requests_seconds}), sem as rotas lentas
     * conhecidas (relatorios de minutos distorceriam o p95).
     */
    public static Map<String, Double> gatewayCounters(List<Sample> samples) {
        Map<String, Double> counters = new HashMap<>();
        double total = 0;
        double serverErrors = 0;
        for (Sample s : samples) {
            if (!"gateway_consumer_requests_total".equals(s.name())) {
                continue;
            }
            total += s.value();
            if ("5xx".equals(s.label("status"))) {
                serverErrors += s.value();
            }
            counters.merge(MetricKeys.of(MetricKeys.CONSUMER, s.label("consumer"), s.label("status")), s.value(), Double::sum);
        }
        counters.put(MetricKeys.REQUESTS, total);
        counters.put(MetricKeys.SERVER_ERRORS, serverErrors);
        addBuckets(counters, samples, "spring_cloud_gateway_requests_seconds_bucket",
                s -> !s.label("routeId").startsWith(SLOW_ROUTE_PREFIX));
        return counters;
    }

    /** Circuit breakers abertos no gateway ({@code resilience4j_circuitbreaker_state{state="open"} == 1}). */
    public static List<String> openCircuits(List<Sample> samples) {
        TreeSet<String> open = new TreeSet<>();
        for (Sample s : samples) {
            if ("resilience4j_circuitbreaker_state".equals(s.name()) && "open".equals(s.label("state")) && s.value() >= 1) {
                open.add(s.label("name"));
            }
        }
        return List.copyOf(open);
    }

    private static void addBuckets(Map<String, Double> counters, List<Sample> samples, String name, Predicate<Sample> filter) {
        for (Sample s : samples) {
            if (name.equals(s.name()) && filter.test(s)) {
                counters.merge(MetricKeys.of(MetricKeys.LATENCY_BUCKET, s.label("le")), s.value(), Double::sum);
            }
        }
    }

    private static double sum(List<Sample> samples, String name, Predicate<Sample> filter) {
        double total = 0;
        for (Sample s : samples) {
            if (name.equals(s.name()) && filter.test(s) && Double.isFinite(s.value())) {
                total += s.value();
            }
        }
        return total;
    }

    private static OptionalDouble first(List<Sample> samples, String name) {
        for (Sample s : samples) {
            if (name.equals(s.name()) && Double.isFinite(s.value())) {
                return OptionalDouble.of(s.value());
            }
        }
        return OptionalDouble.empty();
    }
}
