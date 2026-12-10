package br.com.sebratel.monitor.model;

/**
 * Uma instancia do gateway (o balanceamento aparece comparando as taxas entre elas).
 */
public record InstanceStatus(
        String instance,
        boolean up,
        String health,
        Double requestsPerSecond,
        Double heapRatio,
        Double cpu,
        Double uptimeSeconds,
        String error) {
}
