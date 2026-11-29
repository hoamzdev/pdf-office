package com.hoamzdev.pdf_tools.config;

import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.Semaphore;

import com.hoamzdev.pdf_tools.config.properties.LibreOfficeProperties;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PdfProcessingConfig {

    @Bean
    Semaphore libreOfficeSemaphore(LibreOfficeProperties properties) {
        return new Semaphore(properties.maxConcurrentProcesses(), true);
    }

    @Bean
    InitializingBean pdfTempDirectoryInitializer(PdfProperties properties) {
        return () -> {
            var directory = properties.tempDirectory().toAbsolutePath().normalize();
            Files.createDirectories(directory);
            if (!Files.isWritable(directory)) {
                throw new IOException("PDF temporary directory is not writable: " + directory);
            }
        };
    }
}
