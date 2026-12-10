package br.com.sebratel.monitor.alert;

import java.time.Instant;
import java.util.Map;

/**
 * Alerta acompanhado pelo avaliador.
 *
 * @param name     nome da regra
 * @param severity gravidade (critical, warning, info)
 * @param state    PENDING, FIRING ou RESOLVED
 * @param labels   rotulos da ocorrencia
 * @param summary  descricao
 * @param since    desde quando a condicao vale
 * @param firingAt quando passou a disparar (nulo enquanto PENDING)
 * @param endedAt  quando deixou de valer (so RESOLVED)
 */
public record Alert(
        String name,
        String severity,
        AlertStateEnum state,
        Map<String, String> labels,
        String summary,
        Instant since,
        Instant firingAt,
        Instant endedAt) {

    Alert firing(Instant at, String newSummary) {
        return new Alert(name, severity, AlertStateEnum.FIRING, labels, newSummary, since, at, null);
    }

    Alert withSummary(String newSummary) {
        return new Alert(name, severity, state, labels, newSummary, since, firingAt, endedAt);
    }

    Alert resolved(Instant at) {
        return new Alert(name, severity, AlertStateEnum.RESOLVED, labels, summary, since, firingAt, at);
    }
}
