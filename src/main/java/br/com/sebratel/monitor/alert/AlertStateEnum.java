package br.com.sebratel.monitor.alert;

/** PENDING: condicao verdadeira, ainda dentro do prazo; FIRING: passou do prazo e foi enviado; RESOLVED: deixou de valer. */
public enum AlertStateEnum {
    PENDING,
    FIRING,
    RESOLVED
}
