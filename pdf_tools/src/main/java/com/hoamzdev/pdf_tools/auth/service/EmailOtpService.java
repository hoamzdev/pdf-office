package com.hoamzdev.pdf_tools.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

import com.hoamzdev.pdf_tools.auth.dto.AuthDtos.OtpSendResponse;
import com.hoamzdev.pdf_tools.auth.repository.UserRepository;
import com.hoamzdev.pdf_tools.common.exception.AuthException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
public class EmailOtpService {
    private static final Logger log = LoggerFactory.getLogger(EmailOtpService.class);
    private static final Duration OTP_TTL = Duration.ofMinutes(5);
    private static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);
    private static final int MAX_ATTEMPTS = 5;

    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, OtpRecord> store = new ConcurrentHashMap<>();
    private final UserRepository users;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final Clock clock;
    private final String mailHost;
    private final String mailFrom;

    public EmailOtpService(
            UserRepository users,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            Clock clock,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.mail.from:}") String mailFrom) {
        this.users = users;
        this.mailSenderProvider = mailSenderProvider;
        this.clock = clock;
        this.mailHost = mailHost == null ? "" : mailHost.trim();
        this.mailFrom = mailFrom == null ? "" : mailFrom.trim();
    }

    public OtpSendResponse sendRegistrationOtp(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new AuthException(HttpStatus.CONFLICT, "account_exists",
                    "Email này đã được đăng ký tài khoản.");
        }

        Instant now = clock.instant();
        cleanupExpired(now);

        OtpRecord existing = store.get(email);
        if (existing != null && now.isBefore(existing.sentAt.plus(RESEND_COOLDOWN))) {
            long wait = Duration.between(now, existing.sentAt.plus(RESEND_COOLDOWN)).toSeconds() + 1;
            throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "otp_cooldown",
                    "Vui lòng đợi " + wait + " giây trước khi gửi lại mã OTP.");
        }

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null || mailHost.isEmpty()) {
            log.error("SMTP is not configured (MAIL_HOST / MAIL_USERNAME / MAIL_PASSWORD missing)");
            throw new AuthException(HttpStatus.SERVICE_UNAVAILABLE, "mail_not_configured",
                    "Có lỗi xảy ra. Vui lòng thử lại sau.");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));
        sendEmail(sender, email, code);
        store.put(email, new OtpRecord(code, now, now.plus(OTP_TTL), 0));

        return new OtpSendResponse(email, OTP_TTL.toSeconds(), RESEND_COOLDOWN.toSeconds());
    }

    public void verifyAndConsume(String rawEmail, String rawCode) {
        String email = normalizeEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();
        if (code.length() != 6) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_otp",
                    "Mã OTP phải gồm đúng 6 chữ số.");
        }

        Instant now = clock.instant();
        OtpRecord record = store.get(email);
        if (record == null || now.isAfter(record.expiresAt)) {
            store.remove(email);
            throw new AuthException(HttpStatus.BAD_REQUEST, "otp_expired",
                    "Mã OTP không tồn tại hoặc đã hết hạn. Vui lòng gửi mã mới.");
        }
        if (record.attempts >= MAX_ATTEMPTS) {
            store.remove(email);
            throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "otp_locked",
                    "Bạn đã nhập sai mã OTP quá nhiều lần. Vui lòng gửi mã mới.");
        }

        boolean matches = MessageDigest.isEqual(
                record.code.getBytes(StandardCharsets.UTF_8),
                code.getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            int nextAttempts = record.attempts + 1;
            if (nextAttempts >= MAX_ATTEMPTS) {
                store.remove(email);
            } else {
                store.put(email, new OtpRecord(record.code, record.sentAt, record.expiresAt, nextAttempts));
            }
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_otp",
                    "Mã OTP không đúng. Vui lòng kiểm tra lại email.");
        }

        store.remove(email);
    }

    private void sendEmail(JavaMailSender sender, String toEmail, String code) {
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            if (!mailFrom.isEmpty()) {
                helper.setFrom(mailFrom);
            }
            helper.setTo(toEmail);
            helper.setSubject("[HVH PDF] Mã xác thực đăng ký tài khoản: " + code);
            String html = """
                    <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; max-width: 480px; margin: 0 auto; padding: 24px; color: #1f2937;">
                      <h2 style="margin: 0 0 12px; color: #111827;">Xác thực email đăng ký HVH PDF</h2>
                      <p style="margin: 0 0 16px; line-height: 1.5;">Mã OTP xác thực của bạn là:</p>
                      <div style="font-size: 32px; font-weight: 700; letter-spacing: 8px; padding: 16px 20px; background: #f3f4f6; border-radius: 10px; text-align: center; color: #111827;">
                        %s
                      </div>
                      <p style="margin: 16px 0 0; font-size: 13px; color: #6b7280;">Mã có hiệu lực trong 5 phút. Nếu bạn không yêu cầu đăng ký, hãy bỏ qua email này.</p>
                    </div>
                    """.formatted(code);
            helper.setText(html, true);
            sender.send(message);
        } catch (Exception ex) {
            log.error("Failed to send OTP email to {}", toEmail, ex);
            throw new AuthException(HttpStatus.BAD_GATEWAY, "mail_send_failed",
                    "Có lỗi xảy ra. Vui lòng thử lại sau.");
        }
    }

    private void cleanupExpired(Instant now) {
        store.entrySet().removeIf(entry -> now.isAfter(entry.getValue().expiresAt));
    }

    private static String normalizeEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_email",
                    "Vui lòng nhập địa chỉ email hợp lệ.");
        }
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private record OtpRecord(String code, Instant sentAt, Instant expiresAt, int attempts) {}
}
