package br.com.sebratel.monitor.controller;

import br.com.sebratel.monitor.collector.MonitorHistoryRepository;
import br.com.sebratel.monitor.model.GatewaySummary;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import br.com.sebratel.monitor.model.ServiceStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sobe o contexto inteiro (coleta desligada: initial-delay longo) e confere seguranca e formato das respostas.
 */
@SpringBootTest(properties = {
        "monitor.auth.user=tela",
        "monitor.auth.password=senha-de-teste",
        "monitor.initial-delay=1h",
        "monitor.gateway.dns-name=gateway.invalid"})
@AutoConfigureMockMvc
class MonitorControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private MonitorHistoryRepository history;

    @Test
    void everythingButHealthRequiresLogin() throws Exception {
        mvc.perform(get("/api/v1/monitor/overview")).andExpect(status().isUnauthorized());
        mvc.perform(get("/index.html")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/monitor/overview").with(httpBasic("tela", "errada"))).andExpect(status().isUnauthorized());
    }

    @Test
    void pageIsServedWithRestrictiveContentSecurityPolicy() throws Exception {
        mvc.perform(get("/index.html").with(httpBasic("tela", "senha-de-teste")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", org.hamcrest.Matchers.containsString("script-src 'self'")));
    }

    @Test
    void overviewAndHistoryUseTheStandardEnvelope() throws Exception {
        history.save(new MonitorSnapshot(Instant.now(),
                new GatewaySummary(2, 2, 3.0, 0.0, 0.12, Map.of("2xx", 3.0), List.of(), List.of(), List.of()),
                List.of(new ServiceStatus("massivas", "massivas:8101", true, "UP", 1.0, 0.0, 0.1, 0.5, 0.1, 60.0, null))));

        mvc.perform(get("/api/v1/monitor/overview").with(httpBasic("tela", "senha-de-teste")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.snapshot.gateway.instancesUp").value(2))
                .andExpect(jsonPath("$.data.snapshot.services[0].name").value("massivas"))
                .andExpect(jsonPath("$.meta.services[0]").value("massivas"))
                .andExpect(jsonPath("$.meta.scrapeIntervalSeconds").value(15));

        mvc.perform(get("/api/v1/monitor/history").param("minutes", "15").with(httpBasic("tela", "senha-de-teste")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].gatewayRequestsPerSecond").value(3.0))
                .andExpect(jsonPath("$.data[0].services[0].p95Seconds").value(0.1));

        mvc.perform(get("/api/v1/monitor/alerts").with(httpBasic("tela", "senha-de-teste")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").isArray())
                .andExpect(jsonPath("$.meta.alertmanager").value(false));
    }

    @Test
    void invalidHistoryWindowReturns400InTheEnvelope() throws Exception {
        mvc.perform(get("/api/v1/monitor/history").param("minutes", "0").with(httpBasic("tela", "senha-de-teste")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INVALID_PARAMETER"));
    }
}
