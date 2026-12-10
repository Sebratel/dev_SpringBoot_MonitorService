package br.com.sebratel.monitor.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.LinkedHashMap;

/**
 * Configuracao da coleta ({@code monitor.*} no application.yml).
 *
 * @param scrapeInterval   intervalo entre coletas
 * @param scrapeTimeout    limite de cada chamada a um alvo
 * @param historyRetention quanto tempo de historico fica em memoria
 * @param gateway          como encontrar as instancias do gateway
 * @param services         nome do servico -> URL base (sem /actuator), na ordem em que aparecem na tela
 * @param alerts           regras e destino dos alertas
 */
@Validated
@ConfigurationProperties(prefix = "monitor")
public record MonitorProperties(
        @NotNull Duration scrapeInterval,
        @NotNull Duration scrapeTimeout,
        @NotNull Duration historyRetention,
        @Valid @NotNull Gateway gateway,
        @NotNull LinkedHashMap<String, String> services,
        @Valid @NotNull Alerts alerts) {

    /** Quantos pontos de historico cabem na retencao. */
    public int historyCapacity() {
        return (int) Math.max(1, historyRetention.toSeconds() / Math.max(1, scrapeInterval.toSeconds()));
    }

    /**
     * @param dnsName        nome que o DNS do Docker resolve para todas as instancias (um registro A por instancia)
     * @param managementPort porta do actuator do gateway (privada, so na rede gateway-backend)
     * @param minInstances   abaixo disso o gateway esta degradado
     */
    public record Gateway(@NotBlank String dnsName, int managementPort, int minInstances) {
    }

    /**
     * @param alertmanagerUrl URL do Alertmanager (vazio = so mostra na tela, nao envia)
     * @param origin          rotulo "origem" enviado em todo alerta (identifica a origem no e-mail)
     * @param resendInterval  de quanto em quanto tempo um alerta ativo e reenviado (o Alertmanager expira o que nao e renovado)
     * @param errorRatio      fracao de respostas 5xx do gateway que dispara alerta
     * @param minRequestsPerSecond abaixo deste trafego a taxa de erro nao alerta (poucas chamadas = fracao instavel)
     * @param p95Seconds      latencia p95 que dispara alerta
     * @param heapRatio       fracao do heap em uso que dispara alerta
     * @param consumer4xxPerSecond respostas 4xx por segundo de um consumidor que disparam alerta
     */
    public record Alerts(
            String alertmanagerUrl,
            @NotBlank String origin,
            @NotNull Duration resendInterval,
            double errorRatio,
            double minRequestsPerSecond,
            double p95Seconds,
            double heapRatio,
            double consumer4xxPerSecond) {

        public boolean sendingEnabled() {
            return alertmanagerUrl != null && !alertmanagerUrl.isBlank();
        }
    }
}
