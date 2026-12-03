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
@Table(name = "es_guide_reviewer_opt_out")
public class EsGuideReviewerOptOut {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "reviewer_opt_out_id")
    private Long reviewerOptOutId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "es_topic_id", nullable = false)
    private Long esTopicId;

    @Column(name = "opted_out_at", nullable = false)
    private LocalDateTime optedOutAt;

    public Long getReviewerOptOutId() {
        return reviewerOptOutId;
    }

    public void setReviewerOptOutId(Long reviewerOptOutId) {
        this.reviewerOptOutId = reviewerOptOutId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Long getEsTopicId() {
        return esTopicId;
    }

    public void setEsTopicId(Long esTopicId) {
        this.esTopicId = esTopicId;
    }

    public LocalDateTime getOptedOutAt() {
        return optedOutAt;
    }

    public void setOptedOutAt(LocalDateTime optedOutAt) {
        this.optedOutAt = optedOutAt;
    }
}
