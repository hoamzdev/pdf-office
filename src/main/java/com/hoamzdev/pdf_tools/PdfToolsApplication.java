package com.hoamzdev.pdf_tools;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PdfToolsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PdfToolsApplication.class, args);
    }

}
