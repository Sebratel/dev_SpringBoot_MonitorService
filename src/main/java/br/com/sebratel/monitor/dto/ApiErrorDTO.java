package br.com.sebratel.monitor.dto;

/** Erro no envelope padrao: codigo estavel (SCREAMING_SNAKE_CASE) e mensagem para pessoas. */
public record ApiErrorDTO(String code, String message) {
}
