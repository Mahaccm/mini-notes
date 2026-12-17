package com.ccm.notes;

import java.util.LinkedHashMap;
import java.util.Map;

import com.ccm.notes.reports.ReportFileMissingException;
import com.ccm.notes.reports.ReportNotFoundException;
import com.ccm.notes.reports.StorageNotConfiguredException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import org.springframework.http.converter.HttpMessageNotReadableException;

// One consistent JSON error shape for the whole API:
//   { "status": 400, "error": "Bad Request", "message": "...", "fieldErrors": { "title": "..." } }
// Messages are written for humans. Stack traces and database details are logged on the server
// (with the request id) and never returned to the browser.
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> fieldErrors.putIfAbsent(e.getField(), e.getDefaultMessage()));
        String message = fieldErrors.isEmpty() ? "Invalid request" : fieldErrors.values().iterator().next();
        return body(HttpStatus.BAD_REQUEST, message, fieldErrors);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return body(HttpStatus.BAD_REQUEST, "Malformed request body", Map.of());
    }

    @ExceptionHandler(InvalidRequestException.class)
    ResponseEntity<Object> handleInvalid(InvalidRequestException ex) {
        return body(HttpStatus.BAD_REQUEST, ex.getMessage(), Map.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return body(HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'", Map.of());
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return body(HttpStatus.BAD_REQUEST, "The file is larger than 10 MB", Map.of());
    }

    @ExceptionHandler(ReportNotFoundException.class)
    ResponseEntity<Object> handleReportNotFound(ReportNotFoundException ex) {
        return body(HttpStatus.NOT_FOUND, "Report not found", Map.of());
    }

    @ExceptionHandler(ReportFileMissingException.class)
    ResponseEntity<Object> handleReportFileMissing(ReportFileMissingException ex) {
        return body(HttpStatus.NOT_FOUND, "The file is missing from storage", Map.of());
    }

    @ExceptionHandler(StorageNotConfiguredException.class)
    ResponseEntity<Object> handleStorageNotConfigured(StorageNotConfiguredException ex) {
        return body(HttpStatus.SERVICE_UNAVAILABLE, "File storage is not configured on this server", Map.of());
    }

    @ExceptionHandler(NoteNotFoundException.class)
    ResponseEntity<Object> handleNotFound(NoteNotFoundException ex) {
        return body(HttpStatus.NOT_FOUND, "Note not found", Map.of());
    }

    // Anything unexpected: log details server-side, return a generic message.
    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> handleUnexpected(Exception ex) throws Exception {
        if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
            throw ex; // let Spring Security produce the 401/403
        }
        log.error("Unexpected error while handling request", ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong on the server. Please try again.", Map.of());
    }

    // Used by the base class for all standard Spring MVC errors (405, 415, 404 for unknown paths...).
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object ignoredBody,
            HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        String message = status.is5xxServerError()
                ? "Something went wrong on the server. Please try again."
                : status.getReasonPhrase();
        if (status.is5xxServerError()) {
            log.error("Server error while handling request", ex);
        }
        return body(status, message, Map.of(), headers);
    }

    private ResponseEntity<Object> body(HttpStatus status, String message, Map<String, String> fieldErrors) {
        return body(status, message, fieldErrors, new HttpHeaders());
    }

    private ResponseEntity<Object> body(HttpStatus status, String message, Map<String, String> fieldErrors,
            HttpHeaders headers) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("status", status.value());
        json.put("error", status.getReasonPhrase());
        json.put("message", message);
        if (!fieldErrors.isEmpty()) {
            json.put("fieldErrors", fieldErrors);
        }
        return ResponseEntity.status(status).headers(headers).body(json);
    }
}
