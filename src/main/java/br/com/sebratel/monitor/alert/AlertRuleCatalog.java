package br.com.sebratel.monitor.alert;

import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.model.ConsumerTraffic;
import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.InstanceStatus;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import br.com.sebratel.monitor.model.ServiceStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * As regras de alerta. Sao as mesmas que existiam no Prometheus do gateway (mesmos nomes, gravidades e prazos), mais
 * o circuito aberto, que antes so aparecia no painel.
 */
@Component
public class AlertRuleCatalog {

    private final List<AlertRule> rules;

    public AlertRuleCatalog(MonitorProperties properties) {
        MonitorProperties.Alerts limits = properties.alerts();
        int minInstances = properties.gateway().minInstances();
        this.rules = List.of(
                new AlertRule("GatewayForaDoAr", AlertSeverityEnum.CRITICAL, Duration.ofMinutes(1),
                        s -> s.gateway().instancesUp() == 0
                                ? List.of(condition("Nenhuma instancia do API Gateway responde"))
                                : List.of()),
                new AlertRule("GatewayComMenosInstancias", AlertSeverityEnum.WARNING, Duration.ofMinutes(2),
                        s -> s.gateway().instancesUp() > 0 && s.gateway().instancesUp() < minInstances
                                ? List.of(condition("O gateway tem " + s.gateway().instancesUp() + " instancia(s) no ar (minimo "
                                + minInstances + ")"))
                                : List.of()),
                new AlertRule("ServicoForaDoAr", AlertSeverityEnum.CRITICAL, Duration.ofMinutes(1), AlertRuleCatalog::servicesDown),
                new AlertRule("TaxaDeErro5xxAlta", AlertSeverityEnum.WARNING, Duration.ofMinutes(5), s -> {
                    GatewaySummary g = s.gateway();
                    boolean high = g.errorRatio() != null && g.requestsPerSecond() != null
                            && g.errorRatio() > limits.errorRatio() && g.requestsPerSecond() > limits.minRequestsPerSecond();
                    return high ? List.of(condition(percent(g.errorRatio()) + " das respostas do gateway sao 5xx")) : List.of();
                }),
                new AlertRule("LatenciaP95Alta", AlertSeverityEnum.WARNING, Duration.ofMinutes(10), s -> {
                    Double p95 = s.gateway().p95Seconds();
                    return p95 != null && p95 > limits.p95Seconds()
                            ? List.of(condition(String.format(Locale.ROOT, "p95 do gateway em %.1f s (sem as rotas lentas)", p95)))
                            : List.of();
                }),
                new AlertRule("CircuitoAberto", AlertSeverityEnum.WARNING, Duration.ofMinutes(1), s ->
                        s.gateway().openCircuits().stream()
                                .map(name -> new AlertCondition(Map.of("circuit", name),
                                        "Circuit breaker " + name + " aberto: o gateway esta recusando chamadas ao servico"))
                                .toList()),
                new AlertRule("ConsumidorRecebendo403Ou429", AlertSeverityEnum.INFO, Duration.ofMinutes(10), s ->
                        s.gateway().consumers().stream()
                                .filter(c -> c.clientErrorsPerSecond() > limits.consumer4xxPerSecond())
                                .map(AlertRuleCatalog::consumerCondition)
                                .toList()),
                new AlertRule("HeapAlta", AlertSeverityEnum.WARNING, Duration.ofMinutes(10), s -> highHeap(s, limits.heapRatio())));
    }

    public List<AlertRule> findAll() {
        return rules;
    }

    private static List<AlertCondition> servicesDown(MonitorSnapshot snapshot) {
        return snapshot.services().stream()
                .filter(service -> !service.up())
                .map(service -> new AlertCondition(Map.of("service", service.name()),
                        "Servico " + service.name() + " nao responde" + (service.error() == null ? "" : " (" + service.error() + ")")))
                .toList();
    }

    private static AlertCondition consumerCondition(ConsumerTraffic consumer) {
        return new AlertCondition(Map.of("consumer", consumer.consumer()), String.format(Locale.ROOT,
                "O consumidor %s esta recebendo %.1f respostas 4xx/s (limite, permissao ou credencial)",
                consumer.consumer(), consumer.clientErrorsPerSecond()));
    }

    private static List<AlertCondition> highHeap(MonitorSnapshot snapshot, double limit) {
        List<AlertCondition> conditions = new ArrayList<>();
        for (InstanceStatus instance : snapshot.gateway().instances()) {
            if (instance.heapRatio() != null && instance.heapRatio() > limit) {
                conditions.add(new AlertCondition(Map.of("application", "api-gateway", "instance", instance.instance()),
                        "Heap em " + percent(instance.heapRatio()) + " no gateway (" + instance.instance() + ")"));
            }
        }
        for (ServiceStatus service : snapshot.services()) {
            if (service.heapRatio() != null && service.heapRatio() > limit) {
                conditions.add(new AlertCondition(Map.of("application", service.name(), "instance", service.instance()),
                        "Heap em " + percent(service.heapRatio()) + " no servico " + service.name()));
            }
        }
        return conditions;
    }

    private static AlertCondition condition(String summary) {
        return new AlertCondition(Map.of(), summary);
    }

    private static String percent(double ratio) {
        return String.format(Locale.ROOT, "%.1f%%", ratio * 100);
    }
}
