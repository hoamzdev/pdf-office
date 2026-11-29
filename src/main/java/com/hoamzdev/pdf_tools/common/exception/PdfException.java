package com.hoamzdev.pdf_tools.common.exception;

import org.springframework.http.HttpStatus;

public class PdfException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public PdfException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public PdfException(HttpStatus status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }

    public String getCode() { return code; }

    public static PdfException badRequest(String code, String message) {
        return new PdfException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static PdfException passwordRequired() {
        return new PdfException(HttpStatus.BAD_REQUEST, "pdf_password_required",
                "This PDF is password protected. Please supply a valid password.");
    }

    public static PdfException invalidPassword() {
        return new PdfException(HttpStatus.BAD_REQUEST, "pdf_invalid_password",
                "The supplied PDF password is incorrect.");
    }

    public static PdfException permissionDenied(String message) {
        return new PdfException(HttpStatus.FORBIDDEN, "pdf_permission_denied", message);
    }

    public static PdfException unprocessable(String code, String message) {
        return new PdfException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    public static PdfException notImplemented(String code, String message) {
        return new PdfException(HttpStatus.NOT_IMPLEMENTED, code, message);
    }

    public static PdfException internal(String code, String message, Throwable cause) {
        return new PdfException(HttpStatus.INTERNAL_SERVER_ERROR, code, message, cause);
    }
}
