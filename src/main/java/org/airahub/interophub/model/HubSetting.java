package org.airahub.interophub.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "hub_settings")
public class HubSetting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "setting_id")
    private Long settingId;

    @Column(name = "active", nullable = false)
    private Boolean active;

    @Column(name = "external_base_url", nullable = false, length = 300)
    private String externalBaseUrl;

    @Column(name = "smtp_host", nullable = false, length = 255)
    private String smtpHost;

    @Column(name = "smtp_port", nullable = false)
    private Integer smtpPort;

    @Column(name = "smtp_username", nullable = false, length = 255)
    private String smtpUsername;

    @Column(name = "smtp_password", nullable = false, length = 255)
    private String smtpPassword;

    @Column(name = "smtp_auth", nullable = false)
    private Boolean smtpAuth;

    @Column(name = "smtp_starttls", nullable = false)
    private Boolean smtpStarttls;

    @Column(name = "smtp_ssl", nullable = false)
    private Boolean smtpSsl;

    @Column(name = "smtp_from_email", nullable = false, length = 254)
    private String smtpFromEmail;

    @Column(name = "smtp_from_name", nullable = false, length = 160)
    private String smtpFromName;

    @Column(name = "email_enabled", nullable = false)
    private Boolean emailEnabled;

    /** Key for signing email preference links (EmailLinkSigner); made on first use when empty. */
    @Column(name = "email_link_secret", length = 128)
    private String emailLinkSecret;

    /** Other From addresses an email may use besides smtp_from_email, comma or space separated. */
    @Column(name = "email_allowed_senders", length = 1000)
    private String emailAllowedSenders;

    /** AIRA's postal address for the email footer; left out of the footer when empty. */
    @Column(name = "email_footer_address", length = 300)
    private String emailFooterAddress;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (active == null) {
            active = Boolean.TRUE;
        }
        if (smtpAuth == null) {
            smtpAuth = Boolean.TRUE;
        }
        if (smtpStarttls == null) {
            smtpStarttls = Boolean.TRUE;
        }
        if (smtpSsl == null) {
            smtpSsl = Boolean.FALSE;
        }
        if (emailEnabled == null) {
            emailEnabled = Boolean.TRUE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getSettingId() {
        return settingId;
    }

    public void setSettingId(Long settingId) {
        this.settingId = settingId;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public String getExternalBaseUrl() {
        return externalBaseUrl;
    }

    public void setExternalBaseUrl(String externalBaseUrl) {
        this.externalBaseUrl = externalBaseUrl;
    }

    public String getSmtpHost() {
        return smtpHost;
    }

    public void setSmtpHost(String smtpHost) {
        this.smtpHost = smtpHost;
    }

    public Integer getSmtpPort() {
        return smtpPort;
    }

    public void setSmtpPort(Integer smtpPort) {
        this.smtpPort = smtpPort;
    }

    public String getSmtpUsername() {
        return smtpUsername;
    }

    public void setSmtpUsername(String smtpUsername) {
        this.smtpUsername = smtpUsername;
    }

    public String getSmtpPassword() {
        return smtpPassword;
    }

    public void setSmtpPassword(String smtpPassword) {
        this.smtpPassword = smtpPassword;
    }

    public Boolean getSmtpAuth() {
        return smtpAuth;
    }

    public void setSmtpAuth(Boolean smtpAuth) {
        this.smtpAuth = smtpAuth;
    }

    public Boolean getSmtpStarttls() {
        return smtpStarttls;
    }

    public void setSmtpStarttls(Boolean smtpStarttls) {
        this.smtpStarttls = smtpStarttls;
    }

    public Boolean getSmtpSsl() {
        return smtpSsl;
    }

    public void setSmtpSsl(Boolean smtpSsl) {
        this.smtpSsl = smtpSsl;
    }

    public String getSmtpFromEmail() {
        return smtpFromEmail;
    }

    public void setSmtpFromEmail(String smtpFromEmail) {
        this.smtpFromEmail = smtpFromEmail;
    }

    public String getSmtpFromName() {
        return smtpFromName;
    }

    public void setSmtpFromName(String smtpFromName) {
        this.smtpFromName = smtpFromName;
    }

    public Boolean getEmailEnabled() {
        return emailEnabled;
    }

    public void setEmailEnabled(Boolean emailEnabled) {
        this.emailEnabled = emailEnabled;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getEmailLinkSecret() {
        return emailLinkSecret;
    }

    public void setEmailLinkSecret(String emailLinkSecret) {
        this.emailLinkSecret = emailLinkSecret;
    }

    public String getEmailAllowedSenders() {
        return emailAllowedSenders;
    }

    public void setEmailAllowedSenders(String emailAllowedSenders) {
        this.emailAllowedSenders = emailAllowedSenders;
    }

    public String getEmailFooterAddress() {
        return emailFooterAddress;
    }

    public void setEmailFooterAddress(String emailFooterAddress) {
        this.emailFooterAddress = emailFooterAddress;
    }
}
