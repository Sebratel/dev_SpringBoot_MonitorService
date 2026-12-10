package br.com.sebratel.monitor.collector;

import br.com.sebratel.monitor.alert.AlertEvaluator;
import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;

/**
 * A cada intervalo: descobre as instancias do gateway, le todos os alvos em paralelo, monta a foto da rodada,
 * guarda no historico e avalia os alertas.
 */
@Slf4j
@Component
public class MetricsCollectorJob {

    private final MonitorProperties properties;
    private final GatewayInstanceResolver instanceResolver;
    private final TargetScraper scraper;
    private final MonitorHistoryRepository history;
    private final AlertEvaluator alertEvaluator;
    private final ExecutorService scrapeExecutor;
    private final Clock clock;
    private final SnapshotBuilder snapshotBuilder = new SnapshotBuilder();

    public MetricsCollectorJob(MonitorProperties properties, GatewayInstanceResolver instanceResolver, TargetScraper scraper,
                               MonitorHistoryRepository history, AlertEvaluator alertEvaluator,
                               ExecutorService scrapeExecutor, Clock clock) {
        this.properties = properties;
        this.instanceResolver = instanceResolver;
        this.scraper = scraper;
        this.history = history;
        this.alertEvaluator = alertEvaluator;
        this.scrapeExecutor = scrapeExecutor;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${monitor.scrape-interval}", initialDelayString = "${monitor.initial-delay:5s}")
    public void collect() {
        List<CompletableFuture<TargetReading>> gatewayCalls = new ArrayList<>();
        for (String ip : instanceResolver.resolve()) {
            String baseUrl = "http://" + ip + ":" + properties.gateway().managementPort();
            gatewayCalls.add(CompletableFuture.supplyAsync(() -> scraper.scrapeGateway(ip, baseUrl), scrapeExecutor));
        }
        List<CompletableFuture<TargetReading>> serviceCalls = new ArrayList<>();
        for (Map.Entry<String, String> service : properties.services().entrySet()) {
            serviceCalls.add(CompletableFuture.supplyAsync(
                    () -> scraper.scrapeService(service.getKey(), service.getValue()), scrapeExecutor));
        }
        MonitorSnapshot snapshot = snapshotBuilder.build(clock.instant(), join(gatewayCalls), join(serviceCalls));
        history.save(snapshot);
        alertEvaluator.evaluate(snapshot);
        log.debug("Coleta: gateway {}/{} instancias, servicos {}/{} no ar", snapshot.gateway().instancesUp(),
                snapshot.gateway().instancesTotal(), snapshot.servicesUp(), snapshot.services().size());
    }

    private static List<TargetReading> join(List<CompletableFuture<TargetReading>> calls) {
        return calls.stream().map(CompletableFuture::join).toList();
    }
}
