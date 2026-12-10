package br.com.sebratel.monitor.collector;

import br.com.sebratel.monitor.model.ConsumerTraffic;
import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.InstanceStatus;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import br.com.sebratel.monitor.model.ServiceStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transforma as leituras de uma rodada em {@link MonitorSnapshot}. Guarda a ultima leitura de cada alvo para
 * calcular as taxas na rodada seguinte (por isso e um objeto com estado, usado so pelo coletor).
 */
public class SnapshotBuilder {

    private static final double P95 = 0.95;

    private final Map<String, TargetReading> previous = new ConcurrentHashMap<>();

    public MonitorSnapshot build(Instant timestamp, List<TargetReading> gatewayReadings, List<TargetReading> serviceReadings) {
        GatewaySummary gateway = buildGateway(gatewayReadings);
        List<ServiceStatus> services = serviceReadings.stream().map(this::buildService).toList();
        // So a rodada atual fica guardada: instancia do gateway que sumiu do DNS nao acumula memoria.
        previous.clear();
        gatewayReadings.forEach(r -> previous.put(r.key(), r));
        serviceReadings.forEach(r -> previous.put(r.key(), r));
        return new MonitorSnapshot(timestamp, gateway, services);
    }

    private GatewaySummary buildGateway(List<TargetReading> readings) {
        List<Map<String, Double>> instanceRates = new ArrayList<>();
        List<InstanceStatus> instances = new ArrayList<>();
        TreeSet<String> openCircuits = new TreeSet<>();
        boolean anyRate = false;
        for (TargetReading reading : readings) {
            Map<String, Double> rates = RateCalculator.rates(previous.get(reading.key()), reading);
            anyRate |= !rates.isEmpty();
            instanceRates.add(rates);
            openCircuits.addAll(reading.openCircuits());
            instances.add(new InstanceStatus(reading.instance(), reading.up(), reading.health(),
                    rates.isEmpty() ? null : rates.get(MetricKeys.REQUESTS),
                    heapRatio(reading), reading.gauge(MetricKeys.CPU), reading.gauge(MetricKeys.UPTIME), reading.error()));
        }
        Map<String, Double> total = RateCalculator.sum(instanceRates);
        int up = (int) readings.stream().filter(TargetReading::up).count();
        if (!anyRate) {
            return new GatewaySummary(up, readings.size(), null, null, null, Map.of(), List.of(), instances, List.copyOf(openCircuits));
        }
        Double requests = total.getOrDefault(MetricKeys.REQUESTS, 0.0);
        return new GatewaySummary(up, readings.size(), requests,
                RateCalculator.ratio(total.get(MetricKeys.SERVER_ERRORS), requests),
                RateCalculator.quantile(P95, total),
                byStatus(total), consumers(total), instances, List.copyOf(openCircuits));
    }

    private ServiceStatus buildService(TargetReading reading) {
        Map<String, Double> rates = RateCalculator.rates(previous.get(reading.key()), reading);
        Double requests = rates.isEmpty() ? null : rates.get(MetricKeys.REQUESTS);
        return new ServiceStatus(reading.target(), reading.instance(), reading.up(), reading.health(), requests,
                RateCalculator.ratio(rates.get(MetricKeys.SERVER_ERRORS), requests),
                RateCalculator.quantile(P95, rates),
                heapRatio(reading), reading.gauge(MetricKeys.CPU), reading.gauge(MetricKeys.UPTIME), reading.error());
    }

    private static Map<String, Double> byStatus(Map<String, Double> rates) {
        Map<String, Double> byStatus = new TreeMap<>();
        forEachConsumer(rates, (consumer, status, value) -> byStatus.merge(status, value, Double::sum));
        return byStatus;
    }

    private static List<ConsumerTraffic> consumers(Map<String, Double> rates) {
        Map<String, double[]> byConsumer = new HashMap<>();
        forEachConsumer(rates, (consumer, status, value) -> {
            double[] totals = byConsumer.computeIfAbsent(consumer, c -> new double[3]);
            totals[0] += value;
            if ("4xx".equals(status)) {
                totals[1] += value;
            } else if ("5xx".equals(status)) {
                totals[2] += value;
            }
        });
        return byConsumer.entrySet().stream()
                .map(e -> new ConsumerTraffic(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .sorted(Comparator.comparingDouble(ConsumerTraffic::requestsPerSecond).reversed()
                        .thenComparing(ConsumerTraffic::consumer))
                .toList();
    }

    private static void forEachConsumer(Map<String, Double> rates, ConsumerRateConsumer action) {
        String prefix = MetricKeys.CONSUMER + MetricKeys.SEPARATOR;
        rates.forEach((key, value) -> {
            if (key.startsWith(prefix)) {
                String[] parts = key.substring(prefix.length()).split("\\" + MetricKeys.SEPARATOR, 2);
                if (parts.length == 2) {
                    action.accept(parts[0], parts[1], value);
                }
            }
        });
    }

    private static Double heapRatio(TargetReading reading) {
        Double used = reading.gauge(MetricKeys.HEAP_USED);
        Double max = reading.gauge(MetricKeys.HEAP_MAX);
        return RateCalculator.ratio(used, max);
    }

    /** Recebe consumidor, classe de status e taxa. */
    @FunctionalInterface
    private interface ConsumerRateConsumer {
        void accept(String consumer, String status, double value);
    }
}
