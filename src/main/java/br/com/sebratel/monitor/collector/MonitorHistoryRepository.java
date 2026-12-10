package br.com.sebratel.monitor.collector;

import br.com.sebratel.monitor.config.MonitorProperties;
import br.com.sebratel.monitor.model.MonitorSnapshot;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * Historico das ultimas horas em memoria (janela deslizante). Historico longo e responsabilidade do Grafana da
 * Sebratel; aqui fica so o suficiente para a tela e para os alertas com "por N minutos".
 */
@Component
public class MonitorHistoryRepository {

    private final int capacity;
    private final Deque<MonitorSnapshot> snapshots = new ArrayDeque<>();

    public MonitorHistoryRepository(MonitorProperties properties) {
        this.capacity = properties.historyCapacity();
    }

    public synchronized void save(MonitorSnapshot snapshot) {
        snapshots.addLast(snapshot);
        while (snapshots.size() > capacity) {
            snapshots.removeFirst();
        }
    }

    public synchronized Optional<MonitorSnapshot> findLatest() {
        return Optional.ofNullable(snapshots.peekLast());
    }

    /** Pontos desde {@code since}, reduzidos a no maximo {@code maxPoints} (um a cada N, sempre com o mais recente). */
    public synchronized List<MonitorSnapshot> findSince(Instant since, int maxPoints) {
        List<MonitorSnapshot> window = new ArrayList<>();
        for (MonitorSnapshot snapshot : snapshots) {
            if (!snapshot.timestamp().isBefore(since)) {
                window.add(snapshot);
            }
        }
        if (window.size() <= maxPoints || maxPoints <= 0) {
            return window;
        }
        int step = (int) Math.ceil(window.size() / (double) maxPoints);
        List<MonitorSnapshot> reduced = new ArrayList<>();
        for (int i = window.size() - 1; i >= 0; i -= step) {
            reduced.add(0, window.get(i));
        }
        return reduced;
    }
}
