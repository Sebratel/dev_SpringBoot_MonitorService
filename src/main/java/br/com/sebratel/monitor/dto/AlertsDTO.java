package br.com.sebratel.monitor.dto;

import br.com.sebratel.monitor.alert.Alert;

import java.util.List;

/** Alertas ativos e os ultimos resolvidos. */
public record AlertsDTO(List<Alert> active, List<Alert> recentlyResolved) {
}
