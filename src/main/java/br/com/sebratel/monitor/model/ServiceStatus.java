package br.com.sebratel.monitor.model;

/**
 * Situacao de um servico atras do gateway numa coleta. Taxas e latencia sao nulas quando nao ha coleta anterior
 * para comparar (primeira rodada ou servico que acabou de voltar).
 *
 * @param name              nome do servico (massivas, splitters, ...)
 * @param instance          host:porta consultado
 * @param up                respondeu as metricas
 * @param health            status do /actuator/health
 * @param requestsPerSecond requisicoes de negocio por segundo (sem o actuator)
 * @param errorRatio        fracao das respostas com status 5xx
 * @param p95Seconds        latencia p95 no intervalo
 * @param heapRatio         heap em uso / heap maximo
 * @param cpu               uso de CPU do processo (0 a 1)
 * @param uptimeSeconds     tempo desde que o processo subiu
 * @param error             motivo da falha de coleta
 */
public record ServiceStatus(
        String name,
        String instance,
        boolean up,
        String health,
        Double requestsPerSecond,
        Double errorRatio,
        Double p95Seconds,
        Double heapRatio,
        Double cpu,
        Double uptimeSeconds,
        String error) {
}
