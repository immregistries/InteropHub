package org.airahub.interophub.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Review rounds (docs/topic-reference-review-rounds-design.md Section 11). */
@Entity
@Table(name = "es_guide_review_member")
public class EsGuideReviewMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "review_member_id")
    private Long reviewMemberId;

    @Column(name = "review_round_id", nullable = false)
    private Long reviewRoundId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "added_by_user_id", nullable = false)
    private Long addedByUserId;

    @Column(name = "carried_from_member_id")
    private Long carriedFromMemberId;

    @Column(name = "needs_confirmation", nullable = false)
    private Boolean needsConfirmation;

    @Column(name = "invited_at")
    private LocalDateTime invitedAt;

    @Column(name = "confirmed_at")
    private LocalDateTime confirmedAt;

    @Column(name = "declined_round_at")
    private LocalDateTime declinedRoundAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "required_notice_sent_at")
    private LocalDateTime requiredNoticeSentAt;

    @Column(name = "required_notice_pending", nullable = false)
    private Boolean requiredNoticePending = Boolean.FALSE;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Long getReviewMemberId() {
        return reviewMemberId;
    }

    public void setReviewMemberId(Long reviewMemberId) {
        this.reviewMemberId = reviewMemberId;
    }

    public Long getReviewRoundId() {
        return reviewRoundId;
    }

    public void setReviewRoundId(Long reviewRoundId) {
        this.reviewRoundId = reviewRoundId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getAddedByUserId() {
        return addedByUserId;
    }

    public void setAddedByUserId(Long addedByUserId) {
        this.addedByUserId = addedByUserId;
    }

    public Long getCarriedFromMemberId() {
        return carriedFromMemberId;
    }

    public void setCarriedFromMemberId(Long carriedFromMemberId) {
        this.carriedFromMemberId = carriedFromMemberId;
    }

    public Boolean getNeedsConfirmation() {
        return needsConfirmation;
    }

    public void setNeedsConfirmation(Boolean needsConfirmation) {
        this.needsConfirmation = needsConfirmation;
    }

    public LocalDateTime getInvitedAt() {
        return invitedAt;
    }

    public void setInvitedAt(LocalDateTime invitedAt) {
        this.invitedAt = invitedAt;
    }

    public LocalDateTime getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(LocalDateTime confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public LocalDateTime getDeclinedRoundAt() {
        return declinedRoundAt;
    }

    public void setDeclinedRoundAt(LocalDateTime declinedRoundAt) {
        this.declinedRoundAt = declinedRoundAt;
    }

    public LocalDateTime getRespondedAt() {
        return respondedAt;
    }

    public void setRespondedAt(LocalDateTime respondedAt) {
        this.respondedAt = respondedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(LocalDateTime completedAt) {
        this.completedAt = completedAt;
    }

    public LocalDateTime getRequiredNoticeSentAt() {
        return requiredNoticeSentAt;
    }

    public void setRequiredNoticeSentAt(LocalDateTime requiredNoticeSentAt) {
        this.requiredNoticeSentAt = requiredNoticeSentAt;
    }

    public Boolean getRequiredNoticePending() {
        return requiredNoticePending;
    }

    public void setRequiredNoticePending(Boolean requiredNoticePending) {
        this.requiredNoticePending = requiredNoticePending;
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
