package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.model.MonitorSnapshot;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

/**
 * Regra de alerta: dispara quando a condicao vale por {@code holdFor} seguidos.
 *
 * @param name     nome do alerta (rotulo alertname)
 * @param severity gravidade
 * @param holdFor  por quanto tempo a condicao precisa valer antes de disparar
 * @param check    devolve as ocorrencias verdadeiras na foto da rodada
 */
public record AlertRule(String name, AlertSeverityEnum severity, Duration holdFor,
                        Function<MonitorSnapshot, List<AlertCondition>> check) {
}
