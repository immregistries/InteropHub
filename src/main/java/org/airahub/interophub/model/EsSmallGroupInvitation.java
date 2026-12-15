package org.airahub.interophub.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * One person's invitation to a Small Group and their answer (Small Group design,
 * Sections 4.1, 8 and 9). Group and Reviewer answers also make the person a
 * participant; Following and Declined do not.
 */
@Entity
@Table(name = "es_small_group_invitation")
public class EsSmallGroupInvitation {

    /** How the person reached the participation page. */
    public enum Source {
        CAMPAIGN,
        /** A personal link staff copied from the Small Group page. */
        STAFF_LINK,
        SHARE_LINK,
        BANNER,
        TOPIC_PAGE,
        PUBLIC_PAGE
    }

    /** What the person said they want to do. */
    public enum Answer {
        GROUP("Group"),
        REVIEWER("Reviewer"),
        FOLLOWING("Following"),
        DECLINED("Declined"),
        STOPPED_FOLLOWING("Stopped following"),
        OPTED_OUT("Opted out of email");

        private final String label;

        Answer(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static String labelOf(String code) {
            return CodedLabel.labelOf(Answer.class, code, value -> value.label);
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "es_small_group_invitation_id")
    private Long esSmallGroupInvitationId;

    @Column(name = "es_small_group_id", nullable = false)
    private Long esSmallGroupId;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "email_normalized", nullable = false, length = 254)
    private String emailNormalized;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "es_initiative_member_id")
    private Long esInitiativeMemberId;

    /** The campaign that invited the person, the latest if more than one did (piece 5). */
    @Column(name = "es_small_group_campaign_id")
    private Long esSmallGroupCampaignId;

    @Column(name = "token", length = 64)
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 16)
    private Source source;

    @Column(name = "invited_at")
    private LocalDateTime invitedAt;

    @Column(name = "reminded_at")
    private LocalDateTime remindedAt;

    @Column(name = "bounced_at")
    private LocalDateTime bouncedAt;

    @Column(name = "first_seen_at")
    private LocalDateTime firstSeenAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "answer", length = 24)
    private Answer answer;

    @Column(name = "answered_at")
    private LocalDateTime answeredAt;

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
        if (source == null) {
            source = Source.TOPIC_PAGE;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getEsSmallGroupCampaignId() {
        return esSmallGroupCampaignId;
    }

    public void setEsSmallGroupCampaignId(Long esSmallGroupCampaignId) {
        this.esSmallGroupCampaignId = esSmallGroupCampaignId;
    }

    public Long getEsSmallGroupInvitationId() {
        return esSmallGroupInvitationId;
    }

    public void setEsSmallGroupInvitationId(Long esSmallGroupInvitationId) {
        this.esSmallGroupInvitationId = esSmallGroupInvitationId;
    }

    public Long getEsSmallGroupId() {
        return esSmallGroupId;
    }

    public void setEsSmallGroupId(Long esSmallGroupId) {
        this.esSmallGroupId = esSmallGroupId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getEmailNormalized() {
        return emailNormalized;
    }

    public void setEmailNormalized(String emailNormalized) {
        this.emailNormalized = emailNormalized;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getEsInitiativeMemberId() {
        return esInitiativeMemberId;
    }

    public void setEsInitiativeMemberId(Long esInitiativeMemberId) {
        this.esInitiativeMemberId = esInitiativeMemberId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public Source getSource() {
        return source;
    }

    public void setSource(Source source) {
        this.source = source;
    }

    public LocalDateTime getInvitedAt() {
        return invitedAt;
    }

    public void setInvitedAt(LocalDateTime invitedAt) {
        this.invitedAt = invitedAt;
    }

    public LocalDateTime getRemindedAt() {
        return remindedAt;
    }

    public void setRemindedAt(LocalDateTime remindedAt) {
        this.remindedAt = remindedAt;
    }

    public LocalDateTime getBouncedAt() {
        return bouncedAt;
    }

    public void setBouncedAt(LocalDateTime bouncedAt) {
        this.bouncedAt = bouncedAt;
    }

    public LocalDateTime getFirstSeenAt() {
        return firstSeenAt;
    }

    public void setFirstSeenAt(LocalDateTime firstSeenAt) {
        this.firstSeenAt = firstSeenAt;
    }

    public Answer getAnswer() {
        return answer;
    }

    public void setAnswer(Answer answer) {
        this.answer = answer;
    }

    public LocalDateTime getAnsweredAt() {
        return answeredAt;
    }

    public void setAnsweredAt(LocalDateTime answeredAt) {
        this.answeredAt = answeredAt;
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
}
