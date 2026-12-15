package org.airahub.interophub.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import org.airahub.interophub.dao.HubSettingDao;
import org.airahub.interophub.model.HubSetting;

/**
 * Builds and checks the signed links to /es/unsubscribe that replace the old
 * {@code ?email=} links (email template design, Section 4.3). The signing key
 * is {@code hub_settings.email_link_secret}, made and saved the first time
 * it's needed.
 */
public class EmailPreferenceLinks {

    public static final String PATH = "/es/unsubscribe";

    private final HubSettingDao hubSettingDao;

    public EmailPreferenceLinks() {
        this(new HubSettingDao());
    }

    EmailPreferenceLinks(HubSettingDao hubSettingDao) {
        this.hubSettingDao = hubSettingDao;
    }

    /** The preferences page for an address. */
    public String manageUrl(String email) {
        return manageUrl(baseUrl(settings()), signer(), email);
    }

    /** The page that turns off one scope ({@code all} or {@code topic:<id>}); also the List-Unsubscribe URL. */
    public String unsubscribeUrl(String email, String scope) {
        return unsubscribeUrl(baseUrl(settings()), signer(), email, scope);
    }

    /** The address a token belongs to, when it's genuine. */
    public Optional<String> verify(String token) {
        return signer().verify(token);
    }

    static String manageUrl(String baseUrl, EmailLinkSigner signer, String email) {
        return baseUrl + PATH + "?t=" + signer.token(email);
    }

    static String unsubscribeUrl(String baseUrl, EmailLinkSigner signer, String email, String scope) {
        return manageUrl(baseUrl, signer, email) + "&scope=" + URLEncoder.encode(scope, StandardCharsets.UTF_8);
    }

    /** The signer for the current settings, making and saving the key if there is none yet. */
    public synchronized EmailLinkSigner signer() {
        HubSetting settings = settings();
        String secret = settings.getEmailLinkSecret();
        if (secret == null || secret.isBlank()) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            secret = Base64.getEncoder().encodeToString(bytes);
            settings.setEmailLinkSecret(secret);
            hubSettingDao.saveOrUpdate(settings);
        }
        return new EmailLinkSigner(secret.getBytes(StandardCharsets.UTF_8));
    }

    static String baseUrl(HubSetting settings) {
        String base = settings.getExternalBaseUrl();
        if (base == null || base.isBlank()) {
            base = "http://localhost:8080/hub";
        }
        base = base.trim();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private HubSetting settings() {
        return hubSettingDao.findActive()
                .or(() -> hubSettingDao.findFirst())
                .orElseThrow(() -> new IllegalStateException("No hub settings found. Save settings first."));
    }
}
