package com.ccm.notes;

// Thrown for bad request parameters (for example page=-1). Mapped to HTTP 400.
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
