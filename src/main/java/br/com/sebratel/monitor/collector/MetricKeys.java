package br.com.sebratel.monitor.collector;

/**
 * Chaves dos valores extraidos das metricas. Contadores de histograma e de consumidor levam o rotulo depois do separador.
 */
public final class MetricKeys {

    public static final String SEPARATOR = "|";

    public static final String HEAP_USED = "heapUsed";
    public static final String HEAP_MAX = "heapMax";
    public static final String CPU = "cpu";
    public static final String UPTIME = "uptime";

    public static final String REQUESTS = "requests";
    public static final String SERVER_ERRORS = "serverErrors";
    /** {@code latency|<le>}: requisicoes com duracao ate {@code le} segundos (bucket do histograma). */
    public static final String LATENCY_BUCKET = "latency";
    /** {@code consumer|<consumidor>|<classe de status>}: requisicoes do consumidor no gateway. */
    public static final String CONSUMER = "consumer";

    private MetricKeys() {
    }

    public static String of(String... parts) {
        return String.join(SEPARATOR, parts);
    }
}
