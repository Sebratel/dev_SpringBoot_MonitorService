package br.com.sebratel.monitor.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Envelope padrao das respostas: {@code success} + {@code data} (+ {@code meta}) ou {@code success} + {@code error}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponseDTO<T>(boolean success, T data, Map<String, Object> meta, ApiErrorDTO error) {

    public static <T> ApiResponseDTO<T> ok(T data, Map<String, Object> meta) {
        return new ApiResponseDTO<>(true, data, meta, null);
    }

    public static <T> ApiResponseDTO<T> fail(String code, String message) {
        return new ApiResponseDTO<>(false, null, null, new ApiErrorDTO(code, message));
    }
}
