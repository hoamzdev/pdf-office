package com.hoamzdev.pdf_tools.config.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app.auth.cookies")
public record AuthCookieProperties(@DefaultValue("false") boolean secure) {}
