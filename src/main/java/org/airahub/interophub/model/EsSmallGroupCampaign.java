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

/**
 * One Invite people send for a Small Group (Small Group design, Sections 8.1 and
 * 9). The people it invites are the invitations that name it; one whose
 * {@code invited_at} is still empty is waiting for its email.
 */
@Entity
@Table(name = "es_small_group_campaign")
public class EsSmallGroupCampaign {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "es_small_group_campaign_id")
    private Long esSmallGroupCampaignId;

    @Column(name = "es_small_group_id", nullable = false)
    private Long esSmallGroupId;

    /** The audience as chosen: see {@code SmallGroupCampaignAudience}. */
    @Column(name = "audience_json", nullable = false, columnDefinition = "TEXT")
    private String audienceJson;

    @Column(name = "organizer_note", columnDefinition = "TEXT")
    private String organizerNote;

    @Column(name = "send_at", nullable = false)
    private LocalDateTime sendAt;

    @Column(name = "reminder_at")
    private LocalDateTime reminderAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Column(name = "reminder_sent_at")
    private LocalDateTime reminderSentAt;

    @Column(name = "created_by_user_id", nullable = false)
    private Long createdByUserId;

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
        if (sendAt == null) {
            sendAt = now;
        }
        updatedAt = now;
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

    public Long getEsSmallGroupId() {
        return esSmallGroupId;
    }

    public void setEsSmallGroupId(Long esSmallGroupId) {
        this.esSmallGroupId = esSmallGroupId;
    }

    public String getAudienceJson() {
        return audienceJson;
    }

    public void setAudienceJson(String audienceJson) {
        this.audienceJson = audienceJson;
    }

    public String getOrganizerNote() {
        return organizerNote;
    }

    public void setOrganizerNote(String organizerNote) {
        this.organizerNote = organizerNote;
    }

    public LocalDateTime getSendAt() {
        return sendAt;
    }

    public void setSendAt(LocalDateTime sendAt) {
        this.sendAt = sendAt;
    }

    public LocalDateTime getReminderAt() {
        return reminderAt;
    }

    public void setReminderAt(LocalDateTime reminderAt) {
        this.reminderAt = reminderAt;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public LocalDateTime getReminderSentAt() {
        return reminderSentAt;
    }

    public void setReminderSentAt(LocalDateTime reminderSentAt) {
        this.reminderSentAt = reminderSentAt;
    }

    public Long getCreatedByUserId() {
        return createdByUserId;
    }

    public void setCreatedByUserId(Long createdByUserId) {
        this.createdByUserId = createdByUserId;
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
