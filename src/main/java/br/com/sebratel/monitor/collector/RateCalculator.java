package br.com.sebratel.monitor.collector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Contas sobre contadores acumulados: taxa por segundo entre duas coletas e quantil de histograma, com a mesma
 * semantica do {@code rate()} e do {@code histogram_quantile()} do Prometheus.
 */
public final class RateCalculator {

    private static final String BUCKET_PREFIX = MetricKeys.LATENCY_BUCKET + MetricKeys.SEPARATOR;

    private RateCalculator() {
    }

    /**
     * Taxa por segundo de cada contador entre a leitura anterior e a atual. Contador menor que o anterior significa
     * que o processo reiniciou: a taxa usa o valor atual inteiro (como o Prometheus).
     *
     * @return taxas por chave, ou mapa vazio se nao ha intervalo valido
     */
    public static Map<String, Double> rates(TargetReading previous, TargetReading current) {
        if (previous == null || !previous.up() || !current.up()) {
            return Map.of();
        }
        double seconds = Duration.between(previous.readAt(), current.readAt()).toMillis() / 1000.0;
        if (seconds <= 0) {
            return Map.of();
        }
        Map<String, Double> rates = new HashMap<>();
        current.counters().forEach((key, value) -> {
            double before = previous.counters().getOrDefault(key, 0.0);
            double delta = value >= before ? value - before : value;
            rates.put(key, delta / seconds);
        });
        return rates;
    }

    /** Soma mapas de taxas (instancias do gateway). */
    public static Map<String, Double> sum(List<Map<String, Double>> maps) {
        Map<String, Double> total = new HashMap<>();
        maps.forEach(map -> map.forEach((key, value) -> total.merge(key, value, Double::sum)));
        return total;
    }

    /**
     * Quantil a partir das taxas dos buckets ({@code latency|<le>}), interpolando dentro do bucket.
     *
     * @return o quantil em segundos, ou nulo se nao houve requisicao no intervalo
     */
    public static Double quantile(double q, Map<String, Double> rates) {
        List<double[]> buckets = new ArrayList<>();
        rates.forEach((key, value) -> {
            if (key.startsWith(BUCKET_PREFIX)) {
                buckets.add(new double[]{parseBound(key.substring(BUCKET_PREFIX.length())), value});
            }
        });
        if (buckets.isEmpty()) {
            return null;
        }
        buckets.sort((a, b) -> Double.compare(a[0], b[0]));
        double total = buckets.get(buckets.size() - 1)[1];
        if (total <= 0) {
            return null;
        }
        double rank = q * total;
        double lowerBound = 0;
        double lowerCount = 0;
        for (double[] bucket : buckets) {
            if (bucket[1] >= rank) {
                if (Double.isInfinite(bucket[0])) {
                    return lowerBound;
                }
                double inBucket = bucket[1] - lowerCount;
                if (inBucket <= 0) {
                    return bucket[0];
                }
                return lowerBound + (bucket[0] - lowerBound) * (rank - lowerCount) / inBucket;
            }
            lowerBound = bucket[0];
            lowerCount = bucket[1];
        }
        return lowerBound;
    }

    /** Fracao entre duas taxas, nula quando nao ha trafego. */
    public static Double ratio(Double part, Double total) {
        if (part == null || total == null || total <= 0) {
            return null;
        }
        return part / total;
    }

    private static double parseBound(String le) {
        return "+Inf".equals(le) ? Double.POSITIVE_INFINITY : Double.parseDouble(le);
    }
}
