package br.com.sebratel.monitor.exceptions;

import br.com.sebratel.monitor.dto.ApiResponseDTO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedRuntimeException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Erros no envelope padrao. Sem stack trace na resposta: o detalhe fica so no log.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({HandlerMethodValidationException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponseDTO<Void>> handleInvalidParameter(NestedRuntimeException ex) {
        log.debug("Parametro invalido: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponseDTO.fail("INVALID_PARAMETER", "Parametro invalido. Use minutes entre 1 e 1440."));
    }
}
