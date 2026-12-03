package com.sepaplatform.ledger.web;

import com.sepaplatform.ledger.exception.LedgerException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Maps every failure to an RFC 7807 {@code application/problem+json} body carrying a stable machine-readable
 * {@code code}, the correlation id and a timestamp. Unexpected errors never leak internals to the caller.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(LedgerException.class)
    public ProblemDetail handleLedger(LedgerException ex) {
        log.warn("Business rule violation: {} - {}", ex.getClass().getSimpleName(), ex.getMessage());
        // Exhaustive switch over the sealed hierarchy: no default branch on purpose.
        return switch (ex) {
            case LedgerException.AccountNotFound e ->
                    problem(HttpStatus.NOT_FOUND, "account-not-found", "Account not found", e.getMessage());
            case LedgerException.TransferNotFound e ->
                    problem(HttpStatus.NOT_FOUND, "transfer-not-found", "Transfer not found", e.getMessage());
            case LedgerException.DuplicateAccount e ->
                    problem(HttpStatus.CONFLICT, "duplicate-account", "Account already exists", e.getMessage());
            case LedgerException.IdempotencyConflict e ->
                    problem(HttpStatus.CONFLICT, "idempotency-conflict", "Payment id reused with different details",
                            e.getMessage());
            case LedgerException.InsufficientFunds e ->
                    problem(HttpStatus.UNPROCESSABLE_ENTITY, "insufficient-funds", "Insufficient funds", e.getMessage());
            case LedgerException.AccountNotActive e ->
                    problem(HttpStatus.UNPROCESSABLE_ENTITY, "account-not-active", "Account not active", e.getMessage());
            case LedgerException.InvalidRequest e ->
                    problem(HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", e.getMessage());
        };
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex) {
        log.warn("Optimistic lock conflict: {}", ex.getMessage());
        return problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The resource was modified by another request. Reload it and retry.");
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ProblemDetail handlePessimisticLock(PessimisticLockingFailureException ex) {
        log.warn("Could not acquire row lock in time: {}", ex.getMessage());
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "account-busy", "Account temporarily busy",
                "The account is locked by another operation. Retry shortly.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, "data-integrity-violation", "Conflict with existing data",
                "The request conflicts with existing data.");
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex) {
        log.error("Unhandled exception", ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal server error",
                "An unexpected error occurred. Quote the correlation id when contacting support.");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> Map.of("field", fe.getField(), "message", String.valueOf(fe.getDefaultMessage())))
                .toList();
        ProblemDetail pd = problem(HttpStatus.BAD_REQUEST, "validation-failed", "Validation failed",
                "Request validation failed");
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Enriches every Spring MVC standard problem (400 malformed JSON, 405, 415, ...) as well. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, @Nullable Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail pd) {
            enrich(pd);
        }
        return response;
    }

    private static ProblemDetail problem(HttpStatus status, String code, String title, String detail) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, detail);
        pd.setType(URI.create("urn:problem-type:ledger:" + code));
        pd.setTitle(title);
        pd.setProperty("code", code);
        return enrich(pd);
    }

    private static ProblemDetail enrich(ProblemDetail pd) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null) {
            pd.setProperty("correlationId", correlationId);
        }
        pd.setProperty("timestamp", Instant.now().toString());
        return pd;
    }
}
