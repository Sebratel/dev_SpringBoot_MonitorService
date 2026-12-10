package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Avalia as regras a cada rodada, com a mesma semantica do Prometheus: a condicao fica PENDING ate valer pelo prazo
 * da regra, entao vira FIRING e vai ao Alertmanager; enquanto dispara, e reenviada periodicamente; quando deixa de
 * valer, e enviada como resolvida.
 */
@Component
public class AlertEvaluator {

    private static final int RECENT_LIMIT = 50;

    private final AlertRuleCatalog catalog;
    private final AlertmanagerClient alertmanager;
    private final Clock clock;
    private final Duration resendInterval;

    private final Map<String, Alert> active = new LinkedHashMap<>();
    private final Map<String, Instant> lastSent = new HashMap<>();
    private final Deque<Alert> recent = new ArrayDeque<>();

    public AlertEvaluator(AlertRuleCatalog catalog, AlertmanagerClient alertmanager, MonitorProperties properties, Clock clock) {
        this.catalog = catalog;
        this.alertmanager = alertmanager;
        this.clock = clock;
        this.resendInterval = properties.alerts().resendInterval();
    }

    public void evaluate(MonitorSnapshot snapshot) {
        Instant now = clock.instant();
        List<Alert> toSend = new ArrayList<>();
        synchronized (this) {
            Map<String, AlertCondition> seen = new HashMap<>();
            for (AlertRule rule : catalog.findAll()) {
                for (AlertCondition condition : rule.check().apply(snapshot)) {
                    String key = key(rule.name(), condition.labels());
                    seen.put(key, condition);
                    Alert alert = active.get(key);
                    if (alert == null) {
                        alert = new Alert(rule.name(), rule.severity().label(), AlertStateEnum.PENDING,
                                new TreeMap<>(condition.labels()), condition.summary(), now, null, null);
                    } else {
                        alert = alert.withSummary(condition.summary());
                    }
                    if (alert.state() == AlertStateEnum.PENDING && !now.isBefore(alert.since().plus(rule.holdFor()))) {
                        alert = alert.firing(now, condition.summary());
                    }
                    active.put(key, alert);
                    if (alert.state() == AlertStateEnum.FIRING && dueForResend(key, now)) {
                        toSend.add(alert);
                        lastSent.put(key, now);
                    }
                }
            }
            List<String> ended = active.keySet().stream().filter(key -> !seen.containsKey(key)).toList();
            for (String key : ended) {
                Alert alert = active.remove(key);
                lastSent.remove(key);
                if (alert.state() == AlertStateEnum.FIRING) {
                    Alert resolved = alert.resolved(now);
                    toSend.add(resolved);
                    recent.addFirst(resolved);
                    while (recent.size() > RECENT_LIMIT) {
                        recent.removeLast();
                    }
                }
            }
        }
        if (!toSend.isEmpty()) {
            alertmanager.send(toSend);
        }
    }

    /** Alertas ativos (FIRING primeiro, depois PENDING), mais graves primeiro. */
    public synchronized List<Alert> findActive() {
        return active.values().stream()
                .sorted(Comparator.comparing((Alert a) -> a.state() != AlertStateEnum.FIRING)
                        .thenComparing(a -> AlertSeverityEnum.valueOf(a.severity().toUpperCase(Locale.ROOT)))
                        .thenComparing(Alert::since))
                .toList();
    }

    /** Ultimos alertas resolvidos, do mais recente para o mais antigo. */
    public synchronized List<Alert> findRecentlyResolved() {
        return List.copyOf(recent);
    }

    private boolean dueForResend(String key, Instant now) {
        Instant last = lastSent.get(key);
        return last == null || !now.isBefore(last.plus(resendInterval));
    }

    private static String key(String name, Map<String, String> labels) {
        return name + new TreeMap<>(labels);
    }
}
