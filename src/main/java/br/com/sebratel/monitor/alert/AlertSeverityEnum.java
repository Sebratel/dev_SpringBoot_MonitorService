package br.com.sebratel.monitor.alert;

import java.util.Locale;

/** Gravidade do alerta; vai em minusculas no rotulo "severity" (o mesmo das regras que existiam no Prometheus). */
public enum AlertSeverityEnum {
    CRITICAL,
    WARNING,
    INFO;

    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }
}
