package org.airahub.interophub.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * A Small Group audience a review round was given (Small Group design, Section 6.3):
 * GROUP, REVIEWER or BOTH of the group's active participants.
 */
@Entity
@Table(name = "es_guide_review_round_source")
public class EsGuideReviewRoundSource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "review_round_source_id")
    private Long reviewRoundSourceId;

    @Column(name = "review_round_id", nullable = false)
    private Long reviewRoundId;

    @Column(name = "es_small_group_id", nullable = false)
    private Long esSmallGroupId;

    @Column(name = "participation_level", nullable = false, length = 16)
    private String participationLevel;

    @Column(name = "added_by_user_id", nullable = false)
    private Long addedByUserId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Long getReviewRoundSourceId() {
        return reviewRoundSourceId;
    }

    public void setReviewRoundSourceId(Long reviewRoundSourceId) {
        this.reviewRoundSourceId = reviewRoundSourceId;
    }

    public Long getReviewRoundId() {
        return reviewRoundId;
    }

    public void setReviewRoundId(Long reviewRoundId) {
        this.reviewRoundId = reviewRoundId;
    }

    public Long getEsSmallGroupId() {
        return esSmallGroupId;
    }

    public void setEsSmallGroupId(Long esSmallGroupId) {
        this.esSmallGroupId = esSmallGroupId;
    }

    public String getParticipationLevel() {
        return participationLevel;
    }

    public void setParticipationLevel(String participationLevel) {
        this.participationLevel = participationLevel;
    }

    public Long getAddedByUserId() {
        return addedByUserId;
    }

    public void setAddedByUserId(Long addedByUserId) {
        this.addedByUserId = addedByUserId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
