package br.com.sebratel.monitor.model;

/**
 * Trafego de um consumidor do gateway (um sistema com credencial propria), somado entre as instancias.
 */
public record ConsumerTraffic(
        String consumer,
        double requestsPerSecond,
        double clientErrorsPerSecond,
        double serverErrorsPerSecond) {
}
