package br.com.sebratel.monitor;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.security.Security;

/**
 * Monitoria do API Gateway e dos servicos atras dele: coleta as metricas de cada um, guarda as ultimas horas em
 * memoria, avalia os alertas e serve a tela em {@code /}.
 */
@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
public class MonitorServiceApplication {

    public static void main(String[] args) {
        // Instancia do gateway recriada ou escalada muda de IP: o cache de DNS do JVM cai para 10 s (o padrao e 30 s).
        Security.setProperty("networkaddress.cache.ttl", "10");
        Security.setProperty("networkaddress.cache.negative.ttl", "5");
        SpringApplication.run(MonitorServiceApplication.class, args);
    }
}
