package com.hoamzdev.pdf_tools.common.exception;

import java.io.IOException;
import java.net.URI;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

@Component
public class AuthErrorWriter {
    private final ObjectMapper mapper;

    public AuthErrorWriter(ObjectMapper mapper) { this.mapper = mapper; }

    public static ProblemDetail problem(HttpStatus status, String code, String message) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
        detail.setType(URI.create("/errors/" + code.replace('_', '-')));
        detail.setProperty("error", code);
        detail.setProperty("errorCode", code);
        detail.setProperty("message", message);
        return detail;
    }

    public void write(HttpServletResponse response, HttpStatus status, String code, String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        mapper.writeValue(response.getOutputStream(), problem(status, code, message));
    }
}
