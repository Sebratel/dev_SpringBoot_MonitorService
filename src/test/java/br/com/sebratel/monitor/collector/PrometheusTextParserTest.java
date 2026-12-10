package br.com.sebratel.monitor.collector;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PrometheusTextParserTest {

    @Test
    void readsNamesLabelsAndValuesIgnoringComments() {
        String body = """
                # HELP jvm_memory_used_bytes The amount of used memory
                # TYPE jvm_memory_used_bytes gauge
                jvm_memory_used_bytes{area="heap",id="G1 Eden Space"} 1.2E7
                process_cpu_usage 0.25
                http_server_requests_seconds_bucket{le="+Inf",uri="/api/v1/x"} 42 1712345678000
                """;

        List<Sample> samples = PrometheusTextParser.parse(body);

        assertThat(samples).hasSize(3);
        assertThat(samples.get(0).name()).isEqualTo("jvm_memory_used_bytes");
        assertThat(samples.get(0).label("id")).isEqualTo("G1 Eden Space");
        assertThat(samples.get(0).value()).isEqualTo(1.2E7);
        assertThat(samples.get(1).labels()).isEmpty();
        assertThat(samples.get(2).label("le")).isEqualTo("+Inf");
        assertThat(samples.get(2).value()).isEqualTo(42);
    }

    @Test
    void handlesEscapedQuotesBracesAndCommasInsideLabelValues() {
        Sample sample = PrometheusTextParser.parseLine("m{uri=\"/a/{id}\",msg=\"diz \\\"oi\\\", tchau\"} 1");

        assertThat(sample).isNotNull();
        assertThat(sample.label("uri")).isEqualTo("/a/{id}");
        assertThat(sample.label("msg")).isEqualTo("diz \"oi\", tchau");
    }

    @Test
    void skipsMalformedLinesWithoutFailing() {
        List<Sample> samples = PrometheusTextParser.parse("sem_valor\nquebrado{a=\"1\" 2\nbom 3\nruim abc\n");

        assertThat(samples).extracting(Sample::name).containsExactly("bom");
    }

    @Test
    void readsSpecialValues() {
        assertThat(PrometheusTextParser.parseLine("a NaN").value()).isNaN();
        assertThat(PrometheusTextParser.parseLine("a -Inf").value()).isEqualTo(Double.NEGATIVE_INFINITY);
    }
}
