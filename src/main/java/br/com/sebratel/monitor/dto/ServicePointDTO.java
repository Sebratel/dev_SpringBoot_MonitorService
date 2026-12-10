package br.com.sebratel.monitor.dto;

/** Um servico num ponto do historico (so o que os graficos e as linhas de tendencia usam). */
public record ServicePointDTO(String name, boolean up, Double requestsPerSecond, Double errorRatio, Double p95Seconds,
                              Double heapRatio) {
}
