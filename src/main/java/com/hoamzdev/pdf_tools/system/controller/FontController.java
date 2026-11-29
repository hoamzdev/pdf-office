package com.hoamzdev.pdf_tools.system.controller;

import java.time.Duration;

import com.hoamzdev.pdf_tools.system.service.FontService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class FontController {
    private final FontService fontService;

    public FontController(FontService fontService) {
        this.fontService = fontService;
    }

    @GetMapping("/fonts/{filename}")
    public ResponseEntity<byte[]> getFont(@PathVariable String filename) {
        return fontService.loadFont(filename)
                .map(asset -> ResponseEntity.ok()
                        .contentType(asset.mediaType())
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                        .contentLength(asset.bytes().length)
                        .body(asset.bytes()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
