package br.com.sebratel.monitor.dto;

import br.com.sebratel.monitor.alert.Alert;
import br.com.sebratel.monitor.model.MonitorSnapshot;

import java.util.List;

/**
 * A ultima coleta e os alertas ativos: tudo que a tela mostra no estado atual.
 *
 * @param snapshot ultima coleta (nulo antes da primeira rodada)
 * @param alerts   alertas ativos (FIRING e PENDING)
 */
public record OverviewDTO(MonitorSnapshot snapshot, List<Alert> alerts) {
}
