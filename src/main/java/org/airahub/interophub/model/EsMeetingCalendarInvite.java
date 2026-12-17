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
 * What InteropHub has emailed one person for one meeting (Small Group design,
 * Sections 7.4 and 9): the last method sent, its SEQUENCE, and whether the
 * invite currently stands ({@code SENT}) or was taken back ({@code CANCELLED}).
 * {@code FAILED} means the mail server refused the address; it isn't retried
 * until the person asks again.
 */
@Entity
@Table(name = "es_meeting_calendar_invite")
public class EsMeetingCalendarInvite {

    public enum State {
        SENT,
        CANCELLED,
        FAILED
    }

    public enum Method {
        REQUEST,
        CANCEL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "es_meeting_calendar_invite_id")
    private Long esMeetingCalendarInviteId;

    @Column(name = "es_meeting_id", nullable = false)
    private Long esMeetingId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "uid", nullable = false, length = 255)
    private String uid;

    @Column(name = "sequence", nullable = false)
    private int sequence;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 16)
    private State state;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_method", nullable = false, length = 16)
    private Method lastMethod;

    @Column(name = "last_reason", length = 32)
    private String lastReason;

    @Column(name = "last_sent_at", nullable = false)
    private LocalDateTime lastSentAt;

    @Column(name = "last_start_sent")
    private LocalDateTime lastStartSent;

    @Column(name = "last_end_sent")
    private LocalDateTime lastEndSent;

    @Column(name = "last_timezone_sent", length = 64)
    private String lastTimezoneSent;

    /** Fingerprint of the join link and details in the last REQUEST (MeetingInviteRules.joinFingerprint). */
    @Column(name = "last_join_sent", length = 64)
    private String lastJoinSent;

    @Column(name = "organizer_email", nullable = false, length = 254)
    private String organizerEmail;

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
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getEsMeetingCalendarInviteId() {
        return esMeetingCalendarInviteId;
    }

    public void setEsMeetingCalendarInviteId(Long esMeetingCalendarInviteId) {
        this.esMeetingCalendarInviteId = esMeetingCalendarInviteId;
    }

    public Long getEsMeetingId() {
        return esMeetingId;
    }

    public void setEsMeetingId(Long esMeetingId) {
        this.esMeetingId = esMeetingId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getUid() {
        return uid;
    }

    public void setUid(String uid) {
        this.uid = uid;
    }

    public int getSequence() {
        return sequence;
    }

    public void setSequence(int sequence) {
        this.sequence = sequence;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public Method getLastMethod() {
        return lastMethod;
    }

    public void setLastMethod(Method lastMethod) {
        this.lastMethod = lastMethod;
    }

    public String getLastReason() {
        return lastReason;
    }

    public void setLastReason(String lastReason) {
        this.lastReason = lastReason;
    }

    public LocalDateTime getLastSentAt() {
        return lastSentAt;
    }

    public void setLastSentAt(LocalDateTime lastSentAt) {
        this.lastSentAt = lastSentAt;
    }

    public LocalDateTime getLastStartSent() {
        return lastStartSent;
    }

    public void setLastStartSent(LocalDateTime lastStartSent) {
        this.lastStartSent = lastStartSent;
    }

    public LocalDateTime getLastEndSent() {
        return lastEndSent;
    }

    public void setLastEndSent(LocalDateTime lastEndSent) {
        this.lastEndSent = lastEndSent;
    }

    public String getLastTimezoneSent() {
        return lastTimezoneSent;
    }

    public void setLastTimezoneSent(String lastTimezoneSent) {
        this.lastTimezoneSent = lastTimezoneSent;
    }

    public String getLastJoinSent() {
        return lastJoinSent;
    }

    public void setLastJoinSent(String lastJoinSent) {
        this.lastJoinSent = lastJoinSent;
    }

    public String getOrganizerEmail() {
        return organizerEmail;
    }

    public void setOrganizerEmail(String organizerEmail) {
        this.organizerEmail = organizerEmail;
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
