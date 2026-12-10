package br.com.sebratel.monitor.model;

import java.util.List;
import java.util.Map;

/**
 * O gateway como um todo, somando as instancias.
 *
 * @param instancesUp       instancias que responderam
 * @param instancesTotal    instancias encontradas no DNS
 * @param requestsPerSecond requisicoes por segundo
 * @param errorRatio        fracao das respostas com 5xx
 * @param p95Seconds        latencia p95 das rotas (sem as lentas conhecidas)
 * @param byStatus          requisicoes por segundo por classe de status (2xx, 3xx, 4xx, 5xx)
 * @param consumers         trafego por consumidor, do maior para o menor
 * @param instances         cada instancia
 * @param openCircuits      circuit breakers abertos (um por servico)
 */
public record GatewaySummary(
        int instancesUp,
        int instancesTotal,
        Double requestsPerSecond,
        Double errorRatio,
        Double p95Seconds,
        Map<String, Double> byStatus,
        List<ConsumerTraffic> consumers,
        List<InstanceStatus> instances,
        List<String> openCircuits) {
}
