package org.airahub.interophub.service;

import jakarta.mail.Authenticator;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.HubSettingDao;
import org.airahub.interophub.model.HubSetting;

public class EmailService {
    private static final Logger LOGGER = Logger.getLogger(EmailService.class.getName());

    /** The header logo, white on navy, served from the webapp. */
    static final String LOGO_PATH = "/image/email-logo.png";

    private final HubSettingDao hubSettingDao;
    private final EmailPreferenceLinks preferenceLinks;

    public EmailService() {
        this.hubSettingDao = new HubSettingDao();
        this.preferenceLinks = new EmailPreferenceLinks(hubSettingDao);
    }

    /**
     * Sends a plain-text email, wrapped in the InteropHub layout with the
     * generic footer and a Manage email link (email template design, Section
     * 3). Kept so emails can move to {@link #send(EmailMessage)} one at a time.
     *
     * @return SendResult containing smtpMessageId and smtpProvider from the SMTP
     *         server
     * @throws IllegalArgumentException if recipientEmail, subject, or bodyText are
     *                                  blank
     * @throws EmailSendException       if SMTP delivery fails
     */
    public SendResult send(String recipientEmail, String subject, String bodyText) {
        if (bodyText == null || bodyText.isBlank()) {
            throw new IllegalArgumentException("Email body is required.");
        }
        return send(EmailMessage.plainText(null, recipientEmail, subject, bodyText).build());
    }

    /**
     * Renders and sends one email: multipart HTML and plain text, with its
     * From, Reply-To, opt-out headers and any attachment or calendar invite.
     * The result's bodyText is the plain-text part, which is what
     * email_send_log keeps. When sending is turned off the email is still
     * rendered and the result is marked suppressed.
     */
    public SendResult send(EmailMessage message) {
        String normalizedEmail = normalizeEmail(message.to());
        if (normalizedEmail == null) {
            throw new IllegalArgumentException("Recipient email is required.");
        }
        if (message.subject() == null || message.subject().isBlank()) {
            throw new IllegalArgumentException("Email subject is required.");
        }

        HubSetting settings = loadSettings();
        Prepared prepared = prepare(settings, message, normalizedEmail);
        if (!Boolean.TRUE.equals(settings.getEmailEnabled())) {
            LOGGER.info("Email sending is disabled (email_enabled=false). Skipping send to " + normalizedEmail + ".");
            SendResult result = new SendResult();
            result.setSuppressed(true);
            result.setBodyText(prepared.rendered().text());
            return result;
        }
        validateSettings(settings);
        SendResult result = sendSmtpMessage(settings, message, prepared, normalizedEmail);
        result.setBodyText(prepared.rendered().text());
        return result;
    }

    /** The HTML and text parts as the recipient would get them (used by the admin preview page). */
    public EmailLayout.Rendered render(EmailMessage message) {
        HubSetting settings = loadSettings();
        String normalizedEmail = normalizeEmail(message.to());
        return prepare(settings, message, normalizedEmail != null ? normalizedEmail : "someone@example.org")
                .rendered();
    }

    /** The From address and name a message will go out with, after checking the allowed senders. */
    public InternetAddressView resolveFrom(EmailMessage message) {
        HubSetting settings = loadSettings();
        return new InternetAddressView(resolveFromAddress(settings, message), resolveFromName(settings, message));
    }

    public record InternetAddressView(String address, String name) {
    }

    private record Prepared(EmailLayout.Rendered rendered, String unsubscribeUrl) {
    }

    private Prepared prepare(HubSetting settings, EmailMessage message, String normalizedEmail) {
        String baseUrl = EmailPreferenceLinks.baseUrl(settings);
        EmailLinkSigner signer = null;
        if (message.showManageLink() || message.optOut() != null) {
            signer = preferenceLinks.signer();
        }
        String manageUrl = message.showManageLink() ? EmailPreferenceLinks.manageUrl(baseUrl, signer, normalizedEmail)
                : null;
        String unsubscribeUrl = message.optOut() != null
                ? EmailPreferenceLinks.unsubscribeUrl(baseUrl, signer, normalizedEmail, message.optOut().scope())
                : null;
        EmailLayout.Context context = new EmailLayout.Context(baseUrl + LOGO_PATH, manageUrl, unsubscribeUrl,
                settings.getEmailFooterAddress());
        return new Prepared(EmailLayout.render(message, context), unsubscribeUrl);
    }

    private HubSetting loadSettings() {
        return hubSettingDao.findActive()
                .or(() -> hubSettingDao.findFirst())
                .orElseGet(this::createDefaultSettings);
    }

    public void sendTestEmail(String recipientEmail) {
        String normalizedEmail = normalizeEmail(recipientEmail);
        if (normalizedEmail == null) {
            throw new IllegalArgumentException("Recipient email is required.");
        }
        HubSetting settings = hubSettingDao.findActive()
                .or(() -> hubSettingDao.findFirst())
                .orElseThrow(() -> new IllegalStateException("No hub settings found. Save settings first."));
        if (!Boolean.TRUE.equals(settings.getEmailEnabled())) {
            throw new IllegalStateException(
                    "Email sending is currently disabled. Enable it in hub settings to send test emails.");
        }
        validateSettings(settings);
        EmailMessage message = EmailMessage.builder(null, normalizedEmail, "Test email from InteropHub")
                .category(EmailCategory.ACCOUNT)
                .heading("SMTP delivery is working")
                .paragraph("This is a test email from InteropHub to confirm that SMTP delivery is working correctly.")
                .signature("InteropHub")
                .footerReason("You got this email because an administrator sent a test from the InteropHub "
                        + "settings page.")
                .build();
        sendSmtpMessage(settings, message, prepare(settings, message, normalizedEmail), normalizedEmail);
        LOGGER.info("Test email sent to " + normalizedEmail + ".");
    }

    private HubSetting createDefaultSettings() {
        HubSetting settings = new HubSetting();
        settings.setActive(Boolean.TRUE);
        settings.setExternalBaseUrl("http://localhost:8080/hub");
        settings.setSmtpHost("sandbox.smtp.mailtrap.io");
        settings.setSmtpPort(2525);
        settings.setSmtpUsername("");
        settings.setSmtpPassword("");
        settings.setSmtpAuth(Boolean.TRUE);
        settings.setSmtpStarttls(Boolean.TRUE);
        settings.setSmtpSsl(Boolean.FALSE);
        settings.setSmtpFromEmail("no-reply@interophub.local");
        settings.setSmtpFromName("InteropHub");
        settings.setEmailEnabled(Boolean.TRUE);
        return hubSettingDao.saveOrUpdate(settings);
    }

    private void validateSettings(HubSetting settings) {
        if (settings.getSmtpHost() == null || settings.getSmtpHost().isBlank()) {
            throw new IllegalStateException("SMTP host is missing. Update /admin/settings and save.");
        }
        if (settings.getSmtpPort() == null || settings.getSmtpPort() < 1 || settings.getSmtpPort() > 65535) {
            throw new IllegalStateException("SMTP port is invalid. Update /admin/settings and save.");
        }
        if (Boolean.TRUE.equals(settings.getSmtpAuth())) {
            if (settings.getSmtpUsername() == null || settings.getSmtpUsername().isBlank()) {
                throw new IllegalStateException("SMTP username is missing. Update /admin/settings and save.");
            }
            if (settings.getSmtpPassword() == null || settings.getSmtpPassword().isBlank()) {
                throw new IllegalStateException("SMTP password is missing. Update /admin/settings and save.");
            }
        }
    }

    private SendResult sendSmtpMessage(HubSetting settings, EmailMessage emailMessage, Prepared prepared,
            String recipientEmail) {
        Properties props = new Properties();
        props.put("mail.smtp.host", settings.getSmtpHost());
        props.put("mail.smtp.port", String.valueOf(settings.getSmtpPort()));
        props.put("mail.smtp.auth", String.valueOf(Boolean.TRUE.equals(settings.getSmtpAuth())));
        props.put("mail.smtp.starttls.enable", String.valueOf(Boolean.TRUE.equals(settings.getSmtpStarttls())));
        props.put("mail.smtp.starttls.required", String.valueOf(Boolean.TRUE.equals(settings.getSmtpStarttls())));
        props.put("mail.smtp.ssl.enable", String.valueOf(Boolean.TRUE.equals(settings.getSmtpSsl())));
        props.put("mail.smtp.ssl.trust", "*");
        props.put("mail.smtp.connectiontimeout", "10000");
        props.put("mail.smtp.timeout", "10000");

        Authenticator authenticator = null;
        if (Boolean.TRUE.equals(settings.getSmtpAuth())) {
            authenticator = new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(settings.getSmtpUsername(), settings.getSmtpPassword());
                }
            };
        }

        jakarta.mail.Session mailSession = jakarta.mail.Session.getInstance(props, authenticator);

        try {
            InternetAddress from = new InternetAddress(resolveFromAddress(settings, emailMessage),
                    resolveFromName(settings, emailMessage), StandardCharsets.UTF_8.name());
            MimeMessage message = EmailMimeBuilder.build(mailSession, emailMessage, prepared.rendered(), from,
                    recipientEmail, prepared.unsubscribeUrl());

            Transport.send(message);
            LOGGER.info("Email sent to " + recipientEmail + ".");

            SendResult result = new SendResult();
            result.setSmtpMessageId(trimToNull(message.getMessageID()));
            result.setSmtpProvider(trimToNull(settings.getSmtpHost()));
            return result;
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Failed to send email to " + recipientEmail + ".", ex);
            if (ex instanceof MessagingException messagingException) {
                throw new EmailSendException("SMTP send failed: " + ex.getMessage(), ex,
                        resolveSmtpReplyCode(messagingException), trimToNull(settings.getSmtpHost()));
            }
            throw new IllegalStateException("Email send failed.", ex);
        }
    }

    /**
     * The message's From address when it's the default or one of the allowed
     * senders in settings; otherwise the default, so a typo can't send from an
     * address SPF and DKIM won't vouch for.
     */
    static String resolveFromAddress(HubSetting settings, EmailMessage message) {
        String defaultFrom = Optional.ofNullable(settings.getSmtpFromEmail())
                .filter(v -> !v.isBlank())
                .orElse(settings.getSmtpUsername());
        String wanted = trimToNullStatic(message.fromAddress());
        if (wanted == null || wanted.equalsIgnoreCase(defaultFrom)) {
            return defaultFrom;
        }
        String allowed = settings.getEmailAllowedSenders();
        if (allowed != null) {
            for (String candidate : allowed.split("[,;\\s]+")) {
                if (candidate.trim().equalsIgnoreCase(wanted)) {
                    return wanted;
                }
            }
        }
        LOGGER.warning("From address " + wanted + " is not an allowed sender; using " + defaultFrom + ".");
        return defaultFrom;
    }

    static String resolveFromName(HubSetting settings, EmailMessage message) {
        String wanted = trimToNullStatic(message.fromName());
        if (wanted != null) {
            return wanted;
        }
        return Optional.ofNullable(settings.getSmtpFromName()).filter(v -> !v.isBlank()).orElse("InteropHub");
    }

    private static String trimToNullStatic(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizeEmail(String rawEmail) {
        if (rawEmail == null) {
            return null;
        }
        String normalized = rawEmail.trim().toLowerCase();
        if (normalized.isBlank() || !normalized.contains("@")) {
            return null;
        }
        return normalized;
    }

    private String resolveSmtpReplyCode(MessagingException ex) {
        Exception next = ex;
        while (next != null) {
            if (next instanceof SendFailedException sendFailedException) {
                String message = sendFailedException.getMessage();
                if (message != null && !message.isBlank()) {
                    return trimToMax(message, 32);
                }
            }
            if (next instanceof MessagingException messagingException) {
                next = messagingException.getNextException();
            } else {
                break;
            }
        }
        return null;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String trimToMax(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        if (value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    public static class SendResult {
        private String smtpMessageId;
        private String smtpProvider;
        private boolean suppressed;
        private String bodyText;

        public String getSmtpMessageId() {
            return smtpMessageId;
        }

        public void setSmtpMessageId(String smtpMessageId) {
            this.smtpMessageId = smtpMessageId;
        }

        public String getSmtpProvider() {
            return smtpProvider;
        }

        public void setSmtpProvider(String smtpProvider) {
            this.smtpProvider = smtpProvider;
        }

        /** True when email sending is disabled and no SMTP attempt was made. */
        public boolean isSuppressed() {
            return suppressed;
        }

        public void setSuppressed(boolean suppressed) {
            this.suppressed = suppressed;
        }

        /** The plain-text part as sent: what email_send_log keeps. */
        public String getBodyText() {
            return bodyText;
        }

        public void setBodyText(String bodyText) {
            this.bodyText = bodyText;
        }
    }

    /** @deprecated Use {@link SendResult}. */
    @Deprecated
    public static class SendWelcomeEmailResult extends SendResult {
    }

    public static class EmailSendException extends IllegalStateException {
        private final String smtpReplyCode;
        private final String smtpProvider;

        public EmailSendException(String message, Throwable cause, String smtpReplyCode, String smtpProvider) {
            super(message, cause);
            this.smtpReplyCode = smtpReplyCode;
            this.smtpProvider = smtpProvider;
        }

        public String getSmtpReplyCode() {
            return smtpReplyCode;
        }

        public String getSmtpProvider() {
            return smtpProvider;
        }
    }
}
