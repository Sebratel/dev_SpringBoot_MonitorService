package br.com.sebratel.monitor.collector;

import java.util.Map;

/**
 * Uma linha do formato de exposicao do Prometheus: {@code nome{rotulo="valor"} 12.5}.
 */
public record Sample(String name, Map<String, String> labels, double value) {

    public String label(String key) {
        return labels.getOrDefault(key, "");
    }
}
