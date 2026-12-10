package br.com.sebratel.monitor.alert;

import java.util.Map;

/**
 * Uma condicao de alerta verdadeira nesta rodada.
 *
 * @param labels  rotulos que distinguem uma ocorrencia da outra (ex.: service=massivas)
 * @param summary texto curto para a tela e o e-mail
 */
public record AlertCondition(Map<String, String> labels, String summary) {
}
