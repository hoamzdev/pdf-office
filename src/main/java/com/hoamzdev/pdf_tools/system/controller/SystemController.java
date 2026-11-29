package com.hoamzdev.pdf_tools.system.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.hoamzdev.pdf_tools.auth.security.AuthPrincipal;
import com.hoamzdev.pdf_tools.auth.service.AuthService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SystemController {
    private final ClientRegistrationRepository registrations;
    private final AuthService auth;

    public SystemController(ClientRegistrationRepository registrations, AuthService auth) {
        this.registrations = registrations;
        this.auth = auth;
    }

    @GetMapping("/api/v1/info/status")
    public Map<String, String> status() { return Map.of("status", "UP"); }

    @GetMapping("/api/v1/proprietary/ui-data/login")
    public Map<String, Object> loginUiData(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        var data = new LinkedHashMap<String, Object>();
        data.put("loginMethod", "all");
        data.put("providerList", googleAvailable() ? Map.of("/oauth2/authorization/google", "Google") : Map.of());
        data.put("ssoAutoLogin", false);
        data.put("firstTimeSetup", false);
        data.put("showDefaultCredentials", false);
        data.put("defaultSignIn", false);
        data.put("languages", List.of("en-US", "vi-VN"));
        return data;
    }

    @GetMapping("/api/v1/config/app-config")
    public Map<String, Object> appConfig(@AuthenticationPrincipal AuthPrincipal principal, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        var data = new LinkedHashMap<String, Object>();
        data.put("appNameNavbar", "PDF Tools");
        data.put("dependenciesReady", true);
        data.put("activeSecurity", true);
        // This app uses register/Google sign-in, not Stirling's default-admin setup wizard.
        data.put("setupCompleted", true);
        data.put("isNewServer", false);
        data.put("isNewUser", false);
        data.put("isAdmin", principal != null && "ROLE_ADMIN".equals(auth.me(principal).role()));
        data.put("enableOAuth", googleAvailable());
        data.put("honorOwnerPasswords", true);
        data.put("blockSignedPdfEdits", true);
        data.put("languages", List.of("en-US", "vi-VN"));
        for (String capability : List.of("enableSaml", "SSOAutoLogin", "storageEnabled", "storageSharingEnabled",
                "storageShareLinksEnabled", "storageShareEmailEnabled", "storageGroupSigningEnabled",
                "accountLinkAvailable", "stirlingOfficeConversion", "premiumEnabled", "runningProOrHigher",
                "runningEE", "paygEnabled", "enableAnalytics", "enablePosthog", "enableScarf", "enableFeedback",
                "enableMobileScanner", "enableMobileSignature", "googleDriveEnabled", "aiEngineEnabled",
                "googleDriveAccountConnections", "microsoftAccountConnections", "enableEmailInvites")) {
            data.put(capability, false);
        }
        // No enableLogin or endpoints-availability feature-toggle API by project decision.
        return data;
    }

    @GetMapping("/api/v1/ui-data/footer-info")
    public Map<String, Boolean> footerInfo() { return Map.of("analyticsEnabled", false); }

    private boolean googleAvailable() { return registrations.findByRegistrationId("google") != null; }
}
