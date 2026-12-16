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
 * One person's answer to "can you attend this meeting?" (Small Group design,
 * Sections 5.3 and 9). {@code answeredStart} is the meeting's scheduled start when
 * they answered, so a meeting that has moved since asks them again.
 */
@Entity
@Table(name = "es_meeting_availability")
public class EsMeetingAvailability {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "es_meeting_availability_id")
    private Long esMeetingAvailabilityId;

    @Column(name = "es_meeting_id", nullable = false)
    private Long esMeetingId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "can_attend", nullable = false)
    private boolean canAttend;

    @Column(name = "answered_start")
    private LocalDateTime answeredStart;

    @Column(name = "answered_at", nullable = false)
    private LocalDateTime answeredAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (answeredAt == null) {
            answeredAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getEsMeetingAvailabilityId() {
        return esMeetingAvailabilityId;
    }

    public void setEsMeetingAvailabilityId(Long esMeetingAvailabilityId) {
        this.esMeetingAvailabilityId = esMeetingAvailabilityId;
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

    public boolean isCanAttend() {
        return canAttend;
    }

    public void setCanAttend(boolean canAttend) {
        this.canAttend = canAttend;
    }

    public LocalDateTime getAnsweredStart() {
        return answeredStart;
    }

    public void setAnsweredStart(LocalDateTime answeredStart) {
        this.answeredStart = answeredStart;
    }

    public LocalDateTime getAnsweredAt() {
        return answeredAt;
    }

    public void setAnsweredAt(LocalDateTime answeredAt) {
        this.answeredAt = answeredAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
