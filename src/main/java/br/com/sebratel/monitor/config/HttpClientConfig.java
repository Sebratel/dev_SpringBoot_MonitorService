package br.com.sebratel.monitor.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Configuration
public class HttpClientConfig {

    /**
     * Cliente das coletas e do envio ao Alertmanager. HttpURLConnection (bloqueante) basta: cada coleta roda na sua
     * thread virtual. Timeout de conexao e de leitura iguais ao limite da coleta.
     */
    @Bean
    public RestClient monitorRestClient(MonitorProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.scrapeTimeout());
        factory.setReadTimeout(properties.scrapeTimeout());
        return RestClient.builder().requestFactory(factory).build();
    }

    /** Uma thread virtual por alvo: as coletas rodam em paralelo e a mais lenta define o tempo da rodada. */
    @Bean(destroyMethod = "close")
    public ExecutorService scrapeExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
