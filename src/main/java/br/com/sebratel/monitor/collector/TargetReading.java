package br.com.sebratel.monitor.collector;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * O que uma coleta leu de um alvo (uma instancia do gateway ou um servico).
 *
 * @param target       nome do alvo ("gateway" ou o nome do servico)
 * @param instance     endereco consultado (IP da instancia ou host do servico)
 * @param up           o {@code /actuator/prometheus} respondeu
 * @param health       status do {@code /actuator/health} (UP, DOWN, ...; UNKNOWN se nao respondeu)
 * @param readAt       quando foi lido
 * @param gauges       valores instantaneos (heap, CPU, tempo no ar)
 * @param counters     contadores acumulados desde que o processo subiu (viram taxa na comparacao com a coleta anterior)
 * @param openCircuits circuit breakers abertos (so o gateway tem)
 * @param error        motivo da falha, quando {@code up} e falso
 */
public record TargetReading(
        String target,
        String instance,
        boolean up,
        String health,
        Instant readAt,
        Map<String, Double> gauges,
        Map<String, Double> counters,
        List<String> openCircuits,
        String error) {

    public static TargetReading failed(String target, String instance, String health, Instant readAt, String error) {
        return new TargetReading(target, instance, false, health, readAt, Map.of(), Map.of(), List.of(), error);
    }

    public String key() {
        return target + "@" + instance;
    }

    public Double gauge(String name) {
        return gauges.get(name);
    }
}
